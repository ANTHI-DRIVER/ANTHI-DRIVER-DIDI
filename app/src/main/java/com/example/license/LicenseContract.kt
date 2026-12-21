package com.example.license

import android.util.Patterns
import java.util.Locale

/**
 * Contrato compartido con el ecosistema ANTHI (misma base `activation_codes` en `ouro-indriver`).
 * Al habilitar Firebase posteriormente, basta conectar un `FirestoreLicenseRepository` que implemente
 * [LicenseRepository] sin modificar UI, reglas ni servicios.
 */
object SharedBackendContract {
    const val FIREBASE_PROJECT_ID = "ouro-indriver"
    const val COLLECTION_ACTIVATION_CODES = "activation_codes"
    const val APP_EDITION = "didi"
    const val DEFAULT_COUNTRY_CODE = "+57"
    const val COLOMBIA_LOCAL_DIGITS = 10

    /** Administradores con acceso conservado desde el ecosistema compartido. */
    val ADMIN_EMAILS: Set<String> = setOf(
        "andrezmelo13@gmail.com"
    )

    fun isAdminEmail(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        return email.trim().lowercase(Locale.ROOT) in ADMIN_EMAILS
    }
}

/**
 * Normalización y validación obligatoria de celular colombiano (+57 por defecto).
 */
object PhoneNormalizer {
    /**
     * Limpia y normaliza cualquier entrada a formato E.164 con indicativo +57 por defecto.
     * Ej: "300 123 4567" -> "+573001234567"
     *     "573001234567" -> "+573001234567"
     */
    fun normalizeWithColombiaDefault(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            digits.startsWith("57") && digits.length >= 12 -> "+${digits.take(12)}"
            digits.length <= 10 -> "${SharedBackendContract.DEFAULT_COUNTRY_CODE}$digits"
            else -> "+$digits"
        }
    }

    /**
     * Valida longitud estricta para +57 (10 dígitos locales tras +57).
     */
    fun validate(raw: String): PhoneValidationResult {
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) {
            return PhoneValidationResult.Invalid("El celular es obligatorio (+57)")
        }
        val normalized = normalizeWithColombiaDefault(raw)
        val localDigits = normalized.removePrefix(SharedBackendContract.DEFAULT_COUNTRY_CODE)
            .filter { it.isDigit() }
        if (!normalized.startsWith(SharedBackendContract.DEFAULT_COUNTRY_CODE)) {
            return if (digits.length in 10..15) {
                PhoneValidationResult.Valid(normalized)
            } else {
                PhoneValidationResult.Invalid("Verifica el indicativo y la longitud del celular")
            }
        }
        return when {
            localDigits.length < SharedBackendContract.COLOMBIA_LOCAL_DIGITS ->
                PhoneValidationResult.Invalid("Faltan dígitos: deben ser 10 tras +57")
            localDigits.length > SharedBackendContract.COLOMBIA_LOCAL_DIGITS ->
                PhoneValidationResult.Invalid("Demasiados dígitos: máximo 10 tras +57")
            !localDigits.startsWith("3") ->
                PhoneValidationResult.Invalid("El celular en Colombia debe iniciar por 3 (ej. 300...)")
            else -> PhoneValidationResult.Valid(normalized)
        }
    }

    fun isValidEmail(email: String): Boolean {
        val trimmed = email.trim()
        return trimmed.isNotEmpty() && Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
    }
}

sealed interface PhoneValidationResult {
    data class Valid(val e164: String) : PhoneValidationResult
    data class Invalid(val message: String) : PhoneValidationResult
}

data class ActivationLicenseRecord(
    val code: String,
    val phoneE164: String,
    val email: String,
    val active: Boolean,
    val edition: String = SharedBackendContract.APP_EDITION,
    val backendProject: String = SharedBackendContract.FIREBASE_PROJECT_ID,
    val isLocalOnlyMode: Boolean = true,
    val emailSyncedFromSession: Boolean = false
)

sealed interface LicenseBindResult {
    data class Success(val record: ActivationLicenseRecord, val message: String) : LicenseBindResult
    data class Error(val message: String) : LicenseBindResult
}

interface LicenseRepository {
    val isRemoteConnected: Boolean
    suspend fun bindAndVerify(
        code: String,
        rawPhone: String,
        sessionEmail: String = ""
    ): LicenseBindResult
}

/**
 * Implementación local limpia usada mientras Firebase no esté habilitado.
 * No altera ningún registro de `ouro-indriver` ni simula un backend en la nube:
 * deja explícito `isRemoteConnected = false` y aplica las mismas reglas de amarre
 * obligatorio (+57 y sincronización automática del correo de sesión si viene vacío).
 */
class LocalLicenseRepository : LicenseRepository {
    override val isRemoteConnected: Boolean = false

    private val localRecords = mutableMapOf<String, ActivationLicenseRecord>()

    override suspend fun bindAndVerify(
        code: String,
        rawPhone: String,
        sessionEmail: String
    ): LicenseBindResult {
        val cleanCode = code.trim().uppercase(Locale.ROOT)
        if (cleanCode.length < 4) {
            return LicenseBindResult.Error("Ingresa un código de licencia válido (mínimo 4 caracteres).")
        }

        val phoneResult = PhoneNormalizer.validate(rawPhone)
        val validPhone = when (phoneResult) {
            is PhoneValidationResult.Valid -> phoneResult.e164
            is PhoneValidationResult.Invalid -> return LicenseBindResult.Error(phoneResult.message)
        }

        val cleanEmail = sessionEmail.trim().lowercase(Locale.ROOT)
        val existing = localRecords[cleanCode]
        val resolvedEmail = when {
            existing != null && existing.email.isNotBlank() -> existing.email
            cleanEmail.isNotBlank() -> cleanEmail
            else -> ""
        }
        val emailSynced = resolvedEmail.isNotBlank() && (existing == null || existing.email.isBlank())

        val record = ActivationLicenseRecord(
            code = cleanCode,
            phoneE164 = validPhone,
            email = resolvedEmail,
            active = true,
            edition = SharedBackendContract.APP_EDITION,
            backendProject = SharedBackendContract.FIREBASE_PROJECT_ID,
            isLocalOnlyMode = true,
            emailSyncedFromSession = emailSynced
        )
        localRecords[cleanCode] = record

        val syncMsg = "Licencia validada localmente ($validPhone)."
        return LicenseBindResult.Success(record, syncMsg)
    }

    fun getLocalSnapshot(): List<ActivationLicenseRecord> = localRecords.values.toList()
}
