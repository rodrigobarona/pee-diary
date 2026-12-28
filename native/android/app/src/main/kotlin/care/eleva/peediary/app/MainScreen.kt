package care.eleva.peediary.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import care.eleva.peediary.R
import care.eleva.peediary.design.Glyph
import care.eleva.peediary.design.LimitedTextScale
import care.eleva.peediary.design.Palette
import care.eleva.peediary.design.Space
import care.eleva.peediary.history.HistoryScreen
import care.eleva.peediary.today.TodayScreen

/** The two tabs: a bar under them on a phone, a rail beside them on a wide window. */
@Composable
fun MainScreen() {
    val router = LocalApp.current.router
    // Back leaves the app from Today, where it opens
    BackHandler(router.tab != Tab.Today) { router.select(Tab.Today) }
    if (LocalWindowSize.current.isCompact) {
        Scaffold(bottomBar = { BottomBar() }, floatingActionButton = { AddButton() }) { padding ->
            val bar = PaddingValues(bottom = padding.calculateBottomPadding())
            Tabs(Modifier.padding(bar).consumeWindowInsets(bar))
        }
    } else {
        Row {
            SideRail()
            Tabs(Modifier.weight(1f).consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)))
        }
    }
}

@Composable
private fun Tabs(modifier: Modifier) {
    val saved = rememberSaveableStateHolder()
    AnimatedContent(
        LocalApp.current.router.tab, modifier, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(100)) },
    ) { tab ->
        saved.SaveableStateProvider(tab.name) {
            Titled(LocalApp.current.texts[tab.titleKey]) {
                when (tab) {
                    Tab.Today -> TodayScreen()
                    Tab.History -> HistoryScreen()
                }
            }
        }
    }
}

/** The title and the gear, over the content of a tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabPage(title: String, content: @Composable (PaddingValues) -> Unit) {
    val app = LocalApp.current
    val behavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        Modifier.nestedScroll(behavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                actions = {
                    IconButton({ app.router.showsSettings = true }, Modifier.testTag("settings-button")) {
                        Icon(painterResource(R.drawable.ic_cog_outline), app.texts["tabs.settings"])
                    }
                },
                scrollBehavior = behavior,
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
        content = content,
    )
}

private val Tab.titleKey get() = if (this == Tab.Today) "tabs.home" else "tabs.history"
private val Tab.tag get() = if (this == Tab.Today) "tab-today" else "tab-history"
private fun Tab.icon(isSelected: Boolean) = when (this) {
    Tab.Today -> if (isSelected) R.drawable.ic_calendar_today else R.drawable.ic_calendar_today_outline
    Tab.History -> if (isSelected) R.drawable.ic_calendar_month else R.drawable.ic_calendar_month_outline
}

@Composable
private fun BottomBar() {
    val app = LocalApp.current
    NavigationBar {
        for (tab in Tab.entries) {
            val isSelected = app.router.tab == tab
            NavigationBarItem(
                isSelected, { app.router.select(tab) }, { Glyph(tab.icon(isSelected)) }, Modifier.testTag(tab.tag),
                label = { LimitedTextScale(1.3f) { Text(app.texts[tab.titleKey]) } },
            )
        }
    }
}

/** The "+" is at the top, near the hand that holds a tablet or an open foldable. */
@Composable
private fun SideRail() {
    val app = LocalApp.current
    NavigationRail(
        containerColor = Palette.muted,
        header = { AddButton(Modifier.padding(vertical = Space.sm)) },
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
    ) {
        Column(Modifier.padding(top = Space.lg), Arrangement.spacedBy(Space.md), Alignment.CenterHorizontally) {
            for (tab in Tab.entries) {
                val isSelected = app.router.tab == tab
                NavigationRailItem(
                    isSelected, { app.router.select(tab) }, { Glyph(tab.icon(isSelected)) }, Modifier.testTag(tab.tag),
                    label = { LimitedTextScale(1.3f) { Text(app.texts[tab.titleKey]) } },
                )
            }
        }
    }
}

@Composable
private fun AddButton(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    FloatingActionButton(
        { app.router.sheet = Sheet.AddMenu }, modifier.testTag("add-entry-button"), RoundedCornerShape(16.dp),
        MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary,
    ) { Icon(painterResource(R.drawable.ic_plus), app.texts["add.title"]) }
}
