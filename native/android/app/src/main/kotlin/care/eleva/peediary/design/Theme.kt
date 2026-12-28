package care.eleva.peediary.design

import android.app.UiModeManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * The colours of the brand and of the three kinds of entry, for the light look
 * the app is made for. Text and icons that carry meaning reach 4.5:1 and 3:1
 * on every background they are used on. Colours mark the kind of entry only:
 * never whether a value is good or bad.
 *
 * `MaterialTheme.colorScheme` has the ones with a role in Material; these are
 * the others.
 */
object Palette {
    val teal = Color(0xFF006D77)
    val tealDark = Color(0xFF004D54)
    /** Behind a selected option. */
    val tealContainer = Color(0xFFCDE8EA)
    /** Behind an icon or an option that is not selected. */
    val tealSubtle = Color(0xFFE6F2F3)
    /** Behind today in the charts. */
    val aqua = Color(0xFFE0FBFC)
    /** A fill only: too light for text. */
    val coral = Color(0xFFE29578)
    /** Around a coral bar, 3.6:1 on white. */
    val coralOutline = Color(0xFFC06F4E)

    val screen = Color(0xFFF9FAFB)
    val muted = Color(0xFFF3F4F6)
    val ink = Color(0xFF111827)
    val inkSecondary = Color(0xFF4B5563)
    val inkTertiary = Color(0xFF5C6370)
    val line = Color(0xFFE5E7EB)
}

/** An icon's colour and the tint behind it. */
data class Accent(val color: Color, val container: Color) {
    companion object {
        val teal = Accent(Palette.teal, Palette.tealSubtle)
        val coral = Accent(Color(0xFF9A4A2C), Color(0xFFFFDDD2))
        val red = Accent(Color(0xFFBE123C), Color(0xFFFEE2E2))
        val amber = Accent(Color(0xFF92400E), Color(0xFFFEF3C7))
        val indigo = Accent(Color(0xFF4F46E5), Color(0xFFEEF2FF))
        val violet = Accent(Color(0xFF7C3AED), Color(0xFFEDE9FE))
        val sky = Accent(Color(0xFF0369A1), Color(0xFFE0F2FE))
        val green = Accent(Color(0xFF047857), Color(0xFFD1FAE5))
        val orange = Accent(Color(0xFFC2410C), Color(0xFFFFEDD5))
        val gray = Accent(Palette.inkSecondary, Palette.muted)
    }
}

/** A 4 dp grid. */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    /** The smallest side of anything that can be tapped. */
    val touch = 48.dp
}

/** The widest a column of content grows, so lines stay readable. */
object ContentWidth {
    val reading = 600.dp
    val page = 680.dp
    val twoPanes = 1040.dp
}

val CardShape = RoundedCornerShape(12.dp)
val TileShape = RoundedCornerShape(8.dp)

private val scheme = lightColorScheme(
    primary = Palette.teal,
    onPrimary = Color.White,
    primaryContainer = Palette.tealContainer,
    onPrimaryContainer = Palette.tealDark,
    secondary = Palette.teal,
    onSecondary = Color.White,
    secondaryContainer = Palette.tealContainer,
    onSecondaryContainer = Palette.tealDark,
    tertiary = Accent.coral.color,
    onTertiary = Color.White,
    tertiaryContainer = Accent.coral.container,
    onTertiaryContainer = Accent.coral.color,
    background = Palette.screen,
    onBackground = Palette.ink,
    surface = Palette.screen,
    onSurface = Palette.ink,
    surfaceVariant = Palette.muted,
    onSurfaceVariant = Palette.inkSecondary,
    surfaceTint = Palette.teal,
    surfaceBright = Color.White,
    surfaceDim = Palette.line,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Palette.screen,
    surfaceContainer = Palette.muted,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Palette.line,
    inverseSurface = Palette.ink,
    inverseOnSurface = Palette.screen,
    inversePrimary = Palette.tealContainer,
    outline = Color(0xFF6F7979),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Accent.red.container,
    onErrorContainer = Accent.red.color,
    scrim = Color.Black,
)

@Composable
fun ElevaTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    // The phone's setting for more contrast, from Android 14
    val hasHighContrast = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            context.getSystemService(UiModeManager::class.java).contrast >= 0.5f
    }
    val colors = if (hasHighContrast) scheme.copy(outlineVariant = scheme.outline, onSurfaceVariant = Color(0xFF374151)) else scheme
    MaterialTheme(colors, content = content)
}

/** Material's outlined card: white, with a thin line and no shadow. */
@Composable
fun Modifier.card(shape: Shape = CardShape): Modifier =
    clip(shape).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)

/**
 * The one look of a selected option in every picker: teal, never the colour of
 * the kind of entry. The border is always there, so nothing moves.
 */
@Composable
fun Modifier.optionTile(isSelected: Boolean, shape: Shape = CardShape): Modifier = clip(shape)
    .background(if (isSelected) Palette.tealContainer else Color.White)
    .border(2.dp, if (isSelected) Palette.teal else MaterialTheme.colorScheme.outlineVariant, shape)
