package nx.pingwheel.common.render;

import java.util.List;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Time/geometry oracles use caller-set durations, endpoints and halfway symmetry. */
class SpatialOverlayTransitionsTest {

	private static SpatialOverlayTransitions<String, String> model(int capacity) {
		return new SpatialOverlayTransitions<>(1000L, capacity, 0.5);
	}

	private static SpatialOverlayTransitions.Target<String, String> target(String key) {
		return new SpatialOverlayTransitions.Target<>(key, 20.0, 40.0, 2.0, 0.8, 0.0, 10.0, key);
	}

	private static SpatialOverlayTransitions.State<String, String> only(
		List<SpatialOverlayTransitions.State<String, String>> states) {
		assertEquals(1, states.size());
		return states.getFirst();
	}

	@Test
	void appearanceStartsHiddenAtEntryAndReachesExactEndpointInFiniteTime() {
		var model = model(8);
		var initial = only(model.update(List.of(target("a")), 0L, false));
		assertEquals(0.0, initial.x());
		assertEquals(10.0, initial.y());
		assertEquals(1.0, initial.scale());
		assertEquals(0.0, initial.alpha());
		var half = only(model.update(List.of(target("a")), 500L, false));
		assertEquals(10.0, half.x(), 1.0e-12);
		assertEquals(25.0, half.y(), 1.0e-12);
		assertEquals(1.5, half.scale(), 1.0e-12);
		assertEquals(0.4, half.alpha(), 1.0e-12);
		var finalState = only(model.update(List.of(target("a")), 1000L, false));
		assertEquals(20.0, finalState.x());
		assertEquals(40.0, finalState.y());
		assertEquals(2.0, finalState.scale());
		assertEquals(0.8, finalState.alpha());
	}

	@Test
	void samplingMoreFramesDoesNotRestartAnUnchangedTransition() {
		var sparse = model(8);
		var dense = model(8);
		var targets = List.of(target("a"));
		sparse.update(targets, 0L, false);
		dense.update(targets, 0L, false);
		for (long time = 50L; time < 500L; time += 50L) {
			dense.update(targets, time, false);
		}
		assertEquals(only(sparse.update(targets, 500L, false)), only(dense.update(targets, 500L, false)));
	}

	@Test
	void easingStartsAndEndsMoreGentlyThanTheMiddleWithoutOvershoot() {
		var model = model(8);
		var targets = List.of(target("a"));
		model.update(targets, 0L, false);
		var early = only(model.update(targets, 100L, false));
		var middleBefore = only(model.update(targets, 450L, false));
		var middleAfter = only(model.update(targets, 550L, false));
		var late = only(model.update(targets, 900L, false));
		var end = only(model.update(targets, 1000L, false));
		double centralTravel = middleAfter.x() - middleBefore.x();
		assertTrue(early.x() > 0.0 && early.x() < centralTravel);
		assertTrue(end.x() - late.x() > 0.0 && end.x() - late.x() < centralTravel);
		assertTrue(early.alpha() > 0.0 && late.alpha() < 0.8);
		assertEquals(end, only(model.update(targets, 2000L, false)));
	}

	@Test
	void exitStartsContinuouslyThenFadesAndReleasesDataEvenWhenCalledEveryFrame() {
		var model = model(8);
		model.update(List.of(target("a")), 0L, true);
		var startExit = only(model.update(List.of(), 100L, false));
		assertFalse(startExit.present());
		assertEquals(20.0, startExit.x());
		assertEquals(0.8, startExit.alpha());
		for (long time = 200L; time < 600L; time += 100L) {
			model.update(List.of(), time, false);
		}
		var halfway = only(model.update(List.of(), 600L, false));
		assertEquals(0.4, halfway.alpha(), 1.0e-12);
		assertEquals(10.0, halfway.x(), 1.0e-12);
		assertTrue(model.update(List.of(), 1100L, false).isEmpty());
		assertTrue(model.isEmpty());
	}

	@Test
	void reappearingKeyResumesFromItsDisplayedExitRatherThanRestartingAppearance() {
		var model = model(8);
		model.update(List.of(target("a")), 0L, true);
		model.update(List.of(), 100L, false);
		var before = only(model.update(List.of(), 600L, false));
		var reappeared = only(model.update(List.of(target("a")), 600L, false));
		assertTrue(reappeared.present());
		assertEquals(before.x(), reappeared.x());
		assertEquals(before.y(), reappeared.y());
		assertEquals(before.scale(), reappeared.scale());
		assertEquals(before.alpha(), reappeared.alpha());
		var midway = only(model.update(List.of(target("a")), 1100L, false));
		assertEquals(15.0, midway.x(), 1.0e-12);
		assertEquals(0.6, midway.alpha(), 1.0e-12);
		assertEquals(1, model.retainedSize());
	}

	@Test
	void keyReappearingAfterExitLifetimeStartsFreshInsteadOfRevivingRemovedContent() {
		var model = model(8);
		model.update(List.of(target("a")), 0L, true);
		model.update(List.of(), 100L, false);
		assertTrue(model.update(List.of(), 1100L, false).isEmpty());
		var returned = only(model.update(List.of(target("a")), 1200L, false));
		assertEquals(0.0, returned.alpha());
		assertEquals(0.0, returned.x());
		assertEquals(1, model.retainedSize());
	}

	@Test
	void modeSwitchKeepsOldDetachedContentOnlyUntilItsOwnExitDeadline() {
		var model = model(8);
		model.update(List.of(target("radial")), 0L, true);
		var switching = model.update(List.of(target("list")), 100L, false);
		assertEquals(List.of("radial", "list"), switching.stream().map(SpatialOverlayTransitions.State::key).toList());
		assertFalse(switching.get(0).present());
		assertTrue(switching.get(1).present());
		var finished = only(model.update(List.of(target("list")), 1100L, false));
		assertEquals("list", finished.key());
		assertEquals(0.8, finished.alpha());
	}

	@Test
	void retargetingIsContinuousAndReducedMotionMovesImmediatelyWithoutChangingOpacity() {
		var model = model(8);
		model.update(List.of(target("a")), 0L, true);
		var moved = new SpatialOverlayTransitions.Target<>("a", 100.0, 80.0, 1.0, 0.25, 90.0, 70.0, "new label");
		var start = only(model.update(List.of(moved), 100L, false));
		assertEquals(20.0, start.x());
		assertEquals(0.8, start.alpha());
		var half = only(model.update(List.of(moved), 600L, false));
		assertEquals(60.0, half.x(), 1.0e-12);
		assertEquals(0.525, half.alpha(), 1.0e-12);
		var reduced = only(model.update(List.of(moved), 700L, true));
		assertEquals(100.0, reduced.x());
		assertEquals(80.0, reduced.y());
		assertEquals(1.0, reduced.scale());
		assertEquals(0.25, reduced.alpha());
		assertEquals("new label", reduced.data());
		assertTrue(model.update(List.of(), 700L, true).isEmpty());
	}

	@Test
	void rewindCannotRewindTheDisplayedTransitionAndLargeGapCompletesIt() {
		var model = model(8);
		var targets = List.of(target("a"));
		model.update(targets, 0L, false);
		var half = model.update(targets, 500L, false);
		assertEquals(half, model.update(targets, 100L, false));
		assertEquals(0.8, only(model.update(targets, 1_000_000L, false)).alpha());
	}

	@Test
	void churnCannotGrowCachePastBoundAndCurrentTargetsReplaceOutgoingOnes() {
		var model = model(2);
		model.update(List.of(target("a"), target("b")), 0L, true);
		for (int i = 0; i < 20; i++) {
			var states = model.update(List.of(target("left" + i), target("right" + i)), i + 1L, false);
			assertEquals(2, model.retainedSize());
			assertTrue(states.stream().allMatch(SpatialOverlayTransitions.State::present));
		}
		var overloaded = model.update(List.of(target("x"), target("y"), target("z")), 30L, true);
		assertEquals(List.of("x", "y"), overloaded.stream().map(SpatialOverlayTransitions.State::key).toList());
		model.update(List.of(), 31L, false);
		assertTrue(model.update(List.of(), 1031L, false).isEmpty());
	}

	@Test
	void disposalAllowsAFreshClockAndNoStateFromPriorSession() {
		var model = model(2);
		model.update(List.of(target("old")), 100_000L, true);
		model.clear();
		assertTrue(model.isEmpty());
		var fresh = only(model.update(List.of(target("new")), 0L, false));
		assertEquals("new", fresh.key());
		assertEquals(0.0, fresh.alpha());
		assertEquals(0.4, only(model.update(List.of(target("new")), 500L, false)).alpha(), 1.0e-12);
	}

	@Test
	void synchronizedRelayoutCommitsAnchorsTogetherButKeepsScaleAndBothCoverageChannelsEasing() {
		var model = model(8);
		model.update(List.of(target("a")), 0L, true);
		var moved = new SpatialOverlayTransitions.Target<>("a", 100.0, 80.0, 1.0, 0.2,
			90.0, 70.0, "resized geometry", null, 0.4);
		var first = only(model.update(List.of(moved), 100L, false, true));
		assertEquals(100.0, first.x());
		assertEquals(80.0, first.y());
		assertEquals(2.0, first.scale(), "relayout does not snap scale");
		assertEquals(0.8, first.alpha());
		assertEquals(0.8, first.backgroundAlpha());
		var half = only(model.update(List.of(moved), 600L, false));
		assertEquals(100.0, half.x(), "an unchanged next frame cannot resume the old Cartesian interpolation");
		assertEquals(80.0, half.y());
		assertEquals(1.5, half.scale());
		assertEquals(0.5, half.alpha(), 1.0e-12);
		assertEquals(0.6, half.backgroundAlpha(), 1.0e-12);
	}

	@Test
	void sharedGeometryRebaseKeepsDetachedPaintAndCurrentFollowerOnTheSameCenterWithoutAdvancingTime() {
		var model = model(8);
		model.update(List.of(target("a"), rayTarget(100, 1, 0)), 0, true);
		model.update(List.of(rayTarget(100, 1, 0)), 100, false);
		model.translateGeometry(30, -20);
		var states = model.update(List.of(new SpatialOverlayTransitions.Target<>("follow", 140, 0, 2, 0.8,
			70, 0, "follow", new SpatialOverlayTransitions.Ray(40, 0, 1, 0))), 100, false);
		var detached = states.stream().filter(state -> state.key().equals("a")).findFirst().orElseThrow();
		assertFalse(detached.present());
		assertEquals(50, detached.x());
		assertEquals(20, detached.y());
		assertEquals(0.8, detached.alpha());
		assertEquals(0.8, detached.backgroundAlpha());
		var follower = states.stream().filter(state -> state.key().equals("follow")).findFirst().orElseThrow();
		assertEquals(140, follower.x());
		assertEquals(0, follower.y());
		assertEquals(0.8, follower.alpha());
	}

	private static SpatialOverlayTransitions.Target<String, String> rayTarget(double radius, double ux, double uy) {
		return new SpatialOverlayTransitions.Target<>("follow", 10 + radius * ux, 20 + radius * uy, 2, 0.8,
			10 + 30 * ux, 20 + 30 * uy, "follow", new SpatialOverlayTransitions.Ray(10, 20, ux, uy));
	}

	@Test
	void firstAppearanceFollowsTheCurrentRayButAnExitingTitleResumesFromItsDisplayedPosition() {
		var sparse = model(8); var dense = model(8);
		var target = rayTarget(100, 1, 0);
		sparse.update(List.of(target), 0, false); dense.update(List.of(target), 0, false);
		for (long time = 50; time < 500; time += 50) dense.update(List.of(target), time, false);
		assertEquals(only(sparse.update(List.of(target), 500, false)), only(dense.update(List.of(target), 500, false)));
		var turned = only(dense.update(List.of(rayTarget(100, 0, -1)), 500, false));
		assertEquals(10, turned.x()); assertEquals(-45, turned.y(), 1e-12);
		assertEquals(0.4, turned.alpha(), 1e-12, "turn does not restart fade");
		assertEquals(turned, only(dense.update(List.of(rayTarget(100, 0, -1)), 100, false)), "rewind cannot rewind radial easing");
		var settled = only(dense.update(List.of(rayTarget(100, 0, -1)), 1000, false));
		assertEquals(10, settled.x()); assertEquals(-80, settled.y()); assertEquals(0.8, settled.alpha());
		var exiting = only(dense.update(List.of(), 1001, false));
		assertFalse(exiting.present()); assertEquals(settled.x(), exiting.x()); assertEquals(settled.y(), exiting.y());
		@NotNull var left = rayTarget(100, -1, 0);
		@NotNull var resumed = only(dense.update(List.of(left), 1001, false));
		assertTrue(resumed.present());
		assertEquals(exiting.x(), resumed.x()); assertEquals(exiting.y(), resumed.y());
		@NotNull var half = only(dense.update(List.of(left), 1501, false));
		assertEquals(-40, half.x(), 1e-12); assertEquals(-30, half.y(), 1e-12);
		@NotNull var arrived = only(dense.update(List.of(left), 2001, false));
		assertEquals(-90, arrived.x()); assertEquals(20, arrived.y());
		assertEquals(1, dense.retainedSize());
	}

	@Test
	void retainedTitleEasesToTheLivePointerOnOneClockThenResumesRadialFollowing() {
		@NotNull var model = model(1);
		long start = 123_000L;
		@NotNull var home = new SpatialOverlayTransitions.Target<>("follow", 90, 220, 2, 0.8, 10, 20, "follow");
		model.update(List.of(home), start - 1, true);
		@NotNull var fixed = rayTarget(40, 0, 1); // (10,60)
		@NotNull var first = only(model.update(List.of(fixed), start, false));
		assertEquals(90, first.x()); assertEquals(220, first.y());
		@NotNull var early = only(model.update(List.of(fixed), start + 250, false));
		assertTrue(early.y() > 180 && early.y() < 220, "ease in more gently than linear travel");
		assertEquals(2 * (early.x() - 90), early.y() - 220, 1e-9, "stay on the straight segment");
		@NotNull var half = only(model.update(List.of(fixed), start + 500, false));
		assertEquals(50, half.x(), 1e-12); assertEquals(140, half.y(), 1e-12);
		assertEquals(half, only(model.update(List.of(fixed), start + 300, false)));

		@NotNull var step = only(model.update(List.of(rayTarget(116, 0, 1)), start + 550, false));
		assertTrue(step.y() > 136 && step.y() < 140, "move toward (10,136), not back toward the original Y of 220");
		assertEquals(10 * (step.y() - 140), step.x() - 50, 1e-9, "turn from the last displayed point");
		@NotNull var right = rayTarget(140, 1, 0);
		assertEquals(step, only(model.update(List.of(right), start + 550, false)), "no time, no jump");
		@NotNull var next = only(model.update(List.of(right), start + 750, false));
		assertTrue(next.x() > step.x() && next.x() < 150 && next.y() < step.y() && next.y() > 20);
		assertEquals((next.x() - step.x()) * (20 - step.y()), (next.y() - step.y()) * (150 - step.x()), 1e-9);
		@NotNull var arrived = only(model.update(List.of(right), start + 1000, false));
		assertEquals(150, arrived.x()); assertEquals(20, arrived.y(), "retargets keep the original deadline");

		@NotNull var up = rayTarget(200, 0, -1);
		@NotNull var turned = only(model.update(List.of(up), start + 1100, false));
		assertEquals(10, turned.x(), "once acquired, direction follows immediately");
		assertTrue(turned.y() < -120 && turned.y() > -180, "only the radius eases from 140 to 200");
		assertEquals(-180, only(model.update(List.of(up), start + 2100, false)).y(), 1e-12);
	}

	@Test
	void pureCenterRebaseDoesNotFinishOrRestartTheReturnHome() {
		@NotNull var model = model(1);
		model.update(List.of(rayTarget(100, 1, 0)), 0, true); // (110,20) returning to (20,40)
		model.update(List.of(target("follow")), 100, false);
		@NotNull var half = only(model.update(List.of(target("follow")), 600, false));
		assertEquals(65, half.x(), 1e-12); assertEquals(30, half.y(), 1e-12);
		model.translateGeometry(30, -20);
		@NotNull var home = new SpatialOverlayTransitions.Target<>("follow", 50, 20, 2, 0.8, 30, -10, "follow");
		@NotNull var shifted = only(model.update(List.of(home), 600, false, true));
		assertEquals(half.x() + 30, shifted.x(), 1e-12); assertEquals(half.y() - 20, shifted.y(), 1e-12);
		@NotNull var end = only(model.update(List.of(home), 1100, false));
		assertEquals(50, end.x(), 1e-12); assertEquals(20, end.y(), 1e-12);
	}

	@Test
	void interruptedTakeoverReturnsFromTheDisplayedPoseAndRefocusSurvivesACenterRebase() {
		@NotNull var model = model(1);
		@NotNull var home = target("follow");
		@NotNull var right = rayTarget(100, 1, 0);
		model.update(List.of(home), 0, true);
		model.update(List.of(right), 100, false);
		@NotNull var displayed = only(model.update(List.of(right), 600, false));
		assertEquals(65, displayed.x(), 1e-12); assertEquals(30, displayed.y(), 1e-12);
		@NotNull var lost = only(model.update(List.of(home), 600, false));
		assertEquals(displayed.x(), lost.x()); assertEquals(displayed.y(), lost.y());
		@NotNull var refocused = only(model.update(List.of(rayTarget(100, 0, -1)), 1100, false));
		assertEquals(42.5, refocused.x(), 1e-12, "halfway back to (20,40), not home yet");
		assertEquals(35, refocused.y(), 1e-12);

		model.translateGeometry(30, -20);
		@NotNull var shifted = new SpatialOverlayTransitions.Target<>("follow", 40, -100, 2, 0.8,
			40, -30, "follow", new SpatialOverlayTransitions.Ray(40, 0, 0, -1));
		@NotNull var half = only(model.update(List.of(shifted), 1600, false, true));
		assertEquals(56.25, half.x(), 1e-12, "both ends translate without restarting the interval");
		assertEquals(-42.5, half.y(), 1e-12);
	}

	@Test
	void radiusChangeOnFirstPostDeadlineSampleEasesOnTheSameRayInsteadOfJumping() {
		@NotNull var model = model(1); @NotNull var control = model(1);
		long started = 100L; long deadline = started + 1000L;
		@NotNull var resting = target("follow");
		@NotNull var following = rayTarget(100, 0, 1); // (10,120)
		@NotNull var changed = rayTarget(200, 0, 1); // (10,220)
		model.update(List.of(resting), 0L, true); control.update(List.of(resting), 0L, true);
		model.update(List.of(following), started, false); control.update(List.of(following), started, false);
		@NotNull var beforeDeadline = only(model.update(List.of(following), deadline - 1L, false));
		assertTrue(beforeDeadline.y() > 119.0 && beforeDeadline.y() < 120.0, "last sample is near the old radius");
		control.update(List.of(following), deadline, false);
		@NotNull var firstAfterDeadline = only(model.update(List.of(changed), deadline + 1L, false));
		assertEquals(10.0, firstAfterDeadline.x(), 1e-12, "the post-deadline title stays on the same ray");
		assertTrue(firstAfterDeadline.y() > 120.0 && firstAfterDeadline.y() < 220.0, "the changed radius is eased, not jumped");
		assertEquals(only(control.update(List.of(changed), deadline + 1L, false)), firstAfterDeadline,
			"a frame at the old deadline yields the same eased sample");
		@NotNull var arrived = only(model.update(List.of(changed), deadline + 1500L, false));
		assertEquals(10.0, arrived.x()); assertEquals(220.0, arrived.y(), "the new radius arrives exactly in finite time");
	}

	@Test
	void centerOnlyResizeWithUlpRecomputedAnchorKeepsTheReturnSmoothAndOnItsOriginalDeadline() {
		@NotNull var model = model(1);
		double oldHomeX = 256.10912703473986; // 295 + sin(315 deg)*55 at width 590
		double homeY = 141.1091270347399;
		double translatedHomeX = oldHomeX - 0.5;
		// Recomputing 294.5 + sin(315 deg)*55 for width 589 can round one ULP above the translated anchor.
		double newHomeX = Math.nextUp(translatedHomeX);
		@NotNull var follower = new SpatialOverlayTransitions.Target<>("follow", 395.0, 180.0, 2.0, 0.8,
			oldHomeX, homeY, "follow", new SpatialOverlayTransitions.Ray(295.0, 180.0, 1.0, 0.0), 0.8);
		@NotNull var home = new SpatialOverlayTransitions.Target<>("follow", oldHomeX, homeY, 1.0, 0.4,
			oldHomeX, homeY, "follow", null, 0.6);
		model.update(List.of(follower), 0L, true);
		model.update(List.of(home), 100L, false);
		@NotNull var halfway = only(model.update(List.of(home), 600L, false));
		assertEquals((395.0 + oldHomeX) / 2.0, halfway.x(), 1e-12); assertEquals((180.0 + homeY) / 2.0, halfway.y(), 1e-12);
		assertEquals(1.5, halfway.scale(), 1e-12);
		model.translateGeometry(-0.5, 0.0);
		@NotNull var resized = new SpatialOverlayTransitions.Target<>("follow", newHomeX, homeY, 1.0, 0.4,
			newHomeX, homeY, "follow", null, 0.6);
		@NotNull var shifted = only(model.update(List.of(resized), 600L, false, true));
		assertEquals(halfway.x() - 0.5, shifted.x(), 1e-12, "translation shifts the display without snapping to the anchor");
		assertEquals(halfway.y(), shifted.y(), 1e-12); assertEquals(halfway.scale(), shifted.scale(), 1e-12, "scale is not snapped or restarted");
		@NotNull var later = only(model.update(List.of(resized), 850L, false));
		double progress = ((395.0 - 0.5) - later.x()) / ((395.0 - 0.5) - newHomeX);
		assertEquals(progress, (180.0 - later.y()) / (180.0 - homeY), 1e-9, "position stays on the straight return segment");
		assertEquals(progress, (2.0 - later.scale()) / (2.0 - 1.0), 1e-9, "scale keeps the original return interval");
		assertTrue(progress > 0.5 && progress < 1.0, "the ordinary update continues the return");
		@NotNull var arrived = only(model.update(List.of(resized), 1100L, false));
		assertEquals(newHomeX, arrived.x(), 1e-12, "the return reaches its resting position on the original deadline");
		assertEquals(homeY, arrived.y(), 1e-12); assertEquals(1.0, arrived.scale(), 1e-12);
		assertEquals(0.4, arrived.alpha(), 1e-12); assertEquals(0.6, arrived.backgroundAlpha(), 1e-12);
	}

	@Test
	void genuineRelayoutDuringReturnStillSynchronizesAnchorsWithoutSnappingOtherChannels() {
		@NotNull var model = model(1);
		@NotNull var home = new SpatialOverlayTransitions.Target<>("follow", 20.0, 40.0, 1.0, 0.4,
			0.0, 10.0, "follow", null, 0.6);
		model.update(List.of(rayTarget(100, 1, 0)), 0L, true); // follower (110,20), scale 2
		model.update(List.of(home), 100L, false);
		@NotNull var halfway = only(model.update(List.of(home), 600L, false));
		@NotNull var relocated = new SpatialOverlayTransitions.Target<>("follow", 140.0, 90.0, 1.0, 0.4,
			0.0, 10.0, "follow", null, 0.6);
		@NotNull var committed = only(model.update(List.of(relocated), 600L, false, true));
		assertEquals(140.0, committed.x(), 1e-12, "a genuine anchor change commits in the relayout frame");
		assertEquals(90.0, committed.y(), 1e-12);
		assertEquals(halfway.scale(), committed.scale(), 1e-12, "relayout keeps the displayed scale");
		assertEquals(halfway.alpha(), committed.alpha(), 1e-12);
		@NotNull var later = only(model.update(List.of(relocated), 850L, false));
		assertEquals(140.0, later.x(), 1e-12); assertEquals(90.0, later.y(), 1e-12);
		assertTrue(later.scale() < committed.scale() && later.scale() > 1.0);
	}
}
