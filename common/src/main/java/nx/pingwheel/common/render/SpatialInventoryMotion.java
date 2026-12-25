package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Only opacity can transition here. Row positions and the thumb follow the session's window directly. */
@NotNullByDefault
final class SpatialInventoryMotion {
	@NotNullByDefault
	record Thumb(double offset, double length) {}
	@NotNullByDefault
	record Opacity(double foreground, double background) {}
	@NotNullByDefault
	record Frame(@Nullable Thumb thumb, double selectedCoverage, @NotNull @Unmodifiable Map<@NotNull String, @NotNull Opacity> rows) {
		private static final @NotNull Opacity PLAIN = new Opacity(1, 0);

		@NotNull Opacity opacity(@NotNull String key, boolean selected) {
			@Nullable Opacity sampled = rows.get(key);
			return sampled != null ? sampled : selected ? new Opacity(1, selectedCoverage) : PLAIN;
		}
	}

	private final @NotNull SpatialOverlayTransitions<@NotNull String, @NotNull Boolean> overlays;
	private @Nullable String owner;
	private double windowStart;

	SpatialInventoryMotion(long duration, int capacity) {
		overlays = new SpatialOverlayTransitions<>(duration, capacity, 1.0);
	}

	void clear() {
		owner = null;
		overlays.clear();
	}

	@NotNull Frame sample(@NotNull SpatialInventoryView view, @NotNull SpatialInventoryLayout layout,
		double selectedCoverage, long now, boolean reduceMotion) {
		if (view.free()) {
			clear();
			return new Frame(thumb(view, layout), selectedCoverage, Map.of());
		}
		// Keep Full Mapping's selection crossfade and returning siblings, but never
		// animate a scroll a second time or give an outgoing key a drawable pose.
		boolean snap = reduceMotion || !view.listKey().equals(owner) || windowStart != layout.windowStart();
		owner = view.listKey();
		windowStart = layout.windowStart();
		@NotNull List<SpatialOverlayTransitions.@NotNull Target<@NotNull String, @NotNull Boolean>> targets = new ArrayList<>();
		for (int index = layout.first(); index < layout.endExclusive(); index++) {
			@NotNull String key = view.rows().get(index).key();
			if (view.retainedRowKey() != null && !key.equals(view.retainedRowKey())) continue;
			boolean selected = index == view.selectedIndex();
			targets.add(new SpatialOverlayTransitions.Target<>(key, 0, 0, 1, 1, 0, 0, selected, null,
				selected ? selectedCoverage : 0.0));
		}
		@NotNull Map<@NotNull String, @NotNull Opacity> rows = new HashMap<>();
		for (SpatialOverlayTransitions.@NotNull State<@NotNull String, @NotNull Boolean> state : overlays.update(targets, now, snap)) {
			if (state.present()) rows.put(state.key(), new Opacity(state.alpha(), state.backgroundAlpha()));
		}
		return new Frame(null, selectedCoverage, Map.copyOf(rows));
	}

	private static @Nullable Thumb thumb(@NotNull SpatialInventoryView view, @NotNull SpatialInventoryLayout layout) {
		int total = view.rows().size(), count = layout.count();
		if (view.retainedRowKey() != null || count <= 0 || total <= count) return null;
		double track = count * layout.rowHeight();
		double length = Math.min(track, Math.max(10.0, track * count / total));
		return new Thumb((track - length) * layout.windowStart() / (total - count), length);
	}
}
