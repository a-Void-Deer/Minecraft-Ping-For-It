package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.util.ArrayDeque;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Integrates the acceleration curve over raw wheel travel, not over callback count. */
@NotNullByDefault
final class InventoryWheelMotion {
	private static final int WINDOW_MILLIS = 120;
	private static final int WHEEL_DELTA = 120; // Windows wheel units per notch, independent of the time window.
	// Keep every integer exact and adjacent tick positions distinguishable after division.
	private static final long MAX_TICKS = 1L << 52;
	private static final @NotNull BigDecimal SATURATION = BigDecimal.valueOf(5);

	@NotNullByDefault
	private record Sample(long millis, @NotNull BigDecimal amount) {}

	/**
	 * Totals for one millisecond of same-direction input. Keep both representations of the
	 * original samples so a later fraction can change which sum is exact. Only the difference
	 * from {@code delivered} enters the acceleration curve on the next callback.
	 */
	@NotNullByDefault
	private record RawSum(long millis, long ticks, @NotNull BigDecimal decimal, @NotNull BigDecimal binary,
		@NotNull BigDecimal delivered) {}

	private final @NotNull BigDecimal sensitivity;
	private final @NotNull BigDecimal acceleration;
	private final @NotNull ArrayDeque<@NotNull Sample> history = new ArrayDeque<>();
	private @NotNull BigDecimal recent = BigDecimal.ZERO;
	private @Nullable RawSum raw;
	private boolean positive;

	InventoryWheelMotion(@NotNull BigDecimal sensitivity, @NotNull BigDecimal percentage) {
		this.sensitivity = sensitivity;
		// An arbitrarily small hand-edited percentage can have an extreme decimal scale.
		acceleration = percentage.doubleValue() == 0 ? BigDecimal.ZERO : percentage.movePointLeft(2);
	}

	void reset() {
		endSample();
		history.clear();
		recent = BigDecimal.ZERO;
	}

	/** End the current group of callbacks while preserving recent travel for acceleration. */
	void endSample() {
		raw = null;
	}

	/** Zero means the native fraction cannot round-trip through whole Windows wheel units. */
	private static long nativeTicks(double magnitude) {
		long ticks = Math.round(magnitude * WHEEL_DELTA);
		return ticks > 0 && ticks <= MAX_TICKS && ticks / (double) WHEEL_DELTA == magnitude ? ticks : 0;
	}

	private @NotNull BigDecimal rawAmount(double magnitude, long nowMillis) {
		long ticks = nativeTicks(magnitude);
		@NotNull BigDecimal amount = BigDecimal.valueOf(magnitude);
		// The constructor preserves the exact value received from the native input adapter.
		@NotNull BigDecimal bits = new BigDecimal(magnitude);
		if (raw != null && raw.millis() == nowMillis) {
			@NotNull BigDecimal decimal = raw.decimal().add(amount);
			@NotNull BigDecimal binary = raw.binary().add(bits);
			// GLFW on Windows divides whole wheel ticks by WHEEL_DELTA. Recover those ticks
			// only when every sample round-trips, so three sixths add up to exactly half a step.
			long combined = raw.ticks() != 0 && ticks != 0 && ticks <= MAX_TICKS - raw.ticks() ? raw.ticks() + ticks : 0;
			@NotNull BigDecimal total;
			if (combined != 0) total = BigDecimal.valueOf(combined / (double) WHEEL_DELTA);
			else {
				double sum = binary.doubleValue();
				total = Double.isFinite(sum) && new BigDecimal(sum).compareTo(binary) == 0 ? BigDecimal.valueOf(sum) : decimal;
			}
			@NotNull BigDecimal delta = total.subtract(raw.delivered());
			// A change of representation must not swallow, reverse or inflate a sub-ulp nudge.
			if (delta.signum() > 0 && (delta.compareTo(amount) == 0 || total.doubleValue() != raw.delivered().doubleValue())) {
				raw = new RawSum(nowMillis, combined, decimal, binary, total);
				return delta;
			}
		}
		raw = new RawSum(nowMillis, ticks, amount, bits, amount);
		return amount;
	}

	/** Return the finite double value of a single sample. */
	double displacement(double rows, long nowMillis) {
		return Math.clamp(exactDisplacement(rows, nowMillis).doubleValue(), -Double.MAX_VALUE, Double.MAX_VALUE);
	}

	/** Keep each piece of the integral exact until the list has added it to its position. */
	@NotNull BigDecimal exactDisplacement(double rows, long nowMillis) {
		if (!Double.isFinite(rows) || rows == 0) return BigDecimal.ZERO;
		if (positive != (rows > 0) || !history.isEmpty() && nowMillis < history.getLast().millis()) reset();
		positive = rows > 0;
		@NotNull BigDecimal amount = rawAmount(Math.abs(rows), nowMillis);
		@NotNull BigDecimal travel = amount;
		if (acceleration.signum() != 0) {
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
		@NotNull BigDecimal scaled = travel.multiply(sensitivity);
		return rows < 0 ? scaled.negate() : scaled;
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
