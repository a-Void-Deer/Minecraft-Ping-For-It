package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;

/** Immutable Full Mapping projection. Distances and offsets are in unscaled row heights. */
@NotNullByDefault
record FullMappingRows(int capacity, double center, double radius, int first, int endExclusive) {
	private static final double EDGE_SCALE = 0.7;
	private static final double LOSS = 1.0 - EDGE_SCALE;
	private static final double MEAN_SCALE = 1.0 - LOSS / 3.0;
	private static final double EDGE_PITCH = EDGE_SCALE / MEAN_SCALE;
	private static final double FADE_DISTANCE = 0.5;

	private static double radius(int capacity) {
		// Even strips center the two outer rows on the clip edges instead of
		// squeezing an extra row into the strip. One slot keeps its half-row tie.
		return Math.max(0.5, capacity / 2);
	}

	static @NotNull FullMappingRows of(@NotNull SpatialInventoryView view, int capacity) {
		int total = view.rows().size(), selected = view.selectedIndex();
		double radius = radius(capacity);
		// A glide may cross either list end. Limit its lag only to keep the selected key visible.
		double sample = view.mapping().center();
		double center = selected >= 0 && selected < total ? Math.clamp(sample, selected - radius, selected + radius)
			: Math.clamp(sample, 0, total - 1);
		// Beyond the radius the pitch is constant. Stop at whichever comes first:
		// the end of the fade or the last sliver clearing the strip.
		double room = capacity / 2.0 - radius + EDGE_SCALE / 2.0;
		double reach = radius + Math.min(FADE_DISTANCE, room / EDGE_PITCH);
		int first = Math.max(0, (int) Math.floor(center - reach) + 1);
		int end = Math.min(total, (int) Math.ceil(center + reach));
		return new FullMappingRows(capacity, center, radius, first, end);
	}

	double scale(int index) {
		double fraction = Math.min(1.0, Math.abs(index - center) / radius);
		return 1.0 - LOSS * fraction * fraction;
	}

	double offset(int index) {
		return project(index - center, radius);
	}

	static double projectedOffset(int capacity, double delta) {
		return project(delta, radius(capacity));
	}

	private static double project(double delta, double radius) {
		// Normalize the integral of the scale curve so the edge lands at the
		// radius. Continue at its final pitch without a change in velocity.
		double distance = Math.abs(delta);
		if (distance >= radius) return Math.copySign(radius + (distance - radius) * EDGE_PITCH, delta);
		double fraction = delta / radius;
		return delta * (1.0 - LOSS * fraction * fraction / 3.0) / MEAN_SCALE;
	}

	double opacity(int index) {
		double scale = scale(index);
		double fade = 1.0 - (Math.abs(index - center) - radius) / FADE_DISTANCE;
		double exposed = 0.5 + (capacity / 2.0 - Math.abs(offset(index))) / scale;
		return (0.54 + 0.46 * scale) * Math.clamp(Math.min(fade, exposed), 0.0, 1.0);
	}
}
