package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FlightTakeoff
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.rules.DistanceNormalizer
import com.example.rules.RuleConfig
import com.example.ui.components.AnthiCard
import com.example.ui.components.MonoMetricChip
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AnthiCrimson
import com.example.ui.theme.AnthiDidiOrange
import com.example.ui.theme.AnthiDidiOrangeBright
import com.example.ui.theme.AnthiEmerald
import com.example.ui.theme.AnthiGold
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateStroke
import com.example.ui.theme.AnthiTextPrimary
import com.example.ui.theme.AnthiTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZonesScreen(
    config: RuleConfig,
    onAddBlockedZone: (String) -> Unit,
    onRemoveBlockedZone: (String) -> Unit,
    onSavePriorityZone: (keyword: String, relaxedPickupMeters: Int, floorCop: Int, directCop: Int) -> Unit,
    onRemovePriorityZone: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var blockedInput by remember { mutableStateOf("") }

    var priorityKeyword by remember { mutableStateOf("") }
    var relaxedPickupKm by remember { mutableStateOf("3.5") }
    var priorityFloorCop by remember { mutableStateOf("22000") }
    var directMinCop by remember { mutableStateOf("55000") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Zonas",
            style = MaterialTheme.typography.headlineSmall,
            color = AnthiTextPrimary
        )
        Text(
            text = "Descarta sectores bloqueados y prioriza destinos especiales.",
            style = MaterialTheme.typography.bodySmall,
            color = AnthiTextSecondary
        )

        // 1. ZONAS BLOQUEADAS
        AnthiCard(borderColor = AnthiCrimson.copy(alpha = 0.45f)) {
            SectionHeader(
                title = "1. Zonas bloqueadas (descarte primero)",
                subtitle = "Se compara en origen y destino sin distinguir tildes ni mayúsculas",
                icon = Icons.Default.Block,
                accent = AnthiCrimson
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = blockedInput,
                    onValueChange = { blockedInput = it },
                    label = { Text("Agregar barrio o zona") },
                    placeholder = { Text("Ej. Soacha, Patio Bonito") },
                    singleLine = true,
                    colors = anthiTextFieldColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("blocked_zone_input")
                )
                Button(
                    onClick = {
                        if (blockedInput.isNotBlank()) {
                            onAddBlockedZone(blockedInput)
                            blockedInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AnthiCrimson,
                        contentColor = AnthiObsidian
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("add_blocked_zone_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Agregar zona bloqueada")
                }
            }

            if (config.blockedZones.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AnthiSlateElevated,
                    border = BorderStroke(1.dp, AnthiSlateStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Sin zonas bloqueadas configuradas. Añade palabras clave de sectores que quieras descartar automáticamente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnthiTextSecondary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    config.blockedZones.forEach { zone ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = AnthiCrimson.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, AnthiCrimson.copy(alpha = 0.55f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 2.dp)
                            ) {
                                Text(
                                    text = zone,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AnthiCrimson
                                )
                                IconButton(
                                    onClick = { onRemoveBlockedZone(zone) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Quitar $zone",
                                        tint = AnthiCrimson,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. DESTINOS PRIORITARIOS
        AnthiCard(borderColor = AnthiDidiOrange.copy(alpha = 0.5f)) {
            SectionHeader(
                title = "Destinos prioritarios",
                subtitle = "Permite recoger más lejos (ej. aeropuerto) con tarifa mínima propia",
                icon = Icons.Default.FlightTakeoff,
                accent = AnthiDidiOrangeBright
            )

            config.priorityZones.forEach { rule ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AnthiSlateElevated,
                    border = BorderStroke(1.dp, AnthiDidiOrange.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(label = rule.keyword.uppercase(), accentColor = AnthiDidiOrangeBright)
                            IconButton(
                                onClick = { onRemovePriorityZone(rule.id) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Eliminar ${rule.keyword}",
                                    tint = AnthiTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MonoMetricChip(
                                label = "Recogida",
                                value = DistanceNormalizer.formatMeters(rule.relaxedMaxPickupMeters),
                                accent = AnthiDidiOrangeBright,
                                modifier = Modifier.weight(1f)
                            )
                            MonoMetricChip(
                                label = "Piso",
                                value = DistanceNormalizer.formatCop(rule.priorityFloorCop),
                                accent = AnthiGold,
                                modifier = Modifier.weight(1f)
                            )
                            MonoMetricChip(
                                label = "Directo",
                                value = DistanceNormalizer.formatCop(rule.directAcceptMinCop),
                                accent = AnthiEmerald,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Form to add/update priority destination
            Text(
                text = "Agregar o actualizar destino prioritario",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = priorityKeyword,
                onValueChange = { priorityKeyword = it },
                label = { Text("Palabra clave destino") },
                placeholder = { Text("Ej. aeropuerto, terminal") },
                singleLine = true,
                colors = anthiTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("priority_keyword_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = relaxedPickupKm,
                    onValueChange = { relaxedPickupKm = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                    label = { Text("Tope km") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = anthiTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = priorityFloorCop,
                    onValueChange = { priorityFloorCop = it.filter(Char::isDigit) },
                    label = { Text("Piso COP") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = anthiTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = directMinCop,
                    onValueChange = { directMinCop = it.filter(Char::isDigit) },
                    label = { Text("Directo") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = anthiTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }
            Button(
                onClick = {
                    val km = (relaxedPickupKm.replace(",", ".").toDoubleOrNull() ?: 3.5).coerceIn(0.5, 4.0)
                    val floor = priorityFloorCop.toIntOrNull() ?: 22000
                    val direct = directMinCop.toIntOrNull() ?: 55000
                    if (priorityKeyword.isNotBlank()) {
                        onSavePriorityZone(priorityKeyword, (km * 1000).toInt(), floor, direct)
                        priorityKeyword = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AnthiDidiOrange,
                    contentColor = AnthiObsidian
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_priority_zone_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Guardar destino prioritario", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}
