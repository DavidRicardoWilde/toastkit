package io.github.davidricardowilde.toastkit

import android.app.UiModeManager
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * When a toast shows what swiping it will do.
 *
 * A toast with swipe actions can be lifted onto a track that lays its actions out at the
 * ends (icon, title and subtitle), so the user reads them before letting go. This setting
 * decides what lifts it: a hold, or the swipe itself.
 *
 * Whichever is set, TalkBack offers every action by name, and a card outside a
 * [ToastStack], which has no room for a track, swipes as with [AfterHold].
 */
public enum class ToastSwipeHints {
    /**
     * A swipe acts straight away: past 88 dp, or on a flick, the card flies off and runs
     * that side's action. Pressing and holding for about half a second lifts the card onto
     * the track first. The default.
     */
    AfterHold,

    /**
     * The card lifts onto the track as soon as it moves 8 dp, so both actions show from the
     * first moment of a swipe. Carried 64 dp toward an end, or flicked toward it, the card
     * runs that end's action when let go; anywhere short of that it settles back.
     */
    Immediate,
}

/** Observes every action run on a toast. See [ToastEnvironment]'s `onToastAction`. */
public fun interface ToastActionObserver {
    public fun onAction(toast: ToastMessage, action: ToastAction)
}

/** The [ToastStyle] cards below this point are drawn with. [GlassToastStyle] by default. */
public val LocalToastStyle: androidx.compose.runtime.ProvidableCompositionLocal<ToastStyle> =
    staticCompositionLocalOf { GlassToastStyle }

/** The [ToastTheme] in effect. [ToastTheme.Standard] by default. */
public val LocalToastTheme: androidx.compose.runtime.ProvidableCompositionLocal<ToastTheme> =
    staticCompositionLocalOf { ToastTheme.Standard }

/** The [ToastMetrics] in effect. [ToastMetrics.Regular] by default. */
public val LocalToastMetrics: androidx.compose.runtime.ProvidableCompositionLocal<ToastMetrics> =
    staticCompositionLocalOf { ToastMetrics.Regular }

/** When toasts show their swipe actions. [ToastSwipeHints.AfterHold] by default. */
public val LocalToastSwipeHints: androidx.compose.runtime.ProvidableCompositionLocal<ToastSwipeHints> =
    staticCompositionLocalOf { ToastSwipeHints.AfterHold }

/** How cards leave when the call that removes them does not say. [ToastRemoval.Fade] by default. */
public val LocalToastRemoval: androidx.compose.runtime.ProvidableCompositionLocal<ToastRemoval> =
    staticCompositionLocalOf { ToastRemoval.Fade }

/** Observes every action chosen on a toast below this point. `null` by default. */
public val LocalToastActionObserver: androidx.compose.runtime.ProvidableCompositionLocal<ToastActionObserver?> =
    staticCompositionLocalOf { null }

/**
 * Sets how toasts below this point look and behave: the Compose counterpart of SwiftUI's
 * `.toastStyle(_:)`, `.toastTheme(_:)`, `.toastMetrics(_:)`, `.toastSwipeHints(_:)`,
 * `.toastRemoval(_:)` and `.onToastAction(perform:)`.
 *
 * ```kotlin
 * ToastEnvironment(
 *     metrics = ToastMetrics.Compact,
 *     removal = ToastRemoval.trail(),
 *     onToastAction = { toast, action -> analytics.log(action.id) },
 * ) {
 *     Toasts(toasts) { MyScreen() }
 * }
 * ```
 *
 * Every parameter left out keeps the value already in effect.
 *
 * @param onToastAction Runs for every action chosen on a toast (taps, swipes, long-press
 *   choices and TalkBack actions alike), after the action's own handler and before the
 *   toast is dismissed or postponed.
 */
@Composable
public fun ToastEnvironment(
    style: ToastStyle = LocalToastStyle.current,
    theme: ToastTheme = LocalToastTheme.current,
    metrics: ToastMetrics = LocalToastMetrics.current,
    swipeHints: ToastSwipeHints = LocalToastSwipeHints.current,
    removal: ToastRemoval = LocalToastRemoval.current,
    onToastAction: ToastActionObserver? = LocalToastActionObserver.current,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalToastStyle provides style,
        LocalToastTheme provides theme,
        LocalToastMetrics provides metrics,
        LocalToastSwipeHints provides swipeHints,
        LocalToastRemoval provides removal,
        LocalToastActionObserver provides onToastAction,
        content = content,
    )
}

// What the stack tells its cards.

/** The widths a card needs to lay out its track, in dp: its own, and the stack's. */
@Immutable
internal data class ToastTrackLayout(val cardWidth: Float, val availableWidth: Float)

internal val LocalToastPlacement = staticCompositionLocalOf { ToastPlacement.Bottom }

/** `null` outside a stack, which leaves a card without room for its track. */
internal val LocalToastTrackLayout = compositionLocalOf<ToastTrackLayout?> { null }

/** Where each card is being dragged, read once if a batch removes one mid-drag. */
internal class ToastDragPoseRegistry {
    private val poses = HashMap<String, ToastDragPose>()

    fun set(pose: ToastDragPose, id: String) {
        poses[id] = pose
    }

    fun clear(id: String) {
        poses.remove(id)
    }

    fun pose(id: String): ToastDragPose = poses[id] ?: ToastDragPose.Rest
}

internal val LocalToastDragPoses = staticCompositionLocalOf<ToastDragPoseRegistry?> { null }

// The system's accessibility settings, as the kit reads them.

/**
 * @property reduceMotion Animations are turned off in the system settings (the animator
 *   duration scale is 0), Android's nearest match to Reduce Motion.
 * @property increaseContrast The system contrast is raised (Android 14 and later).
 * @property reduceTransparency Android has no such setting; kept so the drawing code reads
 *   like the SwiftUI kit's, and so a test or host can force the opaque look.
 */
@Immutable
internal data class ToastAccessibility(
    val reduceMotion: Boolean = false,
    val increaseContrast: Boolean = false,
    val reduceTransparency: Boolean = false,
)

internal val LocalToastAccessibilityOverride = staticCompositionLocalOf<ToastAccessibility?> { null }

@Composable
internal fun rememberToastAccessibility(): ToastAccessibility {
    LocalToastAccessibilityOverride.current?.let { return it }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) {
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        val contrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { context.getSystemService(UiModeManager::class.java)?.contrast ?: 0f }.getOrDefault(0f)
        } else {
            0f
        }
        ToastAccessibility(reduceMotion = scale == 0f, increaseContrast = contrast >= 0.5f)
    }
}
