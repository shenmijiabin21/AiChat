package com.aichat.app.di

import android.content.Context
import androidx.room.Room
import com.aichat.app.data.local.AiChatDatabase
import com.aichat.app.data.local.FriendDao
import com.aichat.app.data.local.MemoryDao
import com.aichat.app.data.local.MessageDao
import com.aichat.app.data.local.ProviderDao
import com.aichat.app.data.local.ThreadDao
import com.aichat.app.data.remote.AnthropicApi
import com.aichat.app.data.remote.AnthropicClient
import com.aichat.app.data.remote.CleartextGuard
import com.aichat.app.data.remote.DefaultLlmGateway
import com.aichat.app.data.remote.LlmGateway
import com.aichat.app.data.remote.OpenAiCompatApi
import com.aichat.app.data.remote.OpenAiCompatClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideCleartextGuard(): CleartextGuard = CleartextGuard()

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): kotlinx.coroutines.CoroutineScope =
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    @Provides
    @Singleton
    fun provideOkHttpClient(guard: CleartextGuard, @ApplicationContext context: Context): OkHttpClient {
        val client = OkHttpClient.Builder()
            .addNetworkInterceptor(guard)
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        // 启动时把开关状态同步进拦截器，之后由 SettingsStore 的收集持续更新（见 AiChatApplication）。
        return client
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AiChatDatabase =
        Room.databaseBuilder(context, AiChatDatabase::class.java, "aichat.db")
            .addMigrations(*com.aichat.app.data.local.Migrations.all)
            .build()

    @Provides
    @Singleton
    @AppSingleton
    fun provideGenerationManager(): com.aichat.app.domain.chat.ChatGenerationManager =
        com.aichat.app.domain.chat.ChatGenerationManager()

    @Provides
    @Singleton
    fun provideTransactionRunner(db: AiChatDatabase): com.aichat.app.data.local.TransactionRunner =
        com.aichat.app.data.local.RoomTransactionRunner(db)

    @Provides
    fun provideProviderDao(db: AiChatDatabase): ProviderDao = db.providerDao()

    @Provides
    fun provideFriendDao(db: AiChatDatabase): FriendDao = db.friendDao()

    @Provides
    fun provideThreadDao(db: AiChatDatabase): ThreadDao = db.threadDao()

    @Provides
    fun provideMessageDao(db: AiChatDatabase): MessageDao = db.messageDao()

    @Provides
    fun provideMemoryDao(db: AiChatDatabase): MemoryDao = db.memoryDao()

    @Provides
    fun provideGroupMemberDao(db: AiChatDatabase): com.aichat.app.data.local.GroupMemberDao = db.groupMemberDao()

    @Provides
    fun provideModelConfigDao(db: AiChatDatabase): com.aichat.app.data.local.ModelConfigDao = db.modelConfigDao()

    @Provides
    fun provideFavoriteDao(db: AiChatDatabase): com.aichat.app.data.local.FavoriteDao = db.favoriteDao()

    @Provides
    fun provideAttachmentDao(db: AiChatDatabase): com.aichat.app.data.local.AttachmentDao = db.attachmentDao()

    @Provides
    fun provideFriendCapabilityDao(db: AiChatDatabase): com.aichat.app.data.local.FriendCapabilityDao = db.friendCapabilityDao()

    @Provides
    fun provideMessageCardDao(db: AiChatDatabase): com.aichat.app.data.local.MessageCardDao = db.messageCardDao()

    @Provides
    fun provideCardActionReceiptDao(db: AiChatDatabase): com.aichat.app.data.local.CardActionReceiptDao = db.cardActionReceiptDao()

    @Provides
    fun provideMoodEntryDao(db: AiChatDatabase): com.aichat.app.data.local.MoodEntryDao = db.moodEntryDao()

    @Provides
    fun provideImportantEventDao(db: AiChatDatabase): com.aichat.app.data.local.ImportantEventDao = db.importantEventDao()

    @Provides
    fun providePlanItemDao(db: AiChatDatabase): com.aichat.app.data.local.PlanItemDao = db.planItemDao()

    @Provides
    fun provideStudyDao(db: AiChatDatabase): com.aichat.app.data.local.StudyDao = db.studyDao()

    @Provides
    fun provideTodoDao(db: AiChatDatabase): com.aichat.app.data.local.TodoDao = db.todoDao()

    @Provides
    fun provideReminderDao(db: AiChatDatabase): com.aichat.app.data.local.ReminderDao = db.reminderDao()

    @Provides
    fun provideFriendModelDao(db: AiChatDatabase): com.aichat.app.data.local.FriendModelDao = db.friendModelDao()

    @Provides
    @Singleton
    fun provideRoleModelFileStore(store: com.aichat.app.data.rolemodel.RoleModelStore): com.aichat.app.data.rolemodel.RoleModelFileStore = store

    @Provides
    @Singleton
    fun provideReminderScheduler(
        scheduler: com.aichat.app.data.reminder.AndroidReminderScheduler,
    ): com.aichat.app.domain.role.ReminderScheduler = scheduler

    @Provides
    @Singleton
    fun provideOpenAiCompatApi(client: OpenAiCompatClient): OpenAiCompatApi = client

    @Provides
    @Singleton
    fun provideAnthropicApi(client: AnthropicClient): AnthropicApi = client

    @Provides
    @Singleton
    fun provideLlmGateway(gateway: DefaultLlmGateway): LlmGateway = gateway

    @Provides
    @Singleton
    fun provideAvatarFileChecker(store: com.aichat.app.data.avatar.AvatarStore): com.aichat.app.data.avatar.AvatarFileChecker = store

    @Provides
    @Singleton
    fun provideBackupMediaStore(store: com.aichat.app.data.repository.AppFilesBackupMediaStore): com.aichat.app.data.repository.BackupMediaStore = store

    @Provides
    @Singleton
    fun provideAttachmentFileChecker(store: com.aichat.app.data.attachment.AttachmentStore): com.aichat.app.data.attachment.AttachmentFileChecker = store

    @Provides
    @Singleton
    fun provideAttachmentFileStore(store: com.aichat.app.data.attachment.AttachmentStore): com.aichat.app.data.attachment.AttachmentFileStore = store

    @Provides
    @Singleton
    fun provideTtsProvider(provider: com.aichat.app.data.voice.SystemTtsProvider): com.aichat.app.domain.voice.TtsProvider = provider

    @Provides
    @Singleton
    fun provideSttProvider(provider: com.aichat.app.data.voice.SystemSttProvider): com.aichat.app.domain.voice.SttProvider = provider

    @Provides
    @Singleton
    fun provideFavoriteRepository(
        dao: com.aichat.app.data.local.FavoriteDao,
    ): com.aichat.app.data.repository.FavoriteRepository = com.aichat.app.data.repository.FavoriteRepository(dao)

    @Provides
    @Singleton
    fun provideSearchRepository(
        messageDao: MessageDao,
        threadDao: ThreadDao,
    ): com.aichat.app.data.repository.SearchRepository = com.aichat.app.data.repository.SearchRepository(messageDao, threadDao)

    @Provides
    fun provideGroupRepository(
        threadDao: ThreadDao,
        groupMemberDao: com.aichat.app.data.local.GroupMemberDao,
        friendDao: FriendDao,
        messageDao: MessageDao,
        tx: com.aichat.app.data.local.TransactionRunner,
        messageCardDao: com.aichat.app.data.local.MessageCardDao,
        cardActionReceiptDao: com.aichat.app.data.local.CardActionReceiptDao,
    ): com.aichat.app.data.repository.GroupRepository =
        com.aichat.app.data.repository.GroupRepository(
            threadDao, groupMemberDao, friendDao, messageDao, tx,
            messageCardDao = messageCardDao, cardActionReceiptDao = cardActionReceiptDao,
        )

    @Provides
    fun provideFriendRepository(
        friendDao: FriendDao,
        threadDao: ThreadDao,
        messageDao: MessageDao,
        memoryDao: MemoryDao,
        avatarStore: com.aichat.app.data.avatar.AvatarStore,
        groupMemberDao: com.aichat.app.data.local.GroupMemberDao,
        tx: com.aichat.app.data.local.TransactionRunner,
        settingsStore: com.aichat.app.data.datastore.SettingsStore,
        capabilityRepository: com.aichat.app.data.repository.RoleCapabilityRepository,
        capabilityDao: com.aichat.app.data.local.FriendCapabilityDao,
        messageCardDao: com.aichat.app.data.local.MessageCardDao,
        cardActionReceiptDao: com.aichat.app.data.local.CardActionReceiptDao,
        moodEntryDao: com.aichat.app.data.local.MoodEntryDao,
        importantEventDao: com.aichat.app.data.local.ImportantEventDao,
        studyDao: com.aichat.app.data.local.StudyDao,
        todoDao: com.aichat.app.data.local.TodoDao,
        reminderDao: com.aichat.app.data.local.ReminderDao,
        planItemDao: com.aichat.app.data.local.PlanItemDao,
        friendModelDao: com.aichat.app.data.local.FriendModelDao,
        roleModelStore: com.aichat.app.data.rolemodel.RoleModelFileStore,
    ): com.aichat.app.data.repository.FriendRepository =
        com.aichat.app.data.repository.FriendRepository(
            friendDao, threadDao, messageDao, memoryDao, avatarStore, groupMemberDao, tx, settingsStore,
            capabilityRepository, capabilityDao, messageCardDao, cardActionReceiptDao,
            moodEntryDao, importantEventDao, studyDao, todoDao, reminderDao, planItemDao = planItemDao,
            friendModelDao = friendModelDao, roleModelStore = roleModelStore,
        )

    @Provides
    fun provideBackupRepository(
        friendDao: FriendDao,
        threadDao: ThreadDao,
        messageDao: MessageDao,
        providerDao: ProviderDao,
        memoryDao: MemoryDao,
        groupMemberDao: com.aichat.app.data.local.GroupMemberDao,
        modelConfigDao: com.aichat.app.data.local.ModelConfigDao,
        favoriteDao: com.aichat.app.data.local.FavoriteDao,
        tx: com.aichat.app.data.local.TransactionRunner,
        settingsStore: com.aichat.app.data.datastore.SettingsStore,
        mediaStore: com.aichat.app.data.repository.BackupMediaStore,
        avatarChecker: com.aichat.app.data.avatar.AvatarFileChecker,
        attachmentDao: com.aichat.app.data.local.AttachmentDao,
        attachmentChecker: com.aichat.app.data.attachment.AttachmentFileChecker,
        capabilityDao: com.aichat.app.data.local.FriendCapabilityDao,
        cardDao: com.aichat.app.data.local.MessageCardDao,
        receiptDao: com.aichat.app.data.local.CardActionReceiptDao,
        moodEntryDao: com.aichat.app.data.local.MoodEntryDao,
        importantEventDao: com.aichat.app.data.local.ImportantEventDao,
        studyDao: com.aichat.app.data.local.StudyDao,
        todoDao: com.aichat.app.data.local.TodoDao,
        reminderDao: com.aichat.app.data.local.ReminderDao,
        planItemDao: com.aichat.app.data.local.PlanItemDao,
        friendModelDao: com.aichat.app.data.local.FriendModelDao,
        roleModelStore: com.aichat.app.data.rolemodel.RoleModelFileStore,
    ): com.aichat.app.data.repository.BackupRepository =
        com.aichat.app.data.repository.BackupRepository(
            friendDao, threadDao, messageDao, providerDao, memoryDao, groupMemberDao, modelConfigDao,
            favoriteDao, tx, settingsStore = settingsStore, mediaStore = mediaStore,
            avatarChecker = avatarChecker, attachmentDao = attachmentDao, attachmentChecker = attachmentChecker,
            capabilityDao = capabilityDao, cardDao = cardDao, receiptDao = receiptDao,
            moodEntryDao = moodEntryDao, importantEventDao = importantEventDao, studyDao = studyDao,
            todoDao = todoDao, reminderDao = reminderDao, planItemDao = planItemDao,
            friendModelDao = friendModelDao, roleModelStore = roleModelStore,
        )
}
