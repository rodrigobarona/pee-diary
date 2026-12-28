package care.eleva.peediary

import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.filters.SdkSuppress
import org.junit.Rule
import org.junit.Test

/** Google's own checks: small targets, missing labels, and colours that are hard to read. */
@SdkSuppress(minSdkVersion = 34)
class AccessibilityTest {
    @get:Rule val app = DiaryRule()

    private fun check() {
        app.waitForIdle()
        app.onRoot().tryPerformAccessibilityChecks()
    }

    @Test fun everyScreen() {
        app.compose.enableAccessibilityChecks()
        app.open("new")
        app.appears("onboarding-title-0")
        check()
        app.open("demo")
        app.appears("today-scroll")
        check()
        app.tap("tab-history")
        app.appears("history-scroll")
        check()
        app.tap("settings-button")
        app.appears("settings-scroll")
        check()
        app.tap("settings-back")
        app.tap("add-entry-button")
        for (type in listOf("urination", "fluid", "leak")) {
            app.tap("add-menu-$type")
            app.appears("form-save")
            check()
            app.tap("form-cancel")
            app.tap("add-entry-button")
        }
    }
}
