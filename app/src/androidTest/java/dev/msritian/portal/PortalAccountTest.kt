package dev.msritian.portal

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.data.AcademicDatabase
import dev.msritian.data.AcademicRepository
import dev.msritian.data.demoBatch
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PortalAccountTest {
    @Test fun encryptedSetupCorrectionSwitchForgetAndReplay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AcademicDatabase::class.java).build()
        val repo = AcademicRepository(db)
        PortalSyncEnvironment.configureTestEnvironment("test-account.db")
        val store = PortalAccountStore(context)
        try {
            store.forget()
            assertNull(store.current())
            val date = LocalDate.of(2000, 1, 1)
            val first = store.configure(" test00001 ", date)
            val reopened = requireNotNull(PortalAccountStore(context).current())
            assertTrue(reopened.usn == "TEST00001" && reopened.dob == date)
            assertFalse(first.toString().contains(first.usn))
            assertTrue(runCatching { store.configure("!", date) }.isFailure)
            assertTrue(runCatching { store.configure(first.usn, LocalDate.now()) }.isFailure)
            assertNull(reopened.verification)
            val digits = "0" + (100..999).random()
            for (method in listOf("father", "mother", "abc")) {
                assertEquals(first.id, store.configure(first.usn, date, SecondaryVerification(method, digits)).id)
                val saved = requireNotNull(PortalAccountStore(context).current()?.verification)
                assertTrue(saved.method == method && saved.digits == digits)
                assertFalse(saved.toString().contains(digits))
            }
            assertTrue(runCatching { SecondaryVerification("other", digits) }.isFailure)
            assertTrue(runCatching { SecondaryVerification("abc", digits.drop(1)) }.isFailure)
            val corrected = store.configure(first.usn, date.plusDays(1))
            assertNull(store.current()?.verification)
            assertEquals(first.id, corrected.id)
            assertTrue(store.current()?.dob == date.plusDays(1))
            val second = store.configure("TEST00002", date)
            assertNotEquals(first.id, second.id)
            val preview = PortalPreview(demoBatch().courses, System.currentTimeMillis(), 3, emptyMap())
            val one = preview.batch(3, first.id, "Fictional Student")
            val two = preview.batch(3, second.id, "Other Student")
            assertFalse(one.profile.id.contains(first.usn))
            assertNotEquals(one.profile.id, two.profile.id)
            assertEquals("MSRIT", preview.batch(3, first.id, "Bad\u202EName").profile.name)
            runBlocking {
                repo.savePortalBatch(preview.batch(3), preview.readAt)
                repo.savePortalBatch(one, preview.readAt)
                val saved = repo.courses(one.profile.id).first()
                repo.savePortalBatch(two, preview.readAt)
                repo.savePortalBatch(preview.batch(3, first.id), preview.readAt)
                assertEquals(saved, repo.courses(one.profile.id).first())
                assertEquals(3, repo.profiles.first().size)
                assertTrue(one.profile in repo.profiles.first())
                assertTrue(two.profile in repo.profiles.first())
            }
            val file = context.noBackupFilesDir.resolve("portal-account-v1-test-account.db")
            val bytes = file.readBytes()
            assertFalse(bytes.decodeToString().contains(second.usn))
            assertFalse(bytes.decodeToString().contains(date.toString()))
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
            file.writeBytes(bytes)
            assertTrue(runCatching { store.current() }.isFailure)
            store.forget()
            assertFalse(file.exists())
            assertNull(store.current())
            assertEquals(first.id, store.configure(first.usn, date).id)
        } finally {
            db.close()
            PortalSyncEnvironment.clearTestEnvironment()
            store.forget()
        }
    }
}

// Existing offline fixtures represent a completed, identity-checked import.
internal fun PortalAccountStore.configure(usn: String, dob: LocalDate, verification: SecondaryVerification? = null): PortalAccount =
    stage(usn, dob, verification).also { check(completeSync(it)) }
