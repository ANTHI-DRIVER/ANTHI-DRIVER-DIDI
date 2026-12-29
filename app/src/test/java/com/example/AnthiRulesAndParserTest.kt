package com.example

import com.example.didi.DidiParseResult
import com.example.didi.DidiParser
import com.example.didi.DidiRawNode
import com.example.license.PhoneNormalizer
import com.example.license.PhoneValidationResult
import com.example.license.SharedBackendContract
import com.example.rules.DecisionType
import com.example.rules.DistanceNormalizer
import com.example.rules.RuleConfig
import com.example.rules.RuleEngine
import com.example.rules.TripOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnthiRulesAndParserTest {

    private val engine = RuleEngine()
    private val parser = DidiParser()

    @Test
    fun distanceNormalizer_parsesMetersAndKilometersStrictly() {
        assertEquals(850, DistanceNormalizer.parseToMeters("850 m"))
        assertEquals(2000, DistanceNormalizer.parseToMeters("2.000 m"))
        assertEquals(1500, DistanceNormalizer.parseToMeters("1,5 km"))
        assertEquals(2300, DistanceNormalizer.parseToMeters("2.3 km"))
        assertEquals(14500, DistanceNormalizer.parseFareCop("$ 14.500"))
        assertEquals(32000, DistanceNormalizer.parseFareCop("COP 32,000"))
    }

    @Test
    fun ruleEngine_rejectsWhenPickupExceeds2kmHardCeiling() {
        val offer = TripOffer(
            pickupDistanceMeters = 2150,
            tripDistanceMeters = 3000,
            fareCop = 15000,
            destinationText = "Centro"
        )
        val decision = engine.evaluate(offer, RuleConfig(maxPickupMeters = 2000))
        assertEquals(DecisionType.REJECT, decision.type)
        assertEquals("PICKUP_CEILING_EXCEEDED", decision.ruleCode)
    }

    @Test
    fun ruleEngine_prioritizesShortTripBeforeStandardBaseReject() {
        val offer = TripOffer(
            pickupDistanceMeters = 900,
            tripDistanceMeters = 1200,
            fareCop = 7000, // menor al base estándar (8500), pero válido en viaje corto (6500)
            destinationText = "Plaza"
        )
        val decision = engine.evaluate(offer, RuleConfig())
        assertEquals(DecisionType.PRIORITIZE_SHORT_TRIP, decision.type)
        assertEquals("SHORT_TRIP_PRIORITIZED", decision.ruleCode)
    }

    @Test
    fun ruleEngine_multiStopOverridesDirectAcceptAndRequiresHighFare() {
        val lowMulti = TripOffer(
            pickupDistanceMeters = 800,
            tripDistanceMeters = 3500,
            fareCop = 14000,
            stopsCount = 2,
            destinationText = "Mall"
        )
        val lowDecision = engine.evaluate(lowMulti, RuleConfig(multiStopHighFareMinCop = 18000))
        assertEquals(DecisionType.REJECT, lowDecision.type)
        assertEquals("MULTI_STOP_LOW_FARE", lowDecision.ruleCode)

        val highMulti = lowMulti.copy(fareCop = 22000)
        val highDecision = engine.evaluate(highMulti, RuleConfig(multiStopHighFareMinCop = 18000))
        assertEquals(DecisionType.REQUIRE_HIGH_FARE, highDecision.type)
    }

    @Test
    fun ruleEngine_blockedZoneTakesPrecedenceOverPriorityDestination() {
        val config = RuleConfig(blockedZones = listOf("sector peligroso"))
        val offer = TripOffer(
            pickupDistanceMeters = 1500,
            tripDistanceMeters = 10000,
            fareCop = 38000,
            pickupZoneText = "Sector Peligroso",
            destinationText = "Aeropuerto Internacional"
        )
        val decision = engine.evaluate(offer, config)
        assertEquals(DecisionType.REJECT, decision.type)
        assertEquals("BLOCKED_ZONE", decision.ruleCode)
    }

    @Test
    fun ruleEngine_consolidatedDefaultsAndBarrierDynamicCeiling() {
        val defaults = RuleConfig()
        assertEquals(1000, defaults.initialPickupMeters)
        assertEquals(2000, defaults.maxPickupMeters)
        assertEquals(2500, defaults.minCopPerKm)
        assertEquals(55000, defaults.airportReferenceFareCop)
        assertEquals(2000, defaults.effectiveNormalPickupCeiling())
        assertEquals(3500, defaults.effectiveAirportPickupCeiling())
        assertFalse(defaults.onlyAirportModeEnabled)
        assertFalse(defaults.airportExtendedCeiling4kmEnabled)

        // Barrera X = 1.000 -> min(2500, 1000 + 1000) = 2000
        assertEquals(2000, RuleConfig(barrierPickupMeters = 1000).effectiveNormalPickupCeiling())
        // Barrera X = 1.800 -> min(2500, 1800 + 1000) = 2500 (corte duro absoluto)
        assertEquals(2500, RuleConfig(barrierPickupMeters = 1800).effectiveNormalPickupCeiling())
        // Aunque alguien pase 4.000 m, modo normal nunca supera 2.500 m
        val clamped = engine.evaluate(
            TripOffer(pickupDistanceMeters = 2600, tripDistanceMeters = 3000, fareCop = 20000, destinationText = "Centro"),
            RuleConfig(maxPickupMeters = 4000)
        )
        assertEquals(DecisionType.REJECT, clamped.type)
        assertEquals(2500, clamped.effectiveMaxPickupMeters)
    }

    @Test
    fun ruleEngine_counterOfferPrioritizesHighestValueAndRejectsFarBelowMargin() {
        // total = 2000 + 4000 = 6000 m -> objetivo = 6 * 2500 = 15000 COP; piso 20% = 12000 COP
        val counterable = TripOffer(
            pickupDistanceMeters = 2000,
            tripDistanceMeters = 4000,
            fareCop = 12500,
            destinationText = "Centro",
            availableAcceptAmountsCop = listOf(15500, 12500, 14000)
        )
        val counterDecision = engine.evaluate(counterable, RuleConfig())
        assertEquals(DecisionType.COUNTER_OFFER, counterDecision.type)
        assertEquals(15500, counterDecision.suggestedCounterOfferCop)

        // Muy por debajo del margen (< 12000 COP) -> descarta sin ofertar
        val tooLow = counterable.copy(fareCop = 10000, availableAcceptAmountsCop = emptyList())
        val rejectDecision = engine.evaluate(tooLow, RuleConfig())
        assertEquals(DecisionType.REJECT, rejectDecision.type)
        assertEquals("STANDARD_BELOW_MARGIN", rejectDecision.ruleCode)
    }

    @Test
    fun ruleEngine_soloAeropuertoFastPathHasNoPriceBlockAndEnforces3500Or4000Cap() {
        val lowPriceAirport = TripOffer(
            id = "aero_1",
            pickupDistanceMeters = 3400,
            tripDistanceMeters = 12000,
            fareCop = 18000, // muy debajo de $55.000: NO debe bloquearse en Solo Aeropuerto
            destinationText = "Aeropuerto El Dorado"
        )
        val defaultAeroConfig = RuleConfig(onlyAirportModeEnabled = true)
        val okDefault = engine.evaluate(lowPriceAirport, defaultAeroConfig)
        assertEquals(DecisionType.ACCEPT_DIRECT, okDefault.type)
        assertEquals("AIRPORT_FAST_PATH_ACCEPT", okDefault.ruleCode)
        assertEquals(3500, okDefault.effectiveMaxPickupMeters)
        assertEquals(null, okDefault.suggestedCounterOfferCop)

        // 3.800 m se rechaza con default 3,5 km, pero se acepta con toggle opcional 4 km
        val farAirport = lowPriceAirport.copy(pickupDistanceMeters = 3800)
        val rejected3500 = engine.evaluate(farAirport, defaultAeroConfig)
        assertEquals(DecisionType.REJECT, rejected3500.type)
        assertEquals("AIRPORT_CEILING_EXCEEDED", rejected3500.ruleCode)

        val extendedConfig = defaultAeroConfig.copy(airportExtendedCeiling4kmEnabled = true)
        val ok4000 = engine.evaluate(farAirport, extendedConfig)
        assertEquals(DecisionType.ACCEPT_DIRECT, ok4000.type)
        assertEquals(4000, ok4000.effectiveMaxPickupMeters)

        // Nunca > 4.000 m incluso con toggle extendido
        val over4000 = engine.evaluate(lowPriceAirport.copy(pickupDistanceMeters = 4100), extendedConfig)
        assertEquals(DecisionType.REJECT, over4000.type)

        // No aeropuerto se descarta rápido en modo Solo Aeropuerto
        val nonAirport = engine.evaluate(lowPriceAirport.copy(destinationText = "Centro"), defaultAeroConfig)
        assertEquals(DecisionType.REJECT, nonAirport.type)
        assertEquals("AIRPORT_ONLY_NON_AIRPORT", nonAirport.ruleCode)
    }

    @Test
    fun ruleEngine_normalModeAirportUses3500CapAnd55000Reference() {
        val floorOffer = TripOffer(
            pickupDistanceMeters = 3400,
            tripDistanceMeters = 11000,
            fareCop = 25000,
            destinationText = "Aeropuerto El Dorado"
        )
        val floorDecision = engine.evaluate(floorOffer, RuleConfig())
        assertEquals(DecisionType.ALLOW_PRIORITY_TIER, floorDecision.type)
        assertEquals(3500, floorDecision.effectiveMaxPickupMeters)

        val directDecision = engine.evaluate(floorOffer.copy(fareCop = 55000), RuleConfig())
        assertEquals(DecisionType.ACCEPT_DIRECT, directDecision.type)
        assertEquals("PRIORITY_DIRECT_ACCEPT", directDecision.ruleCode)
    }

    @Test
    fun offerGuard_deduplicatesAndPreventsDoubleAccept() {
        val guard = com.example.rules.OfferDedupeAndAcceptLock(
            dedupeTtlMs = 5000L,
            acceptLockPerOfferMs = 12000L,
            globalAcceptCooldownMs = 1800L
        )
        assertTrue(guard.shouldProcessOffer("id_1", nowMs = 1000L))
        assertFalse(guard.shouldProcessOffer("id_1", nowMs = 2000L))
        assertTrue(guard.shouldProcessOffer("id_1", nowMs = 7000L))

        assertTrue(guard.tryAcquireAcceptLock("id_1", nowMs = 10000L))
        assertFalse(guard.tryAcquireAcceptLock("id_1", nowMs = 11000L))
        assertFalse(guard.tryAcquireAcceptLock("id_2", nowMs = 11000L)) // cooldown global
        assertTrue(guard.tryAcquireAcceptLock("id_2", nowMs = 12500L))
        assertFalse(guard.tryAcquireAcceptLock("id_1", nowMs = 15000L)) // cooldown por oferta
        assertTrue(guard.tryAcquireAcceptLock("id_1", nowMs = 23000L))
    }

    @Test
    fun airportFastPath_firstCycleIgnoresFareAndReportsExactDiscardReasons() {
        val aeroConfig = RuleConfig(onlyAirportModeEnabled = true)

        // Sin tarifa ni distancia de viaje: aún así acepta en el primer ciclo si coincide aeropuerto y <= 3.5 km
        val firstCycleOk = com.example.rules.AirportFastPathMatcher.evaluateFirstCycle(
            safeTexts = listOf("Recogida: 2,4 km", "Terminal Aérea · Puente Aéreo"),
            explicitPickupMeters = null,
            config = aeroConfig
        )
        assertTrue(firstCycleOk is com.example.rules.QuickAirportResult.Accept)
        val accept = firstCycleOk as com.example.rules.QuickAirportResult.Accept
        assertEquals(2400, accept.pickupMeters)
        assertEquals(3500, accept.ceilingMeters)
        assertTrue(accept.offerHash.isNotBlank())

        // Fuera de 3.5 km -> motivo exacto
        val tooFar = com.example.rules.AirportFastPathMatcher.evaluateFirstCycle(
            safeTexts = listOf("Recogida: 3,7 km", "Aeropuerto El Dorado"),
            explicitPickupMeters = null,
            config = aeroConfig
        ) as com.example.rules.QuickAirportResult.Discard
        assertEquals("fuera de 3.5 km", tooFar.reason)

        // No-aeropuerto -> motivo exacto
        val nonAirport = com.example.rules.AirportFastPathMatcher.evaluateFirstCycle(
            safeTexts = listOf("1,1 km", "Centro Comercial"),
            explicitPickupMeters = null,
            config = aeroConfig
        ) as com.example.rules.QuickAirportResult.Discard
        assertEquals("no-aeropuerto", nonAirport.reason)
    }

    @Test
    fun didiAccessibilityService_naturalTapStaysInsideBoundsAndJitterIsBounded() {
        val rng = kotlin.random.Random(42)
        repeat(100) {
            val (x, y) = com.example.didi.DidiAccessibilityService.computeNaturalTapPoint(
                left = 100,
                top = 800,
                right = 500,
                bottom = 920,
                random = rng
            )
            assertTrue("x=$x out of bounds", x in 104f..496f)
            assertTrue("y=$y out of bounds", y in 804f..916f)

            val normalDelay = com.example.didi.DidiAccessibilityService.computeJitteredDelayMs(
                baseDelayMs = 2200L,
                minJitterMs = 1800L,
                maxJitterMs = 2600L,
                random = rng
            )
            assertTrue("normalDelay=$normalDelay out of 1800..2600ms", normalDelay in 1800L..2600L)

            val airportDelay = com.example.didi.DidiAccessibilityService.computeJitteredDelayMs(
                baseDelayMs = 1800L,
                minJitterMs = 1800L,
                maxJitterMs = 2600L,
                random = rng
            )
            assertTrue("airportDelay=$airportDelay out of 1800..2600ms", airportDelay in 1800L..2600L)

            val backoffDelay = com.example.didi.DidiAccessibilityService.computeJitteredDelayMs(
                baseDelayMs = 4000L,
                minJitterMs = 1800L,
                maxJitterMs = 2600L,
                random = rng
            )
            assertTrue("backoffDelay=$backoffDelay out of 3600..4600ms", backoffDelay in 3600L..4600L)
        }
    }

    @Test
    fun didiAccessibilityService_isOfferSheetReturnDetectsSheetAndBlocksActiveTrip() {
        val profile = com.example.didi.DidiCalibrationProfile()
        val offerNorm = profile.offerSheetKeywords.map { DistanceNormalizer.normalizeZoneText(it) }
        val activeTripNorm = profile.activeTripKeywords.map { DistanceNormalizer.normalizeZoneText(it) }

        assertTrue(
            com.example.didi.DidiAccessibilityService.isOfferSheetReturn(
                texts = listOf("Hay poca demanda en tu zona"),
                offerKeywordsNorm = offerNorm,
                activeTripKeywordsNorm = activeTripNorm
            )
        )
        assertTrue(
            com.example.didi.DidiAccessibilityService.isOfferSheetReturn(
                texts = listOf("Express", "$ 14.500", "Aceptar"),
                offerKeywordsNorm = offerNorm,
                activeTripKeywordsNorm = activeTripNorm
            )
        )
        assertFalse(
            com.example.didi.DidiAccessibilityService.isOfferSheetReturn(
                texts = listOf("En camino al pasajero", "Navegar"),
                offerKeywordsNorm = offerNorm,
                activeTripKeywordsNorm = activeTripNorm
            )
        )
        assertFalse(
            com.example.didi.DidiAccessibilityService.isOfferSheetReturn(
                texts = listOf("Iniciar viaje", "Express"),
                offerKeywordsNorm = offerNorm,
                activeTripKeywordsNorm = activeTripNorm
            )
        )
        assertFalse(
            com.example.didi.DidiAccessibilityService.isOfferSheetReturn(
                texts = emptyList(),
                offerKeywordsNorm = offerNorm,
                activeTripKeywordsNorm = activeTripNorm
            )
        )
    }

    @Test
    fun overlayStateBus_autoPauseDoesNotOverrideManualPause() {
        com.example.overlay.OverlayStateBus.setEngineActive(true)
        com.example.overlay.OverlayStateBus.enterAutoPause("Viaje tomado")
        assertFalse(com.example.overlay.OverlayStateBus.state.value.isEngineActive)
        assertTrue(com.example.overlay.OverlayStateBus.state.value.isAutoPaused)

        com.example.overlay.OverlayStateBus.resumeFromAutoPause("Sábana detectada")
        assertTrue(com.example.overlay.OverlayStateBus.state.value.isEngineActive)
        assertFalse(com.example.overlay.OverlayStateBus.state.value.isAutoPaused)

        // Pausa manual nunca debe reactivarse automáticamente
        com.example.overlay.OverlayStateBus.setEngineActive(false)
        com.example.overlay.OverlayStateBus.resumeFromAutoPause("Sábana detectada")
        assertFalse(com.example.overlay.OverlayStateBus.state.value.isEngineActive)
        assertFalse(com.example.overlay.OverlayStateBus.state.value.isAutoPaused)

        // Toggle manual desde auto-pausa limpia bandera y activa
        com.example.overlay.OverlayStateBus.enterAutoPause("Viaje tomado")
        com.example.overlay.OverlayStateBus.toggleEngineActive()
        assertTrue(com.example.overlay.OverlayStateBus.state.value.isEngineActive)
        assertFalse(com.example.overlay.OverlayStateBus.state.value.isAutoPaused)
    }

    @Test
    fun didiParser_filtersTopBannersAndExtractsTripOffer() {
        val nodes = listOf(
            DidiRawNode("Logros: gana bono extra hoy", topPx = 100, bottomPx = 180, screenHeightPx = 2400),
            DidiRawNode("Saldo bajo: recarga", topPx = 200, bottomPx = 280, screenHeightPx = 2400),
            DidiRawNode("$ 14.500", topPx = 900, bottomPx = 980, screenHeightPx = 2400),
            DidiRawNode("Recogida: 1,1 km", topPx = 1000, bottomPx = 1080, screenHeightPx = 2400),
            DidiRawNode("Viaje: 4,2 km", topPx = 1100, bottomPx = 1180, screenHeightPx = 2400),
            DidiRawNode("2 paradas", topPx = 1200, bottomPx = 1260, screenHeightPx = 2400),
            DidiRawNode("Aeropuerto El Dorado", topPx = 1280, bottomPx = 1360, screenHeightPx = 2400)
        )
        val result = parser.parseNodes(nodes)
        assertTrue(result is DidiParseResult.ParsedOffer)
        val parsed = result as DidiParseResult.ParsedOffer
        assertEquals(1100, parsed.offer.pickupDistanceMeters)
        assertEquals(4200, parsed.offer.tripDistanceMeters)
        assertEquals(14500, parsed.offer.fareCop)
        assertEquals(2, parsed.offer.stopsCount)
        assertEquals(2, parsed.ignoredBannerLines.size)
    }

    @Test
    fun didiParser_detectsForeignScreenForBackRecovery() {
        val result = parser.parsePlainTextLines(listOf("Mi billetera", "Retirar dinero"))
        assertTrue(result is DidiParseResult.ForeignScreenDetected)
    }

    @Test
    fun phoneNormalizer_enforcesColombia57AndAdminEmail() {
        assertEquals("+573001234567", PhoneNormalizer.normalizeWithColombiaDefault("300 123 4567"))
        assertTrue(PhoneNormalizer.validate("3001234567") is PhoneValidationResult.Valid)
        assertTrue(PhoneNormalizer.validate("30012") is PhoneValidationResult.Invalid)
        assertTrue(SharedBackendContract.isAdminEmail("andrezmelo13@gmail.com"))
        assertFalse(SharedBackendContract.isAdminEmail("otro@correo.com"))
    }
}
