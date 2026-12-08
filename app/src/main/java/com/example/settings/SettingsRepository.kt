package com.example.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.DeltaRegion
import com.example.core.Timeframe
import com.example.ict.IctConfig
import com.example.ict.StrategyMode
import com.example.security.KeystoreSecretVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "blaakseek_settings")

data class TerminalSettings(
    val deltaRegion: DeltaRegion = DeltaRegion.INDIA,
    val selectedSymbol: String = "BTCUSD",
    val selectedTimeframe: Timeframe = Timeframe.M15,
    val strategyMode: StrategyMode = StrategyMode.ICT_SWEEP_MSS,
    val ictConfig: IctConfig = IctConfig(),
    val webSocketStreamingEnabled: Boolean = true,
    val publicMarketDataOnlyMode: Boolean = true,
    val backendConfigured: Boolean = false,
    val defaultAccountBalance: Double = 10_000.0,
    val defaultRiskPct: Double = 1.0,
    val defaultLeverage: Double = 5.0
)

class SettingsRepository(
    private val context: Context,
    private val secretVault: KeystoreSecretVault
) {
    private object Keys {
        val DELTA_REGION = stringPreferencesKey("delta_region")
        val SELECTED_SYMBOL = stringPreferencesKey("selected_symbol")
        val SELECTED_TIMEFRAME = stringPreferencesKey("selected_timeframe")
        val STRATEGY_MODE = stringPreferencesKey("strategy_mode")
        val SWING_SENSITIVITY = intPreferencesKey("swing_sensitivity")
        val MIN_DISP_ATR = doublePreferencesKey("min_disp_atr")
        val EQ_TOLERANCE_PCT = doublePreferencesKey("eq_tolerance_pct")
        val MIN_FVG_ATR = doublePreferencesKey("min_fvg_atr")
        val LOOKBACK = intPreferencesKey("structure_lookback")
        val REQUIRE_BOS_CLOSE = booleanPreferencesKey("require_bos_close")
        val REQUIRE_SWEEP_REJECTION = booleanPreferencesKey("require_sweep_rejection")
        val USE_INTERNAL_STRUCTURE = booleanPreferencesKey("use_internal_structure")
        val DISPLAY_TZ = stringPreferencesKey("display_timezone")
        val HTF_CODE = stringPreferencesKey("htf_code")
        val MTF_CODE = stringPreferencesKey("mtf_code")
        val LTF_CODE = stringPreferencesKey("ltf_code")
        val MIN_RR = doublePreferencesKey("min_rr")
        val WS_ENABLED = booleanPreferencesKey("ws_enabled")
        val PUBLIC_MODE = booleanPreferencesKey("public_mode")
        val ACCOUNT_BALANCE = doublePreferencesKey("default_balance")
        val RISK_PCT = doublePreferencesKey("default_risk_pct")
        val LEVERAGE = doublePreferencesKey("default_leverage")
    }

    val settingsFlow: Flow<TerminalSettings> = context.dataStore.data.map { prefs ->
        val regionName = prefs[Keys.DELTA_REGION] ?: DeltaRegion.INDIA.name
        val region = runCatching { DeltaRegion.valueOf(regionName) }.getOrElse { DeltaRegion.INDIA }
        val strategyName = prefs[Keys.STRATEGY_MODE] ?: StrategyMode.ICT_SWEEP_MSS.name
        val strategy = runCatching { StrategyMode.valueOf(strategyName) }.getOrElse { StrategyMode.ICT_SWEEP_MSS }

        TerminalSettings(
            deltaRegion = region,
            selectedSymbol = prefs[Keys.SELECTED_SYMBOL] ?: "BTCUSD",
            selectedTimeframe = Timeframe.fromCode(prefs[Keys.SELECTED_TIMEFRAME] ?: "15m"),
            strategyMode = strategy,
            ictConfig = IctConfig(
                swingSensitivity = (prefs[Keys.SWING_SENSITIVITY] ?: 2).coerceIn(1, 5),
                minDisplacementAtrMultiple = (prefs[Keys.MIN_DISP_ATR] ?: 1.35).coerceIn(0.5, 4.0),
                equalLevelTolerancePct = (prefs[Keys.EQ_TOLERANCE_PCT] ?: 0.0015).coerceIn(0.0002, 0.01),
                minFvgSizeAtrRatio = (prefs[Keys.MIN_FVG_ATR] ?: 0.15).coerceIn(0.05, 1.0),
                structureLookbackCandles = (prefs[Keys.LOOKBACK] ?: 250).coerceIn(80, 1000),
                requireBodyCloseForBos = prefs[Keys.REQUIRE_BOS_CLOSE] ?: true,
                requireSweepRejectionClose = prefs[Keys.REQUIRE_SWEEP_REJECTION] ?: true,
                useInternalStructure = prefs[Keys.USE_INTERNAL_STRUCTURE] ?: true,
                displayTimeZoneId = prefs[Keys.DISPLAY_TZ] ?: "America/New_York",
                htfTimeframe = Timeframe.fromCode(prefs[Keys.HTF_CODE] ?: "4h"),
                mtfTimeframe = Timeframe.fromCode(prefs[Keys.MTF_CODE] ?: "1h"),
                ltfTimeframe = Timeframe.fromCode(prefs[Keys.LTF_CODE] ?: "15m"),
                minRiskReward = (prefs[Keys.MIN_RR] ?: 2.0).coerceIn(1.0, 10.0)
            ),
            webSocketStreamingEnabled = prefs[Keys.WS_ENABLED] ?: true,
            publicMarketDataOnlyMode = prefs[Keys.PUBLIC_MODE] ?: true,
            backendConfigured = secretVault.hasSecret(KeystoreSecretVault.KEY_BACKEND_URL),
            defaultAccountBalance = prefs[Keys.ACCOUNT_BALANCE] ?: 10_000.0,
            defaultRiskPct = prefs[Keys.RISK_PCT] ?: 1.0,
            defaultLeverage = prefs[Keys.LEVERAGE] ?: 5.0
        )
    }

    suspend fun updateSelectedSymbol(symbol: String) {
        context.dataStore.edit { it[Keys.SELECTED_SYMBOL] = symbol }
    }

    suspend fun updateSelectedTimeframe(timeframe: Timeframe) {
        context.dataStore.edit { it[Keys.SELECTED_TIMEFRAME] = timeframe.apiCode }
    }

    suspend fun updateRegion(region: DeltaRegion) {
        context.dataStore.edit { it[Keys.DELTA_REGION] = region.name }
    }

    suspend fun updateWebSocketEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WS_ENABLED] = enabled }
    }

    suspend fun updatePublicMode(publicOnly: Boolean) {
        context.dataStore.edit { it[Keys.PUBLIC_MODE] = publicOnly }
    }

    suspend fun updateStrategySettings(mode: StrategyMode, config: IctConfig) {
        context.dataStore.edit {
            it[Keys.STRATEGY_MODE] = mode.name
            it[Keys.SWING_SENSITIVITY] = config.swingSensitivity
            it[Keys.MIN_DISP_ATR] = config.minDisplacementAtrMultiple
            it[Keys.EQ_TOLERANCE_PCT] = config.equalLevelTolerancePct
            it[Keys.MIN_FVG_ATR] = config.minFvgSizeAtrRatio
            it[Keys.LOOKBACK] = config.structureLookbackCandles
            it[Keys.REQUIRE_BOS_CLOSE] = config.requireBodyCloseForBos
            it[Keys.REQUIRE_SWEEP_REJECTION] = config.requireSweepRejectionClose
            it[Keys.USE_INTERNAL_STRUCTURE] = config.useInternalStructure
            it[Keys.DISPLAY_TZ] = config.displayTimeZoneId
            it[Keys.HTF_CODE] = config.htfTimeframe.apiCode
            it[Keys.MTF_CODE] = config.mtfTimeframe.apiCode
            it[Keys.LTF_CODE] = config.ltfTimeframe.apiCode
            it[Keys.MIN_RR] = config.minRiskReward
        }
    }

    suspend fun updateRiskDefaults(balance: Double, riskPct: Double, leverage: Double) {
        context.dataStore.edit {
            it[Keys.ACCOUNT_BALANCE] = balance
            it[Keys.RISK_PCT] = riskPct
            it[Keys.LEVERAGE] = leverage
        }
    }

    fun getBackendUrl(): String? = secretVault.readSecret(KeystoreSecretVault.KEY_BACKEND_URL)

    fun saveBackendCredentials(backendUrl: String, sessionToken: String) {
        secretVault.storeSecret(KeystoreSecretVault.KEY_BACKEND_URL, backendUrl.trim())
        secretVault.storeSecret(KeystoreSecretVault.KEY_SESSION_TOKEN, sessionToken.trim())
    }

    fun clearBackendCredentials() {
        secretVault.clearAll()
    }
}
