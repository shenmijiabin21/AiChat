package com.aichat.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 迁移与 schema 一致性检查（不依赖 Android 数据库）：
 * - 6→7 迁移必须为 v7 schema 中「v6 已有的表新增的列」提供对应的 ALTER 语句；
 * - 新表（favorites）由迁移 CREATE；列必需在迁移中出现。
 */
class MigrationSchemaTest {

    private fun schema(version: Int): String {
        val candidates = listOf(
            File("schemas/com.aichat.app.data.local.AiChatDatabase/$version.json"),
            File("app/schemas/com.aichat.app.data.local.AiChatDatabase/$version.json"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("schema $version.json not found; run :app:kspDebugKotlin first")
    }

    private fun migrationsSource(): String {
        val candidates = listOf(
            File("src/main/java/com/aichat/app/data/local/Migrations.kt"),
            File("app/src/main/java/com/aichat/app/data/local/Migrations.kt"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("Migrations.kt not found")
    }

    private data class TableSchema(val table: String, val columns: Set<String>)

    /** 从 Room schema JSON 中按表提取列名。 */
    private fun tables(json: String): Map<String, TableSchema> {
        val result = HashMap<String, TableSchema>()
        val tableRegex = Regex("\"tableName\":\\s*\"(\\w+)\"[\\s\\S]*?\"createSql\"")
        val blocks = json.split("\"tableName\":")
        blocks.drop(1).forEach { block ->
            val table = Regex("^\\s*\"(\\w+)\"").find(block)?.groupValues?.get(1) ?: return@forEach
            val columns = Regex("\"columnName\":\\s*\"(\\w+)\"").findAll(block).map { it.groupValues[1] }.toSet()
            result[table] = TableSchema(table, columns)
        }
        return result
    }

    @Test
    fun `migration 6 to 7 alters every new column of existing tables`() {
        val v6Tables = tables(schema(6))
        val v7Tables = tables(schema(7))
        val migration = migrationsSource().substringAfter("MIGRATION_6_7").substringBefore("val all")

        var checked = 0
        v7Tables.forEach { (table, v7) ->
            val v6 = v6Tables[table] ?: return@forEach // 新表单独检查
            val added = v7.columns - v6.columns
            added.forEach { column ->
                checked++
                assertTrue(
                    "v7 new column `$table.$column` missing ALTER in MIGRATION_6_7",
                    migration.contains("ALTER TABLE `$table` ADD COLUMN `$column`"),
                )
            }
        }
        assertTrue("v7 should add columns to existing tables", checked > 0)
        // 已知新增列必须齐全（防止正则漏检）。
        listOf("kind", "parentThreadId", "archived", "draft", "backgroundRef", "accentColor", "replyGroupId", "variantIndex", "activeVersion", "quoteMessageId", "callUser", "scope").forEach { col ->
            assertTrue("expected new v7 column $col", migration.contains("`$col`"))
        }
    }

    @Test
    fun `migration 6 to 7 creates the favorites table`() {
        val v7Tables = tables(schema(7))
        assertTrue("v7 should define favorites table", v7Tables.containsKey("favorites"))
        val migration = migrationsSource().substringAfter("MIGRATION_6_7").substringBefore("val all")
        assertTrue(migration.contains("CREATE TABLE IF NOT EXISTS `favorites`"))
        v7Tables.getValue("favorites").columns.forEach { col ->
            assertTrue("favorites migration missing column `$col`", migration.contains("`$col`"))
        }
    }

    @Test
    fun `migration does not drop existing tables`() {
        val migration = migrationsSource().substringAfter("MIGRATION_6_7").substringBefore("val all")
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
    }

    @Test
    fun `migration 7 to 8 alters every new column of existing tables`() {
        val v7Tables = tables(schema(7))
        val v8Tables = tables(schema(8))
        val migration = migrationsSource().substringAfter("MIGRATION_7_8").substringBefore("val all")

        var checked = 0
        v8Tables.forEach { (table, v8) ->
            val v7 = v7Tables[table] ?: return@forEach // 新表单独检查
            val added = v8.columns - v7.columns
            added.forEach { column ->
                checked++
                assertTrue(
                    "v8 new column `$table.$column` missing ALTER in MIGRATION_7_8",
                    migration.contains("ALTER TABLE `$table` ADD COLUMN `$column`"),
                )
            }
        }
        assertTrue("v8 should add columns to existing tables", checked > 0)
        listOf("ttsLanguage", "ttsVoice", "ttsRate", "autoRead", "maxReplyPerRound", "includeHistoryImages").forEach { col ->
            assertTrue("expected new v8 column $col", migration.contains("`$col`"))
        }
    }

    @Test
    fun `migration 7 to 8 creates the attachments table`() {
        val v8Tables = tables(schema(8))
        assertTrue("v8 should define attachments table", v8Tables.containsKey("attachments"))
        val migration = migrationsSource().substringAfter("MIGRATION_7_8").substringBefore("val all")
        assertTrue(migration.contains("CREATE TABLE IF NOT EXISTS `attachments`"))
        v8Tables.getValue("attachments").columns.forEach { col ->
            assertTrue("attachments migration missing column `$col`", migration.contains("`$col`"))
        }
        assertTrue("attachments index required", migration.contains("index_attachments_messageId"))
    }

    @Test
    fun `migration 7 to 8 does not drop tables or delete data`() {
        val migration = migrationsSource().substringAfter("MIGRATION_7_8").substringBefore("val all")
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
    }

    @Test
    fun `migration 8 to 9 alters every new column of existing tables`() {
        val v8Tables = tables(schema(8))
        val v9Tables = tables(schema(9))
        val migration = migrationsSource().substringAfter("MIGRATION_8_9").substringBefore("val all")

        var checked = 0
        v9Tables.forEach { (table, v9) ->
            val v8 = v8Tables[table] ?: return@forEach // 新表单独检查
            val added = v9.columns - v8.columns
            added.forEach { column ->
                checked++
                assertTrue(
                    "v9 new column `$table.$column` missing ALTER in MIGRATION_8_9",
                    migration.contains("ALTER TABLE `$table` ADD COLUMN `$column`"),
                )
            }
        }
        assertTrue("v9 should add columns to existing tables", checked > 0)
        assertTrue("expected new v9 column templateId", migration.contains("`templateId`"))
    }

    @Test
    fun `migration 8 to 9 creates capability and card tables`() {
        val v9Tables = tables(schema(9))
        listOf("friend_capabilities", "message_cards", "card_action_receipts").forEach { table ->
            assertTrue("v9 should define $table table", v9Tables.containsKey(table))
        }
        val migration = migrationsSource().substringAfter("MIGRATION_8_9").substringBefore("val all")
        listOf("friend_capabilities", "message_cards", "card_action_receipts").forEach { table ->
            assertTrue("CREATE TABLE IF NOT EXISTS `$table` missing", migration.contains("CREATE TABLE IF NOT EXISTS `$table`"))
            v9Tables.getValue(table).columns.forEach { col ->
                assertTrue("$table migration missing column `$col`", migration.contains("`$col`"))
            }
        }
        listOf(
            "index_friend_capabilities_friendId",
            "index_message_cards_messageId",
            "index_message_cards_threadId",
            "index_card_action_receipts_cardId",
        ).forEach { index ->
            assertTrue("missing index $index", migration.contains(index))
        }
    }

    @Test
    fun `migration 8 to 9 does not drop tables or delete data`() {
        val migration = migrationsSource().substringAfter("MIGRATION_8_9").substringBefore("val all")
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
    }

    @Test
    fun `migration 9 to 10 creates role data tables with all columns`() {
        val v10Tables = tables(schema(10))
        val roleTables = listOf("mood_entries", "important_events", "study_topics", "study_attempts", "todo_items", "reminders")
        val migration = migrationsSource().substringAfter("MIGRATION_9_10").substringBefore("val all")
        roleTables.forEach { table ->
            assertTrue("v10 should define $table table", v10Tables.containsKey(table))
            assertTrue("CREATE TABLE IF NOT EXISTS `$table` missing", migration.contains("CREATE TABLE IF NOT EXISTS `$table`"))
            v10Tables.getValue(table).columns.forEach { col ->
                assertTrue("$table migration missing column `$col`", migration.contains("`$col`"))
            }
        }
        listOf(
            "index_mood_entries_ownerFriendId", "index_mood_entries_entryDate",
            "index_important_events_ownerFriendId",
            "index_study_topics_ownerFriendId", "index_study_attempts_ownerFriendId", "index_study_attempts_topicId",
            "index_todo_items_ownerFriendId", "index_todo_items_status",
            "index_reminders_ownerFriendId", "index_reminders_status",
        ).forEach { index ->
            assertTrue("missing index $index", migration.contains(index))
        }
    }

    @Test
    fun `migration 9 to 10 does not drop tables or delete data`() {
        val migration = migrationsSource().substringAfter("MIGRATION_9_10").substringBefore("MIGRATION_10_11")
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
        assertFalse(migration.contains("ALTER TABLE", ignoreCase = true))
    }

    @Test
    fun `migration 10 to 11 adds profileJson column only`() {
        val v10Tables = tables(schema(10))
        val v11Tables = tables(schema(11))
        val migration = migrationsSource().substringAfter("MIGRATION_10_11").substringBefore("val all")

        var checked = 0
        v11Tables.forEach { (table, v11) ->
            val v10 = v10Tables[table] ?: run {
                // 不允许 v11 突然新增未说明的表
                throw AssertionError("unexpected new table $table in v11")
            }
            val added = v11.columns - v10.columns
            added.forEach { column ->
                checked++
                assertTrue(
                    "v11 new column `$table.$column` missing ALTER in MIGRATION_10_11",
                    migration.contains("ALTER TABLE `$table` ADD COLUMN `$column`"),
                )
            }
        }
        assertEquals(1, checked)
        assertTrue(migration.contains("ALTER TABLE `friends` ADD COLUMN `profileJson` TEXT"))
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
    }

    @Test
    fun `migration 10 to 11 is registered in all`() {
        val source = migrationsSource()
        assertTrue(source.substringAfter("val all").contains("MIGRATION_10_11"))
    }

    @Test
    fun `migration 11 to 12 adds event columns and plan table`() {
        val v11Tables = tables(schema(11))
        val v12Tables = tables(schema(12))
        val migration = migrationsSource().substringAfter("MIGRATION_11_12").substringBefore("val all")

        // 既有表只新增事件列。
        v12Tables.forEach { (table, v12) ->
            val v11 = v11Tables[table] ?: return@forEach
            val added = v12.columns - v11.columns
            added.forEach { column ->
                assertTrue(
                    "v12 new column `$table.$column` missing ALTER in MIGRATION_11_12",
                    migration.contains("ALTER TABLE `$table` ADD COLUMN `$column`"),
                )
            }
        }
        listOf("occurredAt", "outcome", "followUp", "askedAt").forEach { col ->
            assertTrue("expected new v12 event column $col", migration.contains("`$col`"))
        }
        // 新增规划方案表与索引。
        assertTrue("v12 should define plan_items table", v12Tables.containsKey("plan_items"))
        assertTrue(migration.contains("CREATE TABLE IF NOT EXISTS `plan_items`"))
        v12Tables.getValue("plan_items").columns.forEach { col ->
            assertTrue("plan_items migration missing column `$col`", migration.contains("`$col`"))
        }
        listOf("index_plan_items_ownerFriendId", "index_plan_items_state", "index_important_events_followUp").forEach { index ->
            assertTrue("missing index $index", migration.contains(index))
        }
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
    }

    @Test
    fun `migration 11 to 12 is registered in all`() {
        val source = migrationsSource()
        assertTrue(source.substringAfter("val all").contains("MIGRATION_11_12"))
    }

    @Test
    fun `migration 12 to 13 creates friend models table only`() {
        val v12Tables = tables(schema(12))
        val v13Tables = tables(schema(13))
        val migration = migrationsSource().substringAfter("MIGRATION_12_13").substringBefore("MIGRATION_13_14")

        val newTables = v13Tables.keys - v12Tables.keys
        assertEquals(setOf("friend_models"), newTables)
        val table = v13Tables.getValue("friend_models")
        table.columns.forEach { col ->
            assertTrue("friend_models migration missing column `$col`", migration.contains("`$col`"))
        }
        assertTrue(migration.contains("CREATE TABLE IF NOT EXISTS `friend_models`"))
        assertTrue(migration.contains("index_friend_models_modelRef"))
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
        assertFalse(migration.contains("ALTER TABLE", ignoreCase = true))
    }

    @Test
    fun `migration 12 to 13 is registered in all`() {
        val source = migrationsSource()
        assertTrue(source.substringAfter("val all").contains("MIGRATION_12_13"))
    }

    @Test
    fun `migration 13 to 14 adds outfit column to friend models only`() {
        val v13Tables = tables(schema(13))
        val v14Tables = tables(schema(14))
        val migration = migrationsSource().substringAfter("MIGRATION_13_14").substringBefore("val all")

        assertEquals(v13Tables.keys, v14Tables.keys)
        val added = v14Tables.getValue("friend_models").columns - v13Tables.getValue("friend_models").columns
        assertEquals(setOf("outfit"), added)
        assertTrue(migration.contains("ALTER TABLE `friend_models` ADD COLUMN `outfit` TEXT"))
        assertFalse(migration.contains("DROP TABLE", ignoreCase = true))
        assertFalse(migration.contains("DELETE FROM", ignoreCase = true))
    }

    @Test
    fun `migration 13 to 14 is registered in all`() {
        val source = migrationsSource()
        assertTrue(source.substringAfter("val all").contains("MIGRATION_13_14"))
    }
}
