package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;

/** Immutable Full Mapping projection. Distances and offsets are in unscaled row heights. */
@NotNullByDefault
record FullMappingRows(int capacity, double center, double radius, double stride, double fadeDistance,
	int first, int endExclusive) {
	private static final double EDGE_SCALE = 0.3;
	private static final double LOSS = 1.0 - EDGE_SCALE;
	private static final double MEAN_SCALE = 1.0 - LOSS / 3.0;

	static @NotNull FullMappingRows of(@NotNull SpatialInventoryView view, int capacity) {
		int total = view.rows().size(), selected = view.selectedIndex();
		// At rest the scale floor must land on a real row on each side, even for
		// an even number of slots. A single slot keeps its half-row clipping path.
		double radius = Math.max(0.5, Math.floor(capacity / 2.0));
		double fadeDistance = 0.5;
		double stride = 1.0 / MEAN_SCALE;
		if (capacity % 2 == 0) {
			// Fit one more scaled row than logical slots. Keep half an outer row
			// clear of the chrome, and shorten the constant-scale extension on
			// tight strips so it never crowds its still-growing neighbor.
			fadeDistance = Math.min(fadeDistance, radius * EDGE_SCALE / 2.0);
			stride = (capacity / 2.0 - EDGE_SCALE / 2.0) / (radius * MEAN_SCALE + fadeDistance * EDGE_SCALE);
		}
		// A glide may cross either list end. Limit its lag only to keep the selected key visible.
		double sample = view.mapping().center();
		double center = selected >= 0 && selected < total ? Math.clamp(sample, selected - radius, selected + radius)
			: Math.clamp(sample, 0, total - 1);
		// In a one-row strip the row at the radius is already half clipped,
		// so only another half scaled height can enter.
		double reach = radius + (capacity == 1 ? 0.5 * MEAN_SCALE : fadeDistance);
		int first = Math.max(0, (int) Math.floor(center - reach) + 1);
		int end = Math.min(total, (int) Math.ceil(center + reach));
		return new FullMappingRows(capacity, center, radius, stride, fadeDistance, first, end);
	}

	double scale(int index) {
		double fraction = Math.min(1.0, Math.abs(index - center) / radius);
		return 1.0 - LOSS * fraction * fraction;
	}

	double offset(int index) {
		double delta = index - center;
		double distance = Math.abs(delta), inside = Math.min(radius, distance);
		double fraction = inside / radius;
		// Integrate scale rather than multiplying the distance by the endpoint scale.
		double area = inside * (1.0 - LOSS * fraction * fraction / 3.0) + EDGE_SCALE * (distance - inside);
		return Math.copySign(area * stride, delta);
	}

	double opacity(int index) {
		double scale = scale(index);
		double fade = Math.clamp(1.0 - (Math.abs(index - center) - radius) / fadeDistance, 0.0, 1.0);
		if (capacity == 1) fade *= Math.clamp(0.5 + (0.5 - Math.abs(offset(index))) / scale, 0.0, 1.0);
		return (0.54 + 0.46 * scale) * fade;
	}
}
