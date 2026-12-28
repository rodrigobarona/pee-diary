package care.eleva.peediary

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.test.assertEquals
import org.junit.Test

class ManifestTest {
    /** A library can add a permission without a word. The store listing names these two, for the reminders. */
    @Test fun theAppAsksOnlyForWhatRemindersNeed() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val requested = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions
        // AndroidX's own, which only lets the app send messages to itself
        val own = "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        assertEquals(
            setOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.RECEIVE_BOOT_COMPLETED), requested.orEmpty().toSet() - own,
        )
    }
}
