package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.lang.ref.WeakReference
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

/**
 * The live state of one progress card, observed on its own. Ticks write here and nowhere
 * else, so only the card that reads a cell recomposes when its value moves.
 */
@Stable
internal class ToastProgressCell(value: ToastProgress) {
    var value: ToastProgress by mutableStateOf(value)
    var canCancel: Boolean by mutableStateOf(false)
    var canRetry: Boolean by mutableStateOf(false)
    var confirmsCancel: Boolean by mutableStateOf(false)
}

/** The cells of the cards in a center, by toast id. */
internal class ToastProgressStore {
    val cells = mutableStateMapOf<String, ToastProgressCell>()

    fun cell(id: String, initial: ToastProgress): ToastProgressCell =
        cells.getOrPut(id) { ToastProgressCell(initial) }

    fun remove(id: String) {
        cells.remove(id)
    }
}

/** Everything the center remembers about one tracked toast. */
internal data class ToastProgressRecord(
    val serial: Int,
    var phase: ToastProgressPhase,
    var progress: ToastProgress,
    var options: ToastProgressOptions,
    var cancelRoute: (() -> Unit)?,
    var retry: (() -> Unit)? = null,
    var isRetrying: Boolean = false,
    var isCancellationRequested: Boolean = false,
    var handle: WeakReference<ToastProgressHandle>? = null,
    /** The card is out of the stack while the work goes on. */
    var isHidden: Boolean = false,
    /** The toast as last drawn, for bringing a hidden card back. */
    var lastMessage: ToastMessage,
    var cancellingSince: Duration? = null,
    var milestones: ToastProgressMilestones,
    var inbox: ToastProgressInbox?,
)

/** A line for the stack to speak. The serial makes two equal lines both heard. */
internal data class ToastProgressAnnouncement(val text: String, val isUrgent: Boolean, val serial: Int)

/** How a card ended in place, for the haptic. */
internal data class ToastProgressOutcome(val status: ToastStatus, val serial: Int)

private const val TAG = "ToastKit"

// region Tracking

/**
 * Presents a persistent progress toast for work that is still going, and returns the
 * handle that reports on it.
 *
 * ```kotlin
 * val handle = toasts.track(title = "Syncing", group = ToastGroup("sync"))
 * handle.update(ToastProgress.items(3, of = 10))
 * handle.succeed()
 * ```
 *
 * The card is never timed while the work runs. Passing an [id] that is already tracked
 * starts a new run in its place; after a failure that is how Retry resumes the same card.
 *
 * @param onCancel Called when the user cancels. `null` offers no Cancel button, unless
 *   [ToastProgressHandle.cancels] is called later. Call [ToastProgressHandle.finishCancelled]
 *   once the work has stopped.
 */
public fun ToastCenter.track(
    id: String = UUID.randomUUID().toString(),
    title: String,
    message: String? = null,
    icon: ToastIcon? = null,
    progress: ToastProgress = ToastProgress.Indeterminate,
    group: ToastGroup? = null,
    options: ToastProgressOptions = ToastProgressOptions.Default,
    onCancel: (() -> Unit)? = null,
): ToastProgressHandle = startProgress(id, title, message, icon, progress, group, options, onCancel, inbox = null)

/**
 * Runs [operation], showing its progress, and returns its value.
 *
 * ```kotlin
 * val url = toasts.withProgress(title = "Uploading video", group = ToastGroup("upload")) { report ->
 *     uploader.upload(file) { sent, total -> report(ToastProgress.bytes(sent, of = total)) }
 * }
 * ```
 *
 * Call it from a coroutine on the main thread, such as one from `rememberCoroutineScope()`
 * or `viewModelScope`; switch [operation] to another dispatcher for blocking work. The
 * Cancel button and cancelling the calling coroutine both cancel [operation]. A return value
 * succeeds, a cancellation cancels, and any other exception fails with [failure]'s result
 * and is rethrown.
 *
 * To retry, call this again with the same [id] from [onRetry]; the failed card resumes
 * where it stands.
 */
public suspend fun <T> ToastCenter.withProgress(
    id: String = UUID.randomUUID().toString(),
    title: String,
    message: String? = null,
    icon: ToastIcon? = null,
    group: ToastGroup? = null,
    cancellable: Boolean = true,
    success: (T) -> ToastProgressResult = { ToastProgressResult() },
    failure: (Throwable) -> ToastProgressResult = { ToastProgressResult() },
    onRetry: (() -> Unit)? = null,
    options: ToastProgressOptions = ToastProgressOptions.Default,
    operation: suspend CoroutineScope.(ToastProgressReporter) -> T,
): T = coroutineScope {
    val inbox = ToastProgressInbox(mainThread)
    val reporter = ToastProgressReporter(inbox)
    val child = async { operation(reporter) }
    val handle = startProgress(
        id = id,
        title = title,
        message = message,
        icon = icon,
        progress = ToastProgress.Indeterminate,
        group = group,
        options = options,
        cancelRoute = if (cancellable) ({ child.cancel() }) else null,
        inbox = inbox,
    )
    val serial = handle.serial
    try {
        val value = child.await()
        finishProgressSucceeding(id, serial, success(value))
        value
    } catch (error: CancellationException) {
        finishProgressCancelled(id, serial)
        throw error
    } catch (error: Throwable) {
        // A failed child also reads as cancelled, so the exception decides.
        finishProgressFailing(id, serial, failure(error), onRetry)
        throw error
    }
}

/** True while the work behind [id] is going on, whether its card is showing or hidden. */
public fun ToastCenter.isTracking(id: String): Boolean = progressRecords[id]?.phase?.isActive == true

/**
 * Asks every running progress toast in [group] to cancel, hidden ones included. Dismissing
 * never cancels; this does.
 *
 * @return How many were running and are now cancelling.
 */
public fun ToastCenter.cancelProgress(group: ToastGroup): Int {
    val ids = progressRecords.filter { it.value.lastMessage.group == group && it.value.phase.isRunning }.keys.toList()
    return ids.count { requestCancel(it) }
}

// endregion

// region Starting a run

/** The one place a run begins. A card already in the stack under [id] is replaced where it stands. */
internal fun ToastCenter.startProgress(
    id: String,
    title: String,
    message: String?,
    icon: ToastIcon?,
    progress: ToastProgress,
    group: ToastGroup?,
    options: ToastProgressOptions,
    cancelRoute: (() -> Unit)?,
    inbox: ToastProgressInbox?,
): ToastProgressHandle {
    // A run that is replaced stops listening; its handle goes stale.
    progressRecords[id]?.inbox?.close()

    progressSerial += 1
    val serial = progressSerial

    val toast = ToastMessage(
        id = id,
        status = ToastStatus.Normal,
        title = title,
        message = message,
        icon = icon,
        duration = ToastDuration.Indefinite,
        tapAction = null,
        swipeActions = options.swipeActions,
        group = group,
    ).withPhase(ToastProgressPhase.Running(progress))

    val cell = progressStore.cell(id, progress)
    cell.value = progress
    cell.canCancel = cancelRoute != null
    cell.canRetry = false
    cell.confirmsCancel = options.confirmsCancel

    val handle = ToastProgressHandle(id, serial, this, ToastProgressPhase.Running(progress))
    val milestones = when (val announcements = options.announcements) {
        is ToastProgressOptions.Announcements.Milestones ->
            ToastProgressMilestones(announcements.step, announcements.minimumInterval)
        else -> ToastProgressMilestones()
    }
    progressRecords[id] = ToastProgressRecord(
        serial = serial,
        phase = ToastProgressPhase.Running(progress),
        progress = progress,
        options = options,
        cancelRoute = cancelRoute,
        handle = WeakReference(handle),
        lastMessage = toast,
        milestones = milestones,
        inbox = inbox,
    )
    inbox?.bind(this, id, serial)

    if (!replace(id, toast)) present(toast)

    if (options.announcements != ToastProgressOptions.Announcements.None) {
        progressRecords[id]?.milestones?.began(scheduler.now, progress.fraction)
        publishProgress(ToastStrings.progressStarted(title), urgent = false)
    }
    return handle
}

/** Swaps the toast with [id] for [toast] where it stands. False when no such toast is in the stack. */
internal fun ToastCenter.replace(id: String, toast: ToastMessage): Boolean {
    val index = toasts.indexOfFirst { it.id == id }
    if (index < 0) return false
    toasts = toasts.toMutableList().also { it[index] = toast }
    progressRecords[id]?.lastMessage = toast
    reconcile()
    return true
}

/** Gives a toast that is being presented again the state of the run it belongs to. */
internal fun ToastCenter.adoptProgressState(toast: ToastMessage): ToastMessage {
    val record = progressRecords[toast.id] ?: return toast
    var adopted = toast
    if (toast.progressPhase == null) {
        adopted = toast.withPhase(record.phase)
        if (record.phase.isActive) adopted = adopted.copy(swipeActions = record.options.swipeActions)
    }
    record.lastMessage = adopted
    if (record.isHidden) {
        record.isHidden = false
        record.handle?.get()?.isVisible = true
    }
    return adopted
}

// endregion

// region Live updates

/** Stores a tick. The toast itself changes only when the bar switches kind, so a tick never recomposes the stack. */
internal fun ToastCenter.applyProgress(id: String, serial: Int, value: ToastProgress) {
    checkCancellationGrace()
    val record = activeProgressRecord(id, serial, "update") ?: return
    if (!record.phase.isRunning) return

    val kindChanged = record.progress.isIndeterminate != value.isIndeterminate
    record.progress = value
    progressStore.cells[id]?.value = value
    record.handle?.get()?.phase = ToastProgressPhase.Running(value)

    if (record.options.announcements is ToastProgressOptions.Announcements.Milestones) {
        val percent = record.milestones.next(value.fraction, scheduler.now, isFront = topmost?.id == id, isActive = !isSuspended)
        if (percent != null) publishProgress(ToastStrings.progressMilestone(record.lastMessage.title, percent), urgent = false)
    }

    if (kindChanged) {
        record.phase = ToastProgressPhase.Running(value)
        refreshMessagePhase(id, record.phase)
    }
}

/** Changes the words on a running card. */
internal fun ToastCenter.applyCopy(id: String, serial: Int, title: String?, message: ToastMessageChange) {
    val record = activeProgressRecord(id, serial, "update(title, message)") ?: return
    fun ToastMessage.edited(): ToastMessage = copy(
        title = title ?: this.title,
        message = if (message is ToastMessageChange.Set) message.message else this.message,
    )
    record.lastMessage = record.lastMessage.edited()
    val index = toasts.indexOfFirst { it.id == id }
    if (index >= 0) toasts = toasts.toMutableList().also { it[index] = it[index].edited() }
}

private fun ToastCenter.refreshMessagePhase(id: String, phase: ToastProgressPhase) {
    val index = toasts.indexOfFirst { it.id == id }
    if (index >= 0) toasts = toasts.toMutableList().also { it[index] = it[index].withPhase(phase) }
    progressRecords[id]?.let { it.lastMessage = it.lastMessage.withPhase(phase) }
}

/** Hands over what an inbox collected since its last delivery. */
internal fun ToastCenter.receive(batch: ToastProgressInbox.Batch, id: String, serial: Int) {
    if (batch.title != null || batch.message != ToastMessageChange.Keep) applyCopy(id, serial, batch.title, batch.message)
    batch.progress?.let { applyProgress(id, serial, it) }
    when (batch.outcome) {
        ToastProgressInbox.Outcome.Cancelled -> finishProgressCancelled(id, serial)
        ToastProgressInbox.Outcome.Finished, null -> Unit
    }
}

// endregion

// region Outcomes

/** The work finished: the card becomes a success where it stands. */
internal fun ToastCenter.finishProgressSucceeding(id: String, serial: Int, result: ToastProgressResult) {
    val record = activeProgressRecord(id, serial, "succeed") ?: return
    val toast = record.lastMessage.copy(
        title = result.title ?: ToastStrings.progressDone,
        message = result.message,
        icon = result.icon ?: ToastIcon.Vector(ToastSymbols.Success),
        duration = result.duration ?: record.options.successDuration,
        tapAction = result.tapAction,
        swipeActions = ToastSwipeActions.standard,
    ).withPhase(ToastProgressPhase.Succeeded)
    conclude(
        id, record, toast, retry = null, haptic = toast.status,
        speech = ToastStrings.progressSucceeded(record.lastMessage.title), urgent = false,
        surfacesWhenHidden = record.options.resultWhenHidden == ToastProgressOptions.ResultWhenHidden.Always,
    )
}

/** The work failed: the card becomes an error where it stands, with Retry if there is a lambda to run. */
internal fun ToastCenter.finishProgressFailing(id: String, serial: Int, result: ToastProgressResult, retry: (() -> Unit)?) {
    val record = activeProgressRecord(id, serial, "fail") ?: return
    val toast = record.lastMessage.copy(
        status = ToastStatus.Error,
        title = result.title ?: ToastStrings.progressFailed,
        message = result.message,
        icon = result.icon,
        duration = result.duration ?: record.options.failureDuration,
        tapAction = result.tapAction,
        swipeActions = ToastSwipeActions.standard,
    ).withPhase(ToastProgressPhase.Failed)
    conclude(
        id, record, toast, retry, haptic = ToastStatus.Error,
        speech = ToastStrings.progressFailedSpoken(record.lastMessage.title), urgent = true,
        surfacesWhenHidden = record.options.resultWhenHidden != ToastProgressOptions.ResultWhenHidden.Never,
    )
}

/** The work has stopped after a cancel. */
internal fun ToastCenter.finishProgressCancelled(id: String, serial: Int) {
    val record = activeProgressRecord(id, serial, "finishCancelled") ?: return
    completeCancel(id, record)
}

/** Ends a cancel: the card is removed, or turns into a short "Cancelled" result when asked for. */
private fun ToastCenter.completeCancel(id: String, record: ToastProgressRecord) {
    val title = record.lastMessage.title
    if (record.options.showsCancelledResult && !record.isHidden) {
        val toast = record.lastMessage.copy(
            title = ToastStrings.progressCancelled,
            message = null,
            icon = ToastIcon.Vector(ToastSymbols.Cancel),
            duration = record.options.successDuration,
            tapAction = null,
            swipeActions = ToastSwipeActions.standard,
        ).withPhase(ToastProgressPhase.Cancelled)
        conclude(
            id, record, toast, retry = null, haptic = null,
            speech = ToastStrings.progressCancelledSpoken(title), urgent = false, surfacesWhenHidden = false,
        )
        return
    }
    finalizeRecord(id, record, ToastProgressPhase.Cancelled, retry = null)
    if (!record.isHidden) {
        // No longer active, so this removes the card instead of hiding it.
        remove(ToastDismissalScope.OnScreen, removal = null, announces = false) { it.id == id }
        speak(ToastStrings.progressCancelledSpoken(title), urgent = false, options = record.options)
    }
    dropProgressRecord(id)
}

/** Shows the result of a run that has ended: in place, or as a new arrival for a hidden card. */
private fun ToastCenter.conclude(
    id: String,
    record: ToastProgressRecord,
    toast: ToastMessage,
    retry: (() -> Unit)?,
    haptic: ToastStatus?,
    speech: String,
    urgent: Boolean,
    surfacesWhenHidden: Boolean,
) {
    val phase = toast.progressPhase ?: return
    finalizeRecord(id, record, phase, retry)
    record.lastMessage = toast

    if (record.isHidden) {
        if (!surfacesWhenHidden) {
            dropProgressRecord(id)
            return
        }
        // A new arrival: it takes the front, the countdown, and the arrival haptic.
        present(toast)
        speak(speech, urgent, record.options)
        return
    }

    if (!replace(id, toast)) present(toast)
    if (haptic != null) {
        progressAnnouncementSerial += 1
        progressOutcome = ToastProgressOutcome(haptic, progressAnnouncementSerial)
    }
    speak(speech, urgent, record.options)
}

/** Marks the run over: no more work to reach, nothing to cancel, no inbox. */
private fun ToastCenter.finalizeRecord(id: String, record: ToastProgressRecord, phase: ToastProgressPhase, retry: (() -> Unit)?) {
    record.inbox?.close()
    record.phase = phase
    record.cancelRoute = null
    record.cancellingSince = null
    record.retry = retry
    record.isRetrying = false
    record.inbox = null
    progressRecords[id] = record
    record.handle?.get()?.phase = phase
    progressStore.cells[id]?.let {
        it.canCancel = false
        it.canRetry = retry != null
    }
}

/** Forgets a run whose card is gone. */
internal fun ToastCenter.dropProgressRecord(id: String) {
    progressRecords.remove(id)?.inbox?.close()
    progressStore.remove(id)
}

/** Forgets the runs that have ended and whose cards have left the stack. */
internal fun ToastCenter.pruneFinishedProgress() {
    if (progressRecords.isEmpty()) return
    val showing = (toasts.map { it.id } + postponed.map { it.id }).toSet()
    val finished = progressRecords.filter { !it.value.phase.isActive && it.key !in showing }.keys.toList()
    finished.forEach(::dropProgressRecord)
}

/** Takes a running card out of the stack's accounting without ending its work. */
internal fun ToastCenter.markProgressHidden(toast: ToastMessage) {
    val record = progressRecords[toast.id] ?: return
    if (!record.phase.isActive) return
    record.isHidden = true
    record.lastMessage = toast
    record.handle?.get()?.isVisible = false
}

// endregion

// region Cancelling

/**
 * Starts a cancel: the card shows "Cancelling…" and the cancel route runs. With no route
 * there is nothing to wait for, and the cancel finishes at once.
 *
 * @param serial The run the caller belongs to. `null` from the card's own button.
 * @return False when nothing was running to cancel.
 */
internal fun ToastCenter.requestCancel(id: String, serial: Int? = null): Boolean {
    val record = progressRecords[id]
    if (record == null || (serial != null && serial != record.serial)) {
        debugIgnored("cancel", id)
        return false
    }
    if (!record.phase.isRunning) return false

    record.isCancellationRequested = true
    record.handle?.get()?.isCancellationRequested = true
    val route = record.cancelRoute
    if (route == null) {
        completeCancel(id, record)
        return true
    }
    record.phase = ToastProgressPhase.Cancelling
    record.cancellingSince = scheduler.now
    record.handle?.get()?.phase = ToastProgressPhase.Cancelling
    refreshMessagePhase(id, ToastProgressPhase.Cancelling)
    scheduleCancellationGraceCheck(record.options.cancellationGrace)
    // Last, with the record already stored: the route may finish the cancel before it returns.
    route()
    return true
}

/** The swipe that hides a card and cancels its work. */
internal fun ToastCenter.hideAndCancel(id: String) {
    dismiss(id)
    requestCancel(id)
}

/** Installs the way Cancel reaches the work, and offers the button. */
internal fun ToastCenter.setCancelRoute(id: String, serial: Int, route: () -> Unit) {
    val record = activeProgressRecord(id, serial, "cancels") ?: return
    record.cancelRoute = route
    progressStore.cells[id]?.canCancel = true
    // Cancel was asked for before the route existed: run it now.
    if (!record.phase.isRunning) route()
}

/** A job given to [ToastProgressHandle.cancels] ended. */
internal fun ToastCenter.progressTaskEnded(id: String, serial: Int) {
    val record = progressRecords[id] ?: return
    if (record.serial != serial || record.phase != ToastProgressPhase.Cancelling) return
    completeCancel(id, record)
}

/** Finishes every cancel that has waited longer than its grace. */
internal fun ToastCenter.checkCancellationGrace() {
    if (isCheckingCancellationGrace || progressRecords.isEmpty()) return
    isCheckingCancellationGrace = true
    try {
        val now = scheduler.now
        val expired = progressRecords.filter { (_, record) ->
            val since = record.cancellingSince
            record.phase == ToastProgressPhase.Cancelling && since != null && now - since >= record.options.cancellationGrace
        }
        expired.forEach { (id, record) -> completeCancel(id, record) }
    } finally {
        isCheckingCancellationGrace = false
    }
}

/** Production safety net. Tests advance the fake clock and call [checkCancellationGrace]. */
private fun ToastCenter.scheduleCancellationGraceCheck(grace: Duration) {
    val delay = if (grace.isFinite()) grace.coerceIn(Duration.ZERO, 1.days) else 1.days
    val center = WeakReference(this)
    mainThread.postDelayed(delay + 50.milliseconds) { center.get()?.checkCancellationGrace() }
}

// endregion

// region Retry

/** Runs a failed card's retry lambda, then removes the card unless the same id was tracked again by then. */
internal fun ToastCenter.retryProgress(id: String) {
    val record = progressRecords[id] ?: return
    val retry = record.retry
    if (record.phase != ToastProgressPhase.Failed || retry == null || record.isRetrying) return
    record.isRetrying = true
    val serial = record.serial

    retry()

    // A run started inside the lambda, or in a coroutine it launched on the main thread,
    // has claimed the id by the time this runs.
    mainThread.post {
        val current = progressRecords[id] ?: return@post
        if (current.serial == serial) dismiss(id)
    }
}

// endregion

// region Speaking

private fun ToastCenter.speak(text: String, urgent: Boolean, options: ToastProgressOptions) {
    if (options.announcements == ToastProgressOptions.Announcements.None) return
    publishProgress(text, urgent)
}

internal fun ToastCenter.publishProgress(text: String, urgent: Boolean) {
    progressAnnouncementSerial += 1
    progressAnnouncement = ToastProgressAnnouncement(text, urgent, progressAnnouncementSerial)
}

// endregion

/** The record for [id] if [serial] still names its run and the work has no outcome yet. */
private fun ToastCenter.activeProgressRecord(id: String, serial: Int, caller: String): ToastProgressRecord? {
    val record = progressRecords[id]
    if (record == null || record.serial != serial || !record.phase.isActive) {
        debugIgnored(caller, id)
        return null
    }
    return record
}

private fun debugIgnored(caller: String, id: String) {
    runCatching { Log.d(TAG, "$caller ignored: the progress toast $id has ended or belongs to a newer run") }
}
