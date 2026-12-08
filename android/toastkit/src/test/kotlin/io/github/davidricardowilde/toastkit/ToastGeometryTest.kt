package io.github.davidricardowilde.toastkit

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToastSwipeTest {
    private val sideways = ToastSwipeActions()
    private val leadingOnly = ToastSwipeActions(leading = ToastAction.delete(), trailing = null)
    private val trailingOnly = ToastSwipeActions(leading = null, trailing = ToastAction.later())
    private val upDown = ToastSwipeActions.vertical(up = ToastAction.later(), down = ToastAction.delete())
    private val fourWays = ToastSwipeActions(up = ToastAction.later(), down = ToastAction.delete())
    private val h = ToastSwipeAxis.Horizontal
    private val v = ToastSwipeAxis.Vertical

    @Test
    fun testASwipeMovesAlongTheOnlyAxisWithActions() {
        assertEquals(h, ToastSwipe.axis(2f, 40f, sideways))
        assertEquals(v, ToastSwipe.axis(40f, 2f, upDown))
    }

    @Test
    fun testWithActionsBothWaysTheFirstMovementPicksTheAxis() {
        assertEquals(h, ToastSwipe.axis(9f, 4f, fourWays))
        assertEquals(v, ToastSwipe.axis(-4f, -9f, fourWays))
    }

    @Test
    fun testAToastWithNoActionsSwipesSideways() {
        assertEquals(h, ToastSwipe.axis(0f, 40f, ToastSwipeActions.disabled))
    }

    @Test
    fun testTheCardFollowsTowardASideWithAnAction() {
        assertEquals(-60f, ToastSwipe.follow(-60f, h, sideways))
        assertEquals(60f, ToastSwipe.follow(60f, h, sideways))
        assertEquals(-60f, ToastSwipe.follow(-60f, v, upDown))
        assertEquals(60f, ToastSwipe.follow(60f, v, upDown))
    }

    @Test
    fun testTheCardBarelyMovesTowardASideWithoutOne() {
        assertEquals(9f, ToastSwipe.follow(50f, h, leadingOnly), 0.0001f)
        assertEquals(ToastSwipe.MAX_RESISTED, ToastSwipe.follow(500f, h, leadingOnly))
        assertEquals(-ToastSwipe.MAX_RESISTED, ToastSwipe.follow(-500f, h, trailingOnly))
        assertEquals(-ToastSwipe.MAX_RESISTED, ToastSwipe.follow(-500f, v, sideways))
    }

    @Test
    fun testASwipePastTheThresholdRunsThatSide() {
        assertEquals(ToastTrackSide.Leading, ToastSwipe.commit(-88f, -88f, h, sideways))
        assertEquals(ToastTrackSide.Trailing, ToastSwipe.commit(88f, 88f, h, sideways))
        assertEquals(ToastTrackSide.Up, ToastSwipe.commit(-88f, -88f, v, upDown))
        assertEquals(ToastTrackSide.Down, ToastSwipe.commit(88f, 88f, v, upDown))
    }

    @Test
    fun testAShortSlowSwipeSpringsBack() {
        assertNull(ToastSwipe.commit(87f, 120f, h, sideways))
        assertNull(ToastSwipe.commit(-87f, -120f, v, upDown))
    }

    @Test
    fun testAFlickCommitsEvenWhenShort() {
        assertEquals(ToastTrackSide.Trailing, ToastSwipe.commit(30f, 220f, h, sideways))
        assertEquals(ToastTrackSide.Up, ToastSwipe.commit(-30f, -220f, v, upDown))
    }

    @Test
    fun testAFlickGoesTheWayItWasThrownEvenIfItReverses() {
        assertEquals(ToastTrackSide.Leading, ToastSwipe.commit(-40f, 260f, h, sideways))
        assertEquals(ToastTrackSide.Down, ToastSwipe.commit(40f, -260f, v, upDown))
    }

    @Test
    fun testASwipeTowardASideWithoutAnActionSpringsBack() {
        assertNull(ToastSwipe.commit(200f, 400f, h, leadingOnly))
        assertNull(ToastSwipe.commit(-200f, -400f, h, trailingOnly))
        assertNull(ToastSwipe.commit(200f, 400f, v, sideways))
    }

    @Test
    fun testTheArmedEndRunsWhenLetGo() {
        assertEquals(ToastTrackSide.Leading, ToastSwipe.release(ToastTrackSide.Leading, -64f, -64f, h, sideways))
        assertEquals(ToastTrackSide.Down, ToastSwipe.release(ToastTrackSide.Down, 70f, 70f, v, upDown))
    }

    @Test
    fun testTheArmedEndWinsOverAFlickBack() {
        assertEquals(ToastTrackSide.Trailing, ToastSwipe.release(ToastTrackSide.Trailing, 70f, -300f, h, sideways))
    }

    @Test
    fun testAFlickShortOfTheArmPointStillRunsThatSide() {
        assertEquals(ToastTrackSide.Leading, ToastSwipe.release(null, -30f, -240f, h, sideways))
        assertEquals(ToastTrackSide.Up, ToastSwipe.release(null, -30f, -240f, v, fourWays))
    }

    @Test
    fun testLettingGoShortWithoutAFlickPutsTheCardBack() {
        assertNull(ToastSwipe.release(null, 40f, 90f, h, sideways))
    }

    @Test
    fun testAFlickTowardASideWithoutAnActionPutsTheCardBack() {
        assertNull(ToastSwipe.release(null, 30f, 400f, h, leadingOnly))
    }

    @Test
    fun testThePoseSagsTowardTheStacksEdgeAndCapsAt160() {
        assertEquals(4.5f, ToastDragPose.of(90f, curve = 1f, reduceMotion = false).sag, 0.0001f)
        assertEquals(-4.5f, ToastDragPose.of(-90f, curve = -1f, reduceMotion = false).sag, 0.0001f)
        assertEquals(160f, ToastDragPose.of(1_400f, curve = 1f, reduceMotion = false).sag)
    }

    @Test
    fun testThePoseFadesWithTravelDownToAFloorOf35Percent() {
        assertEquals(1f, ToastDragPose.of(0f, curve = 1f, reduceMotion = false).opacity)
        assertEquals(0.5f, ToastDragPose.of(120f, curve = 1f, reduceMotion = false).opacity, 0.0001f)
        assertEquals(0.5f, ToastDragPose.of(-120f, curve = 1f, reduceMotion = false).opacity, 0.0001f)
        assertEquals(0.35f, ToastDragPose.of(1_000f, curve = 1f, reduceMotion = false).opacity, 0.0001f)
    }

    @Test
    fun testThePoseTiltsByOneDegreePer36Dp() {
        val pose = ToastDragPose.of(72f, curve = 1f, reduceMotion = false)
        assertEquals(2f, pose.rotationDegrees, 0.0001f)
        assertEquals(72f, pose.x)
    }

    @Test
    fun testATopStackPoseMirrorsTheTiltAndPivotsOffTheTop() {
        val bottom = ToastDragPose.of(72f, curve = 1f, reduceMotion = false)
        val top = ToastDragPose.of(72f, curve = -1f, reduceMotion = false)
        assertEquals(-bottom.rotationDegrees, top.rotationDegrees, 0.0001f)
        assertEquals(1f, bottom.pivotY)
        assertEquals(0f, top.pivotY)
    }

    @Test
    fun testAnUpOrDownPoseGoesStraightAndFades() {
        val pose = ToastDragPose.of(0f, -120f, curve = 1f, reduceMotion = false)
        assertEquals(-120f, pose.y)
        assertEquals(0f, pose.sag)
        assertEquals(0f, pose.rotationDegrees)
        assertEquals(0.5f, pose.opacity, 0.0001f)
    }

    @Test
    fun testReduceMotionRemovesTheTiltAndTheSag() {
        val pose = ToastDragPose.of(200f, curve = 1f, reduceMotion = true)
        assertEquals(0f, pose.sag)
        assertEquals(0f, pose.rotationDegrees)
        assertEquals(200f, pose.x)
    }

    @Test
    fun testTheRegistryHandsBackWhatWasWrittenAndRestOtherwise() {
        val registry = ToastDragPoseRegistry()
        assertEquals(ToastDragPose.Rest, registry.pose("a"))
        val pose = ToastDragPose.of(50f, curve = 1f, reduceMotion = false)
        registry.set(pose, "a")
        assertEquals(pose, registry.pose("a"))
        registry.clear("a")
        assertEquals(ToastDragPose.Rest, registry.pose("a"))
    }
}

class ToastObstructionLayoutTest {
    private fun rect(x: Float, y: Float, w: Float, h: Float) = Rect(x, y, x + w, y + h)
    private val region = rect(0f, 59f, 390f, 702f)
    private val bottom = ToastPlacement.Anchor.Bottom
    private fun lift(anchor: ToastPlacement.Anchor, obstructions: List<Rect>) =
        ToastObstructionLayout.lift(region, anchor, obstructions)

    @Test
    fun testNothingMarkedMeansNoLift() = assertEquals(0f, lift(bottom, emptyList()))

    @Test
    fun testABarReachingIntoTheBottomLiftsTheStackByTheOverlap() =
        assertEquals(56f, lift(bottom, listOf(rect(16f, 705f, 358f, 48f))))

    @Test
    fun testTheTallestReachWins() =
        assertEquals(81f, lift(bottom, listOf(rect(0f, 741f, 390f, 103f), rect(16f, 680f, 358f, 56f))))

    @Test
    fun testAViewAlreadyOutsideTheRegionNeedsNoLift() =
        assertEquals(0f, lift(bottom, listOf(rect(0f, 761f, 390f, 83f))))

    @Test
    fun testOnlyViewsOnTheStacksOwnSideCount() {
        val toolbar = rect(0f, 59f, 390f, 52f)
        assertEquals(0f, lift(bottom, listOf(toolbar)))
        assertEquals(52f, lift(ToastPlacement.Anchor.Top, listOf(toolbar)))
    }

    @Test
    fun testViewsBesideTheStackDoNotCount() = assertEquals(0f, lift(bottom, listOf(rect(400f, 600f, 100f, 200f))))

    @Test
    fun testEmptyFramesAreIgnored() {
        assertEquals(0f, lift(bottom, listOf(rect(0f, 700f, 390f, 0f))))
        assertEquals(0f, ToastObstructionLayout.lift(Rect.Zero, bottom, listOf(region)))
    }

    @Test
    fun testTheLiftNeverExceedsTheStacksHeight() =
        assertTrue(lift(bottom, listOf(rect(0f, -100f, 390f, 2000f))) <= region.height)
}

class ToastWidthTest {
    private val available = 400.dp

    @Test
    fun testDefaultIsSixtyPercent() {
        assertEquals(ToastWidth.Fraction(0.6f), ToastWidth.Default)
        assertEquals(240f, ToastWidth.Default.resolved(available).value, 0.001f)
    }

    @Test
    fun testFractionScalesWithTheAvailableWidth() {
        assertEquals(160.dp, ToastWidth.Fraction(0.5f).resolved(320.dp))
        assertEquals(512.dp, ToastWidth.Fraction(0.5f).resolved(1024.dp))
    }

    @Test
    fun testFractionsClampToTheAvailableWidth() {
        assertEquals(available, ToastWidth.Fraction(1f).resolved(available))
        assertEquals(available, ToastWidth.Fraction(2.5f).resolved(available))
        assertEquals(0.dp, ToastWidth.Fraction(-1f).resolved(available))
    }

    @Test
    fun testFixedWidthsClamp() {
        assertEquals(320.dp, ToastWidth.Fixed(320.dp).resolved(available))
        assertEquals(available, ToastWidth.Fixed(9_999.dp).resolved(available))
        assertEquals(0.dp, ToastWidth.Fixed((-40).dp).resolved(available))
    }

    @Test
    fun testDegenerateContainersResolveToZero() {
        assertEquals(0.dp, ToastWidth.Fraction(0.6f).resolved(0.dp))
        assertEquals(0.dp, ToastWidth.Fixed(320.dp).resolved(0.dp))
        assertEquals(0.dp, ToastWidth.Fraction(0.6f).resolved((-100).dp))
    }

    @Test
    fun testNonFiniteValuesFallBackToTheAvailableWidth() {
        assertEquals(available, ToastWidth.Fraction(Float.NaN).resolved(available))
        assertEquals(available, ToastWidth.Fraction(Float.POSITIVE_INFINITY).resolved(available))
        assertEquals(available, ToastWidth.Fixed(Float.POSITIVE_INFINITY.dp).resolved(available))
    }
}
