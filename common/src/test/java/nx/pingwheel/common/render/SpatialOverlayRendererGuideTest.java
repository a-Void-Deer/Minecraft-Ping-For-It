package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.client.spatial.SpatialMenu;
import nx.pingwheel.common.config.SpatialSelectorSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless oracles for the radial centre guides: one divider per true shared
 * sector boundary, the closed deadzone circle, the active menu's entry-stroke
 * circle, their transition-chrome alpha, paint order and controller-driven
 * placement under the rigid view translation.
 * Every endpoint is checked against geometry computed independently in the
 * test. No GuiGraphics, GPU submission or manual rendering evidence is claimed.
 */
class SpatialOverlayRendererGuideTest {

	private static final double EPSILON = 1.0e-9;
	private static final double CENTER_X = 200.0;
	private static final double CENTER_Y = 150.0;
	private static final double ROOT_DISTANCE = 88.0;

	@Test
	void unequalRootSectorsProduceOneBoundaryPerTrueSharedEdge() {
		List<SpatialController.ChoiceView> root = fixedRootChoices();
		double inner = 12.0;
		double outer = 100.0;
		List<SpatialOverlayRenderer.GuideLine> boundaries =
			SpatialOverlayRenderer.menuBoundaries(root, inner, outer);

		assertEquals(8, boundaries.size(), "one line per adjacent pair, including the wrap pair");
		for (int i = 0; i < root.size(); i++) {
			assertIndependentEndpoints(boundaries.get(i), root.get(i).startDegrees(), inner, outer);
		}
		for (int a = 0; a < boundaries.size(); a++) {
			for (int b = a + 1; b < boundaries.size(); b++) {
				assertFalse(overlaps(boundaries.get(a), boundaries.get(b)),
					"each shared bearing is emitted exactly once");
			}
		}
	}

	@Test
	void equalSectorMenusIncludingBackDrawBothWrapBoundariesOnce() {
		List<SpatialController.ChoiceView> menu = List.of(
			choice("a", 0.0, 90.0),
			choice("back", 90.0, 90.0, true),
			choice("c", 180.0, 90.0),
			choice("d", 270.0, 90.0));
		List<SpatialOverlayRenderer.GuideLine> boundaries =
			SpatialOverlayRenderer.menuBoundaries(menu, 18.0, 67.0);

		assertEquals(4, boundaries.size());
		double[] bearings = {0.0, 90.0, 180.0, 270.0};
		for (int i = 0; i < bearings.length; i++) {
			assertIndependentEndpoints(boundaries.get(i), bearings[i], 18.0, 67.0);
		}
	}

	@Test
	void wrappedSharedBoundariesCompareNormalizedBearings() {
		// Left ends exactly at 60 (past 0), right ends exactly at 300 (past 0).
		List<SpatialController.ChoiceView> menu = List.of(
			choice("left", 300.0, 120.0),
			choice("right", 60.0, 240.0));
		List<SpatialOverlayRenderer.GuideLine> boundaries =
			SpatialOverlayRenderer.menuBoundaries(menu, 18.0, 67.0);

		assertEquals(2, boundaries.size());
		assertIndependentEndpoints(boundaries.get(0), 300.0, 18.0, 67.0);
		assertIndependentEndpoints(boundaries.get(1), 60.0, 18.0, 67.0);
	}

	@Test
	void singleFullDiscAndGappedNeighboursNeverGainPhantomDividers() {
		assertTrue(SpatialOverlayRenderer.menuBoundaries(
			List.of(choice("only", 0.0, 360.0)), 18.0, 100.0).isEmpty(),
			"a single full disc has no adjacent pair");
		assertTrue(SpatialOverlayRenderer.menuBoundaries(
			List.of(choice("a", 0.0, 90.0), choice("b", 120.0, 60.0)), 18.0, 100.0).isEmpty(),
			"a gap between neighbours is not a shared boundary");
	}

	@Test
	void deadzoneCircleIsAClosedClockwisePolylineAtTheExactRadius() {
		double radius = 32.0;
		List<SpatialOverlayRenderer.GuideLine> circle = SpatialOverlayRenderer.circleSegments(radius);

		assertEquals(SpatialOverlayRenderer.GUIDE_CIRCLE_SAMPLES, circle.size());
		SpatialOverlayRenderer.GuideLine first = circle.getFirst();
		assertEquals(0.0, first.x1(), EPSILON, "the circle starts straight up");
		assertEquals(-radius, first.y1(), EPSILON);
		assertTrue(first.x2() > 0.0, "the polyline walks clockwise");
		double step = Math.PI * 2.0 / SpatialOverlayRenderer.GUIDE_CIRCLE_SAMPLES;
		assertEquals(Math.sin(step) * radius, first.x2(), EPSILON);
		assertEquals(-Math.cos(step) * radius, first.y2(), EPSILON);
		SpatialOverlayRenderer.GuideLine last = circle.getLast();
		assertEquals(first.x1(), last.x2(), EPSILON, "the polyline closes exactly on its first vertex");
		assertEquals(first.y1(), last.y2(), EPSILON);
		for (int i = 0; i + 1 < circle.size(); i++) {
			assertEquals(circle.get(i).x2(), circle.get(i + 1).x1(), EPSILON);
			assertEquals(circle.get(i).y2(), circle.get(i + 1).y1(), EPSILON);
		}
		for (SpatialOverlayRenderer.GuideLine segment : circle) {
			assertEquals(radius * radius, segment.x1() * segment.x1() + segment.y1() * segment.y1(), 1.0e-6);
			assertEquals(radius * radius, segment.x2() * segment.x2() + segment.y2() * segment.y2(), 1.0e-6);
		}
		assertTrue(SpatialOverlayRenderer.circleSegments(0.0).isEmpty());
		assertTrue(SpatialOverlayRenderer.circleSegments(Double.NaN).isEmpty());
	}

	@Test
	void nondefaultDeadzoneRadiiReachTheGuideGeometryThroughTheControllerReadModel() {
		for (double deadzone : new double[] {12.0, 22.0, 32.0}) {
			SpatialController controller = controller(deadzone);
			SpatialController.Snapshot snapshot = controller.snapshot();
			assertEquals(deadzone, snapshot.deadzone(), EPSILON,
				"the read model exposes the controller's own frozen tuning");

			var root = guide(targets(snapshot), "root");
			assertNotNull(root, "the active radial menu paints its centre guides");
			SpatialOverlayRenderer.GuidePaint paint = (SpatialOverlayRenderer.GuidePaint) root.data();
			double outer = SpatialOverlayRenderer.sectorRadius(
				SpatialOverlayRenderer.nodeRadius(0, SpatialOverlayRenderer.orbitFor(240.0), ROOT_DISTANCE, 1.0, false));
			assertEquals(8, paint.boundaries().size());
			for (int i = 0; i < 8; i++) {
				double start = snapshot.menus().getFirst().choices().get(i).startDegrees();
				assertIndependentEndpoints(paint.boundaries().get(i), start, deadzone, outer);
			}
			assertEquals(SpatialOverlayRenderer.GUIDE_CIRCLE_SAMPLES, paint.circle().size());
			for (SpatialOverlayRenderer.GuideLine segment : paint.circle()) {
				assertEquals(deadzone * deadzone,
					segment.x1() * segment.x1() + segment.y1() * segment.y1(), 1.0e-6);
			}
			assertClosedRing(paint.strokeCircle(), snapshot.entryStroke());
		}
	}

	@Test
	void ancestorGuidesDimWithTheirMenuAndChildGuidesSitOnTheChildOrigin() {
		SpatialMenu child = SpatialMenu.of("child",
			SpatialMenu.Choice.leaf("a", "a", "a"),
			SpatialMenu.Choice.leaf("b", "b", "b"),
			SpatialMenu.Choice.leaf("c", "c", "c"));
		SpatialMenu rootMenu = SpatialMenu.of("root",
			SpatialMenu.Choice.branch("content", "Content", child).withSector(90.0, 55.0));
		SpatialController controller = new SpatialController(rootMenu,
			new SpatialController.Tuning(22.0, 50.0, 180L, false, 500L));
		controller.start(0L);
		controller.movePhysical(120.0, 0.0, 10L);
		assertEquals("content", controller.snapshot().focusId(), "precondition: the breadcrumb entry is focused");
		controller.tick(200L);
		SpatialController.Snapshot snapshot = controller.snapshot();
		assertEquals(2, snapshot.menus().size());
		assertEquals(new SpatialController.Point(120.0, 0.0), snapshot.menus().getLast().origin());
		assertEquals("content", snapshot.menus().getLast().entryChoiceId(),
			"the child records the radial choice that opened it");

		var targets = targets(snapshot);
		var root = guide(targets, "root");
		var childGuide = guide(targets, "child");
		assertNotNull(root);
		assertNotNull(childGuide);
		assertEquals(SpatialOverlayRenderer.ANCESTOR_ALPHA, root.alpha(), EPSILON);
		assertEquals(SpatialOverlayRenderer.nodeAlpha(true, false, false), childGuide.alpha(), EPSILON);
		assertEquals(CENTER_X, root.x(), EPSILON);
		assertEquals(CENTER_Y, root.y(), EPSILON);
		assertEquals(CENTER_X + 120.0, childGuide.x(), EPSILON);
		assertEquals(CENTER_Y, childGuide.y(), EPSILON);

		// Three leaves plus the automatically appended Back: four equal sectors
		// whose every shared edge, including Back's, is drawn exactly once.
		SpatialOverlayRenderer.GuidePaint childPaint = (SpatialOverlayRenderer.GuidePaint) childGuide.data();
		assertEquals(4, childPaint.boundaries().size());
		for (int i = 0; i < 4; i++) {
			double start = snapshot.menus().getLast().choices().get(i).startDegrees();
			assertIndependentEndpoints(childPaint.boundaries().get(i), start, 22.0, 62.0);
		}
	}

	@Test
	void onlyTheActiveMenuMarksItsEntryStrokeWhileEveryAncestorKeepsItsDeadzoneCircle() {
		SpatialMenu grandchild = SpatialMenu.of("grandchild",
			SpatialMenu.Choice.leaf("a", "A", "a"),
			SpatialMenu.Choice.leaf("b", "B", "b"));
		SpatialMenu child = SpatialMenu.of("child",
			SpatialMenu.Choice.branch("deeper", "Deeper", grandchild),
			SpatialMenu.Choice.leaf("other", "Other", "other"));
		SpatialMenu rootMenu = SpatialMenu.of("root",
			SpatialMenu.Choice.branch("content", "Content", child).withSector(90.0, 360.0));
		SpatialController controller = new SpatialController(rootMenu,
			new SpatialController.Tuning(22.0, 50.0, 180L, false, 500L));
		controller.start(0L);

		var activeRoot = (SpatialOverlayRenderer.GuidePaint) guide(targets(controller.snapshot()), "root").data();
		assertClosedRing(activeRoot.circle(), 22.0);
		assertClosedRing(activeRoot.strokeCircle(), 50.0);

		controller.movePhysical(120.0, 0.0, 10L);
		controller.tick(200L);
		assertEquals("child", controller.snapshot().menus().getLast().menuId(), "ordinary dwell enters the child");
		var childActive = targets(controller.snapshot());
		var rootAncestor = (SpatialOverlayRenderer.GuidePaint) guide(childActive, "root").data();
		var childGuide = (SpatialOverlayRenderer.GuidePaint) guide(childActive, "child").data();
		assertClosedRing(rootAncestor.circle(), 22.0);
		assertTrue(rootAncestor.strokeCircle().isEmpty(),
			"the parent leaves the entry-stroke boundary to the child that now owns it");
		assertClosedRing(childGuide.circle(), 22.0);
		assertClosedRing(childGuide.strokeCircle(), 50.0);

		controller.enterExternal(grandchild, 180.0, 0.0, 300L);
		assertEquals("grandchild", controller.snapshot().menus().getLast().menuId());
		var deep = targets(controller.snapshot());
		assertTrue(((SpatialOverlayRenderer.GuidePaint) guide(deep, "root").data()).strokeCircle().isEmpty());
		assertTrue(((SpatialOverlayRenderer.GuidePaint) guide(deep, "child").data()).strokeCircle().isEmpty(),
			"every ancestor hides its entry-stroke circle, not only the immediate parent");
		assertClosedRing(((SpatialOverlayRenderer.GuidePaint) guide(deep, "grandchild").data()).strokeCircle(), 50.0);

		assertTrue(controller.back(400L), "one level returns to the child");
		assertEquals("child", controller.snapshot().menus().getLast().menuId());
		var returned = targets(controller.snapshot());
		assertTrue(((SpatialOverlayRenderer.GuidePaint) guide(returned, "root").data()).strokeCircle().isEmpty(),
			"the retained ancestor still marks only its deadzone circle");
		assertClosedRing(((SpatialOverlayRenderer.GuidePaint) guide(returned, "child").data()).strokeCircle(), 50.0);
	}

	@Test
	void shortRootDistanceRisesWithTheHeldStrokeWithoutBlockingReleaseInsideThePaintedSector() {
		var preferences = new SpatialSelectorSettings();
		preferences.setStroke(32);
		preferences.setRootDistance(32);
		assertEquals(32, preferences.snapshot().rootDistance(), "the short root distance was legal before the stroke edit");
		preferences.setStroke(80);
		preferences.setDeadzone(60);
		preferences.setReduceMotion(true);
		var held = preferences.snapshot();
		assertEquals(80, held.rootDistance(), "raising the stroke also raises the held root distance");
		var controller = controller(new SpatialController.Tuning(held.deadzone(), held.stroke(), held.dwellMillis(),
			held.backGestureAwarenessDisabled(), held.effectiveBackDwellMillis(), held.trailLength(), held.gestureAwarenessEnabled()));
		var style = new SpatialOverlayRenderer.Style(100, 100, 1, 1, held.rootDistance(),
			held.submenuRadiusScale().doubleValue(), held.showTrail(), held.reduceMotion());

		controller.movePhysical(0, -60, 10);
		assertNull(controller.snapshot().focusId(), "the deadzone is inclusive on the Danger bearing");
		controller.movePhysical(0, -10, 20);
		assertEquals("danger", controller.snapshot().focusId(), "70px is in the Danger sector beyond the deadzone");
		assertFalse(controller.snapshot().radialStrokeReached(), "the leaf does not require a full entry stroke");

		var frame = recordFrame(new SpatialOverlayRenderer.Session(), controller, style, 320, 240, 20_000_000);
		assertPaintedMenu(frame, "root", 8, held.deadzone(), held.stroke(),
			held.rootDistance()); // All eight underlays end at 92, as do the divider tips.
		assertTrue(frame.stream().anyMatch(state -> state.present() && state.data() instanceof SpatialOverlayRenderer.SectorPaint sector
			&& sector.choice().id().equals("danger") && 70 < sector.radius() * state.scale()),
			"Danger's recorded underlay reaches beyond the release point");
		assertEquals(new SpatialController.Release.Committed("danger", "ping:danger"), controller.release(21),
			"releasing over the painted Danger underlay commits the focused leaf");
	}

	@ParameterizedTest
	@CsvSource({
		"320, 240, 60, 80, 1.0, 80", // Old outer radius 44 < deadzone: dividers used to disappear.
		"320, 240, 60, 80, 1.5, 80", // Old outer radius 60 == deadzone: dividers still disappeared.
		"320, 240, 60, 80, 2.0, 80", // Scaling the floor itself would produce 160, not 80.
		"320, 240, 60, 60, 1.0, 60", // The inclusive deadzone can also equal the frozen stroke.
		"640, 400, 60, 80, 2.0, 88", // The 44px viewport orbit is already sufficient after scaling.
		"400, 640, 60, 80, 2.0, 88", // Portrait uses the same short edge.
		"1000, 700, 60, 80, 1.5, 99", // The large viewport orbit is 66px before scaling.
		"1000, 700, 60, 80, 2.0, 132"
	})
	void childTitlesSectorsAndDividersShareTheScaledThenStrokeFlooredOrbit(
		int width, int height, double deadzone, double stroke, double multiplier, double expectedOrbit) {
		var child = SpatialMenu.of("child", SpatialMenu.Choice.leaf("a", "A", "a"),
			SpatialMenu.Choice.leaf("b", "B", "b"), SpatialMenu.Choice.leaf("c", "C", "c"));
		var root = SpatialMenu.of("root", SpatialMenu.Choice.branch("branch", "Branch", child).withSector(90, 360));
		var controller = new SpatialController(root, new SpatialController.Tuning(deadzone, stroke, 180, false, 500));
		controller.start(0);
		var style = new SpatialOverlayRenderer.Style(100, 100, 1, 1, ROOT_DISTANCE, multiplier, false, true);
		var renderer = new SpatialOverlayRenderer.Session();
		var rootPaint = recordFrame(renderer, controller, style, width, height, 0);
		assertPaintedMenu(rootPaint, "root", 1, deadzone, stroke, ROOT_DISTANCE);

		controller.movePhysical(110, 0, 10);
		assertEquals("branch", controller.snapshot().focusId(), "the physical stroke reaches the branch");
		controller.tick(200);
		assertEquals("child", controller.snapshot().menus().getLast().menuId(), "ordinary dwell enters the child");
		assertNull(controller.snapshot().focusId(), "the new menu is painted at rest");
		var childPaint = recordFrame(renderer, controller, style, width, height, 200_000_000);
		assertPaintedMenu(childPaint, "child", 4, deadzone, stroke, expectedOrbit);
	}

	private static void assertPaintedMenu(List<SpatialOverlayTransitions.State<SpatialOverlayRenderer.VisualKey,
		SpatialOverlayRenderer.Paint>> frame, String menu, int entryCount, double deadzone, double stroke, double orbit) {
		@Unmodifiable List<SpatialOverlayTransitions.State<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>> entries =
			frame.stream().filter(state -> state.present() && state.key().owner().equals(menu)).toList();
		var guide = entries.stream().filter(state -> state.data() instanceof SpatialOverlayRenderer.GuidePaint)
			.findFirst().orElseThrow();
		var guides = (SpatialOverlayRenderer.GuidePaint) guide.data();
		assertClosedRing(guides.circle(), deadzone);
		if (stroke > 0.0 && stroke != deadzone) {
			// The frame keeps the frozen stroke radius even when this menu's placed
			// distance is a different, larger orbit.
			assertClosedRing(guides.strokeCircle(), stroke);
		} else {
			assertTrue(guides.strokeCircle().isEmpty(),
				"a missing or coincident stroke adds no second circle");
		}
		@Unmodifiable List<SpatialOverlayTransitions.State<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>> sectors =
			entries.stream().filter(state -> state.data() instanceof SpatialOverlayRenderer.SectorPaint).toList();
		assertEquals(entryCount, sectors.size());
		assertEquals(entryCount == 1 ? 0 : entryCount, guides.boundaries().size());
		for (var state : sectors) {
			var sector = (SpatialOverlayRenderer.SectorPaint) state.data();
			assertEquals(guide.x(), state.x(), EPSILON);
			assertEquals(guide.y(), state.y(), EPSILON);
			assertEquals(orbit + 12, sector.radius() * state.scale(), EPSILON, "outer padding follows the resting orbit");
			var title = entries.stream().filter(element -> element.data() instanceof SpatialOverlayRenderer.NodePaint node
				&& node.choice().id().equals(sector.choice().id())).findFirst().orElseThrow();
			double middle = Math.toRadians(sector.choice().startDegrees() + sector.choice().spanDegrees() / 2);
			assertEquals(Math.sin(middle) * orbit, title.x() - guide.x(), EPSILON, "resting title X");
			assertEquals(-Math.cos(middle) * orbit, title.y() - guide.y(), EPSILON, "resting title Y");
			if (entryCount == 1) continue;
			double start = Math.toRadians(sector.choice().startDegrees());
			var line = guides.boundaries().stream().filter(edge ->
				Math.abs(edge.x1() - Math.sin(start) * deadzone) < EPSILON
					&& Math.abs(edge.y1() + Math.cos(start) * deadzone) < EPSILON).findFirst().orElseThrow();
			assertIndependentEndpoints(line, sector.choice().startDegrees(), deadzone, sector.radius() * state.scale());
		}
	}

	private static List<SpatialOverlayTransitions.State<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>>
		recordFrame(SpatialOverlayRenderer.Session renderer, SpatialController controller, SpatialOverlayRenderer.Style style,
			int width, int height, long now) {
		return recordFrame(renderer, controller, null, style, width, height, now);
	}

	private static List<SpatialOverlayTransitions.State<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>>
		recordFrame(SpatialOverlayRenderer.Session renderer, SpatialController controller, @Nullable SpatialInventoryView inventory,
			SpatialOverlayRenderer.Style style, int width, int height, long now) {
		var frame = new ArrayList<SpatialOverlayTransitions.State<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>>();
		var snapshot = controller.snapshot();
		var viewport = renderer.prepareViewport(snapshot, width, height, style, now);
		renderer.drawFrame(snapshot, inventory, choice -> Component.literal(choice.back() ? "Back" : choice.label()),
			null, style, now, viewport, width, height, new SpatialOverlayRenderer.FramePainter() {
				private final StringSplitter font = new StringSplitter((point, textStyle) -> 6.0f);
				public int lineHeight() { return 9; }
				public int width(FormattedText text) { return (int) font.stringWidth(text); }
				public StringSplitter splitter() { return font; }
				public boolean paint(SpatialOverlayTransitions.State<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint> state,
					SpatialOverlayRenderer.@Nullable NodeLayout layout, SpatialOverlayRenderer.Style frameStyle) {
					frame.add(state);
					return true;
				}
				public void connector(SpatialOverlayRenderer.GuideLine line, double alpha) {}
			});
		return frame;
	}

	@Test
	void entrylessExternalListKeepsItsRadialParentsDeadzoneButDrawsNoCircleOfItsOwn() {
		double deadzone = 22.0;
		double stroke = 50.0;
		var parent = SpatialMenu.of("parent", SpatialMenu.Choice.leaf("action", "Action", "action"));
		var root = SpatialMenu.of("root", SpatialMenu.Choice.branch("open-parent", "Parent", parent).withSector(90, 360));
		var controller = new SpatialController(root, new SpatialController.Tuning(deadzone, stroke, 180, false, 500));
		controller.start(0);
		controller.movePhysical(120, 0, 10);
		controller.tick(200);
		assertEquals("parent", controller.snapshot().menus().getLast().menuId());
		assertTrue(controller.snapshot().menus().getLast().choices().stream().anyMatch(SpatialController.ChoiceView::back));

		controller.enterExternal(SpatialMenu.of("list"), 180, 60, 210);
		controller.useExternalSurface();
		var surface = controller.snapshot().menus().getLast();
		assertNull(surface.entryChoiceId(), "the caller-pushed surface was not opened through a parent choice");
		assertTrue(surface.choices().isEmpty());
		var inventory = new SpatialInventoryView("list", true, List.of(), -1, 0, 1, true,
			SpatialInventoryView.Status.READY, 180, 60);
		var style = new SpatialOverlayRenderer.Style(100, 100, 1, 1, ROOT_DISTANCE, 1, false, true);
		var frame = recordFrame(new SpatialOverlayRenderer.Session(), controller, inventory, style, 400, 300, 210_000_000);
		assertTrue(frame.stream().anyMatch(state -> state.data() instanceof SpatialOverlayRenderer.PanelPaint));
		assertFalse(frame.stream().anyMatch(state -> state.key().owner().equals("list")
			&& state.data() instanceof SpatialOverlayRenderer.GuidePaint), "an empty list is not a radial deadzone");
		assertFalse(frame.stream().anyMatch(state -> state.key().owner().equals("parent")
			&& (state.data() instanceof SpatialOverlayRenderer.NodePaint || state.data() instanceof SpatialOverlayRenderer.SectorPaint)),
			"without a child entry the ancestor has no breadcrumb, Back or sector underlay");
		var guide = frame.stream().filter(state -> state.key().owner().equals("parent")
			&& state.data() instanceof SpatialOverlayRenderer.GuidePaint).findFirst()
			.orElseThrow(() -> new AssertionError("the nonempty radial parent's deadzone circle must still paint"));
		assertEquals(140.0, guide.x(), EPSILON, "the parent keeps its own origin after the view centers on the list");
		assertEquals(90.0, guide.y(), EPSILON);
		assertEquals(1.0, guide.scale(), EPSILON, "the parent keeps both radii in GUI pixels");
		var paint = (SpatialOverlayRenderer.GuidePaint) guide.data();
		assertTrue(paint.boundaries().isEmpty(), "no adjacent ancestor sectors are drawn");
		assertClosedRing(paint.circle(), deadzone);
		assertTrue(paint.strokeCircle().isEmpty(),
			"an inactive radial parent marks only its deadzone circle");
	}

	@Test
	void guideCircleFollowsTheMenuOriginAndNotTheGuiCenterDuringPan() {
		SpatialController controller = controller(22.0);
		SpatialController.Snapshot rootSnapshot = controller.snapshot();
		SpatialMenu child = SpatialMenu.of("child",
			SpatialMenu.Choice.leaf("a", "a", "a"),
			SpatialMenu.Choice.leaf("b", "b", "b"));
		controller.enterExternal(child, 120.0, 0.0, 1L);
		SpatialController.Snapshot childSnapshot = controller.snapshot();
		var childGuide = guide(targets(childSnapshot), "child");
		assertNotNull(childGuide);
		assertEquals(CENTER_X + 120.0, childGuide.x(), EPSILON);

		SpatialOverlayRenderer.Session paint = new SpatialOverlayRenderer.Session();
		SpatialOverlayRenderer.Style style = SpatialOverlayRenderer.Style.NATIVE;
		paint.prepareViewport(rootSnapshot, 400, 300, style, 0L);
		paint.prepareViewport(childSnapshot, 400, 300, style, 1L);
		SpatialController.Viewport mid = paint.prepareViewport(childSnapshot, 400, 300, style, 80_000_001L);
		assertTrue(mid.viewX() < 0.0 && mid.viewX() > -120.0, "the pan is mid-interval, not snapped");
		assertEquals(CENTER_X + 120.0 + mid.viewX(), childGuide.x() + mid.viewX(), EPSILON);
		assertNotEquals(CENTER_X, childGuide.x() + mid.viewX(), 1.0,
			"the painted circle is not stuck on the view-screen center during pan");

		SpatialController.Viewport settled = paint.prepareViewport(childSnapshot, 400, 300, style, 160_000_001L);
		assertEquals(CENTER_X, childGuide.x() + settled.viewX(), EPSILON,
			"the settled translation projects the menu origin onto the GUI center");
		assertEquals(CENTER_Y, childGuide.y() + settled.viewY(), EPSILON);
	}

	@Test
	void centreGuidesFollowTheTransitionFadeAndIgnoreBothOpacityPreferences() {
		var guide = new SpatialOverlayRenderer.GuidePaint(
			List.of(new SpatialOverlayRenderer.GuideLine(0.0, -18.0, 0.0, -67.0)),
			SpatialOverlayRenderer.circleSegments(18.0));
		var zeroOpacity = new SpatialOverlayRenderer.Style(0, 0, 1.0, 1.0, true, false);
		var splitOpacity = new SpatialOverlayRenderer.Style(20, 80, 1.0, 1.0, true, false);
		var choice = choice("back", 0.0, 90.0, true);
		var sector = new SpatialOverlayRenderer.SectorPaint(choice, 67.0);
		var node = new SpatialOverlayRenderer.NodePaint(choice, Component.literal("Back"), true);

		assertEquals(0.5, SpatialOverlayRenderer.layerAlpha(guide, 0.5, zeroOpacity), EPSILON,
			"neither opacity preference reaches the guides");
		assertEquals(0.2, SpatialOverlayRenderer.layerAlpha(sector, 1.0, splitOpacity), EPSILON);
		assertEquals(0.8, SpatialOverlayRenderer.layerAlpha(node, 1.0, splitOpacity), EPSILON);
		assertEquals(1.0, SpatialOverlayRenderer.layerAlpha(guide, 1.0, splitOpacity), EPSILON);
		assertTrue(SpatialOverlayRenderer.renders(guide, 0.4, zeroOpacity));
		assertFalse(SpatialOverlayRenderer.renders(guide, 0.0, splitOpacity),
			"the guides still fade with their own transition");

		assertTrue(SpatialOverlayRenderer.paintRank(guide) > SpatialOverlayRenderer.paintRank(sector));
		assertTrue(SpatialOverlayRenderer.paintRank(guide) < SpatialOverlayRenderer.paintRank(
			new SpatialOverlayRenderer.PanelPaint(10.0, 10.0, 3.0)));
	}

	@Test
	void guideShapesDoNotDependOnFocusSelectionOrRelease() {
		SpatialController controller = controller(22.0);
		var unfocused = guide(targets(controller.snapshot()), "root");
		controller.rebase(0.0, -40.0, 2L);
		SpatialController.Snapshot focusedSnapshot = controller.snapshot();
		assertEquals("danger", focusedSnapshot.focusId(), "precondition: a sector is focused");
		var focused = guide(targets(focusedSnapshot), "root");

		assertNotNull(unfocused);
		assertNotNull(focused);
		assertEquals(unfocused.data(), focused.data(), "focus, selection and release never reshape the guides");
	}

	@Test
	void guidePaintFadesWithTheSharedTransitionModelAndSnapsUnderReducedMotion() {
		var guide = new SpatialOverlayRenderer.GuidePaint(List.of(),
			SpatialOverlayRenderer.circleSegments(18.0));
		var key = new SpatialOverlayRenderer.VisualKey("guide", "root", "");
		var target = new SpatialOverlayTransitions.Target<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>(
			key, CENTER_X, CENTER_Y, 1.0, 0.8, CENTER_X, CENTER_Y, guide);

		var transitions = new SpatialOverlayTransitions<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>(
			160_000_000L, 8, 0.92);
		var appearing = transitions.update(List.of(target), 0L, false);
		assertEquals(0.0, appearing.getFirst().alpha(), EPSILON, "appearance starts fully faded");
		var settled = transitions.update(List.of(target), 160_000_000L, false);
		assertEquals(0.8, settled.getFirst().alpha(), EPSILON);
		transitions.update(List.of(), 240_000_000L, false);
		var fading = transitions.update(List.of(), 320_000_000L, false);
		assertFalse(fading.getFirst().present());
		assertEquals(0.4, fading.getFirst().alpha(), EPSILON, "the exit tail fades the guides out");
		transitions.update(List.of(), 400_000_000L, false);
		assertTrue(transitions.isEmpty(), "the bounded exit interval then releases the guides");

		var reduced = new SpatialOverlayTransitions<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>(
			160_000_000L, 8, 0.92);
		var shown = reduced.update(List.of(target), 0L, true);
		assertEquals(0.8, shown.getFirst().alpha(), EPSILON, "reduced motion snaps appearance");
		reduced.update(List.of(), 1L, true);
		assertTrue(reduced.isEmpty(), "reduced motion drops the exit tail immediately");
	}

	private static SpatialController.ChoiceView choice(String id, double start, double span) {
		return choice(id, start, span, false);
	}

	private static SpatialController.ChoiceView choice(String id, double start, double span, boolean back) {
		return new SpatialController.ChoiceView(id, id, null, back, false, false, false, false,
			start, span, null);
	}

	private static List<SpatialController.ChoiceView> fixedRootChoices() {
		return List.of(
			choice("danger", 332.5, 55.0),
			choice("reserved-ne", 27.5, 35.0),
			choice("content", 62.5, 55.0),
			choice("reserved-se", 117.5, 35.0),
			choice("cancel", 152.5, 55.0),
			choice("precise", 207.5, 35.0),
			choice("intent", 242.5, 55.0),
			choice("settings", 297.5, 35.0));
	}

	private static void assertIndependentEndpoints(SpatialOverlayRenderer.GuideLine line, double bearing,
		double inner, double outer) {
		double radians = Math.toRadians(bearing);
		assertEquals(Math.sin(radians) * inner, line.x1(), EPSILON);
		assertEquals(-Math.cos(radians) * inner, line.y1(), EPSILON);
		assertEquals(Math.sin(radians) * outer, line.x2(), EPSILON);
		assertEquals(-Math.cos(radians) * outer, line.y2(), EPSILON);
	}

	/** One closed polyline whose every vertex sits on the frozen radius it marks. */
	private static void assertClosedRing(@Unmodifiable List<SpatialOverlayRenderer.GuideLine> ring, double radius) {
		assertFalse(ring.isEmpty(), () -> "no ring is planned at the frozen radius " + radius);
		SpatialOverlayRenderer.GuideLine first = ring.getFirst();
		SpatialOverlayRenderer.GuideLine last = ring.getLast();
		assertEquals(first.x1(), last.x2(), EPSILON, "the ring closes on its own first vertex");
		assertEquals(first.y1(), last.y2(), EPSILON);
		for (int i = 0; i + 1 < ring.size(); i++) {
			assertEquals(ring.get(i).x2(), ring.get(i + 1).x1(), EPSILON, "the ring is one connected polyline");
			assertEquals(ring.get(i).y2(), ring.get(i + 1).y1(), EPSILON);
		}
		for (SpatialOverlayRenderer.GuideLine segment : ring) {
			assertEquals(radius, Math.hypot(segment.x1(), segment.y1()), 1.0e-6,
				"the ring starts on the frozen radius");
			assertEquals(radius, Math.hypot(segment.x2(), segment.y2()), 1.0e-6,
				"the ring ends on the frozen radius");
		}
	}

	private static boolean overlaps(SpatialOverlayRenderer.GuideLine first, SpatialOverlayRenderer.GuideLine second) {
		return Math.abs(first.x2() - second.x2()) < 1.0e-6 && Math.abs(first.y2() - second.y2()) < 1.0e-6;
	}

	private static SpatialController controller(double deadzone) {
		return controller(new SpatialController.Tuning(deadzone, 50.0, 180L, false, 500L));
	}

	private static SpatialController controller(SpatialController.Tuning tuning) {
		SpatialMenu root = SpatialMenu.of("root",
			SpatialMenu.Choice.leaf("danger", "Danger", "ping:danger").withSector(0.0, 55.0),
			SpatialMenu.Choice.reserved("reserved-ne", "Reserved").withSector(45.0, 35.0),
			SpatialMenu.Choice.leaf("content", "Content", "content").withSector(90.0, 55.0),
			SpatialMenu.Choice.reserved("reserved-se", "Reserved").withSector(135.0, 35.0),
			SpatialMenu.Choice.leaf("cancel", "Cancel", "cancel").withSector(180.0, 55.0),
			SpatialMenu.Choice.leaf("precise", "Precise", "precise").withSector(225.0, 35.0),
			SpatialMenu.Choice.leaf("intent", "Intent", "intent").withSector(270.0, 55.0),
			SpatialMenu.Choice.leaf("settings", "Settings", "settings").withSector(315.0, 35.0));
		SpatialController controller = new SpatialController(root, tuning);
		controller.start(0L);
		return controller;
	}

	private static List<SpatialOverlayTransitions.Target<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>>
		targets(SpatialController.Snapshot snapshot) {
		var targets = new ArrayList<SpatialOverlayTransitions.Target<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>>();
		SpatialOverlayRenderer.addRadial(targets, snapshot, choice -> Component.literal(choice.id()), null,
			CENTER_X, CENTER_Y, SpatialOverlayRenderer.orbitFor(240.0), ROOT_DISTANCE, 1.0);
		return targets;
	}

	private static SpatialOverlayTransitions.Target<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>
		guide(List<SpatialOverlayTransitions.Target<SpatialOverlayRenderer.VisualKey, SpatialOverlayRenderer.Paint>> targets,
			String menuId) {
		return targets.stream()
			.filter(target -> target.data() instanceof SpatialOverlayRenderer.GuidePaint
				&& target.key().owner().equals(menuId))
			.findFirst().orElse(null);
	}
}
