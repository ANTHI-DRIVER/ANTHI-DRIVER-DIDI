package com.example.didi

/**
 * PERFIL DE CALIBRACIÓN AISLADO — DiDi Conductor
 *
 * IMPORTANTE:
 * - NO contiene selectores, viewIds ni textos hardcodeados de inDrive.
 * - Todos los IDs marcados con `TODO_CALIB_` deben ajustarse tras capturar
 *   el árbol de nodos (Layout Inspector / uiautomator dump / video) de la
 *   sábana de servicios real de DiDi Conductor.
 */
data class DidiCalibrationProfile(
    /** Paquetes candidatos de DiDi Conductor (ajustar al paquete exacto del teléfono). */
    val candidatePackages: Set<String> = setOf(
        "com.didiglobal.driver",
        "com.sdu.didi.gsui",
        "com.didi.global.driver"
    ),

    // =========================================================================
    // PUNTOS DE CALIBRACIÓN DE VIEW IDs (placeholders listos para reemplazar)
    // =========================================================================
    /** Contenedor principal de cada tarjeta de viaje en la sábana de DiDi. */
    val cardContainerViewId: String = "TODO_CALIB_DIDI_CARD_CONTAINER",
    /** Campo de tarifa / ganancia estimada mostrada en la tarjeta. */
    val fareViewId: String = "TODO_CALIB_DIDI_FARE",
    /** Campo de distancia de recogida (ir por el pasajero). */
    val pickupDistanceViewId: String = "TODO_CALIB_DIDI_PICKUP_DIST",
    /** Campo de distancia del viaje (recorrido hasta destino). */
    val tripDistanceViewId: String = "TODO_CALIB_DIDI_TRIP_DIST",
    /** Insignia o texto indicador de paradas intermedias (2+ paradas). */
    val stopsBadgeViewId: String = "TODO_CALIB_DIDI_STOPS_BADGE",
    /** Campo de dirección o zona de origen / recogida. */
    val pickupAddressViewId: String = "TODO_CALIB_DIDI_PICKUP_ADDR",
    /** Campo de dirección o zona de destino final. */
    val destinationAddressViewId: String = "TODO_CALIB_DIDI_DEST_ADDR",
    /** Botón de aceptar solicitud en DiDi. */
    val acceptButtonViewId: String = "TODO_CALIB_DIDI_ACCEPT_BTN",
    /** Botón de rechazar / cerrar tarjeta o modal ajeno. */
    val dismissButtonViewId: String = "TODO_CALIB_DIDI_DISMISS_BTN",

    // =========================================================================
    // FILTRO NEGATIVO: BANNERS / FRANJAS SUPERIORES A IGNORAR
    // =========================================================================
    /** Palabras clave que identifican franjas promocionales o de estado en la parte superior. */
    val bannerNegativeKeywords: Set<String> = setOf(
        "logros",
        "logro",
        "promociones",
        "promocion",
        "promo",
        "saldo bajo",
        "recarga",
        "recompensas",
        "desafio",
        "meta diaria",
        "incentivo",
        "billetera",
        "campana",
        "misiones",
        "completa viajes",
        "gana extra",
        "tasa de aceptacion",
        "tasa de cancelacion",
        "en linea",
        "desconectarse",
        "ir al mapa"
    ),

    /** Estados vacíos en la sábana / centro de solicitudes que deben ignorarse sin error. */
    val emptyStateKeywords: Set<String> = setOf(
        "hay poca demanda en tu zona",
        "poca demanda en tu zona",
        "sin solicitudes por ahora",
        "no hay solicitudes",
        "buscando solicitudes",
        "actualizar"
    ),

    // =========================================================================
    // DICCIONARIOS DE TARJETA: LISTA / CENTRO DE SOLICITUDES Y EMERGENTE
    // =========================================================================
    /** Modalidades soportadas en Centro de Solicitudes de DiDi. */
    val modalityKeywords: Set<String> = setOf(
        "pon tu precio",
        "express",
        "nuevo"
    ),

    /** Métodos de pago reconocidos en la tarjeta. */
    val paymentKeywords: Set<String> = setOf(
        "efectivo",
        "tarjeta"
    ),

    /** Etiquetas de dinámica / bono válidas dentro de una tarjeta emergente directa. */
    val dynamicBadgeKeywords: Set<String> = setOf(
        "dinamica",
        "tarifa dinamica",
        "bono",
        "extra",
        "pico"
    ),

    /** Textos base de acción para identificar botones o chips de aceptación. */
    val acceptActionKeywords: Set<String> = setOf(
        "aceptar"
    ),

    // =========================================================================
    // ZONA SEGURA DE SCROLL Y DETECCIÓN DE PANTALLAS AJENAS
    // =========================================================================
    /** Fracción superior ignorada (0.0 a 1.0) para saltar barra de estado y franjas/banners. */
    val safeScrollTopRatio: Float = 0.22f,
    /** Fracción inferior ignorada para evitar tocar barra de navegación / botones del sistema. */
    val safeScrollBottomRatio: Float = 0.88f,

    /** Palabras clave que sugieren una pantalla ajena (chat, billetera, menú, ajustes, perfil). */
    val foreignScreenKeywords: Set<String> = setOf(
        "centro de ayuda",
        "mi billetera",
        "retirar dinero",
        "configuracion de cuenta",
        "tus documentos",
        "historial de ganancias",
        "mensajes con soporte"
    ),

    /** Enfriamiento mínimo entre acciones GLOBAL_ACTION_BACK para evitar bucles. */
    val backRecoveryCooldownMs: Long = 2200L,

    /** Etiquetas textuales candidatas para detectar múltiples paradas en texto plano. */
    val multiStopKeywords: Set<String> = setOf(
        "paradas",
        "parada intermedia",
        "2 paradas",
        "3 paradas",
        "varias paradas",
        "destino intermedio",
        "multi-parada"
    ),

    // =========================================================================
    // FAST-PATH AEROPUERTO, DEDUPLICACIÓN, CANDADO Y REFRESCO CON BACKOFF
    // =========================================================================
    /** Palabras clave de aeropuerto para coincidencia rápida local previa a IA. */
    val airportKeywords: Set<String> = setOf(
        "aeropuerto",
        "el dorado",
        "eldorado",
        "airport",
        "terminal aerea",
        "puente aereo",
        "alcaravan",
        "el alcaravan"
    ),

    /** Intervalo base de refresco continuo de la sábana cuando el escudo está ACTIVO. */
    val refreshBaseIntervalMs: Long = 2200L,
    /** Límite inferior de variación aleatoria (jitter) para refresco anti-expulsión. */
    val refreshMinJitterMs: Long = 1800L,
    /** Límite superior de variación aleatoria (jitter) para refresco anti-expulsión. */
    val refreshMaxJitterMs: Long = 2600L,
    /** Límite máximo de espera ante throttling o estados vacíos repetidos. */
    val refreshMaxBackoffMs: Long = 8000L,
    /** Factor multiplicador suave de backoff. */
    val refreshBackoffMultiplier: Double = 1.4,

    /** Intervalo base en modo Solo Aeropuerto (con jitter moderado). */
    val airportRefreshBaseIntervalMs: Long = 1800L,
    /** Backoff corto máximo en Solo Aeropuerto ante throttling o pantalla cargando. */
    val airportRefreshMaxBackoffMs: Long = 3200L,
    /** Multiplicador de backoff corto para Solo Aeropuerto. */
    val airportRefreshBackoffMultiplier: Double = 1.25,

    /** Pausa de refresco tras detectar toque/scroll manual del conductor (2.5 s). */
    val manualTouchPauseMs: Long = 2500L,
    /** Tiempo mínimo en auto-pausa tras aceptar antes de evaluar retorno a la sábana. */
    val autoPauseMinHoldMs: Long = 3500L,

    /** Palabras que indican carga transitoria para aplicar backoff corto sin saturar. */
    val loadingKeywords: Set<String> = setOf(
        "cargando",
        "buscando",
        "actualizando",
        "conectando"
    ),

    /** Palabras que indican viaje en curso (no reactivar auto-pausa mientras aparezcan). */
    val activeTripKeywords: Set<String> = setOf(
        "en camino al pasajero",
        "llegue al punto",
        "esperando al pasajero",
        "iniciar viaje",
        "finalizar viaje",
        "terminar viaje",
        "dirigete a",
        "navegar"
    ),

    /** Palabras que confirman que el conductor volvió a la pantalla de ofertas/sábana. */
    val offerSheetKeywords: Set<String> = setOf(
        "hay poca demanda en tu zona",
        "sin solicitudes por ahora",
        "no hay solicitudes",
        "buscando solicitudes",
        "pon tu precio",
        "express",
        "aceptar"
    ),

    /** TTL de deduplicación por ID determinístico de oferta. */
    val dedupeTtlMs: Long = 5000L,
    /** Cooldown del candado anti-doble-aceptación por oferta. */
    val acceptLockPerOfferMs: Long = 12000L,
    /** Cooldown global mínimo entre aceptaciones consecutivas. */
    val globalAcceptCooldownMs: Long = 1800L
)
