package io.github.davidricardowilde.toastkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.asin

class ToastTrackGeometryTest {
    private fun geometry(curve: Float = 1f, scale: Float = 1f) = ToastTrackGeometry(351f, 390f, curve, scale)
    private fun height(track: ToastTrackGeometry) = track.cardOffset(0f).second
    private val eps = 0.0001f

    @Test
    fun testBandIsFlatAtTheCrestAndBendsEvenlyBothWays() {
        val track = geometry()
        assertEquals(0f, track.sag(0f))
        assertEquals(track.sag(-130f), track.sag(130f))
        assertEquals(9.44f, track.sag(130f), 0.01f)
    }

    @Test
    fun testBandBendsTowardTheStacksEdge() {
        assertTrue(geometry(1f).bandY(150f) > geometry(1f).bandY(0f))
        assertTrue(geometry(-1f).bandY(150f) < geometry(-1f).bandY(0f))
    }

    @Test
    fun testLiftedCardRisesOnABottomStackAndDropsOnATopOne() {
        assertEquals(0f to -44f, geometry(1f).cardOffset(0f))
        assertEquals(44f, height(geometry(-1f)))
    }

    @Test
    fun testCarriedCardFollowsTheBandAndTurnsWithIt() {
        val bottom = geometry(1f)
        val top = geometry(-1f)
        assertEquals(bottom.sag(80f) - 44f, bottom.cardOffset(80f).second, eps)
        assertEquals(-(top.sag(80f) - 44f), top.cardOffset(80f).second, eps)
        assertEquals(asin(0.1f), bottom.tilt(90f), eps)
        assertEquals(-asin(0.1f), top.tilt(90f), eps)
        assertEquals(0f, bottom.tilt(0f))
    }

    @Test
    fun testTrackCrestSitsUnderTheLiftedCard() {
        for (track in listOf(geometry(1f), geometry(-1f))) {
            val crest = track.crestY - track.scaledHeight / 2 + track.trackOffset
            assertEquals(height(track), crest, eps)
            assertEquals(height(track), track.liftedCenterY)
        }
        assertEquals(-31f, geometry(1f).trackOffset)
        assertEquals(31f, geometry(-1f).trackOffset)
    }

    @Test
    fun testATopStackIsTheMirrorImageOfABottomOne() {
        val bottom = geometry(1f)
        val top = geometry(-1f)
        for (x in listOf(-150f, -64f, 0f, 90f, 140f)) {
            assertEquals(-bottom.cardOffset(x).second, top.cardOffset(x).second, eps)
            assertEquals(-bottom.tilt(x), top.tilt(x), eps)
            val bottomLabel = bottom.labelY(x) - bottom.scaledHeight / 2 + bottom.trackOffset
            val topLabel = top.labelY(x) - top.scaledHeight / 2 + top.trackOffset
            assertEquals(-bottomLabel, topLabel, eps)
        }
        assertEquals(74f, top.cardOffsetVertically(30f).second)
        assertEquals(-74f, bottom.cardOffsetVertically(-30f).second)
    }

    @Test
    fun testTheBandIsWideEnoughToCarryItsLabelsAboveTheFinger() {
        assertEquals(72f, ToastTrackGeometry.BAND_THICKNESS)
        assertTrue(ToastTrackGeometry.LABEL_LIFT + 15 <= ToastTrackGeometry.BAND_THICKNESS / 2)
        assertTrue(ToastTrackGeometry.CREST_INSET >= ToastTrackGeometry.BAND_THICKNESS / 2)
    }

    @Test
    fun testLabelsRideAwayFromTheStacksEdge() {
        val bottom = geometry(1f)
        val top = geometry(-1f)
        assertEquals(bottom.bandY(0f) - 16f, bottom.labelY(0f))
        assertEquals(bottom.bandY(140f) - 16f, bottom.labelY(140f), eps)
        assertEquals(top.bandY(0f) + 16f, top.labelY(0f))
        assertEquals(top.bandY(140f) + 16f, top.labelY(140f), eps)
    }

    @Test
    fun testLabelsOnABottomStackClearAThumbPressingTheMiddleOfTheCard() {
        val track = geometry(1f)
        val x = track.labelCenter
        val labelCenter = track.labelY(x) - track.scaledHeight / 2 + track.trackOffset
        assertTrue(labelCenter + 15 <= -31)
    }

    @Test
    fun testScaleDoesNotMoveTheArmingDistance() {
        val track = geometry(scale = 1.5f)
        assertNull(track.armedSide(63f))
        assertEquals(ToastTrackSide.Trailing, track.armedSide(64f))
    }

    @Test
    fun testScaledCrestStaysUnderTheLiftedCardOnEitherEdge() {
        for (curve in listOf(1f, -1f)) {
            val track = geometry(curve, scale = 2f)
            assertEquals(height(track), track.crestY - track.scaledHeight / 2 + track.trackOffset, eps)
        }
    }

    @Test
    fun testLabelsSitBetweenTheLiftedCardAndTheSide() {
        val track = geometry()
        assertEquals(140.375f, track.labelCenter, eps)
        assertEquals(97.25f, track.labelWidth, eps)
        assertEquals(-140.375f, track.labelX(ToastTrackSide.Leading), eps)
        assertEquals(140.375f, track.labelX(ToastTrackSide.Trailing), eps)
    }

    @Test
    fun testCarryStopsShortOfTheLabelAndOnlyTowardActions() {
        val track = geometry()
        assertEquals(-40f, track.carry(-40f, leading = true, trailing = true))
        assertEquals(130.375f, track.carry(500f, leading = true, trailing = true), eps)
        assertEquals(0f, track.carry(-500f, leading = false, trailing = true))
        assertEquals(0f, track.carry(500f, leading = true, trailing = false))
    }

    @Test
    fun testAnActionArmsAfterSixtyFourDp() {
        val track = geometry()
        assertNull(track.armedSide(63f))
        assertNull(track.armedSide(-63f))
        assertEquals(ToastTrackSide.Leading, track.armedSide(-64f))
        assertEquals(ToastTrackSide.Trailing, track.armedSide(64f))
    }

    @Test
    fun testANarrowCardStillLeavesTheArmingDistanceToCarry() {
        val tight = ToastTrackGeometry(184f, 184f, 1f)
        assertTrue(tight.labelCenter - 10 < ToastTrackGeometry.ARM_DISTANCE)
        assertEquals(ToastTrackGeometry.ARM_DISTANCE, tight.carryLimit)
        assertTrue(tight.labelWidth >= 0)
    }

    @Test
    fun testUpAndDownLabelsSitBesideTheVerticalBand() {
        val track = geometry()
        assertEquals(-80f, track.verticalLabelY(ToastTrackSide.Up))
        assertEquals(80f, track.verticalLabelY(ToastTrackSide.Down))
        assertEquals(-140.375f, track.verticalLabelX, eps)
        assertTrue(track.labelCenter - track.labelWidth / 2 > ToastTrackGeometry.BAND_THICKNESS / 2)
    }

    @Test
    fun testVerticalCarryStopsJustPastArmingAndOnlyTowardActions() {
        val track = geometry()
        assertEquals(-40f, track.carryVertically(-40f, up = true, down = true))
        assertEquals(72f, track.carryVertically(500f, up = true, down = true))
        assertEquals(0f, track.carryVertically(-500f, up = false, down = true))
        assertEquals(0f, track.carryVertically(500f, up = true, down = false))
    }

    @Test
    fun testAnUpOrDownActionArmsAfterSixtyFourDp() {
        val track = geometry()
        assertNull(track.armedSide(-63f, ToastSwipeAxis.Vertical))
        assertEquals(ToastTrackSide.Up, track.armedSide(-64f, ToastSwipeAxis.Vertical))
        assertEquals(ToastTrackSide.Down, track.armedSide(64f, ToastSwipeAxis.Vertical))
    }

    @Test
    fun testCarryAxisChoice() {
        val sideways = ToastSwipeActions()
        val upDown = ToastSwipeActions.vertical(up = ToastAction.later(), down = ToastAction.delete())
        val fourWays = ToastSwipeActions(up = ToastAction.later(), down = ToastAction.delete())
        val h = ToastSwipeAxis.Horizontal
        val v = ToastSwipeAxis.Vertical
        assertEquals(h, ToastTrackGeometry.carryAxis(0f, 0f, null, sideways))
        assertEquals(v, ToastTrackGeometry.carryAxis(0f, 0f, null, upDown))
        assertNull(ToastTrackGeometry.carryAxis(50f, 0f, null, ToastSwipeActions.disabled))
        assertNull(ToastTrackGeometry.carryAxis(5f, 5f, null, fourWays))
        assertEquals(v, ToastTrackGeometry.carryAxis(3f, -9f, null, fourWays))
        assertEquals(h, ToastTrackGeometry.carryAxis(-9f, 3f, null, fourWays))
        // A diagonal drag stays where it is until the other way leads by more than 16 dp.
        assertEquals(h, ToastTrackGeometry.carryAxis(40f, 50f, h, fourWays))
        assertEquals(v, ToastTrackGeometry.carryAxis(40f, 57f, h, fourWays))
        assertEquals(h, ToastTrackGeometry.carryAxis(57f, -40f, v, fourWays))
    }

    @Test
    fun testWashIsSolidThenFadesToNothingAtTheCentre() {
        val stops = ToastTrackWash.leadingStops(1f / 3f)
        assertEquals(0f to 1f, stops.first())
        assertEquals(1f / 6f, stops[1].first, eps)
        assertEquals(1f, stops[1].second)
        assertEquals(0.5f to 0f, stops.last())
        for ((earlier, later) in stops.zipWithNext()) {
            assertTrue(earlier.first <= later.first)
            assertTrue(earlier.second >= later.second)
        }
        assertEquals(0.25f, ToastTrackWash.leadingStops(0.5f)[1].first, eps)
        assertEquals(0.125f, ToastTrackWash.leadingStops(0.25f)[1].first, eps)
    }
}

class ToastActionTest {
    @Test
    fun testActionIdDefaultsToItsTitle() {
        assertEquals("Archive", ToastAction(title = "Archive").id)
        assertEquals("archive", ToastAction(id = "archive", title = "Archive").id)
    }

    @Test
    fun testCustomActionsDismissUnlessToldOtherwise() {
        assertEquals(ToastAction.Effect.Dismiss, ToastAction(title = "Archive").effect)
        assertEquals(ToastAction.Effect.Postpone, ToastAction(title = "Snooze", effect = ToastAction.Effect.Postpone).effect)
    }

    @Test
    fun testEveryToastSwipesToDeleteAndLaterByDefault() {
        val swipes = ToastMessage(title = "plain").swipeActions
        assertEquals(ToastSwipeActions.standard, swipes)
        assertEquals(ToastAction.DELETE_ID, swipes.leading?.id)
        assertEquals(ToastAction.LATER_ID, swipes.trailing?.id)
        assertNull("taps pass through unless asked for", ToastMessage(title = "plain").tapAction)
    }

    @Test
    fun testDeleteRemovesTheToastAndLaterPostponesIt() {
        val delete = ToastAction.delete()
        val later = ToastAction.later()
        assertEquals(ToastAction.Role.Destructive, delete.role)
        assertEquals(ToastAction.Effect.Dismiss, delete.effect)
        assertNotNull(delete.icon)
        assertNotNull(delete.confirmation)
        assertEquals(ToastAction.Role.Standard, later.role)
        assertEquals(ToastAction.Effect.Postpone, later.effect)
        assertNotNull(later.subtitle)
        assertNotNull(later.icon)
    }
}
