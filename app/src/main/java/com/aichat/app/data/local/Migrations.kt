package com.aichat.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 数据库升级迁移。
 * - 1→2：新增好友 / 会话 / 消息表；
 * - 2→3：新增记忆表；
 * - 3→4：会话表新增 summary 压缩游标列。
 */
object Migrations {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `friends` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `avatar` TEXT NOT NULL, " +
                    "`signature` TEXT NOT NULL, `status` TEXT NOT NULL, `systemPrompt` TEXT NOT NULL, `greeting` TEXT NOT NULL, " +
                    "`temperature` REAL, `topP` REAL, `maxTokens` INTEGER, `providerId` TEXT, `model` TEXT, " +
                    "`isBuiltin` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `threads` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `friendId` TEXT, " +
                    "`title` TEXT, `lastMessagePreview` TEXT, `lastMessageAt` INTEGER NOT NULL, `pinned` INTEGER NOT NULL, " +
                    "`muted` INTEGER NOT NULL, `unreadCount` INTEGER NOT NULL, `summary` TEXT, `createdAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_threads_friendId` ON `threads` (`friendId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `messages` (`id` TEXT NOT NULL, `threadId` TEXT NOT NULL, `senderType` TEXT NOT NULL, " +
                    "`senderFriendId` TEXT, `contentType` TEXT NOT NULL, `content` TEXT NOT NULL, `attachmentsJson` TEXT, " +
                    "`reasoningContent` TEXT, `status` TEXT NOT NULL, `model` TEXT, `errorMessage` TEXT, " +
                    "`promptTokens` INTEGER, `completionTokens` INTEGER, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_threadId` ON `messages` (`threadId`)")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `memories` (`id` TEXT NOT NULL, `friendId` TEXT NOT NULL, `content` TEXT NOT NULL, " +
                    "`source` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_friendId` ON `memories` (`friendId`)")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `compressedUpToMessageId` TEXT")
        }
    }

    /** 5：新增群成员表（群聊）。 */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `group_members` (`threadId` TEXT NOT NULL, `friendId` TEXT NOT NULL, " +
                    "`sortOrder` INTEGER NOT NULL, PRIMARY KEY(`threadId`, `friendId`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_members_friendId` ON `group_members` (`friendId`)")
        }
    }

    val all: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}
