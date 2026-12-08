package io.github.davidricardowilde.toastkit

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * The progress toast's life in the model: never timed while it runs, finishing in place,
 * hiding instead of ending, cancelling and retrying. All on a fake clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ToastProgressTest {

    private class Failure : Exception()

    private fun center(capacity: Int = 5) = makeCenter(defaultDuration = 4.s, capacity = capacity)

    private fun running(progress: ToastProgress) = ToastProgressPhase.Running(progress)

    // Countdown

    @Test
    fun testRunningProgressIsNeverTimed() {
        val (center, scheduler) = center()
        val handle = center.track(title = "Uploading")
        assertNull(center.displayDuration(center.topmost!!))
        assertNull(center.timedToastId)
        assertNull(scheduler.pendingInterval)
        assertTrue(center.isTracking(handle.id))
    }

    @Test
    fun testTicksDoNotChangeToasts() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        handle.update(ToastProgress.fraction(0.1))
        val before = center.toasts
        handle.update(ToastProgress.bytes(40, of = 100))
        handle.update(ToastProgress.fraction(0.9))
        assertEquals("ticks write to the card's cell, never to the stack", before, center.toasts)
        assertEquals(ToastProgress.fraction(0.9), center.progressStore.cells[handle.id]?.value)
        assertEquals(running(ToastProgress.fraction(0.9)), handle.phase)
    }

    @Test
    fun testSwitchingBetweenIndeterminateAndDeterminateRefreshesTheToast() {
        val (center) = center()
        val handle = center.track(title = "Preparing")
        assertEquals(running(ToastProgress.Indeterminate), center.topmost?.progressPhase)
        handle.update(ToastProgress.fraction(0.25))
        assertEquals(running(ToastProgress.fraction(0.25)), center.topmost?.progressPhase)
        handle.update(ToastProgress.Indeterminate)
        assertEquals(running(ToastProgress.Indeterminate), center.topmost?.progressPhase)
    }

    // Finishing in place

    @Test
    fun testSucceedReplacesInPlaceAndTimesATopmostCard() {
        val (center, scheduler) = center()
        center.present(ToastStatus.Normal, title = "below", duration = ToastDuration.Indefinite)
        val handle = center.track(title = "Uploading")
        val ids = center.toasts.map { it.id }
        handle.succeed()
        assertEquals("same card, same place", ids, center.toasts.map { it.id })
        assertEquals(ToastProgressPhase.Succeeded, center.topmost?.progressPhase)
        assertEquals(ToastStatus.Normal, center.topmost?.status)
        assertEquals(ToastIcon.Vector(ToastSymbols.Success), center.topmost?.icon)
        assertEquals(ToastSwipeActions.standard, center.topmost?.swipeActions)
        assertEquals(handle.id, center.timedToastId)
        assertEquals(4.s, scheduler.pendingInterval)
        assertFalse(center.isTracking(handle.id))
        assertEquals(ToastProgressPhase.Succeeded, handle.phase)
    }

    @Test
    fun testTheResultCanBeCustomised() {
        val (center, scheduler) = center()
        val handle = center.track(title = "Uploading")
        handle.succeed(ToastProgressResult(title = "Uploaded", message = "3 photos", duration = secs(2)))
        assertEquals("Uploaded", center.topmost?.title)
        assertEquals("3 photos", center.topmost?.message)
        assertEquals(2.s, scheduler.pendingInterval)
    }

    @Test
    fun testABuriedFinishedCardWaitsUntilTopmost() {
        val (center, scheduler) = center()
        val handle = center.track(title = "Uploading")
        val other = ToastMessage(title = "other")
        center.present(other)
        val pending = scheduler.pendingInterval
        handle.succeed()
        assertEquals(other.id, center.timedToastId)
        assertEquals(pending, scheduler.pendingInterval)
        scheduler.fire()
        assertEquals(handle.id, center.timedToastId)
        assertEquals(4.s, scheduler.pendingInterval)
        scheduler.fire()
        assertTrue(center.toasts.isEmpty())
    }

    @Test
    fun testFailureUsesErrorStatusAndEightSeconds() {
        val (center, scheduler) = center()
        val handle = center.track(title = "Uploading", icon = ToastIcon.Vector(ToastSymbols.Later))
        handle.fail(ToastProgressResult(message = "No connection"))
        assertEquals(ToastStatus.Error, center.topmost?.status)
        assertEquals(ToastProgressPhase.Failed, center.topmost?.progressPhase)
        assertEquals("No connection", center.topmost?.message)
        assertNull("the error symbol replaces the upload's own icon", center.topmost?.icon)
        assertEquals(8.s, scheduler.pendingInterval)
        assertEquals(ToastStatus.Error, center.progressOutcome?.status)
    }

    @Test
    fun testCallsAfterAnOutcomeAreIgnored() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        handle.succeed()
        val before = center.toasts
        handle.update(ToastProgress.fraction(0.5))
        handle.update(title = "Renamed")
        handle.fail()
        handle.cancel()
        handle.succeed(ToastProgressResult(title = "Again"))
        assertEquals(before, center.toasts)
        assertEquals(ToastProgressPhase.Succeeded, handle.phase)
    }

    // Presenting

    @Test
    fun testRePresentingATrackedIdKeepsItsPhase() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.present(ToastMessage(title = "other"))
        center.present(ToastMessage(id = handle.id, title = "Uploading photos"))
        assertEquals(handle.id, center.topmost?.id)
        assertEquals("Uploading photos", center.topmost?.title)
        assertTrue(center.topmost?.progressPhase?.isRunning == true)
        assertEquals(ToastSwipeActions.progress, center.topmost?.swipeActions)
        assertNull(center.timedToastId)
        assertTrue(center.isTracking(handle.id))
    }

    @Test
    fun testRePresentingAHiddenCardShowsItAgain() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.dismiss(handle.id)
        assertFalse(handle.isVisible)
        center.present(ToastMessage(id = handle.id, title = "Uploading"))
        assertTrue(handle.isVisible)
        assertEquals(listOf(handle.id), center.toasts.map { it.id })
    }

    @Test
    fun testUpdatingTheCopyChangesTheCard() {
        val (center) = center()
        val handle = center.track(title = "Uploading", message = "Preparing")
        handle.update(title = "Waiting for network…", removesMessage = true)
        assertEquals("Waiting for network…", center.topmost?.title)
        assertNull(center.topmost?.message)
        handle.update(message = "Retrying soon")
        assertEquals("Waiting for network…", center.topmost?.title)
        assertEquals("Retrying soon", center.topmost?.message)
    }

    // Hiding

    @Test
    fun testDismissHidesARunningCardAndKeepsTracking() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.dismiss(handle.id)
        assertTrue(center.toasts.isEmpty())
        assertTrue(center.isTracking(handle.id))
        assertFalse(handle.isVisible)
        assertTrue("the work carries on", handle.phase.isRunning)
        assertEquals(1, center.departures.size)
    }

    @Test
    fun testDismissTopmostHidesARunningCard() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.dismissTopmost()
        assertFalse(handle.isVisible)
        assertTrue(center.isTracking(handle.id))
    }

    @Test
    fun testBatchCountsHiddenCards() {
        val (center) = center()
        val sync = ToastGroup("sync")
        val handle = center.track(title = "Uploading", group = sync)
        center.present(ToastStatus.Normal, title = "plain", group = sync)
        assertEquals(2, center.dismiss(sync))
        assertEquals(2, center.batchAnnouncement?.count)
        assertTrue(center.toasts.isEmpty())
        assertTrue(center.isTracking(handle.id))
    }

    @Test
    fun testDismissAllHidesRunningCardsToo() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.present(ToastStatus.Normal, title = "plain")
        assertEquals(2, center.dismissAll(removal = null))
        assertTrue(center.isTracking(handle.id))
    }

    @Test
    fun testPredicatesCanTellProgressApart() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.present(ToastStatus.Normal, title = "plain")
        assertEquals(1, center.dismiss { it.progressPhase == null })
        assertEquals(listOf(handle.id), center.toasts.map { it.id })
    }

    @Test
    fun testPostponeHidesARunningCard() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.postpone(handle.id)
        assertTrue(center.toasts.isEmpty())
        assertTrue("a running card is never put aside", center.postponed.isEmpty())
        assertFalse(handle.isVisible)
        assertTrue(center.isTracking(handle.id))
    }

    @Test
    fun testAFinishedCardPostponesNormally() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        handle.succeed()
        center.postpone(handle.id)
        assertEquals(listOf(handle.id), center.postponed.map { it.id })
        center.restorePostponed()
        assertEquals(ToastProgressPhase.Succeeded, center.topmost?.progressPhase)
    }

    // Capacity

    @Test
    fun testCapacityDropsTimedToastsBeforeHidingProgress() {
        val (center) = center(capacity = 2)
        val handle = center.track(title = "Uploading")
        center.present(ToastMessage(title = "routine"))
        val arrival = ToastMessage(title = "arrival")
        center.present(arrival)
        assertEquals(listOf(handle.id, arrival.id), center.toasts.map { it.id })
        assertTrue(handle.isVisible)
    }

    @Test
    fun testCapacityDropsAFinishedProgressCardAsATimedToast() {
        val (center) = center(capacity = 2)
        val finished = center.track(title = "Done soon")
        finished.succeed()
        val running = center.track(title = "Still going")
        center.present(ToastMessage(title = "arrival"))
        assertFalse(center.toasts.any { it.id == finished.id })
        assertTrue(center.isTracking(running.id))
        assertTrue(running.isVisible)
        assertNull(center.progressRecords[finished.id])
    }

    @Test
    fun testCapacityHidesProgressBeforeDroppingPersistentToasts() {
        val (center) = center(capacity = 2)
        val pinned = ToastMessage(status = ToastStatus.Error, title = "sync failed", duration = secs(0))
        center.present(pinned)
        val handle = center.track(title = "Uploading")
        val arrival = ToastMessage(title = "arrival")
        center.present(arrival)
        assertEquals(listOf(pinned.id, arrival.id), center.toasts.map { it.id })
        assertFalse("hidden, not dropped", handle.isVisible)
        assertTrue(center.isTracking(handle.id))
    }

    @Test
    fun testABurstOfProgressCardsHidesTheOldest() {
        val (center) = center(capacity = 3)
        val handles = (0 until 5).map { center.track(title = "Upload $it") }
        assertEquals(handles.takeLast(3).map { it.id }, center.toasts.map { it.id })
        assertEquals(listOf(false, false, true, true, true), handles.map { it.isVisible })
        assertTrue(handles.all { center.isTracking(it.id) })
    }

    // Hidden results

    @Test
    fun testHiddenFailureReturnsAsANewArrival() {
        val (center, scheduler) = center()
        val handle = center.track(title = "Uploading")
        center.dismiss(handle.id)
        center.present(ToastStatus.Normal, title = "other")
        handle.fail(ToastProgressResult(message = "Offline"))
        assertEquals(handle.id, center.topmost?.id)
        assertEquals(ToastStatus.Error, center.topmost?.status)
        assertTrue(handle.isVisible)
        assertEquals(handle.id, center.timedToastId)
        assertEquals(8.s, scheduler.pendingInterval)
        assertNull("it arrives; the arrival haptic plays, not the in-place one", center.progressOutcome)
    }

    @Test
    fun testHiddenSuccessIsSilentByDefault() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        center.dismiss(handle.id)
        val announcement = center.progressAnnouncement
        handle.succeed()
        assertTrue(center.toasts.isEmpty())
        assertNull(center.progressRecords[handle.id])
        assertNull(center.progressStore.cells[handle.id])
        assertEquals(announcement, center.progressAnnouncement)
        assertNull(center.progressOutcome)
    }

    @Test
    fun testResultWhenHiddenAlwaysShowsASuccess() {
        val (center) = center()
        val options = ToastProgressOptions(resultWhenHidden = ToastProgressOptions.ResultWhenHidden.Always)
        val handle = center.track(title = "Uploading", options = options)
        center.dismiss(handle.id)
        handle.succeed()
        assertEquals(handle.id, center.topmost?.id)
        assertEquals(ToastProgressPhase.Succeeded, center.topmost?.progressPhase)
    }

    @Test
    fun testResultWhenHiddenNeverKeepsEvenAFailureAway() {
        val (center) = center()
        val options = ToastProgressOptions(resultWhenHidden = ToastProgressOptions.ResultWhenHidden.Never)
        val handle = center.track(title = "Uploading", options = options)
        center.dismiss(handle.id)
        handle.fail()
        assertTrue(center.toasts.isEmpty())
        assertNull(center.progressRecords[handle.id])
    }

    // Cancelling

    @Test
    fun testCancelMovesToCancellingThenRunsTheRoute() {
        val (center) = center()
        var cancelled = 0
        val handle = center.track(title = "Uploading", onCancel = { cancelled += 1 })
        assertEquals(true, center.progressStore.cells[handle.id]?.canCancel)
        handle.cancel()
        assertEquals(1, cancelled)
        assertEquals(ToastProgressPhase.Cancelling, handle.phase)
        assertTrue(handle.isCancellationRequested)
        assertEquals(ToastProgressPhase.Cancelling, center.topmost?.progressPhase)
        assertNull("a cancelling card is still not timed", center.timedToastId)
        handle.cancel()
        handle.update(ToastProgress.fraction(0.9))
        assertEquals("asking twice cancels once", 1, cancelled)
        assertEquals("the bar is frozen while it stops", ToastProgressPhase.Cancelling, handle.phase)
        handle.finishCancelled()
        assertTrue(center.toasts.isEmpty())
        assertFalse(center.isTracking(handle.id))
        assertNull(center.progressRecords[handle.id])
    }

    @Test
    fun testCancelCanShowAResultCard() {
        val (center, scheduler) = center()
        val handle = center.track(title = "Uploading", options = ToastProgressOptions(showsCancelledResult = true), onCancel = {})
        handle.cancel()
        handle.finishCancelled()
        assertEquals(ToastProgressPhase.Cancelled, center.topmost?.progressPhase)
        assertEquals(4.s, scheduler.pendingInterval)
        assertNull("cancelling by choice has no haptic", center.progressOutcome)
    }

    @Test
    fun testCancelWithoutARouteFinishesAtOnce() {
        val (center) = center()
        val handle = center.track(title = "Uploading")
        assertEquals(false, center.progressStore.cells[handle.id]?.canCancel)
        handle.cancel()
        assertTrue(handle.isCancellationRequested)
        assertTrue(center.toasts.isEmpty())
        assertFalse(center.isTracking(handle.id))
    }

    @Test
    fun testCancelGraceFinishesAStuckCancel() {
        val (center, scheduler) = center()
        val handle = center.track(title = "Uploading", onCancel = {})
        handle.cancel()
        scheduler.advance(9)
        center.checkCancellationGrace()
        assertEquals("still within the 10 seconds", ToastProgressPhase.Cancelling, handle.phase)
        scheduler.advance(2)
        center.checkCancellationGrace()
        assertTrue(center.toasts.isEmpty())
        assertFalse(center.isTracking(handle.id))
    }

    @Test
    fun testTheGraceIsAlsoCheckedWhenAnotherCardUpdates() {
        val (center, scheduler) = center()
        val stuck = center.track(title = "Stuck", onCancel = {})
        val other = center.track(title = "Other")
        stuck.cancel()
        scheduler.advance(11)
        other.update(ToastProgress.fraction(0.5))
        assertFalse(center.isTracking(stuck.id))
        assertEquals(listOf(other.id), center.toasts.map { it.id })
    }

    @Test
    fun testTheGraceIsAlsoCheckedWhenTheCountdownIsReconciled() {
        val (center, scheduler) = center()
        val stuck = center.track(title = "Stuck", onCancel = {})
        stuck.cancel()
        scheduler.advance(11)
        center.present(ToastStatus.Normal, title = "anything")
        assertFalse(center.isTracking(stuck.id))
        assertEquals(1, center.toasts.size)
    }

    @Test
    fun testCancelProgressGroupReturnsTheCount() {
        val (center) = center()
        var cancelled = 0
        val upload = ToastGroup("upload")
        val first = center.track(title = "One", group = upload, onCancel = { cancelled += 1 })
        val second = center.track(title = "Two", group = upload, onCancel = { cancelled += 1 })
        val other = center.track(title = "Other", group = ToastGroup("sync"), onCancel = { cancelled += 1 })
        center.dismiss(second.id)
        assertEquals("a hidden card is cancelled too", 2, center.cancelProgress(upload))
        assertEquals(2, cancelled)
        assertEquals(ToastProgressPhase.Cancelling, first.phase)
        assertEquals(ToastProgressPhase.Cancelling, second.phase)
        assertTrue(other.phase.isRunning)
        assertEquals("already cancelling", 0, center.cancelProgress(upload))
    }

    @Test
    fun testHideAndCancelFromTheSwipe() {
        val (center) = center()
        var cancelled = 0
        val handle = center.track(title = "Uploading", onCancel = { cancelled += 1 })
        center.hideAndCancel(handle.id)
        assertTrue(center.toasts.isEmpty())
        assertFalse(handle.isVisible)
        assertEquals(ToastProgressPhase.Cancelling, handle.phase)
        assertEquals(1, cancelled)
        handle.finishCancelled()
        assertTrue("a hidden cancel ends silently", center.toasts.isEmpty())
        assertNull(center.progressRecords[handle.id])
    }

    @Test
    fun testTheCancelProgressActionIsRecognisedById() {
        assertEquals(ToastAction.CANCEL_PROGRESS_ID, ToastAction.cancelProgress.id)
        assertEquals(ToastAction.HIDE_PROGRESS_ID, ToastAction.hideProgress.id)
        assertEquals(ToastAction.HIDE_PROGRESS_ID, ToastSwipeActions.progress.leading?.id)
        assertEquals(ToastAction.HIDE_PROGRESS_ID, ToastSwipeActions.progress.trailing?.id)
        assertEquals(ToastAction.Role.Destructive, ToastAction.cancelProgress.role)
        assertEquals(ToastAction.Role.Subdued, ToastAction.hideProgress.role)
    }

    // Retry

    @Test
    fun testRetryWithTheSameIdResumesInPlace() {
        val (center) = center()
        center.present(ToastStatus.Normal, title = "below", duration = ToastDuration.Indefinite)
        val first = center.track(title = "Uploading")
        center.present(ToastStatus.Normal, title = "above", duration = ToastDuration.Indefinite)
        first.fail(retry = {})
        val order = center.toasts.map { it.id }
        val second = center.track(id = first.id, title = "Uploading again")
        assertEquals("no move to the front", order, center.toasts.map { it.id })
        assertTrue(center.toasts[1].progressPhase?.isRunning == true)
        assertEquals(ToastStatus.Normal, center.toasts[1].status)
        assertEquals("Uploading again", center.toasts[1].title)
        assertTrue(center.isTracking(first.id))
        assertNotEquals(first.serial, second.serial)
        assertEquals(false, center.progressStore.cells[first.id]?.canRetry)
    }

    @Test
    fun testAStaleHandleCannotFinishANewRun() {
        val (center) = center()
        val first = center.track(title = "Uploading")
        first.fail()
        val second = center.track(id = first.id, title = "Uploading")
        first.succeed()
        first.update(ToastProgress.fraction(0.7))
        first.cancel()
        assertTrue(second.phase.isRunning)
        assertTrue(center.isTracking(second.id))
        assertTrue(center.topmost?.progressPhase?.isRunning == true)
        assertEquals(ToastProgress.Indeterminate, center.progressStore.cells[second.id]?.value)
    }

    @Test
    fun testRetryThatDoesNotRetrackDismisses() {
        val (center, _, main) = center()
        var retried = 0
        val handle = center.track(title = "Uploading")
        handle.fail(retry = { retried += 1 })
        assertEquals(true, center.progressStore.cells[handle.id]?.canRetry)
        center.retryProgress(handle.id)
        center.retryProgress(handle.id)
        main.drain()
        assertEquals("a second tap before the check does nothing", 1, retried)
        assertTrue(center.toasts.isEmpty())
        assertNull(center.progressRecords[handle.id])
    }

    @Test
    fun testRetryThatRetracksKeepsTheCard() {
        val (center, _, main) = center()
        val id = UUID.randomUUID().toString()
        val first = center.track(id = id, title = "Uploading")
        first.fail(retry = { center.track(id = id, title = "Uploading") })
        center.retryProgress(id)
        main.drain()
        assertEquals(listOf(id), center.toasts.map { it.id })
        assertTrue(center.isTracking(id))
    }

    @Test
    fun testCancellingAJobGivenToTheHandleFinishesTheCancel() = runTest {
        val (center, _, main) = center()
        val handle = center.track(title = "Uploading")
        val job: Job = launch { delay(60.seconds) }
        handle.cancels(job)
        assertEquals(true, center.progressStore.cells[handle.id]?.canCancel)
        handle.cancel()
        runCurrent()
        main.drain()
        assertTrue(job.isCancelled)
        assertTrue(center.toasts.isEmpty())
        assertFalse(center.isTracking(handle.id))
    }

    // withProgress

    @Test
    fun testWithProgressReturnsTheValue() = runTest {
        val (center, scheduler, main) = center()
        val id = UUID.randomUUID().toString()
        val value = center.withProgress(id = id, title = "Uploading") { report ->
            report(ToastProgress.fraction(0.5))
            42
        }
        main.drain()
        assertEquals(42, value)
        assertEquals(ToastProgressPhase.Succeeded, center.topmost?.progressPhase)
        assertEquals(id, center.timedToastId)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testWithProgressUsesTheSuccessLambda() = runTest {
        val (center) = center()
        center.withProgress(title = "Uploading", success = { count: Int -> ToastProgressResult(title = "Uploaded $count") }) { 3 }
        assertEquals("Uploaded 3", center.topmost?.title)
    }

    @Test
    fun testWithProgressRethrowsAndFails() = runTest {
        val (center) = center()
        var retried = false
        try {
            center.withProgress<Int>(
                title = "Uploading",
                failure = { ToastProgressResult(message = "Boom") },
                onRetry = { retried = true },
            ) { throw Failure() }
            fail("expected the error to be rethrown")
        } catch (error: Failure) {
            // Expected.
        }
        assertEquals(ToastProgressPhase.Failed, center.topmost?.progressPhase)
        assertEquals(ToastStatus.Error, center.topmost?.status)
        assertEquals("Boom", center.topmost?.message)
        assertEquals(true, center.progressStore.cells[center.topmost!!.id]?.canRetry)
        assertFalse(retried)
    }

    @Test
    fun testCancellingTheCallerCancelsTheOperation() = runTest {
        val (center) = center()
        val job = launch { center.withProgress(title = "Uploading") { delay(60.seconds); 1 } }
        runCurrent()
        assertFalse("the card should be up while the operation runs", center.toasts.isEmpty())
        job.cancel()
        runCurrent()
        assertTrue("cancelled, so removed with no result card", center.toasts.isEmpty())
        assertTrue(center.progressRecords.isEmpty())
    }

    @Test
    fun testTheCancelButtonCancelsTheOperation() = runTest {
        val (center) = center()
        val result = async {
            runCatching { center.withProgress(title = "Uploading") { delay(60.seconds); 1 } }
        }
        runCurrent()
        val id = center.topmost!!.id
        assertEquals(true, center.progressStore.cells[id]?.canCancel)
        center.requestCancel(id)
        runCurrent()
        val outcome = result.await()
        assertTrue("a cancelled operation must not succeed", outcome.exceptionOrNull() is CancellationException)
        assertTrue(center.toasts.isEmpty())
        assertFalse(center.isTracking(id))
    }

    @Test
    fun testANonCancellableOperationOffersNoCancel() = runTest {
        val (center) = center()
        val gate = CompletableDeferred<Unit>()
        val result = async { center.withProgress(title = "Saving", cancellable = false) { gate.await(); 1 } }
        runCurrent()
        assertEquals(false, center.progressStore.cells[center.topmost!!.id]?.canCancel)
        gate.complete(Unit)
        assertEquals(1, result.await())
    }

    @Test
    fun testTheReporterCoalescesToTheLatestValue() {
        val (center, _, main) = center()
        val inbox = ToastProgressInbox(main)
        val reporter = ToastProgressReporter(inbox)
        val handle = center.track(title = "Uploading")
        inbox.bind(center, handle.id, handle.serial)
        for (step in 1..100) reporter(ToastProgress.fraction(step / 100.0))
        main.drain()
        assertEquals(ToastProgress.fraction(1.0), center.progressStore.cells[handle.id]?.value)
    }
}
