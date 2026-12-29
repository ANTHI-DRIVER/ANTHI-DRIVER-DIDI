package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Servicio real de burbuja / escudo flotante ANTHI (control estrictamente manual).
 *
 * Dos vistas separadas:
 * 1) Escudito compacto ANTHI:
 *    - Arrastrable libremente por los bordes (snap magnético izquierda/derecha).
 *    - Toque corto despliega la barra.
 *    - Arrastre SOLO mueve la burbuja (no abre panel ni apaga/pausa el servicio).
 * 2) Barra/panel desplegado:
 *    - Botón Activar / Pausar (verde = ACTIVO, naranja = OCUPADO/PAUSADO).
 *    - Botón manual para Guardar / Minimizar.
 */
class OverlayShieldService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private var compactView: View? = null
    private var expandedView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var activeEdgeRight: Boolean = true
    private var savedYPositionPx: Int = 360

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForegroundSafely(
            buildNotification(
                isActive = OverlayStateBus.state.value.isEngineActive,
                isAutoPaused = OverlayStateBus.state.value.isAutoPaused
            )
        )

        if (!Settings.canDrawOverlays(this)) {
            OverlayStateBus.setOverlayServiceRunning(false)
            stopSelf()
            return
        }

        OverlayStateBus.setOverlayServiceRunning(true)
        initOverlayParams()
        buildViews()
        observeOverlayState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                OverlayStateBus.setOverlayServiceRunning(false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_ACTIVE -> {
                OverlayStateBus.toggleEngineActive()
            }
            else -> {
                if (Settings.canDrawOverlays(this)) {
                    OverlayStateBus.setOverlayServiceRunning(true)
                    swapDisplayedView(OverlayStateBus.state.value.isPanelExpanded)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        removeCurrentViews()
        OverlayStateBus.setOverlayServiceRunning(false)
        scope.cancel()
    }

    private fun initOverlayParams() {
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val screenWidth = resources.displayMetrics.widthPixels
        savedYPositionPx = dp(6)

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - dp(68)
            y = savedYPositionPx
        }
    }

    private fun buildViews() {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        // 1. Escudito compacto ANTHI con insignia ámbar de pausa cuando hay viaje en curso
        val bubbleContainer = FrameLayout(this).apply {
            val size = dp(58)
            layoutParams = FrameLayout.LayoutParams(size, size)
            contentDescription = getString(R.string.overlay_shield_cd)
            isFocusable = false
            isFocusableInTouchMode = false
            elevation = dp(8).toFloat()
            val icon = ImageView(this@OverlayShieldService).apply {
                setImageResource(R.drawable.img_anthi_shield_round)
                scaleType = ImageView.ScaleType.FIT_CENTER
                val iconSize = dp(48)
                layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
                contentDescription = null
            }
            addView(icon)

            val autoPauseBadge = ImageView(this@OverlayShieldService).apply {
                tag = TAG_AUTO_PAUSE_BADGE
                setImageResource(R.drawable.ic_pause_amber)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(COLOR_AUTO_PAUSE_AMBER)
                    setStroke(dp(1), COLOR_DARK_TEXT)
                }
                layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.BOTTOM or Gravity.END).apply {
                    marginEnd = dp(1)
                    bottomMargin = dp(1)
                }
                visibility = View.GONE
                contentDescription = null
            }
            addView(autoPauseBadge)
        }

        // Control estricto de gesto: toque corto despliega; arrastre SOLO mueve
        var downRawX = 0f
        var downRawY = 0f
        var startParamX = 0
        var startParamY = 0
        var downTimeMs = 0L
        var movedBeyondSlop = false

        bubbleContainer.setOnTouchListener { view, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startParamX = params.x
                    startParamY = params.y
                    downTimeMs = System.currentTimeMillis()
                    movedBeyondSlop = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!movedBeyondSlop && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        movedBeyondSlop = true
                    }
                    if (movedBeyondSlop) {
                        val metrics = resources.displayMetrics
                        val maxX = (metrics.widthPixels - dp(58)).coerceAtLeast(0)
                        val maxY = (metrics.heightPixels - dp(120)).coerceAtLeast(0)
                        params.x = (startParamX + dx.toInt()).coerceIn(0, maxX)
                        params.y = (startParamY + dy.toInt()).coerceIn(dp(0), maxY)
                        savedYPositionPx = params.y
                        safeUpdateViewLayout(view, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = System.currentTimeMillis() - downTimeMs
                    if (!movedBeyondSlop && elapsed < TAP_MAX_DURATION_MS) {
                        // Toque corto manual: despliega la barra/panel sin alterar el estado del servicio
                        view.performClick()
                        OverlayStateBus.setPanelExpanded(true)
                    } else if (movedBeyondSlop) {
                        // Arrastre: solo reubica con snap magnético al borde más cercano
                        val metrics = resources.displayMetrics
                        val center = params.x + dp(29)
                        activeEdgeRight = center >= metrics.widthPixels / 2
                        params.x = if (activeEdgeRight) {
                            (metrics.widthPixels - dp(66)).coerceAtLeast(0)
                        } else {
                            dp(8)
                        }
                        safeUpdateViewLayout(view, params)
                    }
                    true
                }
                else -> false
            }
        }
        compactView = bubbleContainer

        // 2. Barra / panel desplegado (control manual: Activar/Pausar + Express + Avión Aeropuerto + Ajustes + Minimizar)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            elevation = dp(10).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(COLOR_PANEL_BG)
                setStroke(dp(1), COLOR_STROKE)
            }

            val shieldThumb = ImageView(this@OverlayShieldService).apply {
                setImageResource(R.drawable.img_anthi_shield_round)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                    marginEnd = dp(6)
                }
                contentDescription = getString(R.string.brand_anthi)
            }
            addView(shieldThumb)

            val toggleBtn = TextView(this@OverlayShieldService).apply {
                tag = TAG_TOGGLE_BTN
                setTextColor(COLOR_DARK_TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                minimumWidth = dp(68)
                minimumHeight = dp(48)
                isFocusable = false
                isFocusableInTouchMode = false
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener {
                    OverlayStateBus.toggleEngineActive()
                }
            }
            addView(toggleBtn)

            val expressChip = TextView(this@OverlayShieldService).apply {
                tag = TAG_EXPRESS_CHIP
                text = "Express"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                minimumWidth = dp(62)
                minimumHeight = dp(48)
                isFocusable = false
                isFocusableInTouchMode = false
                setPadding(dp(8), dp(6), dp(8), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(4)
                }
                setOnClickListener {
                    OverlayStateBus.toggleOnlyExpress()
                }
            }
            addView(expressChip)

            // Botón toggle de avión (Solo Aeropuerto) — área de clic independiente del arrastre de la burbuja
            val airportBtn = ImageView(this@OverlayShieldService).apply {
                tag = TAG_AIRPORT_BTN
                setImageResource(R.drawable.ic_airplane_toggle)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "Alternar modo Solo Aeropuerto"
                minimumWidth = dp(48)
                minimumHeight = dp(48)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                isClickable = true
                isFocusable = false
                isFocusableInTouchMode = false
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                    marginStart = dp(4)
                }
                setOnClickListener {
                    OverlayStateBus.toggleOnlyAirportMode()
                }
            }
            addView(airportBtn)

            val settingsBtn = TextView(this@OverlayShieldService).apply {
                text = "⚙"
                contentDescription = "Abrir ajustes"
                setTextColor(COLOR_TEXT_LIGHT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
                minimumWidth = dp(48)
                minimumHeight = dp(48)
                isFocusable = false
                isFocusableInTouchMode = false
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                    marginStart = dp(4)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(COLOR_MINIMIZE_BG)
                    setStroke(dp(1), COLOR_STROKE)
                }
                setOnClickListener {
                    if (OverlayStateBus.state.value.isEngineActive) {
                        // No traer ANTHI DRIVER 2 al frente mientras el modo escucha esté activo
                        OverlayStateBus.updateAccessibilityStatus(
                            connected = OverlayStateBus.state.value.isAccessibilityConnected,
                            note = "Pausa el escudo para abrir ajustes"
                        )
                        return@setOnClickListener
                    }
                    val launchIntent = Intent(this@OverlayShieldService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    runCatching { startActivity(launchIntent) }
                }
            }
            addView(settingsBtn)

            val minimizeBtn = TextView(this@OverlayShieldService).apply {
                text = "-"
                contentDescription = getString(R.string.overlay_minimize_cd)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                minimumWidth = dp(48)
                minimumHeight = dp(48)
                isFocusable = false
                isFocusableInTouchMode = false
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                    marginStart = dp(4)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(COLOR_MINIMIZE_BG)
                    setStroke(dp(1), COLOR_STROKE)
                }
                setOnClickListener {
                    OverlayStateBus.setPanelExpanded(false)
                }
            }
            addView(minimizeBtn)
        }
        expandedView = panel
    }

    private fun observeOverlayState() {
        scope.launch {
            OverlayStateBus.state.collectLatest { runtime ->
                updateNotification(runtime.isEngineActive, runtime.isAutoPaused)
                applyVisualState(
                    isActive = runtime.isEngineActive,
                    isAutoPaused = runtime.isAutoPaused,
                    onlyExpressEnabled = runtime.onlyExpressEnabled,
                    onlyAirportModeEnabled = runtime.onlyAirportModeEnabled
                )
                swapDisplayedView(runtime.isPanelExpanded)
            }
        }
    }

    private fun applyVisualState(
        isActive: Boolean,
        isAutoPaused: Boolean,
        onlyExpressEnabled: Boolean,
        onlyAirportModeEnabled: Boolean
    ) {
        val ringColor = when {
            isAutoPaused -> COLOR_AUTO_PAUSE_AMBER
            isActive -> COLOR_ACTIVE_ORANGE
            else -> COLOR_PAUSED_STROKE
        }
        val toggleBg = when {
            isAutoPaused -> COLOR_MINIMIZE_BG
            isActive -> COLOR_ACTIVE_ORANGE
            else -> COLOR_MINIMIZE_BG
        }
        val toggleTextColor = when {
            isAutoPaused -> COLOR_AUTO_PAUSE_AMBER
            isActive -> COLOR_DARK_TEXT
            else -> COLOR_HIGHLIGHT_ORANGE
        }
        compactView?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(COLOR_PANEL_BG)
            setStroke(
                dp(3),
                when {
                    isAutoPaused -> COLOR_AUTO_PAUSE_AMBER
                    onlyAirportModeEnabled -> COLOR_AIRPORT_ACTIVE
                    isActive -> COLOR_ACTIVE_ORANGE
                    else -> COLOR_HIGHLIGHT_ORANGE
                }
            )
        }

        val autoPauseBadge = compactView?.findViewWithTag<ImageView>(TAG_AUTO_PAUSE_BADGE)
        autoPauseBadge?.visibility = if (isAutoPaused) View.VISIBLE else View.GONE

        val toggleBtn = expandedView?.findViewWithTag<TextView>(TAG_TOGGLE_BTN)
        toggleBtn?.apply {
            text = when {
                isAutoPaused -> "Pausa"
                isActive -> "Activo"
                else -> "Activar"
            }
            setTextColor(toggleTextColor)
            if (isAutoPaused) {
                val pauseDrawable = getDrawable(R.drawable.ic_pause_amber)?.mutate()?.apply {
                    setTint(COLOR_AUTO_PAUSE_AMBER)
                }
                compoundDrawablePadding = dp(3)
                setCompoundDrawablesRelativeWithIntrinsicBounds(pauseDrawable, null, null, null)
            } else {
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(toggleBg)
                if (!isActive || isAutoPaused) {
                    setStroke(dp(1), ringColor)
                }
            }
        }

        val expressChip = expandedView?.findViewWithTag<TextView>(TAG_EXPRESS_CHIP)
        expressChip?.apply {
            setTextColor(if (onlyExpressEnabled) COLOR_DARK_TEXT else COLOR_TEXT_LIGHT)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                if (onlyExpressEnabled) {
                    setColor(COLOR_HIGHLIGHT_ORANGE)
                    setStroke(dp(1), COLOR_HIGHLIGHT_ORANGE)
                } else {
                    setColor(COLOR_MINIMIZE_BG)
                    setStroke(dp(1), COLOR_STROKE)
                }
            }
        }

        val airportBtn = expandedView?.findViewWithTag<ImageView>(TAG_AIRPORT_BTN)
        airportBtn?.apply {
            contentDescription = if (onlyAirportModeEnabled) {
                "Solo Aeropuerto activo — tocar para volver a modo normal"
            } else {
                "Modo normal — tocar para activar Solo Aeropuerto"
            }
            imageTintList = ColorStateList.valueOf(
                if (onlyAirportModeEnabled) COLOR_DARK_TEXT else COLOR_AIRPORT_INACTIVE_ICON
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (onlyAirportModeEnabled) {
                    setColor(COLOR_AIRPORT_ACTIVE)
                    setStroke(dp(1), COLOR_AIRPORT_ACTIVE)
                } else {
                    setColor(COLOR_MINIMIZE_BG)
                    setStroke(dp(1), COLOR_STROKE)
                }
            }
        }
    }

    private fun swapDisplayedView(expanded: Boolean) {
        val params = layoutParams ?: return
        val target = if (expanded) expandedView else compactView
        val other = if (expanded) compactView else expandedView

        if (other?.parent != null) {
            runCatching { windowManager.removeView(other) }
        }
        val metrics = resources.displayMetrics
        params.y = savedYPositionPx.coerceIn(dp(0), (metrics.heightPixels - dp(120)).coerceAtLeast(dp(0)))
        params.x = if (expanded) {
            if (activeEdgeRight) (metrics.widthPixels - dp(352)).coerceAtLeast(dp(8)) else dp(8)
        } else {
            if (activeEdgeRight) (metrics.widthPixels - dp(66)).coerceAtLeast(dp(8)) else dp(8)
        }

        if (target != null && target.parent == null) {
            runCatching { windowManager.addView(target, params) }
        } else if (target != null) {
            safeUpdateViewLayout(target, params)
        }
    }

    private fun safeUpdateViewLayout(view: View, params: WindowManager.LayoutParams) {
        if (view.parent != null) {
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun removeCurrentViews() {
        compactView?.let { if (it.parent != null) runCatching { windowManager.removeView(it) } }
        expandedView?.let { if (it.parent != null) runCatching { windowManager.removeView(it) } }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_channel_description)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(isActive: Boolean, isAutoPaused: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val toggleIntent = Intent(this, OverlayShieldService::class.java).apply {
            action = ACTION_TOGGLE_ACTIVE
        }
        val togglePending = PendingIntent.getService(
            this,
            1,
            toggleIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val statusText = when {
            isAutoPaused -> getString(R.string.overlay_notif_auto_paused)
            isActive -> getString(R.string.overlay_notif_active)
            else -> getString(R.string.overlay_notif_paused)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle(getString(R.string.overlay_notif_title))
            .setContentText(statusText)
            .setSmallIcon(R.drawable.img_anthi_shield)
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    when {
                        isAutoPaused -> "Reanudar"
                        isActive -> "Pausar"
                        else -> "Activar"
                    },
                    togglePending
                ).build()
            )
            .build()
    }

    private fun updateNotification(isActive: Boolean, isAutoPaused: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(isActive, isAutoPaused))
    }

    private fun startForegroundSafely(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        const val ACTION_STOP = "com.anthi.driver.didi.OVERLAY_STOP"
        const val ACTION_TOGGLE_ACTIVE = "com.anthi.driver.didi.OVERLAY_TOGGLE_ACTIVE"
        private const val CHANNEL_ID = "anthi_didi_overlay_channel"
        private const val NOTIFICATION_ID = 2047
        private const val TAG_TOGGLE_BTN = "toggle_btn"
        private const val TAG_EXPRESS_CHIP = "express_chip"
        private const val TAG_AIRPORT_BTN = "airport_btn"
        private const val TAG_AUTO_PAUSE_BADGE = "auto_pause_badge"
        private const val TAP_MAX_DURATION_MS = 400L

        private val COLOR_PANEL_BG = Color.parseColor("#F2171A22")
        private val COLOR_STROKE = Color.parseColor("#FF2A2F3D")
        private val COLOR_MINIMIZE_BG = Color.parseColor("#FF1E222D")
        private val COLOR_ACTIVE_ORANGE = Color.parseColor("#FFFF6B00")
        private val COLOR_HIGHLIGHT_ORANGE = Color.parseColor("#FFFF8C3B")
        private val COLOR_PAUSED_STROKE = Color.parseColor("#FFFF8C3B")
        private val COLOR_AUTO_PAUSE_AMBER = Color.parseColor("#FFF59E0B")
        private val COLOR_AIRPORT_ACTIVE = Color.parseColor("#FF10B981")
        private val COLOR_AIRPORT_INACTIVE_ICON = Color.parseColor("#FF9AA5B8")
        private val COLOR_TEXT_LIGHT = Color.parseColor("#FFF5F7FA")
        private val COLOR_DARK_TEXT = Color.parseColor("#FF0E1015")

        fun start(context: Context) {
            val intent = Intent(context, OverlayShieldService::class.java)
            val launched = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.isSuccess
            if (!launched) {
                runCatching { context.startService(intent) }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, OverlayShieldService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
            OverlayStateBus.setOverlayServiceRunning(false)
        }
    }
}
