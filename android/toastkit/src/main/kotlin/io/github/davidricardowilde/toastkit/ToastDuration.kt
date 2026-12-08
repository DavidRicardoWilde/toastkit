package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * How long a toast stays up once it is the topmost card.
 *
 * The countdown only runs for the card in front, and it pauses while a finger is on the
 * stack or the app is in the background; see [ToastCenter]. A duration therefore means
 * "time being seen", not time since the toast was presented.
 *
 * ```kotlin
 * ToastMessage(title = "Saved")                                       // Automatic
 * ToastMessage(title = "Copied", duration = ToastDuration.seconds(2))
 * ToastMessage(title = "Sync failed", duration = ToastDuration.Indefinite)
 * ```
 */
@Immutable
public sealed interface ToastDuration {

    /** The presenting center's [ToastCenter.defaultDuration]. The default. */
    public data object Automatic : ToastDuration

    /** A fixed length. Zero or less behaves like [Indefinite]. */
    public data class Fixed(val length: Duration) : ToastDuration

    /** No countdown: the toast stays until the user acts on it or code dismisses it. */
    public data object Indefinite : ToastDuration

    /**
     * The countdown, or `null` when the toast waits to be dismissed.
     *
     * @param default What [Automatic] stands for. Zero or less makes automatic toasts wait too.
     */
    public fun resolved(default: Duration): Duration? {
        val length = when (this) {
            Automatic -> default
            is Fixed -> length
            Indefinite -> return null
        }
        return if (length.isFinite() && length.isPositive()) length else null
    }

    public companion object {
        /**
         * Four seconds: long enough to read two lines without rushing, short enough not to
         * linger. What a [ToastCenter] uses for [Automatic] unless told otherwise.
         */
        public val defaultLength: Duration = 4.seconds

        /** A fixed number of seconds. */
        public fun seconds(value: Number): ToastDuration = Fixed(value.toDouble().seconds)
    }
}
