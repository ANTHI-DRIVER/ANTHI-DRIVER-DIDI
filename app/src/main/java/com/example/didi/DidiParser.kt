package com.example.didi

import com.example.rules.DistanceNormalizer
import com.example.rules.TripOffer

/**
 * Representación plana y desacoplada de un nodo capturado por AccessibilityService.
 * Permite probar el parser con pruebas unitarias JVM sin depender del runtime de Android.
 */
data class DidiRawNode(
    val text: String,
    val viewId: String = "",
    val topPx: Int = 0,
    val bottomPx: Int = 0,
    val screenHeightPx: Int = 2400
) {
    val centerYRatio: Float
        get() = if (screenHeightPx > 0) {
            ((topPx + bottomPx) / 2f) / screenHeightPx.toFloat()
        } else {
            0.5f
        }
}

enum class DidiCardVariant(val label: String) {
    /** Lista / Centro de solicitudes (Express, Pon Tu Precio, Nuevo, pago, rating, chips Aceptar). */
    REQUEST_CENTER_LIST("LISTA"),
    /** Emergente directa (monto principal, badges dinámica/bono, tramo 1 y tramo 2). */
    DIRECT_POPUP("EMERGENTE")
}

data class DidiAcceptAction(
    val label: String,
    val amountCop: Int? = null
)

data class DidiCardMetadata(
    val variant: DidiCardVariant = DidiCardVariant.DIRECT_POPUP,
    val modality: String? = null,
    val paymentMethod: String? = null,
    val passengerRating: Double? = null,
    val rentalsCount: Int? = null,
    val dynamicBadges: List<String> = emptyList(),
    val acceptActions: List<DidiAcceptAction> = emptyList()
)

sealed interface DidiParseResult {
    data class ParsedOffer(
        val offer: TripOffer,
        val ignoredBannerLines: List<String>,
        val metadata: DidiCardMetadata = DidiCardMetadata(),
        val isShortTripCandidate: Boolean = offer.tripDistanceMeters <= SHORT_TRIP_THRESHOLD_METERS
    ) : DidiParseResult {
        companion object {
            const val SHORT_TRIP_THRESHOLD_METERS = 1500
        }
    }

    data class IgnoredBannerOrEmpty(
        val reason: String,
        val ignoredLines: List<String>
    ) : DidiParseResult

    data class ForeignScreenDetected(
        val triggerKeyword: String
    ) : DidiParseResult
}

/**
 * Parser aislado exclusivo para DiDi Conductor.
 *
 * Responsabilidades:
 * 1. Detectar pantallas ajenas para recuperación segura con GLOBAL_ACTION_BACK.
 * 2. Ignorar franjas/banners superiores (logros, promociones, saldo bajo) por keyword y zona segura.
 * 3. Extraer y normalizar estrictamente `distancia_recogida`, `distancia_viaje`, tarifa COP,
 *    número de paradas y texto de origen/destino.
 */
class DidiParser(
    private val profile: DidiCalibrationProfile = DidiCalibrationProfile()
) {
    private val stopsNumberRegex = Regex("""(\d+)\s*paradas?""", RegexOption.IGNORE_CASE)
    private val pickupHintRegex = Regex("""(recogida|recoger|hasta el pasajero|tramo\s*1|a\s+\d)""", RegexOption.IGNORE_CASE)
    private val tripHintRegex = Regex("""(viaje|recorrido|destino|trayecto|tramo\s*2)""", RegexOption.IGNORE_CASE)
    private val ratingRegex = Regex("""(?<![\d.,])([1-5][.,]\d{1,2})(?![\d.,])(?:\s*(?:★|estrellas?))?""")
    private val rentalsRegex = Regex("""(\d{1,5})\s*(?:arrendamientos?|viajes?|servicios?)""", RegexOption.IGNORE_CASE)
    private val acceptChipRegex = Regex("""aceptar(?:\s+(?:por\s+)?\$?\s*([\d.,]+))?""", RegexOption.IGNORE_CASE)
    private val surgeMultiplierRegex = Regex("""\b([1-5][.,]\d)\s*x\b""", RegexOption.IGNORE_CASE)
    private val bonusAmountRegex = Regex("""(?:bono|extra)\s*\+?\s*\$?\s*[\d.,]+""", RegexOption.IGNORE_CASE)

    fun parseNodes(
        nodes: List<DidiRawNode>,
        onlyExpressEnabled: Boolean = false,
        ignoreModalityFilter: Boolean = false
    ): DidiParseResult {
        if (nodes.isEmpty()) {
            return DidiParseResult.IgnoredBannerOrEmpty("Sin nodos visibles", emptyList())
        }

        // 1. Verificar si se abrió una pantalla ajena (para recuperación con GLOBAL_ACTION_BACK)
        for (node in nodes) {
            val normalized = DistanceNormalizer.normalizeZoneText(node.text)
            val foreignMatch = profile.foreignScreenKeywords.firstOrNull { keyword ->
                normalized.contains(DistanceNormalizer.normalizeZoneText(keyword))
            }
            if (foreignMatch != null) {
                return DidiParseResult.ForeignScreenDetected(foreignMatch)
            }
        }

        // 2. Filtrar franjas/banners superiores, overlays ajenos y nodos fuera de zona segura
        val ignoredLines = mutableListOf<String>()
        val safeNodes = mutableListOf<DidiRawNode>()

        for (node in nodes) {
            val rawText = node.text.trim()
            if (rawText.isEmpty()) continue
            val normalized = DistanceNormalizer.normalizeZoneText(rawText)

            val isInTopUnsafeStrip = node.bottomPx > 0 && node.centerYRatio < profile.safeScrollTopRatio
            val isInBottomUnsafeStrip = node.bottomPx > 0 && node.centerYRatio > profile.safeScrollBottomRatio
            val isBannerKeyword = profile.bannerNegativeKeywords.any { kw ->
                normalized.contains(DistanceNormalizer.normalizeZoneText(kw))
            }
            val isEmptyStateNode = profile.emptyStateKeywords.any { kw ->
                normalized.contains(DistanceNormalizer.normalizeZoneText(kw))
            }

            if (isInTopUnsafeStrip || isInBottomUnsafeStrip || isBannerKeyword || isEmptyStateNode) {
                ignoredLines.add(rawText)
            } else {
                safeNodes.add(node)
            }
        }

        if (safeNodes.isEmpty()) {
            val hasEmptyState = ignoredLines.any { line ->
                val norm = DistanceNormalizer.normalizeZoneText(line)
                profile.emptyStateKeywords.any { kw -> norm.contains(DistanceNormalizer.normalizeZoneText(kw)) }
            }
            val reason = if (hasEmptyState) {
                "Estado vacío ignorado (sin demanda / botón Actualizar)"
            } else {
                "Solo se detectaron franjas/banners u overlays ajenos ignorados"
            }
            return DidiParseResult.IgnoredBannerOrEmpty(
                reason = reason,
                ignoredLines = ignoredLines
            )
        }

        // 3. Extraer metadatos específicos de ambas variantes
        val modality = extractModality(safeNodes)
        if (!ignoreModalityFilter && onlyExpressEnabled && modality == "Pon Tu Precio") {
            return DidiParseResult.IgnoredBannerOrEmpty(
                reason = "SKIP_PON_TU_PRECIO: omitida tarjeta Pon Tu Precio (Solo Express activo)",
                ignoredLines = ignoredLines
            )
        }
        val paymentMethod = extractPaymentMethod(safeNodes)
        val passengerRating = extractRating(safeNodes)
        val rentalsCount = extractRentalsCount(safeNodes)
        val acceptActions = extractAcceptActions(safeNodes)
        val dynamicBadges = extractDynamicBadges(safeNodes)

        // Determinar variante: Lista / Centro de solicitudes vs Emergente directa
        val variant = if (
            modality != null ||
            paymentMethod != null ||
            rentalsCount != null ||
            acceptActions.size > 1 ||
            acceptActions.any { it.amountCop != null }
        ) {
            DidiCardVariant.REQUEST_CENTER_LIST
        } else {
            DidiCardVariant.DIRECT_POPUP
        }

        // 4. Extraer tarifa principal (priorizando nodo de monto sobre chip Aceptar <monto>) y distancias tramo 1 / tramo 2
        val fareCop = extractById(safeNodes, profile.fareViewId)?.let { DistanceNormalizer.parseFareCop(it) }
            ?: safeNodes.firstNotNullOfOrNull { node ->
                if (bonusAmountRegex.containsMatchIn(node.text) || acceptChipRegex.containsMatchIn(node.text)) null
                else DistanceNormalizer.parseFareCop(node.text)
            }
            ?: acceptActions.firstNotNullOfOrNull { it.amountCop }

        val explicitPickup = extractById(safeNodes, profile.pickupDistanceViewId)
            ?.let { DistanceNormalizer.parseToMeters(it) }
        val explicitTrip = extractById(safeNodes, profile.tripDistanceViewId)
            ?.let { DistanceNormalizer.parseToMeters(it) }

        val (pickupMeters, tripMeters) = if (explicitPickup != null && explicitTrip != null) {
            explicitPickup to explicitTrip
        } else {
            resolveDistancesFromText(safeNodes)
        }

        if (fareCop == null || pickupMeters == null || tripMeters == null) {
            return DidiParseResult.IgnoredBannerOrEmpty(
                reason = "Tarjeta incompleta o sin demanda (${variant.label}: tarifa=$fareCop, tramo1_recogida=$pickupMeters, tramo2_viaje=$tripMeters)",
                ignoredLines = ignoredLines
            )
        }

        // 5. Detección de múltiples paradas (2+ paradas)
        val stopsCount = detectStopsCount(safeNodes)

        // 6. Extracción de origen y destino (evitando botones Aceptar y badges)
        val pickupZone = extractById(safeNodes, profile.pickupAddressViewId).orEmpty()
        val destinationZone = extractById(safeNodes, profile.destinationAddressViewId)
            ?: safeNodes.lastOrNull { node ->
                val text = node.text.trim()
                val norm = DistanceNormalizer.normalizeZoneText(text)
                text.length >= 4 &&
                    DistanceNormalizer.parseFareCop(text) == null &&
                    DistanceNormalizer.parseToMeters(text) == null &&
                    !acceptChipRegex.containsMatchIn(text) &&
                    !surgeMultiplierRegex.containsMatchIn(text) &&
                    profile.modalityKeywords.none { norm == DistanceNormalizer.normalizeZoneText(it) } &&
                    profile.paymentKeywords.none { norm == DistanceNormalizer.normalizeZoneText(it) }
            }?.text.orEmpty()

        val metadata = DidiCardMetadata(
            variant = variant,
            modality = modality,
            paymentMethod = paymentMethod,
            passengerRating = passengerRating,
            rentalsCount = rentalsCount,
            dynamicBadges = dynamicBadges,
            acceptActions = acceptActions
        )

        val acceptAmounts = acceptActions.mapNotNull { it.amountCop }.distinct().sortedDescending()
        val normalizedDestKey = DistanceNormalizer.normalizeZoneText(destinationZone).take(32)
        val deterministicOfferId = "${variant.name}_${modality.orEmpty()}_${fareCop}_${pickupMeters}_${tripMeters}_${stopsCount}_$normalizedDestKey"

        return DidiParseResult.ParsedOffer(
            offer = TripOffer(
                id = deterministicOfferId,
                pickupDistanceMeters = pickupMeters,
                tripDistanceMeters = tripMeters,
                fareCop = fareCop,
                stopsCount = stopsCount,
                pickupZoneText = pickupZone,
                destinationText = destinationZone,
                availableAcceptAmountsCop = acceptAmounts,
                sourceLabel = "DiDi ${variant.label}${modality?.let { " · $it" }.orEmpty()}"
            ),
            ignoredBannerLines = ignoredLines,
            metadata = metadata,
            isShortTripCandidate = tripMeters <= DidiParseResult.ParsedOffer.SHORT_TRIP_THRESHOLD_METERS
        )
    }

    /**
     * Conveniencia para probar texto crudo pegado en la pantalla de calibración.
     */
    fun parsePlainTextLines(
        lines: List<String>,
        onlyExpressEnabled: Boolean = false,
        ignoreModalityFilter: Boolean = false
    ): DidiParseResult {
        val fakeNodes = lines.mapIndexed { idx, line ->
            DidiRawNode(
                text = line,
                topPx = 600 + (idx * 90),
                bottomPx = 680 + (idx * 90),
                screenHeightPx = 2400
            )
        }
        return parseNodes(
            nodes = fakeNodes,
            onlyExpressEnabled = onlyExpressEnabled,
            ignoreModalityFilter = ignoreModalityFilter
        )
    }

    private fun extractById(nodes: List<DidiRawNode>, targetId: String): String? {
        if (targetId.isBlank() || targetId.startsWith("TODO_CALIB_")) return null
        return nodes.firstOrNull { it.viewId == targetId || it.viewId.endsWith("/$targetId") }?.text
    }

    private fun resolveDistancesFromText(nodes: List<DidiRawNode>): Pair<Int?, Int?> {
        var pickup: Int? = null
        var trip: Int? = null
        val fallbackQueue = mutableListOf<Int>()

        for (node in nodes) {
            val found = DistanceNormalizer.extractAllMeters(node.text)
            if (found.isEmpty()) continue
            val isPickupLabeled = pickupHintRegex.containsMatchIn(node.text)
            val isTripLabeled = tripHintRegex.containsMatchIn(node.text)

            when {
                isPickupLabeled && pickup == null -> pickup = found.first()
                isTripLabeled && trip == null -> trip = found.first()
                else -> fallbackQueue.addAll(found)
            }
        }

        // En tarjetas típicas de apps de transporte: 1ra distancia = recogida, 2da distancia = viaje
        if (pickup == null && fallbackQueue.isNotEmpty()) {
            pickup = fallbackQueue.removeAt(0)
        }
        if (trip == null && fallbackQueue.isNotEmpty()) {
            trip = fallbackQueue.removeAt(0)
        }
        return pickup to trip
    }

    private fun detectStopsCount(nodes: List<DidiRawNode>): Int {
        val explicitBadge = extractById(nodes, profile.stopsBadgeViewId)
        val textsToCheck = buildList {
            if (!explicitBadge.isNullOrBlank()) add(explicitBadge)
            nodes.forEach { add(it.text) }
        }
        for (text in textsToCheck) {
            stopsNumberRegex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { count ->
                if (count >= 2) return count
            }
            val norm = DistanceNormalizer.normalizeZoneText(text)
            if (profile.multiStopKeywords.any { kw -> norm.contains(DistanceNormalizer.normalizeZoneText(kw)) }) {
                return 2
            }
        }
        return 1
    }

    private fun extractModality(nodes: List<DidiRawNode>): String? {
        for (node in nodes) {
            val norm = DistanceNormalizer.normalizeZoneText(node.text)
            when {
                norm.contains("pon tu precio") -> return "Pon Tu Precio"
                norm.contains("express") -> return "Express"
                norm == "nuevo" || norm.startsWith("nuevo ") -> return "Nuevo"
            }
        }
        return null
    }

    private fun extractPaymentMethod(nodes: List<DidiRawNode>): String? {
        for (node in nodes) {
            val norm = DistanceNormalizer.normalizeZoneText(node.text)
            when {
                norm.contains("efectivo") -> return "Efectivo"
                norm.contains("tarjeta") -> return "Tarjeta"
            }
        }
        return null
    }

    private fun extractRating(nodes: List<DidiRawNode>): Double? {
        for (node in nodes) {
            val text = node.text.trim()
            if (
                text.contains("km", ignoreCase = true) ||
                text.contains("$") ||
                surgeMultiplierRegex.containsMatchIn(text) ||
                DistanceNormalizer.parseFareCop(text) != null
            ) continue
            val match = ratingRegex.find(text) ?: continue
            val value = match.groupValues[1].replace(",", ".").toDoubleOrNull()
            if (value != null && value in 1.0..5.0) return value
        }
        return null
    }

    private fun extractRentalsCount(nodes: List<DidiRawNode>): Int? {
        for (node in nodes) {
            val match = rentalsRegex.find(node.text) ?: continue
            return match.groupValues[1].toIntOrNull()
        }
        return null
    }

    private fun extractDynamicBadges(nodes: List<DidiRawNode>): List<String> {
        val badges = linkedSetOf<String>()
        for (node in nodes) {
            val text = node.text.trim()
            val norm = DistanceNormalizer.normalizeZoneText(text)
            val hasDynamicKeyword = profile.dynamicBadgeKeywords.any { kw ->
                norm.contains(DistanceNormalizer.normalizeZoneText(kw))
            }
            if (hasDynamicKeyword || surgeMultiplierRegex.containsMatchIn(text) || bonusAmountRegex.containsMatchIn(text)) {
                badges.add(text)
            }
        }
        return badges.toList()
    }

    private fun extractAcceptActions(nodes: List<DidiRawNode>): List<DidiAcceptAction> {
        val actions = mutableListOf<DidiAcceptAction>()
        for (node in nodes) {
            val text = node.text.trim()
            val match = acceptChipRegex.find(text) ?: continue
            val amountStr = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
            val amount = amountStr?.let { DistanceNormalizer.parseFareCop(it) }
            actions.add(DidiAcceptAction(label = text, amountCop = amount))
        }
        return actions
    }
}
