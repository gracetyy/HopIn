package hk.hku.hopin.data

import androidx.test.platform.app.InstrumentationRegistry
import hk.hku.hopin.HopInApplication
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

/** Run last, using the disposable accounts from CloudAccountIntegrationTest. */
class CloudAccountDeletionTest {
    @Test fun deletesCloudAccountAndOwnedDeviceFiles() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val accounts = instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/hopin-cloud-test.json").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { input -> JSONArray(input.readText()) }
        }
        val account = accounts.getJSONObject(0)
        val app = context.applicationContext as HopInApplication
        app.auth.signIn(account.getString("email"), account.getString("password"))
        val id = account.getString("id")
        app.goalsForUser(id)
        val legacyFile = File(context.filesDir, "goals-$id.json").apply { writeText("task-owned deletion fixture") }
        val photos = File(context.filesDir, "photos/$id").apply { mkdirs() }
        File(photos, "task-owned.jpg").writeText("task-owned deletion fixture")
        app.auth.deleteAccount(app::deleteLocalAccountData)
        assertFalse(legacyFile.exists())
        assertFalse(photos.exists())
        assertEquals(AuthStatus.SignedOut, app.auth.status.value)
        val restored = AuthRepository(context)
        restored.restore()
        assertEquals(AuthStatus.SignedOut, restored.status.value)
    }
}
