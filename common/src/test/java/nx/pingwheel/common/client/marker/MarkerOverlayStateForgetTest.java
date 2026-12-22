package nx.pingwheel.common.client.marker;

import java.lang.reflect.Field;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.phys.Vec3;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.marker.MarkerAnchor;
import nx.pingwheel.common.marker.MarkerSnapshot;
import nx.pingwheel.common.math.ScreenPos;
import nx.pingwheel.common.name.ClientTargetNameStore;
import nx.pingwheel.common.presentation.client.HudProperty;
import nx.pingwheel.common.render.InventoryTrackingRenderer.Line;
import nx.pingwheel.common.render.InventoryTrackingRenderer.MarkerLines;
import nx.pingwheel.common.render.MarkerHudFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class MarkerOverlayStateForgetTest {

	private static final UUID OWNER = new UUID(0L, 1L);

	@Test
	void singleAndBatchRemovalRetirePrimaryGroupsButOnlyPruneCancelledSiblingRows() {
		@NotNull MarkerOverlayState state = MarkerOverlayState.INSTANCE;
		@NotNull ClientMarkerStore store = ClientMarkerFixtures.localStore(1, 100);
		@NotNull ClientConfig config = ClientConfig.HANDLER.getConfig();
		int previousLimit = config.getMaxTargetInfoLines();
		@NotNull String world = "minecraft:overworld";
		@NotNull Target first = new Target.LocationTarget(world, 1, 0, 0);
		@NotNull Target second = new Target.LocationTarget(world, 2, 0, 0);
		@NotNull Target third = new Target.LocationTarget(world, 3, 0, 0);
		// The first primary has no rows itself. Its group's final row can
		// disappear without the body being cancelled.
		for (long id = 1; id <= 8; id++) {
			@NotNull Target target = id <= 4 ? first : id <= 6 ? second : third;
			store.onCreated(new MarkerSnapshot(new MarkerId(id), OWNER, target, "location", "attention",
				new MarkerAnchor(0, 0, 0), 1L, 100L), 0);
		}
		state.clear();
		try {
			state.prepareViews(store, new ClientTargetNameStore(), RegistryAccess.EMPTY, world,
				(@NotNull MarkerId id, @NotNull MarkerView view) -> {
					if (id.value() != 4) view.replacePresentationLabels(List.of(new HudProperty(null, "custom", false, false)));
					view.completeUpdate(Vec3.ZERO, new ScreenPos(30, 40, 1), id.value());
				});
			@NotNull MarkerId primary = new MarkerId(4);
			@NotNull @Unmodifiable Map<@NotNull MarkerId,
				@NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>>> original = state.propertySources();
			assertEquals(Set.of(primary, new MarkerId(6), new MarkerId(8)), original.keySet());
			assertEquals(List.of(3L, 2L, 1L), sourceIds(state, primary));
			state.forgetMarker(new MarkerId(2));
			assertNotSame(original, state.propertySources());
			assertEquals(3, Objects.requireNonNull(original.get(primary)).size());
			assertEquals(List.of(3L, 1L), sourceIds(state, primary));
			assertTrue(state.lookupPresentation(new MarkerId(2), first, world).isEmpty());

			state.forgetMarker(new MarkerId(6));
			assertEquals(Set.of(primary, new MarkerId(8)), state.propertySources().keySet());
			assertTrue(state.lookupPresentation(new MarkerId(5), second, world).isPresent());
			@NotNull @Unmodifiable List<@NotNull MarkerView> beforeBatch = state.renderViews();
			assertEquals(List.of(new MarkerId(8), primary), beforeBatch.stream().map(MarkerView::getId).toList());
			state.forgetMarkers(guardedIds(state, beforeBatch, new MarkerId(1), new MarkerId(8)));
			assertEquals(List.of(beforeBatch.getLast()), state.renderViews());
			assertEquals(Set.of(primary), state.propertySources().keySet());
			assertEquals(List.of(3L), sourceIds(state, primary));
			assertTrue(state.lookupPresentation(new MarkerId(7), third, world).isPresent());

			// Only the sibling's property occupies the slot. Neither the primary
			// nor its inventory snapshot changes between the two GUI captures.
			config.setMaxTargetInfoLines(1);
			@NotNull @Unmodifiable List<@NotNull MarkerView> views = state.renderViews();
			@NotNull Line line = new Line("Stone", 2L, null, null, null, false);
			@NotNull MarkerLines marker = new MarkerLines(primary, first, 30, 40, 1, false,
				List.of(new HudSource<>(primary, views.getFirst().getPingColor(), List.of(line))));
			@NotNull @Unmodifiable List<@NotNull MarkerLines> tracking = List.of(marker);
			@NotNull MarkerHudFrame captured = MarkerHudFrame.capture(tracking);
			assertTrue(captured.usesTracking(tracking));
			assertEquals(1, captured.firstTrackingRow(marker));
			assertTrue(captured.trackingRows(marker).isEmpty());

			state.forgetMarker(new MarkerId(3));
			assertTrue(state.propertySources().isEmpty());
			assertSame(views, state.renderViews());
			assertEquals(List.of(beforeBatch.getLast()), state.renderViews());
			assertFalse(captured.usesTracking(tracking), "the property-only removal invalidates the old allocation");
			@NotNull MarkerHudFrame refreshed = MarkerHudFrame.capture(tracking);
			assertTrue(refreshed.usesTracking(tracking));
			assertEquals(0, refreshed.firstTrackingRow(marker));
			assertEquals(line, refreshed.trackingRows(marker).getFirst().line());
		} finally {
			config.setMaxTargetInfoLines(previousLimit);
			state.clear();
		}
	}

	private static @NotNull @Unmodifiable List<@NotNull Long> sourceIds(@NotNull MarkerOverlayState state, @NotNull MarkerId primary) {
		return Objects.requireNonNull(state.propertySources().get(primary)).stream().map(source -> source.sourceId().value()).toList();
	}

	@Test
	void batchRemovalKeepsBothSurvivorsWithoutIntermediatePublication() throws ReflectiveOperationException {
		MarkerOverlayState state = MarkerOverlayState.INSTANCE;
		state.clear();
		try {
			Fixture first = fixture(1L);
			Fixture second = fixture(2L);
			Fixture third = fixture(3L);
			Fixture fourth = fixture(4L);
			install(state, List.of(first, second, third, fourth));
			List<MarkerView> original = state.renderViews();

			state.forgetMarkers(guardedIds(state, original, first.id(), third.id()));

			List<MarkerView> current = state.renderViews();
			assertEquals(List.of(second.view(), fourth.view()), current);
			assertSame(second.view(), current.get(0));
			assertSame(fourth.view(), current.get(1));
			assertEquals(Set.of(second.id(), fourth.id()), cachedViews(state).keySet());
			assertNotSame(original, current);
			assertEquals(List.of(first.view(), second.view(), third.view(), fourth.view()), original);
			assertThrows(UnsupportedOperationException.class, () -> original.add(first.view()));
			assertThrows(UnsupportedOperationException.class, () -> current.add(first.view()));
		} finally {
			state.clear();
		}
	}

	@Test
	void singleRemovalKeepsOrderAndPublishesOneSnapshot() throws ReflectiveOperationException {
		MarkerOverlayState state = MarkerOverlayState.INSTANCE;
		state.clear();
		try {
			Fixture first = fixture(1L);
			Fixture second = fixture(2L);
			Fixture third = fixture(3L);
			install(state, List.of(first, second, third));
			List<MarkerView> original = state.renderViews();

			state.forgetMarker(second.id());

			List<MarkerView> current = state.renderViews();
			assertEquals(List.of(first.view(), third.view()), current);
			assertSame(first.view(), current.get(0));
			assertSame(third.view(), current.get(1));
			assertEquals(Set.of(first.id(), third.id()), cachedViews(state).keySet());
			assertNotSame(original, current);
			assertEquals(List.of(first.view(), second.view(), third.view()), original);
		} finally {
			state.clear();
		}
	}

	@Test
	void nullSingleRemovalAndEmptyBatchRemainSilentNoOps() throws ReflectiveOperationException {
		MarkerOverlayState state = MarkerOverlayState.INSTANCE;
		state.clear();
		try {
			Fixture first = fixture(1L);
			Fixture second = fixture(2L);
			install(state, List.of(first, second));
			List<MarkerView> original = state.renderViews();
			Set<MarkerId> cachedIds = Set.copyOf(cachedViews(state).keySet());

			state.forgetMarker(null);
			state.forgetMarkers(List.of());

			assertSame(original, state.renderViews());
			assertEquals(cachedIds, cachedViews(state).keySet());
		} finally {
			state.clear();
		}
	}

	/**
	 * Returns the batch ids while asserting both snapshots still match the
	 * ones observed on entry. A per-id fallback publishes before asking for the
	 * next id, so the second access fails; the real batch removes every id first
	 * and publishes once afterwards.
	 */
	private static @NotNull @Unmodifiable List<@NotNull MarkerId> guardedIds(
		@NotNull MarkerOverlayState state,
		@NotNull @Unmodifiable List<@NotNull MarkerView> entrySnapshot,
		@NotNull MarkerId @NotNull @Unmodifiable ... ids
	) {
		@NotNull @Unmodifiable Map<@NotNull MarkerId,
			@NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>>> properties = state.propertySources();
		return new AbstractList<>() {
			@Override
			public @NotNull MarkerId get(int index) {
				assertSame(entrySnapshot, state.renderViews());
				assertSame(properties, state.propertySources());
				return ids[index];
			}

			@Override
			public int size() {
				return ids.length;
			}
		};
	}

	private static void install(MarkerOverlayState state, List<Fixture> fixtures) throws ReflectiveOperationException {
		Map<MarkerId, MarkerView> views = cachedViews(state);
		views.clear();
		List<MarkerView> renderViews = new ArrayList<>(fixtures.size());
		for (Fixture fixture : fixtures) {
			views.put(fixture.id(), fixture.view());
			renderViews.add(fixture.view());
		}
		set(state, "renderViews", List.copyOf(renderViews));
	}

	@SuppressWarnings("unchecked")
	private static Map<MarkerId, MarkerView> cachedViews(MarkerOverlayState state) throws ReflectiveOperationException {
		return (Map<MarkerId, MarkerView>) get(state, "views");
	}

	private static Object get(MarkerOverlayState state, String name) throws ReflectiveOperationException {
		Field field = MarkerOverlayState.class.getDeclaredField(name);
		field.setAccessible(true);
		return Objects.requireNonNull(field.get(state), name);
	}

	private static void set(MarkerOverlayState state, String name, Object value) throws ReflectiveOperationException {
		Field field = MarkerOverlayState.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(state, value);
	}

	private static Fixture fixture(long id) {
		var target = new Target.LocationTarget("minecraft:overworld", 0, 0, 0);
		var snapshot = new MarkerSnapshot(new MarkerId(id), OWNER, target, "block", "attention",
			new MarkerAnchor(0, 0, 0), 1L, 100L);
		return new Fixture(new MarkerId(id), new MarkerView(ClientMarker.withLocalDuration(snapshot, 0L, 1L, 100L)));
	}

	@NotNullByDefault
	private record Fixture(MarkerId id, MarkerView view) {}
}
