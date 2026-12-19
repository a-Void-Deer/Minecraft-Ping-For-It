package nx.pingwheel.common.client.marker;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import nx.pingwheel.common.CommonClient;
import nx.pingwheel.common.client.duration.ClientMarkerDisplayDuration;
import nx.pingwheel.common.core.GameContext;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.domain.EntityLocator;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.interaction.cancel.WorldVector;
import nx.pingwheel.common.marker.MarkerAnchor;
import nx.pingwheel.common.marker.MarkerSnapshot;
import nx.pingwheel.common.math.ScreenPos;
import nx.pingwheel.common.name.ClientTargetNameStore;
import nx.pingwheel.common.presentation.PresentationSection;
import nx.pingwheel.common.presentation.PresentationValue;
import nx.pingwheel.common.presentation.client.PresentationView;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import nx.pingwheel.common.topology.DoubleChestFixture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class MarkerHudPreparationTest {
	private static final String WORLD = "minecraft:overworld";
	private static final Vec3 ANCHOR = new Vec3(1, 2, 3);
	private static final Vec3 LIVE = new Vec3(8, 9, 10);

	@BeforeAll static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test void failedWinnerAndFailedRefreshHideOnlyUnusableSamplesAndPreserveEntityContinuity() {
		var overlay = MarkerOverlayState.INSTANCE;
		var store = new ClientMarkerStore(1, new ObservedServerClock(), snapshot -> ClientMarkerDisplayDuration.customTicks(100));
		var names = new ClientTargetNameStore();
		var winner = snapshot(92, 1, "attention");
		store.onCreated(snapshot(91, 1, "attention"), 0);
		store.onCreated(winner, 0);
		store.onCreated(snapshot(93, 2, "danger"), 0);
		@Unmodifiable List<ClientMarker> original = store.allMarkers();
		overlay.clear();
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			overlay.prepareViews(store, names, RegistryAccess.EMPTY, WORLD, (id, view) ->
				view.completeUpdate(view.entityPosition(ANCHOR, LIVE), new ScreenPos(50, 60, 1), id.value()));
			assertEquals(2, overlay.renderViews().size());
			var other = overlay.renderViews().getFirst();
			var failed = overlay.renderViews().getLast();
			var trusted = new WorldVector(8, 9, 10);
			assertEquals(trusted, overlay.lookupPresentation(winner.id(), winner.target(), WORLD).orElseThrow().position());
			BiConsumer<MarkerId, MarkerView> retry = (id, view) -> {
				if (id.equals(winner.id())) throw new IllegalStateException("private-projection-failure");
				view.completeUpdate(ANCHOR, new ScreenPos(10, 30, 1), id.value());
			};
			for (int i = 0; i < 2; i++) {
				overlay.prepareViews(store, names, RegistryAccess.EMPTY, WORLD, retry);
				assertEquals(List.of(other), overlay.renderViews(), "no stale winner or substitute sibling");
				assertNull(failed.getScreenPos());
				assertTrue(overlay.lookupPresentation(winner.id(), winner.target(), WORLD).isEmpty());
				assertEquals(trusted, overlay.lookupPresentationPosition(winner.id(), winner.target(), WORLD).orElseThrow());
			}
			assertEquals(1, logs.operation("site=marker-hud/prepare").size());
			var event = logs.operation("site=marker-hud/prepare").getFirst();
			assertEquals(Level.WARN, event.getLevel());
			assertTrue(event.getMessage().getFormattedMessage().contains("marker=92"));
			assertTrue(event.getMessage().getFormattedMessage().contains("private-projection-failure"));

			overlay.prepare(null, store, names, null, () -> { throw new NoClassDefFoundError("refresh-sentinel"); });
			assertTrue(overlay.renderViews().isEmpty());
			assertTrue(overlay.lookupPresentation(new MarkerId(93), original.getLast().target(), WORLD).isEmpty());
			assertEquals(trusted, overlay.lookupPresentationPosition(winner.id(), winner.target(), WORLD).orElseThrow());
			assertEquals(1, logs.operation("refresh-sentinel").size());
			overlay.prepareViews(store, names, RegistryAccess.EMPTY, WORLD, (id, view) ->
				view.completeUpdate(view.entityPosition(ANCHOR, null), new ScreenPos(20, 40, 1), id.value()));
			assertEquals(List.of(other, failed), overlay.renderViews());
			assertEquals(trusted, overlay.lookupPresentation(winner.id(), winner.target(), WORLD).orElseThrow().position());
			assertEquals(original, store.allMarkers());
			failed.replacePayload(ClientMarker.withLocalDuration(snapshot(92, 3, "attention"), 0, 1, 100));
			assertTrue(failed.lastPosition().isEmpty());
			assertEquals(ANCHOR, failed.entityPosition(ANCHOR, null));
		} finally {
			overlay.clear();
		}
	}

	@Test void itemAndColorDegradationsAreDetailedTransitionsOnlyAndNeverOverrideAuthorization() {
		var marker = ClientMarker.withLocalDuration(snapshot(94, 1, "unknown-ping"), 0, 1, 100);
		var view = new MarkerView(marker);
		view.replacePresentation(icon("bad id", true));
		try (var normal = new DiagnosticLogCapture()) {
			assertNull(view.itemIcon(true));
			assertEquals(0xFFFFFFFF, view.getPingColor());
			assertTrue(normal.operation("site=marker-hud/").isEmpty());
		}
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertNull(view.itemIcon(false));
			view.replacePresentation(icon("unknown:private", false));
			assertNull(view.itemIcon(true));
			view.replacePresentation(PresentationView.empty());
			assertNull(view.itemIcon(true));
			assertTrue(logs.operation("site=marker-hud/").isEmpty());
			view.replacePresentation(icon("bad id", true));
			for (int i = 0; i < 2; i++) {
				view.replacePayload(marker);
				assertNull(view.itemIcon(true));
				assertEquals(0xFFFFFFFF, view.getPingColor());
			}
			view.replacePresentation(icon("unknown:private", true));
			assertNull(view.itemIcon(true));
			assertNull(view.itemIcon(true));
			view.replacePresentation(icon("minecraft:air", true));
			assertTrue(Objects.requireNonNull(view.itemIcon(true)).isEmpty());
			view.replacePayload(ClientMarker.withLocalDuration(snapshot(94, 1, "danger"), 0, 1, 100));
			view.replacePresentation(icon("minecraft:stick", true));
			for (int i = 0; i < 2; i++) {
				assertSame(Items.STICK, Objects.requireNonNull(view.itemIcon(true)).getItem());
				assertNotEquals(0xFFFFFFFF, view.getPingColor());
			}
			assertEquals(4, logs.operation("site=marker-hud/item").size());
			assertEquals(1, logs.operation("handling=empty-stack").size());
			assertEquals(2, logs.operation("site=marker-hud/color").size());
			assertEquals(1, logs.operation("handling=malformed-id").size());
			assertEquals(1, logs.operation("handling=unknown-id").size());
			assertEquals(1, logs.operation("item=unknown:private").size());
			assertEquals(2, logs.operation("handling=recovered").size());
		}
	}

	@Test void livePointUsesDirectXpLookupAndKeepsRemovalDetectionAndDiagnostics() {
		ExperienceOrb removedOrb = new ExperienceOrb(null, 1.0, 2.0, 3.0, 5);
		removedOrb.setOldPosAndRot();
		int orbId = removedOrb.getId();
		var xpTarget = new Target.EntityTarget(WORLD, EntityLocator.runtimeId(orbId));
		var view = new MarkerView(ClientMarker.withLocalDuration(
			new MarkerSnapshot(new MarkerId(95), new UUID(0, 18), xpTarget,
				"entity", "attention", new MarkerAnchor(1, 2, 3), 0, 100), 0, 1, 100));
		@Nullable Minecraft previousGame = CommonClient.Game;
		Minecraft game = DoubleChestFixture.allocate(Minecraft.class);
		TestLevel level = DoubleChestFixture.allocate(TestLevel.class);
		game.level = level;
		CommonClient.Game = game;

		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertNull(view.livePoint(xpTarget, 0.5F));
			assertEquals(1, logs.operation("handling=entity-absent").size());

			removedOrb.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			level.orb = removedOrb;
			assertNull(view.livePoint(xpTarget, 0.5F));
			assertEquals(1, logs.operation("handling=entity-removed").size());

			ExperienceOrb liveOrb = new ExperienceOrb(null, 2.0, 3.0, 4.0, 5);
			liveOrb.setId(orbId);
			liveOrb.setOldPosAndRot();
			level.orb = liveOrb;
			Vec3 point = Objects.requireNonNull(view.livePoint(xpTarget, 0.5F));
			assertEquals(EntityMarkerPoint.topCenter(liveOrb.getPosition(0.5F),
				liveOrb.getBoundingBox().getYsize()), point);
			assertEquals(1, logs.operation("handling=recovered").size());
		} finally {
			CommonClient.Game = previousGame;
			GameContext.clearRenderEntityLookupCache();
		}
	}

	private static MarkerSnapshot snapshot(long id, long entity, String type) {
		return new MarkerSnapshot(new MarkerId(id), new UUID(0, 18), new Target.EntityTarget(WORLD, new UUID(0, entity)),
			"entity", type, new MarkerAnchor(1, 2, 3), 0, 100);
	}

	private static PresentationView icon(String id, boolean authorized) {
		return new PresentationView(Map.of("minecraft:basic", new PresentationSection("minecraft:basic", 1, Map.of(
			"minecraft:item.icon", new PresentationValue.Flag(authorized), "minecraft:item.id", new PresentationValue.Text(id)), false)));
	}

	@NotNullByDefault
	private static final class TestLevel extends ClientLevel {
		private @Nullable ExperienceOrb orb;

		private TestLevel() {
			super(null, null, null, null, 0, 0, null, null, false, 0);
		}

		@Override
		public @Nullable Entity getEntity(int id) {
			return orb != null && orb.getId() == id ? orb : null;
		}
	}
}
