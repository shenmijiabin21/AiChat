package com.aichat.app.ui.me

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aichat.app.data.datastore.AppSettings
import com.aichat.app.data.datastore.SettingsStore
import com.aichat.app.data.datastore.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
) : ViewModel() {
    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    // 昵称与字号在输入/拖动过程中会连续变化，去抖后再写 DataStore，避免每个字符都落盘。
    private val pendingUserName = MutableStateFlow<String?>(null)
    private val pendingFontScale = MutableStateFlow<Float?>(null)

    /** 输入框的即时值（内存态），避免去抖写入期间回显 DataStore 旧值造成输入跳动。 */
    private val _userNameDraft = MutableStateFlow<String?>(null)
    val userNameDraft: StateFlow<String?> = _userNameDraft

    private val _fontScaleDraft = MutableStateFlow<Float?>(null)
    val fontScaleDraft: StateFlow<Float?> = _fontScaleDraft

    init {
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
                .debounce(WRITE_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collect { settingsStore.setFontSizeScale(it) }
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsStore.setThemeMode(mode) }
    fun setAllowCleartextLocal(allow: Boolean) = viewModelScope.launch { settingsStore.setAllowCleartextLocal(allow) }

    /** 输入过程中只更新内存草稿与去抖队列，停顿 300ms 后才写入 DataStore。 */
    fun setFontSizeScale(scale: Float) {
        _fontScaleDraft.value = scale
        pendingFontScale.value = scale
    }

    fun setUserName(name: String) {
        _userNameDraft.value = name
        pendingUserName.value = name
    }

    private companion object {
        const val WRITE_DEBOUNCE_MS = 300L
    }
}
