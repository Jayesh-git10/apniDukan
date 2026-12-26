package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.locale.LanguageRegistry
import com.example.core.locale.VoiceGender
import com.example.data.local.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "apnidukan_prefs")

enum class BackendMode(val key: String) {
    LOCAL("local"),
    LIVE("live")
}

data class UserPrefs(
    val hasPickedLanguage: Boolean = false,
    val shopkeeperUiLanguage: String = "hi-Latn",
    val customerConversationLanguage: String = LanguageRegistry.AUTO_DETECT_CODE,
    val voiceGender: VoiceGender = VoiceGender.DEFAULT,
    val loggedInUserId: Long = 0L,
    val activeShopId: Long = 0L,
    val userRole: String = UserRole.SHOP_OWNER,
    val userName: String = "",
    val userPhone: String = "",
    val userIdentifier: String = "",
    val backendMode: BackendMode = BackendMode.LIVE,
    val backendBaseUrl: String = "http://127.0.0.1:8000",
    val jwtToken: String = ""
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val HAS_PICKED_LANG = booleanPreferencesKey("has_picked_lang")
        val UI_LANG = stringPreferencesKey("ui_lang")
        val CONV_LANG = stringPreferencesKey("conv_lang")
        val VOICE_GENDER = stringPreferencesKey("voice_gender")
        val USER_ID = longPreferencesKey("user_id")
        val SHOP_ID = longPreferencesKey("shop_id")
        val USER_ROLE = stringPreferencesKey("user_role")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_PHONE = stringPreferencesKey("user_phone")
        val USER_IDENTIFIER = stringPreferencesKey("user_identifier")
        val BACKEND_MODE = stringPreferencesKey("backend_mode")
        val BACKEND_URL = stringPreferencesKey("backend_url")
        val JWT_TOKEN = stringPreferencesKey("jwt_token")
    }

    val prefsFlow: Flow<UserPrefs> = context.dataStore.data.map { p ->
        UserPrefs(
            hasPickedLanguage = p[Keys.HAS_PICKED_LANG] ?: false,
            shopkeeperUiLanguage = p[Keys.UI_LANG] ?: "hi-Latn",
            customerConversationLanguage = p[Keys.CONV_LANG] ?: LanguageRegistry.AUTO_DETECT_CODE,
            voiceGender = VoiceGender.entries.firstOrNull { it.code == p[Keys.VOICE_GENDER] } ?: VoiceGender.DEFAULT,
            loggedInUserId = p[Keys.USER_ID] ?: 0L,
            activeShopId = p[Keys.SHOP_ID] ?: 0L,
            userRole = p[Keys.USER_ROLE] ?: UserRole.SHOP_OWNER,
            userName = p[Keys.USER_NAME] ?: "",
            userPhone = p[Keys.USER_PHONE] ?: "",
            userIdentifier = p[Keys.USER_IDENTIFIER] ?: "",
            backendMode = BackendMode.LIVE,
            backendBaseUrl = p[Keys.BACKEND_URL]?.takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8000",
            jwtToken = p[Keys.JWT_TOKEN] ?: ""
        )
    }

    suspend fun setUiLanguage(code: String, markPicked: Boolean = true) {
        context.dataStore.edit { p ->
            p[Keys.UI_LANG] = code
            if (markPicked) p[Keys.HAS_PICKED_LANG] = true
        }
    }

    suspend fun setConversationLanguage(code: String) {
        context.dataStore.edit { p -> p[Keys.CONV_LANG] = code }
    }

    suspend fun setVoiceGender(gender: VoiceGender) {
        context.dataStore.edit { p -> p[Keys.VOICE_GENDER] = gender.code }
    }

    suspend fun setSession(
        userId: Long,
        shopId: Long,
        role: String = UserRole.SHOP_OWNER,
        userName: String = "",
        userPhone: String = "",
        identifier: String = "",
        jwtToken: String = ""
    ) {
        context.dataStore.edit { p ->
            p[Keys.USER_ID] = userId
            p[Keys.SHOP_ID] = shopId
            p[Keys.USER_ROLE] = role
            p[Keys.USER_NAME] = userName
            p[Keys.USER_PHONE] = userPhone
            p[Keys.USER_IDENTIFIER] = identifier
            p[Keys.JWT_TOKEN] = jwtToken
        }
    }

    suspend fun clearSession() {
        context.dataStore.edit { p ->
            p[Keys.USER_ID] = 0L
            p[Keys.SHOP_ID] = 0L
            p[Keys.USER_ROLE] = UserRole.SHOP_OWNER
            p[Keys.USER_NAME] = ""
            p[Keys.USER_PHONE] = ""
            p[Keys.USER_IDENTIFIER] = ""
            p[Keys.JWT_TOKEN] = ""
        }
    }

    suspend fun setBackendConfig(mode: BackendMode, url: String) {
        context.dataStore.edit { p ->
            p[Keys.BACKEND_MODE] = mode.key
            p[Keys.BACKEND_URL] = url.trim()
        }
    }
}
