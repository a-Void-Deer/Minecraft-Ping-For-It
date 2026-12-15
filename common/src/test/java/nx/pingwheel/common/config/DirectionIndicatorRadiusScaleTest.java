package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class DirectionIndicatorRadiusScaleTest {
	private static final int @Unmodifiable [] EXPECTED_STOPS = {
		20, 21, 22, 23, 25, 27, 30, 35, 40, 45, 50, 55, 60, 65, 70, 75, 80, 85, 90, 95,
		100, 105, 110, 115, 120, 130, 140, 150, 160, 170, 180, 190, 200, 225, 250, 275, 300,
		350, 400, 450, 500
	};

	@Test
	void allFortyOneStopsAreOrderedAndRoundTripWithTheDefaultAtTheCenter() {
		assertEquals(40, DirectionIndicatorRadiusScale.LAST_INDEX);
		assertEquals(20, DirectionIndicatorRadiusScale.nearestIndex(new ClientConfig().getDirectionIndicatorRadius()));
		for (int index = 0; index < EXPECTED_STOPS.length; index++) {
			int pixels = DirectionIndicatorRadiusScale.valueAt(index);
			assertEquals(EXPECTED_STOPS[index], pixels, "editing stop " + index);
			assertEquals(index, DirectionIndicatorRadiusScale.nearestIndex(pixels));
			if (index > 0) assertTrue(DirectionIndicatorRadiusScale.valueAt(index - 1) < pixels);
		}
	}

	@Test
	void handleProjectionUsesNearestPixelsAndGivesExactMidpointsToTheHigherStop() {
		for (int index = 0; index < EXPECTED_STOPS.length - 1; index++) {
			int doubledMidpoint = EXPECTED_STOPS[index] + EXPECTED_STOPS[index + 1];
			assertEquals(index, DirectionIndicatorRadiusScale.nearestIndex((doubledMidpoint - 1) / 2));
			assertEquals(index + 1, DirectionIndicatorRadiusScale.nearestIndex(doubledMidpoint / 2 + 1));
			if (doubledMidpoint % 2 == 0) {
				assertEquals(index + 1, DirectionIndicatorRadiusScale.nearestIndex(doubledMidpoint / 2));
			}
		}
		assertEquals(6, DirectionIndicatorRadiusScale.nearestIndex(31));
	}

	@Test
	void outOfRangePositionsAndPixelsProjectToTheirNearestEndpoint() {
		assertEquals(20, DirectionIndicatorRadiusScale.valueAt(Integer.MIN_VALUE));
		assertEquals(500, DirectionIndicatorRadiusScale.valueAt(Integer.MAX_VALUE));
		assertEquals(0, DirectionIndicatorRadiusScale.nearestIndex(Integer.MIN_VALUE));
		assertEquals(40, DirectionIndicatorRadiusScale.nearestIndex(Integer.MAX_VALUE));
	}
}
