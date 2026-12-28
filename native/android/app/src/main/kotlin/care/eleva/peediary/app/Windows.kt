package care.eleva.peediary.app

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import care.eleva.peediary.design.Space
import java.time.DayOfWeek
import java.util.Locale

val LocalApp = staticCompositionLocalOf<AppModel> { error("No app") }

/**
 * What the content of every window needs. Dialogs and sheets are windows of
 * their own, which start again with the phone's language.
 */
@Composable
fun WindowRoot(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val formats = LocalApp.current.formats
    val phone = LocalConfiguration.current
    val context = LocalContext.current
    val configuration = remember(phone, formats) {
        Configuration(phone).apply { setLocale(withFirstDay(formats.locale, formats.firstDayOfWeek)) }
    }
    val localized = remember(context, configuration) { LocalizedContext(context, configuration) }
    CompositionLocalProvider(LocalConfiguration provides configuration, LocalContext provides localized) {
        Box(modifier.semantics { testTagsAsResourceId = true }, propagateMinConstraints = true) { content() }
    }
}

/** Material's calendar starts the week on the phone's day, as History does. */
private fun withFirstDay(locale: Locale, day: DayOfWeek): Locale =
    Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("fw", day.name.take(3).lowercase(Locale.ROOT)).build()

private class LocalizedContext(base: Context, configuration: Configuration) : ContextWrapper(base) {
    private val localized = base.createConfigurationContext(configuration).resources
    override fun getResources(): Resources = localized
}

/** Closes the card this is in. A sheet from the bottom has none: it is pulled down. */
val LocalCloseCard = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Something that opens over the screen: from the bottom on a phone, and as a
 * card in the middle of a wide window. Which one is decided when it opens:
 * folding the phone must not lose what was typed.
 *
 * It leaves the composition only with `onClosed`, once it is out of sight.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetWindow(title: String, isOpen: Boolean, onClose: () -> Unit, onClosed: () -> Unit, content: @Composable () -> Unit) {
    val opensAsCard = !LocalWindowSize.current.isCompact
    if (rememberSaveable { opensAsCard }) {
        if (!isOpen) return LaunchedEffect(Unit) { onClosed() }
        CardDialog(title, onClose) {
            CompositionLocalProvider(LocalCloseCard provides onClose, content)
        }
    } else {
        val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
        LaunchedEffect(isOpen) {
            if (isOpen) return@LaunchedEffect
            state.hide()
            onClosed()
        }
        ModalBottomSheet(
            // A tall one ends under the status bar
            onClose, Modifier.statusBarsPadding(), sheetState = state, containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) },
        ) {
            WindowRoot(Modifier.semantics { paneTitle = title }, content)
        }
    }
}

/** A card over a dimmed window. */
@Composable
fun CardDialog(title: String, onClose: () -> Unit, maxHeight: Dp = 760.dp, content: @Composable () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            // Taps beside the card. Its content has a button for the same.
            Box(Modifier.fillMaxSize().clearAndSetSemantics {}.clickable(remember { MutableInteractionSource() }, null, onClick = onClose))
            Surface(
                Modifier.safeDrawingPadding().padding(Space.xl).widthIn(max = 560.dp).heightIn(max = maxHeight)
                    .semantics { paneTitle = title },
                RoundedCornerShape(28.dp), MaterialTheme.colorScheme.background,
            ) {
                WindowRoot(content = content)
            }
        }
    }
}

/** A question with two answers, or something to know with only an OK. */
@Composable
fun Alert(
    title: String, text: String?, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    dismiss: String? = null, isDestructive: Boolean = false, isConfirmEnabled: Boolean = true, tag: String = "alert-confirm",
    extra: @Composable () -> Unit = {},
) = AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.semantics { testTagsAsResourceId = true },
    title = { Text(title) },
    text = if (text == null) null else {
        {
            Column(verticalArrangement = Arrangement.spacedBy(Space.lg)) {
                Text(text)
                extra()
            }
        }
    },
    confirmButton = {
        val colors = if (isDestructive) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            else ButtonDefaults.textButtonColors()
        TextButton(onConfirm, Modifier.testTag(tag), isConfirmEnabled, colors = colors) { Text(confirm) }
    },
    dismissButton = dismiss?.let { { TextButton(onDismiss, Modifier.testTag("alert-dismiss")) { Text(it) } } },
)

/** Something to know, with only an OK. */
@Composable
fun Alert(title: String, text: String, onDismiss: () -> Unit) =
    Alert(title, text, LocalApp.current.texts["common.ok"], onDismiss, onDismiss)

/** Opens a web page in the phone's browser. */
@Composable
fun rememberOpenLink(): (String) -> Unit {
    val app = LocalApp.current
    val links = LocalUriHandler.current
    return { url ->
        try {
            links.openUri(url)
        } catch (_: IllegalArgumentException) {
            // No browser: the address can still be read and typed elsewhere
            app.message = Message(app.texts["settings.legal"], url)
        }
    }
}
