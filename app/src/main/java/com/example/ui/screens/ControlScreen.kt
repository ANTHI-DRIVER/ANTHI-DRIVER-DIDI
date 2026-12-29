package com.example.ui.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.didi.DidiAccessibilityService
import com.example.license.ActivationLicenseRecord
import com.example.license.SharedBackendContract
import com.example.overlay.OverlayRuntimeState
import com.example.overlay.OverlayShieldService
import com.example.overlay.OverlayStateBus
import com.example.rules.DistanceNormalizer
import com.example.rules.RuleConfig
import com.example.ui.components.AnthiCard
import com.example.ui.components.MonoMetricChip
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AnthiDidiOrange
import com.example.ui.theme.AnthiDidiOrangeBright
import com.example.ui.theme.AnthiDidiOrangeContainer
import com.example.ui.theme.AnthiEmerald
import com.example.ui.theme.AnthiGold
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateStroke
import com.example.ui.theme.AnthiSlateSurface
import com.example.ui.theme.AnthiTextPrimary
import com.example.ui.theme.AnthiTextSecondary
import kotlin.math.roundToInt

@Composable
fun ControlScreen(
    overlayState: OverlayRuntimeState,
    ruleConfig: RuleConfig,
    activeRecord: ActivationLicenseRecord?,
    isAdminUser: Boolean,
    adminRecords: List<ActivationLicenseRecord>,
    onToggleEngineActive: () -> Unit,
    onToggleOnlyExpress: () -> Unit,
    onToggleOnlyAirportMode: () -> Unit = {},
    onToggleAirportExtended4km: () -> Unit = {},
    onSetPanelExpanded: (Boolean) -> Unit,
    onOpenSettings: () -> Unit = {},
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var canDrawOverlay by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }
    var isAccessibilityEnabled by remember {
        mutableStateOf(isDidiAccessibilityEnabled(context))
    }
    var isBatteryUnrestricted by remember {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }
    var showPreview by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val refreshStatuses = {
            val overlayGranted = Settings.canDrawOverlays(context)
            val accessibilityEnabled = isDidiAccessibilityEnabled(context)
            val batteryUnrestricted = isIgnoringBatteryOptimizations(context)
            canDrawOverlay = overlayGranted
            isAccessibilityEnabled = accessibilityEnabled
            isBatteryUnrestricted = batteryUnrestricted
            if (OverlayStateBus.state.value.isAccessibilityConnected != accessibilityEnabled) {
                OverlayStateBus.updateAccessibilityStatus(
                    connected = accessibilityEnabled,
                    note = if (accessibilityEnabled) {
                        "Accesibilidad conectada"
                    } else {
                        "Accesibilidad pendiente"
                    }
                )
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStatuses()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        refreshStatuses()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val isAccessibilityActive = overlayState.isAccessibilityConnected || isAccessibilityEnabled
    val isOverlayOpen = overlayState.isOverlayServiceRunning
    val activeAccent by animateColorAsState(
        targetValue = when {
            overlayState.isAutoPaused -> AnthiGold
            overlayState.isEngineActive -> AnthiDidiOrange
            else -> AnthiTextSecondary
        },
        label = "active_accent"
    )

    val handleOverlayAction = {
        val grantedNow = Settings.canDrawOverlays(context)
        canDrawOverlay = grantedNow
        if (overlayState.isOverlayServiceRunning) {
            OverlayShieldService.stop(context)
        } else if (grantedNow) {
            OverlayShieldService.start(context)
        } else {
            openOverlayPermissionSettings(context)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Encabezado corto: escudo + título + subtítulo + chip de código/estado
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AnthiDidiOrangeContainer,
                    border = BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.5f)),
                    modifier = Modifier.size(46.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_anthi_shield),
                        contentDescription = "Escudo ANTHI DRIVER 2",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ANTHI DRIVER 2",
                        style = MaterialTheme.typography.titleLarge,
                        color = AnthiTextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeRecord?.phoneE164?.ifBlank { "Sin celular" } ?: "Sesión local",
                        style = MaterialTheme.typography.labelSmall,
                        color = AnthiTextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StatusPill(
                    label = activeRecord?.code?.take(10)?.ifBlank { null }
                        ?: if (overlayState.isEngineActive) "ACTIVO" else "LISTO",
                    accentColor = if (overlayState.isEngineActive) AnthiDidiOrangeBright else AnthiTextSecondary
                )
                IconButton(
                    onClick = onLogout,
                    modifier = Modifier.testTag("logout_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Cerrar sesión",
                        tint = AnthiTextSecondary
                    )
                }
            }
        }

        // 2. Franja de estado compacta con ícono de ajustes a la derecha
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = AnthiSlateSurface,
            border = BorderStroke(
                1.dp,
                when {
                    overlayState.isAutoPaused -> AnthiGold.copy(alpha = 0.65f)
                    overlayState.isEngineActive -> AnthiDidiOrange.copy(alpha = 0.5f)
                    else -> AnthiSlateStroke
                }
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(activeAccent)
                    )
                    Column {
                        Text(
                            text = when {
                                overlayState.isAutoPaused -> "Pausa auto — viaje tomado"
                                overlayState.isEngineActive -> "Escaneo activo"
                                else -> "Servicio en espera"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (overlayState.isAutoPaused) AnthiGold else AnthiTextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = overlayState.lastStatusNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("control_open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Abrir ajustes y modo técnico",
                        tint = AnthiDidiOrangeBright
                    )
                }
            }
        }

        // 3. Cuadrícula 2x2 principal de toque directo
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Fila 1: chips clicables directos de Burbuja, Accesibilidad y Batería (paridad visual)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DirectStatusTile(
                    title = "Burbuja",
                    statusLabel = when {
                        isOverlayOpen -> "Activa"
                        canDrawOverlay -> "Permiso OK"
                        else -> "Dar permiso"
                    },
                    icon = Icons.Default.Layers,
                    isOk = canDrawOverlay || isOverlayOpen,
                    accent = when {
                        isOverlayOpen -> AnthiEmerald
                        canDrawOverlay -> AnthiDidiOrangeBright
                        else -> AnthiGold
                    },
                    onClick = { handleOverlayAction() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("overlay_permission_chip")
                )
                DirectStatusTile(
                    title = "Accesibilidad",
                    statusLabel = if (isAccessibilityActive) "OK" else "Pendiente",
                    icon = Icons.Default.AccessibilityNew,
                    isOk = isAccessibilityActive,
                    accent = if (isAccessibilityActive) AnthiEmerald else AnthiGold,
                    onClick = { openAccessibilitySettings(context) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("accessibility_icon_button")
                )
                DirectStatusTile(
                    title = "Batería",
                    statusLabel = if (isBatteryUnrestricted) "Sin restricción" else "Optimizada",
                    icon = if (isBatteryUnrestricted) Icons.Default.BatteryChargingFull else Icons.Default.BatteryAlert,
                    isOk = isBatteryUnrestricted,
                    accent = if (isBatteryUnrestricted) AnthiEmerald else AnthiGold,
                    onClick = { openBatteryOptimizationSettings(context) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("battery_optimization_chip")
                )
            }

            // Fila 2: Botón primario Abrir/Cerrar Burbuja + Botón secundario Activar/Pausar servicio
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { handleOverlayAction() },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isOverlayOpen) AnthiSlateElevated else AnthiDidiOrange,
                        contentColor = if (isOverlayOpen) AnthiDidiOrangeBright else AnthiObsidian
                    ),
                    border = if (isOverlayOpen) {
                        BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.7f))
                    } else {
                        null
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("overlay_service_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isOverlayOpen) "Cerrar Burbuja" else "Abrir Burbuja",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = onToggleEngineActive,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (overlayState.isEngineActive) AnthiDidiOrange else AnthiSlateSurface,
                        contentColor = if (overlayState.isEngineActive) AnthiObsidian else AnthiTextPrimary
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (overlayState.isEngineActive) AnthiDidiOrangeBright else AnthiSlateStroke
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("manual_engine_toggle_button")
                ) {
                    Icon(
                        imageVector = if (overlayState.isEngineActive) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (overlayState.isEngineActive) "Pausar" else "Activar",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // 4. Fila horizontal de 3 métricas compactas (Recogida, Corto, Bloqueadas)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = AnthiSlateSurface,
            border = BorderStroke(1.dp, AnthiSlateStroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val displayCeiling = if (ruleConfig.onlyAirportModeEnabled) {
                    ruleConfig.effectiveAirportPickupCeiling()
                } else {
                    ruleConfig.effectiveNormalPickupCeiling()
                }
                MonoMetricChip(
                    label = if (ruleConfig.onlyAirportModeEnabled) "Aero máx" else "Recogida",
                    value = DistanceNormalizer.formatMeters(displayCeiling),
                    accent = AnthiDidiOrangeBright,
                    modifier = Modifier.weight(1f)
                )
                MonoMetricChip(
                    label = "Corto",
                    value = DistanceNormalizer.formatMeters(ruleConfig.shortTripThresholdMeters),
                    accent = AnthiTextPrimary,
                    modifier = Modifier.weight(1f)
                )
                MonoMetricChip(
                    label = "Bloqueadas",
                    value = "${ruleConfig.blockedZones.size}",
                    accent = AnthiGold,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 5. Acceso rápido manual: Solo Express (sincronizado con la burbuja y Reglas)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (overlayState.onlyExpressEnabled) AnthiDidiOrangeContainer else AnthiSlateSurface,
            border = BorderStroke(
                1.dp,
                if (overlayState.onlyExpressEnabled) AnthiDidiOrange.copy(alpha = 0.65f) else AnthiSlateStroke
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = if (overlayState.onlyExpressEnabled) AnthiDidiOrangeBright else AnthiTextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Solo Express",
                            style = MaterialTheme.typography.titleSmall,
                            color = AnthiTextPrimary
                        )
                        Text(
                            text = "Omite tarjetas Pon Tu Precio",
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary
                        )
                    }
                }
                Switch(
                    checked = overlayState.onlyExpressEnabled,
                    onCheckedChange = { onToggleOnlyExpress() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AnthiObsidian,
                        checkedTrackColor = AnthiDidiOrange,
                        uncheckedThumbColor = AnthiTextSecondary,
                        uncheckedTrackColor = AnthiObsidian,
                        uncheckedBorderColor = AnthiSlateStroke
                    ),
                    modifier = Modifier.testTag("control_only_express_switch")
                )
            }
        }

        // 5b. Acceso rápido manual: Solo Aeropuerto (caza rápida sin bloqueo por monto)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (ruleConfig.onlyAirportModeEnabled) AnthiDidiOrangeContainer else AnthiSlateSurface,
            border = BorderStroke(
                1.dp,
                if (ruleConfig.onlyAirportModeEnabled) AnthiDidiOrange.copy(alpha = 0.65f) else AnthiSlateStroke
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FlightTakeoff,
                            contentDescription = null,
                            tint = if (ruleConfig.onlyAirportModeEnabled) AnthiDidiOrangeBright else AnthiTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Solo Aeropuerto",
                                style = MaterialTheme.typography.titleSmall,
                                color = AnthiTextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "Sin bloqueo por monto · tope ${DistanceNormalizer.formatMeters(ruleConfig.effectiveAirportPickupCeiling())}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AnthiTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = ruleConfig.onlyAirportModeEnabled,
                        onCheckedChange = { onToggleOnlyAirportMode() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AnthiObsidian,
                            checkedTrackColor = AnthiDidiOrange,
                            uncheckedThumbColor = AnthiTextSecondary,
                            uncheckedTrackColor = AnthiObsidian,
                            uncheckedBorderColor = AnthiSlateStroke
                        ),
                        modifier = Modifier.testTag("control_only_airport_switch")
                    )
                }

                AnimatedVisibility(visible = ruleConfig.onlyAirportModeEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Extender techo hasta 4 km (opcional)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = ruleConfig.airportExtendedCeiling4kmEnabled,
                            onCheckedChange = { onToggleAirportExtended4km() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AnthiObsidian,
                                checkedTrackColor = AnthiDidiOrangeBright,
                                uncheckedThumbColor = AnthiTextSecondary,
                                uncheckedTrackColor = AnthiObsidian,
                                uncheckedBorderColor = AnthiSlateStroke
                            ),
                            modifier = Modifier.testTag("control_airport_extend_4km_switch")
                        )
                    }
                }
            }
        }

        // 6. Vista previa opcional colapsable del escudo/barra flotante (cerrada por defecto)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = AnthiSlateSurface,
            border = BorderStroke(1.dp, AnthiSlateStroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPreview = !showPreview }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = AnthiDidiOrangeBright,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Vista previa barra flotante",
                            style = MaterialTheme.typography.titleSmall,
                            color = AnthiTextPrimary
                        )
                    }
                    Icon(
                        imageVector = if (showPreview) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (showPreview) "Ocultar vista previa" else "Mostrar vista previa",
                        tint = AnthiTextSecondary
                    )
                }

                AnimatedVisibility(visible = showPreview) {
                    Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        FloatingShieldPreviewSandbox(
                            isActive = overlayState.isEngineActive,
                            isAutoPaused = overlayState.isAutoPaused,
                            isExpanded = overlayState.isPanelExpanded,
                            onlyExpressEnabled = overlayState.onlyExpressEnabled,
                            onlyAirportModeEnabled = ruleConfig.onlyAirportModeEnabled,
                            onToggleActive = onToggleEngineActive,
                            onToggleOnlyExpress = onToggleOnlyExpress,
                            onToggleOnlyAirportMode = onToggleOnlyAirportMode,
                            onExpand = { onSetPanelExpanded(true) },
                            onCollapse = { onSetPanelExpanded(false) }
                        )
                    }
                }
            }
        }

        // Panel Administrador (conservado para andrezmelo13@gmail.com)
        if (isAdminUser) {
            AnthiCard(borderColor = AnthiGold.copy(alpha = 0.55f)) {
                SectionHeader(
                    title = "Panel Administrador ANTHI",
                    subtitle = "Acceso conservado para ${SharedBackendContract.ADMIN_EMAILS.joinToString()}",
                    icon = Icons.Default.AdminPanelSettings,
                    accent = AnthiGold
                )
                Text(
                    text = "Base compartida: ${SharedBackendContract.FIREBASE_PROJECT_ID} / ${SharedBackendContract.COLLECTION_ACTIVATION_CODES}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AnthiGold
                )
                if (adminRecords.isEmpty()) {
                    Text(
                        text = "Sin licencias en caché local en esta sesión.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary
                    )
                } else {
                    adminRecords.forEach { rec ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AnthiSlateElevated,
                            border = BorderStroke(1.dp, AnthiSlateStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${rec.code} · ${rec.edition.uppercase()}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AnthiDidiOrangeBright
                                )
                                Text(
                                    text = "${rec.phoneE164} · ${rec.email}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AnthiTextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun DirectStatusTile(
    title: String,
    statusLabel: String,
    icon: ImageVector,
    isOk: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = AnthiSlateSurface,
        border = BorderStroke(1.dp, if (isOk) accent.copy(alpha = 0.45f) else AnthiSlateStroke),
        modifier = modifier.height(98.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "$title: $statusLabel",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = AnthiTextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FloatingShieldPreviewSandbox(
    isActive: Boolean,
    isAutoPaused: Boolean,
    isExpanded: Boolean,
    onlyExpressEnabled: Boolean,
    onlyAirportModeEnabled: Boolean,
    onToggleActive: () -> Unit,
    onToggleOnlyExpress: () -> Unit,
    onToggleOnlyAirportMode: () -> Unit,
    onExpand: () -> Unit,
    onCollapse: () -> Unit
) {
    val ringColor = when {
        isAutoPaused -> AnthiGold
        onlyAirportModeEnabled -> AnthiEmerald
        isActive -> AnthiDidiOrange
        else -> AnthiDidiOrangeBright
    }
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AnthiObsidian)
            .border(1.dp, AnthiSlateStroke, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val bubbleSizePx = with(density) { 56.dp.toPx() }

        var offsetX by remember { mutableFloatStateOf((maxWidthPx - bubbleSizePx).coerceAtLeast(0f)) }
        var offsetY by remember { mutableFloatStateOf((maxHeightPx - bubbleSizePx) / 2f) }

        Text(
            text = if (isExpanded) "Barra desplegada" else "Toca o arrastra el escudo",
            style = MaterialTheme.typography.labelSmall,
            color = AnthiTextSecondary,
            modifier = Modifier.align(Alignment.TopStart)
        )

        if (!isExpanded) {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            offsetX.coerceIn(0f, (maxWidthPx - bubbleSizePx).coerceAtLeast(0f)).roundToInt(),
                            offsetY.coerceIn(0f, (maxHeightPx - bubbleSizePx).coerceAtLeast(0f)).roundToInt()
                        )
                    }
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(AnthiSlateElevated)
                    .border(3.dp, ringColor, CircleShape)
                    .pointerInput(maxWidthPx, maxHeightPx) {
                        detectDragGestures(
                            onDragEnd = {
                                val center = offsetX + bubbleSizePx / 2f
                                offsetX = if (center >= maxWidthPx / 2f) {
                                    (maxWidthPx - bubbleSizePx).coerceAtLeast(0f)
                                } else {
                                    0f
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                offsetX = (offsetX + dragAmount.x)
                                    .coerceIn(0f, (maxWidthPx - bubbleSizePx).coerceAtLeast(0f))
                                offsetY = (offsetY + dragAmount.y)
                                    .coerceIn(0f, (maxHeightPx - bubbleSizePx).coerceAtLeast(0f))
                            }
                        )
                    }
                    .clickable(onClick = onExpand)
                    .testTag("preview_compact_shield"),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_anthi_shield_round),
                    contentDescription = "Escudo compacto ANTHI DRIVER 2",
                    modifier = Modifier.size(46.dp)
                )
                if (isAutoPaused) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(19.dp)
                            .clip(CircleShape)
                            .background(AnthiGold)
                            .border(1.dp, AnthiObsidian, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PauseCircle,
                            contentDescription = "Pausa auto activa",
                            tint = AnthiObsidian,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("preview_expanded_bar"),
                shape = RoundedCornerShape(24.dp),
                color = AnthiSlateElevated,
                border = BorderStroke(1.dp, AnthiSlateStroke),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_anthi_shield_round),
                        contentDescription = null,
                        modifier = Modifier.size(26.dp)
                    )
                    Button(
                        onClick = onToggleActive,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = when {
                                isAutoPaused -> AnthiSlateSurface
                                isActive -> AnthiDidiOrange
                                else -> AnthiSlateSurface
                            },
                            contentColor = when {
                                isAutoPaused -> AnthiGold
                                isActive -> AnthiObsidian
                                else -> AnthiDidiOrangeBright
                            }
                        ),
                        border = when {
                            isAutoPaused -> BorderStroke(1.dp, AnthiGold)
                            !isActive -> BorderStroke(1.dp, AnthiDidiOrangeBright)
                            else -> null
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("preview_bar_toggle_button")
                    ) {
                        if (isAutoPaused) {
                            Icon(
                                imageVector = Icons.Default.PauseCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = when {
                                isAutoPaused -> "Pausa"
                                isActive -> "Activo"
                                else -> "Activar"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Surface(
                        onClick = onToggleOnlyExpress,
                        shape = RoundedCornerShape(16.dp),
                        color = if (onlyExpressEnabled) AnthiDidiOrangeBright else AnthiObsidian,
                        border = BorderStroke(
                            1.dp,
                            if (onlyExpressEnabled) AnthiDidiOrangeBright else AnthiSlateStroke
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("preview_bar_only_express_chip")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = "Express",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (onlyExpressEnabled) AnthiObsidian else AnthiTextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        onClick = onToggleOnlyAirportMode,
                        shape = CircleShape,
                        color = if (onlyAirportModeEnabled) AnthiEmerald else AnthiObsidian,
                        border = BorderStroke(
                            1.dp,
                            if (onlyAirportModeEnabled) AnthiEmerald else AnthiSlateStroke
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("preview_bar_airport_toggle")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.FlightTakeoff,
                                contentDescription = if (onlyAirportModeEnabled) {
                                    "Solo Aeropuerto activo"
                                } else {
                                    "Activar Solo Aeropuerto"
                                },
                                tint = if (onlyAirportModeEnabled) AnthiObsidian else AnthiTextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier.testTag("preview_bar_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloseFullscreen,
                            contentDescription = "Minimizar barra flotante",
                            tint = AnthiTextPrimary
                        )
                    }
                }
            }
        }
    }
}

internal fun isDidiAccessibilityEnabled(context: Context): Boolean {
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false

    val targetClass = DidiAccessibilityService::class.java.name
    val targetPackage = context.packageName
    return enabledServices
        .split(':')
        .mapNotNull { ComponentName.unflattenFromString(it.trim()) }
        .any { component ->
            component.packageName == targetPackage &&
                (component.className == targetClass ||
                    component.className.endsWith(".DidiAccessibilityService"))
        }
}

private fun openOverlayPermissionSettings(context: Context) {
    val directIntent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    val openedDirect = runCatching {
        context.startActivity(directIntent)
    }.isSuccess

    if (!openedDirect) {
        val fallbackIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(fallbackIntent) }
    }
}

private fun openAccessibilitySettings(context: Context) {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    runCatching { context.startActivity(intent) }
}

internal fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    } else {
        true
    }
}

private fun openBatteryOptimizationSettings(context: Context) {
    val openedSettings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(listIntent) }.isSuccess
    } else {
        false
    }

    if (!openedSettings) {
        val fallbackIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(fallbackIntent) }
    }
}
