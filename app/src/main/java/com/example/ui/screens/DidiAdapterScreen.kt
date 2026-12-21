package com.example.ui.screens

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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import com.example.ui.theme.AnthiEmerald
import com.example.ui.theme.AnthiGold
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiOrange
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateStroke
import com.example.ui.theme.AnthiTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DidiAdapterScreen(
    profile: DidiCalibrationProfile,
    overlayState: OverlayRuntimeState,
    parserResult: DidiParseResult?,
    onRunParserTest: (String) -> Unit,
    modifier: Modifier = Modifier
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
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Adaptador Aislado DiDi",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "DidiAccessibilityService + DidiParser sin selectores de inDrive. Listo para calibrar con capturas o video real.",
            style = MaterialTheme.typography.bodySmall,
            color = AnthiTextSecondary
        )

        // Isolation & Telemetry
        AnthiCard(borderColor = AnthiEmerald.copy(alpha = 0.4f)) {
            SectionHeader(
                title = "Estado y aislamiento",
                subtitle = "Recuperación segura con GLOBAL_ACTION_BACK si se abre pantalla ajena",
                icon = Icons.Default.Security,
                accent = AnthiEmerald
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(label = "0 IDs de inDrive", accentColor = AnthiEmerald)
                StatusPill(
                    label = if (overlayState.isForeignScreenDetected) "Pantalla ajena" else "Flujo normal",
                    accentColor = if (overlayState.isForeignScreenDetected) AnthiOrange else AnthiCyan
                )
            }
            Text(
                text = "Último paquete: ${overlayState.lastMatchedPackage}",
                style = MaterialTheme.typography.labelSmall,
                color = AnthiTextSecondary
            )
            Text(
                text = "Cooldown Back: ${profile.backRecoveryCooldownMs} ms",
                style = MaterialTheme.typography.labelSmall,
                color = AnthiTextSecondary
            )
        }

        // Safe Scroll Zone Visual Diagram
        AnthiCard {
            SectionHeader(
                title = "Zona segura de scroll y filtro superior",
                subtitle = "Ignora automáticamente banners de logros, promociones y saldo bajo",
                icon = Icons.Default.SwipeVertical,
                accent = AnthiCyan
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AnthiCrimson.copy(alpha = 0.25f))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "0% – ${(profile.safeScrollTopRatio * 100).toInt()}%  ·  FRANJA IGNORADA (banners / logros / saldo bajo)",
                        style = MaterialTheme.typography.labelSmall,
                        color = AnthiCrimson
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AnthiEmerald.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 22.dp)
                ) {
                    Text(
                        text = "${(profile.safeScrollTopRatio * 100).toInt()}% – ${(profile.safeScrollBottomRatio * 100).toInt()}%  ·  ZONA SEGURA DE LECTURA Y SCROLL",
                        style = MaterialTheme.typography.labelSmall,
                        color = AnthiEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AnthiOrange.copy(alpha = 0.22f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "${(profile.safeScrollBottomRatio * 100).toInt()}% – 100%  ·  BARRA SISTEMA IGNORADA",
                        style = MaterialTheme.typography.labelSmall,
                        color = AnthiOrange
                    )
                }
            }
        }

        // Calibration Checkpoints
        AnthiCard {
            SectionHeader(
                title = "Puntos de calibración (DidiCalibrationProfile)",
                subtitle = "Reemplazar valores TODO_CALIB_* con IDs reales de la sábana DiDi",
                icon = Icons.Default.CheckCircle,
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
        }

        // Negative Banner Filter Keywords
        AnthiCard {
            SectionHeader(
                title = "Filtro negativo de banners",
                subtitle = "Palabras ignoradas en la franja superior",
                icon = Icons.Default.FilterAlt,
                accent = AnthiOrange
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

        // Interactive DiDi Parser Tester
        AnthiCard(borderColor = AnthiGold.copy(alpha = 0.5f)) {
            SectionHeader(
                title = "Probador de DidiParser",
                subtitle = "Pega líneas de una tarjeta real de DiDi para validar el filtrado y normalización",
                icon = Icons.Default.BugReport,
                accent = AnthiGold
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
                    containerColor = AnthiGold,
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
                Text("Probar Parser Aislado", style = MaterialTheme.typography.labelLarge)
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
                                    color = MaterialTheme.colorScheme.onSurface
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
            Text(text = value, style = MaterialTheme.typography.labelSmall, color = AnthiGold)
        }
    }
}
