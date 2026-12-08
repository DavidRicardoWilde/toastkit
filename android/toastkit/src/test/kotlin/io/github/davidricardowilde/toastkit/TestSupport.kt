package io.github.davidricardowilde.toastkit

import org.junit.Assert.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Deterministic stand-in for the main-thread scheduler: the test advances the clock and
 * fires the pending countdown by hand, so the LIFO rules can be asserted without sleeping.
 */
internal class FakeToastScheduler : ToastScheduling {
    override var now: Duration = 1_000.seconds
        private set

    var pendingInterval: Duration? = null
        private set
    var cancelCount = 0
        private set
    private var pendingAction: (() -> Unit)? = null

    override fun schedule(delay: Duration, action: () -> Unit) {
        cancel()
        pendingInterval = delay
        pendingAction = action
    }

    override fun cancel() {
        if (pendingAction != null) cancelCount += 1
        pendingInterval = null
        pendingAction = null
    }

    /** Moves the clock forward without firing anything: models a pause. */
    fun advance(by: Duration) {
        now += by
    }

    fun advance(seconds: Number) = advance(seconds.toDouble().seconds)

    /** Advances to the pending deadline and runs it. */
    fun fire() {
        val interval = pendingInterval
        val action = pendingAction
        if (interval == null || action == null) {
            fail("expected a scheduled countdown")
            return
        }
        advance(interval)
        pendingInterval = null
        pendingAction = null
        action()
    }
}

/** Runs posted work only when the test drains it, as the main looper would on its next turn. */
internal class FakeMainThread : ToastMainThread {
    private val queue = ArrayDeque<() -> Unit>()
    val delayed = mutableListOf<Pair<Duration, () -> Unit>>()

    override fun post(action: () -> Unit) {
        queue.addLast(action)
    }

    override fun postDelayed(delay: Duration, action: () -> Unit) {
        delayed += delay to action
    }

    /** Runs everything posted, including work posted while draining. */
    fun drain() {
        while (queue.isNotEmpty()) queue.removeFirst().invoke()
    }

    /** Runs the delayed work, as if its delay had passed. */
    fun runDelayed() {
        val due = delayed.toList()
        delayed.clear()
        due.forEach { it.second() }
    }
}

internal fun makeCenter(
    defaultDuration: Duration = ToastDuration.defaultLength,
    capacity: Int = 5,
    visibleDepth: Int = 3,
): Triple<ToastCenter, FakeToastScheduler, FakeMainThread> {
    val scheduler = FakeToastScheduler()
    val main = FakeMainThread()
    val center = ToastCenter(scheduler, main, defaultDuration, visibleDepth, capacity)
    return Triple(center, scheduler, main)
}

internal fun secs(value: Number): ToastDuration = ToastDuration.seconds(value)

internal val Number.s: Duration get() = toDouble().seconds
