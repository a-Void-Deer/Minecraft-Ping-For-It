package nx.pingwheel.common.client.spatial;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import nx.pingwheel.common.client.spatial.SpatialController.DwellEnd;
import nx.pingwheel.common.client.spatial.SpatialController.DwellFrame;
import nx.pingwheel.common.client.spatial.SpatialController.DwellRun;
import nx.pingwheel.common.client.spatial.SpatialController.Point;
import nx.pingwheel.common.client.spatial.SpatialController.Tuning;
import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.client.spatial.SpatialMenu.Choice;

import static nx.pingwheel.common.client.spatial.SpatialController.DwellEndReason.ENTERED;
import static nx.pingwheel.common.client.spatial.SpatialController.DwellEndReason.WITHDRAWN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class SpatialControllerDwellTest {

	@Test
	void effectiveMovementRebasesOneRunAndClippedInputDoesNotPostponeEntry() {
		var controller = controller();
		controller.constrainPointer(new Viewport(201, 201, -0.5, -0.5), 0);
		controller.movePhysical(90, 0, 100);
		DwellRun initial = takeRun(controller);
		assertEquals(new DwellRun(initial.episode(), "root", "a", "child-a", 100, 100), initial);
		controller.tick(199);
		assertEquals("root", controller.activeMenuId());

		controller.movePhysical(10, 0, 200);
		controller.movePhysical(250, 0, 299);
		assertEquals(new Point(100, 0), controller.pointer());
		assertEquals(new DwellFrame(new DwellRun(initial.episode(), "root", "a", "child-a", 200, 100), null),
			controller.takeDwellFrameForPaint(), "only effective movement rebases the same arrow");
		controller.tick(299);
		assertEquals("root", controller.activeMenuId());
		controller.tick(310);
		assertEquals("child-a", controller.activeMenuId());
		assertEquals(new DwellFrame(null, new DwellEnd(initial.episode(), 310, ENTERED)), controller.takeDwellFrameForPaint());
		assertEquals(DwellFrame.NONE, controller.takeDwellFrameForPaint());
	}

	@Test
	void unpaintedInterveningFocusCannotClobberThePaintedEpisodesWithdrawal() {
		var controller = controller();
		controller.movePhysical(50, 0, 10);
		DwellRun first = takeRun(controller);
		controller.movePhysical(-100, 0, 20);
		assertEquals("b", controller.snapshot().focusId());
		controller.movePhysical(100, 0, 30);
		assertEquals("a", controller.snapshot().focusId());
		assertEquals("a", controller.snapshot().focusId(), "snapshot reads cannot take a run or its receipt");

		DwellFrame nextPaint = controller.takeDwellFrameForPaint();
		DwellRun current = assertInstanceOf(DwellRun.class, nextPaint.active());
		assertEquals(new DwellEnd(first.episode(), 20, WITHDRAWN), nextPaint.ended());
		assertNotEquals(first.episode(), current.episode());
		assertEquals("a", current.choiceId());
		assertEquals(30, current.startedAtMillis());
		assertEquals(new DwellFrame(current, null), controller.takeDwellFrameForPaint());

		controller.release(40);
		assertEquals(new DwellFrame(null, new DwellEnd(current.episode(), 40, WITHDRAWN)), controller.takeDwellFrameForPaint());
		assertEquals(DwellFrame.NONE, controller.takeDwellFrameForPaint());
	}

	@Test
	void turnSettlesThePreviousBranchAsEnteredBeforeResolvingTheNewPointerFocus() {
		var controller = controller();
		controller.movePhysical(120, 0, 10);
		DwellRun initial = takeRun(controller);
		controller.movePhysical(0, -110, 50); // End outside A's sector, leaving A through a qualified corner.

		assertEquals("child-a", controller.activeMenuId());
		assertEquals(new Point(120, 0), controller.snapshot().menus().getLast().origin());
		assertEquals(new DwellFrame(null, new DwellEnd(initial.episode(), 50, ENTERED)), controller.takeDwellFrameForPaint());
	}

	@Test
	void dwellNeedsTravelAndCanWithdrawWithoutChangingFocus() {
		var controller = new SpatialController(root(), new Tuning(1, 4, 100, false, 200));
		controller.start(0);
		controller.movePhysical(4, 0, 10);
		assertEquals("a", controller.snapshot().focusId());
		assertTrue(controller.snapshot().radialStrokeReached());
		assertEquals(DwellFrame.NONE, controller.takeDwellFrameForPaint(), "distance alone cannot pay minimum travel");
		controller.movePhysical(6, 0, 20);
		DwellRun first = takeRun(controller);
		controller.movePhysical(-7, 0, 30);
		assertEquals("a", controller.snapshot().focusId());
		assertEquals(new DwellFrame(null, new DwellEnd(first.episode(), 30, WITHDRAWN)), controller.takeDwellFrameForPaint());
		controller.movePhysical(1, 0, 40);
		DwellRun second = takeRun(controller);
		assertNotEquals(first.episode(), second.episode());
		assertEquals(40, second.startedAtMillis());
	}

	@Test
	void contentReplacementKeepsSemanticIdentityButSettlesChangedOrDisabledTargets() {
		var controller = controller();
		controller.movePhysical(50, 0, 10);
		DwellRun original = takeRun(controller);
		controller.replaceRoot(SpatialMenu.of("root", branch("a", "new title", "child-a", 90)), 20);
		assertEquals(new DwellFrame(original, null), controller.takeDwellFrameForPaint());

		controller.replaceRoot(SpatialMenu.of("root", branch("a", "new title", "replacement", 90)), 30);
		DwellFrame replacement = controller.takeDwellFrameForPaint();
		DwellRun next = assertInstanceOf(DwellRun.class, replacement.active());
		assertNotEquals(original.episode(), next.episode());
		assertEquals("replacement", next.targetMenuId());
		assertEquals(10, next.startedAtMillis(), "same choice ID retains the authority's existing dwell clock");
		assertEquals(new DwellEnd(original.episode(), 30, WITHDRAWN), replacement.ended());

		controller.replaceRoot(SpatialMenu.of("root", Choice.disabled("a", "disabled").withSector(90, 60)), 40);
		assertEquals("a", controller.snapshot().focusId(), "an unavailable branch can retain directional focus");
		assertEquals(new DwellFrame(null, new DwellEnd(next.episode(), 40, WITHDRAWN)), controller.takeDwellFrameForPaint());
	}

	@Test
	void stationaryFocusChangeRestartsAtTheNewFocusClockNotTheOlderMovement() {
		var controller = controller();
		controller.movePhysical(50, 0, 10);
		DwellRun first = takeRun(controller);
		controller.replaceRoot(SpatialMenu.of("root", branch("b", "b", "child-b", 90)), 70);
		DwellFrame replacement = controller.takeDwellFrameForPaint();
		DwellRun second = assertInstanceOf(DwellRun.class, replacement.active());
		assertEquals(new DwellEnd(first.episode(), 70, WITHDRAWN), replacement.ended());
		assertEquals(70, second.startedAtMillis());
		controller.tick(169);
		assertEquals("root", controller.activeMenuId());
		controller.tick(170);
		assertEquals(new DwellFrame(null, new DwellEnd(second.episode(), 170, ENTERED)), controller.takeDwellFrameForPaint());
		assertEquals("child-b", controller.activeMenuId());
	}

	@ParameterizedTest
	@ValueSource(strings = {"confinement", "rebase", "return placement", "external push", "surface", "restart", "cancel"})
	void relocationAndLifecycleSettleTheOldRunAtTheirOwnSample(String path) {
		var controller = controller();
		controller.movePhysical(50, 0, 10);
		DwellRun first = takeRun(controller);
		switch (path) {
			case "confinement" -> controller.constrainPointer(new Viewport(70, 101, 0, 0), 80);
			case "rebase" -> controller.rebase(0, 0, 80);
			case "return placement" -> controller.placeReturn(new Point(10, 0), 80);
			case "external push" -> controller.enterExternal(leafMenu("external"), 70, 50, 80);
			case "surface" -> controller.useExternalSurface(80);
			case "restart" -> controller.start(80);
			case "cancel" -> assertTrue(controller.cancel(80));
			default -> throw new AssertionError(path);
		}
		assertEquals(new DwellFrame(null, new DwellEnd(first.episode(), 80, WITHDRAWN)), controller.takeDwellFrameForPaint());
		assertEquals(DwellFrame.NONE, controller.takeDwellFrameForPaint());
	}

	@Test
	void externalRelayoutRebasesSameFocusAndReplacementCanWithdrawIt() {
		var controller = controller();
		controller.enterExternal(SpatialMenu.of("external", Choice.branch("branch", "branch", leafMenu("deep"))), 100, 0, 5);
		controller.movePhysical(60, 0, 10);
		DwellRun original = takeRun(controller);
		controller.repositionExternal(new Point(110, 0), new Point(10, 0), 80);
		assertEquals(new DwellFrame(new DwellRun(original.episode(), "external", "branch", "deep", 80, 100), null),
			controller.takeDwellFrameForPaint());
		controller.tick(179);
		assertEquals("external", controller.activeMenuId(), "relayout restarts the existing stationary authority clock");
		controller.replaceExternalMenu(SpatialMenu.of("external", Choice.leaf("branch", "leaf", "select")), 179);
		assertEquals("branch", controller.snapshot().focusId());
		assertEquals(new DwellFrame(null, new DwellEnd(original.episode(), 179, WITHDRAWN)), controller.takeDwellFrameForPaint());
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void removingTheFocusedMenuByPopOrPruningWithdrawsIt(boolean prune) {
		var parent = SpatialMenu.of("parent", Choice.branch("nested", "nested", leafMenu("nested-child")));
		var controller = new SpatialController(SpatialMenu.of("root", Choice.branch("a", "a", parent).withSector(90, 60)),
			new Tuning(10, 40, 100, false, 200));
		controller.start(0);
		controller.movePhysical(50, 0, 10);
		controller.tick(110);
		controller.movePhysical(50, 0, 120);
		DwellRun nested = takeRun(controller);
		assertEquals("parent", nested.menuId());
		if (prune) controller.replaceRoot(SpatialMenu.of("root", Choice.disabled("a", "disabled").withSector(90, 60)), 130);
		else assertTrue(controller.backProgrammatically(130));
		assertEquals("root", controller.activeMenuId());
		assertEquals(new DwellFrame(null, new DwellEnd(nested.episode(), 130, WITHDRAWN)), controller.takeDwellFrameForPaint());
		controller.tick(1000);
		assertEquals("root", controller.activeMenuId(), "neither path creates a fresh stroke for the retained root");
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void backDoesNotProjectButStillReturnsByItsOwnTimer(boolean hover) {
		var controller = new SpatialController(root(), new Tuning(10, 40, 100, hover, 200));
		controller.start(0);
		controller.movePhysical(200, 0, 10);
		controller.tick(110);
		controller.movePhysical(-40, 20, 120); // Off the retrace corridor, but still in Back.
		assertEquals("child-a:back", controller.snapshot().focusId());
		assertEquals(DwellFrame.NONE, controller.takeDwellFrameForPaint());
		long deadline = hover ? 320 : 220;
		controller.tick(deadline - 1);
		assertEquals("child-a", controller.activeMenuId());
		controller.tick(deadline);
		assertEquals("root", controller.activeMenuId());
		assertNull(controller.snapshot().focusId());
		assertEquals(DwellFrame.NONE, controller.takeDwellFrameForPaint());
	}

	private static SpatialController controller() {
		var controller = new SpatialController(root(), new Tuning(10, 40, 100, false, 200));
		controller.start(0);
		return controller;
	}

	private static SpatialMenu root() {
		return SpatialMenu.of("root", branch("a", "a", "child-a", 90), branch("b", "b", "child-b", 270));
	}

	private static Choice branch(String id, String label, String child, double bearing) {
		return Choice.branch(id, label, leafMenu(child)).withSector(bearing, 60);
	}

	private static SpatialMenu leafMenu(String id) {
		return SpatialMenu.of(id, Choice.leaf("leaf", "leaf", "select"));
	}

	private static DwellRun takeRun(SpatialController controller) {
		DwellFrame frame = controller.takeDwellFrameForPaint();
		assertNull(frame.ended());
		return assertInstanceOf(DwellRun.class, frame.active());
	}
}
