package io.github.davidricardowilde.toastkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import kotlin.time.Duration

class ToastCenterTest {

    // Stack order

    @Test
    fun testNewestToastBecomesTopmost() {
        val (center) = makeCenter()
        val first = ToastMessage(title = "first")
        val second = ToastMessage(title = "second")
        center.present(first)
        center.present(second)
        assertEquals(second.id, center.topmost?.id)
        assertEquals(0, center.depth(second))
        assertEquals(1, center.depth(first))
    }

    @Test
    fun testRePresentingSameIdMovesItToTheFrontInsteadOfDuplicating() {
        val (center) = makeCenter()
        val id = UUID.randomUUID().toString()
        center.present(ToastMessage(id = id, title = "original"))
        center.present(ToastMessage(title = "other"))
        center.present(ToastMessage(id = id, title = "refreshed"))
        assertEquals(2, center.toasts.size)
        assertEquals(id, center.topmost?.id)
        assertEquals("refreshed", center.topmost?.title)
    }

    @Test
    fun testCapacityDropsTheOldestToasts() {
        val (center) = makeCenter(capacity = 2)
        val first = ToastMessage(title = "first")
        center.present(first)
        center.present(ToastMessage(title = "second"))
        center.present(ToastMessage(title = "third"))
        assertEquals(2, center.toasts.size)
        assertNull(center.depth(first))
    }

    @Test
    fun testCapacityEvictsTimedToastsBeforePersistentOnes() {
        val (center) = makeCenter(capacity = 2)
        val pinned = ToastMessage(status = ToastStatus.Error, title = "sync failed", duration = ToastDuration.Indefinite)
        val routine = ToastMessage(title = "routine")
        val arrival = ToastMessage(title = "arrival")
        center.present(pinned)
        center.present(routine)
        center.present(arrival)
        assertEquals(listOf(pinned.id, arrival.id), center.toasts.map { it.id })
    }

    @Test
    fun testCapacityFallsBackToTheOldestWhenEveryToastIsPersistent() {
        val (center) = makeCenter(capacity = 2)
        val first = ToastMessage(title = "first", duration = secs(0))
        val second = ToastMessage(title = "second", duration = secs(0))
        val third = ToastMessage(title = "third", duration = secs(0))
        center.present(first)
        center.present(second)
        center.present(third)
        assertEquals(listOf(second.id, third.id), center.toasts.map { it.id })
    }

    @Test
    fun testCapacityNeverDropsTheArrival() {
        val (center) = makeCenter(capacity = 2)
        val first = ToastMessage(title = "first", duration = secs(0))
        val second = ToastMessage(title = "second", duration = secs(0))
        val arrival = ToastMessage(title = "timed arrival", duration = secs(4))
        center.present(first)
        center.present(second)
        center.present(arrival)
        assertEquals(listOf(second.id, arrival.id), center.toasts.map { it.id })
    }

    // Status

    @Test
    fun testStatusDefaultsToNormal() {
        assertEquals(ToastStatus.Normal, ToastMessage(title = "plain").status)
    }

    @Test
    fun testStatusSurvivesPresentation() {
        val (center) = makeCenter()
        center.present(ToastStatus.Error, title = "failed")
        assertEquals(ToastStatus.Error, center.topmost?.status)
    }

    @Test
    fun testActionsSurvivePresentation() {
        val (center) = makeCenter()
        val swipes = ToastSwipeActions(
            leading = ToastAction(title = "Archive", role = ToastAction.Role.Subdued),
            trailing = ToastAction(title = "Remind me later"),
        )
        val tap = ToastAction(title = "Undo")
        center.present(ToastStatus.Normal, title = "Moved to Trash", tapAction = tap, swipeActions = swipes)
        assertEquals(swipes, center.topmost?.swipeActions)
        assertEquals(tap, center.topmost?.tapAction)
    }

    @Test
    fun testEveryStatusIsRepresented() {
        assertEquals(
            listOf(ToastStatus.Normal, ToastStatus.Warning, ToastStatus.Error, ToastStatus.Notification),
            ToastStatus.entries.toList(),
        )
    }

    // Only the topmost is timed

    @Test
    fun testOnlyTheTopmostToastIsTimed() {
        val (center, scheduler) = makeCenter()
        val first = ToastMessage(title = "first", duration = secs(4))
        val second = ToastMessage(title = "second", duration = secs(9))
        center.present(first)
        assertEquals(first.id, center.timedToastId)
        assertEquals(4.s, scheduler.pendingInterval)
        center.present(second)
        assertEquals(second.id, center.timedToastId)
        assertEquals("the countdown moves to the new arrival", 9.s, scheduler.pendingInterval)
    }

    @Test
    fun testExpiryRemovesOnlyTheTopmostAndHandsTheTimerDown() {
        val (center, scheduler) = makeCenter()
        val first = ToastMessage(title = "first", duration = secs(4))
        val second = ToastMessage(title = "second", duration = secs(2))
        center.present(first)
        center.present(second)
        scheduler.fire()
        assertEquals(listOf(first.id), center.toasts.map { it.id })
        assertEquals(first.id, center.timedToastId)
        assertEquals("the newly topmost toast starts its own full timer", 4.s, scheduler.pendingInterval)
    }

    @Test
    fun testBuriedToastGetsAFullDurationRatherThanTheRemainderOfAnEarlierRun() {
        val (center, scheduler) = makeCenter()
        val first = ToastMessage(title = "first", duration = secs(10))
        center.present(first)
        scheduler.advance(3)
        center.present(ToastMessage(title = "second", duration = secs(1)))
        scheduler.fire()
        assertEquals(first.id, center.timedToastId)
        assertEquals(10.s, scheduler.pendingInterval)
    }

    @Test
    fun testDismissingABuriedToastLeavesTheRunningCountdownAlone() {
        val (center, scheduler) = makeCenter()
        val first = ToastMessage(title = "first", duration = secs(4))
        val second = ToastMessage(title = "second", duration = secs(6))
        center.present(first)
        center.present(second)
        val cancelsBefore = scheduler.cancelCount
        center.dismiss(first.id)
        assertEquals(second.id, center.timedToastId)
        assertEquals("the topmost's countdown was not rescheduled", cancelsBefore, scheduler.cancelCount)
    }

    @Test
    fun testDismissingAnAbsentToastIsANoOp() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "only", duration = secs(5)))
        val cancelsBefore = scheduler.cancelCount
        center.dismiss(UUID.randomUUID().toString())
        assertEquals(1, center.toasts.size)
        assertEquals(cancelsBefore, scheduler.cancelCount)
    }

    // Persistent toasts

    @Test
    fun testPersistentToastIsNeverTimed() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "sticky", duration = secs(0)))
        assertNull(center.timedToastId)
        assertNull(scheduler.pendingInterval)
    }

    @Test
    fun testTimedToastBuriedUnderAPersistentOneStopsCountingDown() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "timed", duration = secs(4)))
        center.present(ToastMessage(title = "sticky", duration = secs(0)))
        assertNull(center.timedToastId)
        assertNull(scheduler.pendingInterval)
    }

    // Interaction pauses the countdown

    @Test
    fun testInteractionPausesAndResumesWithTheTimeThatWasLeft() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "only", duration = secs(6)))
        scheduler.advance(2)
        center.setInteracting(true)
        assertNull("no countdown runs while a finger is down", scheduler.pendingInterval)
        scheduler.advance(30)
        center.setInteracting(false)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testRepeatedInteractionEdgesDoNotExtendTheCountdown() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "only", duration = secs(6)))
        scheduler.advance(2)
        center.setInteracting(true)
        center.setInteracting(true)
        center.setInteracting(false)
        center.setInteracting(false)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testToastArrivingDuringAnInteractionIsTimedOnlyOnceTheFingerLifts() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "first", duration = secs(6)))
        center.setInteracting(true)
        val second = ToastMessage(title = "second", duration = secs(3))
        center.present(second)
        assertEquals(second.id, center.timedToastId)
        assertNull(scheduler.pendingInterval)
        center.setInteracting(false)
        assertEquals(3.s, scheduler.pendingInterval)
    }

    @Test
    fun testEmptyingTheStackReleasesAnInteractionThatNeverEnded() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "dragged", duration = secs(4)))
        center.setInteracting(true)
        center.dismissAll()
        assertFalse(center.isInteracting)
        center.present(ToastMessage(title = "next", duration = secs(4)))
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testDismissingTheLastToastReleasesTheInteraction() {
        val (center) = makeCenter()
        val only = ToastMessage(title = "only", duration = secs(4))
        center.present(only)
        center.setInteracting(true)
        center.dismiss(only.id)
        assertFalse(center.isInteracting)
    }

    @Test
    fun testDismissingABuriedToastKeepsTheInteraction() {
        val (center, scheduler) = makeCenter()
        val buried = ToastMessage(title = "buried", duration = secs(4))
        center.present(buried)
        center.present(ToastMessage(title = "under the finger", duration = secs(4)))
        center.setInteracting(true)
        center.dismiss(buried.id)
        assertTrue("a finger is still on the front card", center.isInteracting)
        assertNull(scheduler.pendingInterval)
    }

    // Suspension pauses the countdown

    @Test
    fun testSuspensionPausesAndResumesWithTheTimeThatWasLeft() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "only", duration = secs(6)))
        scheduler.advance(2)
        center.setSuspended(true)
        assertNull("nothing expires while the app is away", scheduler.pendingInterval)
        scheduler.advance(600)
        center.setSuspended(false)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testCountdownWaitsForBothTheFingerAndTheForeground() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "only", duration = secs(6)))
        scheduler.advance(1)
        center.setInteracting(true)
        center.setSuspended(true)
        center.setInteracting(false)
        assertNull("the app is still in the background", scheduler.pendingInterval)
        center.setSuspended(false)
        assertEquals(5.s, scheduler.pendingInterval)
    }

    @Test
    fun testToastPresentedWhileSuspendedIsTimedOnlyInTheForeground() {
        val (center, scheduler) = makeCenter()
        center.setSuspended(true)
        val toast = ToastMessage(title = "arrived in the background", duration = secs(4))
        center.present(toast)
        assertEquals(toast.id, center.timedToastId)
        assertNull(scheduler.pendingInterval)
        center.setSuspended(false)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    // Clearing

    @Test
    fun testDismissAllStopsTheCountdown() {
        val (center, scheduler) = makeCenter()
        center.present(ToastMessage(title = "first", duration = secs(4)))
        center.present(ToastMessage(title = "second", duration = secs(4)))
        center.dismissAll()
        assertTrue(center.toasts.isEmpty())
        assertNull(center.timedToastId)
        assertNull(scheduler.pendingInterval)
    }

    @Test
    fun testDismissTopmostAdvancesTheStack() {
        val (center, scheduler) = makeCenter()
        val first = ToastMessage(title = "first", duration = secs(4))
        center.present(first)
        center.present(ToastMessage(title = "second", duration = secs(7)))
        center.dismissTopmost()
        assertEquals(listOf(first.id), center.toasts.map { it.id })
        assertEquals(first.id, center.timedToastId)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    // Duration

    @Test
    fun testAutomaticDurationUsesTheCentersDefault() {
        val (center, scheduler) = makeCenter(defaultDuration = 7.s)
        val toast = ToastMessage(title = "automatic")
        assertEquals(ToastDuration.Automatic, toast.duration)
        center.present(toast)
        assertEquals(7.s, center.displayDuration(toast))
        assertEquals(7.s, scheduler.pendingInterval)
    }

    @Test
    fun testTheDefaultDurationIsFourSeconds() {
        val (center, scheduler) = makeCenter()
        center.present(ToastStatus.Normal, title = "plain")
        assertEquals(4.s, center.defaultDuration)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testAToastsOwnDurationOverridesTheDefault() {
        val (center, scheduler) = makeCenter(defaultDuration = 7.s)
        center.present(ToastMessage(title = "quick", duration = secs(2)))
        assertEquals(2.s, scheduler.pendingInterval)
    }

    @Test
    fun testIndefiniteToastsAreNeverTimed() {
        val (center, scheduler) = makeCenter()
        val toast = ToastMessage(title = "sticky", duration = ToastDuration.Indefinite)
        center.present(toast)
        assertNull(center.displayDuration(toast))
        assertNull(center.timedToastId)
        assertNull(scheduler.pendingInterval)
    }

    @Test
    fun testANonPositiveDefaultMakesAutomaticToastsWait() {
        val (center, scheduler) = makeCenter(defaultDuration = Duration.ZERO)
        center.present(ToastMessage(title = "automatic"))
        assertNull(scheduler.pendingInterval)
    }

    @Test
    fun testSecondsMeanSeconds() {
        assertEquals(ToastDuration.Fixed(6.s), secs(6))
        assertEquals(ToastDuration.Fixed(0.5.s), secs(0.5))
        assertNull("zero still means until dismissed", secs(0).resolved(4.s))
        assertNull(secs(-1).resolved(4.s))
        assertNull(ToastDuration.Fixed(Duration.INFINITE).resolved(4.s))
    }

    // Postponing

    @Test
    fun testPostponingTakesTheToastOffScreenAndKeepsIt() {
        val (center, scheduler) = makeCenter()
        val below = ToastMessage(title = "below", duration = secs(5))
        val later = ToastMessage(title = "later", duration = secs(3))
        center.present(below)
        center.present(later)
        center.postpone(later.id)
        assertEquals(listOf(below.id), center.toasts.map { it.id })
        assertEquals(listOf(later.id), center.postponed.map { it.id })
        assertEquals("the toast beneath takes over the countdown", below.id, center.timedToastId)
        assertEquals(5.s, scheduler.pendingInterval)
    }

    @Test
    fun testRestoringBringsPostponedToastsBackWithAFreshCountdown() {
        val (center, scheduler) = makeCenter()
        val first = ToastMessage(title = "first", duration = secs(3))
        val second = ToastMessage(title = "second", duration = secs(6))
        center.present(first)
        center.present(second)
        center.postpone(first.id)
        center.postpone(second.id)
        assertTrue(center.toasts.isEmpty())
        assertNull(scheduler.pendingInterval)
        center.restorePostponed()
        assertEquals("postponed last, back in front", listOf(first.id, second.id), center.toasts.map { it.id })
        assertTrue(center.postponed.isEmpty())
        assertEquals(second.id, center.timedToastId)
        assertEquals(6.s, scheduler.pendingInterval)
    }

    @Test
    fun testPostponingAToastThatIsNotShowingDoesNothing() {
        val (center) = makeCenter()
        center.postpone(UUID.randomUUID().toString())
        assertTrue(center.postponed.isEmpty())
    }

    @Test
    fun testDismissingAPostponedToastForgetsIt() {
        val (center) = makeCenter()
        val toast = ToastMessage(title = "later")
        center.present(toast)
        center.postpone(toast.id)
        center.dismiss(toast.id)
        center.restorePostponed()
        assertTrue(center.toasts.isEmpty())
        assertTrue(center.postponed.isEmpty())
    }

    @Test
    fun testPresentingAPostponedIdAgainTakesItOutOfWaiting() {
        val (center) = makeCenter()
        val toast = ToastMessage(title = "later")
        center.present(toast)
        center.postpone(toast.id)
        center.present(toast)
        assertEquals(listOf(toast.id), center.toasts.map { it.id })
        assertTrue(center.postponed.isEmpty())
    }

    @Test
    fun testDismissAllLeavesPostponedToastsWaiting() {
        val (center) = makeCenter()
        val waiting = ToastMessage(title = "waiting")
        center.present(waiting)
        center.postpone(waiting.id)
        center.present(ToastStatus.Normal, title = "showing")
        center.dismissAll()
        assertTrue(center.toasts.isEmpty())
        assertEquals(listOf(waiting.id), center.postponed.map { it.id })
        center.discardPostponed()
        assertTrue(center.postponed.isEmpty())
    }

    @Test
    fun testPostponedToastsAreCappedAtCapacity() {
        val (center) = makeCenter(capacity = 2)
        val toasts = (0 until 3).map { ToastMessage(title = "toast $it") }
        for (toast in toasts) {
            center.present(toast)
            center.postpone(toast.id)
        }
        assertEquals("the oldest goes first", listOf(toasts[1].id, toasts[2].id), center.postponed.map { it.id })
    }

    @Test
    fun testPostponingTheLastToastReleasesTheInteraction() {
        val (center) = makeCenter()
        val toast = ToastMessage(title = "only")
        center.present(toast)
        center.setInteracting(true)
        center.postpone(toast.id)
        assertFalse(center.isInteracting)
    }
}
