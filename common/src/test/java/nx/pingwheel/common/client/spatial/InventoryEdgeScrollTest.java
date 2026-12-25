package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
			this(capacity, count, sensitivity, viewport, BigDecimal.ONE);
		}

		Fixture(int capacity, int count, double sensitivity, @NotNull Viewport viewport, @NotNull BigDecimal multiplier) {
			this.viewport = viewport;
			this.sensitivity = sensitivity;
			list = new InventoryListModel(capacity, InventoryInteractionMode.FREE);
			list.open(IntStream.range(0, count).mapToObj(i -> new Entry("k" + i, "Item", count - i, null)).toList(), 0, 0, 180);
			gesture = new InventoryGesture(list, 24, 50, true, multiplier);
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
			gesture.moveFree(before, pointer(), rawX, panel(), viewport, now);
		}

		boolean tick(long now) {
			int prior = list.selectedIndex(), first = list.windowFirst();
			@NotNull Point held = pointer();
			boolean moved = gesture.tickEdge(held, panel(), viewport, now);
			assertEquals(held, pointer());
			assertEquals(moved, list.selectedIndex() != prior, "only a real change should request a geometry refresh");
			assertEquals(list.selectedIndex() - prior, list.windowFirst() - first, "the selected slot stays at the edge");
			return moved;
		}

		void frames(long from, long through) {
			for (long now = from + 50; now <= through; now += 50) tick(now);
		}
	}

	@Test void delayOnlyCreditsThePartOfAFrameAfterEntryAndAStallCannotCatchUp() {
		@NotNull Fixture f = new Fixture(5, 100, 1, SCREEN);
		f.move(0, Double.MAX_VALUE, 0);
		assertEquals(4, f.list.selectedIndex());
		assertEquals(0, f.list.windowFirst());
		assertFalse(f.tick(99));
		assertFalse(f.tick(125));
		assertFalse(f.tick(149), "the 100th millisecond still belongs to the delay");
		assertTrue(f.tick(150));
		assertFalse(f.tick(150), "a duplicate clock cannot advance");
		assertFalse(f.tick(301), "a gap just over 150 ms discards the push");
		f.frames(301, 901);
		assertEquals(5, f.list.selectedIndex(), "resuming frames cannot rearm an old push");
	}

	@Test void slowFramesCapTheCreditedIntervalAndClockDiscontinuitiesDiscardIt() {
		@NotNull Fixture f = new Fixture();
		f.move(0, 100, 0);
		assertTrue(f.tick(150));
		assertEquals(3, f.list.windowFirst());
		assertTrue(f.tick(300));
		assertEquals(6, f.list.windowFirst(), "exactly 150 ms is valid but only 50 ms count");
		assertFalse(f.tick(299));
		f.frames(300, 800);
		assertEquals(6, f.list.windowFirst());

		f.align(99);
		f.move(0, 1, Long.MIN_VALUE);
		assertFalse(f.tick(Long.MAX_VALUE), "an overflowing subtraction cannot buy a frame");
		f.align(99);
		f.move(0, 1, Long.MAX_VALUE - 120);
		assertFalse(f.tick(Long.MAX_VALUE - 20));
		assertFalse(f.tick(Long.MIN_VALUE + 29), "wrapping forward by 50 ms still breaks the clock");
		assertFalse(f.tick(Long.MIN_VALUE + 79));
	}

	@Test void outwardInputAfterAStallStartsAnotherDelayAndAFrameCannotPrecedeThatInput() {
		@NotNull Fixture f = new Fixture(5, 90, 1, SCREEN);
		f.move(0, 80, 0);
		assertFalse(f.tick(150)); // Half a row.
		f.move(0, 20, 301);
		assertFalse(f.tick(401));
		assertFalse(f.tick(451), "the new push cannot spend the pre-stall fraction");
		assertTrue(f.tick(457));
		f.move(0, -2, 458);
		f.move(0, 1, 459);
		assertFalse(f.tick(559));
		f.move(0, 1, 600);
		assertFalse(f.tick(599));
		f.frames(600, 1200);
		assertEquals(1, f.list.windowFirst(), "the frame clock rewound past the last push");
	}

	@ParameterizedTest @ValueSource(ints = {-1, 1})
	void landingOnTheRowBoundaryIsIdleButAnyRealOvershootStartsAtThePlateau(int sign) {
		@NotNull Fixture f = new Fixture(5, 90, 1, SCREEN);
		if (sign < 0) f.list.glide(Integer.MAX_VALUE);
		int first = f.list.windowFirst();
		f.move(0, sign * 50, 0);
		f.frames(0, 1100);
		assertEquals(first, f.list.windowFirst());
		f.move(0, sign * Math.ulp(50.0), 1100);
		assertEquals(sign * Math.nextUp(50.0), f.pointer().y());
		f.frames(1100, 2200);
		assertEquals(first + sign * 3, f.list.windowFirst());
	}

	@ParameterizedTest
	@CsvSource({"51, 6", "62.5, 6", "65, 8", "70, 12", "81.25, 21", "95, 32", "100, 36"})
	void twoSecondsAtTheQuarterPlateauAndAlongTheEntireRemainingRamp(double y, int expected) {
		// 90 rows: 3 rows/s through y=62.5, 10.5 halfway up the ramp, 18 only at y=100.
		@NotNull Fixture f = new Fixture(5, 90, 1, SCREEN);
		f.move(0, y, 0);
		f.frames(0, 2100);
		assertEquals(expected, f.list.windowFirst());
	}

	@ParameterizedTest
	@CsvSource({"70, 18", "-70, -3", "62.5, 10", "-100, -10", "-130, -18"})
	void theSamePanelHasEightyReachableUnitsAboveAndTwentyBelow(double y, int expected) {
		@NotNull Fixture f = new Fixture(5, 90, 1, new Viewport(201, 201, -0.5, 29.5));
		f.list.glide(45);
		int first = f.list.windowFirst();
		f.move(0, y, 0);
		f.frames(0, 1100);
		assertEquals(expected, f.list.windowFirst() - first);
	}

	@ParameterizedTest
	@CsvSource({"10, 51, 2", "10, 100, 2", "15, 100, 3", "20, 51, 3", "20, 100, 4", "300, 100, 60", "390, 90, 58"})
	void totalDiscoverySetsTheMaximumAndCapsThePlateauOnShortLists(int total, double y, int expected) {
		@NotNull Fixture f = new Fixture(5, total, 1, SCREEN);
		f.move(0, y, 0);
		f.frames(0, 1100);
		assertEquals(expected, f.list.windowFirst());
	}

	@Test void aRepeatingRampRateSettlesTheWholeRowExactlyOnTime() {
		@NotNull Fixture f = new Fixture(5, 20, 1, SCREEN);
		f.move(0, 87.5, 0); // Two thirds of the way from 3 to 4 rows/s.
		f.frames(0, 3050);
		assertFalse(f.tick(3099));
		assertEquals(10, f.list.windowFirst());
		assertTrue(f.tick(3100));
		assertEquals(11, f.list.windowFirst());
	}

	@Test void aPurePanReevaluatesTheReachableDistanceWithoutRescalingEarnedRows() {
		@NotNull Fixture f = new Fixture(5, 90, 1, SCREEN);
		f.move(0, 80, 0);
		assertFalse(f.tick(150)); // Half a row at 10 rows/s.
		@NotNull Viewport panned = new Viewport(201, 201, -0.5, 19.5);
		assertFalse(f.controller.constrainPointer(panned, 150));
		assertEquals(80, f.pointer().y()); // The same pointer now reaches the last pixel at 18 rows/s.
		assertFalse(f.gesture.tickEdge(f.pointer(), f.panel(), panned, 177));
		assertTrue(f.gesture.tickEdge(f.pointer(), f.panel(), panned, 178));
		assertEquals(1, f.list.windowFirst());
	}

	@Test void appendDuringDelayAndDuringAPartialStepUsesTheCurrentCombinedRowCount() {
		@NotNull Fixture f = new Fixture(5, 10, 1, SCREEN);
		f.move(0, 100, 0);
		assertFalse(f.tick(50));
		f.list.applyBatch(IntStream.range(10, 25).mapToObj(i -> new Entry("k" + i, "Item", 99, null)).toList());
		assertFalse(f.tick(100));
		assertFalse(f.tick(150)); // 25 items have earned a quarter row.
		f.list.applyBatch(IntStream.range(0, 50).mapToObj(i -> new Entry(InventoryResourceKind.FLUID, "f" + i,
			"Fluid", 1000, null)).toList());
		assertFalse(f.tick(199));
		assertTrue(f.tick(200), "the 50 new fluid rows raise the next 50 ms to three quarters of a row");
		assertEquals("k5", f.list.selectedKey());
	}

	@ParameterizedTest @ValueSource(ints = {20, 30, 60, 144, 1000})
	void decimalMultiplierScalesBothEndsAndTheRampOnceAtEveryFrameRate(int hz) {
		// Mid-ramp is 12 rows/s before scaling. Two seconds at 1.375x must land exactly on 33.
		@NotNull Fixture ramp = new Fixture(5, 105, 1, SCREEN, new BigDecimal("1.375"));
		@NotNull Fixture slow = new Fixture(5, 300, 1, SCREEN, new BigDecimal("0.05"));
		@NotNull Fixture fast = new Fixture(5, 300, 1, SCREEN, BigDecimal.valueOf(20));
		ramp.move(0, 81.25, 0);
		slow.move(0, 100, 0);
		fast.move(0, 51, 0);
		for (int frame = 1; frame <= 2 * hz; frame++) {
			long now = 100 + Math.round(frame * 1000.0 / hz);
			ramp.tick(now);
			slow.tick(now);
			fast.tick(now);
		}
		assertEquals(33, ramp.list.windowFirst());
		assertEquals(6, slow.list.windowFirst());
		assertEquals(120, fast.list.windowFirst());
	}

	@Test void anOffGridRateJustBelowAWholeStepDoesNotRoundUp() {
		@NotNull Fixture f = new Fixture(5, 300, 1, SCREEN, new BigDecimal("0.33333333333333333333"));
		f.move(0, 100, 0);
		f.frames(0, 1100);
		assertEquals(19, f.list.windowFirst());
		assertTrue(f.tick(1101));
		assertEquals(20, f.list.windowFirst());
	}

	@Test void aLargeListPaysAllWholeRowsInEitherDirectionAndDropsEndpointDebt() {
		@NotNull Fixture f = new Fixture(5, 3003, 1, SCREEN, BigDecimal.valueOf(20));
		f.move(0, Double.MAX_VALUE, 0);
		assertEquals(4, f.list.selectedIndex(), "the fling itself still stops at the visible row");
		assertFalse(f.tick(100));
		assertTrue(f.tick(150));
		assertEquals(600, f.list.windowFirst());
		assertTrue(f.tick(200));
		assertEquals(1201, f.list.windowFirst(), "two 600.6-row frames carry the fractional credit forward");
		f.frames(200, 350);
		assertEquals(2998, f.list.windowFirst());
		assertEquals("k3002", f.list.selectedKey());
		assertFalse(f.tick(400));
		f.move(0, -Double.MAX_VALUE, 400);
		assertEquals(2998, f.list.selectedIndex());
		assertFalse(f.tick(500));
		assertTrue(f.tick(550));
		assertEquals(2398, f.list.windowFirst());
		assertTrue(f.tick(600));
		assertEquals(1797, f.list.windowFirst());
		f.frames(600, 750);
		assertEquals("k0", f.list.selectedKey());
		assertFalse(f.tick(800));
	}

	@ParameterizedTest @ValueSource(doubles = {0.05, 1, 1.37, 20})
	void sensitivityAndCallbackSplittingOnlyAffectHowThePointerGetsThere(double sensitivity) {
		for (int parts : List.of(1, 200)) {
			@NotNull Fixture f = new Fixture(5, 300, sensitivity, new Viewport(201, 1001, -0.5, -0.5));
			f.align(499);
			for (int i = 0; i < parts; i++) f.move(0, 2 / sensitivity / parts, 0);
			assertEquals(500, f.pointer().y());
			assertEquals(4, f.list.selectedIndex());
			f.frames(0, 200);
			assertEquals(10, f.list.selectedIndex(), "one unit of actual travel to full depth is enough at every sensitivity");
		}
		@NotNull Fixture locked = new Fixture(5, 300, sensitivity, SCREEN);
		assertTrue(locked.gesture.wheelRows(4));
		locked.align(40);
		locked.move(0, 10, 1);
		locked.move(0, -6, 2);
		locked.move(0, 12, 3);
		assertEquals(40 + 2 * sensitivity, locked.pointer().y(), 1e-9);
		locked.frames(3, 203);
		assertEquals(sensitivity == 20 ? 6 : 4, locked.list.selectedIndex(), "only the scaled excess can push past the last row");
	}

	@Test void handSpeedReversalAndClippedOvershootDoNotChangeTheRateAtTheSameDepth() {
		for (double start : List.of(0.0, 79.0)) {
			@NotNull Fixture f = new Fixture(5, 90, 1, SCREEN);
			f.align(start);
			f.move(0, 80 - start, 0);
			f.frames(0, 150);
			assertFalse(f.tick(199));
			assertTrue(f.tick(200), "a one-unit push and an eighty-unit swing earn the same first step mid-ramp");
			assertEquals(1, f.list.windowFirst());
		}
		// Exactly one GUI unit beyond the last row is enough to reach full depth.
		@NotNull Viewport clipped = new Viewport(201, 201, -0.5, 48.5);
		for (int age : List.of(1, 1000)) {
			@NotNull Fixture f = new Fixture(5, 300, 1, clipped);
			f.align(25);
			f.move(0, 24, 0);
			f.move(0, Double.MAX_VALUE, age);
			assertEquals(51, f.pointer().y());
			f.frames(age, age + 200);
			assertEquals(10, f.list.selectedIndex());
		}
		@NotNull Fixture reversed = new Fixture(5, 300, 1, clipped);
		reversed.move(0, 49, 0);
		reversed.move(0, -1, 1);
		reversed.move(0, 3, 2);
		reversed.frames(2, 202);
		assertEquals(10, reversed.list.selectedIndex());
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
			@NotNull Fixture onEdge = new Fixture(5, 90, 1, SCREEN);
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
		@NotNull Fixture f = new Fixture(5, 90, 1, screen);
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
		@NotNull Fixture f = new Fixture(1, 2, 1, SCREEN, BigDecimal.valueOf(20));
		f.move(0, 100, 0);
		f.frames(0, 250);
		assertEquals("k1", f.list.selectedKey());
		f.list.applyBatch(List.of(new Entry("k2", "More", 999, null)));
		f.move(0, 100, 251); // The screen consumed nothing.
		f.frames(250, 700);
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

	@Test void onePushContinuesWithoutFurtherMovementUntilTheEndpoint() {
		@NotNull Fixture f = new Fixture(5, 100, 1, SCREEN);
		f.move(0, 100, 0);
		f.frames(0, 800);
		assertEquals(14, f.list.windowFirst());
		f.frames(800, 4800);
		assertEquals(94, f.list.windowFirst());
		assertTrue(f.tick(4850));
		assertEquals("k99", f.list.selectedKey());
		assertFalse(f.tick(4900));
	}

	@Test void aMultiRowGlideAcrossGroupsMarksBothAsBrowsedButCannotConfirmALostKey() {
		@NotNull Fixture f = new Fixture(1, 2, 1, SCREEN, BigDecimal.valueOf(20));
		f.list.retainKeys(Set.of("k1"));
		f.list.applyBatch(IntStream.range(0, 9).mapToObj(i -> new Entry(InventoryResourceKind.FLUID, "f" + i,
			"Fluid", 1, null)).toList());
		assertTrue(f.list.needsConfirmation());
		f.move(0, 80, 0);
		f.frames(0, 150);
		assertEquals("f1", f.list.selectedKey());
		assertTrue(f.list.needsConfirmation());
		f.list.applyBatch(List.of(new Entry("more", "More", 99, null),
			new Entry(InventoryResourceKind.FLUID, "moreFluid", "More Fluid", 99, null)));
		assertEquals(List.of("k1", "more", "f0", "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "moreFluid"),
			f.list.snapshot().entries().stream().map(Entry::key).toList());
		f.move(0, -80, 201);
		assertEquals("f1", f.list.selectedKey());
		assertFalse(f.list.needsConfirmation(), "an actual in-row move can confirm even without changing the key");
	}
}
