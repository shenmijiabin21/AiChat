package com.aichat.app.ui.me

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.avatar.AvatarStore
import com.aichat.app.data.background.BackgroundStore
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.data.datastore.SettingsStore
import com.aichat.app.data.datastore.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsStore: SettingsStore,
    private val avatarStore: AvatarStore,
    private val backgroundStore: BackgroundStore,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    // 昵称、字号、玻璃参数在输入/拖动过程中会连续变化，去抖后再写 DataStore，避免每个事件都落盘。
    private val pendingUserName = MutableStateFlow<String?>(null)
    private val pendingFontScale = MutableStateFlow<Float?>(null)
    private val pendingGlassOpacity = MutableStateFlow<Float?>(null)
    private val pendingGlassBlur = MutableStateFlow<Float?>(null)

    /** 输入框的即时值（内存态），避免去抖写入期间回显 DataStore 旧值造成输入跳动。 */
    private val _userNameDraft = MutableStateFlow<String?>(null)
    val userNameDraft: StateFlow<String?> = _userNameDraft

    private val _fontScaleDraft = MutableStateFlow<Float?>(null)
    val fontScaleDraft: StateFlow<Float?> = _fontScaleDraft

    private val _glassOpacityDraft = MutableStateFlow<Float?>(null)
    val glassOpacityDraft: StateFlow<Float?> = _glassOpacityDraft

    private val _glassBlurDraft = MutableStateFlow<Float?>(null)
    val glassBlurDraft: StateFlow<Float?> = _glassBlurDraft

    private val _isImportingBackground = MutableStateFlow(false)
    val isImportingBackground: StateFlow<Boolean> = _isImportingBackground.asStateFlow()

    private val _isImportingAvatar = MutableStateFlow(false)
    val isImportingAvatar: StateFlow<Boolean> = _isImportingAvatar.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** 旧背景引用，切换或恢复默认后清理文件。 */
    private var previousBackground: String = ""

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { previousBackground = it.chatBackground }
        }
        viewModelScope.launch {
            pendingUserName
                .filterNotNull()
                .debounce(WRITE_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collect { settingsStore.setUserName(it) }
        }
        viewModelScope.launch {
            pendingFontScale
                .filterNotNull()
                .distinctUntilChanged()
                .collect { settingsStore.setFontSizeScale(it) }
        }
        viewModelScope.launch {
            pendingGlassOpacity
                .filterNotNull()
                .collect { settingsStore.setGlassOpacity(it) }
        }
        viewModelScope.launch {
            pendingGlassBlur
                .filterNotNull()
                .collect { settingsStore.setGlassBlur(it) }
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsStore.setThemeMode(mode) }
    fun setAllowCleartextLocal(allow: Boolean) = viewModelScope.launch { settingsStore.setAllowCleartextLocal(allow) }
    fun setLowPerformanceMode(enabled: Boolean) = viewModelScope.launch { settingsStore.setLowPerformanceMode(enabled) }

    /** 输入过程中只更新内存草稿与去抖队列，停顿 300ms 后才写入 DataStore。 */
    fun setFontSizeScale(scale: Float) {
        _fontScaleDraft.value = scale
        pendingFontScale.value = scale
    }

    fun setGlassOpacity(opacity: Float) {
        _glassOpacityDraft.value = opacity
        pendingGlassOpacity.value = opacity
    }

    fun setGlassBlur(blur: Float) {
        _glassBlurDraft.value = blur
        pendingGlassBlur.value = blur
    }

    fun setUserName(name: String) {
        _userNameDraft.value = name
        pendingUserName.value = name
    }

    fun consumeMessage() { _message.value = null }

    /** 从相册选聊天背景：压缩保存后写入设置。 */
    fun pickChatBackground(uri: Uri) {
        viewModelScope.launch {
            _isImportingBackground.value = true
            val saved = backgroundStore.saveFromUri(uri)
            _isImportingBackground.value = false
            if (saved != null) {
                val old = previousBackground
                settingsStore.setChatBackground(saved)
                if (old.isNotBlank() && old != saved) backgroundStore.delete(old)
                _message.value = "已更换聊天背景"
            } else {
                _message.value = "无法读取所选图片"
            }
        }
    }

    /** 恢复默认渐变背景。 */
    fun clearChatBackground() {
        viewModelScope.launch {
            val old = previousBackground
            settingsStore.setChatBackground("")
            backgroundStore.delete(old)
            _message.value = "已恢复默认背景"
        }
    }

    /** 从相册选个人头像：压缩保存后写入设置。 */
    fun pickUserAvatar(uri: Uri) {
        viewModelScope.launch {
            _isImportingAvatar.value = true
            val saved = avatarStore.saveFromUri(uri)
            _isImportingAvatar.value = false
            if (saved != null) {
                val old = settings.value.userAvatar
                settingsStore.setUserAvatar(saved)
                if (old.isNotBlank() && old != saved) avatarStore.delete(old)
            } else {
                _message.value = "无法读取所选图片"
            }
        }
    }

    fun clearUserAvatar() {
        viewModelScope.launch {
            val old = settings.value.userAvatar
            settingsStore.setUserAvatar("")
            if (old.isNotBlank()) avatarStore.delete(old)
        }
    }

    private companion object {
        const val WRITE_DEBOUNCE_MS = 300L
    }
}
