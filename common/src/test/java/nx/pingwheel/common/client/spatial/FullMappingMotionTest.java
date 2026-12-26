package nx.pingwheel.common.client.spatial;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class FullMappingMotionTest {
	private final @NotNull FullMappingMotion motion = new FullMappingMotion();

	@Test void slowMouseTravelAcrossAHalfRowNeverPullsTowardEitherSelection() {
		long now = 0;
		for (int i = 1; i <= 24; i++) {
			double position = i / 32.0;
			now += 150;
			motion.move(position - 1.0 / 32, position, now, false, false);
			assertEquals(position, motion.center(position, now, false));
			assertEquals(position, motion.center(position, now + 149, false));
		}
		assertEquals(0.75, motion.center(0.75, now + 199, false));
		assertEquals(0.75, motion.center(0.75, now + 200, false));
		assertTrue(motion.center(0.75, now + 201, false) > 0.75);
	}

	@Test void fractionalWheelGlidesOnlyToTheFractionBeforeSnappingToTheLowerRowAtATie() {
		motion.move(0, 0.5, 0, true, false);
		double previous = 0;
		boolean intermediate = false;
		for (int t = 0; t < 200; t++) {
			double center = motion.center(0.5, t, false);
			assertTrue(center >= previous && center <= 0.5);
			intermediate |= center > 0 && center < 0.5;
			previous = center;
		}
		assertTrue(intermediate);
		assertEquals(0.5, previous);
		assertRebound(0.5, 1, 1);
	}

	@Test void aLargeWholeWheelStepStillReboundsGentlyPastTheFirstRow() {
		motion.move(80, 0, 0, true, false);
		assertTrue(motion.center(0, 0, false) > 0);
		assertEquals(0, motion.center(0, 199, false));
		assertRebound(0, 0, -1);
	}

	private void assertRebound(double position, int target, int direction) {
		double first = 0, second = 0;
		for (int t = 201; t < 1000; t++) {
			double excursion = direction * (motion.center(position, t, false) - target);
			if (excursion > 0) {
				assertEquals(0, second, "no third swing");
				first = Math.max(first, excursion);
			} else if (first > 0) second = Math.max(second, -excursion);
		}
		assertTrue(first < 0.5 && first > second && second > 0, "two shrinking swings within the same row");
		assertEquals(target, motion.center(position, 1000, false));
	}

	@Test void nudgingAcrossASelectionBoundaryAfterSettlingDoesNotJumpHalfARow() {
		motion.move(0, 0.49, 0, false, false);
		assertEquals(0, motion.center(0.49, 1000, false));
		motion.move(0.49, 0.51, 1000, false, false);
		double resumed = motion.center(0.51, 1000, false);
		assertTrue(resumed >= 0 && resumed <= 0.51 - 0.49);
		// More mouse samples must not keep the old offset alive.
		motion.move(0.51, 0.52, 1050, false, false);
		motion.move(0.52, 0.53, 1100, false, false);
		assertEquals(0.53, motion.center(0.53, 1199, false));
		assertEquals(1, motion.center(0.53, 2000, false));
	}

	@Test void wheelTakesOverAnInFlightSnapAndRestartsTheIdleInterval() {
		motion.move(0, 0.375, 0, false, false);
		double shown = motion.center(0.375, 250, false);
		assertTrue(shown > 0 && shown < 0.375);
		motion.move(0.375, 0.625, 250, true, false);
		assertEquals(shown, motion.center(0.625, 250, false), 1e-12);
		assertEquals(0.625, motion.center(0.625, 449, false));
		assertEquals(1, motion.center(0.625, 1250, false));
	}

	@Test void splitWheelInputAndSkippedFramesFollowTheSameKeyThroughAnInsertion() {
		@NotNull FullMappingMotion split = new FullMappingMotion();
		motion.move(1, 2, 10, true, false);
		for (int i = 0; i < 4; i++) split.move(1 + i * 0.25, 1.25 + i * 0.25, 10, true, false);
		// The first frame can arrive after the whole animation. Reading it must not consume the path.
		assertEquals(2, motion.center(2, 10_000, false));
		for (int t = 10; t < 1010; t += 7) {
			assertEquals(motion.center(2, t, false) + 3, split.center(5, t, false), 1e-12);
		}
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void reducedMotionFollowsImmediatelyButStillWaitsForTheLastInput(boolean wheel) {
		motion.move(0, 0.25, 0, wheel, true);
		motion.move(0.25, 0.5, 199, wheel, true);
		assertEquals(0.5, motion.center(0.5, 199, true));
		assertEquals(0.5, motion.center(0.5, 398, true));
		for (int t = 399; t <= 999; t++) assertEquals(1, motion.center(0.5, t, true));
	}

	@Test void resetDropsBothGlideAndPendingRebound() {
		assertEquals(2, motion.center(1.5, 0, false));
		motion.move(2, 3, 0, true, false);
		motion.reset();
		assertEquals(4, motion.center(4.25, 1, false));
		assertEquals(4, motion.center(4.25, 250, false));
	}
}
