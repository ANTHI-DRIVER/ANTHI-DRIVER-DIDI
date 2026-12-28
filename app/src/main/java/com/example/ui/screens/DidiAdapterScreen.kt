package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.didi.DidiCalibrationProfile
import com.example.didi.DidiParseResult
import com.example.overlay.OverlayRuntimeState
import com.example.rules.DistanceNormalizer
import com.example.ui.components.AnthiCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AnthiCrimson
import com.example.ui.theme.AnthiCyan
import com.example.ui.theme.AnthiDidiOrange
import com.example.ui.theme.AnthiDidiOrangeBright
import com.example.ui.theme.AnthiDidiOrangeContainer
import com.example.ui.theme.AnthiEmerald
import com.example.ui.theme.AnthiGold
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiOrange
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateStroke
import com.example.ui.theme.AnthiTextPrimary
import com.example.ui.theme.AnthiTextSecondary

@Composable
fun DidiAdapterScreen(
    profile: DidiCalibrationProfile,
    overlayState: OverlayRuntimeState,
    parserResult: DidiParseResult?,
    onRunParserTest: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showTechnicalMode by remember { mutableStateOf(false) }

    BackHandler(enabled = showTechnicalMode) {
        showTechnicalMode = false
    }

    Crossfade(
        targetState = showTechnicalMode,
        label = "didi_tab_mode",
        modifier = modifier
    ) { inTechMode ->
        if (!inTechMode) {
            DidiOverviewContent(
                profile = profile,
                overlayState = overlayState,
                onOpenCalibration = { showTechnicalMode = true }
            )
        } else {
            DidiTechnicalCalibrationContent(
                profile = profile,
                parserResult = parserResult,
                onRunParserTest = onRunParserTest,
                onBack = { showTechnicalMode = false }
            )
        }
    }
}

@Composable
private fun DidiOverviewContent(
    profile: DidiCalibrationProfile,
    overlayState: OverlayRuntimeState,
    onOpenCalibration: () -> Unit
) {
    val topPercent = (profile.safeScrollTopRatio * 100).toInt()
    val bottomPercent = (profile.safeScrollBottomRatio * 100).toInt()
    val accessibilityOk = overlayState.isAccessibilityConnected

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Ajustes",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AnthiDidiOrangeBright,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "•",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AnthiDidiOrange,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "Lectura activa",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AnthiTextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                text = "Estado de conexión, franjas de pantalla y acceso a calibración.",
                style = MaterialTheme.typography.bodySmall,
                color = AnthiTextSecondary
            )
        }

        // 1. Estado del servicio de accesibilidad
        AnthiCard(
            borderColor = if (accessibilityOk) {
                AnthiEmerald.copy(alpha = 0.45f)
            } else {
                AnthiDidiOrange.copy(alpha = 0.45f)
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
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (accessibilityOk) {
                            AnthiEmerald.copy(alpha = 0.14f)
                        } else {
                            AnthiDidiOrangeContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (accessibilityOk) {
                                AnthiEmerald.copy(alpha = 0.45f)
                            } else {
                                AnthiDidiOrange.copy(alpha = 0.55f)
                            }
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AccessibilityNew,
                                contentDescription = "Estado de accesibilidad",
                                tint = if (accessibilityOk) AnthiEmerald else AnthiDidiOrangeBright,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Servicio de accesibilidad",
                            style = MaterialTheme.typography.titleMedium,
                            color = AnthiTextPrimary
                        )
                        Text(
                            text = if (accessibilityOk) {
                                "Listo para leer solicitudes"
                            } else {
                                "Pendiente de activar en Control"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AnthiTextSecondary
                        )
                    }
                }
                StatusPill(
                    label = if (accessibilityOk) "CONECTADO" else "PENDIENTE",
                    accentColor = if (accessibilityOk) AnthiEmerald else AnthiDidiOrangeBright
                )
            }
        }

        // 2. Último paquete detectado
        AnthiCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AnthiSlateElevated,
                    border = BorderStroke(1.dp, AnthiSlateStroke),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DirectionsCar,
                            contentDescription = "Último paquete detectado",
                            tint = AnthiDidiOrangeBright,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Último paquete detectado",
                        style = MaterialTheme.typography.titleSmall,
                        color = AnthiTextPrimary
                    )
                    Text(
                        text = overlayState.lastMatchedPackage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AnthiDidiOrangeBright,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Funciona aislado, sin interferir con otras apps.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AnthiTextSecondary
                    )
                }
            }
        }

        // 3. Resumen de franjas (sin jerga técnica)
        AnthiCard {
            SectionHeader(
                title = "Franjas de pantalla",
                subtitle = "Solo analiza la zona donde aparecen los viajes.",
                icon = Icons.Default.SwipeVertical,
                accent = AnthiDidiOrangeBright
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AnthiSlateElevated)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Parte superior · Ignorada",
                                style = MaterialTheme.typography.labelMedium,
                                color = AnthiTextPrimary
                            )
                            Text(
                                text = "Avisos, promociones y mensajes de estado",
                                style = MaterialTheme.typography.labelSmall,
                                color = AnthiTextSecondary
                            )
                        }
                        Text(
                            text = "0%–$topPercent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AnthiDidiOrangeContainer)
                        .padding(horizontal = 14.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Zona activa · Viajes",
                                style = MaterialTheme.typography.titleSmall,
                                color = AnthiDidiOrangeBright,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Tarifas, recogida y destino de cada solicitud",
                                style = MaterialTheme.typography.labelSmall,
                                color = AnthiTextPrimary
                            )
                        }
                        Text(
                            text = "$topPercent%–$bottomPercent%",
                            style = MaterialTheme.typography.labelMedium,
                            color = AnthiDidiOrangeBright,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AnthiSlateElevated)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Parte inferior · Ignorada",
                                style = MaterialTheme.typography.labelMedium,
                                color = AnthiTextPrimary
                            )
                            Text(
                                text = "Barra de navegación y botones del teléfono",
                                style = MaterialTheme.typography.labelSmall,
                                color = AnthiTextSecondary
                            )
                        }
                        Text(
                            text = "$bottomPercent%–100%",
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary
                        )
                    }
                }
            }
        }

        // 4. Acceso directo a Modo técnico / Calibración
        Surface(
            onClick = onOpenCalibration,
            shape = RoundedCornerShape(20.dp),
            color = AnthiSlateElevated,
            border = BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("open_didi_calibration_button")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AnthiDidiOrangeContainer,
                    border = BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.5f)),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = AnthiDidiOrangeBright,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Modo técnico / Calibración",
                        style = MaterialTheme.typography.titleMedium,
                        color = AnthiTextPrimary
                    )
                    Text(
                        text = "Probador de lectura, filtros y puntos de calibración",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Abrir calibración",
                    tint = AnthiDidiOrangeBright,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DidiTechnicalCalibrationContent(
    profile: DidiCalibrationProfile,
    parserResult: DidiParseResult?,
    onRunParserTest: (String) -> Unit,
    onBack: () -> Unit
) {
    var sampleCardText by remember {
        mutableStateOf(
            "Logros: ¡Completa 5 viajes y gana bono!\n" +
                "Saldo bajo: recarga tu billetera\n" +
                "$ 14.500\n" +
                "Recogida: 1,1 km\n" +
                "Viaje: 4,2 km\n" +
                "2 paradas\n" +
                "Aeropuerto El Dorado"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Secondary Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("close_didi_calibration_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver a Ajustes",
                    tint = AnthiDidiOrangeBright
                )
            }
            Column {
                Text(
                    text = "Modo técnico / Calibración",
                    style = MaterialTheme.typography.titleLarge,
                    color = AnthiTextPrimary
                )
                Text(
                    text = "Herramientas internas de lectura y calibración",
                    style = MaterialTheme.typography.labelSmall,
                    color = AnthiTextSecondary
                )
            }
        }

        // Interactive DiDi Parser Tester (moved out of main view)
        AnthiCard(borderColor = AnthiDidiOrange.copy(alpha = 0.5f)) {
            SectionHeader(
                title = "Probador de DidiParser",
                subtitle = "Pega líneas de una tarjeta de DiDi para validar el filtrado y la lectura",
                icon = Icons.Default.BugReport,
                accent = AnthiDidiOrangeBright
            )
            OutlinedTextField(
                value = sampleCardText,
                onValueChange = { sampleCardText = it },
                label = { Text("Texto simulado / capturado") },
                minLines = 5,
                maxLines = 9,
                colors = anthiTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("didi_parser_input")
            )
            Button(
                onClick = { onRunParserTest(sampleCardText) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AnthiDidiOrange,
                    contentColor = AnthiObsidian
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("run_didi_parser_button")
            ) {
                Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Probar Parser Aislado",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            parserResult?.let { result ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AnthiSlateElevated,
                    border = BorderStroke(1.dp, AnthiSlateStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (result) {
                            is DidiParseResult.ParsedOffer -> {
                                StatusPill(label = "TARJETA EXTRAÍDA", accentColor = AnthiEmerald)
                                Text(
                                    text = "Recogida: ${DistanceNormalizer.formatMeters(result.offer.pickupDistanceMeters)} · " +
                                        "Viaje: ${DistanceNormalizer.formatMeters(result.offer.tripDistanceMeters)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AnthiCyan
                                )
                                Text(
                                    text = "Tarifa: ${DistanceNormalizer.formatCop(result.offer.fareCop)} · " +
                                        "Paradas: ${result.offer.stopsCount} · Destino: ${result.offer.destinationText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AnthiTextPrimary
                                )
                                if (result.ignoredBannerLines.isNotEmpty()) {
                                    Text(
                                        text = "Banners ignorados (${result.ignoredBannerLines.size}):",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AnthiOrange
                                    )
                                    result.ignoredBannerLines.forEach {
                                        Text("✕ $it", style = MaterialTheme.typography.bodySmall, color = AnthiTextSecondary)
                                    }
                                }
                            }
                            is DidiParseResult.IgnoredBannerOrEmpty -> {
                                StatusPill(label = "IGNORADO", accentColor = AnthiOrange)
                                Text(result.reason, style = MaterialTheme.typography.bodySmall, color = AnthiTextSecondary)
                            }
                            is DidiParseResult.ForeignScreenDetected -> {
                                StatusPill(label = "PANTALLA AJENA → BACK", accentColor = AnthiCrimson)
                                Text(
                                    text = "Palabra disparadora: '${result.triggerKeyword}'. El servicio ejecutará GLOBAL_ACTION_BACK.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AnthiTextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Raw Calibration Checkpoints (moved out of main view)
        AnthiCard {
            SectionHeader(
                title = "Puntos de calibración (TODO_CALIB_*)",
                subtitle = "IDs de referencia de DidiCalibrationProfile",
                icon = Icons.Default.Build,
                accent = AnthiGold
            )
            CalibrationRow("Paquetes DiDi", profile.candidatePackages.joinToString(", "))
            CalibrationRow("Contenedor tarjeta", profile.cardContainerViewId)
            CalibrationRow("Tarifa", profile.fareViewId)
            CalibrationRow("Distancia recogida", profile.pickupDistanceViewId)
            CalibrationRow("Distancia viaje", profile.tripDistanceViewId)
            CalibrationRow("Paradas (2+)", profile.stopsBadgeViewId)
            CalibrationRow("Dirección destino", profile.destinationAddressViewId)
            CalibrationRow("Botón aceptar", profile.acceptButtonViewId)
            CalibrationRow("Botón cerrar", profile.dismissButtonViewId)
            CalibrationRow("Cooldown Back", "${profile.backRecoveryCooldownMs} ms")
        }

        // Negative Banner Filter Keywords
        AnthiCard {
            SectionHeader(
                title = "Filtro negativo de banners",
                subtitle = "Palabras ignoradas en la franja superior",
                icon = Icons.Default.FilterAlt,
                accent = AnthiDidiOrangeBright
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                profile.bannerNegativeKeywords.take(12).forEach { kw ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AnthiSlateElevated,
                        border = BorderStroke(1.dp, AnthiSlateStroke)
                    ) {
                        Text(
                            text = kw,
                            style = MaterialTheme.typography.labelSmall,
                            color = AnthiTextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun CalibrationRow(label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = AnthiSlateElevated,
        border = BorderStroke(1.dp, AnthiSlateStroke),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = AnthiTextSecondary)
            Text(text = value, style = MaterialTheme.typography.labelSmall, color = AnthiDidiOrangeBright)
        }
    }
}

