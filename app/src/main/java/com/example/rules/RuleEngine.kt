package com.example.rules

import kotlin.math.ceil

/**
 * Motor de reglas puro y desacoplado de la interfaz.
 *
 * Orden estricto de evaluación:
 * 0. Fast-path local "Solo Aeropuerto" (antes de IA/reglas pesadas):
 *    - Sin bloqueo por monto/precio (no rechaza por no llegar a $55.000 COP).
 *    - Techo 3.500 m (default) o 4.000 m (toggle opcional); nunca > 4.000 m.
 * 1. Zonas bloqueadas (origen o destino) -> REJECT inmediato.
 * 2. Destino prioritario (ej. aeropuerto fuera de Solo Aeropuerto) -> techo <= 4.000 m y escalones de referencia.
 * 3. Techo de recogida normal -> min(2.500, X + 1.000) si hay barrera X, o maxPickupMeters <= 2.500 m.
 *    Corte duro absoluto en 2.500 m fuera de aeropuerto.
 * 4. Servicios con múltiples paradas (2+ paradas) -> anula aceptación directa por km; exige tarifa alta o descarta.
 * 5. Rentabilidad obligatoria con suma total (pickupMeters + tripMeters) y base 2.500 COP/km.
 * 6. Contraoferta inteligente: prioriza mayor valor asignado/permitido en cortos y largos;
 *    descarta sin ofertar únicamente si está muy por debajo del margen (~15%-20%).
 */
class RuleEngine {

    fun evaluate(offer: TripOffer, config: RuleConfig): RuleDecision {
        // 0. Fast-path local de modo Solo Aeropuerto (antes de reglas generales/IA)
        val extraAirportKeys = config.priorityZones
            .filter { DistanceNormalizer.normalizeZoneText(it.keyword).contains("aeropuerto") }
            .map { it.keyword }
            .toSet()
        AirportFastPathMatcher.evaluateIfAirportMode(offer, config, extraAirportKeys)?.let { return it }

        val trace = mutableListOf<String>()
        val pickupNorm = DistanceNormalizer.normalizeZoneText(offer.pickupZoneText)
        val destNorm = DistanceNormalizer.normalizeZoneText(offer.destinationText)
        val totalMeters = offer.totalDistanceMeters
        val targetFareByKm = config.targetFareForTotalMeters(totalMeters)
        val minRatio = config.minCounterOfferRatio()
        val highestAllowedValue = resolveHighestAllowedValue(offer, targetFareByKm)

        trace.add(
            "Entrada: recogida=${DistanceNormalizer.formatMeters(offer.pickupDistanceMeters)}, " +
                "viaje=${DistanceNormalizer.formatMeters(offer.tripDistanceMeters)}, " +
                "total=${DistanceNormalizer.formatMeters(totalMeters)}, " +
                "tarifa=${DistanceNormalizer.formatCop(offer.fareCop)}, " +
                "paradas=${offer.stopsCount}"
        )

        // 1. Zonas bloqueadas primero (origen o destino)
        val blockedMatch = config.blockedZones.firstOrNull { zone ->
            val key = DistanceNormalizer.normalizeZoneText(zone)
            key.isNotEmpty() && (pickupNorm.contains(key) || destNorm.contains(key))
        }
        if (blockedMatch != null) {
            trace.add("ZONA BLOQUEADA detectada: '$blockedMatch'. Descarte inmediato.")
            return RuleDecision(
                type = DecisionType.REJECT,
                ruleCode = "BLOCKED_ZONE",
                summary = "Descartado: coincide con zona bloqueada '$blockedMatch'",
                effectiveMaxPickupMeters = config.effectiveNormalPickupCeiling(),
                trace = trace
            )
        }
        trace.add("Paso 1 OK: sin coincidencia en zonas bloqueadas (${config.blockedZones.size}).")

        // 2. Destino prioritario (en modo normal)
        val priorityRule = config.priorityZones.firstOrNull { rule ->
            val key = DistanceNormalizer.normalizeZoneText(rule.keyword)
            key.isNotEmpty() && destNorm.contains(key)
        }
        val effectivePickupCeiling = if (priorityRule != null) {
            val isAirportRule = DistanceNormalizer.normalizeZoneText(priorityRule.keyword).contains("aeropuerto")
            if (isAirportRule) {
                priorityRule.relaxedMaxPickupMeters.coerceAtMost(config.effectiveAirportPickupCeiling())
            } else {
                priorityRule.relaxedMaxPickupMeters.coerceAtMost(RuleConfig.AIRPORT_EXTENDED_MAX_PICKUP_METERS)
            }
        } else {
            config.effectiveNormalPickupCeiling()
        }

        if (priorityRule != null) {
            trace.add(
                "Paso 2 DESTINO PRIORITARIO '${priorityRule.keyword}': techo=" +
                    "${DistanceNormalizer.formatMeters(effectivePickupCeiling)} " +
                    "(piso=${DistanceNormalizer.formatCop(priorityRule.priorityFloorCop)}, " +
                    "ref=${DistanceNormalizer.formatCop(priorityRule.directAcceptMinCop)})."
            )
        } else {
            val barrierNote = if (config.barrierPickupMeters > 0) {
                " [barrera ${DistanceNormalizer.formatMeters(config.barrierPickupMeters)} + 1 km, máx 2,5 km]"
            } else {
                " [corte duro absoluto 2,5 km]"
            }
            trace.add(
                "Paso 2: destino estándar; tope recogida = " +
                    DistanceNormalizer.formatMeters(effectivePickupCeiling) + barrierNote
            )
        }

        // 3. Validar techo de recogida
        if (offer.pickupDistanceMeters > effectivePickupCeiling) {
            trace.add(
                "Paso 3 REJECT: recogida ${DistanceNormalizer.formatMeters(offer.pickupDistanceMeters)} " +
                    "supera el techo de ${DistanceNormalizer.formatMeters(effectivePickupCeiling)}."
            )
            return RuleDecision(
                type = DecisionType.REJECT,
                ruleCode = if (priorityRule != null) "PRIORITY_PICKUP_EXCEEDED" else "PICKUP_CEILING_EXCEEDED",
                summary = "Omitido: recogida (${DistanceNormalizer.formatMeters(offer.pickupDistanceMeters)}) " +
                    "supera tope de ${DistanceNormalizer.formatMeters(effectivePickupCeiling)}",
                matchedPriorityZone = priorityRule?.keyword,
                effectiveMaxPickupMeters = effectivePickupCeiling,
                trace = trace
            )
        }
        trace.add("Paso 3 OK: recogida dentro del límite permitido.")

        // 4. Servicios con múltiples paradas (2+ paradas)
        if (offer.stopsCount >= 2) {
            trace.add(
                "Paso 4 MÚLTIPLES PARADAS (${offer.stopsCount}): se anula aceptación directa por kilometraje."
            )
            return if (offer.fareCop >= config.multiStopHighFareMinCop) {
                trace.add(
                    "Tarifa ${DistanceNormalizer.formatCop(offer.fareCop)} alcanza mínimo alto " +
                        "(${DistanceNormalizer.formatCop(config.multiStopHighFareMinCop)})."
                )
                RuleDecision(
                    type = DecisionType.REQUIRE_HIGH_FARE,
                    ruleCode = "MULTI_STOP_HIGH_FARE_OK",
                    summary = "${offer.stopsCount} paradas: tarifa alta suficiente — evaluar manualmente",
                    matchedPriorityZone = priorityRule?.keyword,
                    effectiveMaxPickupMeters = effectivePickupCeiling,
                    trace = trace
                )
            } else {
                trace.add(
                    "Tarifa ${DistanceNormalizer.formatCop(offer.fareCop)} < mínimo alto " +
                        "(${DistanceNormalizer.formatCop(config.multiStopHighFareMinCop)}). Descartado."
                )
                RuleDecision(
                    type = DecisionType.REJECT,
                    ruleCode = "MULTI_STOP_LOW_FARE",
                    summary = "Descartado: ${offer.stopsCount} paradas exigen mínimo " +
                        DistanceNormalizer.formatCop(config.multiStopHighFareMinCop),
                    matchedPriorityZone = priorityRule?.keyword,
                    effectiveMaxPickupMeters = effectivePickupCeiling,
                    trace = trace
                )
            }
        }
        trace.add("Paso 4 OK: parada simple (${offer.stopsCount}).")

        // 5. Escalones de destino prioritario en modo normal
        if (priorityRule != null) {
            return when {
                offer.fareCop >= priorityRule.directAcceptMinCop -> {
                    val best = maxOf(highestAllowedValue, offer.fareCop)
                    trace.add(
                        "Paso 5 ACEPTAR DIRECTO (prioritario): " +
                            "${DistanceNormalizer.formatCop(offer.fareCop)} >= ref " +
                            DistanceNormalizer.formatCop(priorityRule.directAcceptMinCop)
                    )
                    RuleDecision(
                        type = DecisionType.ACCEPT_DIRECT,
                        ruleCode = "PRIORITY_DIRECT_ACCEPT",
                        summary = "Destino prioritario '${priorityRule.keyword}': aceptar (${DistanceNormalizer.formatCop(best)})",
                        matchedPriorityZone = priorityRule.keyword,
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        suggestedCounterOfferCop = best,
                        trace = trace
                    )
                }
                offer.fareCop >= priorityRule.priorityFloorCop -> {
                    val best = maxOf(highestAllowedValue, offer.fareCop)
                    trace.add(
                        "Paso 5 ESCALÓN PRIORITARIO: " +
                            "${DistanceNormalizer.formatCop(offer.fareCop)} >= piso " +
                            DistanceNormalizer.formatCop(priorityRule.priorityFloorCop)
                    )
                    RuleDecision(
                        type = DecisionType.ALLOW_PRIORITY_TIER,
                        ruleCode = "PRIORITY_FLOOR_ALLOWED",
                        summary = "Destino '${priorityRule.keyword}' sobre piso prioritario (${DistanceNormalizer.formatCop(offer.fareCop)})",
                        matchedPriorityZone = priorityRule.keyword,
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        suggestedCounterOfferCop = best,
                        trace = trace
                    )
                }
                else -> {
                    trace.add(
                        "Paso 5 REJECT (prioritario): tarifa bajo piso prioritario " +
                            DistanceNormalizer.formatCop(priorityRule.priorityFloorCop)
                    )
                    RuleDecision(
                        type = DecisionType.REJECT,
                        ruleCode = "PRIORITY_BELOW_FLOOR",
                        summary = "Descartado: destino '${priorityRule.keyword}' bajo piso " +
                            DistanceNormalizer.formatCop(priorityRule.priorityFloorCop),
                        matchedPriorityZone = priorityRule.keyword,
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        trace = trace
                    )
                }
            }
        }

        // 6. Servicios cortos de viaje (<= 1,5 km) con suma obligatoria recogida + viaje
        if (offer.tripDistanceMeters <= config.shortTripThresholdMeters) {
            val shortTarget = maxOf(config.shortTripPriorityFareCop, targetFareByKm)
            val shortCounterFloor = (shortTarget * minRatio).toInt()
            trace.add(
                "Paso 6 VIAJE CORTO (${DistanceNormalizer.formatMeters(offer.tripDistanceMeters)} <= " +
                    "${DistanceNormalizer.formatMeters(config.shortTripThresholdMeters)}): " +
                    "total=${DistanceNormalizer.formatMeters(totalMeters)}, " +
                    "objetivo=${DistanceNormalizer.formatCop(shortTarget)}, " +
                    "piso margen=${DistanceNormalizer.formatCop(shortCounterFloor)}, " +
                    "mejor permitido=${DistanceNormalizer.formatCop(highestAllowedValue)}."
            )
            return when {
                offer.fareCop >= config.shortTripPriorityFareCop && offer.fareCop >= targetFareByKm -> {
                    val best = maxOf(highestAllowedValue, offer.fareCop)
                    RuleDecision(
                        type = DecisionType.PRIORITIZE_SHORT_TRIP,
                        ruleCode = "SHORT_TRIP_PRIORITIZED",
                        summary = "Viaje corto prioritario (${DistanceNormalizer.formatMeters(offer.tripDistanceMeters)} · ${DistanceNormalizer.formatCop(best)})",
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        suggestedCounterOfferCop = best,
                        trace = trace
                    )
                }
                offer.fareCop >= shortCounterFloor -> {
                    val suggested = resolveCounterTarget(offer, shortTarget)
                    trace.add(
                        "CONTRAOFERTA corto: oferta dentro del margen (~${config.counterOfferDropMarginPercent}%); " +
                            "se prioriza mayor valor permitido=${DistanceNormalizer.formatCop(suggested)}."
                    )
                    RuleDecision(
                        type = DecisionType.COUNTER_OFFER,
                        ruleCode = "SHORT_TRIP_COUNTER_HIGHEST",
                        summary = "Contraofertar corto: ${DistanceNormalizer.formatCop(suggested)} (oferta ${DistanceNormalizer.formatCop(offer.fareCop)})",
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        suggestedCounterOfferCop = suggested,
                        trace = trace
                    )
                }
                else -> {
                    trace.add(
                        "REJECT viaje corto sin ofertar: ${DistanceNormalizer.formatCop(offer.fareCop)} < " +
                            "${DistanceNormalizer.formatCop(shortCounterFloor)} (muy bajo margen)."
                    )
                    RuleDecision(
                        type = DecisionType.REJECT,
                        ruleCode = "SHORT_TRIP_BELOW_MARGIN",
                        summary = "Descartado sin ofertar: muy bajo margen (${DistanceNormalizer.formatCop(offer.fareCop)})",
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        trace = trace
                    )
                }
            }
        }

        // 7. Evaluación estándar (> 1,5 km) usando suma obligatoria pickup + trip
        val copPerKm = offer.copPerKmTotal
        val standardTarget = maxOf(config.standardMinFareCop, targetFareByKm)
        val counterFloor = (standardTarget * minRatio).toInt()
        trace.add(
            "Paso 7 ESTÁNDAR: total=${DistanceNormalizer.formatMeters(totalMeters)}, " +
                "base=${DistanceNormalizer.formatCop(offer.fareCop)} (objetivo ${DistanceNormalizer.formatCop(standardTarget)}), " +
                "rendimiento=${DistanceNormalizer.formatCop(copPerKm)}/km (min ${DistanceNormalizer.formatCop(config.minCopPerKm)}/km), " +
                "piso contraoferta=${DistanceNormalizer.formatCop(counterFloor)}."
        )

        return when {
            offer.fareCop >= config.standardMinFareCop && copPerKm >= config.minCopPerKm -> {
                val best = maxOf(highestAllowedValue, offer.fareCop)
                trace.add("ACEPTAR DIRECTO: cumple monto base y COP/km total. Valor priorizado=${DistanceNormalizer.formatCop(best)}.")
                RuleDecision(
                    type = DecisionType.ACCEPT_DIRECT,
                    ruleCode = "STANDARD_ACCEPT",
                    summary = "Cumple estándar: ${DistanceNormalizer.formatCop(best)} (${DistanceNormalizer.formatCop(copPerKm)}/km)",
                    effectiveMaxPickupMeters = effectivePickupCeiling,
                    suggestedCounterOfferCop = best,
                    trace = trace
                )
            }
            offer.fareCop >= counterFloor -> {
                val suggested = resolveCounterTarget(offer, standardTarget)
                trace.add(
                    "CONTRAOFERTA estándar: oferta dentro del margen (~${config.counterOfferDropMarginPercent}%); " +
                        "se prioriza mayor valor permitido=${DistanceNormalizer.formatCop(suggested)}."
                )
                RuleDecision(
                    type = DecisionType.COUNTER_OFFER,
                    ruleCode = "STANDARD_COUNTER_HIGHEST",
                    summary = "Contraofertar: ${DistanceNormalizer.formatCop(suggested)} (oferta ${DistanceNormalizer.formatCop(offer.fareCop)})",
                    effectiveMaxPickupMeters = effectivePickupCeiling,
                    suggestedCounterOfferCop = suggested,
                    trace = trace
                )
            }
            else -> {
                trace.add(
                    "REJECT sin ofertar: ${DistanceNormalizer.formatCop(offer.fareCop)} < " +
                        "${DistanceNormalizer.formatCop(counterFloor)} (> ${config.counterOfferDropMarginPercent}% bajo margen)."
                )
                RuleDecision(
                    type = DecisionType.REJECT,
                    ruleCode = "STANDARD_BELOW_MARGIN",
                    summary = "Descartado sin ofertar: muy bajo margen (${DistanceNormalizer.formatCop(copPerKm)}/km)",
                    effectiveMaxPickupMeters = effectivePickupCeiling,
                    trace = trace
                )
            }
        }
    }

    /**
     * Determina el mayor valor asignado/permitido disponible:
     * si DiDi muestra chips (ej. Aceptar $11.500 / $13.000), prioriza siempre el máximo.
     */
    private fun resolveHighestAllowedValue(offer: TripOffer, targetFareByKm: Int): Int {
        val maxChip = offer.maxAvailableAcceptCop
        return if (maxChip != null && maxChip > 0) {
            maxOf(maxChip, offer.fareCop)
        } else {
            maxOf(offer.fareCop, roundUpTo500(targetFareByKm))
        }
    }

    private fun resolveCounterTarget(offer: TripOffer, targetFare: Int): Int {
        val roundedTarget = roundUpTo500(targetFare)
        val maxChip = offer.maxAvailableAcceptCop
        return if (maxChip != null && maxChip > 0) {
            maxOf(maxChip, roundedTarget)
        } else {
            maxOf(offer.fareCop, roundedTarget)
        }
    }

    private fun roundUpTo500(value: Int): Int {
        if (value <= 0) return 0
        return (ceil(value / 500.0) * 500.0).toInt()
    }
}
