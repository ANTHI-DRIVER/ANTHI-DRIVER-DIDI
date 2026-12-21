package com.example.rules

/**
 * Motor de reglas puro y desacoplado de la interfaz de DiDi.
 *
 * Orden estricto de evaluación (heredado de arquitectura inDrive):
 * 1. Zonas bloqueadas (origen o destino) -> REJECT inmediato.
 * 2. Detección de destino prioritario (ej. aeropuerto) -> relaja techo de recogida y activa escalones.
 * 3. Techo de recogida (duro 2.000 m por defecto, o techo relajado si es destino prioritario).
 * 4. Servicios con múltiples paradas (2+ paradas) -> anula aceptación directa por km; exige tarifa alta o descarta.
 * 5. Escalones de destino prioritario (`piso_prioritario` / `aceptar_directo_min`).
 * 6. Servicios cortos de viaje (<= 1,5 km) -> prioriza mejor valor permitido antes de descartar por base bajo.
 * 7. Evaluación estándar por monto base y COP/km total.
 */
class RuleEngine {

    fun evaluate(offer: TripOffer, config: RuleConfig): RuleDecision {
        val trace = mutableListOf<String>()
        val pickupNorm = DistanceNormalizer.normalizeZoneText(offer.pickupZoneText)
        val destNorm = DistanceNormalizer.normalizeZoneText(offer.destinationText)

        trace.add(
            "Entrada: recogida=${DistanceNormalizer.formatMeters(offer.pickupDistanceMeters)}, " +
                "viaje=${DistanceNormalizer.formatMeters(offer.tripDistanceMeters)}, " +
                "tarifa=${DistanceNormalizer.formatCop(offer.fareCop)}, " +
                "paradas=${offer.stopsCount}"
        )

        // 1. Primero descartar zonas bloqueadas (origen o destino)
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
                effectiveMaxPickupMeters = config.maxPickupMeters,
                trace = trace
            )
        }
        trace.add("Paso 1 OK: sin coincidencia en zonas bloqueadas (${config.blockedZones.size}).")

        // 2. Verificar destino prioritario (relaja techo de recogida y activa escalones)
        val priorityRule = config.priorityZones.firstOrNull { rule ->
            val key = DistanceNormalizer.normalizeZoneText(rule.keyword)
            key.isNotEmpty() && destNorm.contains(key)
        }
        val effectivePickupCeiling = priorityRule?.relaxedMaxPickupMeters ?: config.maxPickupMeters

        if (priorityRule != null) {
            trace.add(
                "Paso 2 DESTINO PRIORITARIO '${priorityRule.keyword}': techo recogida relajado a " +
                    "${DistanceNormalizer.formatMeters(effectivePickupCeiling)} " +
                    "(piso=${DistanceNormalizer.formatCop(priorityRule.priorityFloorCop)}, " +
                    "directo=${DistanceNormalizer.formatCop(priorityRule.directAcceptMinCop)})."
            )
        } else {
            trace.add(
                "Paso 2: destino estándar; techo duro de recogida = " +
                    DistanceNormalizer.formatMeters(effectivePickupCeiling)
            )
        }

        // 3. Validar techo de recogida (duro o relajado por destino prioritario)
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

        // 5. Escalones de tarifa para destino prioritario
        if (priorityRule != null) {
            return when {
                offer.fareCop >= priorityRule.directAcceptMinCop -> {
                    trace.add(
                        "Paso 5 ACEPTAR DIRECTO (prioritario): " +
                            "${DistanceNormalizer.formatCop(offer.fareCop)} >= " +
                            DistanceNormalizer.formatCop(priorityRule.directAcceptMinCop)
                    )
                    RuleDecision(
                        type = DecisionType.ACCEPT_DIRECT,
                        ruleCode = "PRIORITY_DIRECT_ACCEPT",
                        summary = "Destino prioritario '${priorityRule.keyword}': aceptar directo (${DistanceNormalizer.formatCop(offer.fareCop)})",
                        matchedPriorityZone = priorityRule.keyword,
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        trace = trace
                    )
                }
                offer.fareCop >= priorityRule.priorityFloorCop -> {
                    trace.add(
                        "Paso 5 ESCALÓN PRIORITARIO: " +
                            "${DistanceNormalizer.formatCop(offer.fareCop)} >= piso " +
                            DistanceNormalizer.formatCop(priorityRule.priorityFloorCop)
                    )
                    RuleDecision(
                        type = DecisionType.ALLOW_PRIORITY_TIER,
                        ruleCode = "PRIORITY_FLOOR_ALLOWED",
                        summary = "Destino '${priorityRule.keyword}' sobre piso prioritario (${DistanceNormalizer.formatCop(priorityRule.priorityFloorCop)})",
                        matchedPriorityZone = priorityRule.keyword,
                        effectiveMaxPickupMeters = effectivePickupCeiling,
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
                        summary = "Descartado: destino '${priorityRule.keyword}' por debajo del piso " +
                            DistanceNormalizer.formatCop(priorityRule.priorityFloorCop),
                        matchedPriorityZone = priorityRule.keyword,
                        effectiveMaxPickupMeters = effectivePickupCeiling,
                        trace = trace
                    )
                }
            }
        }

        // 6. Servicios cortos de viaje (<= 1,5 km): priorizar mejor valor permitido antes de descartar por base bajo
        if (offer.tripDistanceMeters <= config.shortTripThresholdMeters) {
            trace.add(
                "Paso 6 VIAJE CORTO (${DistanceNormalizer.formatMeters(offer.tripDistanceMeters)} <= " +
                    "${DistanceNormalizer.formatMeters(config.shortTripThresholdMeters)}): " +
                    "se evalúa mejor valor permitido antes del monto base estándar."
            )
            return if (offer.fareCop >= config.shortTripPriorityFareCop) {
                trace.add(
                    "OK viaje corto: ${DistanceNormalizer.formatCop(offer.fareCop)} >= " +
                        DistanceNormalizer.formatCop(config.shortTripPriorityFareCop) +
                        " (${DistanceNormalizer.formatCop(offer.copPerKmTotal)}/km)."
                )
                RuleDecision(
                    type = DecisionType.PRIORITIZE_SHORT_TRIP,
                    ruleCode = "SHORT_TRIP_PRIORITIZED",
                    summary = "Viaje corto prioritario (${DistanceNormalizer.formatMeters(offer.tripDistanceMeters)} · ${DistanceNormalizer.formatCop(offer.fareCop)})",
                    effectiveMaxPickupMeters = effectivePickupCeiling,
                    trace = trace
                )
            } else {
                trace.add(
                    "REJECT viaje corto: ${DistanceNormalizer.formatCop(offer.fareCop)} < " +
                        "valor mínimo permitido corto (${DistanceNormalizer.formatCop(config.shortTripPriorityFareCop)})."
                )
                RuleDecision(
                    type = DecisionType.REJECT,
                    ruleCode = "SHORT_TRIP_BELOW_ALLOWED",
                    summary = "Viaje corto descartado: debajo de ${DistanceNormalizer.formatCop(config.shortTripPriorityFareCop)}",
                    effectiveMaxPickupMeters = effectivePickupCeiling,
                    trace = trace
                )
            }
        }

        // 7. Evaluación estándar por monto base y rendimiento COP/km
        val copPerKm = offer.copPerKmTotal
        trace.add(
            "Paso 7 ESTÁNDAR: base=${DistanceNormalizer.formatCop(offer.fareCop)} (min ${DistanceNormalizer.formatCop(config.standardMinFareCop)}), " +
                "rendimiento=${DistanceNormalizer.formatCop(copPerKm)}/km (min ${DistanceNormalizer.formatCop(config.minCopPerKm)}/km)."
        )

        return if (offer.fareCop >= config.standardMinFareCop && copPerKm >= config.minCopPerKm) {
            trace.add("ACEPTAR DIRECTO: cumple monto base y COP/km.")
            RuleDecision(
                type = DecisionType.ACCEPT_DIRECT,
                ruleCode = "STANDARD_ACCEPT",
                summary = "Cumple estándar: ${DistanceNormalizer.formatCop(offer.fareCop)} (${DistanceNormalizer.formatCop(copPerKm)}/km)",
                effectiveMaxPickupMeters = effectivePickupCeiling,
                trace = trace
            )
        } else {
            val missing = if (offer.fareCop < config.standardMinFareCop) {
                "monto base (${DistanceNormalizer.formatCop(config.standardMinFareCop)})"
            } else {
                "rendimiento (${DistanceNormalizer.formatCop(config.minCopPerKm)}/km)"
            }
            trace.add("REJECT estándar: no alcanza $missing.")
            RuleDecision(
                type = DecisionType.REJECT,
                ruleCode = "STANDARD_BELOW_THRESHOLD",
                summary = "Descartado: no alcanza $missing",
                effectiveMaxPickupMeters = effectivePickupCeiling,
                trace = trace
            )
        }
    }
}
