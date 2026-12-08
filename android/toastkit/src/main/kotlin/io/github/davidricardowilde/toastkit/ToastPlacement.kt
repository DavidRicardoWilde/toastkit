package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Immutable

/**
 * Where on the screen a stack of toasts appears.
 *
 * A stack hangs from its edge: the newest card sits closest to it and older ones recede
 * inward. At the bottom it sits above the navigation bar and anything marked with
 * [Modifier.toastObstruction][toastObstruction].
 */
@Immutable
public class ToastPlacement private constructor(internal val anchor: Anchor) {

    internal enum class Anchor { Top, Bottom }

    /** Sign applied to the per-depth peek offset. */
    internal val peekSign: Float get() = if (anchor == Anchor.Top) 1f else -1f

    /**
     * +1 when the stack's edge is below it, -1 when above: the swipe's curve and the
     * long-press track both bend toward the edge.
     */
    internal val curve: Float get() = if (anchor == Anchor.Bottom) 1f else -1f

    override fun equals(other: Any?): Boolean = other is ToastPlacement && other.anchor == anchor
    override fun hashCode(): Int = anchor.hashCode()
    override fun toString(): String = "ToastPlacement.${anchor.name}"

    public companion object {
        /** Hangs from the top of the safe area, below the status bar. */
        public val Top: ToastPlacement = ToastPlacement(Anchor.Top)

        /** Sits on the bottom of the safe area, above the navigation bar. The default. */
        public val Bottom: ToastPlacement = ToastPlacement(Anchor.Bottom)
    }
}
