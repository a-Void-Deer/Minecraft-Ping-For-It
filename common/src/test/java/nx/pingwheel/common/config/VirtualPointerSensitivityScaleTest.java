package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class VirtualPointerSensitivityScaleTest {

	private static final int STOP_COUNT = 51;

	@Test
	void everyStopIsDistinctAscendingAndMapsBackToItsOwnIndex() {
		assertEquals(STOP_COUNT - 1, VirtualPointerSensitivityScale.LAST_INDEX);
		Set<BigDecimal> distinct = new HashSet<>();

		for (int index = 0; index <= VirtualPointerSensitivityScale.LAST_INDEX; index++) {
			int expectedIndex = index;
			BigDecimal value = VirtualPointerSensitivityScale.valueAt(index);
			assertTrue(distinct.add(value), () -> "duplicate stop at index " + expectedIndex);
			assertEquals(expectedIndex, VirtualPointerSensitivityScale.nearestIndex(value),
				() -> "stop " + value + " must round-trip through index " + expectedIndex);

			if (expectedIndex > 0) {
				assertTrue(VirtualPointerSensitivityScale.valueAt(expectedIndex - 1).compareTo(value) < 0,
					() -> "stops must ascend at index " + expectedIndex);
			}
		}

		assertEquals(STOP_COUNT, distinct.size());
	}

	@Test
	void outOfRangeIndicesAndValuesSaturateAtTheEndpoints() {
		BigDecimal minimum = VirtualPointerSensitivityScale.valueAt(0);
		BigDecimal maximum = VirtualPointerSensitivityScale.valueAt(
			VirtualPointerSensitivityScale.LAST_INDEX);
		assertEquals(0, minimum.compareTo(new BigDecimal("0.05")));
		assertEquals(0, maximum.compareTo(new BigDecimal("20")));

		for (int index : List.of(-1, Integer.MIN_VALUE)) {
			assertEquals(minimum, VirtualPointerSensitivityScale.valueAt(index));
		}
		for (int index : List.of(VirtualPointerSensitivityScale.LAST_INDEX + 1, Integer.MAX_VALUE)) {
			assertEquals(maximum, VirtualPointerSensitivityScale.valueAt(index));
		}

		for (BigDecimal below : List.of(new BigDecimal("0.049999"), BigDecimal.ZERO,
			new BigDecimal("-7"))) {
			assertEquals(0, VirtualPointerSensitivityScale.nearestIndex(below));
		}
		for (BigDecimal above : List.of(new BigDecimal("20.000001"), new BigDecimal("1000"))) {
			assertEquals(VirtualPointerSensitivityScale.LAST_INDEX,
				VirtualPointerSensitivityScale.nearestIndex(above));
		}
		assertEquals(0, VirtualPointerSensitivityScale.nearestIndex(minimum));
		assertEquals(VirtualPointerSensitivityScale.LAST_INDEX,
			VirtualPointerSensitivityScale.nearestIndex(maximum));
	}

	@Test
	void everyExactMidpointSelectsTheHigherStopAndItsSidesStayOnTheirOwnStops() {
		BigDecimal offset = new BigDecimal("0.000001");

		for (int lowerIndex = 0; lowerIndex < VirtualPointerSensitivityScale.LAST_INDEX; lowerIndex++) {
			BigDecimal lower = VirtualPointerSensitivityScale.valueAt(lowerIndex);
			BigDecimal upper = VirtualPointerSensitivityScale.valueAt(lowerIndex + 1);
			BigDecimal midpoint = lower.add(upper).divide(BigDecimal.valueOf(2));

			assertEquals(lowerIndex + 1, VirtualPointerSensitivityScale.nearestIndex(midpoint),
				() -> lower + ".." + upper + " midpoint must choose " + upper);
			assertEquals(lowerIndex,
				VirtualPointerSensitivityScale.nearestIndex(midpoint.subtract(offset)));
			assertEquals(lowerIndex + 1,
				VirtualPointerSensitivityScale.nearestIndex(midpoint.add(offset)));
		}
	}

	@Test
	void nearbyAndHandwrittenValuesChooseTheExactNearestStop() {
		int high = VirtualPointerSensitivityScale.nearestIndex(new BigDecimal("0.65"));
		assertEquals(0, new BigDecimal("0.65")
			.compareTo(VirtualPointerSensitivityScale.valueAt(high)));
		assertEquals(high, VirtualPointerSensitivityScale.nearestIndex(new BigDecimal("0.63")));
		assertEquals(high, VirtualPointerSensitivityScale.nearestIndex(new BigDecimal("0.64")));
		assertEquals(high - 1, VirtualPointerSensitivityScale.nearestIndex(new BigDecimal("0.62")));

		int one = VirtualPointerSensitivityScale.nearestIndex(BigDecimal.ONE);
		assertEquals(0, BigDecimal.ONE.compareTo(VirtualPointerSensitivityScale.valueAt(one)));
	}

	@Test
	void spacingIsFinestNearTheLowEndAndCoarsestNearTheHighEnd() {
		BigDecimal smallest = VirtualPointerSensitivityScale.valueAt(1)
			.subtract(VirtualPointerSensitivityScale.valueAt(0));
		BigDecimal largest = smallest;

		for (int index = 1; index < VirtualPointerSensitivityScale.LAST_INDEX; index++) {
			BigDecimal gap = VirtualPointerSensitivityScale.valueAt(index + 1)
				.subtract(VirtualPointerSensitivityScale.valueAt(index));
			if (gap.compareTo(smallest) < 0) smallest = gap;
			if (gap.compareTo(largest) > 0) largest = gap;
		}
		assertEquals(new BigDecimal("0.01"), smallest);
		assertEquals(new BigDecimal("2"), largest);

		int one = VirtualPointerSensitivityScale.nearestIndex(BigDecimal.ONE);
		BigDecimal lowEndAverage = BigDecimal.ONE
			.subtract(VirtualPointerSensitivityScale.valueAt(0))
			.divide(BigDecimal.valueOf(one), 10, RoundingMode.HALF_UP);
		BigDecimal highEndAverage = VirtualPointerSensitivityScale.valueAt(
				VirtualPointerSensitivityScale.LAST_INDEX)
			.subtract(BigDecimal.ONE)
			.divide(BigDecimal.valueOf(VirtualPointerSensitivityScale.LAST_INDEX - one),
				10, RoundingMode.HALF_UP);
		assertTrue(lowEndAverage.compareTo(highEndAverage) < 0,
			() -> "low-end spacing " + lowEndAverage + " must be finer than high-end " + highEndAverage);
	}
}
