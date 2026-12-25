package com.aichat.app.domain.export

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {

    @Test
    fun `encrypt then decrypt with same password restores bytes`() {
        val plain = "备份内容 zip bytes 12345".toByteArray()
        val encrypted = BackupCrypto.encrypt(plain, "my-secret")
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertFalse(encrypted.contains("备份内容"))
        val result = BackupCrypto.decrypt(encrypted, "my-secret")
        assertTrue(result is BackupCrypto.Result.Success)
        assertArrayEquals(plain, (result as BackupCrypto.Result.Success).bytes)
    }

    @Test
    fun `wrong password fails with clear message`() {
        val encrypted = BackupCrypto.encrypt(byteArrayOf(1, 2, 3), "correct-horse")
        val result = BackupCrypto.decrypt(encrypted, "wrong")
        assertTrue(result is BackupCrypto.Result.Failure)
        assertTrue((result as BackupCrypto.Result.Failure).message.contains("密码错误"))
    }

    @Test
    fun `empty password rejected on encrypt`() {
        var threw = false
        try {
            BackupCrypto.encrypt(byteArrayOf(1), "")
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `tampered container is rejected`() {
        val encrypted = BackupCrypto.encrypt("hello".toByteArray(), "pass123")
        val tampered = BackupCrypto.PREFIX + "AQIDBA=="
        assertTrue(BackupCrypto.decrypt(tampered, "pass123") is BackupCrypto.Result.Failure)
        // 最后一个字符破坏后应无法通过 GCM 校验。
        val broken = encrypted.dropLast(2) + "AA"
        assertTrue(BackupCrypto.decrypt(broken, "pass123") is BackupCrypto.Result.Failure)
    }

    @Test
    fun `non encrypted text is reported`() {
        val result = BackupCrypto.decrypt("plain text", "x")
        assertTrue(result is BackupCrypto.Result.Failure)
    }
}
