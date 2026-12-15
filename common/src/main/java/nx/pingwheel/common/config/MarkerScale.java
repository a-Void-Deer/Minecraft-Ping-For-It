package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

/**
 * The confirmed ordered marker presentation scale stops. This table is the
 * single source for those stops; a persisted multiplier is clamped to the
 * endpoint range but is never quantized to a stop.
 *
 * <p>{@link #valueAt(int)} clamps an out-of-range position, while
 * {@link #nearestIndex(BigDecimal)} selects the exact nearest stop and gives an
 * exact midpoint to the higher stop.
 */
@NotNullByDefault
public final class MarkerScale {

	private static final @Unmodifiable List<BigDecimal> STOPS = List.of(
		new BigDecimal("0.1"), new BigDecimal("0.15"), new BigDecimal("0.25"),
		new BigDecimal("0.35"), new BigDecimal("0.5"), new BigDecimal("0.75"),
		new BigDecimal("1"), new BigDecimal("1.25"), new BigDecimal("1.5"),
		new BigDecimal("1.75"), new BigDecimal("2"), new BigDecimal("2.25"),
		new BigDecimal("2.5"), new BigDecimal("3"), new BigDecimal("3.5"),
		new BigDecimal("4"), new BigDecimal("5"), new BigDecimal("6"),
		new BigDecimal("7"), new BigDecimal("8"), new BigDecimal("10"),
		new BigDecimal("12"), new BigDecimal("14"), new BigDecimal("16"),
		new BigDecimal("18"), new BigDecimal("20"));

	public static final int LAST_INDEX = STOPS.size() - 1;

	private MarkerScale() {}

	/** The stop at an ordered position; out-of-range positions saturate at the endpoints. */
	public static BigDecimal valueAt(int index) {
		return STOPS.get(Math.clamp(index, 0, LAST_INDEX));
	}

	/**
	 * The index of the exact nearest stop. Out-of-range values saturate at the
	 * endpoint indices, and an exact midpoint selects the higher stop.
	 */
	public static int nearestIndex(BigDecimal value) {
		int index = Collections.binarySearch(STOPS, value);
		if (index >= 0) return index;
		int upper = -index - 1;
		if (upper == 0) return 0;
		if (upper > LAST_INDEX) return LAST_INDEX;
		int lower = upper - 1;
		BigDecimal lowerDistance = value.subtract(STOPS.get(lower));
		BigDecimal upperDistance = STOPS.get(upper).subtract(value);
		return lowerDistance.compareTo(upperDistance) < 0 ? lower : upper;
	}
}
