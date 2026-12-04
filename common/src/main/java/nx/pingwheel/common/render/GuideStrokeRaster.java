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

import nx.pingwheel.common.render.SpatialOverlayRenderer.FillPainter;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuideLine;

/**
 * Sparse pixel-art rasterization for the wheel's straight strokes. Static
 * divider geometry can be reused through the bounded {@link Cache}; dynamic
 * arrows always rasterize one stroke set per draw.
 */
@NotNullByDefault
final class GuideStrokeRaster {

	private GuideStrokeRaster() {}

	/** One immutable, half-open horizontal pixel run on one row. */
	@NotNullByDefault
	record Run(int y, int start, int end, boolean core) {}

	/** One temporary half-open horizontal interval on one row. */
	@NotNullByDefault
	private record Span(int start, int end) {}

	/**
	 * Rasterizes strokes to immutable ordered runs: every dark-rim run first,
	 * then every light-core run. Cost follows the strokes' touched rows and
	 * spans, not their bounding-box area.
	 */
	static @Unmodifiable List<Run> rasterize(@Unmodifiable List<GuideLine> strokes) {
		if (strokes.isEmpty()) {
			return List.of();
		}
		Map<Integer, List<Span>> coreRows = new TreeMap<>();
		for (GuideLine stroke : strokes) {
			addCoreRuns(coreRows, stroke);
		}
		if (coreRows.isEmpty()) {
			return List.of();
		}
		mergeRuns(coreRows);
		Map<Integer, List<Span>> rimRows = new TreeMap<>();
		addRimRuns(rimRows, coreRows);
		mergeRuns(rimRows);
		List<Run> runs = new ArrayList<>();
		appendRimRuns(runs, rimRows, coreRows);
		appendCoreRuns(runs, coreRows);
		return List.copyOf(runs);
	}

	/** Rasterizes and submits one stroke set. Dynamic arrows use this uncached path. */
	static void drawStrokes(FillPainter painter, @Unmodifiable List<GuideLine> strokes,
		int coreColor, int edgeColor) {
		if ((coreColor >>> 24) == 0 && (edgeColor >>> 24) == 0) {
			return;
		}
		paintRuns(painter, rasterize(strokes), coreColor, edgeColor);
	}

	/** Submits pre-rasterized runs in their stored order. */
	static void paintRuns(FillPainter painter, @Unmodifiable List<Run> runs, int coreColor, int edgeColor) {
		boolean drawCore = (coreColor >>> 24) != 0;
		boolean drawEdge = (edgeColor >>> 24) != 0;
		if (!drawCore && !drawEdge) {
			return;
		}
		for (Run run : runs) {
			if (run.core() ? !drawCore : !drawEdge) continue;
			painter.fill(run.start(), run.y(), run.end(), run.y() + 1, run.core() ? coreColor : edgeColor);
		}
	}

	/** Bounded, geometry-only LRU reuse for static divider runs. */
	@NotNullByDefault
	static final class Cache {
		static final int CAPACITY = 4;

		private final LinkedHashMap<@Unmodifiable List<GuideLine>, @Unmodifiable List<Run>> entries =
			new LinkedHashMap<>(CAPACITY + 1, 0.75f, true);

		@Unmodifiable List<Run> runs(@Unmodifiable List<GuideLine> boundaries) {
			if (boundaries.isEmpty()) {
				return List.of();
			}
			@Nullable @Unmodifiable List<Run> runs = entries.get(boundaries);
			if (runs == null) {
				runs = rasterize(boundaries);
				entries.put(List.copyOf(boundaries), runs);
				if (entries.size() > CAPACITY) {
					entries.remove(entries.keySet().iterator().next());
				}
			}
			return runs;
		}

		void paint(FillPainter painter, @Unmodifiable List<GuideLine> boundaries, int coreColor, int edgeColor) {
			if (boundaries.isEmpty()
				|| ((coreColor >>> 24) == 0 && (edgeColor >>> 24) == 0)) {
				return;
			}
			GuideStrokeRaster.paintRuns(painter, runs(boundaries), coreColor, edgeColor);
		}
	}

	private static void addCoreRuns(Map<Integer, List<Span>> rows, GuideLine stroke) {
		int steps = pixelSteps(stroke);
		if (steps < 0) return;
		double dx = stroke.x2() - stroke.x1();
		double dy = stroke.y2() - stroke.y1();
		int runY = (int) Math.round(stroke.y1());
		int runStart = (int) Math.round(stroke.x1());
		int runEnd = runStart;
		for (int i = 1; i <= steps; i++) {
			double t = (double) i / steps;
			int x = (int) Math.round(stroke.x1() + dx * t);
			int y = (int) Math.round(stroke.y1() + dy * t);
			if (y == runY && x >= runStart - 1 && x <= runEnd + 1) {
				if (x < runStart) runStart = x;
				if (x > runEnd) runEnd = x;
				continue;
			}
			addRun(rows, runY, runStart, runEnd + 1);
			runY = y;
			runStart = x;
			runEnd = x;
		}
		addRun(rows, runY, runStart, runEnd + 1);
	}

	private static void addRimRuns(Map<Integer, List<Span>> rows, Map<Integer, List<Span>> coreRows) {
		for (var entry : coreRows.entrySet()) {
			int y = entry.getKey();
			for (Span run : entry.getValue()) {
				addRun(rows, y - 1, run.start() - 1, run.end() + 1);
				addRun(rows, y, run.start() - 1, run.end() + 1);
				addRun(rows, y + 1, run.start() - 1, run.end() + 1);
			}
		}
	}

	private static void addRun(Map<Integer, List<Span>> rows, int y, int start, int end) {
		if (start >= end) return;
		rows.computeIfAbsent(y, key -> new ArrayList<>()).add(new Span(start, end));
	}

	private static void mergeRuns(Map<Integer, List<Span>> rows) {
		for (var entry : rows.entrySet()) {
			List<Span> spans = entry.getValue();
			spans.sort(Comparator.comparingInt(Span::start));
			List<Span> merged = new ArrayList<>(spans.size());
			for (Span span : spans) {
				if (merged.isEmpty()) {
					merged.add(span);
					continue;
				}
				Span previous = merged.getLast();
				if (span.start() <= previous.end()) {
					if (span.end() > previous.end()) {
						merged.set(merged.size() - 1, new Span(previous.start(), span.end()));
					}
				} else {
					merged.add(span);
				}
			}
			entry.setValue(merged);
		}
	}

	private static void appendRimRuns(List<Run> runs, Map<Integer, List<Span>> rimRows,
		Map<Integer, List<Span>> coreRows) {
		for (var entry : rimRows.entrySet()) {
			int y = entry.getKey();
			List<Span> coreSpans = coreRows.getOrDefault(y, List.of());
			int coreIndex = 0;
			for (Span rimSpan : entry.getValue()) {
				while (coreIndex < coreSpans.size() && coreSpans.get(coreIndex).end() <= rimSpan.start()) {
					coreIndex++;
				}
				int cursor = rimSpan.start();
				int index = coreIndex;
				while (index < coreSpans.size() && coreSpans.get(index).start() < rimSpan.end()) {
					Span coreSpan = coreSpans.get(index);
					if (coreSpan.start() > cursor) {
						runs.add(new Run(y, cursor, coreSpan.start(), false));
					}
					if (coreSpan.end() > cursor) {
						cursor = coreSpan.end();
					}
					index++;
				}
				if (cursor < rimSpan.end()) {
					runs.add(new Run(y, cursor, rimSpan.end(), false));
				}
				coreIndex = index;
			}
		}
	}

	private static void appendCoreRuns(List<Run> runs, Map<Integer, List<Span>> coreRows) {
		for (var entry : coreRows.entrySet()) {
			int y = entry.getKey();
			for (Span span : entry.getValue()) {
				runs.add(new Run(y, span.start(), span.end(), true));
			}
		}
	}

	private static int pixelSteps(GuideLine stroke) {
		double dx = stroke.x2() - stroke.x1();
		double dy = stroke.y2() - stroke.y1();
		if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
			return -1;
		}
		return (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)));
	}
}
