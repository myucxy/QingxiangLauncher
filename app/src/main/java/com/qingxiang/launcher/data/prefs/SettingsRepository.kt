package com.qingxiang.launcher.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.qingxiangDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "qingxiang_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

sealed interface PinVerifyResult {
    data object Success : PinVerifyResult
    data class WrongPin(val remainingAttemptsBeforeLockout: Int) : PinVerifyResult
    data class LockedOut(val remainingSeconds: Long) : PinVerifyResult
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val RECOVERY_HASH = stringPreferencesKey("recovery_hash")
        val RECOVERY_SALT = stringPreferencesKey("recovery_salt")
        val PIN_FAILED_ATTEMPTS = intPreferencesKey("pin_failed_attempts")
        val PIN_LOCKED_UNTIL = longPreferencesKey("pin_locked_until")
        val FONT_SCALE = stringPreferencesKey("font_scale")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CARD_INTERACTION = stringPreferencesKey("card_interaction")
        val CLOCK_FORMAT = stringPreferencesKey("clock_format")
        val HOME_SECTION_ORDER = stringPreferencesKey("home_section_order")
        val HOME_SCROLL_DIRECTION = stringPreferencesKey("home_scroll_direction")
        val AUTO_APPROVE_WECHAT_SHORTCUT = booleanPreferencesKey("auto_approve_wechat_shortcut")

        // TTS
        val TTS_MASTER = booleanPreferencesKey("tts_master")
        val TTS_TAP = booleanPreferencesKey("tts_tap")
        val TTS_TIME = booleanPreferencesKey("tts_time")
        val TTS_PHONE_INCOMING = booleanPreferencesKey("tts_phone_incoming")
        val TTS_UNKNOWN_WARN = booleanPreferencesKey("tts_unknown_warn")
        val TTS_WECHAT_INCOMING = booleanPreferencesKey("tts_wechat_incoming")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_NIGHT_DND = booleanPreferencesKey("tts_night_dnd")
        val TTS_NIGHT_START = intPreferencesKey("tts_night_start")
        val TTS_NIGHT_END = intPreferencesKey("tts_night_end")

        // Guard
        val GUARD_BLOCK_INSTALLER = booleanPreferencesKey("guard_block_installer")
        val GUARD_BLOCK_DOWNLOAD = booleanPreferencesKey("guard_block_download")
        val GUARD_SKIP_ADS = booleanPreferencesKey("guard_skip_ads")
        val GUARD_MAINT_MINUTES = intPreferencesKey("guard_maint_minutes")
        val GUARD_MAINT_UNTIL = longPreferencesKey("guard_maint_until")
        val GUARD_WECHAT_RULE_JSON = stringPreferencesKey("guard_wechat_rule_json")
        val GUARD_CUSTOM_RULES_JSON = stringPreferencesKey("guard_custom_rules_json")
        val GUARD_DPC_HIDDEN = stringSetPreferencesKey("guard_dpc_hidden")
        val GUARD_ROOT_FROZEN = stringSetPreferencesKey("guard_root_frozen")
        val GUARD_MAINT_TEMP_UNFROZEN = stringSetPreferencesKey("guard_maint_temp_unfrozen")
        val GUARD_ROOT_DNS_ENABLED = booleanPreferencesKey("guard_root_dns_enabled")
        val GUARD_ROOT_DNS_HOST = stringPreferencesKey("guard_root_dns_host")
        val GUARD_ROOT_PREVIOUSLY_GRANTED = booleanPreferencesKey("guard_root_previously_granted")
        val GUARD_ROOT_AUTO_HEAL = booleanPreferencesKey("guard_root_auto_heal")
        val GUARD_KEEP_MOBILE_DATA_OFF = booleanPreferencesKey("guard_keep_mobile_data_off")
        val GUARD_LUNARIS_BACKUP_JSON = stringPreferencesKey("guard_lunaris_backup_json")
        val TTS_MASTER_AUTO_OFF = booleanPreferencesKey("tts_master_auto_off")
    }

    val settingsFlow: Flow<LauncherSettings> = context.qingxiangDataStore.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs -> readLauncherSettings(prefs) }

    suspend fun getCurrent(): LauncherSettings = settingsFlow.first()

    suspend fun savePinAndRecovery(pin: String, recoveryCode: String) {
        require(PinSecurityHelper.isValidPinFormat(pin)) { "PIN 必须为 6 位数字" }
        require(PinSecurityHelper.isValidRecoveryCode(recoveryCode)) { "恢复口令需为 4-32 位字符" }
        // Offload CPU-heavy PBKDF2 hashing to Dispatchers.Default so UI thread never stalls
        val (hashedPin, hashedRecovery) = withContext(Dispatchers.Default) {
            PinSecurityHelper.hashSecret(pin) to PinSecurityHelper.hashSecret(recoveryCode)
        }
        context.qingxiangDataStore.edit { prefs ->
            prefs[Keys.PIN_HASH] = hashedPin.hashBase64
            prefs[Keys.PIN_SALT] = hashedPin.saltBase64
            prefs[Keys.RECOVERY_HASH] = hashedRecovery.hashBase64
            prefs[Keys.RECOVERY_SALT] = hashedRecovery.saltBase64
            prefs[Keys.PIN_FAILED_ATTEMPTS] = 0
            prefs[Keys.PIN_LOCKED_UNTIL] = 0L
        }
    }

    suspend fun updatePinOnly(newPin: String) {
        require(PinSecurityHelper.isValidPinFormat(newPin)) { "PIN 必须为 6 位数字" }
        val hashedPin = withContext(Dispatchers.Default) {
            PinSecurityHelper.hashSecret(newPin)
        }
        context.qingxiangDataStore.edit { prefs ->
            prefs[Keys.PIN_HASH] = hashedPin.hashBase64
            prefs[Keys.PIN_SALT] = hashedPin.saltBase64
            prefs[Keys.PIN_FAILED_ATTEMPTS] = 0
            prefs[Keys.PIN_LOCKED_UNTIL] = 0L
        }
    }

    suspend fun verifyPinWithLockout(
        pin: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PinVerifyResult {
        val current = getCurrent()
        val lockedRemaining = current.pinLockoutRemainingSeconds(nowEpochMs)
        if (lockedRemaining > 0L) {
            return PinVerifyResult.LockedOut(lockedRemaining)
        }

        val ok = withContext(Dispatchers.Default) {
            PinSecurityHelper.verifySecret(pin, current.pinHash, current.pinSalt)
        }
        if (ok) {
            context.qingxiangDataStore.edit { prefs ->
                prefs[Keys.PIN_FAILED_ATTEMPTS] = 0
                prefs[Keys.PIN_LOCKED_UNTIL] = 0L
            }
            return PinVerifyResult.Success
        }

        var result: PinVerifyResult = PinVerifyResult.WrongPin(MAX_PIN_ATTEMPTS - 1)
        context.qingxiangDataStore.edit { prefs ->
            val prevAttempts = prefs[Keys.PIN_FAILED_ATTEMPTS] ?: 0
            val nextAttempts = prevAttempts + 1
            prefs[Keys.PIN_FAILED_ATTEMPTS] = nextAttempts
            if (nextAttempts >= MAX_PIN_ATTEMPTS) {
                val penaltyMultiplier = ((nextAttempts - MAX_PIN_ATTEMPTS) + 1).coerceAtMost(5)
                val lockoutMs = penaltyMultiplier * 60_000L
                prefs[Keys.PIN_LOCKED_UNTIL] = nowEpochMs + lockoutMs
                result = PinVerifyResult.LockedOut(lockoutMs / 1000L)
            } else {
                result = PinVerifyResult.WrongPin(MAX_PIN_ATTEMPTS - nextAttempts)
            }
        }
        return result
    }

    suspend fun verifyRecoveryCode(code: String): Boolean {
        val current = getCurrent()
        return withContext(Dispatchers.Default) {
            PinSecurityHelper.verifySecret(code, current.recoveryHash, current.recoverySalt)
        }
    }

    suspend fun setSetupCompleted(completed: Boolean) {
        context.qingxiangDataStore.edit { it[Keys.SETUP_COMPLETED] = completed }
    }

    suspend fun updateUiSettings(
        fontScale: FontScaleLevel? = null,
        themeMode: ThemeMode? = null,
        cardInteractionMode: CardInteractionMode? = null,
        clockFormatMode: ClockFormatMode? = null,
        homeSectionOrder: HomeSectionOrder? = null,
        homeScrollDirection: HomeScrollDirection? = null,
        autoApproveWeChatShortcut: Boolean? = null
    ) {
        context.qingxiangDataStore.edit { prefs ->
            fontScale?.let { prefs[Keys.FONT_SCALE] = it.name }
            themeMode?.let { prefs[Keys.THEME_MODE] = it.name }
            cardInteractionMode?.let { prefs[Keys.CARD_INTERACTION] = it.name }
            clockFormatMode?.let { prefs[Keys.CLOCK_FORMAT] = it.name }
            homeSectionOrder?.let { prefs[Keys.HOME_SECTION_ORDER] = it.name }
            homeScrollDirection?.let { prefs[Keys.HOME_SCROLL_DIRECTION] = it.name }
            autoApproveWeChatShortcut?.let { prefs[Keys.AUTO_APPROVE_WECHAT_SHORTCUT] = it }
        }
    }

    /** Atomic read-modify-write inside DataStore edit block to avoid concurrent lost updates. */
    suspend fun updateTtsSettings(transform: (TtsSettings) -> TtsSettings) {
        context.qingxiangDataStore.edit { prefs ->
            val current = readTtsSettings(prefs)
            val updated = transform(current)
            writeTtsSettings(prefs, updated)
            // Guardian touched the master switch manually: stop auto-managing it
            if (updated.masterEnabled != current.masterEnabled) {
                prefs[Keys.TTS_MASTER_AUTO_OFF] = false
            }
        }
    }

    /**
     * No usable Chinese voice engine -> master switch defaults OFF (only if never set by the guardian);
     * engine becomes ready later -> turned ON again if (and only if) it was auto-disabled by us.
     */
    suspend fun syncTtsMasterWithEngine(engineReady: Boolean) {
        context.qingxiangDataStore.edit { prefs ->
            val autoOff = prefs[Keys.TTS_MASTER_AUTO_OFF] ?: false
            if (!engineReady) {
                if (prefs[Keys.TTS_MASTER] == null) {
                    prefs[Keys.TTS_MASTER] = false
                    prefs[Keys.TTS_MASTER_AUTO_OFF] = true
                }
            } else if (autoOff) {
                prefs[Keys.TTS_MASTER] = true
                prefs[Keys.TTS_MASTER_AUTO_OFF] = false
            }
        }
    }

    /** Atomic read-modify-write inside DataStore edit block to avoid concurrent lost updates. */
    suspend fun updateGuardSettings(transform: (GuardSettings) -> GuardSettings) {
        context.qingxiangDataStore.edit { prefs ->
            val current = readGuardSettings(prefs)
            val updated = transform(current)
            writeGuardSettings(prefs, updated)
        }
    }

    private fun readLauncherSettings(prefs: Preferences): LauncherSettings {
        return LauncherSettings(
            isSetupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            pinSalt = prefs[Keys.PIN_SALT] ?: "",
            recoveryHash = prefs[Keys.RECOVERY_HASH] ?: "",
            recoverySalt = prefs[Keys.RECOVERY_SALT] ?: "",
            pinFailedAttempts = prefs[Keys.PIN_FAILED_ATTEMPTS] ?: 0,
            pinLockedUntilEpochMs = prefs[Keys.PIN_LOCKED_UNTIL] ?: 0L,
            fontScale = prefs[Keys.FONT_SCALE]
                ?.let { runCatching { FontScaleLevel.valueOf(it) }.getOrNull() }
                ?: FontScaleLevel.EXTRA_LARGE,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.WARM_LIGHT,
            cardInteractionMode = prefs[Keys.CARD_INTERACTION]
                ?.let { runCatching { CardInteractionMode.valueOf(it) }.getOrNull() }
                ?: CardInteractionMode.SINGLE_TAP_DEFAULT,
            clockFormatMode = prefs[Keys.CLOCK_FORMAT]
                ?.let { runCatching { ClockFormatMode.valueOf(it) }.getOrNull() }
                ?: ClockFormatMode.HOUR_12,
            homeSectionOrder = prefs[Keys.HOME_SECTION_ORDER]
                ?.let { runCatching { HomeSectionOrder.valueOf(it) }.getOrNull() }
                ?: HomeSectionOrder.CONTACTS_FIRST,
            homeScrollDirection = prefs[Keys.HOME_SCROLL_DIRECTION]
                ?.let { runCatching { HomeScrollDirection.valueOf(it) }.getOrNull() }
                ?: HomeScrollDirection.VERTICAL,
            autoApproveWeChatShortcut = prefs[Keys.AUTO_APPROVE_WECHAT_SHORTCUT] ?: true,
            tts = readTtsSettings(prefs),
            guard = readGuardSettings(prefs)
        )
    }

    private fun readTtsSettings(prefs: Preferences): TtsSettings {
        return TtsSettings(
            masterEnabled = prefs[Keys.TTS_MASTER] ?: true,
            speakOnTap = prefs[Keys.TTS_TAP] ?: true,
            speakTimeOnTap = prefs[Keys.TTS_TIME] ?: true,
            speakPhoneIncoming = prefs[Keys.TTS_PHONE_INCOMING] ?: true,
            speakUnknownCallerWarning = prefs[Keys.TTS_UNKNOWN_WARN] ?: true,
            speakWeChatIncoming = prefs[Keys.TTS_WECHAT_INCOMING] ?: true,
            speechRate = prefs[Keys.TTS_SPEECH_RATE] ?: 0.9f,
            nightDndEnabled = prefs[Keys.TTS_NIGHT_DND] ?: true,
            nightDndStartHour = prefs[Keys.TTS_NIGHT_START] ?: 22,
            nightDndEndHour = prefs[Keys.TTS_NIGHT_END] ?: 7
        )
    }

    private fun writeTtsSettings(prefs: MutablePreferences, updated: TtsSettings) {
        prefs[Keys.TTS_MASTER] = updated.masterEnabled
        prefs[Keys.TTS_TAP] = updated.speakOnTap
        prefs[Keys.TTS_TIME] = updated.speakTimeOnTap
        prefs[Keys.TTS_PHONE_INCOMING] = updated.speakPhoneIncoming
        prefs[Keys.TTS_UNKNOWN_WARN] = updated.speakUnknownCallerWarning
        prefs[Keys.TTS_WECHAT_INCOMING] = updated.speakWeChatIncoming
        prefs[Keys.TTS_SPEECH_RATE] = updated.speechRate.coerceIn(0.6f, 1.5f)
        prefs[Keys.TTS_NIGHT_DND] = updated.nightDndEnabled
        prefs[Keys.TTS_NIGHT_START] = updated.nightDndStartHour.coerceIn(0, 23)
        prefs[Keys.TTS_NIGHT_END] = updated.nightDndEndHour.coerceIn(0, 23)
    }

    private fun readGuardSettings(prefs: Preferences): GuardSettings {
        return GuardSettings(
            accessibilityBlockInstaller = prefs[Keys.GUARD_BLOCK_INSTALLER] ?: true,
            accessibilityBlockDownloadPopup = prefs[Keys.GUARD_BLOCK_DOWNLOAD] ?: true,
            accessibilitySkipAds = prefs[Keys.GUARD_SKIP_ADS] ?: true,
            maintenanceDurationMinutes = prefs[Keys.GUARD_MAINT_MINUTES] ?: 10,
            maintenanceUntilEpochMs = prefs[Keys.GUARD_MAINT_UNTIL] ?: 0L,
            customWeChatRuleJson = prefs[Keys.GUARD_WECHAT_RULE_JSON] ?: "",
            customGuardRulesJson = prefs[Keys.GUARD_CUSTOM_RULES_JSON] ?: "",
            dpcHiddenPackages = prefs[Keys.GUARD_DPC_HIDDEN] ?: emptySet(),
            rootFrozenPackages = prefs[Keys.GUARD_ROOT_FROZEN] ?: emptySet(),
            maintenanceTempUnfrozenPackages = prefs[Keys.GUARD_MAINT_TEMP_UNFROZEN] ?: emptySet(),
            rootPrivateDnsEnabled = prefs[Keys.GUARD_ROOT_DNS_ENABLED] ?: false,
            rootPrivateDnsHost = prefs[Keys.GUARD_ROOT_DNS_HOST] ?: "dns.alidns.com",
            rootPreviouslyGranted = prefs[Keys.GUARD_ROOT_PREVIOUSLY_GRANTED] ?: false,
            rootAutoHealEnabled = prefs[Keys.GUARD_ROOT_AUTO_HEAL] ?: true,
            keepMobileDataOff = prefs[Keys.GUARD_KEEP_MOBILE_DATA_OFF] ?: true,
            lunarisBackupJson = prefs[Keys.GUARD_LUNARIS_BACKUP_JSON] ?: ""
        )
    }

    private fun writeGuardSettings(prefs: MutablePreferences, updated: GuardSettings) {
        prefs[Keys.GUARD_BLOCK_INSTALLER] = updated.accessibilityBlockInstaller
        prefs[Keys.GUARD_BLOCK_DOWNLOAD] = updated.accessibilityBlockDownloadPopup
        prefs[Keys.GUARD_SKIP_ADS] = updated.accessibilitySkipAds
        prefs[Keys.GUARD_MAINT_MINUTES] = updated.maintenanceDurationMinutes.coerceIn(1, 60)
        prefs[Keys.GUARD_MAINT_UNTIL] = updated.maintenanceUntilEpochMs
        prefs[Keys.GUARD_WECHAT_RULE_JSON] = updated.customWeChatRuleJson
        prefs[Keys.GUARD_CUSTOM_RULES_JSON] = updated.customGuardRulesJson
        prefs[Keys.GUARD_DPC_HIDDEN] = updated.dpcHiddenPackages
        prefs[Keys.GUARD_ROOT_FROZEN] = updated.rootFrozenPackages
        prefs[Keys.GUARD_MAINT_TEMP_UNFROZEN] = updated.maintenanceTempUnfrozenPackages
        prefs[Keys.GUARD_ROOT_DNS_ENABLED] = updated.rootPrivateDnsEnabled
        prefs[Keys.GUARD_ROOT_DNS_HOST] = updated.rootPrivateDnsHost.trim()
        prefs[Keys.GUARD_ROOT_PREVIOUSLY_GRANTED] = updated.rootPreviouslyGranted
        prefs[Keys.GUARD_ROOT_AUTO_HEAL] = updated.rootAutoHealEnabled
        prefs[Keys.GUARD_KEEP_MOBILE_DATA_OFF] = updated.keepMobileDataOff
        prefs[Keys.GUARD_LUNARIS_BACKUP_JSON] = updated.lunarisBackupJson
    }

    companion object {
        const val MAX_PIN_ATTEMPTS = 5
    }
}
