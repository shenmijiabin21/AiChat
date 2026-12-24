package com.aichat.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class ThemeMode(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fontSizeScale: Float = 1f,
    val allowCleartextLocal: Boolean = false,
    val userName: String = "",
)

@Singleton
class SettingsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dataStore get() = context.settingsDataStore

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[KEY_THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            fontSizeScale = prefs[KEY_FONT_SIZE] ?: 1f,
            allowCleartextLocal = prefs[KEY_ALLOW_CLEARTEXT] ?: false,
            userName = prefs[KEY_USER_NAME] ?: "",
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    suspend fun setFontSizeScale(scale: Float) = dataStore.edit { it[KEY_FONT_SIZE] = scale }
    suspend fun setAllowCleartextLocal(allow: Boolean) = dataStore.edit { it[KEY_ALLOW_CLEARTEXT] = allow }
    suspend fun setUserName(name: String) = dataStore.edit { it[KEY_USER_NAME] = name.trim() }

    suspend fun userNameSnapshot(): String = settings.first().userName

    suspend fun currentUserName(): String? = settings.first().userName.ifBlank { null }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_FONT_SIZE = floatPreferencesKey("font_size_scale")
        val KEY_ALLOW_CLEARTEXT = booleanPreferencesKey("allow_cleartext_local")
        val KEY_USER_NAME = stringPreferencesKey("user_name")
    }
}
