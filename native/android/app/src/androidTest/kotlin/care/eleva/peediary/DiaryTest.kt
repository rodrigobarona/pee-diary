package care.eleva.peediary

import androidx.compose.ui.test.*
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test

/** The ways through the app that must always work. */
class DiaryTest {
    @get:Rule val app = DiaryRule()

    @Test fun theFirstLaunchReachesTheDiaryThroughTheTerms() {
        app.open("new")
        app.appears("onboarding-title-0")
        app.tap("onboarding-skip")
        app.appears("onboarding-get-started")
        app.tap("onboarding-back")
        app.tap("onboarding-next")
        app.tap("onboarding-get-started")
        app.appears("today-scroll")
    }

    @Test fun logsADrinkEditsItAndDeletesIt() {
        app.open("empty")
        app.tap("add-entry-button")
        app.tap("add-menu-fluid")
        app.tap("drink-coffee")
        app.tap("form-save")
        app.goes("form-save")
        app.tap("tab-history")
        val coffee = hasContentDescription("Coffee", substring = true) and hasClickAction()
        app.appears(coffee)
        app.onNode(coffee).performClick()

        openForm()
        app.tap("drink-tea")
        app.tap("form-save")
        app.goes("form-save")
        val tea = hasContentDescription("Tea", substring = true) and hasClickAction()
        app.appears(tea)
        app.onNode(tea).performClick()

        openForm()
        app.tap("form-delete")
        app.tap("form-delete-confirm")
        app.appears(hasText("No entries for this day"))
    }

    /** On a wide window an entry shows its details first. */
    private fun openForm() {
        app.waitForIdle()
        if (app.shows("history-detail-edit")) app.tap("history-detail-edit")
        app.appears("form-save")
    }

    @Test fun asksBeforeDiscardingChanges() {
        app.open("empty")
        app.tap("add-entry-button")
        app.tap("add-menu-urination")
        app.tap("form-had-pain")
        app.tap("form-cancel")
        app.tap("alert-dismiss")
        app.item("form-had-pain").assertIsOn()
        app.back()
        app.tap("form-discard")
        app.goes("form-save")
    }

    @Test fun aRefusedAmountStaysInTheForm() {
        app.open("empty")
        app.tap("add-entry-button")
        app.tap("add-menu-fluid")
        app.tap("form-exact-amount-toggle")
        app.item("form-exact-amount").performScrollTo().performTextReplacement("")
        app.tap("form-save")
        app.appears(hasText("Enter an amount above 0 ml."))
        app.tap("alert-confirm")
        app.item("form-exact-amount").performTextReplacement("1.200 ml")
        app.item("form-exact-amount").assert(hasText("1200"))
        app.tap("form-save")
        app.goes("form-save")
    }

    @Test fun todayOpensHistoryWithAFilter() {
        app.open("demo")
        app.tap("today-total-fluid")
        app.tap("total-history")
        app.appears("filter-fluid")
        app.item("filter-fluid").assertIsSelected()
        app.tap("history-month-picker")
        app.appears("picker-ok")
    }

    @Test fun changesTheLanguageAtOnce() {
        app.open("demo")
        app.tap("settings-button")
        app.tap("settings-row-language")
        app.tap("language-option-pt")
        app.appears(hasText("Definições"))
    }

    @Test fun clearAllNeedsTheWord() {
        app.open("demo")
        app.tap("settings-button")
        app.tap("settings-row-clear-data")
        app.item("clear-data-word").performTextInput("NO")
        app.item("alert-confirm").assertIsNotEnabled()
        app.item("clear-data-word").performTextReplacement("DELETE")
        app.tap("alert-confirm")
        app.tap("settings-back")
        app.appears(hasText("No entries yet today"))
    }

    @Test fun aDiaryThatCannotBeReadIsNotReplacedWithoutAsking() {
        app.open("failed")
        app.tap("load-failed-start-new")
        app.tap("alert-dismiss")
        app.appears("load-failed-retry")
        app.tap("load-failed-start-new")
        app.tap("alert-confirm")
        app.appears("onboarding-title-0")
    }

    @Test fun tellsThatSavingFailed() {
        app.open("empty", "DIARY_SAVE_FAILS" to "1")
        app.tap("add-entry-button")
        app.tap("add-menu-leak")
        app.tap("form-save")
        app.appears(hasText("Couldn't save your diary"))
    }

    @Test fun setsATargetOnceForManyTaps() {
        app.open("empty")
        app.tapWords("Set a target")
        app.tap("goals-set-target")
        val more = hasContentDescription("Increase by 250 ml")
        app.appears(more)
        repeat(2) { app.onNode(more).performClick() }
        app.back()
        app.goes("goals-target")
        app.tap("settings-button")
        app.tap("settings-row-goals")
        app.tap("goals-history")
        val changes = hasContentDescription("fluid target changed", substring = true, ignoreCase = true)
        app.appears(changes)
        assertEquals(1, app.onAllNodes(changes).fetchSemanticsNodes().size)
    }

    /** Turning a phone, folding it, or the system closing the app must not lose what was typed. */
    @Test fun whatWasTypedSurvivesANewActivity() {
        val scenario = app.open("empty")
        app.tap("add-entry-button")
        app.tap("add-menu-leak")
        app.item("form-notes").performScrollTo().performTextInput("On the stairs")
        scenario.recreate()
        app.appears("form-notes")
        app.item("form-notes").assert(hasText("On the stairs"))
    }

    /** The form before was scrolled down. A new one starts at the top, where the time is. */
    @Test fun everyFormOpensAtTheTop() {
        app.open("empty")
        repeat(2) {
            app.tap("add-entry-button")
            app.tap("add-menu-leak")
            app.item("form-date").assertIsDisplayed()
            app.item("form-notes").performScrollTo()
            app.tap("form-cancel")
            app.goes("form-save")
        }
    }

    @Test fun theTutorialStartsAtItsFirstPage() {
        app.open("new")
        app.tap("onboarding-skip")
        app.tap("onboarding-get-started")
        app.tap("settings-button")
        app.tap("settings-row-tutorial")
        app.appears("onboarding-next")
        app.item("onboarding-title-0").assertIsDisplayed()
    }

    @Test fun backGoesFromHistoryToToday() {
        app.open("demo")
        app.tap("tab-history")
        app.appears("history-scroll")
        app.back()
        app.appears("today-scroll")
    }
}
