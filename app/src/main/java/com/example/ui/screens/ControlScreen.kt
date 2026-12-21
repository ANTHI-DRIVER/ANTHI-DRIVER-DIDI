package com.example.ui.screens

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.license.ActivationLicenseRecord
import com.example.license.SharedBackendContract
import com.example.overlay.OverlayRuntimeState
import com.example.overlay.OverlayShieldService
import com.example.rules.DistanceNormalizer
import com.example.rules.RuleConfig
import com.example.ui.components.AnthiCard
import com.example.ui.components.MonoMetricChip
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AnthiCyan
import com.example.ui.theme.AnthiEmerald
import com.example.ui.theme.AnthiGold
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiOrange
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateStroke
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
    val canDrawOverlay = remember(overlayState.isOverlayServiceRunning) {
        Settings.canDrawOverlays(context)
    }

    val statusColor by animateColorAsState(
        targetValue = if (overlayState.isEngineActive) AnthiEmerald else AnthiOrange,
        label = "status_color"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Active Account Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.img_anthi_shield),
                    contentDescription = "Escudo ANTHI",
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "ANTHI DRIVER - DiDi",
                        style = MaterialTheme.typography.titleLarge,
                        color = AnthiGold
                    )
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

        // Main Manual Control Card (Verde = ACTIVO, Naranja = PAUSADO/OCUPADO)
        AnthiCard(borderColor = statusColor.copy(alpha = 0.55f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (overlayState.isEngineActive) "SERVICIO ACTIVO" else "PAUSADO / OCUPADO",
                        style = MaterialTheme.typography.headlineSmall,
                        color = statusColor
                    )
                    Text(
                        text = overlayState.lastStatusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary
                    )
                }
                StatusPill(
                    label = if (overlayState.isEngineActive) "VERDE" else "NARANJA",
                    accentColor = statusColor
                )
            }

            Button(
                onClick = onToggleEngineActive,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = statusColor,
                    contentColor = AnthiObsidian
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("manual_engine_toggle_button")
            ) {
                Icon(
                    imageVector = if (overlayState.isEngineActive) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (overlayState.isEngineActive) "Pausar Servicio (Naranja)" else "Activar Servicio (Verde)",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            // Quick Rule Snapshot Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MonoMetricChip(
                    label = "Recogida máx",
                    value = DistanceNormalizer.formatMeters(ruleConfig.maxPickupMeters),
                    accent = AnthiEmerald,
                    modifier = Modifier.weight(1f)
                )
                MonoMetricChip(
                    label = "Corto <=",
                    value = DistanceNormalizer.formatMeters(ruleConfig.shortTripThresholdMeters),
                    accent = AnthiCyan,
                    modifier = Modifier.weight(1f)
                )
                MonoMetricChip(
                    label = "Bloqueadas",
                    value = "${ruleConfig.blockedZones.size}",
                    accent = AnthiOrange,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Interactive Floating Shield Manual Preview Sandbox
        AnthiCard {
            SectionHeader(
                title = "Vista previa: Escudo flotante ANTHI",
                subtitle = "Arrastra el escudito para moverlo sin abrirlo. Toque corto despliega la barra.",
                icon = Icons.Default.Shield,
                accent = AnthiGold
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

        // Real System Overlay Control Card
        AnthiCard {
            SectionHeader(
                title = "Burbuja flotante real (Overlay)",
                subtitle = "Permiso SYSTEM_ALERT_WINDOW para mostrar sobre DiDi",
                icon = Icons.Default.Layers,
                accent = if (overlayState.isOverlayServiceRunning) AnthiEmerald else AnthiOrange
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    label = if (canDrawOverlay) "Permiso OK" else "Permiso pendiente",
                    accentColor = if (canDrawOverlay) AnthiEmerald else AnthiOrange
                )
                StatusPill(
                    label = if (overlayState.isOverlayServiceRunning) "Overlay activo" else "Overlay detenido",
                    accentColor = if (overlayState.isOverlayServiceRunning) AnthiEmerald else AnthiTextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { openOverlayPermissionSettings(context) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("overlay_permission_button")
                ) {
                    Text("Permiso", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = {
                        if (overlayState.isOverlayServiceRunning) {
                            OverlayShieldService.stop(context)
                        } else if (Settings.canDrawOverlays(context)) {
                            OverlayShieldService.start(context)
                        } else {
                            openOverlayPermissionSettings(context)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (overlayState.isOverlayServiceRunning) AnthiOrange else AnthiEmerald,
                        contentColor = AnthiObsidian
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("overlay_service_toggle_button")
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (overlayState.isOverlayServiceRunning) "Ocultar" else "Mostrar",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Accessibility Service Shortcut Card
        AnthiCard {
            SectionHeader(
                title = "Servicio de Accesibilidad DiDi",
                subtitle = "Aislado de inDrive · listo para calibrar IDs de DiDi",
                icon = Icons.Default.AccessibilityNew,
                accent = if (overlayState.isAccessibilityConnected) AnthiEmerald else AnthiCyan
            )
            StatusPill(
                label = if (overlayState.isAccessibilityConnected) "CONECTADO" else "DESCONECTADO",
                accentColor = if (overlayState.isAccessibilityConnected) AnthiEmerald else AnthiOrange
            )
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    runCatching { context.startActivity(intent) }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_accessibility_settings_button")
            ) {
                Text("Abrir ajustes de accesibilidad", style = MaterialTheme.typography.labelLarge)
            }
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
                                    color = AnthiEmerald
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
private fun FloatingShieldPreviewSandbox(
    isActive: Boolean,
    isExpanded: Boolean,
    onlyExpressEnabled: Boolean,
    onToggleActive: () -> Unit,
    onToggleOnlyExpress: () -> Unit,
    onExpand: () -> Unit,
    onCollapse: () -> Unit
) {
    val ringColor = if (isActive) AnthiEmerald else AnthiOrange
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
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
            text = if (isExpanded) "Barra desplegada (control manual)" else "Escudito compacto (arrastrable)",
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
                                // Snap magnético al borde izquierdo o derecho sin abrir panel ni cambiar estado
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
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_anthi_shield),
                        contentDescription = null,
                        modifier = Modifier.size(30.dp)
                    )
                    Button(
                        onClick = onToggleActive,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ringColor,
                            contentColor = AnthiObsidian
                        ),
                        shape = RoundedCornerShape(18.dp),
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
                        color = if (onlyExpressEnabled) AnthiCyan else AnthiObsidian,
                        border = BorderStroke(1.dp, if (onlyExpressEnabled) AnthiCyan else AnthiSlateStroke),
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
                                color = if (onlyExpressEnabled) AnthiObsidian else MaterialTheme.colorScheme.onSurface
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
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

private fun openOverlayPermissionSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    runCatching { context.startActivity(intent) }
}
