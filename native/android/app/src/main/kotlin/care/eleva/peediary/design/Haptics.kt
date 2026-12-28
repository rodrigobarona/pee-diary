package care.eleva.peediary.design

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * One meaning each. Nothing plays for navigation or for opening a sheet. They
 * follow the phone's own setting for touch feedback.
 */
class Haptics(private val view: View) {
    /** A value changed in a picker or a scale. */
    fun selection() = play(HapticFeedbackConstantsCompat.SEGMENT_TICK)
    fun toggle(isOn: Boolean) = play(if (isOn) HapticFeedbackConstantsCompat.TOGGLE_ON else HapticFeedbackConstantsCompat.TOGGLE_OFF)
    /** Something was saved. */
    fun success() = play(HapticFeedbackConstantsCompat.CONFIRM)
    /** Something was deleted. */
    fun warning() = play(HapticFeedbackConstantsCompat.REJECT)

    private fun play(effect: Int) { ViewCompat.performHapticFeedback(view, effect) }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
