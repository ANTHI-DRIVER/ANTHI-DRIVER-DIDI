package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.rules.DistanceNormalizer
import com.example.rules.PriorityZoneRule
import com.example.rules.RuleConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.anthiDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "anthi_driver_didi_prefs"
)

data class PersistedAppData(
    val isLoggedIn: Boolean = false,
    val licenseCode: String = "",
    val phoneE164: String = "",
    val sessionEmail: String = "",
    val onlyExpressEnabled: Boolean = false,
    val ruleConfig: RuleConfig = RuleConfig()
)

class AnthiPreferencesStore(private val context: Context) {

    private object Keys {
        val IS_LOGGED_IN = booleanPreferencesKey("is_logged_in")
        val LICENSE_CODE = stringPreferencesKey("license_code")
        val PHONE_E164 = stringPreferencesKey("phone_e164")
        val SESSION_EMAIL = stringPreferencesKey("session_email")

        val INITIAL_PICKUP_METERS = intPreferencesKey("initial_pickup_meters")
        val MAX_PICKUP_METERS = intPreferencesKey("max_pickup_meters")
        val BARRIER_PICKUP_METERS = intPreferencesKey("barrier_pickup_meters")
        val SHORT_TRIP_METERS = intPreferencesKey("short_trip_meters")
        val SHORT_TRIP_MIN_COP = intPreferencesKey("short_trip_min_cop")
        val STANDARD_MIN_COP = intPreferencesKey("standard_min_cop")
        val MIN_COP_PER_KM = intPreferencesKey("min_cop_per_km")
        val AIRPORT_REF_FARE_COP = intPreferencesKey("airport_ref_fare_cop")
        val COUNTER_DROP_MARGIN_PERCENT = intPreferencesKey("counter_drop_margin_percent")
        val ONLY_AIRPORT_MODE_ENABLED = booleanPreferencesKey("only_airport_mode_enabled")
        val AIRPORT_EXTENDED_4KM_ENABLED = booleanPreferencesKey("airport_extended_4km_enabled")
        val BLOCK_MULTI_STOP_DIRECT = booleanPreferencesKey("block_multi_stop_direct")
        val MULTI_STOP_MIN_COP = intPreferencesKey("multi_stop_min_cop")

        val BLOCKED_ZONES_SERIALIZED = stringPreferencesKey("blocked_zones_serialized")
        val PRIORITY_ZONES_SERIALIZED = stringPreferencesKey("priority_zones_serialized")
        val ONLY_EXPRESS_ENABLED = booleanPreferencesKey("only_express_enabled")
    }

    val data: Flow<PersistedAppData> = context.anthiDataStore.data.map { prefs ->
        val blocked = prefs[Keys.BLOCKED_ZONES_SERIALIZED]
            ?.split(LIST_SEPARATOR)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

        val priority = prefs[Keys.PRIORITY_ZONES_SERIALIZED]
            ?.let(::deserializePriorityZones)
            ?: RuleConfig().priorityZones

        // Acotar techos persistidos antiguos a los límites duros vigentes
        val safeMaxPickup = (prefs[Keys.MAX_PICKUP_METERS] ?: RuleConfig.DEFAULT_MAX_PICKUP_METERS)
            .coerceIn(RuleConfig.MIN_PICKUP_METERS, RuleConfig.ABSOLUTE_MAX_PICKUP_METERS)
        val safeBarrier = (prefs[Keys.BARRIER_PICKUP_METERS] ?: 0)
            .coerceIn(0, RuleConfig.ABSOLUTE_MAX_PICKUP_METERS)
        val safeCounterMargin = (prefs[Keys.COUNTER_DROP_MARGIN_PERCENT] ?: RuleConfig.DEFAULT_COUNTER_OFFER_DROP_MARGIN_PERCENT)
            .coerceIn(15, 20)

        PersistedAppData(
            isLoggedIn = prefs[Keys.IS_LOGGED_IN] ?: false,
            licenseCode = prefs[Keys.LICENSE_CODE].orEmpty(),
            phoneE164 = prefs[Keys.PHONE_E164].orEmpty(),
            sessionEmail = prefs[Keys.SESSION_EMAIL].orEmpty(),
            onlyExpressEnabled = prefs[Keys.ONLY_EXPRESS_ENABLED] ?: false,
            ruleConfig = RuleConfig(
                initialPickupMeters = (prefs[Keys.INITIAL_PICKUP_METERS] ?: RuleConfig.DEFAULT_INITIAL_PICKUP_METERS)
                    .coerceIn(RuleConfig.MIN_PICKUP_METERS, RuleConfig.ABSOLUTE_MAX_PICKUP_METERS),
                maxPickupMeters = safeMaxPickup,
                barrierPickupMeters = safeBarrier,
                shortTripThresholdMeters = prefs[Keys.SHORT_TRIP_METERS] ?: RuleConfig.DEFAULT_SHORT_TRIP_THRESHOLD_METERS,
                shortTripPriorityFareCop = prefs[Keys.SHORT_TRIP_MIN_COP] ?: 6500,
                standardMinFareCop = prefs[Keys.STANDARD_MIN_COP] ?: 8500,
                minCopPerKm = prefs[Keys.MIN_COP_PER_KM] ?: RuleConfig.DEFAULT_BASE_COP_PER_KM,
                airportReferenceFareCop = prefs[Keys.AIRPORT_REF_FARE_COP] ?: RuleConfig.AIRPORT_REFERENCE_FARE_COP,
                counterOfferDropMarginPercent = safeCounterMargin,
                onlyAirportModeEnabled = prefs[Keys.ONLY_AIRPORT_MODE_ENABLED] ?: false,
                airportExtendedCeiling4kmEnabled = prefs[Keys.AIRPORT_EXTENDED_4KM_ENABLED] ?: false,
                blockDirectAcceptMultiStop = prefs[Keys.BLOCK_MULTI_STOP_DIRECT] ?: true,
                multiStopHighFareMinCop = prefs[Keys.MULTI_STOP_MIN_COP] ?: 18000,
                blockedZones = blocked,
                priorityZones = priority
            )
        )
    }

    suspend fun saveSession(code: String, phoneE164: String, email: String) {
        context.anthiDataStore.edit { prefs ->
            prefs[Keys.IS_LOGGED_IN] = true
            prefs[Keys.LICENSE_CODE] = code
            prefs[Keys.PHONE_E164] = phoneE164
            prefs[Keys.SESSION_EMAIL] = email
        }
    }

    suspend fun clearSession() {
        context.anthiDataStore.edit { prefs ->
            prefs[Keys.IS_LOGGED_IN] = false
        }
    }

    suspend fun saveRuleConfig(config: RuleConfig) {
        context.anthiDataStore.edit { prefs ->
            prefs[Keys.INITIAL_PICKUP_METERS] = config.initialPickupMeters
                .coerceIn(RuleConfig.MIN_PICKUP_METERS, RuleConfig.ABSOLUTE_MAX_PICKUP_METERS)
            prefs[Keys.MAX_PICKUP_METERS] = config.maxPickupMeters
                .coerceIn(RuleConfig.MIN_PICKUP_METERS, RuleConfig.ABSOLUTE_MAX_PICKUP_METERS)
            prefs[Keys.BARRIER_PICKUP_METERS] = config.barrierPickupMeters
                .coerceIn(0, RuleConfig.ABSOLUTE_MAX_PICKUP_METERS)
            prefs[Keys.SHORT_TRIP_METERS] = config.shortTripThresholdMeters
            prefs[Keys.SHORT_TRIP_MIN_COP] = config.shortTripPriorityFareCop
            prefs[Keys.STANDARD_MIN_COP] = config.standardMinFareCop
            prefs[Keys.MIN_COP_PER_KM] = config.minCopPerKm
            prefs[Keys.AIRPORT_REF_FARE_COP] = config.airportReferenceFareCop
            prefs[Keys.COUNTER_DROP_MARGIN_PERCENT] = config.counterOfferDropMarginPercent.coerceIn(15, 20)
            prefs[Keys.ONLY_AIRPORT_MODE_ENABLED] = config.onlyAirportModeEnabled
            prefs[Keys.AIRPORT_EXTENDED_4KM_ENABLED] = config.airportExtendedCeiling4kmEnabled
            prefs[Keys.BLOCK_MULTI_STOP_DIRECT] = config.blockDirectAcceptMultiStop
            prefs[Keys.MULTI_STOP_MIN_COP] = config.multiStopHighFareMinCop
            prefs[Keys.BLOCKED_ZONES_SERIALIZED] = config.blockedZones.joinToString(LIST_SEPARATOR)
            prefs[Keys.PRIORITY_ZONES_SERIALIZED] = serializePriorityZones(config.priorityZones)
        }
    }

    suspend fun saveOnlyExpress(enabled: Boolean) {
        context.anthiDataStore.edit { prefs ->
            prefs[Keys.ONLY_EXPRESS_ENABLED] = enabled
        }
    }

    private fun serializePriorityZones(zones: List<PriorityZoneRule>): String {
        return zones.joinToString(LIST_SEPARATOR) { z ->
            listOf(z.id, z.keyword, z.relaxedMaxPickupMeters, z.priorityFloorCop, z.directAcceptMinCop)
                .joinToString(FIELD_SEPARATOR)
        }
    }

    private fun deserializePriorityZones(raw: String): List<PriorityZoneRule> {
        if (raw.isBlank()) return emptyList()
        return raw.split(LIST_SEPARATOR).mapNotNull { entry ->
            val parts = entry.split(FIELD_SEPARATOR)
            if (parts.size < 5) return@mapNotNull null
            val rawRelaxed = parts[2].toIntOrNull() ?: return@mapNotNull null
            val isAirport = DistanceNormalizer.normalizeZoneText(parts[1]).contains("aeropuerto")
            val relaxed = if (isAirport) {
                rawRelaxed.coerceIn(RuleConfig.MIN_PICKUP_METERS, RuleConfig.AIRPORT_EXTENDED_MAX_PICKUP_METERS)
            } else {
                rawRelaxed.coerceIn(RuleConfig.MIN_PICKUP_METERS, RuleConfig.AIRPORT_EXTENDED_MAX_PICKUP_METERS)
            }
            val floor = parts[3].toIntOrNull() ?: return@mapNotNull null
            val direct = parts[4].toIntOrNull() ?: return@mapNotNull null
            PriorityZoneRule(
                id = parts[0],
                keyword = parts[1],
                relaxedMaxPickupMeters = relaxed,
                priorityFloorCop = floor,
                directAcceptMinCop = direct
            )
        }
    }

    companion object {
        private const val LIST_SEPARATOR = ";;;"
        private const val FIELD_SEPARATOR = "|||"
    }
}
