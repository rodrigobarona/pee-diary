package care.eleva.peediary

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** The app with a made-up diary. The real one is never touched. */
class DiaryRule(val compose: ComposeTestRule = createEmptyComposeRule()) : TestRule by compose, ComposeTestRule by compose {
    override fun apply(base: Statement, description: Description) = compose.apply(base, description)

    fun open(kind: String, vararg options: Pair<String, String>): ActivityScenario<MainActivity> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java).putExtra("DIARY", kind)
        for ((name, value) in options) intent.putExtra(name, value)
        return ActivityScenario.launch<MainActivity>(intent).also { waitForIdle() }
    }

    fun item(tag: String) = onNodeWithTag(tag)
    fun words(text: String) = onAllNodesWithText(text).onFirst()

    fun appears(matcher: SemanticsMatcher) = waitUntil(5_000) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    fun appears(tag: String) = appears(hasTestTag(tag))
    fun goes(tag: String) = waitUntil(5_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    /** Waits for it, scrolls to it when it is in a list, and taps it. */
    fun tap(tag: String) {
        appears(tag)
        val node = item(tag)
        if (node.fetchSemanticsNode().isInAList) node.performScrollTo()
        node.performClick()
        waitForIdle()
    }

    fun tapWords(text: String) {
        appears(hasText(text))
        words(text).performClick()
        waitForIdle()
    }

    /** The phone's own Back, which also closes sheets and alerts. */
    fun back() {
        waitForIdle()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitForIdle()
    }

    fun tapFirstEntry() {
        val anEntry = SemanticsMatcher("an entry") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("entry-") == true }
        appears(anEntry)
        onAllNodes(anEntry).onFirst().performScrollTo().performClick()
        waitForIdle()
    }

    fun shows(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private val SemanticsNode.isInAList: Boolean
        get() = generateSequence(parent) { it.parent }.any {
            it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null ||
                it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
        }
}
