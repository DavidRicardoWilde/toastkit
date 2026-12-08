package io.github.davidricardowilde.toastkit

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The clock and one-shot timer [ToastCenter] runs its countdown on.
 *
 * Injected rather than called directly so tests can drive expiry deterministically instead
 * of sleeping for real seconds. Called on the main thread only.
 */
public interface ToastScheduling {
    /** Now, as the scheduler sees it, on a monotonic clock. Every deadline derives from it. */
    public val now: Duration

    /** Replaces any pending work with [action], to run once after [delay]. */
    public fun schedule(delay: Duration, action: () -> Unit)

    /** Cancels pending work, if any. Safe to call when nothing is scheduled. */
    public fun cancel()
}

/**
 * The production scheduler: a main-thread [Handler] and the elapsed-realtime clock.
 *
 * `schedule` always cancels first, so at most one countdown is ever in flight, which is
 * what makes the "only the topmost toast is timed" rule hold even when toasts arrive
 * faster than they expire.
 */
public class ToastHandlerScheduler : ToastScheduling {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    override val now: Duration get() = SystemClock.elapsedRealtime().milliseconds

    override fun schedule(delay: Duration, action: () -> Unit) {
        cancel()
        val runnable = Runnable {
            pending = null
            action()
        }
        pending = runnable
        handler.postDelayed(runnable, delay.inWholeMilliseconds.coerceAtLeast(0))
    }

    override fun cancel() {
        pending?.let(handler::removeCallbacks)
        pending = null
    }
}

/**
 * How work reaches the main thread: progress reports from any thread, and the few
 * follow-ups the center queues for itself. Swapped for a fake in tests.
 */
internal interface ToastMainThread {
    fun post(action: () -> Unit)
    fun postDelayed(delay: Duration, action: () -> Unit)
}

internal object AndroidMainThread : ToastMainThread {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    override fun post(action: () -> Unit) {
        handler.post(action)
    }

    override fun postDelayed(delay: Duration, action: () -> Unit) {
        handler.postDelayed(action, delay.inWholeMilliseconds.coerceAtLeast(0))
    }
}
