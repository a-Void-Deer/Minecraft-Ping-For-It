package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

/**
 * The confirmed ordered Entry Dwell stops in milliseconds. This table is the
 * single source for those stops; a persisted preference is clamped to the
 * endpoint range but is never quantized to a stop.
 *
 * <p>{@link #valueAt(int)} clamps an out-of-range position, while
 * {@link #nearestIndex(int)} selects the exact nearest stop and gives an exact
 * midpoint to the higher stop.
 */
@NotNullByDefault
public final class EntryDwellScale {

	private static final @Unmodifiable List<Integer> STOPS = List.of(
		50, 75, 100, 130, 170, 210, 250, 300, 350, 400, 450, 500, 600, 700,
		800, 900, 1000, 1100, 1250, 1400, 1600, 1800, 2000, 2250, 2500, 2750,
		3000, 3250, 3500, 3750, 4000);

	public static final int LAST_INDEX = STOPS.size() - 1;

	private EntryDwellScale() {}

	/** The stop at an ordered position; out-of-range positions saturate at the endpoints. */
	public static int valueAt(int index) {
		return STOPS.get(Math.clamp(index, 0, LAST_INDEX));
	}

	/**
	 * The index of the exact nearest stop. Out-of-range values saturate at the
	 * endpoint indices, and an exact midpoint selects the higher stop.
	 */
	public static int nearestIndex(int value) {
		int minimum = STOPS.get(0);
		if (value <= minimum) return 0;
		int maximum = STOPS.get(LAST_INDEX);
		if (value >= maximum) return LAST_INDEX;

		int low = 0;
		int high = LAST_INDEX;
		while (low <= high) {
			int middle = (low + high) >>> 1;
			int stop = STOPS.get(middle);
			if (stop < value) {
				low = middle + 1;
			} else if (stop > value) {
				high = middle - 1;
			} else {
				return middle;
			}
		}

		// low is the insertion point, so STOPS[high] < value < STOPS[low].
		int lowerDistance = value - STOPS.get(high);
		int upperDistance = STOPS.get(low) - value;
		return lowerDistance < upperDistance ? high : low;
	}
}
