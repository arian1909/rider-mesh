package id.touring.ridermesh.relay

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Zero-hosting end-to-end encryption for KONVOX Serverless Relay (AES-256-GCM + obfuscated MQTT topic).
 * Byte-identical between Kotlin (Android) and CryptoKit (iOS).
 */
object RelayCryptoBox {
    const val ENVELOPE_VERSION: Byte = 0xA2.toByte()
    const val IV_BYTES = 12
    const val TAG_BITS = 128
    private const val MIN_ENVELOPE_BYTES = 1 + IV_BYTES + 16

    private val random = SecureRandom()

    fun deriveKey(convoyId: String, pinVerifier: String): ByteArray {
        val raw = "RM2-AES256-KEY|${convoyId.trim().uppercase()}|${pinVerifier.trim().lowercase()}"
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    }

    fun deriveRoomHex(convoyId: String, pinVerifier: String): String {
        val raw = "RM2-TOPIC|${convoyId.trim().uppercase()}|${pinVerifier.trim().lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun deriveTopic(convoyId: String, pinVerifier: String): String {
        return "ridermesh/v2/${deriveRoomHex(convoyId, pinVerifier)}"
    }

    fun encrypt(plaintext: ByteArray, key32: ByteArray, fixedIv12: ByteArray? = null): ByteArray {
        require(key32.size == 32) { "Key must be 32 bytes" }
        val iv = fixedIv12 ?: ByteArray(IV_BYTES).also { random.nextBytes(it) }
        require(iv.size == IV_BYTES) { "IV must be 12 bytes" }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(TAG_BITS, iv))
        val cipherAndTag = cipher.doFinal(plaintext)

        val out = ByteArray(1 + IV_BYTES + cipherAndTag.size)
        out[0] = ENVELOPE_VERSION
        System.arraycopy(iv, 0, out, 1, IV_BYTES)
        System.arraycopy(cipherAndTag, 0, out, 1 + IV_BYTES, cipherAndTag.size)
        return out
    }

    fun decrypt(envelope: ByteArray, key32: ByteArray): ByteArray? {
        if (key32.size != 32 || envelope.size < MIN_ENVELOPE_BYTES) return null
        if (envelope[0] != ENVELOPE_VERSION) return null
        return try {
            val iv = envelope.copyOfRange(1, 1 + IV_BYTES)
            val cipherAndTag = envelope.copyOfRange(1 + IV_BYTES, envelope.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(cipherAndTag)
        } catch (_: Exception) {
            null
        }
    }
}
