package nx.pingwheel.common.client.spatial;

import java.util.ArrayList;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import nx.pingwheel.common.client.spatial.SpatialController.BackFreeze;
import nx.pingwheel.common.client.spatial.SpatialController.DwellWindow;
import nx.pingwheel.common.client.spatial.SpatialController.Point;
import nx.pingwheel.common.client.spatial.SpatialController.Release;
import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.client.spatial.SpatialMenu.Choice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real turn trajectories exercising the wheel's first-Back protection and its two genuine thaw paths. */
@NotNullByDefault
class SpatialBackFreezeTest {

	private static final SpatialMenu CHILD = SpatialMenu.of("child",
		Choice.leaf("first", "first", "select"),
		Choice.branch("next", "next", SpatialMenu.of("nested", Choice.leaf("action", "action", "submit"))));

	private static SpatialMenu root(SpatialMenu child) {
		return SpatialMenu.of("root", Choice.branch("open", "open", child).withSector(90, 360));
	}

	private static SpatialController controller(SpatialMenu child, boolean backException) {
		return new SpatialController(root(child), new SpatialController.Tuning(10, 40, 200, backException, 300, true));
	}

	/** Rightward approach, turn at (80, 0) at 100 ms. Back in the child points due left. */
	private static SpatialController turned(double dx, double dy) {
		var controller = controller(CHILD, false);
		controller.start(0);
		controller.movePhysical(80, 0, 10);
		controller.movePhysical(dx, dy, 100);
		assertEquals("child", controller.snapshot().menus().getLast().menuId());
		assertEquals(new Point(80, 0), controller.snapshot().menus().getLast().origin());
		return controller;
	}

	private static BackFreeze frozen(SpatialController controller, long since) {
		var snapshot = controller.snapshot();
		assertEquals("child:back", snapshot.focusId(), "protection does not remove Back focus");
		@Nullable var ice = snapshot.backFreeze();
		assertNotNull(ice);
		assertEquals(new BackFreeze("child", "child:back", since), ice);
		assertNull(snapshot.dwellWindow());
		assertNull(snapshot.backThaw());
		return ice;
	}

	private static void assertThawed(SpatialController controller, BackFreeze ice, long at) {
		var snapshot = controller.snapshot();
		assertNull(snapshot.backFreeze());
		@Nullable var thaw = snapshot.backThaw();
		assertNotNull(thaw);
		assertSame(ice, thaw.freeze(), "the renderer must be able to match the actual frozen visit");
		assertEquals(at, thaw.atMillis());
	}

	@ParameterizedTest
	@CsvSource({"500, 5, true", "501, 5, false", "500, 20, false"})
	void firstBackAfterAnotherChoiceArbitratesBeforeAnOtherwiseValidRetrace(long delay, int down, boolean protectedHit) {
		var controller = turned(0, -20);
		assertEquals("first", controller.snapshot().focusId());
		// A publication changes the focused leaf, not the visit's 500 ms opportunity.
		controller.replaceRoot(root(SpatialMenu.of("child", Choice.leaf("updated", "updated", "select"))), 550);
		assertEquals("updated", controller.snapshot().focusId());
		// (-45,-15) is 18.4 degrees off the parent axis, although the sample itself is almost horizontal.
		// The same stroke one millisecond later, or directly toward the parent, must return immediately.
		controller.movePhysical(-45, down, 100 + delay);
		if (protectedHit) {
			var ice = frozen(controller, 600);
			assertEquals(0, controller.userReturnPlacement().sequence());
			controller.tick(5600);
			assertSame(ice, frozen(controller, 600), "the five seconds run from contact, not entry");
			controller.movePhysical(-1, 0, 6000);
			assertThawed(controller, ice, 6000);
			assertEquals(new DwellWindow("child:back", 6000, 300), controller.snapshot().dwellWindow(),
				"a late sample neither completes a frozen retrace nor backdates hover to the timeout");
		} else {
			assertEquals(1, controller.snapshot().menus().size());
			assertEquals(1, controller.userReturnPlacement().sequence());
			assertNull(controller.snapshot().backFreeze());
			assertNull(controller.snapshot().backThaw());
		}
	}

	@ParameterizedTest
	@CsvSource({"3, -15, false", "3, 15, false", "3, -15.01, true", "3, 15.01, true", "18, -10, false"})
	void turnLandingUsesTheShortAngleAcrossZeroAndTheActualBackSectorEvenWithBackGesturesOff(
		int sectors, double offset, boolean protectedHit) {
		var choices = new ArrayList<Choice>();
		choices.add(Choice.back("explicit"));
		for (int i = 1; i < sectors; i++) choices.add(Choice.leaf("leaf" + i, "leaf", "select"));
		var controller = controller(new SpatialMenu("child", choices), true);
		controller.start(0);
		controller.movePhysical(0, 80, 10); // Back points up: negative offsets wrap through 360 degrees.
		controller.movePhysical(50 * Math.tan(Math.toRadians(offset)), -50, 100);
		var landed = controller.snapshot();
		assertEquals("explicit", landed.focusId(), "the -10 degree edge of a 20 degree sector belongs to Back");
		if (protectedHit) {
			assertEquals(new BackFreeze("child", "explicit", 100), landed.backFreeze());
			assertNull(landed.dwellWindow());
		} else {
			assertNull(landed.backFreeze());
			assertEquals(new DwellWindow("explicit", 100, 300), landed.dwellWindow());
		}
	}

	@Test
	void eighthPixelLandingJustOutsideTheDirectConeFreezesBeforeRetrace() {
		var intents = SpatialMenu.of("child", Choice.leaf("a", "a", "a"), Choice.leaf("b", "b", "b"), Choice.leaf("c", "c", "c"));
		var root = SpatialMenu.of("root", Choice.branch("intent", "intent", intents).withSector(270, 55));
		var controller = new SpatialController(root, new SpatialController.Tuning(10, 32, 200, false, 300, true));
		controller.start(0);
		controller.movePhysical(-45.25, -12.125, 10);
		controller.movePhysical(0, -12, 100);
		assertEquals(new Point(-45.25, -12.125), controller.snapshot().menus().getLast().origin());
		// In eighths, the parent and tip vectors (362,97) and (265,153) give
		// cross/dot = 29681/110771 > tan(15 degrees) = 2 - sqrt(3), despite rounding to 15.00000000.
		controller.movePhysical(33.125, 31.125, 110);
		assertEquals(0, controller.userReturnPlacement().sequence());
		frozen(controller, 110);
	}

	@Test
	void deliberateSubStrokeLandingSpendsTheOnlyChanceEvenIfBackIsReenteredOffAxis() {
		var controller = turned(-20, 0);
		assertEquals("child:back", controller.snapshot().focusId());
		assertNull(controller.snapshot().backFreeze());
		assertNull(controller.snapshot().dwellWindow());
		controller.movePhysical(20, -20, 110);
		assertEquals("first", controller.snapshot().focusId());
		controller.movePhysical(-40, 0, 120);
		assertNull(controller.snapshot().backFreeze());
		assertEquals(new DwellWindow("child:back", 120, 300), controller.snapshot().dwellWindow());
	}

	@Test
	void iceSurvivesRecenteringBackTurnsAndShrinkingThenStartsFreshDwellOnlyAfterFiveSeconds() {
		var controller = turned(-20, -10);
		assertFalse(controller.snapshot().radialStrokeReached());
		var ice = frozen(controller, 100);
		assertEquals(0.0, ice.linearProgress(99));
		assertEquals(0.5, ice.linearProgress(2600));
		assertEquals(1.0, ice.linearProgress(9000));

		controller.movePhysical(-30, 10, 160); // Full retrace, now on the centerline.
		assertSame(ice, frozen(controller, 100));
		controller.movePhysical(0, 25, 220); // Perpendicular Back turn, still in Back.
		assertSame(ice, frozen(controller, 100));
		controller.movePhysical(30, -25, 300);
		assertFalse(controller.snapshot().radialStrokeReached());
		assertSame(ice, frozen(controller, 100));
		controller.movePhysical(-30, 0, 400);
		controller.tick(5100);
		assertSame(ice, frozen(controller, 100), "even completely melted ice lasts through equality");

		controller.tick(5101);
		assertThawed(controller, ice, 5101);
		var window = new DwellWindow("child:back", 5101, 300);
		assertEquals(window, controller.snapshot().dwellWindow());
		controller.movePhysical(-1, 0, 5102); // Ice cannot pay the retrace distance or the turn wait.
		controller.movePhysical(0, 20, 5103);
		assertEquals(window, controller.snapshot().dwellWindow());
		controller.tick(5400);
		assertEquals(2, controller.snapshot().menus().size());
		controller.tick(5401);
		assertEquals(1, controller.snapshot().menus().size());
		assertEquals(1, controller.userReturnPlacement().sequence());
	}

	@Test
	void lateTimeoutSampleInsideTheStrokeCannotBankHoverTime() {
		var controller = turned(-20, -10);
		var ice = frozen(controller, 100);
		controller.movePhysical(0, 1, 5800);
		assertThawed(controller, ice, 5800);
		assertEquals("child:back", controller.snapshot().focusId());
		assertNull(controller.snapshot().dwellWindow());
		controller.movePhysical(-20, -11, 5810);
		assertEquals(new DwellWindow("child:back", 5810, 300), controller.snapshot().dwellWindow());
	}

	@Test
	void thawCannotReleaseTheHeldLockFromAnEarlierReturn() {
		var controller = controller(CHILD, false);
		controller.start(0);
		controller.movePhysical(80, 0, 10);
		controller.tick(210);
		controller.enterExternal(SpatialMenu.of("item"), 280, 0, 220);
		controller.movePhysical(-70, 0, 230);
		assertEquals(new Point(210, 0), controller.snapshot().menus().getLast().origin());
		assertEquals(1, controller.userReturnPlacement().sequence());
		controller.rebase(260, 50, 240);
		assertEquals("next", controller.snapshot().focusId());
		// A blocked retrace is not a leave. It can still independently turn into the branch,
		// landing in nested Back about 25 degrees away from its upper-left parent axis.
		controller.movePhysical(-140, -50, 300);
		@Nullable var ice = controller.snapshot().backFreeze();
		assertNotNull(ice);
		assertEquals("nested:back", controller.snapshot().focusId());
		controller.tick(5301);
		assertThawed(controller, ice, 5301);
		assertNull(controller.snapshot().dwellWindow(), "timeout is not a physical leave");
		controller.tick(5601);
		assertEquals(3, controller.snapshot().menus().size());
		assertEquals(1, controller.userReturnPlacement().sequence());
	}

	@Test
	void physicalLeaveIntoTheInclusiveDeadzoneThawsWithoutTurningAndReentryCanTurnNormally() {
		var controller = turned(-50, 25);
		var ice = frozen(controller, 100);
		controller.movePhysical(40, -25, 200); // Ends exactly ten pixels from the child origin.
		assertThawed(controller, ice, 200);
		assertNull(controller.snapshot().focusId());
		assertEquals(2, controller.snapshot().menus().size(), "the frozen corner cannot return on departure");
		controller.movePhysical(-40, 25, 210);
		assertNull(controller.snapshot().backFreeze(), "the same visit cannot freeze twice");
		assertEquals(new DwellWindow("child:back", 210, 300), controller.snapshot().dwellWindow());
		controller.movePhysical(0, 20, 270);
		assertEquals(1, controller.snapshot().menus().size(), "a fresh turn outside the retrace corridor beats dwell");
	}

	@Test
	void leavingForABranchAllowsItsOwnForwardTurnAndANewProtectedVisit() {
		var controller = turned(-50, 25);
		var ice = frozen(controller, 100);
		controller.movePhysical(50, 25, 200);
		assertThawed(controller, ice, 200);
		assertEquals(new DwellWindow("next", 200, 200), controller.snapshot().dwellWindow());
		controller.movePhysical(20, 0, 260);
		assertEquals("nested", controller.snapshot().menus().getLast().menuId());
		controller.movePhysical(-40, -20, 270);
		assertEquals(new BackFreeze("nested", "nested:back", 270), controller.snapshot().backFreeze());
		assertNull(controller.snapshot().backThaw(), "an old shatter cannot be replayed over new ice");
	}

	@Test
	void confinementSaturationAndContentRefreshCannotSupplyFirstTouchOrPhysicalDeparture() {
		var controller = turned(0, -20);
		var intoBack = new Viewport(100, 100, 0, 0); // Clamp X to 49, giving (-31,-20) relative to the corner.
		var intoLeaf = new Viewport(200, 100, -180, 0); // Clamp X to 80.
		assertTrue(controller.constrainPointer(intoBack, 120));
		assertEquals("child:back", controller.snapshot().focusId());
		assertNull(controller.snapshot().backFreeze());
		controller.movePhysical(100, 0, 125); // Already at the right edge.
		controller.replaceRoot(root(SpatialMenu.of("child", Choice.leaf("first", "first", "select"))), 130);
		controller.tick(135);
		assertNull(controller.snapshot().backFreeze());
		controller.movePhysical(-1, 0, 140);
		var ice = frozen(controller, 140);

		assertTrue(controller.constrainPointer(intoLeaf, 150));
		assertEquals("first", controller.snapshot().focusId());
		controller.movePhysical(-100, 0, 160); // No effective travel despite a physical callback.
		controller.tick(170);
		assertNull(controller.snapshot().backThaw());
		assertTrue(controller.constrainPointer(intoBack, 180));
		controller.replaceRoot(root(CHILD), 190);
		assertSame(ice, frozen(controller, 140));
	}

	@Test
	void turningIntoAListDiscardsRadialProtectionAndAlignmentOnlyWithdrawsDwell() {
		var controller = turned(-50, 25);
		controller.useExternalSurface();
		controller.alignExternalBack(true, true);
		assertNull(controller.snapshot().backFreeze());
		assertNull(controller.snapshot().backThaw());
		assertNull(controller.snapshot().dwellWindow());
		assertFalse(controller.updateExternalBack(true, true, 110, true, false));
		assertEquals(new DwellWindow("child:back", 110, 300), controller.snapshot().dwellWindow());
		controller.alignExternalBack(true, false);
		assertEquals("child:back", controller.snapshot().focusId());
		assertNull(controller.snapshot().dwellWindow());
		assertFalse(controller.updateExternalBack(true, false, 410, false, false));
		assertFalse(controller.updateExternalBack(true, true, 420, true, false));
		assertEquals(new DwellWindow("child:back", 420, 300), controller.snapshot().dwellWindow());
		assertTrue(controller.updateExternalBack(true, true, 720, false, false));
	}

	@Test
	void programmaticReturnDoesNotReviveAnUnusedTurnOpportunity() {
		var controller = turned(0, -20);
		controller.enterExternal(SpatialMenu.of("external"), 80, -20, 110);
		assertTrue(controller.backProgrammatically(120));
		controller.movePhysical(-40, 0, 130);
		assertNull(controller.snapshot().backFreeze());
		assertEquals(new DwellWindow("child:back", 130, 300), controller.snapshot().dwellWindow());
	}

	@ParameterizedTest
	@CsvSource({"prune", "pop"})
	void removingAFrozenMenuIsNotAThawOrAUserReturn(String removal) {
		var controller = turned(-20, -10);
		frozen(controller, 100);
		if (removal.equals("prune")) controller.replaceRoot(SpatialMenu.of("root"), 110);
		else assertTrue(controller.backProgrammatically(110));
		assertEquals(1, controller.snapshot().menus().size());
		assertNull(controller.snapshot().backFreeze());
		assertNull(controller.snapshot().backThaw());
		assertEquals(0, controller.userReturnPlacement().sequence());
	}

	@ParameterizedTest
	@CsvSource({"release", "cancel"})
	void closingOnFrozenBackNeverCommitsOrShattersAndTheNextHoldOwnsItsIce(String ending) {
		var controller = turned(-20, -10);
		var previous = frozen(controller, 100);
		if (ending.equals("release")) {
			assertEquals(new Release.NoAction("child:back", Release.NoAction.Reason.NAVIGATION), controller.release(110));
		} else assertTrue(controller.cancel());
		assertFalse(controller.snapshot().active());
		assertNull(controller.snapshot().backFreeze());
		assertNull(controller.snapshot().backThaw());

		controller.start(200);
		assertNull(controller.snapshot().backFreeze());
		controller.movePhysical(80, 0, 210);
		controller.movePhysical(-20, -10, 300);
		var current = frozen(controller, 300);
		assertNotSame(previous, current);
		controller.movePhysical(20, -10, 310);
		assertThawed(controller, current, 310);
		assertEquals(new Release.Committed("first", "select"), controller.release(320));
		controller.start(330);
		assertNull(controller.snapshot().backThaw(), "even a real thaw belongs to the previous hold");
	}
}
