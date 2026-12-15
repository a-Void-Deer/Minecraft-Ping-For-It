package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class MarkerScaleTest {

	@Test
	void twentySixOrderedStopsHaveNonDecreasingGapsAndDefaultAtEleventhStop() {
		assertEquals(25, MarkerScale.LAST_INDEX, "26 ordered stops");
		BigDecimal previousGap = BigDecimal.ZERO;
		for (int index = 0; index <= MarkerScale.LAST_INDEX; index++) {
			BigDecimal stop = MarkerScale.valueAt(index);
			assertEquals(index, MarkerScale.nearestIndex(stop), "stop round-trip " + index);
			if (index > 0) {
				BigDecimal gap = stop.subtract(MarkerScale.valueAt(index - 1));
				assertTrue(gap.compareTo(BigDecimal.ZERO) > 0, "stops must ascend at " + index);
				assertTrue(gap.compareTo(previousGap) >= 0, "gaps must not decrease at " + index);
				previousGap = gap;
			}
		}
		assertEquals(10, MarkerScale.nearestIndex(ConfigDefaults.Client.MARKER_SCALE));
		assertEquals(0, MarkerScale.valueAt(10).compareTo(ConfigDefaults.Client.MARKER_SCALE),
			"the default 2 multiplier is the eleventh stop");
	}

	@Test
	void endpointsAndOutOfRangeValuesSaturateAtTheBounds() {
		BigDecimal minimum = MarkerScale.valueAt(0);
		BigDecimal maximum = MarkerScale.valueAt(MarkerScale.LAST_INDEX);
		assertEquals(0, minimum.compareTo(new BigDecimal("0.1")));
		assertEquals(0, maximum.compareTo(new BigDecimal("20")));
		assertEquals(0, MarkerScale.valueAt(Integer.MIN_VALUE).compareTo(minimum));
		assertEquals(0, MarkerScale.valueAt(-1).compareTo(minimum));
		assertEquals(0, MarkerScale.valueAt(MarkerScale.LAST_INDEX + 1).compareTo(maximum));
		assertEquals(0, MarkerScale.valueAt(Integer.MAX_VALUE).compareTo(maximum));
		assertEquals(0, MarkerScale.nearestIndex(new BigDecimal("-7")));
		assertEquals(0, MarkerScale.nearestIndex(BigDecimal.ZERO));
		assertEquals(0, MarkerScale.nearestIndex(new BigDecimal("0.099999")));
		assertEquals(MarkerScale.LAST_INDEX, MarkerScale.nearestIndex(new BigDecimal("20.000001")));
		assertEquals(MarkerScale.LAST_INDEX, MarkerScale.nearestIndex(new BigDecimal("1000")));
	}

	@Test
	void everyMidpointTieGoesToTheHigherStopAndHighPrecisionSidesStayExact() {
		BigDecimal offset = new BigDecimal("0.000000000000000001");
		for (int lower = 0; lower < MarkerScale.LAST_INDEX; lower++) {
			BigDecimal lowerStop = MarkerScale.valueAt(lower);
			BigDecimal upperStop = MarkerScale.valueAt(lower + 1);
			BigDecimal midpoint = lowerStop.add(upperStop).divide(BigDecimal.TWO);
			assertEquals(lower + 1, MarkerScale.nearestIndex(midpoint),
				"midpoint " + lowerStop + ".." + upperStop + " must choose " + upperStop);
			assertEquals(lower, MarkerScale.nearestIndex(midpoint.subtract(offset)));
			assertEquals(lower + 1, MarkerScale.nearestIndex(midpoint.add(offset)));
		}
		assertEquals(24, MarkerScale.nearestIndex(new BigDecimal("18.999999999999999999999")));
		assertEquals(25, MarkerScale.nearestIndex(new BigDecimal("19.000000000000000000001")));
		assertEquals(19, MarkerScale.nearestIndex(new BigDecimal("8.999999999999999999999")));
		assertEquals(20, MarkerScale.nearestIndex(new BigDecimal("9.000000000000000000001")));
		assertEquals(7, MarkerScale.nearestIndex(new BigDecimal("1.37")));
	}
}
