package com.aichat.app

import android.app.Application
import com.aichat.app.data.datastore.SettingsStore
import com.aichat.app.data.remote.CleartextGuard
import com.aichat.app.data.repository.FriendRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class AiChatApplication : Application() {

    @Inject
    lateinit var friendRepository: FriendRepository

    @Inject
    lateinit var settingsStore: SettingsStore

    @Inject
    lateinit var cleartextGuard: CleartextGuard

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch { friendRepository.seedBuiltinIfEmpty() }
        appScope.launch {
            settingsStore.settings.collectLatest { settings ->
                cleartextGuard.setAllowCleartext(settings.allowCleartextLocal)
            }
        }
    }
}
