package io.github.davidricardowilde.toastkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import kotlin.time.Duration

/** Batch dismissal, groups, scopes and the departures the stack draws, on the model alone. */
class ToastDismissalTest {

    private fun center(capacity: Int = 8, visibleDepth: Int = 3) =
        makeCenter(defaultDuration = 4.s, capacity = capacity, visibleDepth = visibleDepth)

    private val g = ToastGroup("g")

    // Groups

    @Test
    fun testDismissingAGroupRemovesOnlyItsToastsAndKeepsOrder() {
        val (center) = center()
        val first = ToastMessage(title = "first", group = ToastGroup("sync"))
        val plain = ToastMessage(title = "plain")
        val other = ToastMessage(title = "other", group = ToastGroup("upload"))
        val last = ToastMessage(title = "last", group = ToastGroup("sync"))
        listOf(first, plain, other, last).forEach(center::present)
        assertEquals(2, center.dismiss(ToastGroup("sync")))
        assertEquals(listOf(plain.id, other.id), center.toasts.map { it.id })
    }

    @Test
    fun testToastsWithoutAGroupNeverMatch() {
        val (center) = center()
        center.present(ToastStatus.Normal, title = "a")
        center.present(ToastStatus.Normal, title = "b")
        assertEquals(0, center.dismiss(ToastGroup("sync")))
        assertEquals(2, center.toasts.size)
    }

    @Test
    fun testPresentingNeverReplacesAnotherToastInTheSameGroup() {
        val (center) = center()
        center.present(ToastStatus.Normal, title = "one", group = ToastGroup("sync"))
        center.present(ToastStatus.Normal, title = "two", group = ToastGroup("sync"))
        assertEquals(listOf(ToastGroup("sync"), ToastGroup("sync")), center.toasts.map { it.group })
    }

    @Test
    fun testTheDefaultLeavesTheGroupEmpty() {
        assertNull(ToastMessage(title = "plain").group)
        assertEquals("upload:1", ToastGroup("upload:${1}").rawValue)
    }

    // Predicates

    @Test
    fun testDismissingByPredicateRemovesMatchesAndReturnsTheCount() {
        val (center) = center()
        center.present(ToastStatus.Error, title = "e1")
        center.present(ToastStatus.Normal, title = "n")
        center.present(ToastStatus.Error, title = "e2")
        assertEquals(2, center.dismiss(removal = ToastRemoval.slide()) { it.status == ToastStatus.Error })
        assertEquals(listOf("n"), center.toasts.map { it.title })
    }

    // Scopes

    private data class OnePostponed(val center: ToastCenter, val showing: ToastMessage, val postponed: ToastMessage)

    private fun centerWithOnePostponed(): OnePostponed {
        val (center) = center()
        val postponed = ToastMessage(title = "later", group = g)
        val showing = ToastMessage(title = "now", group = g)
        center.present(postponed)
        center.present(showing)
        center.postpone(postponed.id)
        return OnePostponed(center, showing, postponed)
    }

    @Test
    fun testOnScreenScopeLeavesPostponedToastsAlone() {
        val (center) = centerWithOnePostponed()
        assertEquals(1, center.dismiss(g, scope = ToastDismissalScope.OnScreen))
        assertTrue(center.toasts.isEmpty())
        assertEquals(1, center.postponed.size)
    }

    @Test
    fun testPostponedScopeLeavesTheStackAlone() {
        val (center, showing) = centerWithOnePostponed()
        assertEquals(1, center.dismiss(g, scope = ToastDismissalScope.Postponed))
        assertEquals(listOf(showing.id), center.toasts.map { it.id })
        assertTrue(center.postponed.isEmpty())
    }

    @Test
    fun testEverywhereScopeReachesBothAndCountsPostponedToasts() {
        val (center) = centerWithOnePostponed()
        assertEquals(2, center.dismiss(g, scope = ToastDismissalScope.Everywhere))
        assertTrue(center.toasts.isEmpty())
        assertTrue(center.postponed.isEmpty())
    }

    @Test
    fun testDismissingAGroupClearsPostponedToastsByDefault() {
        val (center) = centerWithOnePostponed()
        assertEquals(2, center.dismiss(g))
        assertTrue(center.postponed.isEmpty())
    }

    @Test
    fun testPlainDismissAllLeavesPostponedToastsButTheScopedOneClearsThem() {
        val (center) = centerWithOnePostponed()
        center.dismissAll()
        assertEquals(1, center.postponed.size)
        assertEquals(1, center.dismissAll(removal = null, scope = ToastDismissalScope.Everywhere))
        assertTrue(center.postponed.isEmpty())
    }

    // The countdown

    @Test
    fun testABatchThatSparesTheTopmostLeavesTheCountdownAlone() {
        val (center, scheduler) = center()
        center.present(ToastStatus.Normal, title = "a", group = g)
        center.present(ToastStatus.Normal, title = "b", group = g)
        center.present(ToastStatus.Normal, title = "top")
        val timed = center.timedToastId
        val interval = scheduler.pendingInterval
        val cancels = scheduler.cancelCount
        assertEquals(2, center.dismiss(g))
        assertEquals(timed, center.timedToastId)
        assertEquals(interval, scheduler.pendingInterval)
        assertEquals(cancels, scheduler.cancelCount)
    }

    @Test
    fun testABatchThatRemovesTheTopmostTimesTheNextToastAtFullDurationAtOnce() {
        val (center, scheduler) = center()
        val buried = ToastMessage(title = "buried")
        center.present(buried)
        center.present(ToastStatus.Normal, title = "top", group = g)
        scheduler.advance(3)
        center.dismiss(g, removal = ToastRemoval.trail())
        assertEquals(buried.id, center.timedToastId)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testABatchCancelsTheTimerAtMostOnce() {
        val (center, scheduler) = center()
        repeat(4) { center.present(ToastStatus.Normal, title = "t$it", group = g) }
        val cancels = scheduler.cancelCount
        center.dismiss(g)
        assertTrue(scheduler.cancelCount - cancels <= 1)
    }

    @Test
    fun testEmptyingTheStackReleasesTheInteraction() {
        val (center) = center()
        center.present(ToastStatus.Normal, title = "a", group = g)
        center.present(ToastStatus.Normal, title = "b", group = g)
        center.setInteracting(true)
        center.dismiss(g)
        assertFalse(center.isInteracting)
    }

    // A lifted card

    @Test
    fun testALiftedCardRemovedByCodeCancelsItsHoldAndLeavesAtOnce() {
        val (center, scheduler) = center()
        val buried = ToastMessage(title = "buried")
        val lifted = ToastMessage(title = "lifted", group = g)
        center.present(buried)
        center.present(lifted)
        center.setLifted(lifted.id)
        center.setInteracting(true)
        center.dismiss(g, removal = ToastRemoval.trail())
        assertFalse(center.isInteracting)
        assertTrue(center.departures.isEmpty())
        assertEquals(buried.id, center.timedToastId)
        assertEquals(4.s, scheduler.pendingInterval)
    }

    @Test
    fun testABatchWhileACardIsLiftedRecordsNoDepartures() {
        val (center) = center()
        val lifted = ToastMessage(title = "lifted")
        center.present(ToastStatus.Normal, title = "behind", group = g)
        center.present(lifted)
        center.setLifted(lifted.id)
        center.setInteracting(true)
        center.dismiss(g)
        assertTrue(center.departures.isEmpty())
        assertTrue("the lifted card is still held", center.isInteracting)
    }

    // Announcements

    @Test
    fun testBatchesAndDismissAllAnnounceButSingleRemovalsDoNot() {
        val (center, scheduler) = center()
        assertNull(center.batchAnnouncement)
        center.present(ToastStatus.Normal, title = "a", group = g)
        center.present(ToastStatus.Normal, title = "b", group = g)
        center.present(ToastStatus.Normal, title = "c")
        center.dismiss(g)
        assertEquals(ToastBatchAnnouncement(count = 2, serial = 1), center.batchAnnouncement)
        center.dismissAll()
        assertEquals(ToastBatchAnnouncement(count = 1, serial = 2), center.batchAnnouncement)
        val single = ToastMessage(title = "single")
        center.present(single)
        center.dismiss(single.id)
        center.present(ToastStatus.Normal, title = "expires")
        scheduler.fire()
        assertEquals(2, center.batchAnnouncement?.serial)
    }

    @Test
    fun testRemovingOnlyPostponedToastsDoesNotAnnounce() {
        val (center) = centerWithOnePostponed()
        center.dismiss(g, scope = ToastDismissalScope.OnScreen)
        val serial = center.batchAnnouncement?.serial
        center.dismiss(g, scope = ToastDismissalScope.Postponed)
        assertEquals(serial, center.batchAnnouncement?.serial)
    }

    @Test
    fun testDismissingAnEmptyStackDoesNotAnnounce() {
        val (center) = center()
        center.dismissAll()
        assertNull(center.batchAnnouncement)
    }

    @Test
    fun testTheBatchAnnouncementCarriesTheCount() {
        assertTrue(ToastStrings.batchDismissed(3).contains("3"))
    }

    // Departures

    @Test
    fun testOnlyVisibleCardsGetADepartureFrontFirstWithTheRemovalStored() {
        val (center) = center(visibleDepth = 2)
        val toasts = (0 until 4).map { ToastMessage(title = "t$it") }
        toasts.forEach(center::present)
        val trail = ToastRemoval.trail()
        center.dismissAll(removal = trail)
        assertEquals(listOf(toasts[3].id, toasts[2].id), center.departures.map { it.toast.id })
        assertEquals(listOf(0, 1), center.departures.map { it.depth })
        assertEquals(listOf(0, 1), center.departures.map { it.order })
        assertEquals(listOf(2, 2), center.departures.map { it.batchCount })
        assertTrue(center.departures.all { it.removal === trail })
    }

    @Test
    fun testABuriedCardRemovedAloneKeepsItsDepth() {
        val (center) = center()
        val toasts = (0 until 3).map { ToastMessage(title = "t$it") }
        toasts.forEach(center::present)
        center.dismiss(toasts[1].id)
        assertEquals(listOf(1), center.departures.map { it.depth })
        assertEquals(listOf(1), center.departures.map { it.batchCount })
    }

    @Test
    fun testExpiryStoresNoRemovalSoTheStacksDefaultApplies() {
        val (center, scheduler) = center()
        center.present(ToastStatus.Normal, title = "a")
        scheduler.fire()
        assertEquals(1, center.departures.size)
        assertNull(center.departures.first().removal)
    }

    @Test
    fun testCardsRunningTheirOwnExitGetNoDeparture() {
        val (center) = center()
        val flung = ToastMessage(title = "flung")
        center.present(flung)
        center.present(ToastStatus.Normal, title = "top")
        center.beginOwnExit(flung.id)
        center.dismissAll(removal = ToastRemoval.slide())
        assertEquals(listOf("top"), center.departures.map { it.toast.title })
        assertEquals(listOf(1), center.departures.map { it.batchCount })
    }

    @Test
    fun testOwnExitMarksForGoneToastsArePrunedOnTheNextChange() {
        val (center) = center()
        val flung = ToastMessage(title = "flung")
        center.present(flung)
        center.beginOwnExit(flung.id)
        center.dismiss(flung.id)
        center.present(ToastStatus.Normal, title = "next")
        assertTrue(center.ownExitIds.isEmpty())
    }

    @Test
    fun testAnUnknownToastCannotBeMarkedAsExiting() {
        val (center) = center()
        center.beginOwnExit(UUID.randomUUID().toString())
        assertTrue(center.ownExitIds.isEmpty())
    }

    @Test
    fun testPresentingAnIdAgainDropsItsDeparture() {
        val (center) = center()
        val toast = ToastMessage(title = "again")
        center.present(toast)
        center.dismiss(toast.id)
        assertEquals(1, center.departures.size)
        center.present(toast)
        assertTrue(center.departures.isEmpty())
    }

    @Test
    fun testFinishingAndClearingDepartures() {
        val (center) = center()
        val first = ToastMessage(title = "first")
        center.present(first)
        center.present(ToastStatus.Normal, title = "second")
        center.dismissAll()
        assertEquals(2, center.departures.size)
        center.finishDeparture(center.departures.first { it.toast.id == first.id }.token)
        assertEquals(listOf("second"), center.departures.map { it.toast.title })
        center.clearDepartures()
        assertTrue(center.departures.isEmpty())
    }

    @Test
    fun testAStaleDepartureTokenCannotEndALaterDepartureOfTheSameToast() {
        val (center) = center()
        val toast = ToastMessage(title = "again")
        center.present(toast)
        center.dismiss(toast.id)
        val staleToken = center.departures.first().token
        center.present(toast)
        center.dismiss(toast.id)
        assertEquals(1, center.departures.size)
        assertNotEquals(staleToken, center.departures.first().token)
        center.finishDeparture(staleToken)
        assertEquals(1, center.departures.size)
    }

    @Test
    fun testAStaleLiftedIdIsForgottenSoLaterRemovalsGetDepartures() {
        val (center) = center()
        val toast = ToastMessage(title = "top")
        center.present(ToastStatus.Normal, title = "behind")
        center.present(toast)
        center.setLifted(UUID.randomUUID().toString())
        center.dismiss(toast.id)
        assertEquals(listOf(toast.id), center.departures.map { it.toast.id })
    }

    @Test
    fun testDeparturesOlderThanFiveSecondsArePruned() {
        val (center, scheduler) = center()
        val old = ToastMessage(title = "old")
        center.present(old)
        center.dismiss(old.id)
        scheduler.advance(4)
        center.present(ToastStatus.Normal, title = "a")
        assertEquals(1, center.departures.size)
        scheduler.advance(2)
        center.present(ToastStatus.Normal, title = "b")
        assertTrue(center.departures.isEmpty())
    }

    @Test
    fun testDeparturesAreCappedAtCapacityPlusVisibleDepth() {
        val (center) = center(capacity = 2, visibleDepth = 1)
        repeat(8) {
            val toast = ToastMessage(title = "t$it")
            center.present(toast)
            center.dismiss(toast.id)
        }
        assertEquals(3, center.departures.size)
        assertEquals("t7", center.departures.last().toast.title)
    }

    @Test
    fun testACapacityDropAddsADepartureForTheVisibleCardItTakes() {
        val (center) = center(capacity = 2)
        val oldest = ToastMessage(title = "oldest")
        center.present(oldest)
        center.present(ToastStatus.Normal, title = "middle")
        center.present(ToastStatus.Normal, title = "arrival")
        assertEquals(2, center.toasts.size)
        assertEquals(listOf(oldest.id), center.departures.map { it.toast.id })
        assertEquals(listOf(1), center.departures.map { it.depth })
        assertNull(center.departures.first().removal)
    }

    @Test
    fun testPostponingAddsADeparture() {
        val (center) = center()
        val toast = ToastMessage(title = "later")
        center.present(ToastStatus.Normal, title = "behind")
        center.present(toast)
        center.postpone(toast.id)
        assertEquals(listOf(toast.id), center.departures.map { it.toast.id })
        assertEquals(listOf(toast.id), center.postponed.map { it.id })
    }

    // Planning

    @Test
    fun testThePlannerSkipsCardsThatAreNotRemovedVisibleOrFree() {
        val toasts = (0 until 4).map { ToastMessage(title = "t$it") }
        val plan = ToastDeparture.plan(
            removing = toasts.map { it.id }.toSet(),
            toasts = toasts,
            visibleDepth = 3,
            removal = null,
            excluding = setOf(toasts[2].id),
            at = Duration.ZERO,
        )
        assertEquals(listOf(toasts[3].id, toasts[1].id), plan.map { it.toast.id })
        assertEquals(listOf(0, 2), plan.map { it.depth })
        assertEquals(listOf(0, 1), plan.map { it.order })
    }
}
