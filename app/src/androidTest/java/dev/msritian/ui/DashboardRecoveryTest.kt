package dev.msritian.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.portal.PortalAccountStore
import dev.msritian.portal.PortalSyncEnvironment
import dev.msritian.portal.configure
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class DashboardRecoveryTest {
    @Test
    fun temporaryReadFailureRecoversWithoutResumeAndPersistentFailureAllowsRetry() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        val app = runner.targetContext.applicationContext as Application
        val dbName = "test-recovery-${UUID.randomUUID()}.db"
        PortalSyncEnvironment.configureTestEnvironment(dbName) { error("Offline test") }
        val store = PortalAccountStore(app)
        val file = app.noBackupFilesDir.resolve("portal-account-v1-$dbName")
        lateinit var model: DashboardModel
        DashboardModel.closeSharedDatabase()
        runner.runOnMainSync { model = DashboardModel(app) }
        try {
            withTimeout(10000) { model.state.first { it.accountLoaded && !it.accountLoadError && it.account == null } }
            store.configure("1MS24ZZ018", LocalDate.of(2000, 1, 1))
            val account = requireNotNull(store.current())
            val saved = file.readBytes()
            suspend fun awaitAccount() {
                withTimeout(10000) { model.state.first { it.account?.id == account.id && !it.accountLoadError } }
                check(account.sameLogin(store.current()))
            }
            model.reloadAccount()
            awaitAccount()
            // Keep the file present, but make the encrypted record temporarily unreadable.
            file.writeBytes(byteArrayOf())
            model.reloadAccount()
            withTimeout(5000) { model.state.first { !it.accountLoaded && it.account == null && !it.accountLoadError } }
            file.writeBytes(saved)
            awaitAccount()

            file.writeBytes(byteArrayOf())
            model.reloadAccount()
            withTimeout(10000) { model.state.first { it.accountLoaded && it.accountLoadError && it.account == null } }
            file.writeBytes(saved)
            model.reloadAccount()
            awaitAccount()
        } finally {
            model.viewModelScope.coroutineContext.job.cancelAndJoin()
            store.forget()
            DashboardModel.closeSharedDatabase()
            app.deleteDatabase(dbName)
            PortalSyncEnvironment.clearTestEnvironment()
        }
    }
}
