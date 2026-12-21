package com.example.ui.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.theme.AnthiCyan
import com.example.ui.theme.AnthiDidiOrange
import com.example.ui.theme.AnthiDidiOrangeBright
import com.example.ui.theme.AnthiDidiOrangeContainer
import com.example.ui.theme.AnthiEmerald
import com.example.ui.theme.AnthiGold
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateStroke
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
    onSetPanelExpanded: (Boolean) -> Unit,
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

    DisposableEffect(lifecycleOwner, context) {
        val refreshStatuses = {
            val overlayGranted = Settings.canDrawOverlays(context)
            val accessibilityEnabled = isDidiAccessibilityEnabled(context)
            canDrawOverlay = overlayGranted
            isAccessibilityEnabled = accessibilityEnabled
            if (OverlayStateBus.state.value.isAccessibilityConnected != accessibilityEnabled) {
                OverlayStateBus.updateAccessibilityStatus(
                    connected = accessibilityEnabled,
                    note = if (accessibilityEnabled) {
                        "Accesibilidad DiDi conectada"
                    } else {
                        "Accesibilidad DiDi pendiente de activar"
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
    val serviceAccent by animateColorAsState(
        targetValue = if (overlayState.isEngineActive) AnthiDidiOrange else AnthiTextSecondary,
        label = "service_accent"
    )
    val serviceBorderColor by animateColorAsState(
        targetValue = if (overlayState.isEngineActive) AnthiDidiOrange.copy(alpha = 0.72f) else AnthiSlateStroke,
        label = "service_border"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: ANTHI DRIVER • DiDi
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
                    border = BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.45f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_anthi_shield),
                        contentDescription = "Escudo ANTHI",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp)
                            .clip(RoundedCornerShape(11.dp))
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "ANTHI DRIVER",
                            style = MaterialTheme.typography.titleLarge,
                            color = AnthiTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.titleLarge,
                            color = AnthiDidiOrange
                        )
                        Text(
                            text = "DiDi",
                            style = MaterialTheme.typography.titleLarge,
                            color = AnthiDidiOrangeBright,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = activeRecord?.phoneE164?.ifBlank { "Sin celular" } ?: "Sesión local",
                        style = MaterialTheme.typography.labelSmall,
                        color = AnthiTextSecondary
                    )
                }
            }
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

        // Compact Status Summary Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompactStatusChip(
                label = "Servicio",
                value = if (overlayState.isEngineActive) "ACTIVO" else "PAUSADO",
                accent = if (overlayState.isEngineActive) AnthiDidiOrangeBright else AnthiTextSecondary,
                modifier = Modifier.weight(1f)
            )
            CompactStatusChip(
                label = "Burbuja",
                value = if (overlayState.isOverlayServiceRunning) "VISIBLE" else if (canDrawOverlay) "LISTA" else "PERMISO",
                accent = when {
                    overlayState.isOverlayServiceRunning -> AnthiEmerald
                    canDrawOverlay -> AnthiDidiOrangeBright
                    else -> AnthiGold
                },
                modifier = Modifier.weight(1f)
            )
            CompactStatusChip(
                label = "Accesib.",
                value = if (isAccessibilityActive) "OK" else "PEND.",
                accent = if (isAccessibilityActive) AnthiEmerald else AnthiDidiOrangeBright,
                modifier = Modifier.weight(1f)
            )
        }

        // Card 1: Servicio Principal
        AnthiCard(borderColor = serviceBorderColor) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Servicio",
                        style = MaterialTheme.typography.labelMedium,
                        color = AnthiTextSecondary
                    )
                    Text(
                        text = if (overlayState.isEngineActive) "ACTIVO" else "PAUSADO",
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (overlayState.isEngineActive) AnthiDidiOrangeBright else AnthiTextPrimary
                    )
                    Text(
                        text = overlayState.lastStatusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(
                    label = if (overlayState.isEngineActive) "EN LÍNEA" else "EN ESPERA",
                    accentColor = serviceAccent
                )
            }

            Button(
                onClick = onToggleEngineActive,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (overlayState.isEngineActive) AnthiSlateElevated else AnthiDidiOrange,
                    contentColor = if (overlayState.isEngineActive) AnthiDidiOrangeBright else AnthiObsidian
                ),
                border = if (overlayState.isEngineActive) {
                    BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.65f))
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("manual_engine_toggle_button")
            ) {
                Icon(
                    imageVector = if (overlayState.isEngineActive) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (overlayState.isEngineActive) "Pausar Servicio" else "Activar Servicio",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            // Solo Express Manual Quick Toggle
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (overlayState.onlyExpressEnabled) {
                    AnthiDidiOrangeContainer
                } else {
                    AnthiSlateElevated
                },
                border = BorderStroke(
                    1.dp,
                    if (overlayState.onlyExpressEnabled) {
                        AnthiDidiOrange.copy(alpha = 0.65f)
                    } else {
                        AnthiSlateStroke
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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

            // Compact Rule Snapshot Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MonoMetricChip(
                    label = "Recogida",
                    value = DistanceNormalizer.formatMeters(ruleConfig.maxPickupMeters),
                    accent = AnthiDidiOrangeBright,
                    modifier = Modifier.weight(1f)
                )
                MonoMetricChip(
                    label = "Corto <=",
                    value = DistanceNormalizer.formatMeters(ruleConfig.shortTripThresholdMeters),
                    accent = AnthiCyan,
                    modifier = Modifier.weight(1f)
                )
                MonoMetricChip(
                    label = "Bloq.",
                    value = "${ruleConfig.blockedZones.size}",
                    accent = AnthiGold,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Card 2: Burbuja flotante (Overlay) — ícono directamente clicable, sin botones redundantes cuando el permiso está OK
        AnthiCard(
            borderColor = if (overlayState.isOverlayServiceRunning) {
                AnthiEmerald.copy(alpha = 0.45f)
            } else {
                AnthiSlateStroke
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val overlayAccent = when {
                        overlayState.isOverlayServiceRunning -> AnthiEmerald
                        canDrawOverlay -> AnthiDidiOrangeBright
                        else -> AnthiGold
                    }
                    Surface(
                        onClick = {
                            val grantedNow = Settings.canDrawOverlays(context)
                            canDrawOverlay = grantedNow
                            if (overlayState.isOverlayServiceRunning) {
                                OverlayShieldService.stop(context)
                            } else if (grantedNow) {
                                OverlayShieldService.start(context)
                            } else {
                                openOverlayPermissionSettings(context)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (overlayState.isOverlayServiceRunning) {
                            AnthiEmerald.copy(alpha = 0.16f)
                        } else {
                            AnthiDidiOrangeContainer
                        },
                        border = BorderStroke(1.dp, overlayAccent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overlay_service_toggle_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Layers,
                                contentDescription = when {
                                    overlayState.isOverlayServiceRunning -> "Ocultar burbuja flotante"
                                    canDrawOverlay -> "Mostrar burbuja flotante"
                                    else -> "Conceder permiso de burbuja flotante"
                                },
                                tint = overlayAccent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Burbuja flotante",
                            style = MaterialTheme.typography.titleMedium,
                            color = AnthiTextPrimary
                        )
                        Text(
                            text = when {
                                overlayState.isOverlayServiceRunning -> "Visible sobre DiDi · toca el ícono para ocultar"
                                canDrawOverlay -> "Permiso OK · toca el ícono para mostrar"
                                else -> "Toca el ícono para conceder permiso"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary
                        )
                    }
                }
                StatusPill(
                    label = when {
                        overlayState.isOverlayServiceRunning -> "ACTIVA"
                        canDrawOverlay -> "LISTA"
                        else -> "PERMISO"
                    },
                    accentColor = when {
                        overlayState.isOverlayServiceRunning -> AnthiEmerald
                        canDrawOverlay -> AnthiDidiOrangeBright
                        else -> AnthiGold
                    }
                )
            }

            if (!canDrawOverlay) {
                OutlinedButton(
                    onClick = { openOverlayPermissionSettings(context) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AnthiDidiOrangeBright
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("overlay_permission_button")
                ) {
                    Text("Conceder permiso", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Card 3: Accesibilidad — ícono directamente clicable, sin botón redundante cuando está conectado
        AnthiCard(
            borderColor = if (isAccessibilityActive) {
                AnthiEmerald.copy(alpha = 0.45f)
            } else {
                AnthiSlateStroke
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val accessAccent = if (isAccessibilityActive) AnthiEmerald else AnthiDidiOrangeBright
                    Surface(
                        onClick = { openAccessibilitySettings(context) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isAccessibilityActive) {
                            AnthiEmerald.copy(alpha = 0.16f)
                        } else {
                            AnthiDidiOrangeContainer
                        },
                        border = BorderStroke(1.dp, accessAccent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("accessibility_icon_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AccessibilityNew,
                                contentDescription = "Abrir ajustes de accesibilidad",
                                tint = accessAccent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Accesibilidad",
                            style = MaterialTheme.typography.titleMedium,
                            color = AnthiTextPrimary
                        )
                        Text(
                            text = if (isAccessibilityActive) {
                                "Conectada · toca el ícono para abrir ajustes"
                            } else {
                                "Toca el ícono para activar com.anthi.driver.didi"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary
                        )
                    }
                }
                StatusPill(
                    label = if (isAccessibilityActive) "OK" else "PENDIENTE",
                    accentColor = if (isAccessibilityActive) AnthiEmerald else AnthiDidiOrangeBright
                )
            }
            if (!isAccessibilityActive) {
                OutlinedButton(
                    onClick = { openAccessibilitySettings(context) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AnthiDidiOrangeBright
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_accessibility_settings_button")
                ) {
                    Text(
                        text = "Activar en ajustes",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Interactive Floating Shield Manual Preview Sandbox
        AnthiCard {
            SectionHeader(
                title = "Escudo flotante ANTHI",
                subtitle = "Repliegue y despliegue manual. Arrastra para mover; toque corto abre la barra.",
                icon = Icons.Default.Shield,
                accent = AnthiDidiOrangeBright
            )

            FloatingShieldPreviewSandbox(
                isActive = overlayState.isEngineActive,
                isExpanded = overlayState.isPanelExpanded,
                onlyExpressEnabled = overlayState.onlyExpressEnabled,
                onToggleActive = onToggleEngineActive,
                onToggleOnlyExpress = onToggleOnlyExpress,
                onExpand = { onSetPanelExpanded(true) },
                onCollapse = { onSetPanelExpanded(false) }
            )
        }

        // Admin Panel (preserved for andrezmelo13@gmail.com)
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

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun CompactStatusChip(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = AnthiSlateElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = AnthiTextSecondary,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FloatingShieldPreviewSandbox(
    isActive: Boolean,
    isExpanded: Boolean,
    onlyExpressEnabled: Boolean,
    onToggleActive: () -> Unit,
    onToggleOnlyExpress: () -> Unit,
    onExpand: () -> Unit,
    onCollapse: () -> Unit
) {
    val ringColor = if (isActive) AnthiEmerald else AnthiDidiOrange
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(142.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AnthiObsidian)
            .border(1.dp, AnthiSlateStroke, RoundedCornerShape(16.dp))
            .padding(10.dp)
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val bubbleSizePx = with(density) { 58.dp.toPx() }

        var offsetX by remember { mutableFloatStateOf((maxWidthPx - bubbleSizePx).coerceAtLeast(0f)) }
        var offsetY by remember { mutableFloatStateOf((maxHeightPx - bubbleSizePx) / 2f) }

        Text(
            text = if (isExpanded) "Barra desplegada (control manual)" else "Escudo compacto (arrastrable)",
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
                    .size(58.dp)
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
                    painter = painterResource(id = R.drawable.img_anthi_shield),
                    contentDescription = "Escudito compacto ANTHI",
                    modifier = Modifier.size(38.dp)
                )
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
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_anthi_shield),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp)
                    )
                    Button(
                        onClick = onToggleActive,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ringColor,
                            contentColor = AnthiObsidian
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("preview_bar_toggle_button")
                    ) {
                        Text(
                            text = if (isActive) "ACTIVO" else "PAUSADO",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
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
                                text = "Solo Express",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (onlyExpressEnabled) AnthiObsidian else AnthiTextPrimary
                            )
                        }
                    }
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier.testTag("preview_bar_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloseFullscreen,
                            contentDescription = "Guardar/Minimizar barra flotante",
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

