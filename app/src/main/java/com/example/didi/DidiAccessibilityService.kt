package com.example.didi

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.overlay.OverlayStateBus
import com.example.rules.AirportFastPathMatcher
import com.example.rules.DecisionType
import com.example.rules.DistanceNormalizer
import com.example.rules.OfferDedupeAndAcceptLock
import com.example.rules.QuickAirportResult
import com.example.rules.RuleConfig
import com.example.rules.RuleEngine
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Servicio de accesibilidad AISLADO exclusivo para DiDi Conductor (ANTHI DRIVER 2).
 *
 * - NO comparte código ni selectores con inDrive.
 * - Solo procesa cuando el escudo flotante ANTHI está en estado ACTIVO.
 * - En modo "Solo Aeropuerto":
 *   1) Fast-path de primer ciclo sobre la tarjeta activa (sin esperar tarifa, viaje ni IA).
 *   2) Disparo directo de toque de aceptar con candado anti-doble-clic por hash de oferta.
 *   3) Backoff corto únicamente ante throttling o pantalla cargando.
 *   4) Métrica mínima de log: ms de detección/disparo y motivo exacto de descarte.
 */
class DidiAccessibilityService : AccessibilityService() {

    private val calibrationProfile = DidiCalibrationProfile()
    private val parser = DidiParser(calibrationProfile)
    private val ruleEngine = RuleEngine()
    private val offerGuard = OfferDedupeAndAcceptLock(
        dedupeTtlMs = calibrationProfile.dedupeTtlMs,
        acceptLockPerOfferMs = calibrationProfile.acceptLockPerOfferMs,
        globalAcceptCooldownMs = calibrationProfile.globalAcceptCooldownMs
    )
    private val normalizedLoadingKeywords: List<String> =
        calibrationProfile.loadingKeywords.map { DistanceNormalizer.normalizeZoneText(it) }
    private val normalizedAcceptKeywords: List<String> =
        calibrationProfile.acceptActionKeywords.map { DistanceNormalizer.normalizeZoneText(it) }

    private val isScanRunning = AtomicBoolean(false)
    private val isAcceptTapInFlight = AtomicBoolean(false)
    @Volatile
    private var lastAcceptFiredAtMs: Long = 0L
    private val refreshHandler = Handler(Looper.getMainLooper())
    private var currentRefreshDelayMs: Long = calibrationProfile.refreshBaseIntervalMs
    private var lastBackRecoveryTimestampMs: Long = 0L
    private var isServiceActive: Boolean = false

    private val sheetRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isServiceActive) return
            val runtime = OverlayStateBus.state.value
            val isAirportMode = runtime.onlyAirportModeEnabled || currentRuleConfig.onlyAirportModeEnabled
            val acceptQuietPeriod = (System.currentTimeMillis() - lastAcceptFiredAtMs) < POST_ACCEPT_SCROLL_PAUSE_MS
            if (runtime.isEngineActive) {
                if (!isScanRunning.get() && !isAcceptTapInFlight.get() && !acceptQuietPeriod) {
                    val scrolled = dispatchSafeZoneScroll()
                    if (!scrolled) {
                        bumpRefreshBackoff(isAirportMode)
                    }
                }
            } else {
                currentRefreshDelayMs = baseRefreshInterval(isAirportMode)
            }
            refreshHandler.postDelayed(this, currentRefreshDelayMs)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceActive = true
        currentRefreshDelayMs = baseRefreshInterval(currentRuleConfig.onlyAirportModeEnabled)
        OverlayStateBus.updateAccessibilityStatus(
            connected = true,
            note = "Accesibilidad conectada"
        )
        scheduleNextRefresh()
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

        // Control de concurrencia: no apilar escaneos simultáneos
        if (!isScanRunning.compareAndSet(false, true)) {
            return
        }

        val t0Ns = System.nanoTime()
        try {
            val isAirportMode = runtime.onlyAirportModeEnabled || currentRuleConfig.onlyAirportModeEnabled
            if (isAirportMode) {
                processAirportFastCycle(
                    pkg = pkg,
                    t0Ns = t0Ns,
                    extended4km = runtime.airportExtended4kmEnabled || currentRuleConfig.airportExtendedCeiling4kmEnabled
                )
            } else {
                processActiveWindow(pkg, runtime.onlyExpressEnabled)
            }
        } finally {
            isScanRunning.set(false)
        }
    }

    /**
     * Ruta ultrarrápida de primer ciclo para "Solo Aeropuerto".
     * Enfoca lectura en la tarjeta activa, ignora tarifa/monto y dispara el toque
     * de aceptar sin esperar parser completo ni IA.
     */
    private fun processAirportFastCycle(
        pkg: String,
        t0Ns: Long,
        extended4km: Boolean
    ) {
        val root = rootInActiveWindow ?: return
        val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val safeTexts = ArrayList<String>(24)
        val scan = AirportWindowScan()

        collectAirportActiveCard(
            node = root,
            screenHeightPx = screenHeight,
            safeTexts = safeTexts,
            scan = scan
        )

        // Backoff corto únicamente si la pantalla está cargando
        if (scan.isLoading) {
            bumpRefreshBackoff(isAirportMode = true)
            val detectMs = elapsedMs(t0Ns)
            Log.d(TAG, "AERO_FAST [DESC] detect=${detectMs}ms motivo=cargando")
            return
        }

        resetRefreshBackoff(isAirportMode = true)

        val effectiveConfig = currentRuleConfig.copy(
            onlyAirportModeEnabled = true,
            airportExtendedCeiling4kmEnabled = extended4km
        )

        val quickResult = AirportFastPathMatcher.evaluateFirstCycle(
            safeTexts = safeTexts,
            explicitPickupMeters = scan.explicitPickupMeters,
            config = effectiveConfig,
            extraAirportKeywords = calibrationProfile.airportKeywords
        )
        val detectMs = elapsedMs(t0Ns)

        when (quickResult) {
            is QuickAirportResult.Discard -> {
                Log.i(TAG, "AERO_FAST [DESC] detect=${detectMs}ms motivo=${quickResult.reason}")
                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = false,
                    note = "Aero descarte · ${quickResult.reason} · ${detectMs}ms"
                )
            }
            is QuickAirportResult.Accept -> {
                // Candado anti-doble-clic por hash determinístico de la oferta
                if (!offerGuard.tryAcquireAcceptLock(quickResult.offerHash)) {
                    return
                }
                val fired = if (isAcceptTapInFlight.compareAndSet(false, true)) {
                    try {
                        triggerFastAcceptTap(scan.acceptNode, scan.acceptBounds).also { ok ->
                            if (ok) lastAcceptFiredAtMs = System.currentTimeMillis()
                        }
                    } finally {
                        isAcceptTapInFlight.set(false)
                    }
                } else {
                    false
                }
                val fireMs = elapsedMs(t0Ns)
                val modeTag = if (fired) "OK" else "SIN_BOTON"
                Log.i(TAG, "AERO_FAST [$modeTag] detect=${detectMs}ms disparo=${fireMs}ms")
                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = false,
                    note = if (fired) "Aero OK · ${fireMs}ms" else "Aero match (${fireMs}ms) · sin botón"
                )
            }
        }
    }

    private fun processActiveWindow(
        pkg: String,
        onlyExpressEnabled: Boolean
    ) {
        val root = rootInActiveWindow ?: return
        val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val rawNodes = mutableListOf<DidiRawNode>()
        collectNodes(root, screenHeight, rawNodes)

        when (val result = parser.parseNodes(rawNodes, onlyExpressEnabled = onlyExpressEnabled)) {
            is DidiParseResult.ForeignScreenDetected -> {
                val now = System.currentTimeMillis()
                bumpRefreshBackoff(isAirportMode = false)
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
                    bumpRefreshBackoff(isAirportMode = false)
                }
                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = false,
                    note = "${result.reason} (omitidos: $ignoredCount)"
                )
            }
            is DidiParseResult.ParsedOffer -> {
                val offer = result.offer
                if (!offerGuard.shouldProcessOffer(offer.id)) {
                    return
                }
                resetRefreshBackoff(isAirportMode = false)

                val meta = result.metadata
                val decision = ruleEngine.evaluate(offer, currentRuleConfig)
                val acceptLockNote = if (decision.type == DecisionType.ACCEPT_DIRECT || decision.type == DecisionType.PRIORITIZE_SHORT_TRIP) {
                    if (offerGuard.tryAcquireAcceptLock(offer.id)) "LOCK=OK" else "LOCK=DUPLICADO_BLOQUEADO"
                } else {
                    ""
                }

                val pickupTag = "${offer.pickupDistanceMeters}m/${decision.effectiveMaxPickupMeters}m"
                val totalTag = "total=${offer.totalDistanceMeters}m"
                val shortTag = if (result.isShortTripCandidate) "CORTO<=1.5km" else "NORMAL"
                val counterTag = decision.suggestedCounterOfferCop?.let { "valor=$it" }.orEmpty()
                val extraInfo = buildList {
                    meta.modality?.let { add("mod=$it") }
                    meta.paymentMethod?.let { add("pago=$it") }
                    meta.passengerRating?.let { add("rating=$it") }
                    meta.rentalsCount?.let { add("arr=$it") }
                    if (meta.dynamicBadges.isNotEmpty()) add("badges=${meta.dynamicBadges.joinToString("|")}")
                    if (meta.acceptActions.isNotEmpty()) add("acciones=${meta.acceptActions.joinToString("|") { it.label }}")
                    if (acceptLockNote.isNotEmpty()) add(acceptLockNote)
                    if (counterTag.isNotEmpty()) add(counterTag)
                }.joinToString(" ")

                val logMsg = "TARJETA [${meta.variant.label}] id=${offer.id} $shortTag recogida=$pickupTag viaje=${offer.tripDistanceMeters}m $totalTag " +
                    "tarifa=${offer.fareCop} paradas=${offer.stopsCount} $extraInfo " +
                    "=> ${decision.type} [${decision.ruleCode}]: ${decision.summary}"

                if (decision.isAcceptedOrPrioritized) {
                    Log.i(TAG, logMsg)
                } else {
                    Log.w(TAG, logMsg)
                }

                val lockSuffix = if (acceptLockNote == "LOCK=DUPLICADO_BLOQUEADO") " [candado activo]" else ""
                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = false,
                    note = "[${meta.variant.label}·${decision.ruleCode}] ${decision.summary}$lockSuffix"
                )
            }
        }
    }

    override fun onInterrupt() {
        isServiceActive = false
        stopRefreshLoop()
        OverlayStateBus.updateAccessibilityStatus(
            connected = false,
            note = "Accesibilidad interrumpida"
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceActive = false
        stopRefreshLoop()
        offerGuard.reset()
        OverlayStateBus.updateAccessibilityStatus(
            connected = false,
            note = "Accesibilidad desconectada"
        )
    }

    private fun triggerFastAcceptTap(
        acceptNode: AccessibilityNodeInfo?,
        acceptBounds: Rect?
    ): Boolean {
        if (acceptNode != null) {
            var current: AccessibilityNodeInfo? = acceptNode
            var depth = 0
            while (current != null && depth < 4) {
                if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                current = current.parent
                depth++
            }
        }
        if (acceptBounds != null && !acceptBounds.isEmpty && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path().apply {
                moveTo(acceptBounds.exactCenterX(), acceptBounds.exactCenterY())
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)
        }
        return false
    }

    private fun collectAirportActiveCard(
        node: AccessibilityNodeInfo?,
        screenHeightPx: Int,
        safeTexts: MutableList<String>,
        scan: AirportWindowScan
    ) {
        if (node == null || scan.visited >= MAX_AIRPORT_NODES) return
        if (!node.isVisibleToUser) return
        scan.visited++

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val hasBounds = rect.bottom > 0 && screenHeightPx > 0
        val centerYRatio = if (hasBounds) ((rect.top + rect.bottom) * 0.5f) / screenHeightPx.toFloat() else 0.5f

        val text = node.text?.toString()?.trim().orEmpty()
        val contentDesc = node.contentDescription?.toString()?.trim().orEmpty()
        val resolvedText = if (text.isNotEmpty()) text else contentDesc
        val viewId = node.viewIdResourceName.orEmpty()

        val inSafeZone = !hasBounds || (
            centerYRatio >= calibrationProfile.safeScrollTopRatio &&
                centerYRatio <= calibrationProfile.safeScrollBottomRatio
            )

        if (resolvedText.isNotEmpty() && inSafeZone) {
            val norm = DistanceNormalizer.normalizeZoneText(resolvedText)
            if (normalizedLoadingKeywords.any { norm.contains(it) }) {
                scan.isLoading = true
            }
            if (scan.explicitPickupMeters == null && matchesCalibratedId(viewId, calibrationProfile.pickupDistanceViewId)) {
                scan.explicitPickupMeters = DistanceNormalizer.parseToMeters(resolvedText)
            }
            if (scan.acceptNode == null && (
                matchesCalibratedId(viewId, calibrationProfile.acceptButtonViewId) ||
                    normalizedAcceptKeywords.any { norm.contains(it) }
                )
            ) {
                scan.acceptNode = node
                scan.acceptBounds = Rect(rect)
            }
            safeTexts.add(resolvedText)
        }

        for (i in 0 until node.childCount) {
            if (scan.visited >= MAX_AIRPORT_NODES) return
            collectAirportActiveCard(node.getChild(i), screenHeightPx, safeTexts, scan)
        }
    }

    private fun matchesCalibratedId(actualId: String, configuredId: String): Boolean {
        if (actualId.isEmpty() || configuredId.isBlank() || configuredId.startsWith("TODO_CALIB_")) {
            return false
        }
        return actualId == configuredId || actualId.endsWith("/$configuredId")
    }

    private fun scheduleNextRefresh() {
        refreshHandler.removeCallbacks(sheetRefreshRunnable)
        refreshHandler.postDelayed(sheetRefreshRunnable, currentRefreshDelayMs)
    }

    private fun stopRefreshLoop() {
        refreshHandler.removeCallbacks(sheetRefreshRunnable)
    }

    private fun baseRefreshInterval(isAirportMode: Boolean): Long {
        return if (isAirportMode) {
            calibrationProfile.airportRefreshBaseIntervalMs
        } else {
            calibrationProfile.refreshBaseIntervalMs
        }
    }

    private fun bumpRefreshBackoff(isAirportMode: Boolean) {
        val base = baseRefreshInterval(isAirportMode)
        val max = if (isAirportMode) {
            calibrationProfile.airportRefreshMaxBackoffMs
        } else {
            calibrationProfile.refreshMaxBackoffMs
        }
        val mult = if (isAirportMode) {
            calibrationProfile.airportRefreshBackoffMultiplier
        } else {
            calibrationProfile.refreshBackoffMultiplier
        }
        currentRefreshDelayMs = (currentRefreshDelayMs * mult).toLong().coerceIn(base, max)
    }

    private fun resetRefreshBackoff(isAirportMode: Boolean) {
        val base = baseRefreshInterval(isAirportMode)
        if (currentRefreshDelayMs != base) {
            currentRefreshDelayMs = base
        }
    }

    private fun elapsedMs(startNs: Long): Long {
        return ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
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
        val stroke = GestureDescription.StrokeDescription(path, 0L, 240L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)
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

    private class AirportWindowScan {
        var visited: Int = 0
        var isLoading: Boolean = false
        var explicitPickupMeters: Int? = null
        var acceptNode: AccessibilityNodeInfo? = null
        var acceptBounds: Rect? = null
    }

    companion object {
        private const val TAG = "DidiA11yService"
        private const val MAX_COLLECTED_NODES = 160
        private const val MAX_AIRPORT_NODES = 72
        private const val POST_ACCEPT_SCROLL_PAUSE_MS = 900L

        @Volatile
        var currentRuleConfig: RuleConfig = RuleConfig()
    }
}
