package dev.msritian.portal

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// The temporary extension gets only the installation's public key.
private inline fun <T> guarded(reason: String, action: () -> T): T = try {
    action()
} catch (failure: ImportFailure) {
    throw failure
} catch (_: Exception) {
    throw ImportFailure(reason)
}

private fun unpack(bytes: ByteArray): ByteArray {
    if (bytes.size < 2 || bytes[0] != 31.toByte() || bytes[1] != 139.toByte()) return bytes
    return GZIPInputStream(bytes.inputStream()).use { stream ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            require(out.size() + count <= 512000)
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    }
}

object PortalTransfer {
    private const val ALIAS = "msritian.pilot.v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized fun prepare(context: Context) {
        val ks = store()
        if (!ks.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance("EC", "AndroidKeyStore").apply {
                initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_AGREE_KEY)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).build(),
                )
                generateKeyPair()
            }
        }
        val publicKey = ks.getCertificate(ALIAS).publicKey.encoded
        context.filesDir.resolve("pilot-public.b64").writeText(Base64.encodeToString(publicKey, Base64.NO_WRAP))
    }

    fun read(text: String): PortalPreview = guarded("Invalid course list") { parsePreview(open(text, 160000)) }

    internal fun open(text: String, limit: Int = 240000): JSONObject {
        val wire = text.trim()
        if (!wire.endsWith(".end") || wire.length !in 100..limit) throw ImportFailure("Incomplete transfer")
        val fields = wire.removeSuffix(".end").split('.', limit = 4)
        if (fields.size != 4 || fields.first() != "MSRITian1") throw ImportFailure("Invalid envelope")
        fun decode(i: Int) = Base64.decode(fields[i], Base64.NO_WRAP)
        val clear = guarded("Decryption failed") {
            val peer = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(1)))
            val secret = KeyAgreement.getInstance("ECDH", "AndroidKeyStore").run {
                init(store().getKey(ALIAS, null))
                doPhase(peer, true)
                generateSecret()
            }
            val key = MessageDigest.getInstance("SHA-256").digest(secret)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, decode(2).also { require(it.size == 12) }),
            )
            cipher.doFinal(decode(3))
        }
        val obj = guarded("Unreadable data") { JSONObject(String(unpack(clear), Charsets.UTF_8)) }
        return obj
    }
}
