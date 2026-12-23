package nx.pingwheel.common.client.spatial;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import nx.pingwheel.common.client.spatial.InventoryListModel.Entry;
import nx.pingwheel.common.client.spatial.SpatialController.Point;
import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.config.InventoryInteractionMode;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.render.SpatialInventoryLayout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real confined motion and explicit frame times. Five 20-unit rows occupy [-50, 50). */
@NotNullByDefault
class InventoryEdgeScrollTest {
	private static final @NotNull Viewport SCREEN = new Viewport(201, 201, -0.5, -0.5);

	@NotNullByDefault
	private static final class Fixture {
		final @NotNull InventoryListModel list;
		final @NotNull InventoryGesture gesture;
		final @NotNull SpatialController controller;
		final @NotNull Viewport viewport;
		final double sensitivity;

		Fixture() { this(5, 300, 1, SCREEN); }

		Fixture(int capacity, int count, double sensitivity, @NotNull Viewport viewport) {
			this.viewport = viewport;
			this.sensitivity = sensitivity;
			list = new InventoryListModel(capacity, InventoryInteractionMode.FREE);
			list.open(IntStream.range(0, count).mapToObj(i -> new Entry("k" + i, "Item", count - i, null)).toList(), 0, 0, 180);
			gesture = new InventoryGesture(list, 24, 50, true);
			gesture.begin(list.direction());
			controller = new SpatialController(SpatialMenu.of("root"), new SpatialController.Tuning(24, 50, 100, false, 250));
			controller.start(0);
			controller.enterExternal(SpatialMenu.of("list"), 0, 0, 0);
			controller.useExternalSurface();
			controller.constrainPointer(viewport, 0);
		}

		@NotNull SpatialInventoryLayout panel() {
			int count = Math.min(list.visibleRows(), list.size());
			return new SpatialInventoryLayout(list.windowFirst(), count, 0, 0, 100, 40 + 20 * count, 20, 20, 20);
		}

		@NotNull Point pointer() { return Objects.requireNonNull(controller.snapshot().pointer()); }

		void align(double y) {
			gesture.cancelEdge();
			controller.alignExternalPointer(pointer().x(), y, 0);
		}

		void move(double dx, double dy, long now) {
			@NotNull Point before = pointer();
			double rawX = gesture.horizontalDelta(dx, dy);
			double requestedX = Math.clamp(rawX * sensitivity, -Double.MAX_VALUE, Double.MAX_VALUE);
			controller.moveExternalPointerWithoutTrail(requestedX, 0, now);
			gesture.moveHorizontal(rawX, requestedX, before.x(), pointer().x(), -50, 50, viewport, sensitivity);
			double requestedY = Math.clamp(gesture.verticalDelta(dy) * sensitivity, -Double.MAX_VALUE, Double.MAX_VALUE);
			controller.moveExternalPointerWithoutTrail(0, requestedY, now);
			gesture.moveFree(before, pointer(), rawX, sensitivity, panel(), viewport, now);
		}

		boolean tick(long now, boolean staying) {
			int prior = list.selectedIndex(), first = list.windowFirst();
			@NotNull Point held = pointer();
			boolean moved = gesture.tickEdge(held, panel(), viewport, now, staying);
			assertEquals(held, pointer());
			assertEquals(moved ? 1 : 0, Math.abs(list.selectedIndex() - prior));
			assertEquals(list.selectedIndex() - prior, list.windowFirst() - first, "the selected slot stays at the edge");
			return moved;
		}

		void frames(long from, long through) {
			for (long now = from + 50; now <= through; now += 50) tick(now, false);
		}
	}

	@Test void delayOnlyCreditsThePartOfAFrameAfterEntryAndAStallCannotCatchUp() {
		@NotNull Fixture f = new Fixture();
		f.move(0, Double.MAX_VALUE, 0);
		assertEquals(4, f.list.selectedIndex());
		assertEquals(0, f.list.windowFirst());
		assertFalse(f.tick(99, false));
		assertFalse(f.tick(125, false));
		assertFalse(f.tick(165, false), "65 ms at a fading rate has not yet bought a full row");
		assertTrue(f.tick(175, false));
		assertFalse(f.tick(175, false), "a duplicate clock cannot advance");
		assertFalse(f.tick(425, false));
		f.frames(425, 1025);
		assertEquals(5, f.list.selectedIndex(), "resuming frames cannot rearm an old push");
	}

	@Test void slowFramesCapTheCreditedIntervalAndClockDiscontinuitiesDiscardIt() {
		@NotNull Fixture f = new Fixture();
		f.move(0, 80, 0);
		assertFalse(f.tick(100, false));
		assertFalse(f.tick(200, false), "a full 100 ms at this speed would have moved a row");
		assertTrue(f.tick(250, false));
		assertFalse(f.tick(200, false));
		f.frames(200, 800);
		assertEquals(5, f.list.selectedIndex());
		f.move(0, 1, Long.MIN_VALUE);
		assertFalse(f.tick(Long.MAX_VALUE, false));
	}

	@Test void steadyFullDepthDoesNotLoseAWholeStepToRepeatedFractionRounding() {
		@NotNull Fixture f = new Fixture();
		f.align(79);
		f.move(0, 1, 0);
		f.frames(0, 550);
		assertFalse(f.tick(599, false));
		assertEquals(2, f.list.windowFirst());
		assertTrue(f.tick(600, false), "exactly half a second past the delay earns a third steady step");
		assertEquals(3, f.list.windowFirst());
	}

	private static int rowsInOneSecond(int hz, int total, double start, double end, @NotNull Viewport viewport) {
		@NotNull Fixture f = new Fixture(5, total, 1, viewport);
		f.align(start);
		f.move(0, end - start, 0);
		assertEquals(4, f.list.selectedIndex());
		for (int frame = 1; frame <= hz; frame++) f.tick(Math.round(frame * 1000.0 / hz), false);
		return f.list.windowFirst();
	}

	@Test void gainDependsOnDepthAndRecentSpeedNotFrameRateOrHiddenCount() {
		int baseline = rowsInOneSecond(60, 300, 0, 80, SCREEN);
		for (int hz : List.of(30, 60, 144)) {
			int slowHalf = rowsInOneSecond(hz, 300, 64, 65, SCREEN);
			int slowFull = rowsInOneSecond(hz, 300, 79, 80, SCREEN);
			int fastHalf = rowsInOneSecond(hz, 300, 0, 65, SCREEN);
			int fastFull = rowsInOneSecond(hz, 300, 0, 80, SCREEN);
			assertTrue(slowHalf > 0 && slowHalf < fastHalf && fastHalf < fastFull);
			assertTrue(slowHalf < slowFull && slowFull < fastFull);
			// A 0.9 s steady browse earns five full rows. The initial boost fades
			// instead of sustaining the peak rate for the entire second.
			assertEquals(5, slowFull);
			assertTrue(Math.abs(fastFull - baseline) <= 1);
			assertTrue(fastFull < 10);
			assertEquals(fastFull, rowsInOneSecond(hz, 20, 0, 80, SCREEN));
			// Projection leaves only ten units beyond the row edge. Five of them are half depth.
			assertEquals(slowHalf, rowsInOneSecond(hz, 300, 54, 55, new Viewport(201, 201, -0.5, 39.5)));
		}
	}

	@ParameterizedTest @ValueSource(doubles = {0.05, 1, 1.37, 20})
	void sameConsumedRawTravelHasTheSameBoostRegardlessOfSensitivityOrCallbackSplitting(double sensitivity) {
		for (int parts : List.of(1, 200)) {
			@NotNull Fixture f = new Fixture(5, 300, sensitivity, new Viewport(201, 1001, -0.5, -0.5));
			f.align(80 - 20 * sensitivity);
			for (int i = 0; i < parts; i++) f.move(0, 20.0 / parts, 0);
			assertEquals(80, f.pointer().y(), 1e-9);
			assertEquals(4, f.list.selectedIndex());
			f.frames(0, 200);
			assertEquals(5, f.list.selectedIndex(), "twenty raw units earn a boost even for a sub-row screen displacement");
		}
		@NotNull Fixture locked = new Fixture(5, 300, sensitivity, SCREEN);
		assertTrue(locked.gesture.wheelRows(4));
		locked.align(40);
		locked.move(0, 10, 1);
		locked.move(0, -6, 2);
		locked.move(0, 12, 3);
		assertEquals(40 + 2 * sensitivity, locked.pointer().y(), 1e-9);
		locked.frames(3, 203);
		assertEquals(4, locked.list.selectedIndex(), "neither wheel alignment nor the unlock toll can accelerate the high-gain push");
	}

	@Test void onlyRecentUnreversedAndActuallyUsedTravelCanAccelerateAClippedPush() {
		// Bottom pixel at 51: the last two actual units reach full depth.
		@NotNull Viewport clipped = new Viewport(201, 201, -0.5, 48.5);
		for (int age : List.of(79, 81)) {
			@NotNull Fixture f = new Fixture(5, 300, 1, clipped);
			f.align(25);
			f.move(0, 24, 0);
			f.move(0, Double.MAX_VALUE, age);
			assertEquals(51, f.pointer().y());
			f.frames(age, age + 200);
			assertEquals(age == 79 ? 5 : 4, f.list.selectedIndex(), "clipped overshoot is not velocity");
		}
		@NotNull Fixture reversed = new Fixture(5, 300, 1, clipped);
		reversed.move(0, 49, 0);
		reversed.move(0, -1, 1);
		reversed.move(0, 3, 2);
		reversed.frames(2, 202);
		assertEquals(4, reversed.list.selectedIndex());
	}

	@Test void horizontalRequestWinsEvenInsideThePanelAndDoesNotSuppressAnOrdinaryHit() {
		@NotNull Fixture mixed = new Fixture();
		mixed.move(40, 80, 0); // Outside the vertical cone but still inside the panel.
		assertEquals(new Point(40, 80), mixed.pointer());
		assertEquals(4, mixed.list.selectedIndex());
		mixed.frames(0, 500);
		assertEquals(0, mixed.list.windowFirst());
		for (int sign : List.of(-1, 1)) {
			@NotNull Fixture outside = new Fixture();
			outside.move(sign * 60, 0, 0);
			outside.move(0, 80, 1);
			assertEquals(4, outside.list.selectedIndex());
			outside.frames(1, 501);
			assertEquals(0, outside.list.windowFirst(), "a real hit in the side deadzone cannot start auto-scroll");
			@NotNull Fixture onEdge = new Fixture();
			onEdge.move(sign * 50, 0, 0);
			onEdge.move(sign * 10, 80, 1); // Filtered X leaves the pointer on the inclusive panel edge.
			assertEquals(sign * 50, onEdge.pointer().x());
			onEdge.frames(1, 201);
			assertEquals(1, onEdge.list.windowFirst());
		}
	}

	@NotNullByDefault
	private enum Stop { HORIZONTAL, CLIPPED_X, INWARD, IN_ROW, WHEEL, CANCEL, REBASE }

	@ParameterizedTest @EnumSource(Stop.class)
	void anyStopWinsOverADueStepAndRequiresAFreshPushWithANewDelay(@NotNull Stop stop) {
		@NotNull Viewport screen = stop == Stop.CLIPPED_X ? new Viewport(1, 201, -0.5, -0.5) : SCREEN;
		@NotNull Fixture f = new Fixture(5, 300, 1, screen);
		f.move(0, 80, 0);
		f.frames(0, 150);
		switch (stop) {
			case HORIZONTAL, CLIPPED_X -> f.move(1, 0, 200);
			case INWARD -> f.move(0, -1, 200); // Still outside.
			case IN_ROW -> f.move(0, -31, 200); // Back in the last row.
			case WHEEL -> assertFalse(f.gesture.wheelRows(0.6));
			case CANCEL -> f.gesture.cancelEdge();
			case REBASE -> f.gesture.rebase();
		}
		f.frames(150, 600);
		assertEquals(0, f.list.windowFirst());
		f.move(0, 20, 600);
		f.frames(600, 750);
		assertEquals(0, f.list.windowFirst(), "no old fractional step survives the stop");
		f.frames(750, 1100);
		assertTrue(f.list.windowFirst() > 0);
		if (stop == Stop.WHEEL) assertTrue(f.gesture.wheelRows(0.4), "edge steps never spend the wheel remainder");
	}

	@Test void oneVisibleRowCanScrollEitherWayButGrowthAtAnEndpointCannotRestartIt() {
		@NotNull Fixture f = new Fixture(1, 2, 1, SCREEN);
		f.move(0, 100, 0);
		f.frames(0, 200);
		assertEquals("k1", f.list.selectedKey());
		f.list.applyBatch(List.of(new Entry("k2", "More", 999, null)));
		f.move(0, 100, 201); // The screen consumed nothing.
		f.frames(200, 700);
		assertEquals("k1", f.list.selectedKey());
		f.move(0, -1, 701);
		f.move(0, 1, 702);
		f.frames(702, 1102);
		assertEquals("k2", f.list.selectedKey());
		f.move(0, -Double.MAX_VALUE, 1103);
		assertEquals("k2", f.list.selectedKey(), "one visible row is still the entire current window");
		f.frames(1103, 1303);
		assertEquals("k1", f.list.selectedKey());
	}

	@Test void noEdgeWithoutAReachableRowAndAtLeastOneUnitOfRoom() {
		for (@NotNull Viewport screen : List.of(new Viewport(201, 201, -0.5, 49), // Last pixel at 50.5.
			new Viewport(201, 201, -0.5, -160), new Viewport(201, 1, -0.5, -0.5))) {
			@NotNull Fixture f = new Fixture(5, 300, 1, screen);
			f.move(0, Double.MAX_VALUE, 0);
			f.frames(0, 500);
			assertEquals(0, f.list.windowFirst());
			assertTrue(f.gesture.wheelRows(1));
			assertEquals(screen.height() == 1 ? 1 : 5, f.list.selectedIndex());
		}
	}

	@Test void onlyStayOpenStopsAfterAnIdleIntervalAndPinnedInputCannotExtendIt() {
		for (boolean staying : List.of(false, true)) {
			@NotNull Fixture f = new Fixture();
			f.move(0, 100, 0);
			for (int ms = 50; ms <= 800; ms += 50) {
				f.move(0, 1, ms);
				f.tick(ms, staying);
			}
			int atLimit = f.list.windowFirst();
			assertTrue(atLimit > 0);
			for (int ms = 850; ms <= 1600; ms += 50) f.tick(ms, staying);
			assertEquals(staying, f.list.windowFirst() == atLimit);
		}
	}

	@Test void automaticStepsAcrossGroupsMarkBothAsBrowsedButCannotConfirmALostKey() {
		@NotNull Fixture f = new Fixture(1, 2, 1, SCREEN);
		f.list.applyProjection(List.of(new Entry(InventoryResourceKind.FLUID, "f", "Fluid", 1, null)),
			Set.of("k1", "f"), Set.of());
		assertTrue(f.list.needsConfirmation());
		f.move(0, 80, 0);
		f.frames(0, 200);
		assertEquals("f", f.list.selectedKey());
		assertTrue(f.list.needsConfirmation());
		f.list.applyBatch(List.of(new Entry("more", "More", 99, null),
			new Entry(InventoryResourceKind.FLUID, "moreFluid", "More Fluid", 99, null)));
		assertEquals(List.of("k1", "more", "f", "moreFluid"), f.list.snapshot().entries().stream().map(Entry::key).toList());
		f.move(0, -80, 201);
		assertEquals("f", f.list.selectedKey());
		assertFalse(f.list.needsConfirmation(), "an actual in-row move can confirm even without changing the key");
	}
}
