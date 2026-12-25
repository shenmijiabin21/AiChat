package com.aichat.app.data.local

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
}
