package care.eleva.peediary

import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.filters.SdkSuppress
import org.junit.Rule
import org.junit.Test

/** Google's own checks: small targets, missing labels, and colours that are hard to read. */
@SdkSuppress(minSdkVersion = 34)
class AccessibilityTest {
    @get:Rule val app = DiaryRule()

    /** Of what is on the screen when it opens: a row half under a bar counts as too small. */
    private fun check() {
        app.waitForIdle()
        // A sheet is a window of its own, over the first
        app.onAllNodes(isRoot()).onLast().tryPerformAccessibilityChecks()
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
        // On a wide window its details, on a phone its form
        app.tapFirstEntry()
        check()
        if (app.shows("form-save")) app.tap("form-cancel")
        app.tap("settings-button")
        app.appears("settings-scroll")
        check()
        // Not Export: it is tall, and the checks refuse the thin strip that Material leaves to tap above it
        for (row in listOf("goals", "language")) {
            app.tap("settings-row-$row")
            check()
            app.back()
        }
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
