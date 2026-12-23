package nx.pingwheel.common.client.spatial;

import java.util.Arrays;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;

import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.render.SpatialInventoryLayout;

/** Free-list motion only. Input can arm the clock, but only a frame can glide a row. */
@NotNullByDefault
final class InventoryEdgeScroll {
	private static final int SAMPLE_MILLIS = 80;
	private static final double SAMPLE_SECONDS = SAMPLE_MILLIS / 1000.0;
	private static final double BOOST_START = 3;
	private static final double BOOST_FULL = 15;
	private static final long DELAY_MILLIS = 100;
	private static final long FRAME_CAP_MILLIS = 50;
	private static final long STALL_MILLIS = 150;
	private static final long STAY_LIMIT_MILLIS = 800;
	private static final double DECAY_MILLIS = 180;

	private final @NotNull InventoryListModel list;
	// One bucket per millisecond, including the in-row approach to the edge.
	// All samples have the same sign. Reversing starts an independent approach.
	private final double @NotNull [] rawRows = new double[SAMPLE_MILLIS];
	private int bucket;
	private int direction;
	private long sampledAt;
	private boolean armed;
	private long enteredAt;
	private long tickedAt;
	private double boost;
	private double milliRows;

	InventoryEdgeScroll(@NotNull InventoryListModel list) {
		this.list = list;
	}

	void cancel() {
		if (direction != 0) Arrays.fill(rawRows, 0);
		direction = 0;
		armed = false;
		boost = 0;
		milliRows = 0;
	}

	void move(double y, double dy, double sensitivity, @NotNull SpatialInventoryLayout layout,
		@NotNull Viewport viewport, long nowMillis, boolean staying) {
		int sign = dy < 0 ? -1 : 1;
		if (!hasHiddenRows(sign, layout)) {
			cancel();
			return;
		}
		// A push can arrive after the idle deadline but before the next frame observes it.
		if (direction != sign || expired(nowMillis, staying)) cancel();
		direction = sign;
		sample(Math.abs(dy) / sensitivity / layout.rowHeight(), nowMillis);
		if (depth(y, layout, viewport) <= 0) {
			if (armed) cancel();
			return;
		}
		if (!armed) {
			armed = true;
			enteredAt = tickedAt = nowMillis;
		}
		double distance = 0;
		for (double rows : rawRows) distance += rows;
		boost = smooth((distance / SAMPLE_SECONDS - BOOST_START) / (BOOST_FULL - BOOST_START));
	}

	private boolean expired(long nowMillis, boolean staying) {
		return nowMillis < sampledAt || armed && (elapsed(nowMillis, tickedAt) > STALL_MILLIS
			|| staying && elapsed(nowMillis, sampledAt) >= STAY_LIMIT_MILLIS);
	}

	private void sample(double rows, long nowMillis) {
		long gap = elapsed(nowMillis, sampledAt);
		if (gap >= SAMPLE_MILLIS) Arrays.fill(rawRows, 0);
		else {
			for (int i = 0; i < gap; i++) {
				bucket = (bucket + 1) % SAMPLE_MILLIS;
				rawRows[bucket] = 0;
			}
		}
		sampledAt = nowMillis;
		// A single millisecond can already saturate the entire velocity window.
		rawRows[bucket] = Math.min(BOOST_FULL * SAMPLE_SECONDS, rawRows[bucket] + rows);
	}

	boolean tick(double y, @NotNull SpatialInventoryLayout layout, @NotNull Viewport viewport,
		long nowMillis, boolean staying) {
		if (!armed) return false;
		double depth = depth(y, layout, viewport);
		if (expired(nowMillis, staying) || depth <= 0 || !hasHiddenRows(direction, layout)) {
			cancel();
			return false;
		}
		long frame = elapsed(nowMillis, tickedAt);
		long idle = elapsed(nowMillis, sampledAt);
		tickedAt = nowMillis;
		long dt = Math.min(Math.min(frame, FRAME_CAP_MILLIS), elapsed(nowMillis, enteredAt) - DELAY_MILLIS);
		if (dt <= 0) return false;
		double gain = boost * Math.exp(-Math.max(0, idle - DELAY_MILLIS) / DECAY_MILLIS);
		// Keep rows/s times milliseconds until the step. Repeated full-depth
		// frames at the steady rate then land exactly on whole-row boundaries.
		milliRows += smooth(depth) * (6 + 12 * gain) * dt;
		// At 18 rows/s and at most 50 ms there can be only one new whole row.
		if (milliRows < 1000) return false;
		milliRows -= 1000;
		boolean moved = list.glide(direction) != 0;
		if (!moved || !hasHiddenRows(direction, layout)) cancel();
		return moved;
	}

	private boolean hasHiddenRows(int sign, @NotNull SpatialInventoryLayout layout) {
		return layout.count() > 0 && (sign < 0 ? list.windowFirst() > 0
			: list.windowFirst() < list.size() - layout.count());
	}

	private double depth(double y, @NotNull SpatialInventoryLayout layout, @NotNull Viewport viewport) {
		double top = -viewport.centerY() - viewport.viewY();
		double bottom = viewport.height() - 1.0 - viewport.centerY() - viewport.viewY();
		double edge = direction < 0 ? layout.rowsTop() : layout.rowsBottom();
		if (!Double.isFinite(y) || (direction < 0 ? edge > bottom : edge <= top)) return 0;
		double limit = direction < 0 ? top : bottom;
		double available = Math.min(1.5 * layout.rowHeight(), direction * (limit - edge));
		return available >= 1 ? direction * (y - edge) / available : 0;
	}

	private static double smooth(double value) {
		double u = Math.clamp(value, 0, 1);
		return u * u * (3 - 2 * u);
	}

	/** A clock discontinuity expires old samples and cannot buy a catch-up frame. */
	private static long elapsed(long now, long then) {
		long delta = now - then;
		return now < then || delta < 0 ? Long.MAX_VALUE : delta;
	}
}
