package nx.pingwheel.common.client.spatial;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import nx.pingwheel.common.client.spatial.SpatialController.DwellWindow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deterministic deadline and shared-lock tests with no game client or wall clock. */
@NotNullByDefault
class BackHoverControllerTest {

	@Test
	void focusedDwellExposesTheExactDeadlineAndReturnsOnlyOnce() {
		var controller = new BackHoverController();
		controller.start(800);
		assertFalse(controller.update("child:back", 100, true, false));
		var window = new DwellWindow("child:back", 100, 800);
		assertEquals(window, controller.dwellWindow());
		assertEquals(1.0, window.linearProgress(900), "read-only progress does not consume the deadline");
		assertFalse(controller.update("child:back", 899, false, false));
		assertTrue(controller.update("child:back", 900, false, false));
		assertNull(controller.dwellWindow());
		assertFalse(controller.update("parent:back", 2000, true, false), "held focus stays blocked across menus");
		assertFalse(controller.update("parent:back", 3000, false, false));
	}

	@Test
	void gestureAndDueDwellAtTheSameTimestampShareOneReturnAndOneLock() {
		var controller = new BackHoverController();
		controller.start(300);
		assertFalse(controller.update("child:back", 100, true, false));
		assertTrue(controller.update("child:back", 400, true, true));
		assertNull(controller.dwellWindow());
		assertFalse(controller.update("parent:back", 400, true, true));
		assertFalse(controller.update("parent:back", 400, false, false));
		assertFalse(controller.update("parent:back", 700, false, false));
		assertNull(controller.dwellWindow());
	}

	@Test
	void shrinkingOnTheDeadlineCancelsOnlyDwellNotAnIndependentGesture() {
		var controller = new BackHoverController();
		controller.start(300);
		assertFalse(controller.update("child:back", true, 100, true, false));
		assertFalse(controller.update("child:back", false, 400, true, false), "the old deadline no longer applies");
		assertNull(controller.dwellWindow());
		assertFalse(controller.update("child:back", true, 410, true, false));
		assertEquals(new DwellWindow("child:back", 410, 300), controller.dwellWindow());
		assertTrue(controller.update("child:back", false, 420, true, true), "a shortcut needs no hover credit");
		assertFalse(controller.update("parent:back", false, 430, true, false));
		assertFalse(controller.update("parent:back", true, 440, true, true), "short Back focus did not release the lock");
	}

	@Test
	void blockedGestureEndingOutsideBackCannotBeItsOwnPhysicalLeave() {
		var controller = new BackHoverController();
		controller.start(300);
		assertTrue(controller.update(null, 100, true, true), "a qualified turn can end outside Back");
		assertFalse(controller.update(null, 200, false, false), "stationary or projection loss is not a leave");
		assertFalse(controller.update(null, 300, true, true), "a blocked gesture cannot clear the lock");
		assertFalse(controller.update("parent:back", 400, true, false));
		assertFalse(controller.update("parent:back", 700, false, false));
		assertNull(controller.dwellWindow());

		assertFalse(controller.update(null, 710, true, false), "a later real leave only clears the lock");
		assertFalse(controller.update("parent:back", 720, true, false));
		assertFalse(controller.update("parent:back", 1019, false, false));
		assertTrue(controller.update("parent:back", 1020, false, false));
		assertFalse(controller.update("grandparent:back", 1030, true, true), "dwell in turn blocks gestures");
	}

	@Test
	void changingOrLosingFocusDiscardsDwellEvenWithoutPhysicalTravel() {
		var controller = new BackHoverController();
		controller.start(600);
		controller.update("first:back", 0, true, false);
		assertFalse(controller.update("second:back", 500, false, false));
		assertEquals(new DwellWindow("second:back", 500, 600), controller.dwellWindow());
		assertFalse(controller.update(null, 1000, false, false));
		assertNull(controller.dwellWindow());
		controller.update("second:back", 1200, false, false);
		assertFalse(controller.update("second:back", 1799, false, false));
		assertTrue(controller.update("second:back", 1800, false, false));
	}

	@Test
	void aClockRewindClampsProgressWithoutChangingTheDeadline() {
		var controller = new BackHoverController();
		controller.start(400);
		controller.update("child:back", 1000, false, false);
		assertFalse(controller.update("child:back", 250, false, false));
		var window = new DwellWindow("child:back", 1000, 400);
		assertEquals(window, controller.dwellWindow());
		assertEquals(0.0, window.linearProgress(250));
		assertFalse(controller.update("child:back", 1399, false, false));
		assertTrue(controller.update("child:back", 1400, false, false));
	}

	@Test
	void endingClearsDwellAndTheLockAndMakesBothTriggersInert() {
		var controller = new BackHoverController();
		assertFalse(controller.isActive());
		assertFalse(controller.update("child:back", 0, true, true));
		controller.start(500);
		assertTrue(controller.isActive());
		assertTrue(controller.update("child:back", 100, true, true));
		controller.end();
		controller.end();
		assertFalse(controller.isActive());
		assertFalse(controller.update("child:back", 600, true, true));
		assertNull(controller.dwellWindow());
		controller.start(200);
		assertFalse(controller.update("child:back", 700, true, false));
		assertFalse(controller.update("child:back", 899, false, false));
		assertTrue(controller.update("child:back", 900, false, false));
	}
}
