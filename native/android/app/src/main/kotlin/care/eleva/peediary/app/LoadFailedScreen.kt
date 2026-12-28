package care.eleva.peediary.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.design.FilledButton
import care.eleva.peediary.design.Glyph
import care.eleva.peediary.design.Palette
import care.eleva.peediary.design.Space

/** The saved diary could not be read. Nothing is saved until it can be. */
@Composable
fun LoadFailedScreen() {
    val app = LocalApp.current
    val t = app.texts
    var confirmsNewDiary by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.xl).widthIn(max = 400.dp),
            Arrangement.spacedBy(Space.lg), Alignment.CenterHorizontally,
        ) {
            Glyph(R.drawable.ic_alert_circle_outline, 56.dp, Palette.inkSecondary)
            Text(
                t["error.loadFailedTitle"], Modifier.semantics { heading() },
                textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall,
            )
            Text(t["error.loadFailedDescription"], color = Palette.inkSecondary, textAlign = TextAlign.Center)
            FilledButton({ app.store.load() }, Modifier.padding(top = Space.sm).testTag("load-failed-retry")) {
                Glyph(R.drawable.ic_refresh)
                Spacer(Modifier.width(Space.sm))
                Text(t["error.tryAgain"])
            }
            TextButton(
                { confirmsNewDiary = true }, Modifier.heightIn(min = Space.touch).testTag("load-failed-start-new"),
                colors = ButtonDefaults.textButtonColors(contentColor = Palette.inkSecondary),
            ) { Text(t["error.startNew"]) }
        }
    }
    if (confirmsNewDiary) {
        Alert(
            t["error.startNew"], t["error.startNewConfirm"], confirm = t["error.startNew"], isDestructive = true,
            onConfirm = { confirmsNewDiary = false; app.startNewDiary() },
            dismiss = t["common.cancel"], onDismiss = { confirmsNewDiary = false },
        )
    }
}
