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
    ],
    version = 5,
    exportSchema = false,
)
@TypeConverters(Converter::class)
abstract class AiChatDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun friendDao(): FriendDao
    abstract fun threadDao(): ThreadDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun groupMemberDao(): GroupMemberDao
}
