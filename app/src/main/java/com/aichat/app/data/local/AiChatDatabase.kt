package com.aichat.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ProviderEntity::class,
        FriendEntity::class,
        ThreadEntity::class,
        MessageEntity::class,
        MemoryEntity::class,
        GroupMemberEntity::class,
        ModelConfigEntity::class,
        FavoriteEntity::class,
        AttachmentEntity::class,
        FriendCapabilityEntity::class,
        MessageCardEntity::class,
        CardActionReceiptEntity::class,
        MoodEntryEntity::class,
        ImportantEventEntity::class,
        PlanItemEntity::class,
        StudyTopicEntity::class,
        StudyAttemptEntity::class,
        TodoItemEntity::class,
        ReminderEntity::class,
        FriendModelEntity::class,
    ],
    version = 13,
    exportSchema = true,
)
@TypeConverters(Converter::class)
abstract class AiChatDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun friendDao(): FriendDao
    abstract fun threadDao(): ThreadDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun groupMemberDao(): GroupMemberDao
    abstract fun modelConfigDao(): ModelConfigDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun friendCapabilityDao(): FriendCapabilityDao
    abstract fun messageCardDao(): MessageCardDao
    abstract fun cardActionReceiptDao(): CardActionReceiptDao
    abstract fun moodEntryDao(): MoodEntryDao
    abstract fun importantEventDao(): ImportantEventDao
    abstract fun planItemDao(): PlanItemDao
    abstract fun studyDao(): StudyDao
    abstract fun todoDao(): TodoDao
    abstract fun reminderDao(): ReminderDao
    abstract fun friendModelDao(): FriendModelDao
}
