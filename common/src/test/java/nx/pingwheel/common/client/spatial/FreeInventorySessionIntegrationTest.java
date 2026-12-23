package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import nx.pingwheel.common.client.spatial.SpatialController.MenuView;
import nx.pingwheel.common.client.spatial.SpatialController.Point;
import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.CapturedTarget;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.ContentFence;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.ContentProjection;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.InventoryGroup;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.InventoryPreview;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.InventoryRow;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.ListGeometry;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession.Property;
import nx.pingwheel.common.config.InventoryInteractionMode;
import nx.pingwheel.common.config.SpatialSelectorSettings;
import nx.pingwheel.common.domain.BlockFace;
import nx.pingwheel.common.domain.PingType;
import nx.pingwheel.common.domain.PingTypeCatalog;
import nx.pingwheel.common.domain.ResolvedTarget;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.domain.TargetTypeCatalog;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import nx.pingwheel.common.presentation.PresentationValue;
import nx.pingwheel.common.presentation.inventory.InventoryFailureReason;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.render.SpatialInventoryView;
import nx.pingwheel.common.render.SpatialInventoryView.Status;

import static org.junit.jupiter.api.Assertions.*;

/** Issue #52: exercise one real selector pointer through Details, list, row menu and release. */
@NotNullByDefault
class FreeInventorySessionIntegrationTest {
	private static final @NotNull CapturedTarget TARGET = new CapturedTarget("ordinary", new ResolvedTarget(
		new Target.BlockTarget("minecraft:overworld", 1, 2, 3, "minecraft:chest"),
		TargetTypeCatalog.builtIn().findById("entity_block").orElseThrow()), Optional.of(BlockFace.NORTH), Optional.empty());
	private static final @NotNull ContentFence FENCE = new ContentFence(31, 42, 53, "ordinary");
	private static final @NotNull PingType ATTENTION = PingTypeCatalog.builtIn().findById("attention").orElseThrow();
	private static final @NotNull PingType REQUEST = PingTypeCatalog.builtIn().findById("request").orElseThrow();
	private static final @NotNull @Unmodifiable List<@NotNull PingType> TYPES = List.of(REQUEST, ATTENTION);
	private static final @NotNull Property LEVEL = new Property("level", "level",
		PresentationPropertyRef.root("pingforit:basic", "pingforit:level"), new PresentationValue.NumberValue(7), List.of(ATTENTION), ATTENTION);
	private static final @NotNull Viewport VIEW = new Viewport(1200, 600, -240, 0);
	// At (240, 0), five rows cover [-45, 55), with centers -35, -15, 5, 25, 45.
	// The asymmetric chrome deliberately puts the pointer above the selected row's center.
	private static final @NotNull ListGeometry PANEL = new ListGeometry(5, 160, 20, 20, 10, 60);

	private static @NotNull SpatialSelectorSettings preferences() {
		@NotNull SpatialSelectorSettings settings = new SpatialSelectorSettings();
		settings.setStroke(60);
		settings.setDeadzone(20);
		settings.setDwellMillis(120);
		settings.setHoverMillis(250);
		settings.setGestureAwarenessEnabled(false);
		settings.setBackGestureAwarenessDisabled(false);
		settings.setContentIntentEnabled(true);
		settings.setShowTrail(true);
		settings.setVirtualPointerSensitivity(BigDecimal.ONE);
		return settings;
	}

	private static @NotNull InventoryRow<@NotNull String> item(@NotNull String key, long count) {
		return new InventoryRow<>(key, key, count, "minecraft:stone", Status.READY, "ref:" + key);
	}

	private static @NotNull @Unmodifiable List<@NotNull InventoryRow<@NotNull String>> items(int count) {
		return IntStream.range(0, count).mapToObj(i -> item("k" + i, 1000L - i)).toList();
	}

	private static @NotNull ContentProjection<@NotNull String> batch(long revision, boolean reset,
		@NotNull @Unmodifiable List<@NotNull InventoryRow<@NotNull String>> rows) {
		return new ContentProjection<>(FENCE, revision, false, Status.READY, List.of(),
			new InventoryPreview<>("inventory", Status.UPDATING, rows, TYPES, REQUEST,
				List.of(new InventoryGroup(InventoryResourceKind.ITEM, "items", Status.UPDATING, TYPES, REQUEST, reset))));
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> open(int count) {
		return open(count, preferences(), PANEL, VIEW);
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> open(int count, @NotNull SpatialSelectorSettings settings,
		@NotNull ListGeometry geometry, @Nullable Viewport viewport) {
		settings.setInventoryInteractionMode(InventoryInteractionMode.FREE);
		return enter(count, settings, geometry, viewport);
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> details(@NotNull ContentProjection<@NotNull String> initial,
		@NotNull SpatialSelectorSettings settings, @NotNull ListGeometry geometry, @Nullable Viewport viewport) {
		@NotNull SpatialSelectorSession<@NotNull String> session = new SpatialSelectorSession<>(TARGET, Map.of(),
			settings.snapshot(), FENCE, (target, fence) -> null, geometry);
		assertTrue(session.open(0));
		if (viewport != null) session.constrainPointer(viewport, 1);
		assertTrue(session.updateContent(initial, 2));
		double sensitivity = settings.getVirtualPointerSensitivity().doubleValue();
		session.moveGui(80 / sensitivity, -80 / sensitivity, 10);
		session.tick(130);
		assertTrue(menu(session).menuId().endsWith(":content"));
		return session;
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> enter(int count, @NotNull SpatialSelectorSettings settings,
		@NotNull ListGeometry geometry, @Nullable Viewport viewport) {
		@NotNull SpatialSelectorSession<@NotNull String> session = details(batch(1, false, items(count)), settings, geometry, viewport);
		double sensitivity = settings.getVirtualPointerSensitivity().doubleValue();
		session.moveGui(160 / sensitivity, 80 / sensitivity, 150);
		session.tick(270);
		assertTrue(session.snapshot().inventory().open());
		assertEquals(240, menu(session).origin().x(), 1e-9);
		assertEquals(0, menu(session).origin().y(), 1e-9);
		return session;
	}

	private static @NotNull MenuView menu(@NotNull SpatialSelectorSession<@NotNull String> session) {
		return session.snapshot().radial().menus().getLast();
	}

	private static void assertRow(@NotNull SpatialSelectorSession<@NotNull String> session, int index, int first,
		@NotNull String key) {
		SpatialSelectorSession.@NotNull Snapshot snapshot = session.snapshot();
		assertEquals(key, snapshot.inventory().selectedKey());
		assertEquals(index, snapshot.inventory().selectedIndex());
		assertEquals(first, snapshot.inventory().windowFirst());
		assertEquals(index, snapshot.inventoryView().selectedIndex());
		assertEquals(first, snapshot.inventoryView().windowFirst());
		assertEquals(key, snapshot.inventoryView().rows().get(index).key());
	}

	private static void assertRelease(@NotNull SpatialSelectorSession<@NotNull String> session, long now,
		@NotNull String reference, @NotNull PingType type) {
		assertEquals(new SelectorIntent.SelectInventory<>(TARGET, FENCE, reference,
			TARGET.resolvedTarget().targetType().defaultPingType(), type), session.releaseIntent(now));
		assertInstanceOf(SelectorIntent.None.class, session.releaseIntent(now + 1));
	}

	@ParameterizedTest @CsvSource({"1, 0", "4, 1", "5, 2", "6, 2", "300, 2"})
	void defaultHoldReleasesTheActualRowUnderThePanelCenter(int count, int expected) {
		@NotNull SpatialSelectorSettings live = preferences(); // No mode override: this is the first-release policy.
		@NotNull SpatialSelectorSession<@NotNull String> session = enter(count, live, PANEL, VIEW);
		live.setInventoryInteractionMode(InventoryInteractionMode.FULL_MAPPING);
		assertEquals(InventoryInteractionMode.FREE, session.snapshot().inventoryView().interactionMode());
		assertEquals(new Point(240, 0), session.snapshot().radial().pointer());
		assertRow(session, expected, 0, "k" + expected);
		assertTrue(session.snapshot().inventoryView().selectedRowCommittable());
		assertRelease(session, 271, "ref:k" + expected, REQUEST);
	}

	@Test void emptyListCannotSubmitOrEnterARow() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(0);
		assertEquals(-1, session.snapshot().inventory().selectedIndex());
		assertNull(session.snapshot().inventory().selectedKey());
		assertEquals(0, session.snapshot().inventory().windowFirst());
		assertFalse(session.snapshot().inventoryView().forwardAvailable());
		assertFalse(session.snapshot().inventoryView().selectedRowCommittable());
		session.moveGui(150, 0, 280);
		assertTrue(menu(session).menuId().endsWith(":inventory"));
		assertInstanceOf(SelectorIntent.None.class, session.releaseIntent(281));
	}

	@Test void firstNonemptyBatchUsesItsFinalMeasurementNotTheEmptyPanelOrAnIntermediateCapacity() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(0);
		session.moveGui(34, 0, 279); // Inside the empty panel. A separate sample avoids the vertical cone.
		session.moveGui(0, 90, 280);
		@NotNull ListGeometry small = new ListGeometry(1, 160, 42, 20, 10, 60);
		session.prepareInventoryGeometry(view -> view.rows().isEmpty() ? small : PANEL,
			row -> new SpatialInventoryView.RowDisplay(Component.literal(row.label())), 281);
		assertEquals(new Point(274, 90), session.snapshot().radial().pointer());
		assertTrue(session.updateContent(batch(2, false, items(20)), 282));
		assertRow(session, 2, 0, "k2");
		assertEquals(new Point(240, 0), session.snapshot().radial().pointer());
		assertFalse(session.snapshot().inventoryView().needsConfirmation());
		assertRelease(session, 283, "ref:k2", REQUEST);

		@NotNull SpatialSelectorSession<@NotNull String> shortList = open(1, preferences(), small, VIEW);
		assertEquals(16, shortList.snapshot().radial().pointer().y(), 1e-9, "the center is in the header, above [6,26)");
		assertRelease(shortList, 271, "ref:k0", REQUEST);
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> firstBatchAfterSideMove(int dx) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(0);
		session.moveGui(dx, 0, 280);
		assertTrue(session.updateContent(batch(2, false, items(8)), 290));
		assertEquals(new Point(240, 0), session.snapshot().radial().pointer());
		return session;
	}

	@ParameterizedTest @ValueSource(ints = {-125, 125})
	void firstBatchRecenteringClearsSideFocusBeforeTheNextVerticalHit(int dx) {
		@NotNull SpatialSelectorSession<@NotNull String> session = firstBatchAfterSideMove(dx);
		assertFalse(session.snapshot().inventoryView().backAffordance().focused());
		session.moveGui(0, 45, 300);
		assertRow(session, 4, 0, "k4");
		assertRelease(session, 301, "ref:k4", REQUEST);
	}

	@Test void forwardTravelBeforeTheFirstBatchCannotCompleteANewStroke() {
		@NotNull SpatialSelectorSession<@NotNull String> session = firstBatchAfterSideMove(125);
		session.moveGui(95, 0, 300); // Only 15 beyond the panel, inside the 20-unit deadzone.
		assertTrue(menu(session).menuId().endsWith(":inventory"));
		session.moveGui(45, 0, 301); // Now the fresh stroke reaches 60 from the edge.
		assertEquals("k2", session.snapshot().inventoryView().retainedRowKey());
	}

	@ParameterizedTest @CsvSource({"false, 537, 4", "true, 537, 4", "false, 536.999999999, 3"})
	void nativeScaleThreeKeepsTheSameHalfOpenRowBoundaryAcrossCallbacks(boolean split, double finalY, int expected) {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setInventoryInteractionMode(InventoryInteractionMode.FREE);
		@NotNull SpatialSelectorSession<@NotNull String> session = details(batch(1, false, items(9)), settings,
			new ListGeometry(9, 160, 35, 22, 15, 60), new Viewport(640, 360, -240, 128));
		session.moveGui(160, -48, 150);
		session.tick(270);
		assertEquals(new Point(240, -128), session.snapshot().radial().pointer());

		// Rows start at -217. Native Y=537 lands exactly on k4's top (-129), not in k3.
		NativeSelectorInput.@NotNull Frame frame = new NativeSelectorInput.Frame(7, 1920, 1080, 640, 360, true, false);
		@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
		input.open();
		input.prime(960, 540, frame);
		if (split) {
			assertTrue(input.onMove(7, 960, 539, frame, 280));
			assertTrue(input.onMove(7, 960, 538, frame, 281));
		}
		assertTrue(input.onMove(7, 960, finalY, frame, 282));
		assertEquals(-129, session.snapshot().radial().pointer().y(), 1e-9);
		assertRow(session, expected, 0, "k" + expected);
		assertRelease(session, 283, "ref:k" + expected, REQUEST);
	}

	@ParameterizedTest @ValueSource(ints = {5, 6, 300})
	void directHitsStayInTheSameWindowAtEveryListLength(int count) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(count);
		SpatialController.@NotNull Snapshot before = session.snapshot().radial();
		session.moveGui(0, -35, 280);
		assertRow(session, 0, 0, "k0");
		for (int i = 1; i <= 4; i++) {
			session.moveGui(0, 9.75, 280 + 3L * i);
			assertRow(session, i - 1, 0, "k" + (i - 1));
			session.moveGui(0, 0.25, 281 + 3L * i);
			assertRow(session, i, 0, "k" + i);
			session.moveGui(0, 10, 282 + 3L * i);
		}
		assertEquals(new Point(240, 45), session.snapshot().radial().pointer());
		session.moveGui(0, 9.75, 300);
		ticks(session, 300, 800);
		assertRow(session, 4, 0, "k4");
		assertEquals(54.75, session.snapshot().radial().pointer().y(), 1e-9);
		assertEquals(before.trail(), session.snapshot().radial().trail());
		session.moveGui(0, -Double.MAX_VALUE, 801);
		assertRow(session, 0, 0, "k0");
		session.moveGui(0, Double.MAX_VALUE, 802);
		assertRow(session, 4, 0, "k4");
		session.moveGui(0, -1, 803);
		assertEquals(298, session.snapshot().radial().pointer().y(), 1e-9, "no overshoot debt at the screen edge");
	}

	@ParameterizedTest @ValueSource(ints = {48, 100})
	void growthAtTheOldEndpointCannotStartScrollingOrDisplaceTheLastVisibleKey(int y) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(5);
		session.moveGui(0, y, 280);
		assertTrue(session.updateContent(batch(2, false, List.of(item("hot", 5000))), 281));
		assertEquals("hot", session.snapshot().inventory().entries().getLast().key());
		ticks(session, 281, 781);
		assertRow(session, 4, 0, "k4");
		assertEquals(new Point(240, y), session.snapshot().radial().pointer());
		assertTrue(session.updateContent(batch(3, true, items(5)), 782));
		assertRow(session, 4, 0, "k4");
		assertEquals(new Point(240, y), session.snapshot().radial().pointer());
		assertFalse(session.snapshot().inventoryView().needsConfirmation());
		assertRelease(session, 783, "ref:k4", REQUEST);
	}

	@Test void discoveryAndAutomaticAlignmentDoNotFreezeSortingButRealInRowTravelDoes() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(2);
		// k0 starts three quarters down [-15,5). After two insertions its row is [5,25).
		assertTrue(session.updateContent(batch(2, false, List.of(item("a", 2000), item("b", 3000))), 280));
		assertRow(session, 2, 0, "k0");
		assertEquals(20, session.snapshot().radial().pointer().y(), 1e-9);
		assertTrue(session.updateContent(batch(3, false, List.of(item("c", 4000))), 281));
		assertRow(session, 3, 0, "k0");
		assertEquals(20, session.snapshot().radial().pointer().y(), 1e-9, "already inside [15,35)");
		assertTrue(session.updateContent(batch(4, false, List.of(item("d", 5000))), 282));
		assertRow(session, 4, 1, "k0");
		session.moveGui(0, 0.25, 283);
		assertTrue(session.updateContent(batch(5, false, List.of(item("e", 6000))), 284));
		assertEquals("e", session.snapshot().inventory().entries().getLast().key());
		assertTrue(session.updateContent(batch(6, false, List.of(item("k0", 0))), 285));
		assertRow(session, 4, 1, "k0");
		assertEquals(0L, session.snapshot().inventoryView().rows().get(4).count());
		assertEquals(20.25, session.snapshot().radial().pointer().y(), 1e-9);
		assertRelease(session, 286, "ref:k0", REQUEST);
	}

	@Test void resizingClampsTheOldSlotAndRestoresTheInRowFractionButPanningNeedsNoCompensation() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(20);
		session.scrollRows(5, 280);
		assertRow(session, 7, 3, "k7");
		session.scrollRows(-1, 281);
		assertRow(session, 6, 3, "k6");
		session.moveGui(0, 19, 282); // Five past unlock: three quarters down slot 3.
		assertEquals(30, session.snapshot().radial().pointer().y(), 1e-9);
		session.updateListGeometry(new ListGeometry(2, 160, 20, 24, 10, 60), 283);
		assertRow(session, 6, 5, "k6");
		assertEquals(23, session.snapshot().radial().pointer().y(), 1e-9, "three quarters down [5,29)");
		long epoch = session.snapshot().radial().trailEpoch();
		session.constrainPointer(new Viewport(1200, 600, -185, -105), 284);
		session.constrainPointer(new Viewport(1200, 600, -310, 80), 285);
		assertEquals(new Point(240, 23), session.snapshot().radial().pointer());
		assertEquals(epoch, session.snapshot().radial().trailEpoch());
		session.moveGui(0, -18.25, 286);
		assertRow(session, 5, 5, "k5");
		assertEquals(4.75, session.snapshot().radial().pointer().y(), 1e-9);
	}

	@ParameterizedTest @CsvSource({"1, 8, 45, 66", "-1, 4, -35, -56"})
	void growingTheWindowReclaimsAnOvershootEvenWhenTheSelectedRowCenterIsUnchanged(
		int direction, int index, int center, int overshoot) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(10);
		session.scrollRows(6, 280);
		if (direction < 0) session.scrollRows(-4, 281); // Same window, opposite edge.
		assertEquals(center, session.snapshot().radial().pointer().y(), 1e-9);
		session.moveGui(0, direction * 35, 282);
		assertRow(session, index, 4, "k" + index);
		assertEquals(overshoot, session.snapshot().radial().pointer().y(), 1e-9);
		// [k4..k8] grows to [k3..k9]. Only the new neighbors cover Y=-56 and Y=66.
		session.updateListGeometry(new ListGeometry(7, 160, 20, 20, 10, 60), 283);
		assertRow(session, index, 3, "k" + index);
		assertEquals(center, session.snapshot().radial().pointer().y(), 1e-9);
		session.moveGui(0, -direction, 284);
		assertEquals(center - direction, session.snapshot().radial().pointer().y(), 1e-9);
		assertRow(session, index, 3, "k" + index);
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void aClippedRowRealignsWhenReachableUnlessRealInputHasTakenOver(boolean moveWhileClipped) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(10);
		session.moveGui(0, 45, 280);
		session.constrainPointer(new Viewport(1200, 200, -240, 99), 281);
		assertEquals(0, session.snapshot().radial().pointer().y(), 1e-9);
		assertRow(session, 4, 0, "k4");
		if (moveWhileClipped) session.moveGui(0, -20, 282);
		session.constrainPointer(VIEW, 283);
		assertRow(session, moveWhileClipped ? 1 : 4, 0, moveWhileClipped ? "k1" : "k4");
		assertEquals(moveWhileClipped ? -20 : 45, session.snapshot().radial().pointer().y(), 1e-9);
	}

	@ParameterizedTest @CsvSource({"0.05, 0.1", "1, 2", "1.37, 2.74", "20, 40"})
	void wheelFractionAndSignedUnlockSurviveResizeAndOnlyTheExcessIsScaled(@NotNull BigDecimal sensitivity, double excess) {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setVirtualPointerSensitivity(sensitivity);
		@NotNull SpatialSelectorSession<@NotNull String> session = open(30, settings, PANEL, VIEW);
		session.moveGui(10 / sensitivity.doubleValue(), 0, 280);
		session.scrollRows(0.6, 281);
		session.updateListGeometry(new ListGeometry(4, 160, 20, 20, 10, 60), 282);
		session.scrollRows(0.4, 283);
		assertRow(session, 3, 0, "k3");
		assertEquals(35, session.snapshot().radial().pointer().y(), 1e-9);
		session.moveGui(0, 10, 284);
		session.moveGui(0, -4, 285);
		session.constrainPointer(new Viewport(900, 300, -240, 0), 286);
		session.updateListGeometry(new ListGeometry(3, 160, 20, 20, 10, 60), 287);
		session.moveGui(0, 7, 288);
		assertEquals(25, session.snapshot().radial().pointer().y(), 1e-9, "13 raw units are still locked");
		session.moveGui(0, 3, 289);
		assertEquals(250, session.snapshot().radial().pointer().x(), 1e-9);
		assertEquals(25 + excess, session.snapshot().radial().pointer().y(), 1e-9);
		assertRow(session, 3, 1, "k3"); // Even 20x cannot jump past the visible edge on this sample.
	}

	@Test void wheelChoiceBeforeProjectionSurvivesFirstLayoutAndASinglePixelViewport() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(9, preferences(), PANEL, null);
		session.scrollRows(20, 280);
		session.constrainPointer(VIEW, 281);
		assertRow(session, 8, 4, "k8");
		assertEquals(45, session.snapshot().radial().pointer().y(), 1e-9);
		session.updateListGeometry(new ListGeometry(1, 160, 20, 20, 10, 60), 282);
		session.constrainPointer(new Viewport(640, 1, -240, -0.5), 283);
		session.scrollRows(-1, 284);
		session.moveGui(0, -Double.MAX_VALUE, 285);
		ticks(session, 285, 785);
		assertEquals(new Point(240, 0), session.snapshot().radial().pointer());
		assertRow(session, 7, 7, "k7");
		session.constrainPointer(VIEW, 786);
		assertEquals(5, session.snapshot().radial().pointer().y(), 1e-9);
		session.moveGui(0, -80, 787);
		ticks(session, 787, 1187);
		assertTrue(session.snapshot().inventory().selectedIndex() < 7, "one visible slot still scrolls with real space above it");
		assertEquals(session.snapshot().inventory().selectedIndex(), session.snapshot().inventoryView().windowFirst());
	}

	private static void ticks(@NotNull SpatialSelectorSession<@NotNull String> session, long after, long through) {
		for (long t = after + 25; t <= through; t += 25) session.tick(t);
	}

	private static @NotNull InventoryRow<@NotNull String> fluid(@NotNull String key, long count) {
		return new InventoryRow<>(InventoryResourceKind.FLUID, key, key, count, "minecraft:water", null, Status.READY, "ref:" + key);
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void anArmedEdgeContinuesAcrossPureAppendButStopsIfTheNextHiddenLaneReorders(boolean reorder) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(5);
		@NotNull @Unmodifiable List<@NotNull InventoryGroup> groups = List.of(
			new InventoryGroup(InventoryResourceKind.ITEM, "items", Status.UPDATING, TYPES, REQUEST, false),
			new InventoryGroup(InventoryResourceKind.FLUID, "fluids", Status.UPDATING, TYPES, REQUEST, false));
		assertTrue(session.updateContent(new ContentProjection<>(FENCE, 2, false, Status.READY, List.of(),
			new InventoryPreview<>("inventory", Status.UPDATING, List.of(fluid("A", 10), fluid("B", 9)), TYPES, REQUEST, groups)), 280));
		assertEquals(List.of("A", "B"), session.snapshot().inventory().entries().stream().skip(5).map(InventoryListModel.Entry::key).toList());
		session.moveGui(0, 100, 300);
		for (long t = 350; t <= 450; t += 50) {
			session.tick(t);
			assertRow(session, 4, 0, "k4");
		}
		// The same five items remain visible. Only the unbrowsed fluid lane changes.
		@NotNull @Unmodifiable List<@NotNull InventoryRow<@NotNull String>> changes = reorder
			? List.of(fluid("B", 11), fluid("C", 8)) : List.of(fluid("C", 8));
		assertTrue(session.updateContent(new ContentProjection<>(FENCE, 3, false, Status.READY, List.of(),
			new InventoryPreview<>("inventory", Status.UPDATING, changes, TYPES, REQUEST, groups)), 451));
		assertEquals(reorder ? List.of("B", "A", "C") : List.of("A", "B", "C"),
			session.snapshot().inventory().entries().stream().skip(5).map(InventoryListModel.Entry::key).toList());
		assertRow(session, 4, 0, "k4");
		session.tick(500);
		if (reorder) {
			ticks(session, 500, 1000);
			assertRow(session, 4, 0, "k4");
		} else {
			assertRow(session, 5, 1, "A"); // Retain the already earned partial step, not a new startup delay.
		}
		assertEquals(new Point(240, 100), session.snapshot().radial().pointer());
	}

	@Test void releaseAndHorizontalInputWinEvenOnTheFirstFrameThatWouldAdvanceTheEdge() {
		@NotNull SpatialSelectorSession<@NotNull String> control = open(30);
		@NotNull SpatialSelectorSession<@NotNull String> crossing = open(30);
		@NotNull SpatialSelectorSession<@NotNull String> releasing = open(30);
		control.moveGui(0, 100, 300);
		crossing.moveGui(0, 100, 300);
		releasing.moveGui(0, 100, 300);
		// Use the same physical trajectory and clock, not a duplicate of the edge rate curve.
		long frame = 325;
		for (; frame <= 1300; frame += 25) {
			control.tick(frame);
			if (control.snapshot().inventory().selectedIndex() != 4) break;
			crossing.tick(frame);
			releasing.tick(frame);
		}
		assertRow(control, 5, 1, "k5");
		assertEquals(new Point(240, 100), control.snapshot().radial().pointer());
		assertRelease(releasing, frame, "ref:k4", REQUEST);
		crossing.refreshContent(frame);
		assertRow(crossing, 4, 0, "k4");
		crossing.moveGui(150, -100, frame);
		crossing.tick(frame);
		assertEquals("k4", crossing.snapshot().inventoryView().retainedRowKey());
		assertEquals(new Point(240, 45), menu(crossing).parentOrigin(), "use the row, not the overshot Y or diagonal endpoint");
		assertEquals(new Point(380, 105), menu(crossing).origin());
		ticks(crossing, frame, frame + 500);
		assertRow(crossing, 4, 0, "k4");
	}

	@Test void theDeadzoneStripStillHitsRowsButCannotCoastAndAFractionalWheelStopsAnActivePush() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(30);
		session.moveGui(100, 0, 280); // 80 to the edge plus exactly 20 of deadzone.
		session.moveGui(0, -15, 281);
		assertRow(session, 1, 0, "k1");
		session.moveGui(0, 115, 282);
		ticks(session, 282, 782);
		assertRow(session, 4, 0, "k4");
		session.moveGui(-100, 0, 783);
		session.moveGui(0, -55, 784);
		session.moveGui(0, 55, 785);
		ticks(session, 785, 885);
		session.scrollRows(-0.5, 886);
		ticks(session, 886, 1386);
		assertRow(session, 4, 0, "k4");
		session.moveGui(0, -75, 1387);
		assertEquals(25, session.snapshot().radial().pointer().y(), 1e-9, "a fraction did not lock Y");
		session.scrollRows(-0.5, 1388);
		assertRow(session, 2, 0, "k2");
	}

	@Test void stayOpenParksOnReleaseBoundsUnattendedBrowsingAndParksAgainOnPress() {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setInventorySelectionStayOpenEnabled(true);
		@NotNull SpatialSelectorSession<@NotNull String> session = open(100, settings, PANEL, VIEW);
		session.moveGui(0, 100, 300);
		ticks(session, 300, 650);
		int held = session.snapshot().inventory().selectedIndex();
		assertTrue(held > 4);
		session.inventoryHoldChanged(true);
		ticks(session, 650, 1150);
		assertRow(session, held, held - 4, "k" + held);
		session.moveGui(0, -55, 1151);
		session.moveGui(0, 55, 1152);
		ticks(session, 1152, 2152);
		int parked = session.snapshot().inventory().selectedIndex();
		assertTrue(parked > held && parked < 99, "a fresh stay-open push scrolls but has not reached the endpoint");
		ticks(session, 2152, 3152);
		assertRow(session, parked, parked - 4, "k" + parked);
		session.moveGui(0, -55, 3153);
		session.moveGui(0, 55, 3154);
		ticks(session, 3154, 3404);
		int pressed = session.snapshot().inventory().selectedIndex();
		assertTrue(pressed > parked);
		session.inventoryHoldChanged(false);
		ticks(session, 3404, 3904);
		assertRow(session, pressed, pressed - 4, "k" + pressed);
		assertRelease(session, 3905, "ref:k" + pressed, REQUEST);
	}

	@ParameterizedTest @CsvSource({"799, false", "800, false", "801, false", "801, true"})
	void stayOpenRestartsEdgeDelayEvenWhenIdleExpiresBetweenFrames(int idleMillis, boolean tickAtExpiry) {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setInventorySelectionStayOpenEnabled(true);
		@NotNull SpatialSelectorSession<@NotNull String> session = open(30, settings, PANEL, VIEW);
		session.inventoryHoldChanged(true);
		long start = 300;
		session.moveGui(0, 80, start); // 25 beyond the bottom of the data rows at Y=55.
		for (long ms = 17; ms <= 799; ms += 17) session.tick(start + ms);
		int before = session.snapshot().inventory().selectedIndex();
		assertTrue(before > 4 && before < 29);

		if (tickAtExpiry) session.tick(start + 800);
		session.moveGui(0, 24, start + idleMillis);
		for (long ms = 816; ms <= 901; ms += 17) {
			session.tick(start + ms);
			if (idleMillis >= 800) assertRow(session, before, before - 4, "k" + before);
		}
		if (idleMillis < 800) assertTrue(session.snapshot().inventory().selectedIndex() > before, "still scrolling before expiry");
		ticks(session, start + 901, start + 1101);
		assertTrue(session.snapshot().inventory().selectedIndex() > before, "the fresh push scrolls after the entry delay");
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void sideIntentFreezesTheSameDiagonalSampleButOnlyBackClearsUnlockAndIgnoresWheel(boolean back) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(20);
		session.scrollRows(1, 280);
		session.moveGui(0, 10, 281);
		int dx = back ? -110 : 110;
		session.moveGui(dx, -80, 282);
		assertEquals(new Point(240 + dx, 25), session.snapshot().radial().pointer());
		assertEquals(!back, session.snapshot().inventoryView().selectedRowCommittable());
		session.moveGui(-dx, 0, 283);
		session.moveGui(0, 6, 284);
		assertEquals(back ? 25 : 27, session.snapshot().radial().pointer().y(), 1e-9);
		session.moveGui(dx, 0, 285);
		session.scrollRows(1.75, 286);
		assertEquals(back ? 3 : 4, session.snapshot().inventory().selectedIndex());
		session.moveGui(-dx, 0, 287);
		session.scrollRows(0.25, 288);
		if (back) assertRow(session, 3, 0, "k3");
		else assertRow(session, 5, 1, "k5");
	}

	@ParameterizedTest
	@CsvSource({"false,false,false", "false,false,true", "false,true,false", "false,true,true",
		"true,false,false", "true,false,true", "true,true,false", "true,true,true"})
	void backShortcutsDwellAndContentIntentHaveIndependentGates(boolean awareness, boolean exception, boolean intent) {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setGestureAwarenessEnabled(awareness);
		settings.setBackGestureAwarenessDisabled(exception);
		settings.setContentIntentEnabled(intent);
		boolean shortcut = awareness && !exception;
		@NotNull SpatialSelectorSession<@NotNull String> retrace = open(10, settings, PANEL, VIEW);
		retrace.moveGui(-150, 0, 280); // 70 actual exterior pixels on the midline.
		assertEquals(shortcut, menu(retrace).menuId().endsWith(":content"));
		if (!shortcut) {
			retrace.tick(529);
			assertTrue(retrace.inventoryPathActive());
			retrace.tick(530);
			assertTrue(menu(retrace).menuId().endsWith(":content"));
		}

		@NotNull SpatialSelectorSession<@NotNull String> turn = open(10, settings, PANEL, VIEW);
		turn.moveGui(0, 45, 280);
		turn.moveGui(-150, 0, 281); // Outside the retrace corridor.
		assertTrue(turn.snapshot().inventoryView().backAffordance().focused());
		turn.moveGui(0, -20, 321);
		assertEquals(shortcut, menu(turn).menuId().endsWith(":content"));
		assertEquals(new Point(90, 45), turn.snapshot().radial().pointer(), "frozen Y is turn evidence, not pointer travel");
		assertInstanceOf(SelectorIntent.None.class, turn.releaseIntent(322));

		@NotNull SpatialSelectorSession<@NotNull String> cross = open(10, settings, PANEL, VIEW);
		cross.moveGui(0, 45, 280);
		cross.moveGui(-150, 0, 281);
		cross.moveGui(300, -80, 321); // One potential Back turn that already reached Forward.
		assertTrue(cross.inventoryPathActive());
		assertRow(cross, 4, 0, "k4");
		if (intent) {
			assertEquals("k4", cross.snapshot().inventoryView().retainedRowKey());
			assertEquals(new Point(240, 45), menu(cross).parentOrigin());
		} else {
			assertTrue(menu(cross).menuId().endsWith(":inventory"));
			assertFalse(cross.snapshot().inventoryView().forwardAvailable());
			assertRelease(cross, 322, "ref:k4", ATTENTION);
		}
	}

	@Test void backFromRowTranslatesOnceKeepsTheWindowAndHeldLatchButResetsLocalGestureState() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(20);
		session.scrollRows(5.75, 280);
		session.moveGui(0, 12, 281);
		session.moveGui(150, 0, 282);
		assertEquals("k7", session.snapshot().inventoryView().retainedRowKey());
		assertEquals(new Point(240, 45), menu(session).parentOrigin());
		session.moveGui(-100, -100, 290);
		assertEquals(new Point(280, 5), session.snapshot().radial().pointer());
		session.tick(540);
		assertEquals(new Point(280, 5), menu(session).origin());
		assertEquals(new Point(280, 50), session.snapshot().radial().pointer());
		assertRow(session, 7, 3, "k7");
		session.scrollRows(0.25, 541);
		session.moveGui(0, -20, 542);
		assertRow(session, 6, 3, "k6");
		assertEquals(new Point(280, 30), session.snapshot().radial().pointer());
		session.moveGui(-150, 0, 543);
		session.tick(793);
		assertTrue(session.inventoryPathActive(), "neither rebase, scrolling nor vertical movement rearms held Back");
		session.moveGui(150, 0, 794);
		session.moveGui(-150, 0, 795);
		session.tick(1045);
		assertFalse(session.inventoryPathActive());
		assertTrue(session.snapshot().inventory().entries().isEmpty());
		assertEquals(new Point(130, 30), menu(session).origin());
		assertEquals(menu(session).origin(), session.snapshot().radial().pointer());
	}

	@Test void clippingThePointerClearsPhysicalTurnEvidenceButNotEarnedBackDwell() {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setGestureAwarenessEnabled(true);
		@NotNull SpatialSelectorSession<@NotNull String> session = open(12, settings, PANEL, VIEW);
		session.moveGui(0, 45, 280);
		session.moveGui(-150, 0, 281);
		assertTrue(session.snapshot().inventoryView().backAffordance().focused());
		session.constrainPointer(new Viewport(1200, 200, -240, 69), 320); // Clip Y to 30, still off the midline.
		assertEquals(new Point(90, 30), session.snapshot().radial().pointer());
		session.moveGui(0, -20, 321);
		session.tick(530);
		assertTrue(session.inventoryPathActive(), "the old corner cannot qualify after a physical discontinuity");
		assertRow(session, 4, 0, "k4");
		session.tick(531);
		assertTrue(menu(session).menuId().endsWith(":content"), "the original stroke still owns the deadline");
	}

	private static @NotNull SpatialSelectorSession<@NotNull String> openInventoryBesideLevel(int entryDy) {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setInventoryInteractionMode(InventoryInteractionMode.FREE);
		@NotNull SpatialSelectorSession<@NotNull String> session = details(new ContentProjection<>(FENCE, 1, false,
			Status.READY, List.of(LEVEL), batch(1, false, items(5)).inventory()), settings, PANEL, VIEW);
		assertEquals(new Point(80, -80), menu(session).origin());
		session.constrainPointer(new Viewport(1000, 700, -80, 80), 140); // Center Details before the entry stroke.
		session.moveGui(300, entryDy, 150);
		session.tick(270);
		assertTrue(session.inventoryPathActive());
		assertEquals(new Point(380, -80 + entryDy), menu(session).origin());
		return session;
	}

	private static void revokeLastInventoryGroup(@NotNull SpatialSelectorSession<@NotNull String> session) {
		@NotNull InventoryFailureReason reason = InventoryFailureReason.SOURCE_UNAVAILABLE;
		@NotNull InventoryPreview<@NotNull String> lost = new InventoryPreview<>("inventory", Status.INVALID, List.of(),
			List.of(), null, List.of(new InventoryGroup(InventoryResourceKind.ITEM, "items", Status.INVALID, TYPES, REQUEST, false)),
			Component.translatable(reason.translationKey()), reason);
		assertTrue(session.updateContent(new ContentProjection<>(FENCE, 2, false, Status.READY, List.of(LEVEL), lost), 292));
		assertTrue(menu(session).menuId().endsWith(":content"));
		assertEquals(new Point(80, -80), menu(session).origin());
		// Both stale pointer scenarios land inside the live property's [285°,45°) sector.
		SpatialController.@NotNull ChoiceView property = menu(session).choices().stream()
			.filter(choice -> choice.label().equals(LEVEL.labelKey())).findFirst().orElseThrow();
		assertNotNull(property.action());
		assertEquals(285, property.startDegrees(), 1e-9);
		assertEquals(120, property.spanDegrees(), 1e-9);
	}

	@ParameterizedTest @CsvSource({"0, 0", "1, 0", "0, -1"})
	void unreachableProgrammaticReturnCannotReleaseThePropertyUnderTheOldListPointer(int horizontalWheel, int freshY) {
		@NotNull SpatialSelectorSession<@NotNull String> session = openInventoryBesideLevel(0);
		session.constrainPointer(new Viewport(1200, 600, -380, 80), 280);
		// Relative to Details, reachable X starts at +60. The entire radius-20 return circle is offscreen.
		session.constrainPointer(new Viewport(480, 600, -380, 80), 281);
		session.moveGui(0, -130, 290);
		session.moveGui(-200, 0, 291);
		assertTrue(session.snapshot().inventoryView().backAffordance().focused());
		assertEquals(new Point(180, -210), session.snapshot().radial().pointer());
		revokeLastInventoryGroup(session);
		if (horizontalWheel != 0) {
			@NotNull NativeSelectorInput input = new NativeSelectorInput(session);
			input.open();
			assertTrue(input.onScroll(7, horizontalWheel, 0, new NativeSelectorInput.Frame(7, 960, 1200, 480, 600, true, false), 292));
		} else session.moveGui(0, freshY, 292);
		if (freshY == 0) assertInstanceOf(SelectorIntent.None.class, session.releaseIntent(292));
		else assertEquals(LEVEL.ref(), assertInstanceOf(SelectorIntent.CreateProperty.class, session.releaseIntent(292)).property().ref());
	}

	@ParameterizedTest @CsvSource({"false, false", "true, false", "false, true", "true, true"})
	void sameFrameClipAfterSuccessfulReturnPlacementCannotSelectAParentProperty(boolean freshInput, boolean restoreViewport) {
		@NotNull SpatialSelectorSession<@NotNull String> session = openInventoryBesideLevel(-260);
		@NotNull Viewport wide = new Viewport(1000, 700, -380, 340);
		session.constrainPointer(wide, 280);
		revokeLastInventoryGroup(session); // Revocation arrives before the resized projection in this frame.
		@Nullable Point placed = session.snapshot().radial().pointer();
		assertNotNull(placed);
		assertEquals(99.3185, placed.x(), 1e-4); // Radius 20 along the 105° inventory sector center.
		assertEquals(-74.8236, placed.y(), 1e-4);
		assertNull(menu(session).focusId());

		session.constrainPointer(new Viewport(480, 300, -380, 340), 292);
		assertEquals(new Point(140, -191), session.snapshot().radial().pointer()); // (+60,-111) from Details.
		if (freshInput) session.moveGui(0, -1, 292);
		if (restoreViewport) {
			session.constrainPointer(wide, 293);
			SpatialController.@NotNull Snapshot restored = session.snapshot().radial();
			assertEquals(freshInput ? new Point(140, -192) : placed, restored.pointer());
			session.constrainPointer(wide, 294);
			assertEquals(restored.pointer(), session.snapshot().radial().pointer());
			assertEquals(restored.trailEpoch(), session.snapshot().radial().trailEpoch(), "do not rebase a settled return twice");
			assertEquals(restored.trailSequence(), session.snapshot().radial().trailSequence(), "projection is not physical travel");
		}
		long releaseAt = restoreViewport ? 294 : 292;
		if (freshInput) {
			assertEquals(LEVEL.ref(), assertInstanceOf(SelectorIntent.CreateProperty.class, session.releaseIntent(releaseAt)).property().ref());
		} else {
			SpatialController.@NotNull Snapshot beforeRelease = session.snapshot().radial();
			assertInstanceOf(SelectorIntent.None.class, session.releaseIntent(releaseAt));
			assertNull(beforeRelease.focusId());
			assertNull(beforeRelease.dwellWindow());
		}
	}

	private static @NotNull ContentProjection<@NotNull String> policy(long revision,
		@NotNull @Unmodifiable List<@NotNull PingType> itemTypes) {
		// A permitted sibling keeps the path available when ITEM loses its last annotation.
		@NotNull InventoryGroup items = new InventoryGroup(InventoryResourceKind.ITEM, "items", Status.READY,
			itemTypes, itemTypes.isEmpty() ? null : itemTypes.getFirst(), false);
		@NotNull InventoryGroup fluids = new InventoryGroup(InventoryResourceKind.FLUID, "fluids", Status.READY,
			List.of(ATTENTION), ATTENTION, false);
		@NotNull InventoryRow<@NotNull String> renewed = new InventoryRow<>("k2", "changed", 0L,
			"minecraft:stone", Status.READY, "renewed:" + revision);
		@NotNull @Unmodifiable List<@NotNull PingType> allowed = itemTypes.contains(REQUEST) ? TYPES : List.of(ATTENTION);
		return new ContentProjection<>(FENCE, revision, false, Status.READY, List.of(),
			new InventoryPreview<>("inventory", Status.READY, List.of(renewed), allowed, allowed.getFirst(), List.of(items, fluids)));
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void rowMenuKeepsItsAnchorThroughReorderAndResizeButRevalidatesItsReferenceAndPermissions(boolean revoke) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(10);
		session.moveGui(150, 0, 280);
		assertEquals(new Point(240, 5), menu(session).parentOrigin());
		assertTrue(session.updateContent(batch(2, false, List.of(item("hot", 5000))), 281));
		assertRow(session, 3, 1, "k2");
		session.updateListGeometry(new ListGeometry(2, 200, 20, 24, 10, 70), 282);
		assertTrue(session.updateContent(policy(3, List.of(ATTENTION)), 283));
		assertRow(session, 3, 2, "k2");
		assertEquals("k2", session.snapshot().inventoryView().retainedRowKey());
		assertEquals(new Point(240, 5), menu(session).parentOrigin());
		assertEquals(new Point(410, 75), menu(session).origin());
		assertEquals(List.of(ATTENTION.displayKey()), menu(session).choices().stream().filter(choice -> !choice.back())
			.map(SpatialController.ChoiceView::label).toList());
		session.moveGui(100, 50, 284); // Away from Back into the one remaining annotation.
		if (!revoke) {
			assertRelease(session, 285, "renewed:3", ATTENTION);
			return;
		}
		assertTrue(session.updateContent(policy(4, List.of()), 285));
		assertTrue(menu(session).menuId().endsWith(":inventory"));
		assertEquals(new Point(240, 0), menu(session).origin(), "programmatic return is not a user translation");
		assertRow(session, 3, 2, "k2");
		assertFalse(session.snapshot().inventoryView().needsConfirmation(), "loss of permission is not loss of identity");
		assertFalse(session.snapshot().inventoryView().selectedRowCommittable());
		assertFalse(session.snapshot().inventoryView().forwardAvailable());
		assertInstanceOf(SelectorIntent.None.class, session.releaseIntent(286));
	}

	@Test void disabledContentIntentDoesNotBorrowAttentionFromAnotherLane() {
		@NotNull SpatialSelectorSettings settings = preferences();
		settings.setContentIntentEnabled(false);
		@NotNull SpatialSelectorSession<@NotNull String> session = open(10, settings, PANEL, VIEW);
		assertTrue(session.snapshot().inventoryView().selectedRowCommittable());
		assertTrue(session.updateContent(policy(2, List.of(REQUEST)), 280));
		assertFalse(session.snapshot().inventoryView().selectedRowCommittable());
		session.moveGui(150, 0, 281);
		assertTrue(menu(session).menuId().endsWith(":inventory"));
		assertInstanceOf(SelectorIntent.None.class, session.releaseIntent(282));
	}

	@Test void aPendingReplacementStopsTheOldEdgeAndOnlyANewVisitRestartsAutomaticSelection() {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(20);
		session.scrollRows(5, 280);
		session.moveGui(0, 69, 281); // Unlock and push beyond the last visible row.
		ticks(session, 281, 381);
		assertRow(session, 7, 3, "k7");
		@NotNull @Unmodifiable List<@NotNull InventoryRow<@NotNull String>> replacement = items(20).stream()
			.map(row -> row.key().equals("k7") ? item("replacement", 993) : row).toList();
		assertTrue(session.updateContent(batch(2, true, replacement), 382));
		assertFalse(session.updateContent(batch(1, true, items(20)), 383));
		ticks(session, 383, 883);
		assertRow(session, 7, 3, "replacement");
		assertTrue(session.snapshot().inventoryView().needsConfirmation());
		session.moveGui(-150, 0, 884);
		session.tick(1134);
		assertFalse(session.inventoryPathActive());
		session.moveGui(160, 0, 1135);
		session.tick(1255);
		assertRow(session, 2, 0, "k2");
		assertEquals(menu(session).origin(), session.snapshot().radial().pointer());
		assertFalse(session.snapshot().inventoryView().needsConfirmation());
		assertRelease(session, 1256, "ref:k2", REQUEST);
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void losingTheEnteredKeyAcrossAnEmptyBatchRequiresAnActualInRowHitBeforeForwardOrRelease(boolean confirm) {
		@NotNull SpatialSelectorSession<@NotNull String> session = open(12);
		session.moveGui(150, 0, 280);
		assertEquals("k2", session.snapshot().inventoryView().retainedRowKey());
		assertTrue(session.updateContent(batch(2, true, List.of()), 281));
		assertTrue(menu(session).menuId().endsWith(":inventory"));
		assertNull(session.snapshot().inventory().selectedKey());
		assertTrue(session.updateContent(batch(3, false, items(12)), 282));
		// Even seeing the old key again in a later batch cannot undo a real disappearance.
		assertTrue(session.snapshot().inventoryView().needsConfirmation());
		assertFalse(session.snapshot().inventoryView().forwardAvailable());
		assertFalse(session.snapshot().inventoryView().selectedRowCommittable());
		session.moveGui(240 - session.snapshot().radial().pointer().x(), 0, 283);
		session.moveGui(150, 40, 284);
		assertTrue(menu(session).menuId().endsWith(":inventory"), "the same diagonal cannot confirm and enter Forward");
		session.moveGui(-150, 0, 285);
		session.moveGui(0, 55 - session.snapshot().radial().pointer().y(), 286);
		assertTrue(session.snapshot().inventoryView().needsConfirmation(), "the lower row boundary belongs to the footer");
		session.moveGui(0, -101, 287); // Saturates above the rows without an in-row endpoint.
		ticks(session, 287, 787);
		assertTrue(session.snapshot().inventoryView().needsConfirmation());
		assertFalse(session.snapshot().inventoryView().selectedRowCommittable());
		if (!confirm) {
			assertInstanceOf(SelectorIntent.None.class, session.releaseIntent(788));
			return;
		}
		session.moveGui(0, 1, 788); // -45 is the inclusive first-row edge, even without an index change.
		assertRow(session, 0, 0, "k0");
		assertFalse(session.snapshot().inventoryView().needsConfirmation());
		assertTrue(session.snapshot().inventoryView().forwardAvailable());
		assertRelease(session, 789, "ref:k0", REQUEST);
	}
}
