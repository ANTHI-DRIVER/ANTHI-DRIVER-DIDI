package com.example

import com.example.didi.DidiCardVariant
import com.example.didi.DidiParseResult
import com.example.didi.DidiParser
import com.example.didi.DidiRawNode
import com.example.rules.DecisionType
import com.example.rules.RuleConfig
import com.example.rules.RuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DidiParserCalibrationTest {

    private val parser = DidiParser()
    private val engine = RuleEngine()

    @Test
    fun parsesRequestCenterListCardWithModalityPaymentRatingAndAcceptChips() {
        val nodes = listOf(
            DidiRawNode("Pon Tu Precio", topPx = 700, bottomPx = 760),
            DidiRawNode("Efectivo", topPx = 770, bottomPx = 820),
            DidiRawNode("4.9 ★ · 120 arrendamientos", topPx = 830, bottomPx = 890),
            DidiRawNode("1,2 km", topPx = 900, bottomPx = 960),
            DidiRawNode("1,4 km", topPx = 970, bottomPx = 1030),
            DidiRawNode("Aceptar $11.500", topPx = 1050, bottomPx = 1130),
            DidiRawNode("Aceptar $13.000", topPx = 1140, bottomPx = 1220),
            DidiRawNode("Centro Comercial", topPx = 1230, bottomPx = 1290)
        )

        val result = parser.parseNodes(nodes) as DidiParseResult.ParsedOffer
        assertEquals(DidiCardVariant.REQUEST_CENTER_LIST, result.metadata.variant)
        assertEquals("Pon Tu Precio", result.metadata.modality)
        assertEquals("Efectivo", result.metadata.paymentMethod)
        assertEquals(4.9, result.metadata.passengerRating ?: 0.0, 0.01)
        assertEquals(120, result.metadata.rentalsCount)
        assertEquals(1200, result.offer.pickupDistanceMeters)
        assertEquals(1400, result.offer.tripDistanceMeters)
        assertEquals(11500, result.offer.fareCop)
        assertEquals(2, result.metadata.acceptActions.size)
        assertEquals(listOf(13000, 11500), result.offer.availableAcceptAmountsCop)
        assertEquals(13000, result.offer.maxAvailableAcceptCop)
        assertTrue(result.offer.id.isNotBlank())
        assertTrue(result.isShortTripCandidate)
    }

    @Test
    fun parsesDirectPopupWithDynamicBonusBadgesAndRejectsPickupOver2km() {
        val nodes = listOf(
            DidiRawNode("Logros: completa viajes y gana extra", topPx = 100, bottomPx = 180),
            DidiRawNode("$ 16.000", topPx = 800, bottomPx = 880),
            DidiRawNode("1.4x", topPx = 890, bottomPx = 940),
            DidiRawNode("Bono +$2.000", topPx = 950, bottomPx = 1000),
            DidiRawNode("Tramo 1: 2,3 km", topPx = 1020, bottomPx = 1080),
            DidiRawNode("Tramo 2: 4,5 km", topPx = 1090, bottomPx = 1150),
            DidiRawNode("Norte", topPx = 1160, bottomPx = 1220)
        )

        val result = parser.parseNodes(nodes) as DidiParseResult.ParsedOffer
        assertEquals(DidiCardVariant.DIRECT_POPUP, result.metadata.variant)
        assertEquals(16000, result.offer.fareCop)
        assertEquals(2300, result.offer.pickupDistanceMeters)
        assertEquals(4500, result.offer.tripDistanceMeters)
        assertFalse(result.isShortTripCandidate)
        assertEquals(2, result.metadata.dynamicBadges.size)
        assertEquals(1, result.ignoredBannerLines.size)

        val decision = engine.evaluate(result.offer, RuleConfig(maxPickupMeters = 2000))
        assertEquals(DecisionType.REJECT, decision.type)
        assertEquals("PICKUP_CEILING_EXCEEDED", decision.ruleCode)
    }

    @Test
    fun ignoresEmptyStateLowDemandAndRefreshButton() {
        val result = parser.parsePlainTextLines(
            listOf("Hay poca demanda en tu zona", "Actualizar")
        )
        assertTrue(result is DidiParseResult.IgnoredBannerOrEmpty)
        val ignored = result as DidiParseResult.IgnoredBannerOrEmpty
        assertTrue(ignored.reason.contains("Estado vacío"))
        assertEquals(2, ignored.ignoredLines.size)
    }

    @Test
    fun onlyExpressSkipsPonTuPrecioAndAllowsExpress() {
        val ponTuPrecioNodes = listOf(
            DidiRawNode("Pon Tu Precio", topPx = 700, bottomPx = 760),
            DidiRawNode("Efectivo", topPx = 770, bottomPx = 820),
            DidiRawNode("1,0 km", topPx = 840, bottomPx = 900),
            DidiRawNode("1,2 km", topPx = 920, bottomPx = 980),
            DidiRawNode("Aceptar $10.000", topPx = 1000, bottomPx = 1060)
        )
        val skipped = parser.parseNodes(ponTuPrecioNodes, onlyExpressEnabled = true)
        assertTrue(skipped is DidiParseResult.IgnoredBannerOrEmpty)
        assertTrue((skipped as DidiParseResult.IgnoredBannerOrEmpty).reason.startsWith("SKIP_PON_TU_PRECIO"))

        val allowedByAirport = parser.parseNodes(
            ponTuPrecioNodes,
            onlyExpressEnabled = true,
            ignoreModalityFilter = true
        )
        assertTrue(allowedByAirport is DidiParseResult.ParsedOffer)

        val expressNodes = listOf(
            DidiRawNode("Express", topPx = 700, bottomPx = 760),
            DidiRawNode("Tarjeta", topPx = 770, bottomPx = 820),
            DidiRawNode("900 m", topPx = 840, bottomPx = 900),
            DidiRawNode("1,3 km", topPx = 920, bottomPx = 980),
            DidiRawNode("$ 7.000", topPx = 1000, bottomPx = 1060),
            DidiRawNode("Centro", topPx = 1080, bottomPx = 1140)
        )
        val allowed = parser.parseNodes(expressNodes, onlyExpressEnabled = true) as DidiParseResult.ParsedOffer
        assertEquals("Express", allowed.metadata.modality)
        assertTrue(allowed.isShortTripCandidate)
        val decision = engine.evaluate(allowed.offer, RuleConfig())
        assertEquals(DecisionType.PRIORITIZE_SHORT_TRIP, decision.type)
    }
}
