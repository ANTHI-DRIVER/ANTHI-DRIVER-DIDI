package com.example.rules

/**
 * Regla de destino prioritario (ej. aeropuerto) que aplica techo de recogida
 * y escalones propios de tarifa de referencia.
 */
data class PriorityZoneRule(
    val id: String,
    val keyword: String,
    val relaxedMaxPickupMeters: Int = RuleConfig.AIRPORT_DEFAULT_MAX_PICKUP_METERS,
    val priorityFloorCop: Int = 22000,
    val directAcceptMinCop: Int = RuleConfig.AIRPORT_REFERENCE_FARE_COP
)

/**
 * Configuración completa del motor de reglas ANTHI DRIVER 2.
 * Todos los umbrales de distancia están normalizados estrictamente en metros.
 */
data class RuleConfig(
    /** Rango inicial de búsqueda/recogida en metros (default: 1.000 m / 1 km). */
    val initialPickupMeters: Int = DEFAULT_INITIAL_PICKUP_METERS,
    /** Techo máximo configurable de recogida en modo normal (default: 2.000 m; corte duro <= 2.500 m). */
    val maxPickupMeters: Int = DEFAULT_MAX_PICKUP_METERS,
    /** Barrera opcional X en metros (0 = sin barrera). Con X > 0, tope dinámico = min(2500, X + 1000). */
    val barrierPickupMeters: Int = 0,
    /** Límite de viaje corto en metros (default: 1.500 m / 1,5 km). */
    val shortTripThresholdMeters: Int = DEFAULT_SHORT_TRIP_THRESHOLD_METERS,
    /** Mejor valor permitido/disponible para priorizar viajes cortos antes de descartar por base bajo. */
    val shortTripPriorityFareCop: Int = 6500,
    /** Monto base estándar mínimo para viajes regulares (> 1,5 km). */
    val standardMinFareCop: Int = 8500,
    /** Tarifa base mínima por kilómetro total (recogida + viaje) para rentabilidad (default: 2.500 COP/km). */
    val minCopPerKm: Int = DEFAULT_BASE_COP_PER_KM,
    /** Tarifa fija aeropuerto de referencia (informativa; Solo Aeropuerto NO bloquea por monto). */
    val airportReferenceFareCop: Int = AIRPORT_REFERENCE_FARE_COP,
    /** Margen inferior en % (~15%-20%) por debajo del cual se descarta sin contraofertar. */
    val counterOfferDropMarginPercent: Int = DEFAULT_COUNTER_OFFER_DROP_MARGIN_PERCENT,
    /** Modo "Solo Aeropuerto" (caza rápida sin bloqueo por precio). */
    val onlyAirportModeEnabled: Boolean = false,
    /** Toggle opcional para extender techo de Solo Aeropuerto de 3,5 km a 4 km (apagado por defecto). */
    val airportExtendedCeiling4kmEnabled: Boolean = false,
    /** Anula aceptación directa por kilometraje en servicios con 2+ paradas. */
    val blockDirectAcceptMultiStop: Boolean = true,
    /** Exige esta tarifa alta para considerar servicios con 2+ paradas. */
    val multiStopHighFareMinCop: Int = 18000,
    /** Lista de zonas bloqueadas (descarte inmediato en origen o destino). */
    val blockedZones: List<String> = emptyList(),
    /** Lista de destinos prioritarios con techo de recogida y escalones de referencia. */
    val priorityZones: List<PriorityZoneRule> = listOf(
        PriorityZoneRule(
            id = "aeropuerto",
            keyword = "aeropuerto",
            relaxedMaxPickupMeters = AIRPORT_DEFAULT_MAX_PICKUP_METERS,
            priorityFloorCop = 22000,
            directAcceptMinCop = AIRPORT_REFERENCE_FARE_COP
        )
    )
) {
    /**
     * Tope efectivo de recogida fuera de "Solo Aeropuerto":
     * - Si hay barrera X (> 0): min(2500, X + 1000).
     * - Si no hay barrera: maxPickupMeters acotado al corte duro absoluto de 2500 m.
     */
    fun effectiveNormalPickupCeiling(): Int {
        return if (barrierPickupMeters > 0) {
            minOf(ABSOLUTE_MAX_PICKUP_METERS, barrierPickupMeters + BARRIER_BUFFER_METERS)
        } else {
            maxPickupMeters.coerceIn(MIN_PICKUP_METERS, ABSOLUTE_MAX_PICKUP_METERS)
        }
    }

    /**
     * Tope efectivo de recogida en "Solo Aeropuerto":
     * - 3.500 m por defecto.
     * - 4.000 m si el toggle opcional está activo.
     * - Nunca supera 4.000 m.
     */
    fun effectiveAirportPickupCeiling(): Int {
        return if (airportExtendedCeiling4kmEnabled) {
            AIRPORT_EXTENDED_MAX_PICKUP_METERS
        } else {
            AIRPORT_DEFAULT_MAX_PICKUP_METERS
        }.coerceAtMost(AIRPORT_EXTENDED_MAX_PICKUP_METERS)
    }

    /** Ratio mínimo de la tarifa objetivo para permitir contraoferta (ej. 20% -> 0.80). */
    fun minCounterOfferRatio(): Double {
        val marginPct = counterOfferDropMarginPercent.coerceIn(15, 20)
        return (100 - marginPct) / 100.0
    }

    /** Tarifa objetivo total basada obligatoriamente en (recogida + viaje) * minCopPerKm. */
    fun targetFareForTotalMeters(totalMeters: Int): Int {
        val kmTotal = totalMeters.coerceAtLeast(1) / 1000.0
        return (kmTotal * minCopPerKm).toInt()
    }

    companion object {
        const val MIN_PICKUP_METERS = 500
        const val DEFAULT_INITIAL_PICKUP_METERS = 1000
        const val DEFAULT_MAX_PICKUP_METERS = 2000
        const val ABSOLUTE_MAX_PICKUP_METERS = 2500
        const val BARRIER_BUFFER_METERS = 1000

        const val DEFAULT_SHORT_TRIP_THRESHOLD_METERS = 1500
        const val DEFAULT_BASE_COP_PER_KM = 2500
        const val AIRPORT_REFERENCE_FARE_COP = 55000
        const val DEFAULT_COUNTER_OFFER_DROP_MARGIN_PERCENT = 20

        const val AIRPORT_DEFAULT_MAX_PICKUP_METERS = 3500
        const val AIRPORT_EXTENDED_MAX_PICKUP_METERS = 4000
    }
}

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
    val availableAcceptAmountsCop: List<Int> = emptyList(),
    val sourceLabel: String = "ANTHI 2"
) {
    /** Suma obligatoria de recogida + trayecto para cálculo de rentabilidad. */
    val totalDistanceMeters: Int
        get() = (pickupDistanceMeters + tripDistanceMeters).coerceAtLeast(1)

    /** Rendimiento real en COP/km considerando recogida + viaje. */
    val copPerKmTotal: Int
        get() = ((fareCop.toDouble() / totalDistanceMeters.toDouble()) * 1000.0).toInt()

    /** Mayor valor asignado/permitido disponible en chips de la tarjeta. */
    val maxAvailableAcceptCop: Int?
        get() = availableAcceptAmountsCop.filter { it > 0 }.maxOrNull()
}

enum class DecisionType {
    ACCEPT_DIRECT,
    PRIORITIZE_SHORT_TRIP,
    COUNTER_OFFER,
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
    val suggestedCounterOfferCop: Int? = null,
    val trace: List<String>
) {
    val isAcceptedOrPrioritized: Boolean
        get() = type == DecisionType.ACCEPT_DIRECT ||
            type == DecisionType.PRIORITIZE_SHORT_TRIP ||
            type == DecisionType.ALLOW_PRIORITY_TIER ||
            type == DecisionType.COUNTER_OFFER
}
