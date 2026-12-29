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
import kotlin.random.Random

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
    private val normalizedActiveTripKeywords: List<String> =
        calibrationProfile.activeTripKeywords.map { DistanceNormalizer.normalizeZoneText(it) }
    private val normalizedOfferSheetKeywords: List<String> =
        calibrationProfile.offerSheetKeywords.map { DistanceNormalizer.normalizeZoneText(it) }

    private val isScanRunning = AtomicBoolean(false)
    private val isAcceptTapInFlight = AtomicBoolean(false)
    @Volatile
    private var lastAcceptFiredAtMs: Long = 0L
    @Volatile
    private var lastAutoPausedAtMs: Long = 0L
    @Volatile
    private var lastManualTouchAtMs: Long = 0L
    @Volatile
    private var lastBotGestureAtMs: Long = 0L
    @Volatile
    private var lastReturnCheckAtMs: Long = 0L
    @Volatile
    private var lastDidiForegroundMs: Long = 0L
    @Volatile
    private var isLoadingInForeground: Boolean = false
    private var consecutiveOfferSheetReads: Int = 0
    private val refreshHandler = Handler(Looper.getMainLooper())
    private var currentRefreshDelayMs: Long = calibrationProfile.refreshBaseIntervalMs
    private var isServiceActive: Boolean = false

    private val sheetRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isServiceActive) return
            val runtime = OverlayStateBus.state.value
            val isAirportMode = runtime.onlyAirportModeEnabled || currentRuleConfig.onlyAirportModeEnabled
            val now = System.currentTimeMillis()
            val acceptQuietPeriod = (now - lastAcceptFiredAtMs) < POST_ACCEPT_SCROLL_PAUSE_MS
            val manualTouchQuietPeriod = (now - lastManualTouchAtMs) < calibrationProfile.manualTouchPauseMs
            val didiRecent = (now - lastDidiForegroundMs) <= FOREGROUND_ACTIVE_WINDOW_MS
            val activePkg = runCatching { rootInActiveWindow?.packageName?.toString().orEmpty() }.getOrDefault("")
            val isDidiOnTop = activePkg in calibrationProfile.candidatePackages

            if (runtime.isEngineActive) {
                if (
                    didiRecent &&
                    isDidiOnTop &&
                    !isScanRunning.get() &&
                    !isAcceptTapInFlight.get() &&
                    !isLoadingInForeground &&
                    !acceptQuietPeriod &&
                    !manualTouchQuietPeriod
                ) {
                    val scrolled = dispatchSafeZoneScroll()
                    if (!scrolled) {
                        bumpRefreshBackoff(isAirportMode)
                    }
                }
            } else {
                isLoadingInForeground = false
                currentRefreshDelayMs = baseRefreshInterval(isAirportMode)
            }
            val nextDelay = computeJitteredDelayMs(
                baseDelayMs = currentRefreshDelayMs,
                minJitterMs = calibrationProfile.refreshMinJitterMs,
                maxJitterMs = calibrationProfile.refreshMaxJitterMs
            )
            refreshHandler.postDelayed(this, nextDelay)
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
        val now = System.currentTimeMillis()
        val eventType = event.eventType

        // Detección de interacción táctil manual (pausa refresco 2.5 s)
        if (
            eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START ||
            eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_END
        ) {
            val didiRecent = lastDidiForegroundMs > 0L && (now - lastDidiForegroundMs) <= FOREGROUND_ACTIVE_WINDOW_MS
            if (didiRecent && (now - lastBotGestureAtMs) > BOT_GESTURE_IGNORE_WINDOW_MS) {
                lastManualTouchAtMs = now
            }
            return
        }

        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg !in calibrationProfile.candidatePackages) {
            return
        }
        lastDidiForegroundMs = now

        if (
            (eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) &&
            (now - lastBotGestureAtMs) > BOT_GESTURE_IGNORE_WINDOW_MS
        ) {
            lastManualTouchAtMs = now
        }

        val runtime = OverlayStateBus.state.value
        if (!runtime.isEngineActive) {
            if (runtime.isAutoPaused) {
                checkOfferSheetReturn(now)
            }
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

        // Backoff corto únicamente si la pantalla está cargando (sin disparar recarga)
        isLoadingInForeground = scan.isLoading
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
                if (fired) {
                    lastAutoPausedAtMs = System.currentTimeMillis()
                    consecutiveOfferSheetReads = 0
                    OverlayStateBus.enterAutoPause("Viaje tomado · pausa auto (${fireMs}ms)")
                }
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
        isLoadingInForeground = rawNodes.any { node ->
            val norm = DistanceNormalizer.normalizeZoneText(node.text)
            normalizedLoadingKeywords.any { norm.contains(it) }
        }
        if (isLoadingInForeground) {
            bumpRefreshBackoff(isAirportMode = false)
            return
        }

        when (val result = parser.parseNodes(rawNodes, onlyExpressEnabled = onlyExpressEnabled)) {
            is DidiParseResult.ForeignScreenDetected -> {
                bumpRefreshBackoff(isAirportMode = false)
                // No ejecutar GLOBAL_ACTION_BACK automático en escucha para evitar sacar al conductor de la sábana
                OverlayStateBus.updateDidiTelemetry(
                    packageName = pkg,
                    foreignScreen = true,
                    note = "Pantalla ajena detectada '${result.triggerKeyword}'"
                )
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
        if (acceptBounds != null && !acceptBounds.isEmpty && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val (tapX, tapY) = computeNaturalTapPoint(
                left = acceptBounds.left,
                top = acceptBounds.top,
                right = acceptBounds.right,
                bottom = acceptBounds.bottom
            )
            val durationMs = Random.nextLong(48L, 92L)
            val path = Path().apply {
                moveTo(tapX, tapY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            lastBotGestureAtMs = System.currentTimeMillis()
            if (runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)) {
                return true
            }
        }
        if (acceptNode != null) {
            var current: AccessibilityNodeInfo? = acceptNode
            var depth = 0
            while (current != null && depth < 4) {
                if (current.isClickable) {
                    lastBotGestureAtMs = System.currentTimeMillis()
                    if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true
                    }
                }
                current = current.parent
                depth++
            }
        }
        return false
    }

    /**
     * Lectura pasiva (cero scroll / cero gestos) en auto-pausa para detectar
     * cuándo el conductor regresó a la sábana/ofertas y reactivar el escaneo.
     */
    private fun checkOfferSheetReturn(nowMs: Long) {
        if ((nowMs - lastAutoPausedAtMs) < calibrationProfile.autoPauseMinHoldMs) return
        if ((nowMs - lastReturnCheckAtMs) < RETURN_CHECK_INTERVAL_MS) return
        lastReturnCheckAtMs = nowMs

        val root = rootInActiveWindow ?: return
        val texts = ArrayList<String>(24)
        collectReturnCheckTexts(root, texts)
        if (isOfferSheetReturn(texts, normalizedOfferSheetKeywords, normalizedActiveTripKeywords)) {
            consecutiveOfferSheetReads++
            if (consecutiveOfferSheetReads >= REQUIRED_OFFER_SHEET_READS) {
                consecutiveOfferSheetReads = 0
                isLoadingInForeground = false
                OverlayStateBus.resumeFromAutoPause("Sábana detectada — escaneo reactivado")
                Log.i(TAG, "AUTO_RESUME: retorno confirmado a la sábana")
            }
        } else {
            consecutiveOfferSheetReads = 0
        }
    }

    private fun collectReturnCheckTexts(
        node: AccessibilityNodeInfo?,
        output: MutableList<String>
    ) {
        if (node == null || output.size >= MAX_RETURN_CHECK_NODES) return
        if (!node.isVisibleToUser) return
        val text = node.text?.toString()?.trim().orEmpty()
        val contentDesc = node.contentDescription?.toString()?.trim().orEmpty()
        val resolved = if (text.isNotEmpty()) text else contentDesc
        if (resolved.isNotEmpty()) {
            output.add(resolved)
        }
        for (i in 0 until node.childCount) {
            if (output.size >= MAX_RETURN_CHECK_NODES) return
            collectReturnCheckTexts(node.getChild(i), output)
        }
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
        val delay = computeJitteredDelayMs(
            baseDelayMs = currentRefreshDelayMs,
            minJitterMs = calibrationProfile.refreshMinJitterMs,
            maxJitterMs = calibrationProfile.refreshMaxJitterMs
        )
        refreshHandler.postDelayed(sheetRefreshRunnable, delay)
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
        val xJitterRatio = 0.44f + (Random.nextFloat() * 0.12f)
        val x = metrics.widthPixels * xJitterRatio
        val startOffset = 0.10f + (Random.nextFloat() * 0.04f)
        val endOffset = 0.07f + (Random.nextFloat() * 0.04f)
        val startY = metrics.heightPixels * (calibrationProfile.safeScrollBottomRatio - startOffset)
        val endY = metrics.heightPixels * (calibrationProfile.safeScrollTopRatio + endOffset)
        val durationMs = Random.nextLong(220L, 310L)

        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x + (Random.nextFloat() - 0.5f) * 14f, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        lastBotGestureAtMs = System.currentTimeMillis()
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
        private const val MAX_RETURN_CHECK_NODES = 48
        private const val POST_ACCEPT_SCROLL_PAUSE_MS = 900L
        private const val FOREGROUND_ACTIVE_WINDOW_MS = 4000L
        private const val BOT_GESTURE_IGNORE_WINDOW_MS = 600L
        private const val RETURN_CHECK_INTERVAL_MS = 1000L
        private const val REQUIRED_OFFER_SHEET_READS = 2

        @Volatile
        var currentRuleConfig: RuleConfig = RuleConfig()

        /**
         * Calcula un punto de toque natural con pequeño desplazamiento aleatorio
         * estrictamente dentro del bounding box válido del botón.
         */
        internal fun computeNaturalTapPoint(
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
            random: Random = Random.Default
        ): Pair<Float, Float> {
            val width = (right - left).coerceAtLeast(1)
            val height = (bottom - top).coerceAtLeast(1)
            val centerX = left + width * 0.5f
            val centerY = top + height * 0.5f
            val maxOffsetX = (width * 0.22f)
            val maxOffsetY = (height * 0.22f)
            val safeInsetX = minOf(4f, width * 0.10f)
            val safeInsetY = minOf(4f, height * 0.10f)
            val rawX = centerX + ((random.nextFloat() * 2f - 1f) * maxOffsetX)
            val rawY = centerY + ((random.nextFloat() * 2f - 1f) * maxOffsetY)
            val x = rawX.coerceIn(left + safeInsetX, right - safeInsetX)
            val y = rawY.coerceIn(top + safeInsetY, bottom - safeInsetY)
            return x to y
        }

        /**
         * Agrega variación aleatoria moderada (1800–2600 ms por defecto) al intervalo de refresco.
         * Si hay backoff por encima del techo, aplica jitter proporcional suave.
         */
        internal fun computeJitteredDelayMs(
            baseDelayMs: Long,
            minJitterMs: Long = 1800L,
            maxJitterMs: Long = 2600L,
            random: Random = Random.Default
        ): Long {
            val safeMin = minJitterMs.coerceAtLeast(350L)
            val safeMax = maxJitterMs.coerceAtLeast(safeMin)
            return if (baseDelayMs <= safeMax) {
                random.nextLong(safeMin, safeMax + 1L)
            } else {
                val scaledMin = (baseDelayMs * 0.90).toLong().coerceAtLeast(safeMin)
                val scaledMax = (baseDelayMs * 1.15).toLong().coerceAtLeast(scaledMin)
                random.nextLong(scaledMin, scaledMax + 1L)
            }
        }

        /**
         * Determina si los textos visibles corresponden a la pantalla de ofertas/sábana
         * y NO a un viaje en curso (para reactivar de forma segura una auto-pausa).
         */
        internal fun isOfferSheetReturn(
            texts: List<String>,
            offerKeywordsNorm: List<String>,
            activeTripKeywordsNorm: List<String>
        ): Boolean {
            if (texts.isEmpty()) return false
            val normalized = texts.map { DistanceNormalizer.normalizeZoneText(it) }
            if (normalized.any { text -> activeTripKeywordsNorm.any { kw -> text.contains(kw) } }) {
                return false
            }
            return normalized.any { text -> offerKeywordsNorm.any { kw -> text.contains(kw) } }
        }
    }
}
