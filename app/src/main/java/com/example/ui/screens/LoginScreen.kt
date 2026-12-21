package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.license.SharedBackendContract
import com.example.ui.components.AnthiCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AnthiCrimson
import com.example.ui.theme.AnthiDidiOrange
import com.example.ui.theme.AnthiDidiOrangeBright
import com.example.ui.theme.AnthiEmerald
import com.example.ui.theme.AnthiObsidian
import com.example.ui.theme.AnthiOrange
import com.example.ui.theme.AnthiSlateElevated
import com.example.ui.theme.AnthiSlateStroke
import com.example.ui.theme.AnthiTextPrimary
import com.example.ui.theme.AnthiTextSecondary
import com.example.viewmodel.LoginFormState

@Composable
fun LoginScreen(
    form: LoginFormState,
    onLicenseCodeChanged: (String) -> Unit,
    onPhoneChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AnthiObsidian),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Banner with official ANTHI shield
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_anthi_hero_banner),
                    contentDescription = "Cabina nocturna ANTHI DRIVER - DiDi",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    AnthiObsidian.copy(alpha = 0.92f)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_anthi_shield),
                        contentDescription = "Escudo oficial ANTHI",
                        modifier = Modifier
                            .size(62.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ANTHI DRIVER",
                                style = MaterialTheme.typography.headlineMedium,
                                color = AnthiTextPrimary
                            )
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.headlineMedium,
                                color = AnthiDidiOrange
                            )
                            Text(
                                text = "DiDi",
                                style = MaterialTheme.typography.headlineMedium,
                                color = AnthiDidiOrangeBright
                            )
                        }
                        Text(
                            text = "Andrés + Thiago",
                            style = MaterialTheme.typography.bodySmall,
                            color = AnthiTextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                label = "com.anthi.driver.didi",
                                accentColor = AnthiDidiOrangeBright
                            )
                        }
                    }
                }
            }

            // Honest Backend Status Notice (Firebase declined in this workspace)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AnthiOrange.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, AnthiOrange.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = AnthiOrange,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Modo local activo (Firebase pendiente)",
                            style = MaterialTheme.typography.titleSmall,
                            color = AnthiOrange
                        )
                        Text(
                            text = "Contrato listo para ${SharedBackendContract.FIREBASE_PROJECT_ID} / ${SharedBackendContract.COLLECTION_ACTIVATION_CODES}. No altera registros existentes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AnthiTextSecondary
                        )
                    }
                }
            }

            // Login & Mandatory Binding Card
            AnthiCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Activación y Amarre",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Ingresa tu código y celular (+57)",
                            style = MaterialTheme.typography.bodySmall,
                            color = AnthiTextSecondary
                        )
                    }
                }

                // Código de licencia
                OutlinedTextField(
                    value = form.licenseCode,
                    onValueChange = onLicenseCodeChanged,
                    label = { Text("Código de licencia") },
                    placeholder = { Text("Ej. ANTHI-DIDI-2026") },
                    leadingIcon = {
                        Icon(Icons.Default.Key, contentDescription = null, tint = AnthiDidiOrangeBright)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    colors = anthiTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("license_code_input")
                )

                // Celular obligatorio (+57)
                OutlinedTextField(
                    value = form.phoneInput,
                    onValueChange = onPhoneChanged,
                    label = { Text("Celular obligatorio (+57)") },
                    placeholder = { Text("300 123 4567") },
                    prefix = {
                        Text(
                            text = "+57 ",
                            style = MaterialTheme.typography.labelMedium,
                            color = AnthiDidiOrangeBright,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = AnthiDidiOrangeBright)
                    },
                    supportingText = {
                        val text = when {
                            form.phoneError != null -> form.phoneError
                            form.normalizedPhonePreview.isNotEmpty() ->
                                "Formato normalizado: ${form.normalizedPhonePreview}"
                            else -> "10 dígitos colombianos iniciando por 3"
                        }
                        Text(
                            text = text,
                            color = if (form.phoneError != null) AnthiCrimson else AnthiTextSecondary
                        )
                    },
                    isError = form.phoneError != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = anthiTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phone_input")
                )

                if (!form.feedbackMessage.isNullOrBlank()) {
                    Text(
                        text = form.feedbackMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (form.isError) AnthiCrimson else AnthiEmerald,
                        fontWeight = FontWeight.Medium
                    )
                }

                Button(
                    onClick = onSubmit,
                    enabled = !form.isSubmitting,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AnthiDidiOrange,
                        contentColor = AnthiObsidian
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("login_submit_button")
                ) {
                    if (form.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = AnthiObsidian,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Validar y Entrar",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Admin note
            Text(
                text = "App independiente: no interfiere con la APK de inDrive instalada en el mismo equipo.",
                style = MaterialTheme.typography.bodySmall,
                color = AnthiTextSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun anthiTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AnthiDidiOrange,
    unfocusedBorderColor = AnthiSlateStroke,
    focusedContainerColor = AnthiSlateElevated,
    unfocusedContainerColor = AnthiSlateElevated,
    focusedLabelColor = AnthiDidiOrangeBright,
    cursorColor = AnthiDidiOrangeBright
)
