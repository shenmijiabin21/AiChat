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
    /** 个人头像：图片引用（"avatars/<文件名>"）或 emoji/短文本；空串表示用昵称首字。 */
    val userAvatar: String = "",
    /** 玻璃卡片不透明度倍率（0.15–1.0），越大越不透明。 */
    val glassOpacity: Float = DEFAULT_GLASS_OPACITY,
    /** 背景模糊半径（dp）。 */
    val glassBlur: Float = DEFAULT_GLASS_BLUR,
    /** 用户上传的聊天背景引用（"backgrounds/<文件名>"），空串表示使用默认渐变背景。 */
    val chatBackground: String = "",
    /** 低性能模式：关闭不必要的模糊/动画，优先清晰流畅与省电。 */
    val lowPerformanceMode: Boolean = false,
) {
    companion object {
        const val DEFAULT_GLASS_OPACITY = 0.6f
        const val DEFAULT_GLASS_BLUR = 14f
        const val MIN_GLASS_OPACITY = 0.15f
        const val MAX_GLASS_BLUR = 32f
    }
}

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
            userAvatar = prefs[KEY_USER_AVATAR] ?: "",
            glassOpacity = prefs[KEY_GLASS_OPACITY] ?: AppSettings.DEFAULT_GLASS_OPACITY,
            glassBlur = prefs[KEY_GLASS_BLUR] ?: AppSettings.DEFAULT_GLASS_BLUR,
            chatBackground = prefs[KEY_CHAT_BACKGROUND] ?: "",
            lowPerformanceMode = prefs[KEY_LOW_PERFORMANCE] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    suspend fun setFontSizeScale(scale: Float) = dataStore.edit { it[KEY_FONT_SIZE] = scale }
    suspend fun setAllowCleartextLocal(allow: Boolean) = dataStore.edit { it[KEY_ALLOW_CLEARTEXT] = allow }
    suspend fun setUserName(name: String) = dataStore.edit { it[KEY_USER_NAME] = name.trim() }
    suspend fun setUserAvatar(avatar: String) = dataStore.edit { it[KEY_USER_AVATAR] = avatar.trim() }
    suspend fun setGlassOpacity(opacity: Float) = dataStore.edit {
        it[KEY_GLASS_OPACITY] = opacity.coerceIn(AppSettings.MIN_GLASS_OPACITY, 1f)
    }
    suspend fun setGlassBlur(blur: Float) = dataStore.edit {
        it[KEY_GLASS_BLUR] = blur.coerceIn(0f, AppSettings.MAX_GLASS_BLUR)
    }
    suspend fun setChatBackground(ref: String) = dataStore.edit { it[KEY_CHAT_BACKGROUND] = ref }
    suspend fun setLowPerformanceMode(enabled: Boolean) = dataStore.edit { it[KEY_LOW_PERFORMANCE] = enabled }

    suspend fun userNameSnapshot(): String = settings.first().userName

    suspend fun currentUserName(): String? = settings.first().userName.ifBlank { null }

    suspend fun settingsSnapshot(): AppSettings = settings.first()

    /**
     * 备份恢复：只覆盖备份中携带的用户偏好；媒体文件未随包恢复时保留本地引用。
     * 不触碰 allowCleartextLocal（安全开关始终由用户本机控制）。
     */
    suspend fun applyBackupSettings(
        backup: com.aichat.app.data.local.BackupSettings,
        hasAvatarMedia: Boolean,
        hasBackgroundMedia: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_USER_NAME] = backup.userName.trim()
            prefs[KEY_THEME_MODE] = runCatching { ThemeMode.valueOf(backup.themeMode) }.getOrDefault(ThemeMode.SYSTEM).name
            prefs[KEY_FONT_SIZE] = backup.fontSizeScale
            prefs[KEY_GLASS_OPACITY] = backup.glassOpacity.coerceIn(AppSettings.MIN_GLASS_OPACITY, 1f)
            prefs[KEY_GLASS_BLUR] = backup.glassBlur.coerceIn(0f, AppSettings.MAX_GLASS_BLUR)
            if (hasAvatarMedia) prefs[KEY_USER_AVATAR] = backup.userAvatar.trim()
            if (hasBackgroundMedia) prefs[KEY_CHAT_BACKGROUND] = backup.chatBackground.trim()
        }
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_FONT_SIZE = floatPreferencesKey("font_size_scale")
        val KEY_ALLOW_CLEARTEXT = booleanPreferencesKey("allow_cleartext_local")
        val KEY_USER_NAME = stringPreferencesKey("user_name")
        val KEY_USER_AVATAR = stringPreferencesKey("user_avatar")
        val KEY_GLASS_OPACITY = floatPreferencesKey("glass_opacity")
        val KEY_GLASS_BLUR = floatPreferencesKey("glass_blur")
        val KEY_CHAT_BACKGROUND = stringPreferencesKey("chat_background")
        val KEY_LOW_PERFORMANCE = booleanPreferencesKey("low_performance_mode")
    }
}
