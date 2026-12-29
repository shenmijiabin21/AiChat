package com.aichat.app.data.rolemodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RoleModelValidatorTest {

    @Test
    fun `recognizes valid vrm refs and rejects traversal`() {
        assertTrue(RoleModelRefs.isRef("role_models/abc.vrm"))
        assertEquals("abc.vrm", RoleModelRefs.fileName("role_models/abc.vrm"))
        assertFalse(RoleModelRefs.isRef("role_models/../secret.vrm"))
        assertFalse(RoleModelRefs.isRef("role_models/sub/abc.vrm"))
        assertFalse(RoleModelRefs.isRef("role_models/abc.txt"))
        assertFalse(RoleModelRefs.isRef("avatars/abc.vrm"))
        assertFalse(RoleModelRefs.isRef("role_models/"))
        assertFalse(RoleModelRefs.isRef(null))
    }

    @Test
    fun `accepts minimal self contained vrm1 glb`() {
        val check = RoleModelValidator.validate(glb(vrmJson(bufferUri = null, imageUri = null)))
        assertEquals(RoleModelCheck.Valid, check)
    }

    @Test
    fun `accepts legacy vrm0 extension with embedded image`() {
        val json = """
            {"asset":{"version":"2.0"},"extensions":{"VRM":{"specVersion":"0.0"}},
             "buffers":[{"byteLength":8}],
             "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":8}],
             "images":[{"bufferView":0,"mimeType":"image/png"}]}
        """.trimIndent()
        assertEquals(RoleModelCheck.Valid, RoleModelValidator.validate(glb(json)))
    }

    @Test
    fun `rejects non glb and truncated files`() {
        assertTrue(RoleModelValidator.validate(ByteArray(0)) is RoleModelCheck.Invalid)
        assertTrue(RoleModelValidator.validate("not a glb at all".toByteArray()) is RoleModelCheck.Invalid)
        assertTrue(RoleModelValidator.validate(glb(vrmJson(null)).copyOf(12)) is RoleModelCheck.Invalid)
    }

    @Test
    fun `rejects oversized file`() {
        val data = byteArrayOf(1, 2, 3)
        // 只验证长度上限判断，不实际分配 32 MiB+ 的有效 glb。
        val huge = ByteArray(RoleModelValidator.MAX_BYTES + 1)
        val result = RoleModelValidator.validate(huge)
        assertTrue(result is RoleModelCheck.Invalid)
        assertTrue((result as RoleModelCheck.Invalid).reason.contains("32 MiB"))
        assertTrue(data.isNotEmpty())
    }

    @Test
    fun `rejects missing vrm extension`() {
        val json = """{"asset":{"version":"2.0"},"buffers":[{"byteLength":8}]}"""
        val result = RoleModelValidator.validate(glb(json))
        assertTrue(result is RoleModelCheck.Invalid)
    }

    @Test
    fun `rejects external buffer and image resources`() {
        assertTrue(RoleModelValidator.validate(glb(vrmJson(bufferUri = "https://example.com/a.bin"))) is RoleModelCheck.Invalid)
        assertTrue(RoleModelValidator.validate(glb(vrmJson(imageUri = "https://example.com/a.png"))) is RoleModelCheck.Invalid)
    }

    @Test
    fun `rejects multiple buffers or missing bufferView`() {
        val json = """
            {"asset":{"version":"2.0"},"extensions":{"VRMC_vrm":{}},
             "buffers":[{"byteLength":8},{"byteLength":8}]}
        """.trimIndent()
        assertTrue(RoleModelValidator.validate(glb(json)) is RoleModelCheck.Invalid)

        val noView = """
            {"asset":{"version":"2.0"},"extensions":{"VRMC_vrm":{}},
             "buffers":[{"byteLength":8}],"images":[{"mimeType":"image/png"}]}
        """.trimIndent()
        assertTrue(RoleModelValidator.validate(glb(noView)) is RoleModelCheck.Invalid)
    }

    private fun vrmJson(bufferUri: String? = null, imageUri: String? = null): String {
        val buffer = if (bufferUri == null) """{"byteLength":8}""" else """{"byteLength":8,"uri":"$bufferUri"}"""
        val image = if (imageUri == null) {
            """{"bufferView":0,"mimeType":"image/png"}"""
        } else {
            """{"uri":"$imageUri"}"""
        }
        return """
            {"asset":{"version":"2.0"},"extensions":{"VRMC_vrm":{"specVersion":"1.0"}},
             "buffers":[$buffer],
             "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":8}],
             "images":[$image],
             "accessors":[{"count":4}]}
        """.trimIndent()
    }

    /** 按 GLB 2 头部拼接 JSON 块与空 BIN 块（byteLength 与文件长度一致）。 */
    private fun glb(json: String): ByteArray {
        val jsonBytes = json.toByteArray(Charsets.UTF_8)
        val padded = ByteArray((jsonBytes.size + 3) / 4 * 4) { i -> if (i < jsonBytes.size) jsonBytes[i] else ' '.code.toByte() }
        val binLength = 8
        val total = 12 + 8 + padded.size + 8 + binLength
        val out = ByteArrayOutputStream()
        out.write(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67).putInt(2).putInt(total).array())
        out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(padded.size).putInt(0x4E4F534A).array())
        out.write(padded)
        out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(binLength).putInt(0x004E4942).array())
        out.write(ByteArray(binLength))
        return out.toByteArray()
    }
}
