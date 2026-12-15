package dev.msritian.portal

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

internal fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

internal fun encryptForPeer(peer: String, response: JSONObject): String {
    val key = SecretKeySpec(Base64.decode(peer, Base64.NO_WRAP), "AES")
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    return b64(cipher.iv + cipher.doFinal(response.toString().toByteArray()))
}

internal class SyncVault(context: Context, name: String = "firefox-pilot") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val alias = "msritian.forms.v1." + name
    private fun key(): SecretKey {
        val existing = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(alias,null)
        if (existing != null) return existing as SecretKey
        return KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256)
                .setUnlockedDeviceRequired(true).build())
            generateKey()
        }
    }
    val configured get() = prefs.contains("login")
    val paired get() = prefs.contains("peer")

    private fun save(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        check(prefs.edit().putString(name,b64(cipher.iv + cipher.doFinal(value.toByteArray()))).commit())
    }

    private fun read(name: String): String {
        val blob = Base64.decode(requireNotNull(prefs.getString(name,null)),Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,blob.copyOf(12)))
        return String(cipher.doFinal(blob,12,blob.size-12),Charsets.UTF_8)
    }

    fun configure(usn: String, dob: LocalDate) {
        require(usn.matches(Regex("[A-Za-z0-9]{8,16}")) && dob < LocalDate.now())
        save("login",JSONObject().put("usn",usn).put("dob",dob.toString()).toString())
    }
    fun login() = JSONObject(read("login"))
    fun pair(peer: String) = save("peer",peer)
    fun matches(peer: String) = paired && read("peer") == peer
    fun unpair() { check(prefs.edit().remove("peer").commit()) }
    fun forget() {
        check(prefs.edit().clear().commit())
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
    }
}
