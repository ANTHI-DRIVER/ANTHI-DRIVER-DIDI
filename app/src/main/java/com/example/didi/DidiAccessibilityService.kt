package com.example.didi

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.overlay.OverlayStateBus
import com.example.rules.RuleConfig
import com.example.rules.RuleEngine

/**
 * Servicio de accesibilidad AISLADO exclusivo para DiDi Conductor.
 *
 * - NO comparte código ni selectores con inDrive.
 * - Solo procesa cuando el escudo flotante ANTHI está en estado ACTIVO (verde).
 * - Ignora franjas/banners superiores usando [DidiCalibrationProfile.safeScrollTopRatio]
 *   y palabras clave negativas.
 * - Recupera automáticamente mediante GLOBAL_ACTION_BACK (con cooldown) si se abre una pantalla ajena.
 * - Expone [computeSafeScrollGesture] para que el scroll ocurra estrictamente dentro de la zona segura.
 */
class DidiAccessibilityService : AccessibilityService() {

    private val calibrationProfile = DidiCalibrationProfile()
    private val parser = DidiParser(calibrationProfile)
    private val ruleEngine = RuleEngine()

    private var lastBackRecoveryTimestampMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        OverlayStateBus.updateAccessibilityStatus(
            connected = true,
            note = "Accesibilidad DiDi conectada (lista para calibrar)"
        )
        Log.i(TAG, "DidiAccessibilityService conectado con ${calibrationProfile.candidatePackages}")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg !in calibrationProfile.candidatePackages) {
            return
        }

        // Respeto estricto al control manual del escudo flotante ANTHI
        val runtime = OverlayStateBus.state.value
        if (!runtime.isEngineActive) {
            return
        }

        val root = rootInActiveWindow ?: return
        val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val rawNodes = mutableListOf<DidiRawNode>()
        collectNodes(root, screenHeight, rawNodes)

        when (val result = parser.parseNodes(rawNodes, onlyExpressEnabled = runtime.onlyExpressEnabled)) {
            is DidiParseResult.ForeignScreenDetected -> {
                val now = System.currentTimeMillis()
                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = true,
                    note = "Pantalla ajena '${result.triggerKeyword}' — recuperando con Atrás"
                )
                if (now - lastBackRecoveryTimestampMs >= calibrationProfile.backRecoveryCooldownMs) {
                    lastBackRecoveryTimestampMs = now
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
            is DidiParseResult.IgnoredBannerOrEmpty -> {
                val ignoredCount = result.ignoredLines.size
                if (result.reason.startsWith("SKIP_PON_TU_PRECIO")) {
                    Log.i(TAG, "SKIP_PON_TU_PRECIO pkg=$pkg motivo='${result.reason}'")
                } else {
                    Log.d(TAG, "IGNORADO pkg=$pkg motivo='${result.reason}' lineasOmitidas=$ignoredCount")
                }
                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = false,
                    note = "${result.reason} (omitidos: $ignoredCount)"
                )
            }
            is DidiParseResult.ParsedOffer -> {
                val offer = result.offer
                val meta = result.metadata
                val config = currentRuleConfig
                val decision = ruleEngine.evaluate(offer, config)

                val pickupTag = "${offer.pickupDistanceMeters}m/${decision.effectiveMaxPickupMeters}m"
                val shortTag = if (result.isShortTripCandidate) "CORTO<=1.5km" else "NORMAL"
                val extraInfo = buildList {
                    meta.modality?.let { add("mod=$it") }
                    meta.paymentMethod?.let { add("pago=$it") }
                    meta.passengerRating?.let { add("rating=$it") }
                    meta.rentalsCount?.let { add("arr=$it") }
                    if (meta.dynamicBadges.isNotEmpty()) add("badges=${meta.dynamicBadges.joinToString("|")}")
                    if (meta.acceptActions.isNotEmpty()) add("acciones=${meta.acceptActions.joinToString("|") { it.label }}")
                }.joinToString(" ")

                val logMsg = "TARJETA [${meta.variant.label}] $shortTag recogida=$pickupTag viaje=${offer.tripDistanceMeters}m " +
                    "tarifa=${offer.fareCop} paradas=${offer.stopsCount} $extraInfo " +
                    "=> ${decision.type} [${decision.ruleCode}]: ${decision.summary}"

                if (decision.isAcceptedOrPrioritized) {
                    Log.i(TAG, logMsg)
                } else {
                    Log.w(TAG, logMsg)
                }

                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = false,
                    note = "[${meta.variant.label}·${decision.ruleCode}] ${decision.summary}" +
                        if (result.isShortTripCandidate) " (corto <=1,5 km)" else ""
                )
            }
        }
    }

    override fun onInterrupt() {
        OverlayStateBus.updateAccessibilityStatus(
            connected = false,
            note = "Accesibilidad DiDi interrumpida"
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        OverlayStateBus.updateAccessibilityStatus(
            connected = false,
            note = "Accesibilidad DiDi desconectada"
        )
    }

    /**
     * Genera un gesto de desplazamiento estrictamente dentro de la zona segura
     * (evitando banners de logros, promociones o saldo bajo en la franja superior).
     */
    fun dispatchSafeZoneScroll(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels * 0.5f
        val startY = metrics.heightPixels * (calibrationProfile.safeScrollBottomRatio - 0.12f)
        val endY = metrics.heightPixels * (calibrationProfile.safeScrollTopRatio + 0.08f)

        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo?,
        screenHeightPx: Int,
        output: MutableList<DidiRawNode>
    ) {
        if (node == null || output.size >= MAX_COLLECTED_NODES) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val text = node.text?.toString()?.trim().orEmpty()
        val contentDesc = node.contentDescription?.toString()?.trim().orEmpty()
        val resolvedText = if (text.isNotEmpty()) text else contentDesc

        if (resolvedText.isNotEmpty()) {
            output.add(
                DidiRawNode(
                    text = resolvedText,
                    viewId = node.viewIdResourceName.orEmpty(),
                    topPx = rect.top,
                    bottomPx = rect.bottom,
                    screenHeightPx = screenHeightPx
                )
            )
        }
        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), screenHeightPx, output)
        }
    }

    companion object {
        private const val TAG = "DidiA11yService"
        private const val MAX_COLLECTED_NODES = 160

        @Volatile
        var currentRuleConfig: RuleConfig = RuleConfig()
    }
}
