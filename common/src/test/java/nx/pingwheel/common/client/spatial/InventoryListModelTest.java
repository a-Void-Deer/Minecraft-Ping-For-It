package nx.pingwheel.common.client.spatial;

import java.util.List;
import java.util.Set;

import nx.pingwheel.common.config.InventoryInteractionMode;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic tests for {@link InventoryListModel}. Cases drive explicit
 * discovery batches, selection moves, and wheel deltas, so the assertions
 * describe ordering/selection behavior rather than any renderer or game
 * state. No timestamps, Minecraft classes, or configuration are involved.
 */
@NotNullByDefault
class InventoryListModelTest {
	@Test void mixedGroupsSortOnlyWithinDomainsAndKeepIndependentScrollFreeze() {
		var model = new InventoryListModel(4);
		var item = nx.pingwheel.common.presentation.inventory.InventoryResourceKind.ITEM;
		var fluid = nx.pingwheel.common.presentation.inventory.InventoryResourceKind.FLUID;
		model.open(List.of(new InventoryListModel.Entry(fluid, "f", "fluid", Long.MAX_VALUE, null),
			new InventoryListModel.Entry(item, "i", "item", 2, null)), 0, 0, 0);
		assertEquals(List.of("i", "f"), model.snapshot().entries().stream().map(InventoryListModel.Entry::key).toList());
		model.markScrolled();
		model.applyBatch(List.of(new InventoryListModel.Entry(item, "i2", "item", 99, null),
			new InventoryListModel.Entry(fluid, "f2", "fluid", 1, null)));
		assertEquals(List.of("i", "i2", "f", "f2"), model.snapshot().entries().stream().map(InventoryListModel.Entry::key).toList());
		model.select("f"); model.retainKeys(java.util.Set.of("f", "f2"));
		assertEquals("f", model.selectedKey());
	}

	private static InventoryListModel.Entry entry(String key, long count) {
		return new InventoryListModel.Entry(key, "label-" + key, count, "common");
	}

	private static InventoryListModel.Entry entry(String key, long count, String quality) {
		return new InventoryListModel.Entry(key, "label-" + key, count, quality);
	}

	private static List<String> keys(InventoryListModel model) {
		return model.snapshot().entries().stream().map(InventoryListModel.Entry::key).toList();
	}

	private static InventoryListModel opened(int visibleRows, InventoryListModel.Entry... entries) {
		InventoryListModel model = new InventoryListModel(visibleRows);
		model.open(List.of(entries), 0.0, 0.0, 90.0);
		return model;
	}

	private static InventoryListModel free(int visibleRows, InventoryListModel.Entry... entries) {
		InventoryListModel model = new InventoryListModel(visibleRows, InventoryInteractionMode.FREE);
		model.open(List.of(entries), 0.0, 0.0, 90.0);
		return model;
	}

	private static void assertSelection(InventoryListModel model, @Nullable String key, int index, int windowFirst) {
		assertEquals(key, model.selectedKey());
		assertEquals(index, model.selectedIndex());
		assertEquals(windowFirst, model.windowFirst());
	}

	private static void assertDirection(double bearing, InventoryListModel.Side back, InventoryListModel.Side forward) {
		InventoryListModel.Direction direction = InventoryListModel.directionFor(bearing);
		assertEquals(back, direction.back(), "back side at " + bearing + " degrees");
		assertEquals(forward, direction.forward(), "forward side at " + bearing + " degrees");
	}

	@Test
	void capacityRelayoutKeepsKeyDiscoveryOrderingAndFractionalWheelInput() {
		var model = opened(3, entry("a", 10), entry("b", 9), entry("c", 8), entry("d", 7), entry("e", 6));
		model.select("c");
		model.wheel(0.75f);
		var before = model.snapshot();
		model.setVisibleRows(1);
		assertEquals(before.entries(), model.snapshot().entries());
		assertEquals("c", model.selectedKey());
		assertEquals(2, model.windowFirst(), "the selected key remains visible at the new capacity");
		model.setVisibleRows(5);
		assertEquals(0, model.windowFirst());
		assertEquals(1, model.wheel(0.25f), "resize retains the ordinary-wheel fraction");
		assertEquals("d", model.selectedKey());
		model.applyBatch(List.of(entry("new", 999)));
		assertEquals(List.of("a", "b", "c", "d", "e", "new"), keys(model), "resize never unfreezes discovery ordering");
		assertThrows(IllegalArgumentException.class, () -> model.setVisibleRows(0));
	}

	@Test
	void openSortsByQuantityWithStableFirstSeenTies() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 20), entry("c", 20), entry("d", 5));

		assertEquals(List.of("b", "c", "a", "d"), keys(model));
		assertEquals("b", model.selectedKey());
		assertEquals(0, model.selectedIndex());
	}

	@Test
	void pureQuantityUpdatesNeverReorder() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 20), entry("c", 20), entry("d", 5));

		assertFalse(model.applyBatch(List.of(entry("d", 999), entry("a", 1))));

		assertEquals(List.of("b", "c", "a", "d"), keys(model));
		assertEquals(999, model.snapshot().entries().get(3).count());
		assertEquals(1, model.snapshot().entries().get(2).count());
	}

	@Test
	void newKeyBeforeVerticalScrollResortsAndKeepsSelectionKey() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 20));
		assertEquals("b", model.selectedKey());

		assertTrue(model.applyBatch(List.of(entry("z", 30))));

		assertEquals(List.of("z", "b", "a"), keys(model));
		assertEquals("b", model.selectedKey(), "selection follows its key through the resort");
		assertEquals(1, model.selectedIndex());
	}

	@Test
	void afterVerticalScrollExistingRowsStayFixedAndNewKeysAppendInternallySorted() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 20), entry("c", 30));
		assertEquals(List.of("c", "b", "a"), keys(model));

		model.glide(1);
		assertEquals("b", model.selectedKey());

		assertTrue(model.applyBatch(List.of(entry("d", 5), entry("e", 25), entry("a", 100))));

		assertEquals(List.of("c", "b", "a", "e", "d"), keys(model), "existing positions fixed, new keys sorted then appended");
		assertEquals(100, model.snapshot().entries().get(2).count(), "in-place count update keeps its row");
		assertEquals("b", model.selectedKey());
		assertEquals(1, model.selectedIndex());
	}

	@Test
	void zeroCountRowsAreRetainedAndNeverDeletedWhileOpen() {
		InventoryListModel model = opened(3, entry("a", 5), entry("b", 3));

		assertFalse(model.applyBatch(List.of(entry("a", 0))));

		assertEquals(List.of("a", "b"), keys(model));
		assertEquals(0, model.snapshot().entries().get(0).count());
		assertEquals(2, model.size());
	}

	@Test
	void closeAndReopenSortsFreshlyDiscoveredEntries() {
		InventoryListModel model = opened(3, entry("a", 5), entry("b", 3));
		model.close();
		assertFalse(model.isOpen());
		assertEquals(0, model.size());

		model.open(List.of(entry("a", 1), entry("b", 9)), 0.0, 0.0, 0.0);

		assertTrue(model.isOpen());
		assertEquals(List.of("b", "a"), keys(model));
		assertEquals("b", model.selectedKey());
	}

	@Test
	void selectionMovementAndWindowClamp() {
		InventoryListModel model = new InventoryListModel(5);
		model.open(
			List.of(entry("e0", 10), entry("e1", 9), entry("e2", 8), entry("e3", 7), entry("e4", 6),
				entry("e5", 5), entry("e6", 4), entry("e7", 3), entry("e8", 2), entry("e9", 1)),
			10.0,
			20.0,
			90.0);

		model.select(0);
		assertEquals(0, model.windowFirst());
		model.select(4);
		assertEquals(2, model.windowFirst());
		model.select(7);
		assertEquals(5, model.windowFirst());
		model.select(9);
		assertEquals(5, model.windowFirst(), "window clamps to the last page");
		model.select(999);
		assertEquals(9, model.selectedIndex());
		model.select(-3);
		assertEquals(0, model.selectedIndex());
		assertEquals(0, model.windowFirst());

		InventoryListModel small = opened(5, entry("a", 2), entry("b", 1));
		small.select(1);
		assertEquals(0, small.windowFirst(), "a list shorter than the viewport starts at zero");
	}

	@Test
	void selectByKeyIsStableAndGlideClamps() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 20), entry("c", 30));

		assertTrue(model.select("a"));
		assertEquals(2, model.selectedIndex());
		assertFalse(model.select("missing"));

		assertEquals(0, model.glide(10), "glide cannot move past the list end");
		assertEquals(2, model.selectedIndex());
		assertEquals(-1, model.glide(-1));
		assertEquals(1, model.selectedIndex());
	}

	@Test
	void hugeAttemptedStepsSaturateWithoutOverflowAndReverseImmediately() {
		var model = opened(3, entry("a", 10), entry("b", 9), entry("c", 8), entry("d", 7));
		model.select(1);
		assertEquals(2, model.glide(Integer.MAX_VALUE));
		assertEquals("d", model.selectedKey());
		assertEquals(0, model.glide(Integer.MAX_VALUE));
		assertEquals(-1, model.glide(-1));
		assertEquals("c", model.selectedKey());
		assertEquals(-2, model.glide(Integer.MIN_VALUE));
		assertEquals("a", model.selectedKey());
		assertEquals(1, model.glide(1));
	}

	@Test
	void wheelAccumulatesFractionalRowsAndSuppressesWhileBackHoverFocused() {
		InventoryListModel model = opened(3, entry("e0", 50), entry("e1", 40), entry("e2", 30), entry("e3", 20), entry("e4", 10));

		assertEquals(0, model.wheel(0.4f));
		assertEquals(0, model.selectedIndex());
		assertEquals(1, model.wheel(0.7f));
		assertEquals(1, model.selectedIndex());
		assertEquals(0, model.wheel(-0.5f));
		assertEquals(1, model.selectedIndex());
		assertEquals(-1, model.wheel(-0.6f));
		assertEquals(0, model.selectedIndex());

		model.setBackHoverFocused(true);
		assertEquals(0, model.wheel(10.0f), "wheel is suppressed while Back is hovered");
		assertEquals(0, model.selectedIndex());

		model.setBackHoverFocused(false);
		assertEquals(0, model.wheel(0.9f), "suppressed wheel must not leave a stale remainder");
		assertEquals(1, model.wheel(0.2f));
		assertEquals(1, model.selectedIndex());
	}

	@Test
	void directionForVerticalParentsKeepsBackLeft() {
		assertDirection(0.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);
		assertDirection(2.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);
		assertDirection(358.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);
		assertDirection(180.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);
		assertDirection(178.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);
		assertDirection(182.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);

		assertDirection(90.0, InventoryListModel.Side.RIGHT, InventoryListModel.Side.LEFT);
		assertDirection(10.0, InventoryListModel.Side.RIGHT, InventoryListModel.Side.LEFT);
		assertDirection(177.0, InventoryListModel.Side.RIGHT, InventoryListModel.Side.LEFT);
		assertDirection(270.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);
		assertDirection(183.0, InventoryListModel.Side.LEFT, InventoryListModel.Side.RIGHT);
	}

	@Test
	void statusIsASeparateSetterFromRowData() {
		InventoryListModel model = opened(3, entry("a", 1));
		assertEquals(InventoryListModel.Status.UPDATING, model.status());
		assertEquals(InventoryListModel.Status.UPDATING, model.snapshot().status());

		model.setStatus(InventoryListModel.Status.COMPLETE);

		assertEquals(InventoryListModel.Status.COMPLETE, model.status());
		assertEquals(InventoryListModel.Status.COMPLETE, model.snapshot().status());
		assertEquals(List.of("a"), keys(model), "status changes never touch rows");
	}

	@Test
	void emptyDiscoveryIsALegitimateStateWithoutClientFallback() {
		InventoryListModel model = new InventoryListModel(4);
		model.open(List.of(), 0.0, 0.0, 90.0);

		assertTrue(model.isOpen());
		assertEquals(0, model.size());
		assertEquals(-1, model.selectedIndex());
		assertNull(model.selectedKey());
		assertEquals(0, model.windowFirst());

		assertTrue(model.applyBatch(List.of(entry("a", 1))));
		assertEquals(1, model.size());
		assertEquals("a", model.selectedKey(), "first discovered row becomes selectable after an empty open");
	}

	@Test
	void labelAndQualityUpdateInPlaceWithoutReordering() {
		InventoryListModel model = new InventoryListModel(3);
		model.open(List.of(new InventoryListModel.Entry("a", "first", 5, "rare")), 0.0, 0.0, 90.0);

		model.applyBatch(List.of(new InventoryListModel.Entry("a", "second", 7, "common")));
		assertEquals("second", model.snapshot().entries().get(0).label());
		assertEquals(7, model.snapshot().entries().get(0).count());
		assertEquals("common", model.snapshot().entries().get(0).quality());

		assertTrue(model.updateCount("a", 3));
		assertEquals(3, model.snapshot().entries().get(0).count());
		assertEquals("second", model.snapshot().entries().get(0).label());
		assertFalse(model.updateCount("missing", 1));
	}

	@Test
	void snapshotEntriesAreImmutable() {
		InventoryListModel model = opened(3, entry("a", 1));
		List<InventoryListModel.Entry> snapshot = model.snapshot().entries();

		assertThrows(UnsupportedOperationException.class, () -> snapshot.add(entry("b", 2)));
	}

	@Test
	void newKeyFromABatchIsIndexedOnceAndLaterUpdatesApplyInPlace() {
		InventoryListModel model = opened(3, entry("a", 1));

		assertTrue(model.applyBatch(List.of(entry("b", 2))));
		assertEquals(List.of("b", "a"), keys(model));

		assertFalse(model.applyBatch(List.of(entry("b", 5))), "a later batch updates the discovered key");
		assertEquals(2, model.size(), "no duplicate row is created");
		assertEquals(List.of("b", "a"), keys(model));
		assertEquals(5, model.snapshot().entries().get(0).count());

		assertTrue(model.updateCount("b", 7));
		assertEquals(7, model.snapshot().entries().get(0).count());
		assertTrue(model.select("b"));
		assertEquals("b", model.selectedKey());
	}

	@Test
	void duplicateNewKeysWithinOneBatchCoalesceIntoOneRow() {
		InventoryListModel model = opened(3, entry("a", 1));

		assertTrue(model.applyBatch(List.of(entry("b", 2), entry("b", 9), entry("c", 5))));

		assertEquals(List.of("b", "c", "a"), keys(model), "a duplicate key contributes one row with its last value");
		assertEquals(3, model.size());
		assertTrue(model.select("b"));
		assertTrue(model.updateCount("b", 1));
		assertEquals(1, model.snapshot().entries().get(0).count(), "in-place update works for the coalesced row");
	}

	@Test
	void newlyIndexedKeySelectAndUpdateDoNotDisturbOrder() {
		InventoryListModel model = opened(3, entry("a", 1));

		assertTrue(model.applyBatch(List.of(entry("z", 10), entry("y", 5))));
		assertEquals(List.of("z", "y", "a"), keys(model));

		assertTrue(model.select("y"));
		assertEquals(1, model.selectedIndex());

		assertTrue(model.updateCount("z", 1));
		assertEquals(List.of("z", "y", "a"), keys(model), "count-only updates never reorder");

		assertFalse(model.applyBatch(List.of(entry("z", 2))));
		assertEquals(List.of("z", "y", "a"), keys(model), "a later existing-key batch keeps fixed positions");
		assertEquals("y", model.selectedKey());
	}

	@Test
	void attemptedScrollAtBoundaryFreezesLaterDiscoveryPositions() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 5));
		assertEquals(0, model.glide(-1));
		model.applyBatch(List.of(entry("new", 100)));
		assertEquals(List.of("a", "b", "new"), keys(model), "a deliberate scroll need not change selection to freeze rows");
	}

	@Test
	void fractionalWheelScrollFreezesDiscoveryWithoutNeedingAWholeRow() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 5));
		assertEquals(0, model.wheel(0.25f));
		model.applyBatch(List.of(entry("new", 100)));
		assertEquals(List.of("a", "b", "new"), keys(model));
	}

	@Test
	void translateMovesOnlyFrozenPanelGeometryAndPreservesTheWholeModel() {
		InventoryListModel model = opened(3, entry("a", 10), entry("b", 20), entry("c", 30));
		model.glide(1);
		assertEquals(0, model.wheel(0.25f));
		model.setStatus(InventoryListModel.Status.COMPLETE);
		var before = model.snapshot();

		model.translate(37.5, -18.25);
		var after = model.snapshot();

		assertEquals(before.axisX() + 37.5, after.axisX(), 1e-12);
		assertEquals(before.glideBaseY() - 18.25, after.glideBaseY(), 1e-12);
		assertEquals(before.entries(), after.entries(), "translation never reorders or updates rows");
		assertEquals(before.selectedIndex(), after.selectedIndex());
		assertEquals(before.selectedKey(), after.selectedKey());
		assertEquals(before.windowFirst(), after.windowFirst());
		assertEquals(before.direction(), after.direction());
		assertEquals(before.status(), after.status());

		model.translate(Double.NaN, 1.0);
		model.translate(1.0, Double.POSITIVE_INFINITY);
		assertEquals(after.axisX(), model.snapshot().axisX(), 1e-12, "non-finite deltas are inert");
		assertEquals(after.glideBaseY(), model.snapshot().glideBaseY(), 1e-12);

		assertTrue(model.applyBatch(List.of(entry("d", 5))));
		assertEquals(List.of("c", "b", "a", "d"), keys(model), "the scroll freeze and discovery order survive translation");
		assertEquals(1, model.wheel(0.75f), "the fractional wheel remainder survives translation");
		assertEquals("a", model.selectedKey());
	}

@Test
	void freeOrdinaryHitKeepsFixedWindowAndOnlyFreezesHitGroupDiscovery() {
		InventoryListModel model = free(3, entry("a", 60), entry("b", 50), entry("c", 40),
			entry("d", 30), entry("e", 20), entry("f", 10));
		model.glide(2);
		assertSelection(model, "c", 2, 0);
		model.glide(1);
		assertSelection(model, "d", 3, 1);
		model.select(1);
		assertSelection(model, "b", 1, 1);
		model.select(3);
		assertSelection(model, "d", 3, 1);

		InventoryResourceKind fluid = InventoryResourceKind.FLUID;
		InventoryListModel mixed = free(4, entry("i0", 10), entry("i1", 9),
			new InventoryListModel.Entry(fluid, "f0", "f0", 99, null));
		mixed.select(2);
		assertTrue(mixed.applyBatch(List.of(entry("i2", 999))));
		assertEquals(List.of("i2", "i0", "i1", "f0"), keys(mixed),
			"hitting a fluid row must not freeze item discovery");
		assertSelection(mixed, "f0", 3, 0);
	}

	@Test
	void freeInitializeSelectionSelectsFirstScreenWithoutBrowsing() {
		InventoryListModel model = free(3, entry("a", 10), entry("b", 9), entry("c", 8), entry("d", 7));
		model.initializeSelection(2);
		assertSelection(model, "c", 2, 0);
		assertFalse(model.needsConfirmation());
		model.initializeSelection(-1);
		assertEquals(0, model.selectedIndex());
		model.initializeSelection(99);
		assertEquals(2, model.selectedIndex(), "initialization stays within the first screen");
		model.initializeSelection(1);
		assertTrue(model.applyBatch(List.of(entry("z", 100))));
		assertEquals(List.of("z", "a", "b", "c", "d"), keys(model));
		assertSelection(model, "b", 2, 1);
		assertTrue(model.applyBatch(List.of(entry("y", 200))));
		assertEquals("y", keys(model).getFirst(), "initialization and updates never freeze discovery");
		assertFalse(model.needsConfirmation());
	}

	@Test
	void freeGlideUsesMinimalWindowAndCrossingGroupsFreezesBoth() {
		InventoryResourceKind fluid = InventoryResourceKind.FLUID;
		InventoryListModel model = free(3, entry("i0", 10), entry("i1", 9), entry("i2", 8),
			entry("i3", 7), entry("i4", 6),
			new InventoryListModel.Entry(fluid, "f0", "f0", 5, null),
			new InventoryListModel.Entry(fluid, "f1", "f1", 4, null));
		model.glide(2);
		assertSelection(model, "i2", 2, 0);
		model.glide(1);
		assertSelection(model, "i3", 3, 1);
		model.select(1);
		model.glide(1);
		assertSelection(model, "i2", 2, 1);
		model.glide(3);
		assertSelection(model, "f0", 5, 3);
		model.glide(1);
		assertSelection(model, "f1", 6, 4);
		assertTrue(model.applyBatch(List.of(entry("i9", 999),
			new InventoryListModel.Entry(fluid, "f9", "f9", 999, null))));
		assertEquals(List.of("i0", "i1", "i2", "i3", "i4", "i9", "f0", "f1", "f9"), keys(model),
			"gliding across a group boundary freezes the old and new groups");
		assertSelection(model, "f1", 7, 5);
	}

	@Test
	void freeSessionQualifiedCrossGroupKeysStayDistinct() {
		InventoryResourceKind fluid = InventoryResourceKind.FLUID;
		InventoryListModel model = free(2,
			new InventoryListModel.Entry(InventoryResourceKind.ITEM, "ITEM:x", "item", 10, null),
			new InventoryListModel.Entry(fluid, "FLUID:x", "fluid", 90, null));
		assertEquals(List.of("ITEM:x", "FLUID:x"), keys(model));
		model.glide(1);
		model.retainKeys(Set.of("FLUID:x"));
		assertEquals(List.of("FLUID:x"), keys(model));
		assertSelection(model, "FLUID:x", 0, 0);
		assertFalse(model.needsConfirmation(), "the selected key itself did not disappear");
	}

	@Test
	void restoredFirstMatchesLiteralSlotRestorationAndEmptyBoundaries() {
		assertEquals(0, InventoryListModel.restoredFirst(0, 0, 0, 5));
		assertEquals(0, InventoryListModel.restoredFirst(4, 3, 0, 2));
		assertEquals(0, InventoryListModel.restoredFirst(2, 1, 4, 0));
		assertEquals(10, InventoryListModel.restoredFirst(13, 3, 20, 5));
		assertEquals(4, InventoryListModel.restoredFirst(8, 4, 10, 5));
		assertEquals(5, InventoryListModel.restoredFirst(9, 4, 10, 5));
		assertEquals(8, InventoryListModel.restoredFirst(9, 4, 10, 2));
		assertEquals(0, InventoryListModel.restoredFirst(-5, -3, 4, 3));
		assertEquals(1, InventoryListModel.restoredFirst(999, 999, 4, 3));
		assertEquals(0, InventoryListModel.restoredFirst(1, 1, 3, 5));
	}

	@Test
	void freeCapacityAndRestoreSlotKeepSelectedKeySlot() {
		InventoryListModel model = free(5, entry("k0", 10), entry("k1", 9), entry("k2", 8),
			entry("k3", 7), entry("k4", 6), entry("k5", 5), entry("k6", 4),
			entry("k7", 3), entry("k8", 2), entry("k9", 1));
		model.glide(5);
		model.select(4);
		assertSelection(model, "k4", 4, 1);
		model.setVisibleRows(2);
		assertSelection(model, "k4", 4, 3);
		model.setVisibleRows(5);
		assertSelection(model, "k4", 4, 3);
		model.restoreSlot(2);
		assertEquals(2, model.selectedIndex() - model.windowFirst());
		model.restoreSlot(99);
		assertEquals(0, model.windowFirst());
		model.restoreSlot(-99);
		assertEquals(4, model.windowFirst());
		assertEquals(0, model.selectedIndex() - model.windowFirst());

		InventoryListModel empty = new InventoryListModel(4, InventoryInteractionMode.FREE);
		empty.open(List.of(), 0.0, 0.0, 0.0);
		empty.restoreSlot(3);
		assertEquals(0, empty.windowFirst());
	}

	@Test
	void freeDataUpdatesRestoreSlotWithoutFreezingDiscovery() {
		InventoryListModel model = free(4, entry("a", 10), entry("b", 9), entry("c", 8),
			entry("d", 7), entry("e", 6), entry("f", 5));
		model.initializeSelection(2);
		assertTrue(model.applyBatch(List.of(entry("z", 100))));
		assertEquals(List.of("z", "a", "b", "c", "d", "e", "f"), keys(model));
		assertSelection(model, "c", 3, 1);
		assertTrue(model.applyBatch(List.of(entry("y", 200))));
		assertEquals("y", keys(model).getFirst(), "data updates never freeze discovery");
		assertSelection(model, "c", 4, 2);
		assertFalse(model.needsConfirmation());
		model.markScrolled();
		assertTrue(model.applyBatch(List.of(entry("q", 0))));
		assertEquals("q", keys(model).getLast());
		assertSelection(model, "c", 4, 2);

		InventoryListModel projected = free(3, entry("a", 10), entry("b", 9), entry("c", 8), entry("d", 7));
		projected.applyProjection(List.of(entry("z", 100)), Set.of("a", "b", "c", "d", "z"), Set.of());
		assertEquals(List.of("z", "a", "b", "c", "d"), keys(projected), "projection updates never freeze discovery");
		assertSelection(projected, "a", 1, 1);
	}

	@Test
	void freeProjectionAdjudicatesFinalKeyFallbackAndConfirmation() {
		InventoryListModel model = free(3, entry("a", 60), entry("b", 50), entry("c", 40),
			entry("d", 30), entry("e", 20), entry("f", 10));
		model.glide(2);
		model.applyProjection(List.of(entry("n", 100)), Set.of("a", "b", "d", "e", "f", "n"), Set.of());
		assertEquals(List.of("a", "b", "d", "e", "f", "n"), keys(model));
		assertSelection(model, "d", 2, 0);
		assertTrue(model.needsConfirmation());
		model.select(1);
		model.select("a");
		model.glide(1);
		model.markScrolled();
		model.wheel(0.4f);
		model.wheel(0.6f);
		assertTrue(model.needsConfirmation(), "programmatic selection and scrolling never confirm");
		model.confirmSelection();
		assertFalse(model.needsConfirmation());

		InventoryListModel lostAll = free(3, entry("old-a", 2), entry("old-b", 1));
		lostAll.select(1);
		lostAll.applyProjection(List.of(entry("n1", 10), entry("n2", 5)), Set.of("n1", "n2"), Set.of());
		assertEquals(List.of("n1", "n2"), keys(lostAll));
		assertSelection(lostAll, "n2", 1, 0);
		assertTrue(lostAll.needsConfirmation());

		InventoryListModel reintroduced = free(2, entry("i", 10),
			new InventoryListModel.Entry(InventoryResourceKind.FLUID, "f", "f", 5, null));
		reintroduced.applyProjection(List.of(entry("i2", 20), entry("i", 10)),
			Set.of("i2", "i", "f"), Set.of(InventoryResourceKind.ITEM));
		assertEquals(List.of("i2", "i", "f"), keys(reintroduced));
		assertSelection(reintroduced, "i", 1, 1);
		assertFalse(reintroduced.needsConfirmation());
	}

	@Test
	void freeRetainKeysUsesProjectionRevocationFallbackAndConfirmation() {
		InventoryListModel model = free(3, entry("a", 50), entry("b", 40), entry("c", 30),
			entry("d", 20), entry("e", 10));
		model.glide(1);
		model.retainKeys(Set.of("a", "d", "e"));
		assertEquals(List.of("a", "d", "e"), keys(model));
		assertSelection(model, "d", 1, 0);
		assertEquals(1, model.selectedIndex() - model.windowFirst(), "slot one is preserved in the short window");
		assertTrue(model.needsConfirmation());
	}

	@Test
	void freeConfirmationPersistsThroughEmptyRecoveryAndOnlyExplicitInputConfirms() {
		InventoryListModel model = free(3, entry("a", 30), entry("b", 20), entry("c", 10));
		model.applyProjection(List.of(), Set.of(), Set.of());
		assertTrue(model.isOpen());
		assertSelection(model, null, -1, 0);
		assertTrue(model.needsConfirmation());
		model.confirmSelection();
		assertTrue(model.needsConfirmation(), "an empty list cannot clear confirmation");
		model.applyProjection(List.of(entry("fresh-b", 5), entry("fresh-a", 9)),
			Set.of("fresh-b", "fresh-a"), Set.of());
		assertEquals(List.of("fresh-a", "fresh-b"), keys(model));
		assertSelection(model, "fresh-a", 0, 0);
		assertTrue(model.needsConfirmation(), "empty recovery keeps pending confirmation");
		model.translate(3.0, -2.0);
		assertTrue(model.needsConfirmation(), "translation is not user confirmation");
		model.confirmSelection();
		assertFalse(model.needsConfirmation());

		InventoryListModel initiallyEmpty = new InventoryListModel(3, InventoryInteractionMode.FREE);
		initiallyEmpty.open(List.of(), 0.0, 0.0, 0.0);
		initiallyEmpty.applyBatch(List.of(entry("first", 1)));
		assertSelection(initiallyEmpty, "first", 0, 0);
		assertFalse(initiallyEmpty.needsConfirmation(), "first data after an initially empty open needs none");

		InventoryListModel fallback = free(2, entry("a", 2), entry("b", 1));
		fallback.retainKeys(Set.of("b"));
		assertTrue(fallback.needsConfirmation());
		fallback.applyProjection(List.of(), Set.of(), Set.of());
		fallback.applyBatch(List.of(entry("c", 3)));
		assertTrue(fallback.needsConfirmation(), "a pending fallback survives an empty intermediate list");

		InventoryListModel endpoint = free(5, entry("k0", 10), entry("k1", 5));
		endpoint.applyProjection(List.of(), Set.of("k1"), Set.of());
		assertSelection(endpoint, "k1", 0, 0);
		assertTrue(endpoint.needsConfirmation());
		assertEquals(0, endpoint.glide(1), "the single row endpoint cannot move");
		assertEquals(0, endpoint.wheel(0.75f));
		assertEquals(0, endpoint.wheel(0.25f));
		assertTrue(endpoint.needsConfirmation(), "endpoint glide and wheel alone never clear confirmation");
		endpoint.confirmSelection();
		assertFalse(endpoint.needsConfirmation(), "explicit confirmation works with one row");
	}

	@Test
	void freeWheelAccumulationUsesMinimalWindowAndRejectsNonFiniteInput() {
		InventoryListModel model = free(2, entry("e0", 50), entry("e1", 40), entry("e2", 30),
			entry("e3", 20), entry("e4", 10));
		assertEquals(0, model.wheel(0.25f));
		assertEquals(1, model.wheel(0.75f));
		assertSelection(model, "e1", 1, 0);
		model.setBackHoverFocused(true);
		assertEquals(0, model.wheel(2.0f), "Back focus suppresses wheel without storing remainder");
		model.setBackHoverFocused(false);
		assertEquals(0, model.wheel(0.5f));
		assertEquals(1, model.wheel(0.5f));
		assertSelection(model, "e2", 2, 1);
		assertEquals(0, model.wheel(Float.NaN));
		assertEquals(0, model.wheel(Float.POSITIVE_INFINITY));
		assertEquals(0, model.wheel(0.25f), "non-finite input cannot poison the retained remainder");
		assertEquals(1, model.wheel(0.75f));
		assertSelection(model, "e3", 3, 2);
	}

	@Test
	void freeBoundarySizesNeverDivideByZeroOrSkipHiddenRows() {
		for (int visible : new int[] {1, 5}) {
			for (int count : new int[] {0, 1, 4, 5, 6, 300}) {
				InventoryListModel.Entry[] entries = new InventoryListModel.Entry[count];
				for (int i = 0; i < count; i++) entries[i] = entry("r" + i, count - i);
				InventoryListModel model = free(visible, entries);
				if (count == 0) {
					assertSelection(model, null, -1, 0);
					model.select(10);
					assertNull(model.selectedKey());
					assertEquals(0, model.glide(1));
					assertEquals(0, model.wheel(1.0f));
					continue;
				}
				assertSelection(model, "r0", 0, 0);
				if (count == 1) {
					assertEquals(0, model.glide(1));
					assertSelection(model, "r0", 0, 0);
					continue;
				}
				assertEquals(1, model.glide(1));
				assertEquals(visible == 1 ? 1 : 0, model.windowFirst());
				assertEquals(-1, model.glide(-1), "reversing from row one moves back one row");
				assertSelection(model, "r0", 0, 0);

				int expectedMoved = count - 1;
				assertEquals(expectedMoved, model.glide(Integer.MAX_VALUE));
				assertEquals(count - 1, model.selectedIndex());
				assertEquals(Math.max(0, count - visible), model.windowFirst());
				assertEquals(0, model.glide(Integer.MAX_VALUE));
				assertEquals(-expectedMoved, model.glide(Integer.MIN_VALUE));
				assertSelection(model, "r0", 0, 0);
			}
		}
	}

	@Test
	void resetOfOneGroupLeavesTheOtherGroupDiscoveryFreezeIntact() {
		InventoryResourceKind fluid = InventoryResourceKind.FLUID;
		InventoryListModel model = free(3, entry("i0", 10), entry("i1", 9),
			new InventoryListModel.Entry(fluid, "f0", "f0", 8, null),
			new InventoryListModel.Entry(fluid, "f1", "f1", 7, null));
		model.glide(3);
		assertSelection(model, "f1", 3, 1);

		model.applyProjection(List.of(entry("i0", 10), entry("i1", 9), entry("i2", 100)),
			Set.of("i0", "i1", "i2", "f0", "f1"), Set.of(InventoryResourceKind.ITEM));
		assertEquals(List.of("i2", "i0", "i1", "f0", "f1"), keys(model));
		assertSelection(model, "f1", 4, 2);
		assertFalse(model.needsConfirmation());

		assertTrue(model.applyBatch(List.of(entry("i3", 50),
			new InventoryListModel.Entry(fluid, "f2", "f2", 50, null))));
		assertEquals(List.of("i2", "i3", "i0", "i1", "f0", "f1", "f2"), keys(model),
			"item discovery re-sorts after its reset while fluid remains scrolled and appended");
		assertSelection(model, "f1", 5, 3);
	}

	@Test
	void fullMappingKeepsCenteredWindowFallbackAndNoConfirmation() {
		InventoryListModel model = opened(5, entry("a", 90), entry("b", 80), entry("c", 70),
			entry("d", 60), entry("e", 50), entry("f", 40), entry("g", 30));
		model.select(5);
		assertSelection(model, "f", 5, 2);
		model.glide(1);
		assertSelection(model, "g", 6, 2);
		model.restoreSlot(0);
		assertEquals(2, model.windowFirst(), "slot restoration is a free-mode operation");

		model.select(2);
		model.applyProjection(List.of(), Set.of("a", "b", "d", "e", "f", "g"), Set.of());
		assertSelection(model, "d", 2, 0);
		assertFalse(model.needsConfirmation(), "full mapping keeps its centered fallback without confirmation");
		model.confirmSelection();
		assertFalse(model.needsConfirmation());
	}

	@Test
	void constructorRejectsNonPositiveRowsAndNullMode() {
		assertThrows(IllegalArgumentException.class, () -> new InventoryListModel(0));
		assertThrows(IllegalArgumentException.class, () -> new InventoryListModel(-2));
		assertThrows(IllegalArgumentException.class, () -> new InventoryListModel(0, InventoryInteractionMode.FREE));
		assertThrows(NullPointerException.class, () -> new InventoryListModel(2, null));
	}
}
