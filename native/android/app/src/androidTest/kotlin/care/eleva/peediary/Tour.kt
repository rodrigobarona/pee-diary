package care.eleva.peediary

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test

/**
 * Pictures of every screen, for reviews and for the store. Not part of the
 * normal tests: ask for it with the language and the size of the text,
 *
 *     -Pandroid.testInstrumentationRunnerArguments.tour=en,es:1.5,pt:2.0
 *
 * They go to build/outputs/connected_android_test_additional_output.
 */
class Tour {
    @get:Rule val app = DiaryRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()

    @Test fun tour() {
        val tour = arguments.getString("tour")
        assumeNotNull(tour)
        try {
            for (stop in tour.orEmpty().split(",")) {
                val (language, size) = stop.split(":").let { it[0] to it.getOrElse(1) { "1.0" } }
                shell("settings put system font_scale $size")
                visit(language, if (size == "1.0") language else "$language-$size")
            }
        } finally {
            shell("settings put system font_scale 1.0")
        }
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        SystemClock.sleep(500)
    }

    private fun visit(language: String, name: String) {
        val folder = File(checkNotNull(arguments.getString("additionalTestOutputDir")) { "Run it with Gradle" })
        var number = 0
        fun picture(screen: String) {
            app.waitForIdle()
            // Charts, sheets and the keyboard may still move
            SystemClock.sleep(700)
            number += 1
            val file = File(folder, "$name-${"$number".padStart(2, '0')}-$screen.png")
            file.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        fun open(kind: String, vararg options: Pair<String, String>) = app.open(kind, "DIARY_LANGUAGE" to language, *options)
        fun swipeUp(tag: String) = app.onNodeWithTag(tag).performTouchInput { swipeUp(bottom * 0.8f, bottom * 0.25f, 600) }

        open("new")
        for (page in listOf("welcome", "track")) {
            app.appears("onboarding-next")
            picture(page)
            app.tap("onboarding-next")
        }
        picture("share")
        if (app.shows("onboarding-more")) {
            app.tap("onboarding-more")
            picture("share-2")
        }

        open("empty")
        app.appears("today-scroll")
        picture("today-empty")
        app.tap("tab-history")
        app.appears("history-scroll")
        picture("history-empty")

        open("demo")
        app.appears("today-scroll")
        for (part in 1..4) {
            picture("today-$part")
            swipeUp("today-scroll")
        }
        app.tap("summary-month")
        picture("today-month")
        app.tap("tab-today")
        SystemClock.sleep(800)
        app.tap("today-total-fluid")
        picture("today-choice")
        app.tap("total-history")
        app.tap("filter-all")
        val yesterday = "history-day-${LocalDate.now().minusDays(1)}"
        // Yesterday is in the week before when today is its first day
        if (!app.shows(yesterday)) app.item("history-week-strip").performTouchInput { swipeRight() }
        app.tap(yesterday)
        picture("history")
        swipeUp("history-scroll")
        picture("history-2")
        app.tap("history-month-picker")
        picture("history-month")
        app.back()
        app.tapFirstEntry()
        picture("edit-1")
        if (app.shows("form-save")) {
            app.item("form-notes").performScrollTo()
            picture("edit-2")
            app.item("form-delete").performScrollTo()
            picture("edit-3")
            app.tap("form-cancel")
        }

        for (type in listOf("fluid", "urination", "leak")) {
            app.tap("add-entry-button")
            if (type == "fluid") picture("add-menu")
            app.tap("add-menu-$type")
            app.appears("form-save")
            picture("add-$type-1")
            app.item("form-notes").performScrollTo()
            picture("add-$type-2")
            if (type == "leak") {
                app.tap("form-date")
                picture("date")
                app.back()
                app.tap("form-time")
                picture("time")
                app.back()
            }
            app.tap("form-cancel")
            app.goes("form-save")
        }

        app.tap("settings-button")
        app.appears("settings-scroll")
        for (part in 1..3) {
            picture("settings-$part")
            swipeUp("settings-scroll")
        }
        for ((row, screen) in listOf("goals" to "goals", "language" to "language", "export" to "export-1")) {
            app.tap("settings-row-$row")
            picture(screen)
            if (row == "export") {
                app.item("export-button").performScrollTo()
                picture("export-2")
                app.tap("export-range-custom")
                picture("export-custom")
            }
            app.back()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        app.tap("settings-row-reminders")
        picture("reminders")

        open("empty", "DIARY_TERMS" to "2020-01-01")
        app.appears("terms-accept")
        picture("terms")
        open("failed")
        app.appears("load-failed-retry")
        picture("load-failed")
    }
}
