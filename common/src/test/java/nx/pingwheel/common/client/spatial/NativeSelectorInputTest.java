package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import nx.pingwheel.common.config.InventoryInteractionMode;
import nx.pingwheel.common.config.SpatialSelectorSettings;
import nx.pingwheel.common.domain.BlockFace;
import nx.pingwheel.common.domain.PingType;
import nx.pingwheel.common.domain.PingTypeCatalog;
import nx.pingwheel.common.domain.ResolvedTarget;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.domain.TargetTypeCatalog;
import nx.pingwheel.common.render.SpatialInventoryView.Status;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class NativeSelectorInputTest {
	private static final class Sink implements NativeSelectorInput.Sink {
		final List<SpatialController.Point> moves = new ArrayList<>();
		final List<Double> rows = new ArrayList<>();
		public void moveGui(double x, double y, long now) { moves.add(new SpatialController.Point(x, y)); }
		public void scrollRows(double delta, long now) { rows.add(delta); }
	}
	private static NativeSelectorInput.Frame frame(int width, int guiWidth, boolean focused, boolean grabbed) {
		return new NativeSelectorInput.Frame(7, width, 800, guiWidth, 400, focused, grabbed);
	}
	private static SpatialSelectorSettings navigationPreferences() {
		var preferences = new SpatialSelectorSettings();
		// Only establish the branch-entry geometry and timing used by these scenarios.
		preferences.setDeadzone(18);
		preferences.setStroke(50);
		preferences.setDwellMillis(120);
		return preferences;
	}

	@Test void nativeOwnershipGatesMovementAndEveryScrollWithoutChangingVanillaCapture() {
		Sink sink = new Sink(); NativeSelectorInput input = new NativeSelectorInput(sink); input.open();
		var owned = frame(1200, 600, true, false);
		input.prime(600, 400, owned); input.onMove(7, 620, 410, owned, 1);
		var handoff = new NativeSelectorInput.Frame(7, 1200, 800, 600, 400, true, false, false);
		assertFalse(input.onMove(7, -4000, 3000, handoff, 2));
		assertFalse(input.onScroll(7, 4, 0, handoff, 3)); assertFalse(input.onScroll(7, 0, 1, handoff, 4));
		input.prime(-4000, 3000, owned); input.onMove(7, -3980, 3010, owned, 5);
		assertEquals(List.of(new SpatialController.Point(10, 5), new SpatialController.Point(10, 5)), sink.moves);
		assertTrue(sink.rows.isEmpty());
	}

	@Test
	void onlyAcceptedSuccessiveWindowPositionsBecomeGuiTravel() {
		Sink sink = new Sink();
		NativeSelectorInput input = new NativeSelectorInput(sink);
		var frame = frame(1200, 600, true, false);
		assertFalse(input.onMove(7, 400, 300, frame, 0));
		input.open();
		assertFalse(input.onMove(8, 900, 900, frame, 1));
		assertTrue(input.onMove(7, 400, 300, frame, 2));
		assertTrue(sink.moves.isEmpty(), "opening/cursor warp primes without travel");
		input.onMove(8, 10000, 10000, frame, 3);
		input.onMove(7, 420, 310, frame, 4);
		assertEquals(List.of(new SpatialController.Point(10, 5)), sink.moves);
	}

	@Test
	void resizeScaleCaptureFocusAndReopenReprimeWithoutPhantomTravel() {
		Sink sink = new Sink();
		NativeSelectorInput input = new NativeSelectorInput(sink);
		input.open();
		input.onMove(7, 100, 100, frame(1000, 500, true, false), 0);
		input.onMove(7, 900, 900, frame(1000, 250, true, false), 1);
		input.onMove(7, 700, 700, frame(1400, 250, true, false), 2);
		input.synchronize(frame(1400, 250, true, true));
		assertFalse(input.onMove(7, 10000, 10000, frame(1400, 250, true, true), 3));
		input.onMove(7, 500, 500, frame(1400, 250, true, false), 4);
		input.synchronize(frame(1400, 250, false, false));
		input.onMove(7, 800, 800, frame(1400, 250, true, false), 5);
		input.release(); input.open();
		input.onMove(7, 900, 900, frame(1400, 250, true, false), 6);
		input.rePrime();
		input.onMove(7, 100, 100, frame(1400, 250, true, false), 7);
		assertTrue(sink.moves.isEmpty());
		input.onMove(7, 114, 108, frame(1400, 250, true, false), 8);
		assertEquals(new SpatialController.Point(2.5, 4), sink.moves.getFirst());
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> mappedSession(@NotNull SpatialSelectorSettings preferences) {
		SpatialSelectorSession.@NotNull CapturedTarget target = new SpatialSelectorSession.CapturedTarget("ordinary", new ResolvedTarget(
			new Target.BlockTarget("minecraft:overworld", 1, 2, 3, "minecraft:chest"),
			TargetTypeCatalog.builtIn().findById("entity_block").orElseThrow()), Optional.of(BlockFace.NORTH), Optional.empty());
		SpatialSelectorSession.@NotNull ContentFence fence = new SpatialSelectorSession.ContentFence(31, 42, 53, "ordinary");
		@NotNull PingType attention = PingTypeCatalog.builtIn().findById("attention").orElseThrow();
		SpatialSelectorSession.@NotNull InventoryPreview<@NotNull String> preview = new SpatialSelectorSession.InventoryPreview<>("inventory", Status.READY,
			List.of(new SpatialSelectorSession.InventoryRow<>("a", "a", 3L, "minecraft:stone", Status.READY, "opaque:a"),
				new SpatialSelectorSession.InventoryRow<>("b", "b", 2L, "minecraft:stone", Status.READY, "opaque:b"),
				new SpatialSelectorSession.InventoryRow<>("c", "c", 1L, "minecraft:stone", Status.READY, "opaque:c")),
			List.of(attention), attention);
		preferences.setInventoryInteractionMode(InventoryInteractionMode.FULL_MAPPING);
		return new SpatialSelectorSession<>(target, Map.of(), preferences.snapshot(), fence,
			(ignored, requestedFence) -> new SpatialSelectorSession.ContentProjection<>(fence, 1, false, Status.READY, List.of(), preview),
			new SpatialSelectorSession.ListGeometry(3, 180, 17, 20, 19, 85));
	}

	@ParameterizedTest @CsvSource({"0, a", "0.25, a", "1, b"})
	void wheelPositionChangesInvalidateTurnsEvenWithoutAYProjection(double rows, @NotNull String key) {
		@NotNull SpatialSelectorSettings preferences = navigationPreferences();
		preferences.setGestureAwarenessEnabled(true);
		preferences.setContentIntentEnabled(true);
		preferences.setVirtualPointerSensitivity(BigDecimal.ONE);
		@NotNull SpatialSelectorSession<@NotNull String> session = mappedSession(preferences);
		session.open(0);
		session.moveGui(100, -100, 1);
		session.tick(121);
		session.moveGui(100, 0, 122);
		session.tick(242);
		assertTrue(session.snapshot().inventory().open());
		assertNull(session.snapshot().viewport());
		NativeSelectorInput.@NotNull Frame frame = frame(1200, 600, true, false);
		@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
		input.open();
		input.prime(600, 400, frame);
		input.onMove(7, 880, 400, frame, 250); // 90 to the edge, 50 to the stroke.
		SpatialController.@NotNull Point corner = java.util.Objects.requireNonNull(session.snapshot().radial().pointer());
		if (rows != 0) assertTrue(input.onScroll(7, 0, -rows, frame, 275));
		assertEquals(corner, session.snapshot().radial().pointer(), "no viewport means no pointer alignment");
		assertEquals(key, session.snapshot().inventory().selectedKey());
		input.onMove(7, 880, 424, frame, 300);
		if (rows != 0) {
			assertFalse(session.isItemActive(), "the old stroke cannot fund a turn after a wheel displacement");
			session.tick(394);
			assertFalse(session.isItemActive(), "even a fractional step inside one row restarts Entry Dwell");
			session.tick(395);
		}
		assertEquals(key, session.snapshot().inventoryView().retainedRowKey());
	}

	@Test
	void ownedGuiScaledNativePositionsMoveListPointerAcrossAbsoluteEndpointsWithoutHandoffTravel() {
		@NotNull SpatialSelectorSettings preferences = navigationPreferences();
		@NotNull SpatialSelectorSession<@NotNull String> session = mappedSession(preferences);
		session.open(0);
		long contentMoveAt = 1L;
		session.moveGui(100, -100, contentMoveAt);
		long contentEnteredAt = contentMoveAt + preferences.getDwellMillis();
		session.tick(contentEnteredAt);
		long inventoryMoveAt = contentEnteredAt + 1L;
		session.moveGui(100, 0, inventoryMoveAt);
		long inventoryEnteredAt = inventoryMoveAt + preferences.getDwellMillis();
		session.tick(inventoryEnteredAt);
		assertTrue(session.snapshot().inventory().open());
		double axis = session.snapshot().radial().pointer().x();
		session.constrainPointer(new SpatialController.Viewport(600, 81, -axis, -0.5), inventoryEnteredAt + 1L);
		var pointer = session.snapshot().radial().pointer(); var trail = session.snapshot().radial().trail();
		var owned = frame(1200, 600, true, false);
		var input = new NativeSelectorInput(session); input.open();
		input.onMove(7, 100, 100, owned, inventoryEnteredAt + 2L); // prime, not input
		input.onMove(8, 100, 10000, owned, inventoryEnteredAt + 3L); // foreign window, not a new baseline
		input.onMove(7, 100, 138, owned, inventoryEnteredAt + 4L); // 38 window px = 19 GUI px, below the absolute first-row boundary
		assertEquals("a", session.snapshot().inventory().selectedKey());
		input.onMove(7, 100, 140, owned, inventoryEnteredAt + 5L);
		assertEquals("b", session.snapshot().inventory().selectedKey());
		var rescaled = new NativeSelectorInput.Frame(7, 1200, 800, 300, 200, true, false);
		input.onMove(7, -4000, -4000, rescaled, inventoryEnteredAt + 6L);
		assertEquals("b", session.snapshot().inventory().selectedKey(), "scale handoff cannot synthesize reverse travel");
		input.onMove(7, -4000, -3840, rescaled, inventoryEnteredAt + 7L); // 160 window px = 40 GUI px
		assertEquals("c", session.snapshot().inventory().selectedKey());
		var unowned = new NativeSelectorInput.Frame(7, 1200, 800, 300, 200, true, false, false);
		assertFalse(input.onMove(7, 5000, 5000, unowned, inventoryEnteredAt + 8L));
		input.onMove(7, 2000, 2000, rescaled, inventoryEnteredAt + 9L);
		assertEquals("c", session.snapshot().inventory().selectedKey());
		input.onMove(7, 2000, 1840, rescaled, inventoryEnteredAt + 10L);
		assertEquals("b", session.snapshot().inventory().selectedKey(), "native reversal moves immediately from the endpoint");
		input.synchronize(new NativeSelectorInput.Frame(7, 1200, 800, 300, 200, false, false));
		input.onMove(7, -1000, -1000, rescaled, inventoryEnteredAt + 11L);
		assertEquals("b", session.snapshot().inventory().selectedKey(), "focus handoff primes without travel");
		assertEquals(pointer.x(), session.snapshot().radial().pointer().x());
		assertEquals(pointer.y() + 20, session.snapshot().radial().pointer().y());
		assertEquals(trail, session.snapshot().radial().trail());
		var intent = assertInstanceOf(SelectorIntent.SelectInventory.class, session.releaseIntent(inventoryEnteredAt + 12L));
		assertEquals("opaque:b", intent.reference());
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> openFreeListAtScaleThree(@NotNull BigDecimal sensitivity,
		int rows, double originY) {
		SpatialSelectorSession.@NotNull CapturedTarget target = new SpatialSelectorSession.CapturedTarget("ordinary", new ResolvedTarget(
			new Target.BlockTarget("minecraft:overworld", 1, 2, 3, "minecraft:chest"),
			TargetTypeCatalog.builtIn().findById("entity_block").orElseThrow()), Optional.of(BlockFace.NORTH), Optional.empty());
		SpatialSelectorSession.@NotNull ContentFence fence = new SpatialSelectorSession.ContentFence(31, 42, 53, "ordinary");
		@NotNull PingType attention = PingTypeCatalog.builtIn().findById("attention").orElseThrow();
		SpatialSelectorSession.@NotNull InventoryPreview<@NotNull String> preview = new SpatialSelectorSession.InventoryPreview<>("inventory", Status.READY,
			IntStream.range(0, rows).mapToObj(i -> new SpatialSelectorSession.InventoryRow<>("k" + i, "k" + i, 100L - i,
				"minecraft:stone", Status.READY, "ref:k" + i)).toList(), List.of(attention), attention);
		@NotNull SpatialSelectorSettings preferences = navigationPreferences();
		preferences.setInventoryInteractionMode(InventoryInteractionMode.FREE);
		preferences.setVirtualPointerSensitivity(sensitivity);
		preferences.setGestureAwarenessEnabled(false);
		@NotNull SpatialSelectorSession<@NotNull String> session = new SpatialSelectorSession<>(target, Map.of(), preferences.snapshot(), fence,
			(ignored, requestedFence) -> new SpatialSelectorSession.ContentProjection<>(fence, 1, false, Status.READY, List.of(), preview),
			new SpatialSelectorSession.ListGeometry(9, 160, 35, 22, 15, 60));
		session.open(0);
		session.constrainPointer(new SpatialController.Viewport(640, 360, -240, -originY), 1);
		double scale = sensitivity.doubleValue();
		session.moveGui(80 / scale, -80 / scale, 10);
		session.tick(130);
		session.moveGui(160 / scale, (originY + 80) / scale, 150);
		session.tick(270);
		assertTrue(session.snapshot().inventory().open());
		assertEquals(new SpatialController.Point(240, originY), session.snapshot().radial().pointer());
		return session;
	}

	@ParameterizedTest @CsvSource({"1, 195, 735", "1, 1, 735", "0.75, 1, 800", "1.95, 1, 640"})
	void nativeThirdsReachAndReleaseTheSameFreeRowAtItsExactTop(@NotNull BigDecimal sensitivity, int step, int endY) {
		@NotNull SpatialSelectorSession<@NotNull String> session = openFreeListAtScaleThree(sensitivity, 9, -128);
		NativeSelectorInput.@NotNull Frame frame = new NativeSelectorInput.Frame(7, 1920, 1080, 640, 360, true, false);
		@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
		input.open();
		input.prime(960, 540, frame);
		for (int y = 540 + step; y <= endY; y += step) assertTrue(input.onMove(7, 960, y, frame, y));
		// The nine 22-pixel rows start at -217, so k7 starts at -63, exactly 65 GUI pixels below entry.
		SpatialSelectorSession.@NotNull Snapshot hit = session.snapshot();
		assertAll(() -> assertEquals(-63.0, hit.radial().pointer().y()),
			() -> assertEquals("k7", hit.inventory().selectedKey()),
			() -> assertEquals("ref:k7", assertInstanceOf(SelectorIntent.SelectInventory.class, session.releaseIntent(endY + 1)).reference()));
	}

	@ParameterizedTest @CsvSource({
		"2, -8, 516, 518, 546, 10, k1",
		"9, -64, 348, 349, 543, 65, k7",
		"3, 0.6666666666666714, 542, 541, 539, -1, k1",
		"3, 1, 543, 542, 540, -1, k1",
		"2, -10, 510, 512, 540, 10, k1",
		"2, -9.999999999999986, 510, 512, 540, 10, k1"})
	void unevenNativeStepsKeepTheExactFreeRowBoundaryAcrossZero(int rows, double originY, int start, int split,
		int end, int travel, @NotNull String key) {
		// With 35/15 header/footer and 22-pixel rows, k1 starts at +10 (two rows) or -1 (three rows).
		NativeSelectorInput.@NotNull Frame frame = new NativeSelectorInput.Frame(7, 1920, 1080, 640, 360, true, false);
		for (boolean divided : List.of(false, true)) {
			@NotNull SpatialSelectorSession<@NotNull String> session = openFreeListAtScaleThree(BigDecimal.ONE, rows, originY);
			@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
			input.open();
			input.prime(960, start, frame);
			if (divided) input.onMove(7, 960, split, frame, 280);
			input.onMove(7, 960, end, frame, 281);
			SpatialSelectorSession.@NotNull Snapshot hit = session.snapshot();
			assertAll(() -> assertEquals(originY + travel, hit.radial().pointer().y()),
				() -> assertEquals(key, hit.inventory().selectedKey()),
				() -> assertEquals("ref:" + key, assertInstanceOf(SelectorIntent.SelectInventory.class, session.releaseIntent(282)).reference()));
		}
	}

	@Test
	void freeSideIntentDoesNotBankSuppressedNativeHeight() {
		@NotNull SpatialSelectorSession<@NotNull String> session = openFreeListAtScaleThree(BigDecimal.ONE, 9, -128);
		NativeSelectorInput.@NotNull Frame frame = new NativeSelectorInput.Frame(7, 1920, 1080, 640, 360, true, false);
		@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
		input.open();
		input.prime(960, 540, frame);
		input.onMove(7, 960, 543, frame, 280);
		input.onMove(7, 1260, 543, frame, 281); // 20 GUI pixels outside the right edge, past the deadzone but short of Forward.
		input.onMove(7, 1260, 663, frame, 282);
		assertEquals(-127.0, session.snapshot().radial().pointer().y());
		input.onMove(7, 960, 663, frame, 283);
		input.onMove(7, 960, 666, frame, 284);
		assertEquals(-126.0, session.snapshot().radial().pointer().y());
	}

	@Test
	void freeReversalDiscardsClippedThirdsAndRescalingDoesNotWidenTheRowBoundary() {
		@NotNull SpatialSelectorSession<@NotNull String> session = openFreeListAtScaleThree(BigDecimal.ONE, 9, -128);
		NativeSelectorInput.@NotNull Frame frame = new NativeSelectorInput.Frame(7, 1920, 1080, 640, 360, true, false);
		@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
		input.open();
		input.prime(960, 540, frame);
		input.onMove(7, 960, 1078, frame, 280); // One native pixel past the bottom.
		assertEquals(51.0, session.snapshot().radial().pointer().y());
		input.onMove(7, 960, 736, frame, 281); // Reverse by 114 GUI pixels from the edge.
		assertEquals(-63.0, session.snapshot().radial().pointer().y());
		assertEquals("k7", session.snapshot().inventory().selectedKey());

		NativeSelectorInput.@NotNull Frame rescaled = new NativeSelectorInput.Frame(7, 1280, 720, 640, 360, true, false);
		input.onMove(7, 640, 100, rescaled, 282);
		assertEquals(-63.0, session.snapshot().radial().pointer().y());
		// The same one-ulp difference is real motion here, not accumulated conversion error.
		input.onMove(7, 640, Math.nextDown(100.0), rescaled, 283);
		assertEquals(Math.nextDown(-63.0), session.snapshot().radial().pointer().y());
		assertEquals("k6", session.snapshot().inventory().selectedKey());
		assertEquals("ref:k6", assertInstanceOf(SelectorIntent.SelectInventory.class, session.releaseIntent(284)).reference());
	}

	@Test
	void fractionalNativeDeltasAccumulateIntoExactlyOneParentReturn() {
		var target = new SpatialSelectorSession.CapturedTarget("ordinary", new ResolvedTarget(
			new Target.BlockTarget("minecraft:overworld", 1, 2, 3, "minecraft:chest"),
			TargetTypeCatalog.builtIn().findById("entity_block").orElseThrow()), Optional.of(BlockFace.NORTH), Optional.empty());
		var fence = new SpatialSelectorSession.ContentFence(31, 42, 53, "ordinary");
		var attention = PingTypeCatalog.builtIn().findById("attention").orElseThrow();
		var preview = new SpatialSelectorSession.InventoryPreview<String>("inventory", Status.READY,
			List.of(new SpatialSelectorSession.InventoryRow<>("a", "a", 3L, "minecraft:stone", Status.READY, "opaque:a")),
			List.of(attention), attention);
		var preferences = navigationPreferences();
		preferences.setGestureAwarenessEnabled(true);
		preferences.setBackGestureAwarenessDisabled(false);
		var session = new SpatialSelectorSession<String>(target, Map.of(), preferences.snapshot(), fence,
			(ignored, requestedFence) -> new SpatialSelectorSession.ContentProjection<>(fence, 1, false, Status.READY,
				List.of(), preview),
			new SpatialSelectorSession.ListGeometry(3, 180, 17, 20, 19, 85));
		session.open(0);
		long contentMoveAt = 1L;
		session.moveGui(200, -200, contentMoveAt);
		long contentEnteredAt = contentMoveAt + preferences.getDwellMillis();
		session.tick(contentEnteredAt);
		assertEquals(2, session.snapshot().radial().menus().size(), "helper precondition: content entered");

		var owned = new NativeSelectorInput.Frame(7, 1200, 800, 600, 400, true, false);
		var input = new NativeSelectorInput(session);
		input.open();
		input.prime(600, 400, owned); // priming the cursor warp contributes no travel
		long nativeMoveAt = contentEnteredAt + 1L;
		for (int windowPixel = 1; windowPixel <= 96; windowPixel++) {
			input.onMove(7, 600 - windowPixel, 400 + windowPixel, owned, nativeMoveAt + windowPixel); // each axis advances half a GUI pixel
		}
		assertEquals(2, session.snapshot().radial().menus().size(), "96 diagonal samples remain below the net return distance");
		long returnedAt = nativeMoveAt + 97L;
		input.onMove(7, 503, 497, owned, returnedAt);

		var returned = session.snapshot().radial();
		assertEquals(1, returned.menus().size(), "fractional native samples accumulate into one return");
		assertEquals(151.5, returned.pointer().x(), 1e-9, "the first diagonal sample crossing the net return distance returns");
		assertEquals(-151.5, returned.pointer().y(), 1e-9);
		for (int windowPixel = 1; windowPixel <= 40; windowPixel++) {
			input.onMove(7, 503 - windowPixel, 497 + windowPixel, owned, returnedAt + windowPixel);
		}
		assertEquals(1, session.snapshot().radial().menus().size(), "further reverse samples cannot pop another level");
	}

	@Test
	void endlessAlternatingGuiCallbacksMoveAndReturnTheSharedListPointerWithoutTrailOrSelectionDrift() {
		SpatialSelectorSession.@NotNull CapturedTarget target = new SpatialSelectorSession.CapturedTarget("ordinary", new ResolvedTarget(
			new Target.BlockTarget("minecraft:overworld", 1, 2, 3, "minecraft:chest"),
			TargetTypeCatalog.builtIn().findById("entity_block").orElseThrow()), Optional.of(BlockFace.NORTH), Optional.empty());
		SpatialSelectorSession.@NotNull ContentFence fence = new SpatialSelectorSession.ContentFence(31, 42, 53, "ordinary");
		@NotNull PingType attention = PingTypeCatalog.builtIn().findById("attention").orElseThrow();
		SpatialSelectorSession.@NotNull InventoryPreview<@NotNull String> preview = new SpatialSelectorSession.InventoryPreview<>("inventory", Status.READY,
			List.of(new SpatialSelectorSession.InventoryRow<>("a", "a", 3L, "minecraft:stone", Status.READY, "opaque:a"),
				new SpatialSelectorSession.InventoryRow<>("b", "b", 2L, "minecraft:stone", Status.READY, "opaque:b")),
			List.of(attention), attention);
		@NotNull SpatialSelectorSettings preferences = navigationPreferences();
		preferences.setInventoryInteractionMode(InventoryInteractionMode.FREE);
		preferences.setVirtualPointerSensitivity(BigDecimal.ONE);
		preferences.setInventoryWheelAcceleration(BigDecimal.ZERO);
		preferences.setGestureAwarenessEnabled(false);
		preferences.setShowTrail(true);
		@NotNull SpatialSelectorSession<@NotNull String> session = new SpatialSelectorSession<>(target, Map.of(), preferences.snapshot(), fence,
			(ignored, requestedFence) -> new SpatialSelectorSession.ContentProjection<>(fence, 1, false, Status.READY, List.of(), preview),
			new SpatialSelectorSession.ListGeometry(3, 180, 17, 20, 19, 85));
		session.open(0);
		long contentMoveAt = 1L;
		session.moveGui(100, -100, contentMoveAt);
		long contentEnteredAt = contentMoveAt + preferences.getDwellMillis();
		session.tick(contentEnteredAt);
		long inventoryMoveAt = contentEnteredAt + 1L;
		session.moveGui(100, 0, inventoryMoveAt);
		long inventoryEnteredAt = inventoryMoveAt + preferences.getDwellMillis();
		session.tick(inventoryEnteredAt);
		assertTrue(session.snapshot().inventory().open());
		NativeSelectorInput.@NotNull Frame owned = frame(1200, 600, true, false);
		session.constrainPointer(new SpatialController.Viewport(owned.guiWidth(), owned.guiHeight(), -200, 100), inventoryEnteredAt + 1);
		SpatialController.@NotNull Snapshot before = session.snapshot().radial();
		assertEquals(new SpatialController.Point(200, -100), before.pointer());
		// Height 17 + 2*20 + 19 = 76: a spans [-121,-101), b spans [-101,-81).
		assertEquals("b", session.snapshot().inventory().selectedKey());
		assertTrue(session.snapshot().inventoryView().selectedRowCommittable());

		@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
		input.open(); input.prime(600, 400, owned);
		long now = inventoryEnteredAt + 1;
		for (int sample = 0; sample < 2 * 2000; sample++) {
			boolean outward = sample % 2 == 0;
			assertTrue(input.onMove(7, outward ? 602 : 600, 400, owned, ++now));
			SpatialSelectorSession.@NotNull Snapshot current = session.snapshot();
			assertEquals(new SpatialController.Point(outward ? 201 : 200, -100), current.radial().pointer());
			assertEquals("b", current.inventory().selectedKey());
			assertEquals(before.trailSequence(), current.radial().trailSequence());
		}

		assertEquals(before.pointer(), session.snapshot().radial().pointer(), "balanced callbacks return to the starting pointer");
		assertEquals(before.trail(), session.snapshot().radial().trail(), "list input appends no trail");
		assertEquals("b", session.snapshot().inventory().selectedKey());
		assertNull(session.snapshot().radial().dwellWindow());
		assertEquals("opaque:b", assertInstanceOf(SelectorIntent.SelectInventory.class, session.releaseIntent(now + 1)).reference());
	}

	@Test
	void scrollNormalizationOccursOnceOnlyWhenOwnedAndDoesNotMovePointer() {
		Sink sink = new Sink();
		NativeSelectorInput input = new NativeSelectorInput(sink);
		var frame = frame(1200, 600, true, false);
		assertFalse(input.onScroll(7, 0, 1, frame, 0));
		input.open();
		input.onMove(7, 20, 20, frame, 0);
		assertFalse(input.onScroll(8, 0, 3, frame, 1));
		assertTrue(input.onScroll(7, 4, 0.5, frame, 2));
		assertTrue(input.onScroll(7, 4, -2, frame, 3));
		input.onMove(7, 20, 20, frame, 4);
		assertEquals(List.of(-0.5, 2.0), sink.rows);
		assertTrue(sink.moves.isEmpty());
		input.release();
		assertFalse(input.onScroll(7, 0, 1, frame, 5));
	}
}
