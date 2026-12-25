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

    /**
     * 6：消息请求/更新时间、会话摘要模型、记忆重要度与使用记录、
     * 渠道自定义明文授权、模型能力配置表。
     * 使用 ADD COLUMN 默认值保留既有数据，不做破坏性重建。
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `messages` ADD COLUMN `requestId` TEXT")
            db.execSQL("ALTER TABLE `messages` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE `messages` SET `updatedAt` = `createdAt` WHERE `updatedAt` = 0")

            db.execSQL("ALTER TABLE `threads` ADD COLUMN `summaryProviderId` TEXT")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `summaryModel` TEXT")

            db.execSQL("ALTER TABLE `memories` ADD COLUMN `importance` INTEGER NOT NULL DEFAULT 3")
            db.execSQL("ALTER TABLE `memories` ADD COLUMN `lastUsedAt` INTEGER")
            db.execSQL("ALTER TABLE `memories` ADD COLUMN `useCount` INTEGER NOT NULL DEFAULT 0")

            db.execSQL("ALTER TABLE `providers` ADD COLUMN `allowCleartext` INTEGER NOT NULL DEFAULT 0")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `model_configs` (`providerId` TEXT NOT NULL, `modelId` TEXT NOT NULL, " +
                    "`contextWindow` INTEGER, `maxOutputTokens` INTEGER, `supportsVision` INTEGER, " +
                    "`supportsReasoning` INTEGER, `supportsTools` INTEGER, `supportsStreaming` INTEGER, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`providerId`, `modelId`))"
            )
        }
    }

    val all: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
}
