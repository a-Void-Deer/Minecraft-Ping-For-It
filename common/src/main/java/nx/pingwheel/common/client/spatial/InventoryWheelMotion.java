package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.util.ArrayDeque;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;

/** Integrates the acceleration curve over raw wheel travel, not over callback count. */
@NotNullByDefault
final class InventoryWheelMotion {
	private static final int WINDOW_MILLIS = 120;
	private static final @NotNull BigDecimal SATURATION = BigDecimal.valueOf(5);

	@NotNullByDefault
	private record Sample(long millis, @NotNull BigDecimal amount) {}

	private final @NotNull BigDecimal sensitivity;
	private final @NotNull BigDecimal acceleration;
	private final @NotNull ArrayDeque<@NotNull Sample> history = new ArrayDeque<>();
	private @NotNull BigDecimal recent = BigDecimal.ZERO;
	private boolean positive;

	InventoryWheelMotion(@NotNull BigDecimal sensitivity, @NotNull BigDecimal percentage) {
		this.sensitivity = sensitivity;
		// An arbitrarily small hand-edited percentage can have an extreme decimal scale.
		acceleration = percentage.doubleValue() == 0 ? BigDecimal.ZERO : percentage.movePointLeft(2);
	}

	void reset() {
		history.clear();
		recent = BigDecimal.ZERO;
	}

	double displacement(double rows, long nowMillis) {
		if (!Double.isFinite(rows) || rows == 0) return 0;
		@NotNull BigDecimal amount = BigDecimal.valueOf(Math.abs(rows));
		@NotNull BigDecimal travel = amount;
		if (acceleration.signum() != 0) {
			if (positive != (rows > 0) || !history.isEmpty() && nowMillis < history.getLast().millis()) reset();
			positive = rows > 0;
			// The rewind check leaves nowMillis at or after every stored timestamp, but
			// a very large elapsed time can still wrap signed subtraction. Comparing
			// the difference as unsigned treats that wrapped age as expired.
			while (!history.isEmpty() && Long.compareUnsigned(nowMillis - history.getFirst().millis(), WINDOW_MILLIS) >= 0)
				recent = recent.subtract(history.removeFirst().amount());

			@NotNull BigDecimal extra = recent.compareTo(SATURATION) >= 0 ? amount
				: integral(recent.add(amount)).subtract(integral(recent));
			travel = amount.add(extra.multiply(acceleration));
			remember(nowMillis, amount);
		}
		// Scale before the sole conversion to double: even a very large raw amount can scale down.
		return Math.copySign(Math.min(Double.MAX_VALUE, travel.multiply(sensitivity).doubleValue()), rows);
	}

	private void remember(long nowMillis, @NotNull BigDecimal amount) {
		// At most one bucket per millisecond. Its excess beyond the linear tail can
		// never affect a later slope, and the whole bucket expires together.
		if (!history.isEmpty() && history.getLast().millis() == nowMillis) {
			@NotNull BigDecimal previous = history.removeLast().amount();
			recent = recent.subtract(previous);
			amount = amount.add(previous);
		}
		amount = amount.min(SATURATION);
		history.addLast(new Sample(nowMillis, amount));
		recent = recent.add(amount);
	}

	private static @NotNull BigDecimal integral(@NotNull BigDecimal rows) {
		if (rows.compareTo(BigDecimal.ONE) <= 0) return BigDecimal.ZERO;
		if (rows.compareTo(SATURATION) >= 0) return rows.subtract(BigDecimal.valueOf(3));
		return rows.subtract(BigDecimal.ONE).pow(2).divide(BigDecimal.valueOf(8));
	}
}
