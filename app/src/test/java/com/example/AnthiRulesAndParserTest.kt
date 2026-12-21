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
    fun ruleEngine_priorityAirportRelaxesPickupTo5kmAndAppliesFareTiers() {
        val floorOffer = TripOffer(
            pickupDistanceMeters = 4500,
            tripDistanceMeters = 11000,
            fareCop = 25000,
            destinationText = "Aeropuerto El Dorado"
        )
        val floorDecision = engine.evaluate(floorOffer, RuleConfig())
        assertEquals(DecisionType.ALLOW_PRIORITY_TIER, floorDecision.type)
        assertEquals(5000, floorDecision.effectiveMaxPickupMeters)

        val directDecision = engine.evaluate(floorOffer.copy(fareCop = 31000), RuleConfig())
        assertEquals(DecisionType.ACCEPT_DIRECT, directDecision.type)
        assertEquals("PRIORITY_DIRECT_ACCEPT", directDecision.ruleCode)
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
