package care.eleva.peediary

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.test.assertEquals
import org.junit.Test

class ManifestTest {
    /** A library can add a permission without a word. The store listing says there are none. */
    @Test fun theAppAsksForNoPermission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val requested = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions
        // AndroidX's own, which only lets the app send messages to itself
        val own = "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        assertEquals(emptyList(), requested.orEmpty().toList() - own)
    }
}
