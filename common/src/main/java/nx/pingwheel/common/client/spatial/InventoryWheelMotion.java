package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayDeque;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Integrates the acceleration curve over raw wheel travel, not over callback count. */
@NotNullByDefault
final class InventoryWheelMotion {
	private static final int WINDOW_MILLIS = 120;
	private static final int WHEEL_DELTA = 120; // Windows wheel units per notch, independent of the time window.
	private static final @NotNull BigDecimal TICKS_PER_STEP = BigDecimal.valueOf(WHEEL_DELTA);
	// Keep every integer exact and adjacent tick positions distinguishable after division.
	private static final long MAX_TICKS = 1L << 52;
	private static final @NotNull BigDecimal SATURATION = BigDecimal.valueOf(5);

	@NotNullByDefault
	private record Sample(long millis, @NotNull Travel amount) {}

	/** Expiry must subtract the original ticks, not a rounded difference between two positions. */
	@NotNullByDefault
	private record Travel(long ticks, @NotNull BigDecimal otherRows) {
		private static final @NotNull Travel ZERO = new Travel(0, BigDecimal.ZERO);
		private static final @NotNull Travel FULL = new Travel(0, SATURATION);

		@NotNull Travel add(@NotNull Travel amount) {
			return new Travel(ticks + amount.ticks, otherRows.add(amount.otherRows));
		}

		@NotNull Travel subtract(@NotNull Travel amount) {
			return new Travel(ticks - amount.ticks, otherRows.subtract(amount.otherRows));
		}

		@NotNull BigDecimal rows() {
			return ticks == 0 ? otherRows : otherRows.add(nativeRows(ticks));
		}
	}

	/**
	 * Totals for one millisecond of same-direction input. Keep both representations of the
	 * original samples so a later non-native fraction can change which sum is exact.
	 */
	@NotNullByDefault
	private record RawSum(long millis, long ticks, @NotNull BigDecimal decimal, @NotNull BigDecimal binary,
		@NotNull BigDecimal delivered) {}

	private final @NotNull BigDecimal sensitivity;
	private final @NotNull BigDecimal acceleration;
	private final @NotNull ArrayDeque<@NotNull Sample> history = new ArrayDeque<>();
	private @NotNull Travel recent = Travel.ZERO;
	private long runTicks;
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
		recent = Travel.ZERO;
	}

	/** End the current group of callbacks while preserving recent travel for acceleration. */
	void endSample() {
		raw = null;
		runTicks = 0;
	}

	/** Zero means the native fraction cannot round-trip through whole Windows wheel units. */
	private static long nativeTicks(double magnitude) {
		long ticks = Math.round(magnitude * WHEEL_DELTA);
		return ticks > 0 && ticks <= MAX_TICKS && ticks / (double) WHEEL_DELTA == magnitude ? ticks : 0;
	}

	private static @NotNull BigDecimal nativeRows(long ticks) {
		// The decimal spellings of double 40/120 and nextUp(20/120) sum to less than 0.5.
		// Keep more than double precision for recurring native ratios only. Every terminating
		// ratio in the accepted tick range fits exactly, and settings never use this context.
		return BigDecimal.valueOf(ticks).divide(TICKS_PER_STEP, MathContext.DECIMAL128);
	}

	private @NotNull Travel rawAmount(double magnitude, long nowMillis) {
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
			if (combined != 0) total = nativeRows(combined);
			else {
				double sum = binary.doubleValue();
				total = Double.isFinite(sum) && new BigDecimal(sum).compareTo(binary) == 0 ? BigDecimal.valueOf(sum) : decimal;
			}
			@NotNull BigDecimal delta = total.subtract(raw.delivered());
			// A change of representation must not swallow, reverse or inflate a sub-ulp nudge.
			if (delta.signum() > 0 && (delta.compareTo(amount) == 0 || total.doubleValue() != raw.delivered().doubleValue())) {
				raw = new RawSum(nowMillis, combined, decimal, binary, total);
				return combined == 0 ? new Travel(0, delta) : new Travel(ticks, BigDecimal.ZERO);
			}
		}
		raw = new RawSum(nowMillis, ticks, amount, bits, ticks == 0 ? amount : nativeRows(ticks));
		return ticks == 0 ? new Travel(0, amount) : new Travel(ticks, BigDecimal.ZERO);
	}

	/** A native run belongs to the list position, not to a millisecond or the acceleration window. */
	private @NotNull BigDecimal advance(@NotNull Travel amount) {
		if (amount.ticks() == 0 || amount.ticks() > MAX_TICKS - runTicks) runTicks = 0;
		long before = runTicks;
		runTicks += amount.ticks();
		return before == 0 ? amount.rows() : nativeRows(runTicks).subtract(nativeRows(before));
	}

	/** Return the finite double value of a single sample. */
	double displacement(double rows, long nowMillis) {
		return Math.clamp(exactDisplacement(rows, nowMillis).doubleValue(), -Double.MAX_VALUE, Double.MAX_VALUE);
	}

	/** Keep each piece of the integral exact until the list has added it to its position. */
	@NotNull BigDecimal exactDisplacement(double rows, long nowMillis) {
		if (!Double.isFinite(rows) || rows == 0) return BigDecimal.ZERO;
		if (positive != (rows > 0) || raw != null && nowMillis < raw.millis()
			|| !history.isEmpty() && nowMillis < history.getLast().millis()) reset();
		positive = rows > 0;
		@NotNull Travel amount = rawAmount(Math.abs(rows), nowMillis);
		@NotNull BigDecimal travel = advance(amount);
		if (acceleration.signum() != 0) {
			// The rewind check leaves nowMillis at or after every stored timestamp, but
			// a very large elapsed time can still wrap signed subtraction. Comparing
			// the difference as unsigned treats that wrapped age as expired.
			while (!history.isEmpty() && Long.compareUnsigned(nowMillis - history.getFirst().millis(), WINDOW_MILLIS) >= 0)
				recent = recent.subtract(history.removeFirst().amount());

			@NotNull BigDecimal start = recent.rows();
			@NotNull BigDecimal extra = start.compareTo(SATURATION) >= 0 ? travel
				: integral(recent.add(amount).rows()).subtract(integral(start));
			travel = travel.add(extra.multiply(acceleration));
			remember(nowMillis, amount);
		}
		@NotNull BigDecimal scaled = travel.multiply(sensitivity);
		return rows < 0 ? scaled.negate() : scaled;
	}

	private void remember(long nowMillis, @NotNull Travel amount) {
		// At most one bucket per millisecond. Its excess beyond the linear tail can
		// never affect a later slope, and the whole bucket expires together.
		if (!history.isEmpty() && history.getLast().millis() == nowMillis) {
			@NotNull Travel previous = history.removeLast().amount();
			recent = recent.subtract(previous);
			amount = amount.add(previous);
		}
		if (amount.rows().compareTo(SATURATION) >= 0) amount = Travel.FULL;
		history.addLast(new Sample(nowMillis, amount));
		recent = recent.add(amount);
	}

	private static @NotNull BigDecimal integral(@NotNull BigDecimal rows) {
		if (rows.compareTo(BigDecimal.ONE) <= 0) return BigDecimal.ZERO;
		if (rows.compareTo(SATURATION) >= 0) return rows.subtract(BigDecimal.valueOf(3));
		return rows.subtract(BigDecimal.ONE).pow(2).divide(BigDecimal.valueOf(8));
	}
}
