package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.math.MathContext;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;

import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.render.SpatialInventoryLayout;

/** Free-list motion only. Input can arm the clock, but only a frame can glide rows. */
@NotNullByDefault
final class InventoryEdgeScroll {
	private static final long DELAY_MILLIS = 100;
	private static final long FRAME_CAP_MILLIS = 50;
	private static final long STALL_MILLIS = 150;

	private final @NotNull InventoryListModel list;
	private final @NotNull BigDecimal multiplier;
	private int direction;
	private long enteredAt;
	private long tickedAt;
	private long lastMoveAt;
	private @NotNull BigDecimal rowUnit = BigDecimal.ONE;
	private @NotNull BigDecimal credit = BigDecimal.ZERO;

	InventoryEdgeScroll(@NotNull InventoryListModel list, @NotNull BigDecimal multiplier) {
		this.list = list;
		this.multiplier = multiplier;
	}

	void cancel() {
		direction = 0;
		credit = BigDecimal.ZERO;
	}

	void move(double y, double dy, @NotNull SpatialInventoryLayout layout, @NotNull Viewport viewport, long nowMillis) {
		int sign = dy < 0 ? -1 : 1;
		double edge = sign < 0 ? layout.rowsTop() : layout.rowsBottom();
		if (remainingRows(sign, layout) <= 0 || usableDistance(sign, y, edge, viewport) < 1) {
			cancel();
			return;
		}
		if (direction != sign || expired(nowMillis)) {
			cancel();
			direction = sign;
			enteredAt = tickedAt = nowMillis;
		}
		lastMoveAt = nowMillis;
	}

	private boolean expired(long nowMillis) {
		return nowMillis < lastMoveAt || elapsed(nowMillis, tickedAt) > STALL_MILLIS;
	}

	boolean tick(double y, @NotNull SpatialInventoryLayout layout, @NotNull Viewport viewport, long nowMillis) {
		if (direction == 0) return false;
		int remaining = remainingRows(direction, layout);
		double edge = direction < 0 ? layout.rowsTop() : layout.rowsBottom();
		double available = usableDistance(direction, y, edge, viewport);
		if (expired(nowMillis) || available < 1 || remaining <= 0) {
			cancel();
			return false;
		}
		long frame = elapsed(nowMillis, tickedAt);
		tickedAt = nowMillis;
		long dt = Math.min(Math.min(frame, FRAME_CAP_MILLIS), elapsed(nowMillis, enteredAt) - DELAY_MILLIS);
		if (dt <= 0) return false;

		accrue(direction * (y - edge), available, dt);
		if (credit.compareTo(rowUnit) < 0) return false;
		// Even at 20x, one capped frame earns at most a fifth of the list.
		int steps = Math.min(remaining, credit.divideToIntegralValue(rowUnit).intValueExact());
		int moved = list.glide(direction * steps);
		if (steps == remaining || moved != direction * steps) cancel();
		else credit = credit.subtract(rowUnit.multiply(BigDecimal.valueOf(steps)));
		return moved != 0;
	}

	private int remainingRows(int sign, @NotNull SpatialInventoryLayout layout) {
		if (layout.count() <= 0) return 0;
		return sign < 0 ? list.windowFirst() : list.size() - layout.count() - list.windowFirst();
	}

	private static double usableDistance(int sign, double y, double edge, @NotNull Viewport viewport) {
		double top = -viewport.centerY() - viewport.viewY();
		double bottom = viewport.height() - 1.0 - viewport.centerY() - viewport.viewY();
		if (!Double.isFinite(y) || !Double.isFinite(edge) || sign * (y - edge) <= 0
			|| (sign < 0 ? edge > bottom : edge <= top)) return 0;
		double limit = sign < 0 ? top : bottom;
		return sign * (limit - edge);
	}

	private void accrue(double push, double available, long dt) {
		// Keep the linear ramp's denominator until whole-row settlement. Rounding
		// a recurring rate (e.g. 11/3 rows/s) per frame can lose a row at equality.
		double plateau = available * 0.25;
		@NotNull BigDecimal ramp = BigDecimal.valueOf(available - plateau);
		if (rowUnit.compareTo(ramp) != 0) {
			// A pure pan can change the reachable distance without ending the push.
			credit = credit.multiply(ramp).divide(rowUnit, MathContext.DECIMAL128);
			rowUnit = ramp;
		}
		@NotNull BigDecimal beyond = BigDecimal.valueOf(Math.clamp(push - plateau, 0, available - plateau));
		@NotNull BigDecimal maximum = BigDecimal.valueOf(list.size() / 5.0);
		@NotNull BigDecimal base = maximum.min(BigDecimal.valueOf(3));
		@NotNull BigDecimal speed = base.multiply(ramp).add(maximum.subtract(base).multiply(beyond));
		credit = credit.add(speed.multiply(multiplier).multiply(BigDecimal.valueOf(dt, 3)));
	}

	/** A clock discontinuity expires the old push and cannot buy a catch-up frame. */
	private static long elapsed(long now, long then) {
		long delta = now - then;
		return now < then || delta < 0 ? Long.MAX_VALUE : delta;
	}
}
