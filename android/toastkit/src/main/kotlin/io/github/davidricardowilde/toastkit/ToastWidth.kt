package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How wide toast cards are drawn, measured against the width available inside the safe
 * area. `Fraction(1f)` means "as wide as the safe area allows", which is the maximum: a
 * [Fixed] width larger than that is clamped down rather than allowed to overflow.
 */
@Immutable
public sealed interface ToastWidth {

    /** A share of the available width, clamped to `0..1`. */
    public data class Fraction(val value: Float) : ToastWidth

    /** A fixed width, clamped to the available width. */
    public data class Fixed(val width: Dp) : ToastWidth

    /**
     * Resolves to a concrete width. Returns zero for a non-positive container. Very small
     * values are honoured rather than floored.
     */
    public fun resolved(available: Dp): Dp {
        if (available <= 0.dp) return 0.dp
        return when (this) {
            is Fraction -> if (value.isFinite()) available * value.coerceIn(0f, 1f) else available
            is Fixed -> if (width.value.isFinite()) width.coerceIn(0.dp, available) else available
        }
    }

    public companion object {
        /**
         * Wide enough to hold two lines of message text comfortably, narrow enough that the
         * card still reads as an overlay rather than a bar.
         */
        public val Default: ToastWidth = Fraction(0.6f)
    }
}
