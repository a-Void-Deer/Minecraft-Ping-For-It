package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.client.spatial.SpatialController.ChoiceView;
import nx.pingwheel.common.client.spatial.SpatialController.MenuView;
import nx.pingwheel.common.client.spatial.SpatialController.Point;
import nx.pingwheel.common.client.spatial.SpatialController.Snapshot;
import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.client.spatial.SpatialMenu;
import nx.pingwheel.common.render.RecordingWheelGraphics.Batch;
import nx.pingwheel.common.render.RecordingWheelGraphics.MarkerFont;
import nx.pingwheel.common.render.RecordingWheelGraphics.Vertex;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuideLine;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuidePaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Session;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Style;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.render.SpatialOverlayTransitions.State;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks native GUI submissions, not GPU rasterization or perceived contrast. */
@NotNullByDefault
class SpatialOverlayRendererHighContrastTest {

	private static final int WHITE = 0xFFFFFF;
	private static final int DARK = 0x101010;
	private static final int DEADZONE_RADIUS = 12;
	/** The held entry stroke of these fixtures; its guide ring is separate from the deadzone circle. */
	private static final int ENTRY_STROKE = 70;
	private static final GuideLine NORTH = new GuideLine(0, -DEADZONE_RADIUS, 0, -30);
	private static final Viewport VIEW = new Viewport(640, 480, -200, 0);

	@NotNullByDefault
	private record Pixel(int x, int y) {}

	@NotNullByDefault
	private record Grid(float x, float y, float dx, float dy, float z) {}

	@BeforeAll
	static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test
	void transformedGuideUsesOneSquareRimAndOneAlphaPerPixelAtTheClosureAndDividerJunctions()
		throws ReflectiveOperationException {
		var guide = new GuidePaint(List.of(NORTH, new GuideLine(12, 0, 25, 0)), DEADZONE_RADIUS);
		var grid = new Grid(15, 15.5f, 1, 1.5f, 7);
		var off = transformedGuide(guide, false, 100, 100, 100);
		var on = transformedGuide(guide, true, 0, 0, 0);
		assertEquals(1, off.size());
		assertEquals(1, on.size(), "the circle, all dividers and both colors stay in one GUI run");
		var legacy = guidePixels(off, color -> color == 0x55A0A0A0, grid, false);
		var contrast = guidePixels(on, color -> true, grid, true);
		assertEquals(squareRim(legacy, 0x80), contrast, "retain the old stroke centerline without double blending");
		assertEquals(0x80FFFFFF, contrast.get(new Pixel(0, -12)), "closed north seam and divider start");
		assertEquals(0x80FFFFFF, contrast.get(new Pixel(12, 0)), "east divider joins the circle");
		assertEquals(0x80101010, contrast.get(new Pixel(1, -30)), "one square rim pixel beyond a divider tip");
		assertEquals(0x80FFFFFF, contrast.get(new Pixel(0, 12)), "the circle closes around the actual radius");
		assertFalse(contrast.containsKey(new Pixel(0, 0)), "the deadzone is outlined, not filled");
		assertEquals(on, transformedGuide(guide, true, 150, 150, 150),
			"wheel, target and trail opacity affect neither guide tone nor its transition byte");
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void nestedFrameChangesOnlyActualCentreGuidesWithoutChangingBatchBoundaries(boolean following)
		throws ReflectiveOperationException {
		var off = nestedFrame(false, following);
		var on = nestedFrame(true, following);
		// At half appearance: .35 -> .175 for ancestors, .8 -> .4 for the child.
		// The links and pointer share the base color at their own .5 fade, so their byte stays distinct.
		IntPredicate legacyGuide = color -> color == 0x1EA0A0A0 || color == 0x44A0A0A0;
		IntPredicate contrastGuide = color -> color == 0x2DFFFFFF || color == 0x2D101010
			|| color == 0x66FFFFFF || color == 0x66101010;
		assertEquals(withoutGuideVertices(off, legacyGuide), withoutGuideVertices(on, contrastGuide),
			"underlays, links, trail, titles, progress, connector, pointer and all GUI run boundaries are unchanged");
		var grid = new Grid(0, 0, 1, 1, 0);
		var ancestor = guidePixels(on, color -> contrastGuide.test(color) && color >>> 24 == 0x2D, grid, true);
		var child = guidePixels(on, color -> contrastGuide.test(color) && color >>> 24 == 0x66, grid, true);
		assertEquals(squareRim(guidePixels(off, color -> color == 0x1EA0A0A0, grid, false), 0x2D), ancestor);
		assertEquals(squareRim(guidePixels(off, color -> color == 0x44A0A0A0, grid, false), 0x66), child);
		assertCardinalCircle(ancestor, 120, 240, DEADZONE_RADIUS, 0x2DFFFFFF);
		assertCardinalCircle(ancestor, 226, 346, DEADZONE_RADIUS, 0x2DFFFFFF);
		assertCardinalCircle(child, 320, 240, DEADZONE_RADIUS, 0x66FFFFFF);
		assertFalse(ancestor.containsKey(new Pixel(155, 240)), "the root breadcrumb alone creates no divider");
		assertFalse(ancestor.containsKey(new Pixel(226, 264)), "the old branch/Back north divider is not drawn");
		assertFalse(ancestor.containsKey(new Pixel(261, 346)), "hidden parent sector adds no east divider");
		assertFalse(ancestor.containsKey(new Pixel(191, 346)), "hidden parent sector adds no west divider");
		for (Pixel tip : List.of(new Pixel(320, 158), new Pixel(402, 240), new Pixel(320, 322), new Pixel(238, 240))) {
			assertEquals(0x66FFFFFF, child.get(tip), "the child draws each actual shared edge to its outer radius");
		}
		assertFalse(child.containsKey(new Pixel(345, 215)), "a sector's center bearing is not a divider");

		// Positive controls: each frame includes underlay and title submissions, as
		// well as the trail, a menu link and feedback for the actual painted focus.
		assertTrue(on.getFirst().vertices().stream().anyMatch(v -> v.argb() == WHITE), "transparent outer underlay edge");
		assertTrue(on.stream().anyMatch(batch -> batch.type() == RecordingWheelGraphics.foreignType()), "title glyphs");
		assertTrue(on.stream().flatMap(batch -> batch.vertices().stream())
			.anyMatch(v -> v.argb() == 0x55A0A0A0 && v.x() == 130 && v.y() == 250),
			"menu link keeps the shared base color and its own fade under high contrast");
		assertTrue(on.stream().flatMap(batch -> batch.vertices().stream()).anyMatch(v -> v.argb() == 0x18FFFFFF), "trail");
		if (following) {
			int connector = 0x55A0A0A0;
			var baselineConnector = guidePixels(off, color -> color == connector, grid, false);
			var contrastConnector = guidePixels(on, color -> color == connector, grid, false);
			// This part of the NE ray is between the deadzone and the follower
			// title. The links are west/south of the origin and the dividers run on the axes.
			for (int d = 20; d <= 25; d++) {
				var pixel = new Pixel(320 + d, 240 - d);
				assertEquals(connector, baselineConnector.get(pixel), "uncovered baseline connector at " + pixel);
				assertEquals(baselineConnector.get(pixel), contrastConnector.get(pixel),
					"high contrast keeps the connector color at " + pixel);
			}
			assertFalse(containsQuad(off, 394, 164, 3, 3, 0x80FFFFFF), "painted follower hides the baseline crosshair");
			assertFalse(containsQuad(on, 394, 164, 3, 3, 0x80FFFFFF), "contrast does not restore the crosshair");
		} else {
			assertTrue(containsQuad(on, 255, 300, 11, 1, 0x80FFFFFF), "Back keeps the horizontal crosshair arm");
			assertTrue(containsQuad(on, 260, 295, 1, 11, 0x80FFFFFF), "Back keeps the vertical crosshair arm");
			assertTrue(containsQuad(on, 259, 299, 3, 3, 0x80FFFFFF), "Back keeps the crosshair center");
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void nestedDwellAndBackRestoreActiveRadialChromeWithoutLeakingAncestorChrome(boolean highContrast)
		throws ReflectiveOperationException {
		var grandchild = SpatialMenu.of("grandchild",
			SpatialMenu.Choice.leaf("leaf", "A", "action"),
			SpatialMenu.Choice.disabled("disabled", "D"), SpatialMenu.Choice.reserved("reserved", "R"));
		// With Back centered west, the first of four equal slots is centered north;
		// its northwest edge really is shared with the parent's Back sector.
		var parent = SpatialMenu.of("parent", SpatialMenu.Choice.branch("open-grandchild", "Child", grandchild),
			SpatialMenu.Choice.leaf("east", "E", "east"), SpatialMenu.Choice.leaf("south", "S", "south"));
		var root = SpatialMenu.of("root", SpatialMenu.Choice.branch("open-parent", "Parent", parent).withSector(90, 180),
			SpatialMenu.Choice.leaf("west", "W", "west").withSector(270, 180));
		var controller = new SpatialController(root, new SpatialController.Tuning(DEADZONE_RADIUS, ENTRY_STROKE, 180, true, 800));
		var session = new Session();
		var style = Style.fromLegacyFontSizes(100, 100, 100, 100, 88, 1, false, false, 24, 100, .7, .7, highContrast);
		var cache = new GuideStrokeRaster.Cache();
		controller.start(0);
		var rootFrame = settledFrame(session, controller, style, cache, 0);
		int activeCore = highContrast ? 0xCCFFFFFF : 0x88A0A0A0;
		var rootGuides = pixelsOf(rootFrame, activeCore);
		assertCardinalCircle(rootGuides, 320, 240, DEADZONE_RADIUS, activeCore);
		assertTrue(rootGuides.containsKey(new Pixel(320, 140)), "active root paints the north shared edge");
		assertTrue(rootGuides.containsKey(new Pixel(320, 340)), "active root paints the south shared edge");

		controller.movePhysical(150, 0, 210);
		controller.tick(400);
		assertEquals("parent", controller.snapshot().menus().getLast().menuId(), "east dwell enters the parent");
		var parentFrame = settledFrame(session, controller, style, cache, 400);
		assertActiveSubmenu(parentFrame, activeCore, 250, 240);
		double rest = backCoverageAt(parentFrame, 250, 240);
		assertEquals(.40, rest, 1.0e-4, "resting Back shows the two short ends");

		controller.movePhysical(0, -150, 610);
		controller.tick(800);
		assertEquals("grandchild", controller.snapshot().menus().getLast().menuId(), "north dwell enters the grandchild");
		settledFrame(session, controller, style, cache, 800);
		// Clear the stroke and keep the crosshair beyond the title's progress band.
		controller.movePhysical(0, ENTRY_STROKE + 40, 1010);
		controller.tick(1410);
		assertEquals("grandchild:back", controller.snapshot().focusId());
		SpatialController.@Nullable DwellWindow dwell = controller.snapshot().dwellWindow();
		assertEquals(new SpatialController.DwellWindow("grandchild:back", 1010, 800), dwell);
		var deepFrame = settledFrame(session, controller, style, cache, 1410);
		assertActiveSubmenu(deepFrame, activeCore, 320, 310);
		assertTrue(backCoverageAt(deepFrame, 320, 310) > rest, "the active, full-stroke Back title paints growth");

		controller.tick(1810);
		assertEquals("parent", controller.snapshot().menus().getLast().menuId(), "the active Back returns one level");
		var returnedFrame = settledFrame(session, controller, style, cache, 1810);
		assertActiveSubmenu(returnedFrame, activeCore, 250, 240);
		assertEquals(rest, backCoverageAt(returnedFrame, 250, 240), 1.0e-4,
			"the departed Back timer does not restart on the returned parent");
		// Return alignment alone cannot clear a held-Back block. Physically move
		// inside the deadzone before the next independent Back focus.
		controller.movePhysical(0, -6, 2015);
		controller.movePhysical(-ENTRY_STROKE - 40, 6, 2020);
		controller.tick(2420);
		assertEquals("parent:back", controller.snapshot().focusId());
		assertTrue(backCoverageAt(settledFrame(session, controller, style, cache, 2420), 250, 240) > rest,
			"fresh physical re-entry starts the returned parent's own timer");

		// The deep frame is viewed after exits settle. The two earlier origins lie
		// at (170,390) and (320,390) after the rigid pan, not at GUI center.
		int ancestorCore = highContrast ? 0x59FFFFFF : 0x3BA0A0A0;
		IntPredicate ancestorInk = color -> color == ancestorCore || highContrast && color == 0x59101010;
		var ancestors = guidePixels(deepFrame, ancestorInk, new Grid(0, 0, 1, 1, 0), false);
		assertCardinalCircle(ancestors, 170, 390, DEADZONE_RADIUS, ancestorCore);
		assertCardinalCircle(ancestors, 320, 390, DEADZONE_RADIUS, ancestorCore);
		// Only the active menu marks the held entry stroke. An inactive ancestor
		// keeps its deadzone circle alone, so no second ring is expected chrome.
		assertFalse(ancestors.containsKey(new Pixel(170, 390 - ENTRY_STROKE)),
			"an inactive ancestor no longer draws its entry-stroke circle");
		assertFalse(ancestors.containsKey(new Pixel(320, 390 - ENTRY_STROKE)),
			"an inactive ancestor no longer draws its entry-stroke circle");
		// Menu links keep their own fade on the shared base color in either mode.
		var links = pixelsOf(deepFrame, 0xAAA0A0A0);
		assertTrue(links.containsKey(new Pixel(245, 390)), "the link from root to parent still paints");
		assertTrue(links.containsKey(new Pixel(320, 315)), "the link from parent to grandchild still paints");
		assertTrue(hasTitleNear(deepFrame, 170, 390), "the root path title remains at its own origin");
		assertTrue(hasTitleNear(deepFrame, 320, 390), "the parent path title remains at its own origin");
		assertAll("settled ancestor chrome",
			() -> assertFalse(ancestors.containsKey(new Pixel(290, 360)), "the old branch/Back shared edge left a northwest streak"),
			() -> {
				@Unmodifiable List<Pixel> outside = ancestors.keySet().stream()
					.filter(pixel -> !nearAncestorDeadzoneRing(pixel, 170, 390)
						&& !nearAncestorDeadzoneRing(pixel, 320, 390)).limit(8).toList();
				assertTrue(outside.isEmpty(),
					() -> "ancestor guide submissions outside their deadzone circles: " + outside);
			},
			() -> assertFalse(hasTitleNear(deepFrame, 250, 390), "the old parent Back still submitted a title"),
			() -> assertFalse(hasUnderlayAt(deepFrame, 320, 390), "the old parent Back still submitted a sector underlay"));
	}

	private static @Unmodifiable List<Batch> settledFrame(Session session, SpatialController controller, Style style,
		GuideStrokeRaster.Cache cache, long nowMillis) throws ReflectiveOperationException {
		var snapshot = controller.snapshot();
		long now = nowMillis * 1_000_000L;
		var initial = session.prepareViewport(snapshot, 640, 480, style, now);
		var discarded = new RecordingWheelGraphics();
		session.drawFrame(snapshot, null, choice -> Component.literal(choice.back() ? "Back" : choice.label()), null,
			style, now, initial, 640, 480, SpatialOverlayRenderer.nativePainter(discarded, new MarkerFont(), cache));
		long settled = now + 200_000_000L;
		var viewport = session.prepareViewport(snapshot, 640, 480, style, settled);
		controller.constrainPointer(viewport, nowMillis + 200);
		var graphics = new RecordingWheelGraphics();
		session.drawFrame(controller.snapshot(), null, choice -> Component.literal(choice.back() ? "Back" : choice.label()), null,
			style, settled, viewport, 640, 480, SpatialOverlayRenderer.nativePainter(graphics, new MarkerFont(), cache));
		return graphics.batches();
	}

	private static void assertActiveSubmenu(@Unmodifiable List<Batch> frame, int core, int backX, int backY) {
		var guides = pixelsOf(frame, core);
		assertCardinalCircle(guides, 320, 240, DEADZONE_RADIUS, core);
		// At rest the 70px stroke floors the viewport orbit; the shared edges end
		// at the sector's 82px radius (58px rounded on each axis of a diagonal).
		for (Pixel tip : List.of(new Pixel(262, 182), new Pixel(378, 182), new Pixel(378, 298), new Pixel(262, 298))) {
			assertTrue(guides.containsKey(tip), "missing active shared edge tip: " + tip);
		}
		assertTrue(hasUnderlayAt(frame, 320, 240), "the active menu still has its radial underlays");
		assertTrue(hasTitleNear(frame, backX, backY), "the active Back title is submitted in its own sector");
	}

	private static Map<Pixel, Integer> pixelsOf(@Unmodifiable List<Batch> frame, int argb) {
		return guidePixels(frame, color -> color == argb, new Grid(0, 0, 1, 1, 0), false);
	}

	private static boolean nearAncestorDeadzoneRing(Pixel pixel, int x, int y) {
		// Allow raster rounding on both axes and the one-pixel square rim.
		return Math.abs(Math.hypot(pixel.x() - x, pixel.y() - y) - DEADZONE_RADIUS) <= 3;
	}

	private static boolean hasTitleNear(@Unmodifiable List<Batch> frame, int x, int y) {
		return frame.stream().filter(batch -> batch.type() == RecordingWheelGraphics.foreignType())
			.flatMap(batch -> batch.vertices().stream()).anyMatch(v -> nearTitle(v, x, y));
	}

	private static boolean hasUnderlayAt(@Unmodifiable List<Batch> frame, int x, int y) {
		// The underlay pass precedes foreground submissions. Nonzero center
		// vertices distinguish an actual sector mesh from an empty/transparent draw.
		return frame.getFirst().vertices().stream().anyMatch(v -> v.x() == x && v.y() == y
			&& (v.argb() & WHITE) == WHITE && v.argb() >>> 24 > 0);
	}

	private static double backCoverageAt(@Unmodifiable List<Batch> frame, int backX, int backY) {
		// Measure the actual dark Back face and look directly inside its bottom
		// border. Guide cores outside that band cannot pass for timer ink.
		var quads = new ArrayList<QuadBounds>();
		for (Batch batch : frame) {
			if (batch.type() != RenderType.gui()) continue;
			@Unmodifiable List<Vertex> vertices = batch.vertices();
			for (int i = 0; i + 3 < vertices.size(); i += 4) {
				@Unmodifiable List<Vertex> quad = vertices.subList(i, i + 4);
				int color = quad.getFirst().argb();
				if (color >>> 24 == 0 || quad.stream().anyMatch(v -> v.argb() != color)) continue;
				quads.add(new QuadBounds(quad.stream().mapToDouble(Vertex::x).min().orElseThrow(),
					quad.stream().mapToDouble(Vertex::y).min().orElseThrow(), quad.stream().mapToDouble(Vertex::x).max().orElseThrow(),
					quad.stream().mapToDouble(Vertex::y).max().orElseThrow(), color));
			}
		}
		// The legacy option font and resting node scale can make "Back" less
		// than 20 GUI pixels wide. Identify its face by its painted center, not
		// by an assumed minimum title width.
		var face = quads.stream().filter(q -> ((q.argb() & WHITE) == (SpatialOverlayRenderer.NODE_BACKGROUND & WHITE)
			|| (q.argb() & WHITE) == (SpatialOverlayRenderer.NODE_SELECTED_BACKGROUND & WHITE))
			&& backX > q.left() && backX < q.right() && backY > q.top() && backY < q.bottom()).findFirst()
			.orElseThrow(() -> new AssertionError("no Back title face at " + backX + "," + backY));
		double unit = quads.stream().filter(q -> q.left() == face.left() && q.right() == face.right()
			&& q.bottom() == face.bottom() && q.top() > face.top()).mapToDouble(q -> q.bottom() - q.top()).min().orElseThrow();
		double width = quads.stream().filter(q -> (q.argb() & WHITE) != 0 && q.left() >= face.left() - 1.0e-4
			&& q.right() <= face.right() + 1.0e-4 && Math.abs(q.top() - face.bottom() + 2 * unit) < 1.0e-4
			&& Math.abs(q.bottom() - face.bottom() + unit) < 1.0e-4).mapToDouble(QuadBounds::width).sum();
		return width / face.width();
	}

	private record QuadBounds(double left, double top, double right, double bottom, int argb) {
		double width() { return right - left; }
	}

	private static boolean nearTitle(Vertex v, int x, int y) {
		return Math.abs(v.x() - x) <= 25 && Math.abs(v.y() - y) <= 12;
	}

	@Test
	void cacheReusesEqualGeometryAndSeparatesRadiusOrDividerChanges() {
		var cache = new GuideStrokeRaster.Cache();
		var guide = new GuidePaint(List.of(NORTH), DEADZONE_RADIUS);
		var original = cache.runs(guide);
		assertSame(original, cache.runs(new GuidePaint(List.of(new GuideLine(0, -12, 0, -30)), DEADZONE_RADIUS)));
		assertNotEquals(original, cache.runs(new GuidePaint(List.of(NORTH), 20)));
		assertNotEquals(original, cache.runs(new GuidePaint(List.of(new GuideLine(0, -12, 0, -40)), DEADZONE_RADIUS)));
		for (int radius = 16; radius <= 60; radius++) cache.runs(new GuidePaint(List.of(), (double) radius));
		var rebuilt = cache.runs(guide);
		assertNotSame(original, rebuilt, "a succession of other radii evicts the old geometry");
		assertEquals(original, rebuilt, "eviction cannot change the paint");
	}

	private static @Unmodifiable List<Batch> transformedGuide(GuidePaint guide, boolean highContrast,
		int wheelOpacity, int targetOpacity, int trailOpacity) throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.pose().translate(10, 20, 7);
		graphics.pose().scale(2, 3, 4);
		var caller = new Matrix4f(graphics.pose().last().pose());
		var painter = SpatialOverlayRenderer.nativePainter(graphics, new MarkerFont(), new GuideStrokeRaster.Cache());
		painter.flush();
		var state = new State<VisualKey, Paint>(new VisualKey("guide", "fixture", ""), 2.5, -1.5, .5, .5, true, guide, 0);
		painter.paint(state, null, style(highContrast, wheelOpacity, targetOpacity, trailOpacity));
		painter.finish();
		assertEquals(caller, graphics.pose().last().pose());
		assertTrue(graphics.pose().clear(), "restore the caller's stack");
		return graphics.batches();
	}

	private static @Unmodifiable List<Batch> nestedFrame(boolean highContrast, boolean following) throws ReflectiveOperationException {
		var session = new Session();
		var style = style(highContrast, 30, 150, 40);
		var graphics = new RecordingWheelGraphics();
		var cache = new GuideStrokeRaster.Cache();
		// Let the crosshair own one trail sample before the selected follower can take over.
		frame(session, snapshot(following, false), style, 0, new RecordingWheelGraphics(), cache);
		var aboveStroke = snapshot(following, true);
		// Crossing retargets the same title into its follower role; run that
		// frame before sampling so the finite takeover is in progress, without
		// changing the guides' half-fade byte.
		if (following) frame(session, aboveStroke, style, 1, new RecordingWheelGraphics(), cache);
		frame(session, aboveStroke, style, 80_000_001L, graphics, cache);
		return graphics.batches();
	}

	private static void frame(Session session, Snapshot snapshot, Style style, long time, RecordingWheelGraphics graphics,
		GuideStrokeRaster.Cache cache) {
		session.drawFrame(snapshot, null, choice -> Component.literal(choice.label()), null, style, time, VIEW, 640, 480,
			SpatialOverlayRenderer.nativePainter(graphics, new MarkerFont(), cache));
	}

	private static Snapshot snapshot(boolean following, boolean strokeReached) {
		var root = new Point(0, 0);
		// Keep the ancestors' high-contrast rims disjoint so duplicate pixels
		// identify overdraw within one guide.
		var parent = new Point(106, 106);
		var child = new Point(200, 0);
		String focus = following ? "leaf" : "child-back";
		// Diagonal motion keeps the follower ray away from divider axes. The first
		// sample is outside the deadzone but below the 70px stroke in either focus.
		int offset = strokeReached ? (following ? 75 : -60) : (following ? 10 : -10);
		Point pointer = new Point(200 + offset, -offset);
		return new Snapshot(true, pointer, List.of(pointer), focus, List.of(
			new MenuView("root", root, root, null, List.of(branch("parent", 90, 90), branch("other", 180, 270))),
			new MenuView("parent", parent, root, null,
				List.of(branch("child", 0, 90), branch("hidden", 90, 180), back("parent-back", 270)), "parent"),
			new MenuView("child", child, parent, focus, List.of(
				new ChoiceView("leaf", "A", "leaf", false, false, false, false, false, 0, 90, null),
				new ChoiceView("reserved", "R", null, false, false, true, false, false, 90, 90, null),
				back("child-back", 180),
				new ChoiceView("disabled", "D", null, false, true, false, false, false, 270, 90, null)), "child")),
			DEADZONE_RADIUS, ENTRY_STROKE, strokeReached, -1, 0, 0, 0);
	}

	private static ChoiceView branch(String id, int start, int span) {
		return new ChoiceView(id, "B", null, false, false, false, true, false, start, span, null);
	}

	private static ChoiceView back(String id, int start) {
		return new ChoiceView(id, "Back", null, true, false, false, false, false, start, 90, null);
	}

	private static Style style(boolean highContrast, int wheel, int target, int trail) {
		return Style.fromLegacyFontSizes(wheel, target, 100, 100, 55, 1, true, false, 24, trail, .7, .7, highContrast);
	}

	private static void assertCardinalCircle(Map<Pixel, Integer> pixels, int x, int y, int radius, int core) {
		for (Pixel p : List.of(new Pixel(x, y - radius), new Pixel(x + radius, y), new Pixel(x, y + radius),
			new Pixel(x - radius, y))) {
			assertEquals(core, pixels.get(p), "the core stays at the frozen radius");
		}
		assertFalse(pixels.containsKey(new Pixel(x, y)), "the circle does not fill the menu origin");
	}

	private static @Unmodifiable List<Batch> withoutGuideVertices(@Unmodifiable List<Batch> batches, IntPredicate isGuide) {
		return batches.stream().map(batch -> new Batch(batch.type(),
			batch.vertices().stream().filter(v -> !isGuide.test(v.argb())).toList(), batch.clip())).toList();
	}

	private static boolean containsQuad(@Unmodifiable List<Batch> batches, int x, int y, int width, int height, int color) {
		@Unmodifiable List<Vertex> quad = RecordingWheelGraphics.quad(x, y, width, height, 0, color);
		return batches.stream().anyMatch(batch -> Collections.indexOfSubList(batch.vertices(), quad) >= 0);
	}

	private static Map<Pixel, Integer> guidePixels(@Unmodifiable List<Batch> batches, IntPredicate includes,
		Grid grid, boolean unique) {
		var pixels = new HashMap<Pixel, Integer>();
		for (Batch batch : batches) {
			if (batch.type() == RecordingWheelGraphics.foreignType()) continue;
			@Unmodifiable List<Vertex> rects = batch.vertices();
			assertEquals(0, rects.size() % 4);
			for (int i = 0; i < rects.size(); i += 4) {
				Vertex bottomRight = rects.get(i);
				if (!includes.test(bottomRight.argb())) continue;
				Vertex topLeft = rects.get(i + 2);
				int left = local(topLeft.x(), grid.x(), grid.dx()), top = local(topLeft.y(), grid.y(), grid.dy());
				int right = local(bottomRight.x(), grid.x(), grid.dx()), bottom = local(bottomRight.y(), grid.y(), grid.dy());
				assertEquals(top + 1, bottom, "one pixel high, even when a run shares a draw rectangle");
				assertTrue(right > left);
				RecordingWheelGraphics.assertQuad(rects, i / 4, RecordingWheelGraphics.quad(
					topLeft.x(), topLeft.y(), (right - left) * grid.dx(), grid.dy(), grid.z(), bottomRight.argb()));
				for (int x = left; x < right; x++) {
					var pixel = new Pixel(x, top);
					if (unique) assertNull(pixels.put(pixel, bottomRight.argb()), () -> "painted twice: " + pixel);
					else pixels.put(pixel, bottomRight.argb());
				}
			}
		}
		return pixels;
	}

	private static int local(float position, float origin, float scale) {
		int local = Math.round((position - origin) / scale);
		assertEquals(position, origin + local * scale, "preserve the caller's transformed pixel grid");
		return local;
	}

	/** Independent small-fixture oracle: expand the baseline centerline into square neighborhoods, then prefer core. */
	private static Map<Pixel, Integer> squareRim(Map<Pixel, Integer> old, int alpha) {
		var expected = new HashMap<Pixel, Integer>();
		for (Pixel p : old.keySet()) {
			for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
				expected.put(new Pixel(p.x() + dx, p.y() + dy), alpha << 24 | DARK);
			}
		}
		for (Pixel p : old.keySet()) expected.put(p, alpha << 24 | WHITE);
		return expected;
	}
}
