package com.example.rules

import java.util.concurrent.ConcurrentHashMap

/**
 * Resultado ultra-ligero del primer ciclo en modo "Solo Aeropuerto".
 * No requiere tarifa ni distancia de viaje ni llamadas a IA.
 */
sealed interface QuickAirportResult {
    data class Accept(
        val offerHash: String,
        val matchedKeyword: String,
        val pickupMeters: Int,
        val ceilingMeters: Int
    ) : QuickAirportResult

    data class Discard(
        val reason: String,
        val pickupMeters: Int? = null
    ) : QuickAirportResult
}

/**
 * Fast-path local determinístico para modo "Solo Aeropuerto" (ejecución previa a IA).
 *
 * Garantías:
 * - Ignora tarifa/monto (no rechaza por no llegar a $55.000 COP ni exige leer el monto).
 * - Respeta zonas bloqueadas antes de aprobar.
 * - Techo de 3.500 m por defecto, o 4.000 m solo con toggle opcional; nunca > 4.000 m.
 */
object AirportFastPathMatcher {

    val DEFAULT_AIRPORT_KEYWORDS: Set<String> = setOf(
        "aeropuerto",
        "el dorado",
        "eldorado",
        "airport",
        "terminal aerea",
        "puente aereo",
        "alcaravan",
        "el alcaravan"
    )

    private val PICKUP_HINT_REGEX = Regex(
        pattern = """(recogida|recoger|hasta el pasajero|tramo\s*1|\ba\s+\d)""",
        option = RegexOption.IGNORE_CASE
    )

    private val NORMALIZED_DEFAULT_KEYWORDS: List<String> =
        DEFAULT_AIRPORT_KEYWORDS.map { DistanceNormalizer.normalizeZoneText(it) }

    fun findMatchedAirportKeyword(
        normalizedText: String,
        extraNormalizedKeywords: List<String> = emptyList()
    ): String? {
        if (normalizedText.isEmpty()) return null
        NORMALIZED_DEFAULT_KEYWORDS.firstOrNull { normalizedText.contains(it) }?.let { return it }
        return extraNormalizedKeywords.firstOrNull { it.isNotEmpty() && normalizedText.contains(it) }
    }

    fun isAirportDestination(
        destinationText: String,
        extraKeywords: Set<String> = emptySet()
    ): Boolean {
        val norm = DistanceNormalizer.normalizeZoneText(destinationText)
        val extraNorm = extraKeywords.map { DistanceNormalizer.normalizeZoneText(it) }
        return findMatchedAirportKeyword(norm, extraNorm) != null
    }

    /**
     * Evaluación inmediata de primer ciclo para "Solo Aeropuerto" sobre los textos visibles
     * de la tarjeta activa. Ignora monto, viaje, rating y paradas para minimizar latencia.
     */
    fun evaluateFirstCycle(
        safeTexts: List<String>,
        explicitPickupMeters: Int?,
        config: RuleConfig,
        extraAirportKeywords: Set<String> = emptySet()
    ): QuickAirportResult {
        if (safeTexts.isEmpty()) {
            return QuickAirportResult.Discard(reason = "no-aeropuerto")
        }

        val ceiling = config.effectiveAirportPickupCeiling()
        val extraNorm = extraAirportKeywords
            .map { DistanceNormalizer.normalizeZoneText(it) }
            .filter { it.isNotEmpty() }
        val blockedNorm = config.blockedZones
            .map { DistanceNormalizer.normalizeZoneText(it) }
            .filter { it.isNotEmpty() }

        var matchedKeyword: String? = null
        var matchedTextNorm = ""
        var labeledPickup: Int? = null
        var firstDistance: Int? = null

        for (raw in safeTexts) {
            if (raw.isEmpty()) continue
            val norm = DistanceNormalizer.normalizeZoneText(raw)

            if (blockedNorm.isNotEmpty() && blockedNorm.any { norm.contains(it) }) {
                return QuickAirportResult.Discard(reason = "zona-bloqueada")
            }

            if (matchedKeyword == null) {
                val hit = findMatchedAirportKeyword(norm, extraNorm)
                if (hit != null) {
                    matchedKeyword = hit
                    matchedTextNorm = norm.take(40)
                }
            }

            if (explicitPickupMeters == null && labeledPickup == null) {
                val meters = DistanceNormalizer.parseToMeters(raw)
                if (meters != null) {
                    if (PICKUP_HINT_REGEX.containsMatchIn(raw)) {
                        labeledPickup = meters
                    } else if (firstDistance == null) {
                        firstDistance = meters
                    }
                }
            }
        }

        val keyword = matchedKeyword ?: return QuickAirportResult.Discard(reason = "no-aeropuerto")
        val pickupMeters = explicitPickupMeters ?: labeledPickup ?: firstDistance
            ?: return QuickAirportResult.Discard(reason = "sin-distancia-recogida")

        if (pickupMeters > ceiling) {
            val labelKm = if (ceiling == RuleConfig.AIRPORT_DEFAULT_MAX_PICKUP_METERS) "3.5 km" else "4 km"
            return QuickAirportResult.Discard(
                reason = "fuera de $labelKm",
                pickupMeters = pickupMeters
            )
        }

        val offerHash = buildOfferHash(keyword, pickupMeters, matchedTextNorm)
        return QuickAirportResult.Accept(
            offerHash = offerHash,
            matchedKeyword = keyword,
            pickupMeters = pickupMeters,
            ceilingMeters = ceiling
        )
    }

    /** Hash determinístico compacto para candado anti-doble-clic por oferta. */
    fun buildOfferHash(keyword: String, pickupMeters: Int, normalizedDest: String): String {
        val bucket = (pickupMeters / 50) * 50
        val raw = "aero|$keyword|$bucket|${normalizedDest.take(28)}"
        return Integer.toHexString(raw.hashCode())
    }

    /**
     * Evalúa coincidencia rápida local de aeropuerto cuando [RuleConfig.onlyAirportModeEnabled] está activo.
     * Retorna null únicamente cuando no aplica fast-path (modo normal).
     */
    fun evaluateIfAirportMode(
        offer: TripOffer,
        config: RuleConfig,
        extraAirportKeywords: Set<String> = emptySet()
    ): RuleDecision? {
        if (!config.onlyAirportModeEnabled) return null

        val ceiling = config.effectiveAirportPickupCeiling()
        val pickupNorm = DistanceNormalizer.normalizeZoneText(offer.pickupZoneText)
        val destNorm = DistanceNormalizer.normalizeZoneText(offer.destinationText)
        val trace = mutableListOf(
            "Fast-path Solo Aeropuerto activo (techo=${DistanceNormalizer.formatMeters(ceiling)}, sin bloqueo por monto).",
            "Entrada: recogida=${DistanceNormalizer.formatMeters(offer.pickupDistanceMeters)}, " +
                "viaje=${DistanceNormalizer.formatMeters(offer.tripDistanceMeters)}, " +
                "total=${DistanceNormalizer.formatMeters(offer.totalDistanceMeters)}, " +
                "tarifa=${DistanceNormalizer.formatCop(offer.fareCop)}"
        )

        // Seguridad: zonas bloqueadas siempre tienen prioridad.
        val blockedMatch = config.blockedZones.firstOrNull { zone ->
            val key = DistanceNormalizer.normalizeZoneText(zone)
            key.isNotEmpty() && (pickupNorm.contains(key) || destNorm.contains(key))
        }
        if (blockedMatch != null) {
            trace.add("ZONA BLOQUEADA '$blockedMatch': descarte inmediato incluso en Solo Aeropuerto.")
            return RuleDecision(
                type = DecisionType.REJECT,
                ruleCode = "BLOCKED_ZONE",
                summary = "Descartado: zona bloqueada '$blockedMatch'",
                effectiveMaxPickupMeters = ceiling,
                trace = trace
            )
        }

        val matchesAirport = isAirportDestination(offer.destinationText, extraAirportKeywords)
        if (!matchesAirport) {
            trace.add("No coincide con destino aeropuerto — omitido por modo Solo Aeropuerto.")
            return RuleDecision(
                type = DecisionType.REJECT,
                ruleCode = "AIRPORT_ONLY_NON_AIRPORT",
                summary = "no-aeropuerto",
                effectiveMaxPickupMeters = ceiling,
                trace = trace
            )
        }

        if (offer.pickupDistanceMeters > ceiling) {
            val labelKm = if (ceiling == RuleConfig.AIRPORT_DEFAULT_MAX_PICKUP_METERS) "3.5 km" else "4 km"
            trace.add(
                "Recogida ${DistanceNormalizer.formatMeters(offer.pickupDistanceMeters)} supera techo " +
                    "aeropuerto de $labelKm."
            )
            return RuleDecision(
                type = DecisionType.REJECT,
                ruleCode = "AIRPORT_CEILING_EXCEEDED",
                summary = "fuera de $labelKm",
                matchedPriorityZone = "aeropuerto",
                effectiveMaxPickupMeters = ceiling,
                trace = trace
            )
        }

        trace.add(
            "FAST-PATH OK: aeropuerto + recogida <= ${DistanceNormalizer.formatMeters(ceiling)}. " +
                "Sin filtro de modalidad, sin bloqueo por precio y cero contraoferta."
        )
        return RuleDecision(
            type = DecisionType.ACCEPT_DIRECT,
            ruleCode = "AIRPORT_FAST_PATH_ACCEPT",
            summary = "Caza rápida aeropuerto: ${DistanceNormalizer.formatMeters(offer.pickupDistanceMeters)}",
            matchedPriorityZone = "aeropuerto",
            effectiveMaxPickupMeters = ceiling,
            suggestedCounterOfferCop = null,
            trace = trace
        )
    }
}

/**
 * Candado anti-doble-aceptación y deduplicador por ID/hash de oferta con TTL.
 * Thread-safe para evitar condiciones de carrera ante ráfagas de eventos de accesibilidad.
 */
class OfferDedupeAndAcceptLock(
    private val dedupeTtlMs: Long = 5_000L,
    private val acceptLockPerOfferMs: Long = 12_000L,
    private val globalAcceptCooldownMs: Long = 1_800L,
    private val maxEntries: Int = 128
) {
    private val seenOffers = ConcurrentHashMap<String, Long>()
    private val acceptedOffers = ConcurrentHashMap<String, Long>()

    @Volatile
    private var lastGlobalAcceptTimestampMs: Long = 0L

    /**
     * Retorna true si esta oferta [offerId] debe procesarse (no ha sido vista dentro del TTL).
     */
    @Synchronized
    fun shouldProcessOffer(offerId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneExpired(seenOffers, nowMs, dedupeTtlMs)
        val lastSeen = seenOffers[offerId]
        if (lastSeen != null && (nowMs - lastSeen) < dedupeTtlMs) {
            return false
        }
        seenOffers[offerId] = nowMs
        return true
    }

    /**
     * Intenta adquirir el candado anti-doble-aceptación para [offerId].
     * Retorna true exactamente una vez dentro de la ventana de cooldown por oferta y global.
     */
    @Synchronized
    fun tryAcquireAcceptLock(offerId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneExpired(acceptedOffers, nowMs, acceptLockPerOfferMs)
        val lastForOffer = acceptedOffers[offerId]
        if (lastForOffer != null && (nowMs - lastForOffer) < acceptLockPerOfferMs) {
            return false
        }
        if (lastGlobalAcceptTimestampMs > 0L && (nowMs - lastGlobalAcceptTimestampMs) < globalAcceptCooldownMs) {
            return false
        }
        acceptedOffers[offerId] = nowMs
        lastGlobalAcceptTimestampMs = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        seenOffers.clear()
        acceptedOffers.clear()
        lastGlobalAcceptTimestampMs = 0L
    }

    private fun pruneExpired(map: ConcurrentHashMap<String, Long>, nowMs: Long, ttlMs: Long) {
        val iterator = map.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMs - entry.value >= ttlMs) {
                iterator.remove()
            }
        }
        if (map.size > maxEntries) {
            val oldest = map.entries.sortedBy { it.value }.take(map.size - maxEntries)
            oldest.forEach { map.remove(it.key) }
        }
    }
}
