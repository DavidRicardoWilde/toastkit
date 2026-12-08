package io.github.davidricardowilde.toastkit

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * How big toast cards are drawn.
 *
 * Metrics own *size*: width, padding, type, the glyph chip, corner radius, line limits and
 * the scale of the long-press track. A [ToastTheme] owns identity and a [ToastStyle] owns
 * drawing, so the three combine freely. Three presets ship:
 *
 * ```kotlin
 * Toasts(toasts, metrics = ToastMetrics.Compact) { MyScreen() }
 * ```
 *
 * Build your own with the constructor; every parameter defaults to its [Regular] value:
 *
 * ```kotlin
 * ToastMetrics(width = ToastWidth.Fraction(0.8f), cornerRadius = 12.dp, messageLineLimit = 3)
 * ```
 *
 * Where each setting wins: an explicit `width` given to the stack beats [width], which
 * beats the default of 60% of the safe area. A font, padding or corner radius set
 * explicitly on a [ToastTheme] beats the metrics'. Each buried card peeks out by the
 * average of the top and bottom [contentPadding].
 *
 * @property maximumFontScale The largest font scale toast content grows to. Larger system
 *   font sizes draw as this one, so a card stays a toast rather than filling the screen.
 * @property actionTrackScale Scales the long-press track so a larger card still fits. The
 *   distance a finger travels to arm an action does not scale.
 * @property progressDetailLineLimit The most lines a progress card's detail line takes. 0
 *   hides the line, leaving the percentage alone. `null` for no limit.
 */
@Immutable
public data class ToastMetrics(
    val width: ToastWidth? = null,
    val contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    val titleFont: TextStyle = callout.copy(fontWeight = FontWeight.Medium),
    val messageFont: TextStyle = footnote,
    /** Side of the glyph chip before the font scale grows it. */
    val glyphSide: Dp = 30.dp,
    val glyphSpacing: Dp = 12.dp,
    val textSpacing: Dp = 3.dp,
    val cornerRadius: Dp = 22.dp,
    val titleLineLimit: Int? = 2,
    val messageLineLimit: Int? = 2,
    val actionTrackScale: Float = 1f,
    val actionTitleFont: TextStyle = caption.copy(fontWeight = FontWeight.Bold),
    val actionSubtitleFont: TextStyle = caption2.copy(fontWeight = FontWeight.Medium),
    val maximumFontScale: Float = 1.6f,
    val progressBarHeight: Dp = 4.dp,
    val progressSpacing: Dp = 8.dp,
    val progressTitleLineLimit: Int? = 1,
    val progressDetailLineLimit: Int? = 1,
    /** Side of the Cancel and Retry buttons before the minimum touch target is applied. */
    val progressButtonSide: Dp = 28.dp,
) {
    /** How far each buried card peeks past the one in front: the average of the top and bottom padding. */
    internal val stackPeek: Dp
        get() = (contentPadding.calculateTopPadding() + contentPadding.calculateBottomPadding()) / 2

    /** The width to draw cards at: the explicit one, else this metrics' width, else the default. */
    internal fun resolvedWidth(explicit: ToastWidth?): ToastWidth = explicit ?: width ?: ToastWidth.Default

    /** These metrics with the values [theme] sets explicitly laid over them. */
    internal fun resolved(theme: ToastTheme): ToastMetrics = copy(
        titleFont = theme.explicitTitleFont ?: titleFont,
        messageFont = theme.explicitMessageFont ?: messageFont,
        cornerRadius = theme.explicitCornerRadius ?: cornerRadius,
        contentPadding = theme.explicitContentPadding ?: contentPadding,
    )

    public companion object {
        // The type ramp the presets draw from, matching the SwiftUI text styles at their
        // default size.
        internal val body = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
        internal val callout = TextStyle(fontSize = 16.sp, lineHeight = 21.sp)
        internal val subheadline = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
        internal val footnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
        internal val caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
        internal val caption2 = TextStyle(fontSize = 11.sp, lineHeight = 13.sp)

        /** Smaller type, tighter padding and a narrower card. */
        public val Compact: ToastMetrics = ToastMetrics(
            width = ToastWidth.Fraction(0.5f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            titleFont = footnote.copy(fontWeight = FontWeight.Medium),
            messageFont = caption,
            glyphSide = 24.dp,
            glyphSpacing = 8.dp,
            textSpacing = 2.dp,
            cornerRadius = 16.dp,
            titleLineLimit = 2,
            messageLineLimit = 2,
            actionTrackScale = 0.8f,
            actionTitleFont = caption2.copy(fontWeight = FontWeight.Bold),
            actionSubtitleFont = caption2.copy(fontWeight = FontWeight.Medium),
            progressBarHeight = 3.dp,
            progressTitleLineLimit = 1,
            progressDetailLineLimit = 1,
        )

        /** The kit's standard size, and the default. */
        public val Regular: ToastMetrics = ToastMetrics()

        /** Larger type, roomier padding and a wider card. */
        public val Large: ToastMetrics = ToastMetrics(
            width = ToastWidth.Fraction(0.8f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
            titleFont = body.copy(fontWeight = FontWeight.SemiBold),
            messageFont = subheadline,
            glyphSide = 38.dp,
            glyphSpacing = 14.dp,
            textSpacing = 4.dp,
            cornerRadius = 28.dp,
            titleLineLimit = 3,
            messageLineLimit = 4,
            actionTrackScale = 1.35f,
            actionTitleFont = footnote.copy(fontWeight = FontWeight.Bold),
            actionSubtitleFont = caption.copy(fontWeight = FontWeight.Medium),
            progressBarHeight = 6.dp,
            progressTitleLineLimit = 2,
            progressDetailLineLimit = 1,
        )
    }
}
