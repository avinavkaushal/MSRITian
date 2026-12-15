package dev.msritian.data

import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.portal.*
import java.net.*
import java.time.LocalDate
import javax.crypto.*
import javax.crypto.spec.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SyncLinkTest {
    @Test fun isolatedVaultAndSealedResponse() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val vault = SyncVault(context, "synthetic-vault-test")
        val bytes=ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val peer=b64(bytes)
        try {
            vault.configure("SYNTHETIC",LocalDate.of(2001,1,1))
            vault.pair(peer)
            assertTrue(vault.matches(peer))
            assertFalse(vault.matches("incorrect"))
            val packet=encryptForPeer(peer,vault.login())
            assertFalse(packet.contains("SYNTHETIC"))
            val sealed=Base64.decode(packet,Base64.NO_WRAP)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bytes,"AES"), GCMParameterSpec(128,sealed.copyOf(12)))
            val fields=JSONObject(String(cipher.doFinal(sealed,12,sealed.size-12)))
            assertEquals("SYNTHETIC",fields.getString("usn"))
            assertEquals("2001-01-01",fields.getString("dob"))
            vault.configure("Synthetic",LocalDate.of(2001,1,1))
            assertEquals("Synthetic",vault.login().getString("usn"))
            assertTrue(vault.matches(peer))
            vault.unpair()
            assertFalse(vault.paired)
        } finally { vault.forget() }
    }

    @Test fun acceptsOnlyBoundedLoopbackPosts() {
        val address=InetAddress.getByName("127.0.0.1")
        val message="x".repeat(120)
        ServerSocket(0,2,address).use { server ->
            fun send(host:String, type:String):String {
                return Socket(address,server.localPort).use { client ->
                    client.getOutputStream().write(("POST /sync HTTP/1.1\r\nHost: $host\r\nContent-Type: $type\r\n"+
                        "Content-Length: ${message.length}\r\n\r\n$message").toByteArray())
                    server.accept().use { readLocalPost(it) }
                }
            }
            assertEquals(message,send("127.0.0.1:37851","application/octet-stream"))
            assertTrue(runCatching { send("example.invalid","application/octet-stream") }.isFailure)
            assertTrue(runCatching { send("127.0.0.1:37851","text/plain") }.isFailure)
        }
    }
}
