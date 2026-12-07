package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import nx.pingwheel.common.render.SpatialOverlayRenderer.GuideLine;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuidePaint;

/** Sparse square-pixel strokes for one radial menu's centre guides, in menu-local coordinates. */
@NotNullByDefault
final class GuideStrokeRaster {

	private GuideStrokeRaster() {}

	/** One immutable, half-open horizontal pixel run on one row. */
	@NotNullByDefault
	record Run(int y, int start, int end, boolean core) {}

	@NotNullByDefault
	private record Span(int start, int end) {}

	/**
	 * Union the one-pixel cores of the dividers and every supplied closed circle
	 * before applying the square one-pixel rim. Subtract the core from the rim so
	 * every covered pixel receives only one color and one alpha, including at
	 * chord seams and intersections. Work follows the touched rows and spans, not
	 * their area.
	 */
	static @Unmodifiable List<Run> rasterize(GuidePaint guide) {
		Map<Integer, List<Span>> coreRows = new TreeMap<>();
		for (GuideLine stroke : guide.boundaries()) addCoreRuns(coreRows, stroke);
		for (GuideLine stroke : guide.circle()) addCoreRuns(coreRows, stroke);
		for (GuideLine stroke : guide.strokeCircle()) addCoreRuns(coreRows, stroke);
		if (coreRows.isEmpty()) return List.of();
		mergeRuns(coreRows);

		Map<Integer, List<Span>> rimRows = new TreeMap<>();
		for (var entry : coreRows.entrySet()) {
			int y = entry.getKey();
			for (Span run : entry.getValue()) {
				for (int dy = -1; dy <= 1; dy++) {
					addRun(rimRows, y + dy, run.start() - 1, run.end() + 1);
				}
			}
		}
		mergeRuns(rimRows);
		List<Run> runs = new ArrayList<>();
		appendRimRuns(runs, rimRows, coreRows);
		for (var entry : coreRows.entrySet()) {
			for (Span span : entry.getValue()) runs.add(new Run(entry.getKey(), span.start(), span.end(), true));
		}
		return List.copyOf(runs);
	}

	/** Bounded LRU; lookup uses only the existing local divider endpoints and circle geometry. */
	@NotNullByDefault
	static final class Cache {
		private static final int CAPACITY = 8;
		private final LinkedHashMap<GuidePaint, @Unmodifiable List<Run>> entries =
			new LinkedHashMap<>(CAPACITY + 1, 0.75f, true);

		@Unmodifiable List<Run> runs(GuidePaint guide) {
			@Nullable @Unmodifiable List<Run> runs = entries.get(guide);
			if (runs == null) {
				runs = rasterize(guide);
				entries.put(guide, runs);
				if (entries.size() > CAPACITY) entries.pollFirstEntry();
			}
			return runs;
		}
	}

	private static void addCoreRuns(Map<Integer, List<Span>> rows, GuideLine stroke) {
		double dx = stroke.x2() - stroke.x1();
		double dy = stroke.y2() - stroke.y1();
		double length = Math.max(Math.abs(dx), Math.abs(dy));
		if (!Double.isFinite(length) || length > Integer.MAX_VALUE - 1) return;
		int steps = (int) Math.ceil(length);
		int runY = (int) Math.round(stroke.y1());
		int runStart = (int) Math.round(stroke.x1());
		int runEnd = runStart;
		for (int i = 1; i <= steps; i++) {
			double t = (double) i / steps;
			int x = (int) Math.round(stroke.x1() + dx * t);
			int y = (int) Math.round(stroke.y1() + dy * t);
			if (y == runY && x >= runStart - 1 && x <= runEnd + 1) {
				runStart = Math.min(runStart, x);
				runEnd = Math.max(runEnd, x);
				continue;
			}
			addRun(rows, runY, runStart, runEnd + 1);
			runY = y;
			runStart = x;
			runEnd = x;
		}
		addRun(rows, runY, runStart, runEnd + 1);
	}

	private static void addRun(Map<Integer, List<Span>> rows, int y, int start, int end) {
		if (start >= end) return;
		rows.computeIfAbsent(y, key -> new ArrayList<>()).add(new Span(start, end));
	}

	private static void mergeRuns(Map<Integer, List<Span>> rows) {
		for (List<Span> spans : rows.values()) {
			spans.sort(Comparator.comparingInt(Span::start));
			int count = 0;
			Span merged = spans.getFirst();
			for (int i = 1; i < spans.size(); i++) {
				Span next = spans.get(i);
				if (next.start() <= merged.end()) {
					if (next.end() > merged.end()) merged = new Span(merged.start(), next.end());
				} else {
					spans.set(count++, merged);
					merged = next;
				}
			}
			spans.set(count++, merged);
			spans.subList(count, spans.size()).clear();
		}
	}

	private static void appendRimRuns(List<Run> runs, Map<Integer, List<Span>> rimRows,
		Map<Integer, List<Span>> coreRows) {
		for (var entry : rimRows.entrySet()) {
			int y = entry.getKey();
			List<Span> coreSpans = coreRows.getOrDefault(y, List.of());
			int index = 0;
			for (Span rim : entry.getValue()) {
				int cursor = rim.start();
				// Each core span lies wholly in one merged rim span in its row.
				while (index < coreSpans.size() && coreSpans.get(index).start() < rim.end()) {
					Span core = coreSpans.get(index++);
					if (core.start() > cursor) runs.add(new Run(y, cursor, core.start(), false));
					cursor = core.end();
				}
				if (cursor < rim.end()) runs.add(new Run(y, cursor, rim.end(), false));
			}
		}
	}
}
