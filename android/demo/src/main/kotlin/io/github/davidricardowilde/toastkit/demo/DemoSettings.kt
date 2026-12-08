package io.github.davidricardowilde.toastkit.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.davidricardowilde.toastkit.ToastMetrics
import io.github.davidricardowilde.toastkit.ToastPlacement
import io.github.davidricardowilde.toastkit.ToastRemoval
import io.github.davidricardowilde.toastkit.ToastRemovalDirection

/** Which `ToastStyle` the demo draws its cards with. */
enum class StyleChoice(val label: String) { Glass("Glass"), Plain("Plain"), Custom("Custom") }

/** Which `ToastTheme` the demo applies. */
enum class ThemeChoice(val label: String) { Standard("Standard"), Brand("Brand") }

/** Which `ToastMetrics` preset the demo applies. */
enum class SizeChoice(val label: String, val metrics: ToastMetrics) {
    Compact("Compact", ToastMetrics.Compact),
    Regular("Regular", ToastMetrics.Regular),
    Large("Large", ToastMetrics.Large),
}

/** Which `ToastRemoval` style the demo uses by default. */
enum class RemovalChoice(val label: String) {
    Fade("Fade"), Slide("Slide"), Trail("Trail");

    fun removal(direction: ToastRemovalDirection): ToastRemoval = when (this) {
        Fade -> ToastRemoval.Fade
        Slide -> ToastRemoval.slide(direction)
        Trail -> ToastRemoval.trail(direction)
    }
}

/** Which `ToastRemovalDirection` slides and trails travel in. */
enum class DirectionChoice(val label: String, val direction: ToastRemovalDirection) {
    TowardAnchor("Toward edge", ToastRemovalDirection.TowardAnchor),
    AwayFromAnchor("Away from edge", ToastRemovalDirection.AwayFromAnchor),
    Top("Up", ToastRemovalDirection.Top),
    Bottom("Down", ToastRemovalDirection.Bottom),
    Leading("Leading", ToastRemovalDirection.Leading),
    Trailing("Trailing", ToastRemovalDirection.Trailing),
    UpRight("Up and right", ToastRemovalDirection.degrees(-45.0)),
}

/** Everything the demo's controls change, shared by every tab. */
class DemoSettings {
    var style by mutableStateOf(StyleChoice.Glass)
    var theme by mutableStateOf(ThemeChoice.Standard)
    var size by mutableStateOf(SizeChoice.Regular)
    var placement by mutableStateOf(ToastPlacement.Bottom)
    var removal by mutableStateOf(RemovalChoice.Fade)
    var direction by mutableStateOf(DirectionChoice.TowardAnchor)

    /** Shows the track from a swipe's first movement rather than only after a hold. */
    var immediateSwipeHints by mutableStateOf(false)

    /** Every action run on a toast, newest last, as reported by `onToastAction`. */
    val recentActions = mutableStateListOf<String>()
}
