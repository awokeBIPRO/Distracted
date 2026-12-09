package com.distracted.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.data.model.ProtectionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.protectionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "distracted_protection"
)

/**
 * DataStore-backed persistence for [ProtectionConfig].
 */
class ProtectionPreferences(private val context: Context) {

    private object Keys {
        val MODE = stringPreferencesKey("mode")
        val COOLDOWN_HOURS = intPreferencesKey("cooldown_hours")
        val PARTNER_NAME = stringPreferencesKey("partner_name")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val TAMPER_GUARD = booleanPreferencesKey("tamper_guard_enabled")
        val STRICT_MODE = booleanPreferencesKey("strict_mode_enabled")
        val CUSTOM_BLOCK_MESSAGE = stringPreferencesKey("custom_block_message")
        val CUSTOM_BLOCK_PHOTO_PATH = stringPreferencesKey("custom_block_photo_path")
        val FAILED_ATTEMPTS = intPreferencesKey("failed_pin_attempts")
        val LOCKOUT_UNTIL = longPreferencesKey("pin_lockout_until")
        val PARTNER_UNLOCK_UNTIL = longPreferencesKey("partner_unlock_until")
    }

    val configFlow: Flow<ProtectionConfig> = context.protectionDataStore.data.map { prefs ->
        val mode = prefs[Keys.MODE]
            ?.let { runCatching { ProtectionMode.valueOf(it) }.getOrNull() }
            ?: ProtectionMode.COOLDOWN

        ProtectionConfig(
            mode = mode,
            cooldownHours = (prefs[Keys.COOLDOWN_HOURS] ?: 24).coerceIn(1, 168),
            partnerName = prefs[Keys.PARTNER_NAME] ?: "Accountability Partner",
            pinHash = prefs[Keys.PIN_HASH],
            pinSalt = prefs[Keys.PIN_SALT],
            tamperGuardEnabled = prefs[Keys.TAMPER_GUARD] ?: true,
            strictModeEnabled = prefs[Keys.STRICT_MODE] ?: false,
            customBlockMessage = prefs[Keys.CUSTOM_BLOCK_MESSAGE] ?: "",
            customBlockPhotoPath = prefs[Keys.CUSTOM_BLOCK_PHOTO_PATH],
            failedPinAttempts = prefs[Keys.FAILED_ATTEMPTS] ?: 0,
            pinLockoutUntilMillis = prefs[Keys.LOCKOUT_UNTIL] ?: 0L,
            partnerUnlockUntilMillis = prefs[Keys.PARTNER_UNLOCK_UNTIL] ?: 0L
        )
    }

    suspend fun getConfig(): ProtectionConfig = configFlow.first()

    suspend fun saveConfig(config: ProtectionConfig) {
        context.protectionDataStore.edit { prefs ->
            prefs[Keys.MODE] = config.mode.name
            prefs[Keys.COOLDOWN_HOURS] = config.cooldownHours.coerceIn(1, 168)
            prefs[Keys.PARTNER_NAME] = config.partnerName.ifBlank { "Accountability Partner" }
            if (config.pinHash != null) prefs[Keys.PIN_HASH] = config.pinHash else prefs.remove(Keys.PIN_HASH)
            if (config.pinSalt != null) prefs[Keys.PIN_SALT] = config.pinSalt else prefs.remove(Keys.PIN_SALT)
            prefs[Keys.TAMPER_GUARD] = config.tamperGuardEnabled || config.strictModeEnabled
            prefs[Keys.STRICT_MODE] = config.strictModeEnabled
            prefs[Keys.CUSTOM_BLOCK_MESSAGE] = config.customBlockMessage
            if (!config.customBlockPhotoPath.isNullOrBlank()) {
                prefs[Keys.CUSTOM_BLOCK_PHOTO_PATH] = config.customBlockPhotoPath
            } else {
                prefs.remove(Keys.CUSTOM_BLOCK_PHOTO_PATH)
            }
            prefs[Keys.FAILED_ATTEMPTS] = config.failedPinAttempts
            prefs[Keys.LOCKOUT_UNTIL] = config.pinLockoutUntilMillis
            prefs[Keys.PARTNER_UNLOCK_UNTIL] = config.partnerUnlockUntilMillis
        }
    }

    suspend fun updatePinAttemptState(failedAttempts: Int, lockoutUntilMillis: Long) {
        context.protectionDataStore.edit { prefs ->
            prefs[Keys.FAILED_ATTEMPTS] = failedAttempts
            prefs[Keys.LOCKOUT_UNTIL] = lockoutUntilMillis
        }
    }

    suspend fun setPartnerUnlockSession(unlockUntilMillis: Long) {
        context.protectionDataStore.edit { prefs ->
            prefs[Keys.PARTNER_UNLOCK_UNTIL] = unlockUntilMillis
            prefs[Keys.FAILED_ATTEMPTS] = 0
            prefs[Keys.LOCKOUT_UNTIL] = 0L
        }
    }
}
