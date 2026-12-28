package care.eleva.peediary.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.max

/**
 * The size of the app's window in dp. Layouts follow it, never the device or
 * its orientation: a phone that unfolds changes from one to the other.
 */
data class WindowSize(val width: Float = 0f, val height: Float = 0f) {
    /** Phones and closed foldables, also on their side. */
    val isCompact get() = width < 600 || height < 480
    /** Wide enough to think about two panes. */
    val isExpanded get() = width >= 840 && !isCompact
    /** Too short to keep anything fixed above a list. */
    val isShort get() = height < 480

    companion object {
        const val RAIL_WIDTH = 80f

        /** Whether two panes side by side both keep a usable width at this text size. */
        fun fitsTwoPanes(width: Float, textScale: Float, narrowest: Float) = width - 24 >= narrowest * max(1f, textScale) * 2
    }
}

val LocalWindowSize = staticCompositionLocalOf { WindowSize() }

/** The text sizes at which a layout must change. The largest that phones offer is 2. */
object TextScale {
    val current: Float @Composable @ReadOnlyComposable get() = LocalDensity.current.fontScale
    /** Things side by side go one over the other. */
    val isLarge: Boolean @Composable @ReadOnlyComposable get() = current >= 1.3f
    /** Text needs the whole width. */
    val isHuge: Boolean @Composable @ReadOnlyComposable get() = current >= 1.7f
}
