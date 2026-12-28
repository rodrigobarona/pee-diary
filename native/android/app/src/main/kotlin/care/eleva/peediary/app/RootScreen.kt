package care.eleva.peediary.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.core.content.FileProvider
import care.eleva.peediary.core.storage.Diary
import care.eleva.peediary.core.storage.StorageNotice
import care.eleva.peediary.design.ElevaTheme
import care.eleva.peediary.entry.EntryForm
import care.eleva.peediary.entry.FormState
import care.eleva.peediary.history.historyFitsTwoPanes
import care.eleva.peediary.onboarding.OnboardingScreen
import care.eleva.peediary.settings.SettingsScreen
import care.eleva.peediary.sheets.Sheets
import java.io.File

/** What fills the window. */
private data class Page(val kind: Kind, val form: FormState? = null) {
    enum class Kind { Loading, Failed, Onboarding, Main, Settings, Form }
}

/** The welcome screens, the diary, or the message that it cannot be read. */
@Composable
fun RootScreen(app: AppModel) {
    val size = LocalWindowInfo.current.containerSize
    val window = with(LocalDensity.current) { WindowSize(size.width.toDp().value, size.height.toDp().value) }
    CompositionLocalProvider(LocalApp provides app, LocalWindowSize provides window) {
        WindowRoot {
            ElevaTheme {
                Surface(Modifier.fillMaxSize()) { Pages(app, window) }
                if (app.diary.phase == Diary.Phase.Ready && app.diary.settings.hasCompletedOnboarding) Sheets()
                Notices(app)
                ShareFile(app)
            }
        }
    }
}

@Composable
private fun Pages(app: AppModel, window: WindowSize) {
    val router = app.router
    val form = (router.sheet as? Sheet.Form)?.form
    val page = when {
        app.diary.phase == Diary.Phase.Loading -> Page(Page.Kind.Loading)
        app.diary.phase == Diary.Phase.Failed -> Page(Page.Kind.Failed)
        !app.diary.settings.hasCompletedOnboarding -> Page(Page.Kind.Onboarding)
        // On a wide window it is a card over the page: see Sheets
        form != null && window.isCompact -> Page(Page.Kind.Form, form)
        router.showsSettings -> Page(Page.Kind.Settings)
        else -> Page(Page.Kind.Main)
    }
    // Only folding while History shows opens the chosen entry as a form
    val showsHistory = page.kind == Page.Kind.Main && router.tab == Tab.History
    if (!showsHistory && !historyFitsTwoPanes()) SideEffect { app.history.showedDetails = false }
    // The tabs come back as they were left. Every other page opens from its start.
    val saved = rememberSaveableStateHolder()
    AnimatedContent(page, contentKey = { it.kind }, transitionSpec = { motion(initialState.kind, targetState.kind) }) { shown ->
        Box(Modifier.fillMaxSize()) {
            when (shown.kind) {
                Page.Kind.Loading -> Unit
                Page.Kind.Failed -> LoadFailedScreen()
                Page.Kind.Onboarding -> OnboardingScreen()
                Page.Kind.Main -> saved.SaveableStateProvider("tabs") { MainScreen() }
                Page.Kind.Settings -> {
                    BackHandler { router.showsSettings = false }
                    Titled(app.texts["tabs.settings"]) { SettingsScreen() }
                }
                Page.Kind.Form -> checkNotNull(shown.form).let { Titled(app.texts[it.titleKey]) { Surface { EntryForm(it) } } }
            }
        }
    }
}

/** A part of the window with a name of its own: TalkBack says it when it opens. */
@Composable
fun Titled(title: String, content: @Composable () -> Unit) = Box(Modifier.semantics { paneTitle = title }) { content() }

/** A form rises over what was there; Settings comes from the side; the rest fades. */
private fun motion(from: Page.Kind, to: Page.Kind): ContentTransform {
    val time = 300
    // The page below stays in sight until it is covered
    val stays = fadeOut(tween(time), targetAlpha = 0.99f)
    fun over(transform: ContentTransform, isOnTop: Boolean) = transform.apply { targetContentZIndex = if (isOnTop) 1f else -1f }
    return when {
        to == Page.Kind.Form -> over(slideInVertically(tween(time)) { it } togetherWith stays, true)
        from == Page.Kind.Form -> over(EnterTransition.None togetherWith slideOutVertically(tween(time)) { it }, false)
        to == Page.Kind.Settings -> over(
            slideInHorizontally(tween(time)) { it / 4 } + fadeIn(tween(time)) togetherWith stays, true,
        )
        from == Page.Kind.Settings -> over(
            EnterTransition.None togetherWith slideOutHorizontally(tween(time)) { it / 4 } + fadeOut(tween(time)), false,
        )
        from == Page.Kind.Loading -> EnterTransition.None togetherWith ExitTransition.None
        else -> fadeIn(tween(time)) togetherWith fadeOut(tween(time))
    }
}

/**
 * Tells the user, once, that saving failed, that entries were damaged or how
 * a file went. What the diary has to say waits until nothing is open.
 */
@Composable
private fun Notices(app: AppModel) {
    val t = app.texts
    val notice = app.notice
    if (notice != StorageNotice() && app.router.sheet == null) {
        val damaged = notice.damagedEntries
        Alert(
            title = t[if (notice.saveFailed) "error.saveFailedTitle" else "error.damagedEntriesTitle"],
            text = listOfNotNull(
                t["error.saveFailedDescription"].takeIf { notice.saveFailed },
                t.count("error.damagedEntries", damaged, shown = app.formats.number(damaged)).takeIf { damaged > 0 },
            ).joinToString("\n\n"),
            onDismiss = app.store::noticeShown,
        )
    }
    app.message?.let { message -> Alert(message.title, message.text) { app.message = null } }
}

/** Hands a file that is ready to the system's share sheet. */
@Composable
private fun ShareFile(app: AppModel) {
    val context = LocalContext.current
    val file = app.fileToShare ?: return
    LaunchedEffect(file) {
        app.fileToShare = null
        try {
            context.startActivity(shareIntent(context, file))
        } catch (_: ActivityNotFoundException) {
            app.message = Message(app.texts["common.error"], app.texts["settings.sharingUnavailable"])
        }
    }
}

private fun shareIntent(context: Context, file: File): Intent {
    val send = Intent(Intent.ACTION_SEND)
        .setType(when (file.extension) { "pdf" -> "application/pdf"; "csv" -> "text/csv"; else -> "application/json" })
        .putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(context, "${context.packageName}.files", file))
        .putExtra(Intent.EXTRA_TITLE, file.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(send, null)
}
