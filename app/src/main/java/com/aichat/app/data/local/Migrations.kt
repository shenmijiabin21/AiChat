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

    /**
     * 7（v0.3.0）：话题/归档/草稿/独立主题、消息版本与引用、收藏表、
     * 好友可视化人设字段、记忆作用域。
     * 现有私聊会话默认升级为 kind=PRIMARY；若同一好友存在多条私聊，
     * 最早创建者设为 PRIMARY（其 id 写入 parentThreadId），其余升级为独立 TOPIC，不删除历史。
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'PRIMARY'")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `parentThreadId` TEXT")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `archived` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `shareMemories` INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `draft` TEXT")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `backgroundRef` TEXT")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `accentColor` INTEGER")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE `threads` SET `updatedAt` = `lastMessageAt` WHERE `updatedAt` = 0")
            // 群聊统一归为 GROUP；非私聊/群聊保持默认。
            db.execSQL("UPDATE `threads` SET `kind` = 'GROUP' WHERE `type` = 'GROUP'")

            db.execSQL("ALTER TABLE `messages` ADD COLUMN `replyGroupId` TEXT")
            db.execSQL("ALTER TABLE `messages` ADD COLUMN `variantIndex` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `messages` ADD COLUMN `activeVersion` INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE `messages` ADD COLUMN `quoteMessageId` TEXT")
            // 既有消息：用户消息各自成组；AI 回复归到其前一条用户消息（若存在）。
            db.execSQL("UPDATE `messages` SET `replyGroupId` = `id` WHERE `senderType` = 'USER' AND `replyGroupId` IS NULL")
            db.execSQL(
                "UPDATE `messages` SET `replyGroupId` = (" +
                    "SELECT p.`id` FROM `messages` AS p WHERE p.`threadId` = `messages`.`threadId` " +
                    "AND p.`senderType` = 'USER' AND p.`createdAt` <= `messages`.`createdAt` " +
                    "ORDER BY p.`createdAt` DESC, p.rowid DESC LIMIT 1" +
                    ") WHERE `senderType` = 'FRIEND' AND `replyGroupId` IS NULL"
            )

            db.execSQL("ALTER TABLE `friends` ADD COLUMN `callUser` TEXT")
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `callSelf` TEXT")
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `speakingStyle` TEXT")
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `replyLength` TEXT")
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `backgroundStory` TEXT")

            db.execSQL("ALTER TABLE `memories` ADD COLUMN `scope` TEXT NOT NULL DEFAULT 'friend'")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `favorites` (`id` TEXT NOT NULL, `messageId` TEXT NOT NULL, " +
                    "`threadId` TEXT NOT NULL, `senderType` TEXT NOT NULL, `senderName` TEXT, `content` TEXT NOT NULL, " +
                    "`note` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_messageId` ON `favorites` (`messageId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_threadId` ON `favorites` (`threadId`)")

            // 同一好友如有多条 PRIVATE 会话：最早的作为 PRIMARY，其余升级为 TOPIC 并挂到 PRIMARY 下。
            db.execSQL(
                "UPDATE `threads` SET `kind` = 'TOPIC', `parentThreadId` = (" +
                    "SELECT first.`id` FROM `threads` AS first WHERE first.`friendId` = `threads`.`friendId` " +
                    "AND first.`type` = 'PRIVATE' ORDER BY first.`createdAt` ASC, first.rowid ASC LIMIT 1" +
                    ") WHERE `type` = 'PRIVATE' AND `friendId` IS NOT NULL AND `id` <> (" +
                    "SELECT first.`id` FROM `threads` AS first WHERE first.`friendId` = `threads`.`friendId` " +
                    "AND first.`type` = 'PRIVATE' ORDER BY first.`createdAt` ASC, first.rowid ASC LIMIT 1" +
                    ")"
            )
        }
    }

    /**
     * 8（v0.4.0）：图片消息附件表、好友角色专属声音、群聊本轮回复人数预算。
     * 使用 ADD COLUMN / CREATE TABLE 保留既有数据，不删除任何表。
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `attachments` (`id` TEXT NOT NULL, `messageId` TEXT NOT NULL, " +
                    "`mimeType` TEXT NOT NULL, `filePath` TEXT NOT NULL, `width` INTEGER NOT NULL, " +
                    "`height` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_messageId` ON `attachments` (`messageId`)")

            db.execSQL("ALTER TABLE `friends` ADD COLUMN `ttsLanguage` TEXT")
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `ttsVoice` TEXT")
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `ttsRate` REAL")
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `autoRead` INTEGER NOT NULL DEFAULT 0")

            db.execSQL("ALTER TABLE `threads` ADD COLUMN `maxReplyPerRound` INTEGER")
            db.execSQL("ALTER TABLE `threads` ADD COLUMN `includeHistoryImages` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * 9（v0.5.0）：角色能力配置（好友 + 能力联合主键）、消息互动卡片与动作幂等回执。
     * 只新增表，不改动既有好友/会话/消息数据；既有好友没有能力配置记录，
     * 代码层按旧版默认（聊天 + 长期记忆）处理，不为已有好友自动开启新能力。
     */
    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `friend_capabilities` (`friendId` TEXT NOT NULL, `capabilityId` TEXT NOT NULL, " +
                    "`enabled` INTEGER NOT NULL, `configVersion` INTEGER NOT NULL, `configJson` TEXT, `updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`friendId`, `capabilityId`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_friend_capabilities_friendId` ON `friend_capabilities` (`friendId`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `message_cards` (`cardId` TEXT NOT NULL, `messageId` TEXT NOT NULL, " +
                    "`threadId` TEXT NOT NULL, `ownerFriendId` TEXT, `type` TEXT NOT NULL, `schemaVersion` INTEGER NOT NULL, " +
                    "`payloadJson` TEXT NOT NULL, `state` TEXT NOT NULL, `resultJson` TEXT, `businessRef` TEXT, " +
                    "`sourceActionId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`cardId`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_message_cards_messageId` ON `message_cards` (`messageId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_message_cards_threadId` ON `message_cards` (`threadId`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `card_action_receipts` (`actionId` TEXT NOT NULL, `cardId` TEXT NOT NULL, " +
                    "`actionType` TEXT NOT NULL, `status` TEXT NOT NULL, `businessRef` TEXT, `createdAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`actionId`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_action_receipts_cardId` ON `card_action_receipts` (`cardId`)")

            // 好友记录角色模板来源（仅显示用途，不约束能力）；既有好友为 NULL。
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `templateId` TEXT")
        }
    }

    /**
     * 10（v0.6.0 / P4）：角色专属业务数据表（心情日记、重要事件、学习主题/尝试、待办、提醒）。
     * 只新增表，不改动既有好友/会话/消息/能力/卡片数据；能力关闭或升级不自动创建任何业务记录。
     */
    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `mood_entries` (`id` TEXT NOT NULL, `ownerFriendId` TEXT NOT NULL, " +
                    "`mood` TEXT NOT NULL, `note` TEXT, `entryDate` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `sourceMessageId` TEXT, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_mood_entries_ownerFriendId` ON `mood_entries` (`ownerFriendId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_mood_entries_entryDate` ON `mood_entries` (`entryDate`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `important_events` (`id` TEXT NOT NULL, `ownerFriendId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, `detail` TEXT NOT NULL, `shareable` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `sourceMessageId` TEXT, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_important_events_ownerFriendId` ON `important_events` (`ownerFriendId`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `study_topics` (`id` TEXT NOT NULL, `ownerFriendId` TEXT NOT NULL, " +
                    "`subject` TEXT NOT NULL, `title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_study_topics_ownerFriendId` ON `study_topics` (`ownerFriendId`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `study_attempts` (`id` TEXT NOT NULL, `ownerFriendId` TEXT NOT NULL, " +
                    "`topicId` TEXT, `topicTitle` TEXT NOT NULL, `questionType` TEXT NOT NULL, `question` TEXT NOT NULL, " +
                    "`userAnswer` TEXT NOT NULL, `correct` INTEGER, `correctAnswer` TEXT NOT NULL, `explanation` TEXT NOT NULL, " +
                    "`evaluationSource` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `sourceMessageId` TEXT, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_study_attempts_ownerFriendId` ON `study_attempts` (`ownerFriendId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_study_attempts_topicId` ON `study_attempts` (`topicId`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `todo_items` (`id` TEXT NOT NULL, `ownerFriendId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, `notes` TEXT NOT NULL, `status` TEXT NOT NULL, `priority` INTEGER NOT NULL, " +
                    "`dueAt` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `completedAt` INTEGER, " +
                    "`sourceMessageId` TEXT, `reminderId` TEXT, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_todo_items_ownerFriendId` ON `todo_items` (`ownerFriendId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_todo_items_status` ON `todo_items` (`status`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `reminders` (`id` TEXT NOT NULL, `ownerFriendId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, `note` TEXT NOT NULL, `remindAt` INTEGER NOT NULL, `timeZone` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, `scheduleState` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `firedAt` INTEGER, `sourceMessageId` TEXT, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_ownerFriendId` ON `reminders` (`ownerFriendId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_status` ON `reminders` (`status`)")
        }
    }

    /**
     * 11（v0.7.0 / P5）：好友扩展角色资料（RoleProfile JSON）。
     * 只新增可空列，不删除/重建既有表，旧好友 profileJson 为 NULL 时沿用旧人设字段。
     */
    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `friends` ADD COLUMN `profileJson` TEXT")
        }
    }

    /**
     * 12（v0.8.0 / P6）：重要事件补充发生时间、结果、跟进状态与追问时间；新增规划方案表。
     * 旧事件保持 pending 跟进状态、occurredAt 为空；只新增列/表，不重建不删除。
     */
    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `important_events` ADD COLUMN `occurredAt` INTEGER")
            db.execSQL("ALTER TABLE `important_events` ADD COLUMN `outcome` TEXT")
            db.execSQL("ALTER TABLE `important_events` ADD COLUMN `followUp` TEXT NOT NULL DEFAULT 'pending'")
            db.execSQL("ALTER TABLE `important_events` ADD COLUMN `askedAt` INTEGER")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_important_events_followUp` ON `important_events` (`followUp`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `plan_items` (`id` TEXT NOT NULL, `ownerFriendId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, `constraints` TEXT NOT NULL, `content` TEXT NOT NULL, `state` TEXT NOT NULL, " +
                    "`version` INTEGER NOT NULL, `changeNote` TEXT, `history` TEXT, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `sourceMessageId` TEXT, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_ownerFriendId` ON `plan_items` (`ownerFriendId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_state` ON `plan_items` (`state`)")
        }
    }

    /**
     * 13（v0.9.0 / P7）：3D 角色模型与好友绑定表。
     * 只新增表，不改动既有好友/会话/消息；没有记录的好友继续使用内置默认人物。
     */
    val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `friend_models` (`friendId` TEXT NOT NULL, `modelRef` TEXT, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`friendId`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_friend_models_modelRef` ON `friend_models` (`modelRef`)")
        }
    }

    /**
     * 14（v0.9.2）：好友 3D 形象增加内置人物单品穿搭键。
     * 只新增可空列；旧记录 outfit 为 null，按默认穿搭显示。
     */
    val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `friend_models` ADD COLUMN `outfit` TEXT")
        }
    }

    val all: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
}
