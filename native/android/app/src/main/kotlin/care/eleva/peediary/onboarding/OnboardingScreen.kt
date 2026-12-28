package care.eleva.peediary.onboarding

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.app.AppModel
import care.eleva.peediary.app.LocalApp
import care.eleva.peediary.app.LocalWindowSize
import care.eleva.peediary.app.TextScale
import care.eleva.peediary.app.rememberOpenLink
import care.eleva.peediary.core.rules.Legal
import care.eleva.peediary.design.*
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private enum class Step(val key: String, val icon: Int, val left: Int, val right: Int, val accent: Accent) {
    Welcome("welcome", R.drawable.ic_water, R.drawable.ic_chart_line, R.drawable.ic_calendar_check_outline, Accent.teal),
    Track("track", R.drawable.ic_notebook_edit_outline, R.drawable.ic_clock_outline, R.drawable.ic_water_outline, Accent.coral),
    Share("share", R.drawable.ic_chart_timeline_variant, R.drawable.ic_share_variant_outline, R.drawable.ic_file_document_outline, Accent.teal),
}

/** Three pages at the first launch. Only the last one, with the medical notice and the terms, opens the diary. */
@Composable
fun OnboardingScreen() {
    val app = LocalApp.current
    val t = app.texts
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { Step.entries.size }
    val step = Step.entries[pager.targetPage]
    fun go(to: Step) { scope.launch { pager.animateScrollToPage(to.ordinal) } }
    fun back() = go(Step.entries[step.ordinal - 1])
    BackHandler(step != Step.Welcome, ::back)

    val lastScroll = rememberScrollState()
    // When the last page does not fit, Get Started is under the notice, and the
    // button of the footer goes there. Once moved it stays: without it the page
    // may fit again.
    val isHuge = TextScale.isHuge
    val window = LocalWindowSize.current
    val scale = TextScale.current
    var isTall by remember(window, scale) { mutableStateOf(isHuge) }
    // The largest number stands for not measured yet
    LaunchedEffect(window, scale) { snapshotFlow { lastScroll.maxValue }.collect { if (it in 1..<Int.MAX_VALUE) isTall = true } }
    val nearEnd = with(LocalDensity.current) { 48.dp.roundToPx() }
    val seesStart by remember { derivedStateOf { lastScroll.maxValue - lastScroll.value < nearEnd } }

    // TalkBack goes to the title of the new page
    val titles = remember { Step.entries.map { FocusRequester() } }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page ->
            val isListening = context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled
            if (isListening) runCatching { titles[page].requestFocus() }.onFailure { /* Not on screen yet */ }
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            if (step != Step.Welcome) {
                IconButton(::back, Modifier.testTag("onboarding-back")) { Icon(painterResource(R.drawable.ic_arrow_left), t["common.back"]) }
            }
            Spacer(Modifier.weight(1f))
            if (step != Step.Share) {
                // To the last page: everyone sees the notice and the terms
                TextButton({ go(Step.Share) }, Modifier.heightIn(min = Space.touch).testTag("onboarding-skip")) { Text(t["onboarding.skip"]) }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { index ->
            val shown = Step.entries[index]
            PageContent(shown, if (shown == Step.Share) lastScroll else rememberScrollState(), titles[index], shown == Step.Share && isTall) { if (isTall) Start(app) }
        }
        Column(
            Modifier.widthIn(max = 440.dp).padding(horizontal = Space.xl).padding(top = Space.md, bottom = Space.lg),
            Arrangement.spacedBy(Space.lg), Alignment.CenterHorizontally,
        ) {
            Dots(step)
            when {
                step != Step.Share -> FilledButton({ go(Step.entries[step.ordinal + 1]) }, Modifier.testTag("onboarding-next")) {
                    Text(t["onboarding.next"])
                    Spacer(Modifier.width(Space.sm))
                    Glyph(R.drawable.ic_arrow_right, 20.dp)
                }
                !isTall -> Start(app)
                // Says that there is more
                !seesStart -> FilledButton({ scope.launch { lastScroll.animateScrollTo(lastScroll.maxValue) } }, Modifier.testTag("onboarding-more")) {
                    Text(t["onboarding.next"])
                    Spacer(Modifier.width(Space.sm))
                    Glyph(R.drawable.ic_chevron_double_down, 20.dp)
                }
            }
        }
    }
}

@Composable
private fun PageContent(step: Step, scroll: ScrollState, title: FocusRequester, isTall: Boolean, start: @Composable () -> Unit) {
    val t = LocalApp.current.texts
    val window = LocalWindowSize.current
    val typography = MaterialTheme.typography
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(
            Modifier.verticalScroll(scroll).widthIn(max = 480.dp).padding(horizontal = Space.xl, vertical = Space.lg),
            Arrangement.spacedBy(Space.md), Alignment.CenterHorizontally,
        ) {
            if (!window.isShort) Illustration(step, if (isTall || window.height < 740 || TextScale.isLarge) 116.dp else 168.dp)
            Text(
                t["onboarding.${step.key}.title"],
                Modifier.focusRequester(title).focusable().semantics { heading() }.testTag("onboarding-title-${step.ordinal}"),
                textAlign = TextAlign.Center, style = typography.headlineMedium,
            )
            Text(t["onboarding.${step.key}.subtitle"], color = step.accent.color, textAlign = TextAlign.Center, style = typography.titleMedium)
            Text(t["onboarding.${step.key}.description"], color = Palette.inkSecondary, textAlign = TextAlign.Center)
            if (step == Step.Share) {
                Row(Modifier.padding(top = Space.sm).card().padding(Space.lg), Arrangement.spacedBy(Space.sm)) {
                    Glyph(R.drawable.ic_information_outline, 20.dp, Palette.inkSecondary)
                    Text(t["disclaimer.text"], color = Palette.inkSecondary, style = typography.bodyMedium)
                }
                start()
            }
        }
    }
}

@Composable
private fun Start(app: AppModel) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.lg)) {
        FilledButton(app.texts["onboarding.getStarted"], Modifier.testTag("onboarding-get-started"), onClick = app::finishOnboarding)
        Text(
            terms(app, rememberOpenLink()), Modifier.fillMaxWidth().testTag("onboarding-terms"),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** "By continuing, you accept the Terms of Use…", with the documents as links. */
private fun terms(app: AppModel, open: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    val style = TextLinkStyles(SpanStyle(Palette.teal, textDecoration = TextDecoration.Underline))
    val documents = mapOf(
        "terms" to (Legal.Page.Terms to app.texts["settings.terms"]), "privacy" to (Legal.Page.Privacy to app.texts["settings.privacyPolicy"]),
    )
    // The marks stay in the text when they have no value
    for (part in app.texts["onboarding.acceptance"].split("{{", "}}")) {
        val (page, name) = documents[part] ?: run { append(part); null } ?: continue
        val url = Legal.url(page, app.language)
        withLink(LinkAnnotation.Url(url, style) { open(url) }) { append(name) }
    }
}

@Composable
private fun Dots(step: Step) {
    val label = LocalApp.current.texts["a11y.settings.pageOf", "page" to "${step.ordinal + 1}", "total" to "${Step.entries.size}"]
    Row(Modifier.spokenAs(label), Arrangement.spacedBy(Space.sm)) {
        for (each in Step.entries) {
            val width by animateDpAsState(if (each == step) 24.dp else 8.dp)
            val color by animateColorAsState(Palette.teal.copy(alpha = if (each == step) 1f else 0.3f))
            Box(Modifier.size(width, 8.dp).background(color, CircleShape))
        }
    }
}

@Composable
private fun Illustration(step: Step, size: Dp) {
    val badge = size * 0.32f
    Box(
        Modifier.padding(vertical = if (size > 150.dp) Space.xl else Space.sm).size(size).background(step.accent.container, CircleShape)
            .clearAndSetSemantics {},
        Alignment.Center,
    ) {
        Glyph(step.icon, size * 0.42f, step.accent.color)
        for ((icon, side) in listOf(step.left to -1, step.right to 1)) {
            Box(
                Modifier.offset(size * 0.46f * side, size * -0.24f * side).size(badge).background(Color.White, CircleShape), Alignment.Center,
            ) { Glyph(icon, badge * 0.5f, step.accent.color) }
        }
    }
}
