package io.github.davidricardowilde.toastkit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The single writable source of truth for a stack of toasts, and the owner of its countdown.
 *
 * Create one per stack, keep it with `remember` (or in a ViewModel), and hand it to the
 * stack with [Toasts] or [ToastStack]. Present from anywhere on the main thread:
 *
 * ```kotlin
 * val toasts = remember { ToastCenter() }
 *
 * toasts.present(ToastStatus.Warning, title = "Low storage", message = "Free up space to keep syncing.")
 * ```
 *
 * **LIFO.** [toasts] is ordered oldest first, so the last is the newest and the one the
 * stack draws in front. Exactly one toast is ever timed: the topmost. Three rules follow:
 *
 * 1. Presenting a toast makes it topmost, so the countdown *resets* onto the new arrival.
 *    The toast it buried keeps its full duration in reserve.
 * 2. When the topmost leaves (expired, swiped or tapped) the one beneath becomes topmost
 *    and starts its own timer from the top.
 * 3. While the user is touching the stack, or the app is not in the foreground, the
 *    countdown is paused, and resumes with the time that was actually left.
 *
 * **Postponed toasts.** A toast swiped into [ToastAction.later], or any action whose effect
 * is [ToastAction.Effect.Postpone], leaves the stack and waits in [postponed]. The stack
 * brings it back the next time it enters composition.
 *
 * **Batches.** The batch dismissals remove any number of toasts as one change: the
 * countdown is reconciled once, after all of them are gone.
 *
 * **Progress toasts.** [track] and [withProgress] present a toast for work that is still
 * going. While the work runs the card is never timed; finishing replaces the card where it
 * stands; dismissing a running card *hides* it while the work carries on; at capacity the
 * oldest timed toasts go first, then the oldest running progress card is hidden, and only
 * then does the oldest persistent toast go.
 *
 * Every member is main-thread only, except [ToastProgressReporter], which any thread may use.
 *
 * @param scheduler The clock the countdown runs on. `null` in production; tests inject a fake.
 * @param defaultDuration How long a toast with [ToastDuration.Automatic] stays up. Zero or
 *   less makes such toasts wait to be dismissed.
 * @param visibleDepth Cards drawn at once; the rest wait behind. At least one.
 * @param capacity Most toasts held at once. At least one. Postponed toasts are capped at the
 *   same number.
 */
@Stable
public class ToastCenter(
    scheduler: ToastScheduling? = null,
    public val defaultDuration: Duration = ToastDuration.defaultLength,
    visibleDepth: Int = 3,
    capacity: Int = 5,
) {
    internal constructor(
        scheduler: ToastScheduling?,
        mainThread: ToastMainThread,
        defaultDuration: Duration = ToastDuration.defaultLength,
        visibleDepth: Int = 3,
        capacity: Int = 5,
    ) : this(scheduler, defaultDuration, visibleDepth, capacity) {
        this.mainThread = mainThread
    }

    internal val scheduler: ToastScheduling = scheduler ?: ToastHandlerScheduler()
    internal var mainThread: ToastMainThread = AndroidMainThread
        private set

    /** How many cards are drawn before the rest are hidden behind the stack. */
    public val visibleDepth: Int = maxOf(1, visibleDepth)

    /**
     * Beyond this, toasts are dropped outright, so a burst cannot grow an unbounded backlog.
     * The oldest *timed* toasts go first; a persistent toast is one the user has to
     * acknowledge, so a burst of routine notices must not push it out. The arrival itself
     * is never dropped.
     */
    public val capacity: Int = maxOf(1, capacity)

    /** Oldest first. The stack reverses depth from this, so the last renders in front. */
    public var toasts: List<ToastMessage> by mutableStateOf(emptyList())
        internal set

    /** Toasts set aside by a postpone action, oldest first, waiting to come back. */
    public var postponed: List<ToastMessage> by mutableStateOf(emptyList())
        internal set

    /** True while a finger is down or a fling is playing out. Freezes the countdown. */
    public val isInteracting: Boolean get() = interactingState

    private var interactingState: Boolean by mutableStateOf(false)

    /** True while the app is not in the foreground. Freezes the countdown like a finger does. */
    public val isSuspended: Boolean get() = suspendedState

    private var suspendedState: Boolean by mutableStateOf(false)

    /** Cards that have left [toasts] and are still being drawn on their way out. */
    internal var departures: List<ToastDeparture> by mutableStateOf(emptyList())
        private set

    /** The latest batch removal, for the stack to announce. */
    internal var batchAnnouncement: ToastBatchAnnouncement? by mutableStateOf(null)
        private set

    /** Cards running their own exit: a swipe's fling, or a track action's drop. */
    internal var ownExitIds: Set<String> by mutableStateOf(emptySet())
        private set

    private var liftedToastId: String? = null
    private var announcementSerial = 0

    // Progress bookkeeping; see ToastCenterProgress.kt.
    internal val progressStore = ToastProgressStore()
    internal val progressRecords = mutableMapOf<String, ToastProgressRecord>()
    internal var progressSerial = 0
    internal var progressAnnouncementSerial = 0
    internal var isCheckingCancellationGrace = false

    /** The latest line a progress toast wants spoken, for the stack to post. */
    internal var progressAnnouncement: ToastProgressAnnouncement? by mutableStateOf(null)

    /** The latest progress outcome that happened in place, for the stack's haptic. */
    internal var progressOutcome: ToastProgressOutcome? by mutableStateOf(null)

    private var phase: Phase = Phase.Idle

    /** Which toast the countdown belongs to, and where that countdown stands. */
    private sealed interface Phase {
        data object Idle : Phase
        data class Running(val id: String, val deadline: Duration) : Phase
        data class Paused(val id: String, val remaining: Duration) : Phase
    }

    /** Id of the toast currently holding the countdown, `null` when nothing is timed. For tests. */
    internal val timedToastId: String?
        get() = when (val current = phase) {
            Phase.Idle -> null
            is Phase.Running -> current.id
            is Phase.Paused -> current.id
        }

    // region Reading

    /** The toast being timed and drawn in front, if any. */
    public val topmost: ToastMessage? get() = toasts.lastOrNull()

    /** Depth of [toast] from the front: 0 is topmost. `null` for a toast not in the stack. */
    public fun depth(toast: ToastMessage): Int? = depth(toast.id)

    internal fun depth(id: String): Int? {
        val index = toasts.indexOfFirst { it.id == id }
        return if (index < 0) null else toasts.size - 1 - index
    }

    /** How long [toast] stays up once topmost, or `null` when it waits to be dismissed. Always `null` for running work. */
    public fun displayDuration(toast: ToastMessage): Duration? {
        if (toast.progressPhase?.isActive == true) return null
        return toast.duration.resolved(defaultDuration)
    }

    // endregion

    // region Presenting

    /**
     * Pushes [toast] to the front of the stack and hands it the countdown.
     *
     * Re-presenting an id already in the stack moves it to the front rather than duplicating
     * it. Presenting an id that was postponed takes it out of [postponed]. Re-presenting the
     * id of a tracked progress toast keeps it tracked.
     */
    public fun present(toast: ToastMessage) {
        val arriving = adoptProgressState(toast)
        pruneTransientState()
        toasts = toasts.filterNot { it.id == arriving.id }
        postponed = postponed.filterNot { it.id == arriving.id }
        // A stand-in and a live card with one id must never be drawn together.
        if (departures.any { it.toast.id == arriving.id }) {
            departures = departures.filterNot { it.toast.id == arriving.id }
        }
        if (arriving.id in ownExitIds) ownExitIds = ownExitIds - arriving.id
        toasts = toasts + arriving
        dropOverflow()
        reconcile()
    }

    /** Convenience for the common call site, which has copy and a role but no id. */
    public fun present(
        status: ToastStatus = ToastStatus.Normal,
        title: String,
        message: String? = null,
        icon: ToastIcon? = null,
        duration: ToastDuration = ToastDuration.Automatic,
        tapAction: ToastAction? = null,
        swipeActions: ToastSwipeActions = ToastSwipeActions.standard,
        group: ToastGroup? = null,
    ) {
        present(
            ToastMessage(
                status = status,
                title = title,
                message = message,
                icon = icon,
                duration = duration,
                tapAction = tapAction,
                swipeActions = swipeActions,
                group = group,
            ),
        )
    }

    // endregion

    // region Dismissing

    /** Removes one toast, whether it is showing or postponed. Dismissing a buried card leaves the topmost's countdown alone. */
    public fun dismiss(id: String) {
        remove(scope = ToastDismissalScope.Everywhere, removal = null, announces = false) { it.id == id }
    }

    public fun dismissTopmost() {
        topmost?.let { dismiss(it.id) }
    }

    /**
     * Removes every toast in [scope], all as one change. TalkBack announces how many
     * notifications were dismissed.
     *
     * @param removal How the cards leave. `null` uses the stack's default.
     * @param scope Which toasts to reach. On screen only by default; postponed toasts stay postponed.
     * @return How many toasts were removed, postponed ones included.
     */
    public fun dismissAll(
        removal: ToastRemoval? = null,
        scope: ToastDismissalScope = ToastDismissalScope.OnScreen,
    ): Int = remove(scope, removal, announces = true) { true }

    /**
     * Removes every toast presented with [group], all as one change. Toasts without a group
     * never match.
     *
     * @param scope Which toasts to reach. Everywhere by default, so a postponed toast of the
     *   group does not come back later.
     * @return How many toasts were removed, postponed ones included.
     */
    public fun dismiss(
        group: ToastGroup,
        removal: ToastRemoval? = null,
        scope: ToastDismissalScope = ToastDismissalScope.Everywhere,
    ): Int = remove(scope, removal, announces = true) { it.group == group }

    /**
     * Removes every toast [predicate] accepts, all as one change.
     *
     * ```kotlin
     * toasts.dismiss(removal = ToastRemoval.trail()) { it.status == ToastStatus.Error }
     * ```
     *
     * @return How many toasts were removed, postponed ones included.
     */
    public fun dismiss(
        removal: ToastRemoval? = null,
        scope: ToastDismissalScope = ToastDismissalScope.Everywhere,
        predicate: (ToastMessage) -> Boolean,
    ): Int = remove(scope, removal, announces = true, predicate)

    /**
     * The one path every removal takes. Matching toasts all leave in a single change and the
     * countdown is reconciled once, afterwards. A running progress card is *hidden*, not ended.
     */
    internal fun remove(
        scope: ToastDismissalScope,
        removal: ToastRemoval?,
        announces: Boolean,
        predicate: (ToastMessage) -> Boolean,
    ): Int {
        pruneTransientState()

        var removedCount = 0
        if (scope.includesPostponed) {
            val before = postponed.size
            postponed = postponed.filterNot(predicate)
            removedCount += before - postponed.size
            pruneFinishedProgress()
        }
        if (!scope.includesOnScreen) return removedCount

        val matching = toasts.filter(predicate).map { it.id }.toSet()
        if (matching.isEmpty()) return removedCount

        // A lifted card is removed at once, and so are the cards behind it.
        val liftedWasRemoved = liftedToastId?.let { it in matching } ?: false
        recordDepartures(matching, toasts, removal)
        for (toast in toasts) {
            if (toast.id in matching && toast.progressPhase?.isActive == true) markProgressHidden(toast)
        }
        toasts = toasts.filterNot { it.id in matching }
        pruneFinishedProgress()

        if (liftedWasRemoved) {
            liftedToastId = null
            interactingState = false
        }
        releaseInteractionIfEmpty()
        reconcile()

        if (announces) {
            announcementSerial += 1
            batchAnnouncement = ToastBatchAnnouncement(matching.size, announcementSerial)
        }
        return removedCount + matching.size
    }

    // endregion

    // region Postponing

    /**
     * Takes a toast off screen and keeps it in [postponed] until [restorePostponed], which
     * the stack calls each time it enters composition. A no-op for an id that is not
     * showing. A running progress card is never postponed: it is hidden instead.
     *
     * Postponed toasts live as long as this center. To carry them across launches, read
     * [postponed] and present them again yourself.
     */
    public fun postpone(id: String) {
        val toast = toasts.firstOrNull { it.id == id } ?: return
        if (toast.progressPhase?.isActive == true) {
            remove(ToastDismissalScope.OnScreen, removal = null, announces = false) { it.id == id }
            return
        }
        pruneTransientState()
        recordDepartures(setOf(id), toasts, null)
        toasts = toasts.filterNot { it.id == id }
        val waiting = postponed.filterNot { it.id == id } + toast
        postponed = if (waiting.size > capacity) waiting.drop(waiting.size - capacity) else waiting
        pruneFinishedProgress()
        releaseInteractionIfEmpty()
        reconcile()
    }

    /** Presents every postponed toast again, oldest first, so the one postponed last comes back in front. */
    public fun restorePostponed() {
        if (postponed.isEmpty()) return
        val returning = postponed
        postponed = emptyList()
        returning.forEach(::present)
    }

    /** Forgets every postponed toast without showing it. */
    public fun discardPostponed() {
        postponed = emptyList()
        pruneFinishedProgress()
    }

    // endregion

    // region Pausing

    /** Pauses (`true`) or resumes (`false`) the countdown. Idempotent. */
    public fun setInteracting(interacting: Boolean) {
        if (interacting == isInteracting) return
        interactingState = interacting
        reconcile()
    }

    /**
     * Pauses (`true`) or resumes (`false`) the countdown while the app is not in the
     * foreground. Independent of [setInteracting]: the countdown runs only when neither
     * holds it. Idempotent.
     */
    public fun setSuspended(suspended: Boolean) {
        if (suspended == isSuspended) return
        suspendedState = suspended
        reconcile()
    }

    // endregion

    // region Capacity

    private fun isPersistent(toast: ToastMessage): Boolean = displayDuration(toast) == null

    /**
     * Trims the stack back to [capacity], in three tiers; the arrival always stays.
     * 1. The oldest timed toasts go. 2. Then the oldest running progress cards are hidden.
     * 3. Only then does the oldest ordinary persistent toast go.
     */
    private fun dropOverflow() {
        var excess = toasts.size - capacity
        val arrival = toasts.lastOrNull()?.id
        if (excess <= 0 || arrival == null) return

        val dropped = mutableSetOf<String>()
        val hidden = mutableSetOf<String>()
        for (toast in toasts) {
            if (excess > 0 && toast.id != arrival && !isPersistent(toast)) {
                dropped += toast.id
                excess -= 1
            }
        }
        for (toast in toasts) {
            if (excess > 0 && toast.id != arrival && toast.progressPhase?.isActive == true) {
                hidden += toast.id
                excess -= 1
            }
        }
        for (toast in toasts) {
            if (excess > 0 && toast.id != arrival && toast.id !in dropped && toast.id !in hidden) {
                dropped += toast.id
                excess -= 1
            }
        }

        val leaving = dropped + hidden
        // Planned against the stack as it was last drawn, before the arrival was added.
        recordDepartures(leaving, toasts.dropLast(1), null)
        for (toast in toasts) if (toast.id in hidden) markProgressHidden(toast)
        toasts = toasts.filterNot { it.id in leaving }
        pruneFinishedProgress()
    }

    // endregion

    // region Departures

    private fun recordDepartures(ids: Set<String>, stack: List<ToastMessage>, removal: ToastRemoval?) {
        if (liftedToastId != null || ids.isEmpty()) return
        val added = ToastDeparture.plan(
            removing = ids,
            toasts = stack,
            visibleDepth = visibleDepth,
            removal = removal,
            excluding = ownExitIds,
            at = scheduler.now,
            progress = { progressStore.cells[it]?.value },
        )
        if (added.isEmpty()) return
        departures = trimmed(departures + added)
    }

    private fun trimmed(list: List<ToastDeparture>): List<ToastDeparture> {
        val limit = capacity + visibleDepth
        return if (list.size > limit) list.drop(list.size - limit) else list
    }

    /** Forgets what has outlived its use: stale departures, own-exit marks, a lost lift. */
    private fun pruneTransientState() {
        val now = scheduler.now
        if (departures.any { now - it.departedAt > DEPARTURE_LIFETIME }) {
            departures = departures.filterNot { now - it.departedAt > DEPARTURE_LIFETIME }
        }
        if (departures.size > capacity + visibleDepth) departures = trimmed(departures)
        if (ownExitIds.isNotEmpty()) {
            val showing = toasts.map { it.id }.toSet()
            val stale = ownExitIds - showing
            if (stale.isNotEmpty()) ownExitIds = ownExitIds - stale
        }
        val lifted = liftedToastId
        if (lifted != null && toasts.none { it.id == lifted }) liftedToastId = null
    }

    // endregion

    // region Reported by the stack

    /** The stack reports the card lifted onto its action track, or `null` when none is. */
    internal fun setLifted(id: String?) {
        liftedToastId = id
    }

    /** A card is animating its own exit, so removing it needs no stand-in. */
    internal fun beginOwnExit(id: String) {
        if (toasts.none { it.id == id }) return
        ownExitIds = ownExitIds + id
    }

    /** A stand-in finished its animation. */
    internal fun finishDeparture(token: String) {
        if (departures.none { it.token == token }) return
        departures = departures.filterNot { it.token == token }
    }

    /** Drops every stand-in, so a screen opened again never replays old exits. */
    internal fun clearDepartures() {
        if (departures.isNotEmpty()) departures = emptyList()
    }

    // endregion

    // region Countdown

    /** An empty stack has no card left to touch, so it cannot still be interacting. */
    private fun releaseInteractionIfEmpty() {
        if (toasts.isEmpty()) interactingState = false
    }

    private val isPaused: Boolean get() = isInteracting || isSuspended

    /**
     * Brings the timer in line with (topmost, paused). Idempotent: calling it twice for an
     * unchanged stack must not extend a running countdown.
     */
    internal fun reconcile() {
        if (progressRecords.isNotEmpty()) checkCancellationGrace()
        val top = topmost
        val length = top?.let(::displayDuration)
        if (top == null || length == null) {
            transition(Phase.Idle)
            return
        }
        val current = phase
        when {
            current is Phase.Running && current.id == top.id -> {
                if (!isPaused) return
                transition(Phase.Paused(current.id, (current.deadline - scheduler.now).coerceAtLeast(Duration.ZERO)))
            }
            current is Phase.Paused && current.id == top.id -> {
                if (isPaused) return
                transition(Phase.Running(current.id, scheduler.now + current.remaining))
            }
            // A different toast is topmost now: it gets its full duration.
            else -> transition(
                if (isPaused) Phase.Paused(top.id, length) else Phase.Running(top.id, scheduler.now + length),
            )
        }
    }

    private fun transition(newPhase: Phase) {
        phase = newPhase
        scheduler.cancel()
        if (newPhase !is Phase.Running) return
        scheduler.schedule((newPhase.deadline - scheduler.now).coerceAtLeast(Duration.ZERO)) { expire(newPhase.id) }
    }

    /** Fired by the scheduler; guarded against a toast that stopped being topmost meanwhile. */
    private fun expire(id: String) {
        if (topmost?.id != id) return
        dismiss(id)
    }

    // endregion

    private companion object {
        /** A departure older than this has long finished, whatever the stack reported. */
        val DEPARTURE_LIFETIME = 5.seconds
    }
}
