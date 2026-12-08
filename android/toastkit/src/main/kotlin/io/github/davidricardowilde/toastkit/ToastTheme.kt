package io.github.davidricardowilde.toastkit

import android.os.Build
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Design tokens for the default [GlassToastStyle], and the motion every style shares.
 *
 * This is the seam for adopting a design system without writing a style. The kit owns
 * *proportion* (how far a buried card peeks, how much of the tint becomes a wash, how the
 * edge gradient falls off) and the host owns *identity*: which colours, which type, which
 * curves.
 *
 * ```kotlin
 * Toasts(
 *     toasts,
 *     theme = ToastTheme(
 *         titleFont = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
 *         tint = ToastTheme.statusTint(warning = Brand.Warning, error = Brand.Danger, notification = Brand.Accent),
 *         cornerRadius = 16.dp,
 *     ),
 * ) { MyScreen() }
 * ```
 *
 * Every colour left [Color.Unspecified] follows the system's light or dark appearance.
 * Surfaces and content are read by [GlassToastStyle] only; a custom [ToastStyle] is free to
 * ignore them. Sizes come from [ToastMetrics]; a font, corner radius or padding set here
 * wins over the metrics'. [edgeInset], the motions, [actionTint], [actionFadeStart] and
 * [feedback] apply whatever the style.
 *
 * @property material The translucent layer at the back of the card. Compose cannot blur
 *   what is behind an overlay, so this is a nearly opaque pane rather than frosted glass.
 * @property surfaceFill Neutral fill between the material and the status wash.
 * @property opaqueSurfaceFill Substituted for both of the above when transparency is reduced.
 * @property borderSubtle Border colour when increased contrast rules out the gradient edge.
 * @property tint The hue for a status. The kit derives the wash, edge, glyph chip and glow
 *   from it at fixed opacities.
 * @property edgeInset Gap between the stack and the edge it hangs from.
 * @property stackMotion Cards entering, leaving and re-stacking.
 * @property flingMotion The swipe-out flight. Its duration also times the deferred action.
 * @property snapBackMotion Snap-back when a drag does not cross the threshold.
 * @property actionTint The hue of an action's end of the track.
 * @property liftedMaterial The thinner pane a card turns to while it rides the action track.
 * @property actionFadeStart How far in from each end an action's colour stays solid before
 *   fading to nothing at the centre, as a share of the way to the centre.
 * @property feedback Haptic played when a toast becomes topmost. `null` for silence.
 */
@Immutable
public class ToastTheme(
    public val material: Color = Color.Unspecified,
    public val surfaceFill: Color = Color.Unspecified,
    public val opaqueSurfaceFill: Color = Color.Unspecified,
    public val borderSubtle: Color = Color.Unspecified,
    public val textPrimary: Color = Color.Unspecified,
    public val textSecondary: Color = Color.Unspecified,
    titleFont: TextStyle? = null,
    messageFont: TextStyle? = null,
    public val tint: (ToastStatus) -> Color = standardTint,
    cornerRadius: Dp? = null,
    contentPadding: PaddingValues? = null,
    public val edgeInset: Dp = 8.dp,
    public val shadow: Shadow = Shadow(color = Color.Black.copy(alpha = 0.12f), radius = 28.dp, y = 12.dp),
    public val stackMotion: Motion = Motion(380.milliseconds, bounce = 0.28f),
    public val flingMotion: Motion = Motion(220.milliseconds, bounce = 0.10f),
    public val snapBackMotion: Motion = Motion(250.milliseconds, bounce = 0.30f),
    public val actionTint: (ToastAction.Role) -> Color = standardActionTint,
    public val liftedMaterial: Color = Color.Unspecified,
    public val actionFadeStart: Float = 1f / 3f,
    public val feedback: (ToastStatus) -> HapticFeedbackType? = standardFeedback,
) {
    // Whether a size was set, as opposed to defaulted, decides whether it beats the metrics'.
    internal val explicitTitleFont: TextStyle? = titleFont
    internal val explicitMessageFont: TextStyle? = messageFont
    internal val explicitCornerRadius: Dp? = cornerRadius
    internal val explicitContentPadding: PaddingValues? = contentPadding

    /** Set explicitly, this wins over the metrics' title font. */
    public val titleFont: TextStyle get() = explicitTitleFont ?: ToastMetrics.Regular.titleFont

    /** Set explicitly, this wins over the metrics' message font. */
    public val messageFont: TextStyle get() = explicitMessageFont ?: ToastMetrics.Regular.messageFont

    /** Set explicitly, this wins over the metrics' corner radius. */
    public val cornerRadius: Dp get() = explicitCornerRadius ?: ToastMetrics.Regular.cornerRadius

    /** Set explicitly, this wins over the metrics' padding. */
    public val contentPadding: PaddingValues get() = explicitContentPadding ?: ToastMetrics.Regular.contentPadding

    /**
     * A spring, described by numbers rather than by an [AnimationSpec], so the kit can both
     * build the curve *and* know how long it runs.
     */
    @Immutable
    public data class Motion(val duration: Duration, val bounce: Float = 0f) {
        /**
         * The animation for this motion. With animations turned off in the system settings
         * (or [reduceMotion]) the spring becomes an ease of the same length.
         */
        public fun <T> animationSpec(reduceMotion: Boolean): AnimationSpec<T> {
            val millis = duration.inWholeMilliseconds.toInt().coerceAtLeast(1)
            if (reduceMotion || bounce == 0f) return tween(millis, easing = FastOutSlowInEasing)
            val omega = 2 * PI / (millis / 1000.0)
            return spring(dampingRatio = (1f - bounce).coerceIn(0.05f, 1f), stiffness = (omega * omega).toFloat())
        }
    }

    /** A drop shadow. */
    @Immutable
    public data class Shadow(val color: Color, val radius: Dp, val y: Dp)

    public companion object {
        /**
         * The standard tints: system blue for notifications (the device's accent colour on
         * Android 12 and later), orange and red for warnings and errors, and the secondary
         * text colour for normal toasts.
         */
        public val standardTint: (ToastStatus) -> Color = statusTint()

        /**
         * Builds a [tint] from one colour per status, the shape of a design system's
         * semantic palette. Each colour left [Color.Unspecified] keeps its standard value,
         * which follows the system's appearance.
         *
         * `Normal` colours only the glyph. Its surface stays clear and its border neutral
         * whatever the tint.
         */
        public fun statusTint(
            normal: Color = Color.Unspecified,
            warning: Color = Color.Unspecified,
            error: Color = Color.Unspecified,
            notification: Color = Color.Unspecified,
        ): (ToastStatus) -> Color = { status ->
            when (status) {
                ToastStatus.Normal -> normal
                ToastStatus.Warning -> warning
                ToastStatus.Error -> error
                ToastStatus.Notification -> notification
            }
        }

        /** Distinct in lightness as well as hue, so the two ends of the track read apart without colour vision. */
        public val standardActionTint: (ToastAction.Role) -> Color = { Color.Unspecified }

        /** The haptic for each status as it arrives. */
        public val standardFeedback: (ToastStatus) -> HapticFeedbackType? = { status ->
            when (status) {
                ToastStatus.Normal -> HapticFeedbackType.SegmentTick
                ToastStatus.Warning -> HapticFeedbackType.GestureThresholdActivate
                ToastStatus.Error -> HapticFeedbackType.Reject
                ToastStatus.Notification -> HapticFeedbackType.ContextClick
            }
        }

        /**
         * The platform-neutral defaults. Declared last: its default arguments read the
         * values above, which must be initialised first.
         */
        public val Standard: ToastTheme = ToastTheme()
    }
}

/** The theme's colours with every unspecified one filled in for the current appearance. */
@Immutable
internal class ToastPalette(
    val theme: ToastTheme,
    val isDark: Boolean,
    private val accent: Color,
) {
    private fun Color.or(fallback: Color): Color = if (isSpecified()) this else fallback
    private fun Color.isSpecified(): Boolean = this != Color.Unspecified

    val textPrimary: Color = theme.textPrimary.or(if (isDark) Color.White else Color.Black)
    val textSecondary: Color = theme.textSecondary.or(
        if (isDark) Color(0x99EBEBF5) else Color(0x993C3C43),
    )
    val material: Color = theme.material.or(if (isDark) Color(0xEB2A2A2D) else Color(0xEBF8F8FA))
    val surfaceFill: Color = theme.surfaceFill.or(textPrimary.copy(alpha = 0.04f))
    val opaqueSurfaceFill: Color = theme.opaqueSurfaceFill.or(if (isDark) Color(0xFF1C1C1E) else Color.White)
    val borderSubtle: Color = theme.borderSubtle.or(textPrimary.copy(alpha = 0.25f))
    val liftedMaterial: Color = theme.liftedMaterial.or(if (isDark) Color(0x992A2A2D) else Color(0x99FFFFFF))

    fun tint(status: ToastStatus): Color = theme.tint(status).or(
        when (status) {
            ToastStatus.Normal -> textSecondary
            ToastStatus.Warning -> if (isDark) Color(0xFFFF9F0A) else Color(0xFFFF9500)
            ToastStatus.Error -> if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
            ToastStatus.Notification -> accent
        },
    )

    fun actionTint(role: ToastAction.Role): Color = theme.actionTint(role).or(
        when (role) {
            ToastAction.Role.Destructive -> if (isDark) Color(0xFFFF453A) else Color(0xFFFF3B30)
            ToastAction.Role.Standard -> if (isDark) Color(0xFF5E5CE6) else Color(0xFF5856D6)
            ToastAction.Role.Subdued -> Color(0xFF8E8E93)
        },
    )

    // Status → presentation: one hue per status, derived at fixed opacities.

    /** Hue laid over the neutral fill. `Normal` is deliberately clear. */
    fun surfaceWash(status: ToastStatus): Color = when (status) {
        ToastStatus.Normal -> Color.Transparent
        ToastStatus.Warning, ToastStatus.Error -> tint(status).copy(alpha = 0.16f)
        ToastStatus.Notification -> tint(status).copy(alpha = 0.14f)
    }

    /** Far end of the edge gradient; the near end stays white, the specular highlight. */
    fun edgeTint(status: ToastStatus): Color =
        if (status == ToastStatus.Normal) Color.White.copy(alpha = 0.10f) else tint(status).copy(alpha = 0.45f)

    /** Border under increased contrast, where the gradient edge is dropped. */
    fun contrastBorder(status: ToastStatus): Color = if (status == ToastStatus.Normal) borderSubtle else tint(status)

    /** Coloured halo under the card. Clear for `Normal`. */
    fun glow(status: ToastStatus): Color =
        if (status == ToastStatus.Normal) Color.Transparent else tint(status).copy(alpha = 0.30f)
}

/** The palette for [theme] in the current appearance. */
@Composable
@ReadOnlyComposable
internal fun rememberToastPalette(theme: ToastTheme): ToastPalette {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val accent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Color(context.getColor(if (isDark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600))
    } else if (isDark) {
        Color(0xFF0A84FF)
    } else {
        Color(0xFF007AFF)
    }
    return ToastPalette(theme, isDark, accent)
}
