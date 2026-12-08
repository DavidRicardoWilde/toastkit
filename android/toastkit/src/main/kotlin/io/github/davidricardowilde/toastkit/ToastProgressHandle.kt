package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import java.lang.ref.WeakReference

/**
 * The app's grip on one progress toast.
 *
 * ```kotlin
 * val handle = toasts.track(title = "Syncing")
 * handle.update(ToastProgress.fraction(0.4))
 * handle.succeed()
 * ```
 *
 * A handle reports a toast's progress and outcome, and mirrors its state as Compose state
 * for the app to read. Make exactly one outcome call ([succeed], [fail] or a cancel); calls
 * after the first outcome are ignored. Call it on the main thread; from other threads, use
 * a [ToastProgressReporter].
 */
@Stable
public class ToastProgressHandle internal constructor(
    public val id: String,
    /** Names the run this handle belongs to. A handle from an earlier run of the same id is stale. */
    internal val serial: Int,
    center: ToastCenter,
    phase: ToastProgressPhase,
) {
    private val center = WeakReference(center)

    /** Where the work is. While it runs, the payload is the latest progress. */
    public var phase: ToastProgressPhase by mutableStateOf(phase)
        internal set

    /** True once Cancel was requested by the user, by code, or by cancelling the job. */
    public var isCancellationRequested: Boolean by mutableStateOf(false)
        internal set

    /** False while the card is hidden: swiped away, dismissed or pushed out. The work continues. */
    public var isVisible: Boolean by mutableStateOf(true)
        internal set

    /** Shows [progress]. Ignored once the work has an outcome, or while cancelling. */
    public fun update(progress: ToastProgress) {
        center.get()?.applyProgress(id, serial, progress)
    }

    /** Shows a bar at [fraction], or an indeterminate one for `null`. */
    public fun update(fraction: Double?) {
        update(ToastProgress(fraction = fraction))
    }

    /**
     * Changes the words on the card, for something like "Waiting for network…". A `null`
     * [title] or [message] leaves that line alone; pass `removesMessage = true` to take
     * the message away.
     */
    public fun update(title: String? = null, message: String? = null, removesMessage: Boolean = false) {
        center.get()?.applyCopy(id, serial, title, ToastMessageChange.of(message, removesMessage))
    }

    /** The work finished. The card turns into the result where it stands. */
    public fun succeed(result: ToastProgressResult = ToastProgressResult()) {
        center.get()?.finishProgressSucceeding(id, serial, result)
    }

    /**
     * The work failed. The card turns into an error where it stands, with Retry when a
     * [retry] lambda is given.
     *
     * Tapping Retry runs [retry], then removes the card unless the same id was tracked again
     * by then. Start the new run inside the lambda, passing the same id to
     * [ToastCenter.track] or [ToastCenter.withProgress].
     */
    public fun fail(result: ToastProgressResult = ToastProgressResult(), retry: (() -> Unit)? = null) {
        center.get()?.finishProgressFailing(id, serial, result, retry)
    }

    /** Asks the work to stop, the same way the Cancel button does. The card shows "Cancelling…" until the work ends. */
    public fun cancel() {
        center.get()?.requestCancel(id, serial)
    }

    /**
     * Reports that the work has stopped after a cancel. Needed only when the cancel route
     * is a bare `onCancel` lambda: cancelling a job given to [cancels] finishes by itself.
     */
    public fun finishCancelled() {
        center.get()?.finishProgressCancelled(id, serial)
    }

    /** Makes Cancel (the button or [cancel]) cancel [job], and finishes the cancel when the job ends. */
    public fun cancels(job: Job) {
        val center = center.get() ?: return
        center.setCancelRoute(id, serial) { job.cancel() }
        job.invokeOnCompletion {
            center.mainThread.post { center.progressTaskEnded(id, serial) }
        }
    }
}

/** A change to a toast's message: keep it, or set it (to text or to nothing). */
internal sealed interface ToastMessageChange {
    data object Keep : ToastMessageChange
    data class Set(val message: String?) : ToastMessageChange

    companion object {
        fun of(message: String?, removes: Boolean): ToastMessageChange = when {
            removes -> Set(null)
            message != null -> Set(message)
            else -> Keep
        }
    }
}

/**
 * The mailbox between work on any thread and the main thread.
 *
 * Writers store the latest value under a lock and schedule *one* main-thread delivery if
 * none is pending. A loop reporting ten thousand times a second therefore costs at most one
 * write to the center per main-thread turn, and the last value always lands.
 */
internal class ToastProgressInbox(private val mainThread: ToastMainThread) {

    enum class Outcome { Finished, Cancelled }

    data class Batch(
        val progress: ToastProgress? = null,
        val title: String? = null,
        val message: ToastMessageChange = ToastMessageChange.Keep,
        val outcome: Outcome? = null,
    )

    private val lock = Any()
    private var batch = Batch()
    private var hasData = false
    private var hopPending = false
    private var isClosed = false

    private var center: WeakReference<ToastCenter>? = null
    private var id = ""
    private var serial = 0
    private var isBound = false

    fun post(progress: ToastProgress) {
        synchronized(lock) {
            if (isClosed) return
            batch = batch.copy(progress = progress)
            noteData()
        }
    }

    fun post(title: String?, message: ToastMessageChange) {
        synchronized(lock) {
            if (isClosed) return
            batch = batch.copy(
                title = title ?: batch.title,
                message = if (message == ToastMessageChange.Keep) batch.message else message,
            )
            noteData()
        }
    }

    fun post(outcome: Outcome) {
        synchronized(lock) {
            if (isClosed) return
            // A cancel wins over a finish that arrives in the same turn.
            if (batch.outcome != Outcome.Cancelled) batch = batch.copy(outcome = outcome)
            noteData()
        }
    }

    /** Points deliveries at a card. Anything posted before this is delivered now. */
    fun bind(center: ToastCenter, id: String, serial: Int) {
        synchronized(lock) {
            this.center = WeakReference(center)
            this.id = id
            this.serial = serial
            isBound = true
            if (hasData) scheduleHop()
        }
    }

    /** Drops anything not yet delivered, and everything posted from now on. */
    fun close() {
        synchronized(lock) {
            isClosed = true
            batch = Batch()
            hasData = false
        }
    }

    private fun noteData() {
        hasData = true
        if (isBound) scheduleHop()
    }

    private fun scheduleHop() {
        if (hopPending) return
        hopPending = true
        mainThread.post { deliver() }
    }

    private fun deliver() {
        val delivery = synchronized(lock) {
            hopPending = false
            val target = center?.get()
            if (isClosed || !hasData || target == null) return
            val pending = batch
            batch = Batch()
            hasData = false
            Triple(pending, target, id to serial)
        }
        val (pending, target, key) = delivery
        target.receive(pending, key.first, key.second)
    }
}

/**
 * Reports progress from the work itself, from any thread.
 *
 * ```kotlin
 * toasts.withProgress(title = "Uploading") { report ->
 *     upload.bytesSent.collect { sent -> report(ToastProgress.bytes(sent, of = total)) }
 * }
 * ```
 *
 * Updates coalesce: only the latest value of a burst reaches the card, so reporting as
 * often as the work likes costs the main thread next to nothing.
 */
public class ToastProgressReporter internal constructor(private val inbox: ToastProgressInbox) {

    /** Shows [progress]. */
    public operator fun invoke(progress: ToastProgress) {
        inbox.post(progress)
    }

    /** Shows a bar at [fraction], or an indeterminate one for `null`. */
    public operator fun invoke(fraction: Double?) {
        inbox.post(ToastProgress(fraction = fraction))
    }

    /**
     * Changes the words on the card. A `null` [title] or [message] leaves that line alone;
     * pass `removesMessage = true` to take the message away.
     */
    public fun update(title: String? = null, message: String? = null, removesMessage: Boolean = false) {
        inbox.post(title, ToastMessageChange.of(message, removesMessage))
    }
}
