package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.render.RecordingWheelGraphics.Vertex;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuideLine;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuidePaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.render.SpatialOverlayTransitions.State;

import static nx.pingwheel.common.render.RecordingWheelGraphics.assertQuad;
import static nx.pingwheel.common.render.RecordingWheelGraphics.quad;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless oracles for the high-contrast divider and entry-arrow pixel stroke:
 * one light core inside a dark rim, integer GUI pixels, a union rasterization
 * that never submits a translucent pixel twice, and an untouched deadzone
 * circle. No GuiGraphics GL submission or manual rendering evidence is claimed.
 */
@NotNullByDefault
class SpatialOverlayRendererGuideStrokeTest {

	private static final int CORE = SpatialOverlayRenderer.DIVIDER_CORE_COLOR;
	private static final int EDGE = SpatialOverlayRenderer.DIVIDER_EDGE_COLOR;
	private static final int GUIDE = SpatialOverlayRenderer.GUIDE_COLOR;
	private static final double EPSILON = 1.0e-9;

	@BeforeAll
	static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test
	void dividerStrokeIsALightCoreInsideADedupedDarkRim() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var batch = new WheelQuadBatch(graphics);
		batch.hardFlush();
		GuideStrokeRaster.drawStrokes(batch, List.of(new GuideLine(0, 0, 4, 0)), CORE, EDGE);
		batch.finish();

		@Unmodifiable List<Vertex> vertices = graphics.batches().stream()
			.flatMap(batchValue -> batchValue.vertices().stream()).toList();
		assertEquals(5, vertices.size() / 4, "the rim's horizontal runs and core merge into five quads");
		assertQuad(vertices, 0, quad(-1, -1, 7, 1, 0, EDGE));
		assertQuad(vertices, 1, quad(-1, 0, 1, 1, 0, EDGE));
		assertQuad(vertices, 2, quad(5, 0, 1, 1, 0, EDGE));
		assertQuad(vertices, 3, quad(-1, 1, 7, 1, 0, EDGE));
		assertQuad(vertices, 4, quad(0, 0, 5, 1, 0, CORE));

		Set<Long> core = pixelsOf(vertices, CORE);
		Set<Long> edge = pixelsOf(vertices, EDGE);
		Set<Long> expectedCore = new HashSet<>();
		for (int x = 0; x <= 4; x++) expectedCore.add(pixel(x, 0));
		assertEquals(expectedCore, core);
		Set<Long> expectedEdge = new HashSet<>();
		for (int x = -1; x <= 5; x++) {
			expectedEdge.add(pixel(x, -1));
			expectedEdge.add(pixel(x, 1));
		}
		expectedEdge.add(pixel(-1, 0));
		expectedEdge.add(pixel(5, 0));
		assertEquals(expectedEdge, edge);
		assertTrue(Collections.disjoint(core, edge), "the rim never repaints the core");
	}

	@Test
	void repeatedAndOverlappingStrokesRasterizeToTheSameSingleLayerPixels() throws ReflectiveOperationException {
		var single = batchPixels(batch -> GuideStrokeRaster.drawStrokes(
			batch, List.of(new GuideLine(0, 0, 6, 0)), CORE, EDGE));
		var overlapping = batchPixels(batch -> GuideStrokeRaster.drawStrokes(batch,
			List.of(new GuideLine(0, 0, 4, 0), new GuideLine(2, 0, 6, 0)), CORE, EDGE));
		assertEquals(single, overlapping,
			"a shared boundary or crossing is emitted once instead of double-submitting translucent pixels");
	}

	@Test
	void diagonalStrokeOnlyTouchesItsOwnRowsAndKeepsTheRimDisjoint() throws ReflectiveOperationException {
		var pixels = batchPixels(batch -> GuideStrokeRaster.drawStrokes(
			batch, List.of(new GuideLine(0, 0, 3, 3)), CORE, EDGE));
		assertEquals(14, pixels.size() / 4, "four core rows plus ten rim runs");
		Set<Long> core = pixelsOf(pixels, CORE);
		Set<Long> edge = pixelsOf(pixels, EDGE);
		assertEquals(Set.of(pixel(0, 0), pixel(1, 1), pixel(2, 2), pixel(3, 3)), core);
		assertEquals(20, edge.size(), "the rim is bounded by the diagonal's own rows");
		assertTrue(Collections.disjoint(core, edge), "the rim never repaints the core");
		for (long edgePixel : edge) {
			assertTrue(hasCoreNeighbour(core, edgePixel), "every rim pixel touches the core");
		}
	}

	@Test
	void entryArrowGeometryIsAShaftAndTwoBackwardWingsOnTheArbitraryRay() {
		@Unmodifiable List<GuideLine> strokes = SpatialOverlayRenderer.entryArrowStrokes(10, 20, 40, 50, 9, 30);
		assertEquals(3, strokes.size());
		assertEquals(new GuideLine(10, 20, 40, 50), strokes.get(0), "the shaft follows the requested ray");
		assertEndpoint(strokes.get(1), 40, 50, 37.67062859407731, 41.306667563398386);
		assertEndpoint(strokes.get(2), 40, 50, 31.306667563398386, 47.67062859407731);

		assertTrue(SpatialOverlayRenderer.entryArrowStrokes(0, 0, 0, 0, 5, 30).isEmpty(),
			"a degenerate ray has no direction");
		assertTrue(SpatialOverlayRenderer.entryArrowStrokes(0, 0, 10, 0, 0, 30).isEmpty(),
			"a zero wing length paints no wing");
		assertTrue(SpatialOverlayRenderer.entryArrowStrokes(0, 0, 10, 0, 5, Double.NaN).isEmpty(),
			"a non-finite wing angle is rejected");
	}

	@Test
	void entryArrowPaintsItsShaftAndBothWingsAsOneDisjointStroke() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var batch = new WheelQuadBatch(graphics);
		batch.hardFlush();
		GuideStrokeRaster.drawStrokes(batch,
			SpatialOverlayRenderer.entryArrowStrokes(0, 0, 12, 0, 5, 45), CORE, EDGE);
		batch.finish();

		assertEquals(1, graphics.batches().size(), "shaft, wings, rim and core share one batch");
		@Unmodifiable List<Vertex> vertices = graphics.batches().getFirst().vertices();
		assertTrue(vertices.stream().allMatch(vertex -> vertex.argb() == CORE || vertex.argb() == EDGE),
			"the primitive emits only its two stroke layers");
		Set<Long> core = pixelsOf(vertices, CORE);
		Set<Long> edge = pixelsOf(vertices, EDGE);
		for (int x = 0; x <= 12; x++) assertTrue(core.contains(pixel(x, 0)), "the shaft core reaches x=" + x);
		assertTrue(core.contains(pixel(8, 4)), "the upper wing reaches its rasterized endpoint");
		assertTrue(core.contains(pixel(8, -4)), "the lower wing reaches its rasterized endpoint");
		assertTrue(Collections.disjoint(core, edge), "the rim never repaints the core");
		for (long edgePixel : edge) {
			assertTrue(hasCoreNeighbour(core, edgePixel), "every rim pixel touches the core");
		}
	}

	@Test
	void guideIntegrationKeepsTheDeadzoneCircleOnTheLegacyTranslucentGrey() throws ReflectiveOperationException {
		var guide = new GuidePaint(List.of(new GuideLine(0, 0, 4, 0)),
			List.of(new GuideLine(0, -4, 4, -4)));
		var graphics = new RecordingWheelGraphics();
		var batch = new WheelQuadBatch(graphics);
		batch.hardFlush();
		SpatialOverlayRenderer.drawGuides(batch, guide, state(guide), 1.0);
		batch.finish();

		@Unmodifiable List<Vertex> vertices = graphics.batches().getFirst().vertices();
		assertEquals(10, vertices.size() / 4, "five divider quads, then five one-pixel circle quads");
		assertQuad(vertices, 0, quad(-1, -1, 7, 1, 0, EDGE));
		assertQuad(vertices, 4, quad(0, 0, 5, 1, 0, CORE));
		for (int x = 0; x <= 4; x++) {
			assertQuad(vertices, 5 + x, quad(x, -4, 1, 1, 0, GUIDE));
		}
	}

	@Test
	void cachedRasterizationMatchesUncachedAndReusesOneGeometry() throws ReflectiveOperationException {
		@Unmodifiable List<GuideLine> boundaries = eightSectorBoundaries();
		var uncached = batchPixels(batch -> GuideStrokeRaster.drawStrokes(batch, boundaries, CORE, EDGE));
		var cache = new GuideStrokeRaster.Cache();
		var first = batchPixels(batch -> cache.paint(batch, boundaries, CORE, EDGE));
		var second = batchPixels(batch -> cache.paint(batch, boundaries, CORE, EDGE));
		assertEquals(uncached, first, "the cached path preserves the uncached run order");
		assertEquals(first, second, "a repeat draw reuses the same ordered runs");
		assertSame(cache.runs(boundaries), cache.runs(boundaries),
			"stable geometry reuses the same immutable run list");
	}

	@Test
	void boundedCacheEvictsLeastRecentlyUsedGeometry() {
		var cache = new GuideStrokeRaster.Cache();
		var geometries = new ArrayList<List<GuideLine>>(GuideStrokeRaster.Cache.CAPACITY);
		for (int i = 0; i < GuideStrokeRaster.Cache.CAPACITY; i++) {
			geometries.add(List.of(new GuideLine(i, 0, i + 4, 0)));
		}
		var first = cache.runs(geometries.get(0));
		var second = cache.runs(geometries.get(1));
		for (int i = 2; i < geometries.size(); i++) cache.runs(geometries.get(i));
		assertSame(first, cache.runs(geometries.get(0)),
			"a hit reuses the same list and refreshes its recency");
		cache.runs(List.of(new GuideLine(100, 0, 104, 0)));
		assertSame(first, cache.runs(geometries.get(0)),
			"the refreshed geometry remains cached");
		assertNotSame(second, cache.runs(geometries.get(1)),
			"the least recently used geometry is rebuilt after bounded eviction");
	}

	@Test
	void cacheSeparatesRadiusAndRetainedBoundaryChanges() {
		var cache = new GuideStrokeRaster.Cache();
		var full = eightSectorBoundaries();
		var shorter = List.of(new GuideLine(0, -12, 0, -67), new GuideLine(0, 12, 0, 67));
		var retained = full.subList(0, 2);
		var fullRuns = cache.runs(full);
		var shorterRuns = cache.runs(shorter);
		var retainedRuns = cache.runs(retained);
		assertNotSame(fullRuns, shorterRuns, "a changed radius has its own runs");
		assertNotSame(fullRuns, retainedRuns, "retained boundaries have their own runs");
		assertSame(fullRuns, cache.runs(full), "the original geometry is still cached");
	}

	@Test
	void cachedGuideDrawAppliesPositionAndAlphaWithoutInvalidatingGeometry() throws ReflectiveOperationException {
		var guide = new GuidePaint(List.of(new GuideLine(0, 0, 4, 0)), List.of());
		var cache = new GuideStrokeRaster.Cache();
		var runs = cache.runs(guide.boundaries());
		var first = guidePixels(guide, 4, 5, 1.0, cache);
		var second = guidePixels(guide, 20, 30, 0.5, cache);
		assertSame(runs, cache.runs(guide.boundaries()),
			"position and fade changes do not rebuild the geometry");
		assertTrue(first.stream().anyMatch(vertex -> vertex.argb() == EDGE));
		assertTrue(second.stream().anyMatch(vertex ->
			vertex.argb() == SpatialOverlayRenderer.withAlpha(SpatialOverlayRenderer.DIVIDER_EDGE_COLOR, 0.5)));
		assertEquals(guidePixels(guide, 20, 30, 0.5, null), second,
			"cached and uncached draws submit the same transformed runs in the same order");
	}

	private static @Unmodifiable List<GuideLine> eightSectorBoundaries() {
		var choices = new ArrayList<SpatialController.ChoiceView>(8);
		for (int i = 0; i < 8; i++) {
			double span = i % 2 == 0 ? 55.0 : 35.0;
			String id = "entry-" + i;
			choices.add(new SpatialController.ChoiceView(id, id, null, false, false, false, false, false,
				i * 45.0 - span / 2.0, span, null));
		}
		return SpatialOverlayRenderer.menuBoundaries(choices, 24.0, 67.0);
	}

	private static @Unmodifiable List<Vertex> guidePixels(GuidePaint guide, double x, double y, double alpha,
		GuideStrokeRaster.@Nullable Cache cache) throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var batch = new WheelQuadBatch(graphics);
		batch.hardFlush();
		SpatialOverlayRenderer.drawGuides(batch, guide, state(guide, x, y), alpha, cache);
		batch.finish();
		return graphics.batches().stream().flatMap(value -> value.vertices().stream()).toList();
	}

	private static State<VisualKey, Paint> state(GuidePaint guide, double x, double y) {
		return new State<>(new VisualKey("guide", "root", ""), x, y, 1, 1, true, guide, 0);
	}

	private static State<VisualKey, Paint> state(GuidePaint guide) {
		return new State<>(new VisualKey("guide", "root", ""), 0, 0, 1, 1, true, guide, 0);
	}

	private static @Unmodifiable List<Vertex> batchPixels(StrokePaint paint) throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var batch = new WheelQuadBatch(graphics);
		batch.hardFlush();
		paint.paint(batch);
		batch.finish();
		return graphics.batches().stream().flatMap(value -> value.vertices().stream()).toList();
	}

	private static @Unmodifiable Set<Long> pixelsOf(@Unmodifiable List<Vertex> vertices, int color) {
		Set<Long> pixels = new HashSet<>();
		for (int i = 0; i < vertices.size(); i += 4) {
			List<Vertex> quad = vertices.subList(i, i + 4);
			if (quad.getFirst().argb() != color) continue;
			int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
			for (Vertex vertex : quad) {
				minX = Math.min(minX, (int) Math.round(vertex.x()));
				minY = Math.min(minY, (int) Math.round(vertex.y()));
				maxX = Math.max(maxX, (int) Math.round(vertex.x()));
				maxY = Math.max(maxY, (int) Math.round(vertex.y()));
			}
			for (int x = minX; x < maxX; x++) {
				for (int y = minY; y < maxY; y++) {
					assertTrue(pixels.add(pixel(x, y)), "a pixel run is submitted exactly once per layer");
				}
			}
		}
		return Set.copyOf(pixels);
	}

	private static boolean hasCoreNeighbour(@Unmodifiable Set<Long> core, long edgePixel) {
		int x = (int) (edgePixel >> 32);
		int y = (int) edgePixel;
		for (int offsetY = -1; offsetY <= 1; offsetY++) {
			for (int offsetX = -1; offsetX <= 1; offsetX++) {
				if (offsetX == 0 && offsetY == 0) continue;
				if (core.contains(pixel(x + offsetX, y + offsetY))) return true;
			}
		}
		return false;
	}

	private static void assertEndpoint(GuideLine line, double x1, double y1, double x2, double y2) {
		assertEquals(x1, line.x1(), EPSILON);
		assertEquals(y1, line.y1(), EPSILON);
		assertEquals(x2, line.x2(), EPSILON);
		assertEquals(y2, line.y2(), EPSILON);
	}

	private static long pixel(int x, int y) {
		return ((long) x << 32) | (y & 0xFFFFFFFFL);
	}

	@FunctionalInterface
	@NotNullByDefault
	private interface StrokePaint {
		void paint(WheelQuadBatch batch);
	}
}
