package dev.msritian.portal

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.security.KeyStore
import java.time.LocalDate
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Intentionally not a data class. Credentials must never appear in toString().
internal class PortalAccount(val id: String, val usn: String, val dob: LocalDate)

/** Blocking, device-local storage. A single record replaces both login fields atomically. */
internal class PortalAccountStore(context: Context) {
    private val namespace = "portal-account-v1-" + PortalSyncEnvironment.databaseName()
    private val file = AtomicFile(context.noBackupFilesDir.resolve(namespace))
    private val loginAlias = "$namespace.login"
    private val identityAlias = "$namespace.identity"

    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(alias: String, create: Boolean): SecretKey {
        val existing = keystore().getKey(alias, null)
        if (existing != null) return existing as SecretKey
        check(create)
        val identity = alias == identityAlias
        val purpose = if (identity) KeyProperties.PURPOSE_SIGN
            else KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val spec = KeyGenParameterSpec.Builder(alias, purpose)
            .setKeySize(256).setUnlockedDeviceRequired(true)
        if (identity) spec.setDigests(KeyProperties.DIGEST_SHA256)
        else spec.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        return KeyGenerator.getInstance(if (identity) "HmacSHA256" else "AES", "AndroidKeyStore").run {
            init(spec.build())
            generateKey()
        }
    }

    // Stable across DOB corrections and account switches. No reversible USN in Room keys.
    private fun account(usn: String, dob: LocalDate, create: Boolean): PortalAccount {
        require(usn.matches(Regex("[A-Z0-9]{5,20}")))
        require(dob.year >= 1900 && dob < LocalDate.now())
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key(identityAlias, create))
        val id = mac.doFinal(usn.toByteArray()).take(16).joinToString("") { "%02x".format(Locale.ROOT, it) }
        return PortalAccount(id, usn, dob)
    }

    fun current(): PortalAccount? = synchronized(lock) {
        if (!file.baseFile.exists()) return null
        val bytes = file.readFully()
        require(bytes.size in 29..128)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(loginAlias, false), GCMParameterSpec(128, bytes, 0, 12))
        val plaintext = cipher.doFinal(bytes, 12, bytes.size - 12)
        try {
            val (usn, date) = plaintext.decodeToString().split('\n', limit = 2)
            account(usn, LocalDate.parse(date), false)
        } finally {
            plaintext.fill(0)
        }
    }

    fun configure(usn: String, dob: LocalDate): PortalAccount = synchronized(lock) {
        val updated = account(usn.trim().uppercase(Locale.ROOT), dob, true)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(loginAlias, true))
        check(cipher.iv.size == 12)
        val encrypted = cipher.iv + cipher.doFinal("${updated.usn}\n$dob".toByteArray())
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
        updated
    }

    // Preserve the independent identity key so re-entering the same USN finds offline records.
    fun forget() = synchronized(lock) {
        file.delete()
        keystore().deleteEntry(loginAlias)
        check(!file.baseFile.exists())
    }

    private companion object {
        val lock = Any()
    }
}
