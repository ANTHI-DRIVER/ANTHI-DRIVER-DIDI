package com.example.rules

/**
 * Regla de destino prioritario (ej. aeropuerto) que relaja el techo de recogida
 * y aplica escalones propios de tarifa.
 */
data class PriorityZoneRule(
    val id: String,
    val keyword: String,
    val relaxedMaxPickupMeters: Int = 5000,
    val priorityFloorCop: Int = 22000,
    val directAcceptMinCop: Int = 30000
)

/**
 * Configuración completa del motor de reglas ANTHI DRIVER - DiDi.
 * Todos los umbrales de distancia están normalizados estrictamente en metros.
 */
data class RuleConfig(
    /** Techo duro configurable de recogida en metros (default: 2.000 m / 2 km). */
    val maxPickupMeters: Int = 2000,
    /** Límite de viaje corto en metros (default: 1.500 m / 1,5 km). */
    val shortTripThresholdMeters: Int = 1500,
    /** Mejor valor permitido/disponible para priorizar viajes cortos antes de descartar por base bajo. */
    val shortTripPriorityFareCop: Int = 6500,
    /** Monto base estándar mínimo para viajes regulares (> 1,5 km). */
    val standardMinFareCop: Int = 8500,
    /** Tarifa mínima por kilómetro total (recogida + viaje) para aceptación directa. */
    val minCopPerKm: Int = 1800,
    /** Anula aceptación directa por kilometraje en servicios con 2+ paradas. */
    val blockDirectAcceptMultiStop: Boolean = true,
    /** Exige esta tarifa alta para considerar servicios con 2+ paradas. */
    val multiStopHighFareMinCop: Int = 18000,
    /** Lista de zonas bloqueadas (descarte inmediato en origen o destino). */
    val blockedZones: List<String> = emptyList(),
    /** Lista de destinos prioritarios con techo de recogida relajado y escalones propios. */
    val priorityZones: List<PriorityZoneRule> = listOf(
        PriorityZoneRule(
            id = "aeropuerto",
            keyword = "aeropuerto",
            relaxedMaxPickupMeters = 5000,
            priorityFloorCop = 22000,
            directAcceptMinCop = 30000
        )
    )
)

/**
 * Oferta de viaje normalizada proveniente del parser de DiDi o del simulador manual.
 */
data class TripOffer(
    val id: String = "offer_${System.currentTimeMillis()}",
    val pickupDistanceMeters: Int,
    val tripDistanceMeters: Int,
    val fareCop: Int,
    val stopsCount: Int = 1,
    val pickupZoneText: String = "",
    val destinationText: String = "",
    val sourceLabel: String = "DiDi"
) {
    val totalDistanceMeters: Int
        get() = (pickupDistanceMeters + tripDistanceMeters).coerceAtLeast(1)

    val copPerKmTotal: Int
        get() = ((fareCop.toDouble() / totalDistanceMeters.toDouble()) * 1000.0).toInt()
}

enum class DecisionType {
    ACCEPT_DIRECT,
    PRIORITIZE_SHORT_TRIP,
    ALLOW_PRIORITY_TIER,
    REQUIRE_HIGH_FARE,
    REJECT
}

/**
 * Resultado auditable del motor de reglas con traza paso a paso.
 */
data class RuleDecision(
    val type: DecisionType,
    val ruleCode: String,
    val summary: String,
    val matchedPriorityZone: String? = null,
    val effectiveMaxPickupMeters: Int,
    val trace: List<String>
) {
    val isAcceptedOrPrioritized: Boolean
        get() = type == DecisionType.ACCEPT_DIRECT ||
            type == DecisionType.PRIORITIZE_SHORT_TRIP ||
            type == DecisionType.ALLOW_PRIORITY_TIER
}
