package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.rules.DecisionType
import com.example.rules.DistanceNormalizer
import com.example.rules.RuleConfig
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
import com.example.viewmodel.SimulatorResultState
import kotlin.math.roundToInt

@Composable
fun RulesScreen(
    config: RuleConfig,
    onlyExpressEnabled: Boolean,
    simulator: SimulatorResultState,
    onToggleOnlyExpress: () -> Unit,
    onUpdateConfig: ((RuleConfig) -> RuleConfig) -> Unit,
    onUpdateSimulator: (
        pickup: String?,
        trip: String?,
        fare: String?,
        stops: Int?,
        pickupZone: String?,
        destZone: String?
    ) -> Unit,
    onRunSimulation: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSimulator by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Reglas de viaje",
            style = MaterialTheme.typography.headlineSmall,
            color = AnthiTextPrimary
        )
        Text(
            text = "Ajusta tus límites de recogida, cortos, paradas y tarifa mínima.",
            style = MaterialTheme.typography.bodySmall,
            color = AnthiTextSecondary
        )

        // 0. Filtro de modalidad Solo Express
        AnthiCard(
            borderColor = if (onlyExpressEnabled) AnthiDidiOrange.copy(alpha = 0.65f) else AnthiSlateStroke
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Solo Express (omitir Pon Tu Precio)",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (onlyExpressEnabled) AnthiDidiOrangeBright else AnthiTextPrimary
                    )
                    Text(
                        text = if (onlyExpressEnabled) {
                            "Omite Pon Tu Precio y evalúa solo Express"
                        } else {
                            "Evalúa todas las modalidades disponibles"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = onlyExpressEnabled,
                    onCheckedChange = { onToggleOnlyExpress() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AnthiObsidian,
                        checkedTrackColor = AnthiDidiOrange,
                        uncheckedThumbColor = AnthiTextSecondary,
                        uncheckedTrackColor = AnthiObsidian,
                        uncheckedBorderColor = AnthiSlateStroke
                    ),
                    modifier = Modifier.testTag("only_express_toggle")
                )
            }
        }

        // 1. Modo Solo Aeropuerto (caza rápida sin bloqueo por monto)
        AnthiCard(
            borderColor = if (config.onlyAirportModeEnabled) AnthiDidiOrange.copy(alpha = 0.7f) else AnthiSlateStroke
        ) {
            SectionHeader(
                title = "Solo Aeropuerto (caza rápida)",
                subtitle = "Sin bloqueo por monto · Ref. ${DistanceNormalizer.formatCop(config.airportReferenceFareCop)}",
                icon = Icons.Default.FlightTakeoff,
                accent = AnthiDidiOrangeBright
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (config.onlyAirportModeEnabled) {
                            "Activo · tope ${DistanceNormalizer.formatMeters(config.effectiveAirportPickupCeiling())}"
                        } else {
                            "Apagado · usa reglas normales"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (config.onlyAirportModeEnabled) AnthiDidiOrangeBright else AnthiTextPrimary
                    )
                    Text(
                        text = "Fast-path local antes de IA con candado anti-doble-aceptación",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = config.onlyAirportModeEnabled,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(onlyAirportModeEnabled = checked) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AnthiObsidian,
                        checkedTrackColor = AnthiDidiOrange,
                        uncheckedThumbColor = AnthiTextSecondary,
                        uncheckedTrackColor = AnthiObsidian,
                        uncheckedBorderColor = AnthiSlateStroke
                    ),
                    modifier = Modifier.testTag("rules_only_airport_toggle")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Extender techo hasta 4 km (opcional)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AnthiTextPrimary
                    )
                    Text(
                        text = "Default 3,5 km · nunca supera 4 km",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = config.airportExtendedCeiling4kmEnabled,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(airportExtendedCeiling4kmEnabled = checked) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AnthiObsidian,
                        checkedTrackColor = AnthiDidiOrangeBright,
                        uncheckedThumbColor = AnthiTextSecondary,
                        uncheckedTrackColor = AnthiObsidian,
                        uncheckedBorderColor = AnthiSlateStroke
                    ),
                    modifier = Modifier.testTag("rules_airport_extend_4km_toggle")
                )
            }
        }

        // 2. Techo duro de recogida (fuera de Solo Aeropuerto)
        AnthiCard(borderColor = AnthiDidiOrange.copy(alpha = 0.45f)) {
            SectionHeader(
                title = "Límite de recogida",
                subtitle = "Inicio ${DistanceNormalizer.formatMeters(config.initialPickupMeters)} · Corte duro absoluto 2,5 km",
                icon = Icons.Default.Straighten,
                accent = AnthiDidiOrangeBright
            )
            LabeledSliderControl(
                label = "Recogida máxima (default 2 km)",
                valueText = DistanceNormalizer.formatMeters(config.maxPickupMeters),
                value = config.maxPickupMeters.toFloat(),
                range = 500f..2500f,
                steps = 7,
                accent = AnthiDidiOrangeBright,
                onValueChange = { raw ->
                    val snapped = ((raw / 250f).roundToInt() * 250).coerceIn(
                        RuleConfig.MIN_PICKUP_METERS,
                        RuleConfig.ABSOLUTE_MAX_PICKUP_METERS
                    )
                    onUpdateConfig { it.copy(maxPickupMeters = snapped) }
                }
            )
            LabeledSliderControl(
                label = "Barrera X (+1 km, máx 2,5 km)",
                valueText = if (config.barrierPickupMeters > 0) {
                    "${DistanceNormalizer.formatMeters(config.barrierPickupMeters)} → tope ${DistanceNormalizer.formatMeters(config.effectiveNormalPickupCeiling())}"
                } else {
                    "Sin barrera"
                },
                value = config.barrierPickupMeters.toFloat(),
                range = 0f..2000f,
                steps = 7,
                accent = AnthiCyan,
                onValueChange = { raw ->
                    val snapped = ((raw / 250f).roundToInt() * 250).coerceIn(0, 2000)
                    onUpdateConfig { it.copy(barrierPickupMeters = snapped) }
                }
            )
        }

        // 2. Servicios cortos de viaje (<= 1,5 km)
        AnthiCard {
            SectionHeader(
                title = "Servicios cortos de viaje",
                subtitle = "Prioriza el mejor valor permitido/disponible antes de descartar por monto base bajo",
                icon = Icons.Default.Bolt,
                accent = AnthiCyan
            )
            LabeledSliderControl(
                label = "Umbral viaje corto",
                valueText = DistanceNormalizer.formatMeters(config.shortTripThresholdMeters),
                value = config.shortTripThresholdMeters.toFloat(),
                range = 800f..2500f,
                steps = 16,
                accent = AnthiCyan,
                onValueChange = { raw ->
                    val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(800, 2500)
                    onUpdateConfig { it.copy(shortTripThresholdMeters = snapped) }
                }
            )
            LabeledSliderControl(
                label = "Mejor valor permitido corto",
                valueText = DistanceNormalizer.formatCop(config.shortTripPriorityFareCop),
                value = config.shortTripPriorityFareCop.toFloat(),
                range = 4000f..14000f,
                steps = 19,
                accent = AnthiCyan,
                onValueChange = { raw ->
                    val snapped = ((raw / 500f).roundToInt() * 500).coerceIn(4000, 14000)
                    onUpdateConfig { it.copy(shortTripPriorityFareCop = snapped) }
                }
            )
        }

        // 3. Múltiples paradas (2+ paradas)
        AnthiCard {
            SectionHeader(
                title = "Múltiples paradas (2+ paradas)",
                subtitle = "Anula aceptación directa por kilometraje; exige tarifa alta o descarta",
                icon = Icons.Default.AltRoute,
                accent = AnthiOrange
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bloquear aceptación directa por km",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = config.blockDirectAcceptMultiStop,
                    onCheckedChange = { checked ->
                        onUpdateConfig { it.copy(blockDirectAcceptMultiStop = checked) }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AnthiObsidian,
                        checkedTrackColor = AnthiOrange
                    )
                )
            }
            LabeledSliderControl(
                label = "Tarifa alta exigida (2+ paradas)",
                valueText = DistanceNormalizer.formatCop(config.multiStopHighFareMinCop),
                value = config.multiStopHighFareMinCop.toFloat(),
                range = 10000f..45000f,
                steps = 34,
                accent = AnthiOrange,
                onValueChange = { raw ->
                    val snapped = ((raw / 1000f).roundToInt() * 1000).coerceIn(10000, 45000)
                    onUpdateConfig { it.copy(multiStopHighFareMinCop = snapped) }
                }
            )
        }

        // 4. Estándar (> 1,5 km)
        AnthiCard {
            SectionHeader(
                title = "Tarifa estándar",
                subtitle = "Aplica para servicios regulares de una parada",
                icon = Icons.Default.Speed,
                accent = AnthiGold
            )
            LabeledSliderControl(
                label = "Monto base mínimo",
                valueText = DistanceNormalizer.formatCop(config.standardMinFareCop),
                value = config.standardMinFareCop.toFloat(),
                range = 5000f..20000f,
                steps = 29,
                accent = AnthiGold,
                onValueChange = { raw ->
                    val snapped = ((raw / 500f).roundToInt() * 500).coerceIn(5000, 20000)
                    onUpdateConfig { it.copy(standardMinFareCop = snapped) }
                }
            )
            LabeledSliderControl(
                label = "Mínimo por km total (recogida + viaje)",
                valueText = "${DistanceNormalizer.formatCop(config.minCopPerKm)}/km",
                value = config.minCopPerKm.toFloat(),
                range = 1500f..4500f,
                steps = 29,
                accent = AnthiGold,
                onValueChange = { raw ->
                    val snapped = ((raw / 100f).roundToInt() * 100).coerceIn(1500, 4500)
                    onUpdateConfig { it.copy(minCopPerKm = snapped) }
                }
            )
            LabeledSliderControl(
                label = "Margen descarte contraoferta",
                valueText = "${config.counterOfferDropMarginPercent}% bajo objetivo",
                value = config.counterOfferDropMarginPercent.toFloat(),
                range = 15f..20f,
                steps = 4,
                accent = AnthiDidiOrangeBright,
                onValueChange = { raw ->
                    val snapped = raw.roundToInt().coerceIn(15, 20)
                    onUpdateConfig { it.copy(counterOfferDropMarginPercent = snapped) }
                }
            )
        }

        // 5. Simulador colapsable (cerrado por defecto para mantener la vista limpia)
        AnthiCard(
            borderColor = if (showSimulator) AnthiDidiOrange.copy(alpha = 0.55f) else AnthiSlateStroke
        ) {
            Surface(
                onClick = { showSimulator = !showSimulator },
                shape = RoundedCornerShape(12.dp),
                color = if (showSimulator) AnthiDidiOrangeContainer else AnthiSlateElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toggle_rule_simulator_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = AnthiDidiOrangeBright,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Simulador de reglas",
                                style = MaterialTheme.typography.titleSmall,
                                color = AnthiTextPrimary
                            )
                            Text(
                                text = if (showSimulator) "Toca para ocultar" else "Opcional · prueba un viaje de ejemplo",
                                style = MaterialTheme.typography.labelSmall,
                                color = AnthiTextSecondary
                            )
                        }
                    }
                    StatusPill(
                        label = if (showSimulator) "OCULTAR" else "ABRIR",
                        accentColor = AnthiDidiOrangeBright
                    )
                }
            }

            if (showSimulator) {

            // Presets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = false,
                    onClick = {
                        onUpdateSimulator("950 m", "1,2 km", "7000", 1, "Parque", "Centro")
                    },
                    label = { Text("Viaje corto") }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        onUpdateSimulator("2,4 km", "3,5 km", "15000", 1, "Norte", "Sur")
                    },
                    label = { Text("Recogida > 2km") }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        onUpdateSimulator("1,1 km", "4,0 km", "14000", 2, "Centro", "Mall")
                    },
                    label = { Text("2 paradas") }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        onUpdateSimulator("3,2 km", "11,5 km", "42000", 1, "Norte", "Aeropuerto El Dorado")
                    },
                    label = { Text("Aeropuerto") }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = simulator.rawPickupInput,
                    onValueChange = { onUpdateSimulator(it, null, null, null, null, null) },
                    label = { Text("Recogida") },
                    placeholder = { Text("950 m / 1,5 km") },
                    singleLine = true,
                    colors = anthiTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = simulator.rawTripInput,
                    onValueChange = { onUpdateSimulator(null, it, null, null, null, null) },
                    label = { Text("Viaje") },
                    placeholder = { Text("1,2 km") },
                    singleLine = true,
                    colors = anthiTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = simulator.rawFareInput,
                    onValueChange = { onUpdateSimulator(null, null, it, null, null, null) },
                    label = { Text("Tarifa COP") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = anthiTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Paradas", style = MaterialTheme.typography.bodySmall, color = AnthiTextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 3).forEach { count ->
                            FilterChip(
                                selected = simulator.stopsCount == count,
                                onClick = { onUpdateSimulator(null, null, null, count, null, null) },
                                label = { Text("$count") }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = simulator.destinationZone,
                onValueChange = { onUpdateSimulator(null, null, null, null, null, it) },
                label = { Text("Destino (ej. aeropuerto o zona bloqueada)") },
                singleLine = true,
                colors = anthiTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            if (!simulator.parseError.isNullOrBlank()) {
                Text(
                    text = simulator.parseError,
                    style = MaterialTheme.typography.bodySmall,
                    color = AnthiCrimson
                )
            }

            Button(
                onClick = onRunSimulation,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AnthiDidiOrange,
                    contentColor = AnthiObsidian
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("run_rule_simulation_button")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Evaluar viaje", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }

            simulator.lastDecision?.let { decision ->
                val badgeColor = when (decision.type) {
                    DecisionType.ACCEPT_DIRECT -> AnthiEmerald
                    DecisionType.PRIORITIZE_SHORT_TRIP -> AnthiDidiOrangeBright
                    DecisionType.COUNTER_OFFER -> AnthiCyan
                    DecisionType.ALLOW_PRIORITY_TIER -> AnthiGold
                    DecisionType.REQUIRE_HIGH_FARE -> AnthiOrange
                    DecisionType.REJECT -> AnthiCrimson
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AnthiSlateElevated,
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(label = decision.ruleCode, accentColor = badgeColor)
                            Text(
                                text = "Tope: ${DistanceNormalizer.formatMeters(decision.effectiveMaxPickupMeters)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AnthiTextSecondary
                            )
                        }
                        Text(
                            text = decision.summary,
                            style = MaterialTheme.typography.titleSmall,
                            color = badgeColor
                        )
                        decision.trace.forEach { step ->
                            Text(
                                text = "• $step",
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
private fun LabeledSliderControl(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    accent: androidx.compose.ui.graphics.Color,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = AnthiTextSecondary)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = AnthiSlateStroke
            )
        )
    }
}
