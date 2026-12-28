package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AnthiPreferencesStore
import com.example.didi.DidiAccessibilityService
import com.example.didi.DidiCalibrationProfile
import com.example.didi.DidiParseResult
import com.example.didi.DidiParser
import com.example.license.ActivationLicenseRecord
import com.example.license.LicenseBindResult
import com.example.license.LocalLicenseRepository
import com.example.license.PhoneNormalizer
import com.example.license.PhoneValidationResult
import com.example.license.SharedBackendContract
import com.example.overlay.OverlayRuntimeState
import com.example.overlay.OverlayStateBus
import com.example.rules.DistanceNormalizer
import com.example.rules.PriorityZoneRule
import com.example.rules.RuleConfig
import com.example.rules.RuleDecision
import com.example.rules.RuleEngine
import com.example.rules.TripOffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab(val label: String) {
    CONTROL("Control"),
    RULES("Reglas"),
    ZONES("Zonas"),
    DIDI("Ajustes")
}

data class LoginFormState(
    val licenseCode: String = "",
    val phoneInput: String = "",
    val normalizedPhonePreview: String = "",
    val phoneError: String? = null,
    val sessionEmail: String = "",
    val isSubmitting: Boolean = false,
    val feedbackMessage: String? = null,
    val isError: Boolean = false
)

data class SimulatorResultState(
    val rawPickupInput: String = "1,4 km",
    val rawTripInput: String = "1,2 km",
    val rawFareInput: String = "7500",
    val stopsCount: Int = 1,
    val pickupZone: String = "Chapinero",
    val destinationZone: String = "Centro",
    val lastDecision: RuleDecision? = null,
    val parseError: String? = null
)

data class MainUiState(
    val isInitialized: Boolean = false,
    val isLoggedIn: Boolean = false,
    val activeTab: MainTab = MainTab.CONTROL,
    val loginForm: LoginFormState = LoginFormState(),
    val activeRecord: ActivationLicenseRecord? = null,
    val localAdminRecords: List<ActivationLicenseRecord> = emptyList(),
    val isAdminUser: Boolean = false,
    val ruleConfig: RuleConfig = RuleConfig(),
    val overlayState: OverlayRuntimeState = OverlayRuntimeState(),
    val simulator: SimulatorResultState = SimulatorResultState(),
    val calibrationProfile: DidiCalibrationProfile = DidiCalibrationProfile(),
    val didiParserPreviewResult: DidiParseResult? = null,
    val bannerMessage: String? = null
)

class MainViewModel @JvmOverloads constructor(
    application: Application,
    private val preferencesStore: AnthiPreferencesStore = AnthiPreferencesStore(application),
    private val licenseRepository: LocalLicenseRepository = LocalLicenseRepository(),
    private val ruleEngine: RuleEngine = RuleEngine(),
    private val didiParser: DidiParser = DidiParser()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesStore.data.collect { persisted ->
                DidiAccessibilityService.currentRuleConfig = persisted.ruleConfig
                if (!_uiState.value.isInitialized) {
                    OverlayStateBus.setOnlyExpressEnabled(persisted.onlyExpressEnabled)
                }
                OverlayStateBus.setAirportMode(
                    enabled = persisted.ruleConfig.onlyAirportModeEnabled,
                    extended4km = persisted.ruleConfig.airportExtendedCeiling4kmEnabled
                )
                val isAdmin = SharedBackendContract.isAdminEmail(persisted.sessionEmail)
                _uiState.update { current ->
                    val updatedLogin = if (!current.isInitialized) {
                        current.loginForm.copy(
                            licenseCode = persisted.licenseCode,
                            phoneInput = persisted.phoneE164.removePrefix(SharedBackendContract.DEFAULT_COUNTRY_CODE),
                            normalizedPhonePreview = persisted.phoneE164,
                            sessionEmail = persisted.sessionEmail
                        )
                    } else {
                        current.loginForm
                    }
                    val restoredRecord = if (persisted.isLoggedIn && current.activeRecord == null) {
                        ActivationLicenseRecord(
                            code = persisted.licenseCode,
                            phoneE164 = persisted.phoneE164,
                            email = persisted.sessionEmail,
                            active = true,
                            isLocalOnlyMode = true,
                            emailSyncedFromSession = persisted.sessionEmail.isNotBlank()
                        )
                    } else {
                        current.activeRecord
                    }
                    current.copy(
                        isInitialized = true,
                        isLoggedIn = persisted.isLoggedIn,
                        isAdminUser = isAdmin,
                        loginForm = updatedLogin,
                        activeRecord = restoredRecord,
                        ruleConfig = persisted.ruleConfig
                    )
                }
            }
        }

        viewModelScope.launch {
            OverlayStateBus.state.collect { overlayRuntime ->
                val prevExpress = _uiState.value.overlayState.onlyExpressEnabled
                if (_uiState.value.isInitialized && prevExpress != overlayRuntime.onlyExpressEnabled) {
                    preferencesStore.saveOnlyExpress(overlayRuntime.onlyExpressEnabled)
                }

                val currentRule = _uiState.value.ruleConfig
                val airportChangedFromOverlay = _uiState.value.isInitialized &&
                    currentRule.onlyAirportModeEnabled != overlayRuntime.onlyAirportModeEnabled
                if (airportChangedFromOverlay) {
                    val syncedRule = currentRule.copy(
                        onlyAirportModeEnabled = overlayRuntime.onlyAirportModeEnabled
                    )
                    DidiAccessibilityService.currentRuleConfig = syncedRule
                    _uiState.update {
                        it.copy(
                            overlayState = overlayRuntime,
                            ruleConfig = syncedRule
                        )
                    }
                    preferencesStore.saveRuleConfig(syncedRule)
                } else {
                    _uiState.update { it.copy(overlayState = overlayRuntime) }
                }
            }
        }
    }

    // --- Navegación ---
    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    // --- Login / Amarre obligatorio (+57 + correo de sesión) ---
    fun onLicenseCodeChanged(value: String) {
        _uiState.update {
            it.copy(
                loginForm = it.loginForm.copy(
                    licenseCode = value.uppercase().take(24),
                    feedbackMessage = null,
                    isError = false
                )
            )
        }
    }

    fun onPhoneChanged(value: String) {
        val cleanedDigits = value.filter { it.isDigit() || it == '+' }.take(13)
        val preview = PhoneNormalizer.normalizeWithColombiaDefault(cleanedDigits)
        val validationError = if (cleanedDigits.isBlank()) {
            null
        } else {
            when (val res = PhoneNormalizer.validate(cleanedDigits)) {
                is PhoneValidationResult.Valid -> null
                is PhoneValidationResult.Invalid -> res.message
            }
        }
        _uiState.update {
            it.copy(
                loginForm = it.loginForm.copy(
                    phoneInput = cleanedDigits,
                    normalizedPhonePreview = preview,
                    phoneError = validationError,
                    feedbackMessage = null,
                    isError = false
                )
            )
        }
    }

    fun onSessionEmailChanged(value: String) {
        _uiState.update {
            it.copy(
                loginForm = it.loginForm.copy(
                    sessionEmail = value.trim(),
                    feedbackMessage = null,
                    isError = false
                )
            )
        }
    }

    fun submitLicenseLogin() {
        val form = _uiState.value.loginForm
        _uiState.update { it.copy(loginForm = form.copy(isSubmitting = true, feedbackMessage = null)) }

        viewModelScope.launch {
            when (
                val result = licenseRepository.bindAndVerify(
                    code = form.licenseCode,
                    rawPhone = form.phoneInput,
                    sessionEmail = form.sessionEmail
                )
            ) {
                is LicenseBindResult.Success -> {
                    preferencesStore.saveSession(
                        code = result.record.code,
                        phoneE164 = result.record.phoneE164,
                        email = result.record.email
                    )
                    _uiState.update {
                        it.copy(
                            isLoggedIn = true,
                            activeRecord = result.record,
                            isAdminUser = SharedBackendContract.isAdminEmail(result.record.email),
                            localAdminRecords = licenseRepository.getLocalSnapshot(),
                            loginForm = it.loginForm.copy(
                                isSubmitting = false,
                                normalizedPhonePreview = result.record.phoneE164,
                                feedbackMessage = result.message,
                                isError = false
                            ),
                            bannerMessage = result.message
                        )
                    }
                }
                is LicenseBindResult.Error -> {
                    _uiState.update {
                        it.copy(
                            loginForm = it.loginForm.copy(
                                isSubmitting = false,
                                feedbackMessage = result.message,
                                isError = true
                            )
                        )
                    }
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            preferencesStore.clearSession()
            OverlayStateBus.setEngineActive(false)
            OverlayStateBus.setPanelExpanded(false)
            _uiState.update {
                it.copy(
                    isLoggedIn = false,
                    activeTab = MainTab.CONTROL,
                    activeRecord = null
                )
            }
        }
    }

    // --- Control manual del escudo ANTHI ---
    fun toggleEngineActiveManual() {
        OverlayStateBus.toggleEngineActive()
    }

    fun setPanelExpandedManual(expanded: Boolean) {
        OverlayStateBus.setPanelExpanded(expanded)
    }

    fun toggleOnlyExpress() {
        OverlayStateBus.toggleOnlyExpress()
    }

    fun toggleOnlyAirportMode() {
        updateRuleConfig { it.copy(onlyAirportModeEnabled = !it.onlyAirportModeEnabled) }
    }

    fun toggleAirportExtended4km() {
        updateRuleConfig { it.copy(airportExtendedCeiling4kmEnabled = !it.airportExtendedCeiling4kmEnabled) }
    }

    // --- Motor de reglas ---
    fun updateRuleConfig(transform: (RuleConfig) -> RuleConfig) {
        val rawNext = transform(_uiState.value.ruleConfig)
        val next = rawNext.copy(
            initialPickupMeters = rawNext.initialPickupMeters.coerceIn(
                RuleConfig.MIN_PICKUP_METERS,
                RuleConfig.ABSOLUTE_MAX_PICKUP_METERS
            ),
            maxPickupMeters = rawNext.maxPickupMeters.coerceIn(
                RuleConfig.MIN_PICKUP_METERS,
                RuleConfig.ABSOLUTE_MAX_PICKUP_METERS
            ),
            barrierPickupMeters = rawNext.barrierPickupMeters.coerceIn(
                0,
                RuleConfig.ABSOLUTE_MAX_PICKUP_METERS
            ),
            counterOfferDropMarginPercent = rawNext.counterOfferDropMarginPercent.coerceIn(15, 20)
        )
        DidiAccessibilityService.currentRuleConfig = next
        OverlayStateBus.setAirportMode(
            enabled = next.onlyAirportModeEnabled,
            extended4km = next.airportExtendedCeiling4kmEnabled
        )
        _uiState.update { it.copy(ruleConfig = next) }
        viewModelScope.launch {
            preferencesStore.saveRuleConfig(next)
        }
    }

    fun addBlockedZone(zone: String) {
        val clean = zone.trim()
        if (clean.isEmpty()) return
        val existingNorm = _uiState.value.ruleConfig.blockedZones.map {
            DistanceNormalizer.normalizeZoneText(it)
        }
        if (DistanceNormalizer.normalizeZoneText(clean) in existingNorm) return
        updateRuleConfig { it.copy(blockedZones = it.blockedZones + clean) }
        _uiState.update { it.copy(bannerMessage = "Zona bloqueada agregada: $clean") }
    }

    fun removeBlockedZone(zone: String) {
        updateRuleConfig { it.copy(blockedZones = it.blockedZones - zone) }
    }

    fun addOrUpdatePriorityZone(
        keyword: String,
        relaxedPickupMeters: Int,
        priorityFloorCop: Int,
        directAcceptMinCop: Int
    ) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        val id = DistanceNormalizer.normalizeZoneText(clean).replace(" ", "_")
        val newRule = PriorityZoneRule(
            id = id,
            keyword = clean,
            relaxedMaxPickupMeters = relaxedPickupMeters.coerceIn(
                RuleConfig.MIN_PICKUP_METERS,
                RuleConfig.AIRPORT_EXTENDED_MAX_PICKUP_METERS
            ),
            priorityFloorCop = priorityFloorCop.coerceAtLeast(3000),
            directAcceptMinCop = directAcceptMinCop.coerceAtLeast(priorityFloorCop)
        )
        updateRuleConfig { config ->
            val filtered = config.priorityZones.filterNot { it.id == id }
            config.copy(priorityZones = filtered + newRule)
        }
        _uiState.update { it.copy(bannerMessage = "Destino prioritario guardado: $clean") }
    }

    fun removePriorityZone(id: String) {
        updateRuleConfig { config ->
            config.copy(priorityZones = config.priorityZones.filterNot { it.id == id })
        }
    }

    // --- Simulador de reglas ---
    fun updateSimulatorInputs(
        pickup: String? = null,
        trip: String? = null,
        fare: String? = null,
        stops: Int? = null,
        pickupZone: String? = null,
        destZone: String? = null
    ) {
        _uiState.update { state ->
            state.copy(
                simulator = state.simulator.copy(
                    rawPickupInput = pickup ?: state.simulator.rawPickupInput,
                    rawTripInput = trip ?: state.simulator.rawTripInput,
                    rawFareInput = fare ?: state.simulator.rawFareInput,
                    stopsCount = stops ?: state.simulator.stopsCount,
                    pickupZone = pickupZone ?: state.simulator.pickupZone,
                    destinationZone = destZone ?: state.simulator.destinationZone,
                    parseError = null
                )
            )
        }
    }

    fun runRuleSimulation() {
        val sim = _uiState.value.simulator
        val pickupMeters = DistanceNormalizer.parseToMeters(sim.rawPickupInput)
        val tripMeters = DistanceNormalizer.parseToMeters(sim.rawTripInput)
        val fareCop = DistanceNormalizer.parseFareCop(sim.rawFareInput)

        if (pickupMeters == null) {
            _uiState.update {
                it.copy(simulator = sim.copy(parseError = "Recogida inválida. Ej: 950 m o 1,8 km"))
            }
            return
        }
        if (tripMeters == null) {
            _uiState.update {
                it.copy(simulator = sim.copy(parseError = "Viaje inválido. Ej: 1,2 km o 4.5 km"))
            }
            return
        }
        if (fareCop == null) {
            _uiState.update {
                it.copy(simulator = sim.copy(parseError = "Tarifa COP inválida. Ej: 7500 o $12.500"))
            }
            return
        }

        val offer = TripOffer(
            pickupDistanceMeters = pickupMeters,
            tripDistanceMeters = tripMeters,
            fareCop = fareCop,
            stopsCount = sim.stopsCount,
            pickupZoneText = sim.pickupZone,
            destinationText = sim.destinationZone,
            sourceLabel = "Simulador"
        )
        val decision = ruleEngine.evaluate(offer, _uiState.value.ruleConfig)
        _uiState.update {
            it.copy(simulator = sim.copy(lastDecision = decision, parseError = null))
        }
    }

    // --- Probador de Parser Aislado DiDi ---
    fun runDidiParserTest(rawMultiline: String) {
        val lines = rawMultiline.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val result = didiParser.parsePlainTextLines(
            lines = lines,
            onlyExpressEnabled = _uiState.value.overlayState.onlyExpressEnabled,
            ignoreModalityFilter = _uiState.value.ruleConfig.onlyAirportModeEnabled
        )
        _uiState.update { it.copy(didiParserPreviewResult = result) }
    }
}
