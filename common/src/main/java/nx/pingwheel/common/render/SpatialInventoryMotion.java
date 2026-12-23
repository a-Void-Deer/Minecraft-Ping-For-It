package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** One visual history for the current free list, independent of pointer and gesture clocks. */
@NotNullByDefault
final class SpatialInventoryMotion {
	static final long THUMB_NANOS = 100_000_000L;
	static final long SLIDE_NANOS = 80_000_000L;

	/** Relative to the top of the data area, so rigid camera movement never retargets the thumb. */
	@NotNullByDefault
	record Thumb(double offset, double length) {
		@NotNull Thumb toward(@NotNull Thumb target, double remaining) {
			if (remaining == 0.0) return target;
			if (remaining == 1.0) return this;
			return new Thumb(target.offset + (offset - target.offset) * remaining,
				target.length + (length - target.length) * remaining);
		}
	}

	@NotNullByDefault
	record Frame(@Nullable Thumb thumb, double slide) {
		static final @NotNull Frame STILL = new Frame(null, 0.0);
	}

	private @Nullable SpatialInventoryView previous;
	private @Nullable SpatialInventoryLayout previousLayout;
	private @Nullable Thumb start, target;
	private long thumbBegan, slideBegan;
	private int direction;

	void clear() {
		previous = null;
		previousLayout = null;
		start = target = null;
		direction = 0;
	}

	@NotNull Frame sample(@NotNull SpatialInventoryView view, @NotNull SpatialInventoryLayout layout,
		long now, boolean reduceMotion) {
		int total = view.rows().size(), count = layout.count();
		if (!view.free() || !view.open() || view.retainedRowKey() != null || count <= 0 || total <= count) {
			clear();
			return Frame.STILL;
		}
		double track = count * layout.rowHeight();
		double length = Math.min(track, Math.max(10.0, track * count / total));
		@NotNull Thumb next = new Thumb((track - length) * layout.first() / (total - count), length);
		if (reduceMotion || previous == null || previousLayout == null || start == null || target == null
			|| !previous.listKey().equals(view.listKey()) || previousLayout.rowHeight() != layout.rowHeight()
			|| previousLayout.count() != count) {
			start = target = next;
			thumbBegan = now;
			direction = 0;
		} else {
			if (!target.equals(next)) {
				start = start.toward(target, remaining(now, thumbBegan, THUMB_NANOS));
				target = next;
				thumbBegan = now;
			}
			int step = layout.first() - previousLayout.first();
			if (count == 1 || Math.abs(step) > 1 || view.selectedIndex() - previous.selectedIndex() != step
				|| view.needsConfirmation() || previous.needsConfirmation()
				|| layout.width() != previousLayout.width() || layout.rowsTop() != previousLayout.rowsTop()
				|| (step != 0 || direction != 0) && !sameKeys(previous, view, Math.min(previousLayout.first(), layout.first()),
					Math.max(previousLayout.first(), layout.first()) + count)) {
				direction = 0;
			} else if (step != 0) {
				direction = step;
				slideBegan = now;
			}
		}
		previous = view;
		previousLayout = layout;
		double remainingSlide = remaining(now, slideBegan, SLIDE_NANOS);
		if (remainingSlide == 0.0) direction = 0;
		return new Frame(start.toward(target, remaining(now, thumbBegan, THUMB_NANOS)),
			direction * layout.rowHeight() * 0.25 * remainingSlide);
	}

	/** The entire old/new strip must be a translation, not a replacement or a lane reorder. */
	private static boolean sameKeys(@NotNull SpatialInventoryView old, @NotNull SpatialInventoryView current,
		int first, int end) {
		if (old.rows().size() != current.rows().size()) return false;
		for (int i = first; i < end; i++) {
			SpatialInventoryView.@NotNull Row before = old.rows().get(i), after = current.rows().get(i);
			if (before.resourceKind() != after.resourceKind() || !before.key().equals(after.key())) return false;
		}
		return true;
	}

	private static double remaining(long now, long began, long duration) {
		double left = 1.0 - Math.clamp((now - began) / (double) duration, 0.0, 1.0);
		return left * left * left;
	}
}
