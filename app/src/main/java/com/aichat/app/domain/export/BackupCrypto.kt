package com.aichat.app.domain.export

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 可选密码加密备份（P1-05）：
 * - 用 PBKDF2-HMAC-SHA256 从密码派生 256-bit 密钥（随机 salt，迭代次数可调）；
 * - AES-GCM 加密备份数据，输出自描述容器 `AICHAT-ENC1` + base64 文本；
 * - 密码从不保存到磁盘；解密失败（密码错/数据损坏）返回明确错误。
 */
object BackupCrypto {
    const val PREFIX = "AICHAT-ENC1:"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    sealed interface Result {
        data class Success(val bytes: ByteArray) : Result
        data class Failure(val message: String) : Result
    }

    fun encrypt(plain: ByteArray, password: String): String {
        require(password.isNotEmpty()) { "密码不能为空" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt, ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plain)
        val payload = intToBytes(ITERATIONS) + salt + iv + ciphertext
        return PREFIX + Base64.getEncoder().encodeToString(payload)
    }

    fun isEncrypted(text: String): Boolean = text.startsWith(PREFIX)

    fun decrypt(container: String, password: String): Result {
        if (!isEncrypted(container)) return Result.Failure("不是加密备份格式")
        val payload = try {
            Base64.getDecoder().decode(container.removePrefix(PREFIX))
        } catch (e: Exception) {
            return Result.Failure("加密备份内容损坏")
        }
        val header = 4 + SALT_BYTES + IV_BYTES
        if (payload.size < header + 16) return Result.Failure("加密备份内容损坏")
        val iterations = bytesToInt(payload, 0)
        if (iterations !in 1..5_000_000) return Result.Failure("加密备份参数无效")
        val salt = payload.copyOfRange(4, 4 + SALT_BYTES)
        val iv = payload.copyOfRange(4 + SALT_BYTES, header)
        val ciphertext = payload.copyOfRange(header, payload.size)
        return try {
            val key = deriveKey(password, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            Result.Success(cipher.doFinal(ciphertext))
        } catch (e: Exception) {
            Result.Failure("密码错误或数据损坏，无法解密")
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun intToBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte(),
    )

    private fun bytesToInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
