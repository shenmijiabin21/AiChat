package com.aichat.app

import android.app.Application
import com.aichat.app.data.datastore.SettingsStore
import com.aichat.app.data.remote.CleartextGuard
import com.aichat.app.data.repository.ChatRepository
import com.aichat.app.data.repository.FriendRepository
import com.aichat.app.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class AiChatApplication : Application() {

    @Inject
    lateinit var friendRepository: FriendRepository

    @Inject
    lateinit var chatRepository: ChatRepository

    @Inject
    lateinit var lifeRepository: com.aichat.app.data.repository.LifeRepository

    @Inject
    lateinit var settingsStore: SettingsStore

    @Inject
    lateinit var cleartextGuard: CleartextGuard

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        appScope.launch { friendRepository.seedBuiltinIfEmpty() }
        appScope.launch { chatRepository.recoverInterruptedStreaming() }
        // 本地提醒：应用启动时重新排程（系统/时区变化后由 ReminderRescheduleReceiver 触发）。
        appScope.launch { runCatching { lifeRepository.rescheduleAllPending() } }
        appScope.launch {
            settingsStore.settings.collectLatest { settings ->
                cleartextGuard.setAllowCleartextLocal(settings.allowCleartextLocal)
            }
        }
    }
}
