package nx.pingwheel.common.client.outline;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import nx.pingwheel.common.client.outline.EntityOutlineDiagnosticsTest.CountingSource;
import nx.pingwheel.common.integration.IntegrationDiagnosticCapture;
import nx.pingwheel.common.topology.DoubleChestFixture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static nx.pingwheel.common.client.outline.EntityOutlineDiagnosticsTest.message;
import static nx.pingwheel.common.client.outline.EntityOutlineDiagnosticsTest.select;
import static nx.pingwheel.common.client.outline.EntityOutlineRenderDecision.shouldAppearGlowing;
import static nx.pingwheel.common.client.outline.EntityOutlineRenderDecision.teamColor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class EntityOutlineRenderPathDiagnosticsTest {
	private static final UUID ID = new UUID(0, 1);
	private final CountingMinecraft game = DoubleChestFixture.allocate(CountingMinecraft.class);
	private final CountingEntity entity = new CountingEntity(ID);

	@BeforeAll
	static void bootstrap() { TestEntitySupport.bootStrap(); }

	@AfterEach
	void clear() {
		EntityOutlineState.INSTANCE.clear();
		EntityOutlineFrameState.INSTANCE.clear();
	}

	@Test
	void gateReportsOnlyRelevantChangesAndColorDoesNotQueryTeamFallback() {
		select(5, ID);
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			assertTrue(shouldAppearGlowing(game, entity));
			EntityOutlineFrameState.INSTANCE.markRequestSucceeded(true);
			assertTrue(shouldAppearGlowing(game, entity));
			assertEquals(1, capture.events().size(), "request success alone changes nothing for an unclaimed entity");
			assertTrue(message(capture, 0).contains("ordinary-route-selected"));
			assertEquals(0xFFFFC247, teamColor(entity));
			assertEquals(0xFFFFC247, teamColor(entity));
			assertEquals(0, entity.teamColorReads);
			assertEquals(2, capture.events().size());
			assertTrue(message(capture, 1).contains("color=0xFFFFC247"));

			CountingSource source = new CountingSource("mod:gate", EntityBlockGeometryOutcome.EMPTY);
			try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source)) {
				assertFalse(shouldAppearGlowing(game, entity));
				assertFalse(shouldAppearGlowing(game, entity));
				assertTrue(message(capture, 2).contains("source-claimed-suppressed"));
				EntityOutlineFrameState.INSTANCE.markRequestSucceeded(false);
				assertTrue(shouldAppearGlowing(game, entity));
				assertTrue(message(capture, 3).contains("ordinary-fallback-selected"));
				assertTrue(message(capture, 3).contains("transition=RECOVERY"));
				assertEquals(4, capture.events().size());
				assertEquals(1, source.idReads);
				assertEquals(3, source.probes);
				assertEquals(0, source.attempts);
				assertEquals(5, game.calls);
				assertEquals(7, entity.uuidReads, "one locator read per gate or color call");
			}
		}
	}

	@Test
	void emptySnapshotPreservesVanillaGlowAndColorWithoutLocatorReads() {
		assertFalse(EntityOutlineState.INSTANCE.hasOutlines(), "the snapshot starts empty");
		CountingSource source = new CountingSource("mod:empty", EntityBlockGeometryOutcome.EMPTY);
		try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source);
			 var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			EntityOutlineFrameState.INSTANCE.markRequestSucceeded(true);

			assertFalse(shouldAppearGlowing(game, entity));
			game.glowing = true;
			assertTrue(shouldAppearGlowing(game, entity));
			assertEquals(2, game.calls, "vanilla glowing is consulted exactly once per decision");
			assertEquals(0x123456, teamColor(entity));
			assertEquals(1, entity.teamColorReads, "an empty snapshot keeps the vanilla team color");
			assertEquals(0, entity.uuidReads, "an empty snapshot skips entity identity construction");
			assertEquals(0, source.probes);
			assertEquals(0, source.attempts);
			assertTrue(capture.events().isEmpty());
			assertEquals(0, EntityOutlineDiagnostics.INSTANCE.trackedTargetCount());
		}
	}

	@Test
	void unselectedAndVanillaShortCircuitsNeverProbeOrReport() {
		select(5, ID);
		CountingEntity other = new CountingEntity(new UUID(0, 2));
		CountingSource source = new CountingSource("mod:gate", EntityBlockGeometryOutcome.EMPTY);
		try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source);
			 var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			assertFalse(shouldAppearGlowing(game, other));
			assertEquals(0x123456, teamColor(other));
			assertEquals(1, other.teamColorReads);
			game.glowing = true;
			assertTrue(shouldAppearGlowing(game, entity));
			assertTrue(shouldAppearGlowing(game, entity));
			assertEquals(3, game.calls);
			assertEquals(0, entity.uuidReads);
			assertEquals(0, source.probes);
			assertTrue(capture.events().isEmpty());
			assertEquals(0, EntityOutlineDiagnostics.INSTANCE.trackedTargetCount());
		}
	}

	@Test
	void pipelineReportsOnlySkippedWinnersAndTheirRecoveryWithoutProbing() {
		CountingSource source = new CountingSource("mod:gate", EntityBlockGeometryOutcome.EMPTY);
		EntityOutlineDiagnostics diagnostics = EntityOutlineDiagnostics.INSTANCE;
		select(5, ID);
		try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source);
			 var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			diagnostics.pipeline(true);
			diagnostics.pipeline(false);
			diagnostics.pipeline(false);
			assertEquals(1, capture.events().size());
			assertTrue(message(capture, 0).contains("handling=unavailable"));
			select(6, ID);
			diagnostics.pipeline(false);
			assertTrue(message(capture, 1).contains("markerId=6"));
			diagnostics.pipeline(true);
			diagnostics.pipeline(true);
			assertEquals(3, capture.events().size());
			assertTrue(message(capture, 2).contains("handling=recovered"));
			assertTrue(message(capture, 2).contains("markerId=6"));
			assertEquals(0, source.probes);
			assertEquals(0, source.attempts);
		}
	}

	@NotNullByDefault
	private static final class CountingMinecraft extends Minecraft {
		private int calls;
		private boolean glowing;
		private CountingMinecraft() { super(null); }
		@Override public boolean shouldEntityAppearGlowing(Entity entity) { calls++; return glowing; }
	}

	@NotNullByDefault
	private static final class CountingEntity extends Entity {
		private int uuidReads, teamColorReads;
		private CountingEntity(UUID uuid) {
			super(EntityType.PIG, null);
			setUUID(uuid);
			uuidReads = 0;
		}
		@Override public UUID getUUID() { uuidReads++; return super.getUUID(); }
		@Override public int getTeamColor() { teamColorReads++; return 0x123456; }
		@Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
		@Override protected void readAdditionalSaveData(CompoundTag tag) {}
		@Override protected void addAdditionalSaveData(CompoundTag tag) {}
	}
}
