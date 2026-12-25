package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

/**
 * The confirmed ordered inventory-wheel acceleration stops in percent. The
 * table starts at 0% (acceleration off) and reaches 100% at its 21st stop.
 * This table is the single source for those stops; a persisted percentage is
 * clamped to the endpoint range but is never quantized to a stop.
 *
 * <p>{@link #valueAt(int)} clamps an out-of-range position, while
 * {@link #nearestIndex(BigDecimal)} selects the exact nearest stop and gives an
 * exact midpoint to the higher stop.
 */
@NotNullByDefault
public final class InventoryWheelAccelerationScale {

	private static final @NotNull @Unmodifiable List<@NotNull BigDecimal> STOPS = List.of(
		new BigDecimal("0"), new BigDecimal("5"), new BigDecimal("10"), new BigDecimal("15"),
		new BigDecimal("20"), new BigDecimal("25"), new BigDecimal("30"), new BigDecimal("35"),
		new BigDecimal("40"), new BigDecimal("45"), new BigDecimal("50"), new BigDecimal("55"),
		new BigDecimal("60"), new BigDecimal("65"), new BigDecimal("70"), new BigDecimal("75"),
		new BigDecimal("80"), new BigDecimal("85"), new BigDecimal("90"), new BigDecimal("95"),
		new BigDecimal("100"), new BigDecimal("110"), new BigDecimal("120"), new BigDecimal("130"),
		new BigDecimal("140"), new BigDecimal("150"), new BigDecimal("160"), new BigDecimal("170"),
		new BigDecimal("180"), new BigDecimal("190"), new BigDecimal("200"), new BigDecimal("210"),
		new BigDecimal("220"), new BigDecimal("230"), new BigDecimal("240"), new BigDecimal("250"),
		new BigDecimal("260"), new BigDecimal("270"), new BigDecimal("280"), new BigDecimal("290"),
		new BigDecimal("300"));

	public static final int LAST_INDEX = STOPS.size() - 1;

	private InventoryWheelAccelerationScale() {}

	/** The stop at an ordered position; out-of-range positions saturate at the endpoints. */
	public static @NotNull BigDecimal valueAt(int index) {
		return STOPS.get(Math.clamp(index, 0, LAST_INDEX));
	}

	/**
	 * The index of the exact nearest stop. Out-of-range values saturate at the
	 * endpoint indices, and an exact midpoint selects the higher stop.
	 */
	public static int nearestIndex(@NotNull BigDecimal value) {
		int index = Collections.binarySearch(STOPS, value);
		if (index >= 0) return index;
		int upper = -index - 1;
		if (upper == 0) return 0;
		if (upper > LAST_INDEX) return LAST_INDEX;
		int lower = upper - 1;
		// Subtracting a tiny hand-written value from a stop could expand its entire exponent.
		@NotNull BigDecimal midpoint = STOPS.get(lower).add(STOPS.get(upper)).divide(BigDecimal.TWO);
		return value.compareTo(midpoint) < 0 ? lower : upper;
	}
}
