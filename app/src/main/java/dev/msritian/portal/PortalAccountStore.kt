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
internal class PortalAccount(val id: String, val usn: String, val dob: LocalDate,
    val verification: SecondaryVerification? = null,
    private val revision: ByteArray = byteArrayOf(),
) {
    val pendingLogin get() = revision.isEmpty()

    // New attempts use object identity. Committed records use the unique IV of that write.
    fun sameLogin(other: PortalAccount?): Boolean =
        this === other || (!pendingLogin && other != null && id == other.id && revision.contentEquals(other.revision))
}

/** Blocking, device-local storage. A single record replaces all login fields atomically. */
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
    private fun account(usn: String, dob: LocalDate, create: Boolean, verification: SecondaryVerification?, revision: ByteArray = byteArrayOf()): PortalAccount {
        require(usn.matches(Regex("[A-Z0-9]{5,20}")))
        require(dob.year >= 1900 && dob < LocalDate.now())
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key(identityAlias, create))
        val id = mac.doFinal(usn.toByteArray()).take(16).joinToString("") { "%02x".format(Locale.ROOT, it) }
        return PortalAccount(id, usn, dob, verification, revision)
    }

    fun current(): PortalAccount? = synchronized(lock) {
        if (!file.baseFile.exists()) return null
        val bytes = file.readFully()
        require(bytes.size in 29..128)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(loginAlias, false), GCMParameterSpec(128, bytes, 0, 12))
        val plaintext = cipher.doFinal(bytes, 12, bytes.size - 12)
        try {
            val record = PortalLoginRecord.decode(plaintext)
            account(record.usn, record.dob, false, record.verification, bytes.copyOf(12))
        } finally {
            plaintext.fill(0)
        }
    }

    // Only sync sees an unverified login. Process death discards the attempt.
    fun forSync(): PortalAccount? = synchronized(lock) { pending[namespace] ?: current() }

    fun cancelPending() { synchronized(lock) { pending.remove(namespace) } }

    fun stage(usn: String, dob: LocalDate, verification: SecondaryVerification? = null): PortalAccount = synchronized(lock) {
        val updated = account(usn.trim().uppercase(Locale.ROOT), dob, true, verification)
        if (current()?.id == updated.id) {
            persist(updated)
            return requireNotNull(current())
        }
        forget()
        pending[namespace] = updated
        updated
    }

    fun completeSync(captured: PortalAccount): Boolean = synchronized(lock) {
        val attempt = pending[namespace]
        if (attempt == null) {
            val saved = current() ?: return false
            return saved.sameLogin(captured)
        }
        if (attempt !== captured) return false
        persist(attempt)
        pending.remove(namespace)
        true
    }

    private fun persist(updated: PortalAccount) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(loginAlias, true))
        check(cipher.iv.size == 12)
        val plaintext = PortalLoginRecord(updated.usn, updated.dob, updated.verification).encode()
        val encrypted = try { cipher.iv + cipher.doFinal(plaintext) } finally { plaintext.fill(0) }
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    // Preserve the independent identity key so re-entering the same USN finds offline records.
    fun forget() = synchronized(lock) {
        pending.remove(namespace)
        file.delete()
        keystore().deleteEntry(loginAlias)
        check(!file.baseFile.exists())
    }

    private companion object {
        val pending = mutableMapOf<String, PortalAccount>()
        val lock = Any()
    }
}
