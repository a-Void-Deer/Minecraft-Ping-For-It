package nx.pingwheel.common.client.outline;

import java.util.List;
import java.util.UUID;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.level.entity.Visibility;
import nx.pingwheel.common.CommonClient;
import nx.pingwheel.common.client.outline.EntityOutlineDiagnosticsTest.CountingSource;
import nx.pingwheel.common.core.GameContext;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.domain.EntityLocator;
import nx.pingwheel.common.integration.IntegrationDiagnosticCapture;
import nx.pingwheel.common.mixin.ClientLevelEntityAccessor;
import nx.pingwheel.common.topology.DoubleChestFixture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.jetbrains.annotations.UnmodifiableView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static nx.pingwheel.common.client.outline.EntityOutlineDiagnosticsTest.message;
import static nx.pingwheel.common.client.outline.EntityOutlineDiagnosticsTest.select;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class EntityOutlineClientPathDiagnosticsTest {
	private final @Nullable Minecraft previousGame = CommonClient.Game;
	private final Minecraft game = DoubleChestFixture.allocate(Minecraft.class);
	private final World world = DoubleChestFixture.allocate(World.class);
	private final Entity entity = TestEntitySupport.newEntity();
	private final Camera camera = new Camera();
	private final OutlineBufferSource buffer = DoubleChestFixture.allocate(OutlineBufferSource.class);
	private final CountingSource source = new CountingSource("mod:client-path", EntityBlockGeometryOutcome.EMPTY);

	@BeforeAll
	static void bootstrap() { TestEntitySupport.bootStrap(); }

	@BeforeEach
	void setUp() {
		world.entities = List.of(entity);
		game.level = world;
		CommonClient.Game = game;
		select(5, entity.getUUID());
	}

	@AfterEach
	void clear() {
		CommonClient.Game = previousGame;
		GameContext.clearRenderEntityLookupCache();
		EntityOutlineState.INSTANCE.clear();
		EntityOutlineFrameState.INSTANCE.clear();
	}

	@Test
	void nativeHitsAndMissesAreSharedWithTheOutlinePassButNotFreshLookups() {
		Entity second = TestEntitySupport.newEntity();
		Entity late = TestEntitySupport.newEntity();
		UUID missing = UUID.randomUUID();
		IndexedWorld indexed = indexedWorld(entity);
		select(5, entity.getUUID(), second.getUUID(), late.getUUID(), missing);
		renderPass();
		beginPass();
		assertEquals(0, indexed.bridgeReads);
		assertSame(entity, GameContext.getEntityForRender(entity.getUUID()));
		assertNull(GameContext.getEntityForRender(late.getUUID()));
		assertNull(GameContext.getEntityForRender(EntityLocator.uuid(missing)));
		indexed.index.add(late);
		indexed.index.add(second);
		assertSame(second, GameContext.getEntityForRender(EntityLocator.uuid(second.getUUID())));
		try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source)) {
			CommonClient.INSTANCE.renderEntityOutlines(camera, 0.25F, buffer);
			assertEquals(2, source.attempts);
			assertEquals(4, indexed.getter.uuidLookups);
			assertEquals(2, indexed.idLookups);
			assertEquals(0, indexed.scans);
			assertSame(late, GameContext.getEntity(late.getUUID()));
			assertNull(GameContext.getEntityForRender(late.getUUID()));

			renderPass();
			assertEquals(5, source.attempts);
			assertEquals(8, indexed.getter.uuidLookups);
			assertEquals(5, indexed.idLookups);
			assertEquals(1, indexed.scans, "only the non-render lookup scans");
		}
	}

	@Test
	void nativeGetterFailureIsNotRetriedByTheOutlineOrSharedWithOtherKeys() {
		Entity second = TestEntitySupport.newEntity();
		IndexedWorld indexed = indexedWorld(entity, second);
		select(5, entity.getUUID(), second.getUUID());
		var failure = new IllegalStateException("native lookup");
		indexed.getter.nextFailure = failure;
		try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source)) {
			beginPass();
			assertSame(failure, assertThrows(IllegalStateException.class,
				() -> GameContext.getEntityForRender(entity.getUUID())));
			CommonClient.INSTANCE.renderEntityOutlines(camera, 0.25F, buffer);
			assertEquals(1, source.attempts);
			assertEquals(2, indexed.getter.uuidLookups);
			assertEquals(1, indexed.idLookups);
			renderPass();
			assertEquals(3, source.attempts);
			assertEquals(4, indexed.getter.uuidLookups);
			assertEquals(0, indexed.scans);
		}
	}

	@Test
	void nativeBindingsExpireOnSameDimensionReplacementClearAndUnload() {
		IndexedWorld first = indexedWorld(entity);
		assertSame(entity, GameContext.getEntityForRender(entity.getUUID()));
		Entity replacement = TestEntitySupport.newEntity();
		replacement.setUUID(entity.getUUID());
		IndexedWorld second = indexedWorld(replacement);
		assertSame(first.dimension(), second.dimension());
		assertSame(replacement, GameContext.getEntityForRender(entity.getUUID()));
		GameContext.clearRenderEntityLookupCache();
		assertSame(replacement, GameContext.getEntityForRender(entity.getUUID()));
		game.level = null;
		GameContext.beginRenderEntityLookupFrame();
		game.level = second;
		assertSame(replacement, GameContext.getEntityForRender(entity.getUUID()));
		assertEquals(1, first.getter.uuidLookups);
		assertEquals(3, second.getter.uuidLookups);
		assertEquals(0, first.scans + second.scans);
	}

	@Test
	void runtimeLocatorsAlwaysQueryTheCurrentIdAndNeverUseTheUuidBridge() {
		ExperienceOrb orb = new ExperienceOrb(null, 1, 2, 3, 5);
		IndexedWorld indexed = indexedWorld(entity, orb);
		EntityLocator locator = EntityLocator.runtimeId(orb.getId());
		GameContext.beginRenderEntityLookupFrame();
		assertSame(orb, GameContext.getEntityForRender(locator));
		indexed.index.remove(orb);
		assertNull(GameContext.getEntityForRender(locator));
		assertNull(GameContext.getEntityForRender(EntityLocator.runtimeId(entity.getId())));
		assertEquals(3, indexed.idLookups);
		assertEquals(0, indexed.bridgeReads);
		assertEquals(0, indexed.scans);
	}

	@Test
	void emptyRegistrySkipsLookupAndLiveTargetsAreRetriedAfterAMiss() {
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			renderPass();
			assertEquals(0, world.scans);
			assertEquals(0, world.idLookups);
			assertTrue(capture.events().isEmpty());
			try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source)) {
				renderPass();
				renderPass();
				assertEquals(1, world.scans, "the second pass reuses the warm positive");
				assertEquals(2, source.attempts);
				assertEquals(1, capture.events().size());
				assertTrue(message(capture, 0).contains("outcome=EMPTY"));
				assertFalse(EntityOutlineFrameState.INSTANCE.emitted());

				world.entities = List.of();
				renderPass();
				renderPass();
				assertEquals(2, source.probes);
				assertEquals(2, capture.events().size());
				assertTrue(message(capture, 1).contains("outcome=UNRESOLVED"));
				assertTrue(message(capture, 1).contains("sources=[]"));

				world.entities = List.of(entity);
				source.result = EntityBlockGeometryOutcome.RENDERED;
				renderPass();
				assertTrue(EntityOutlineFrameState.INSTANCE.emitted());
				assertEquals(3, source.attempts);
				assertTrue(message(capture, 2).contains("transition=RECOVERY"));
				assertTrue(message(capture, 2).contains("mod:client-path=RENDERED"));

				select(6, entity.getUUID());
				renderPass();
				assertEquals(4, capture.events().size());
				assertTrue(message(capture, 3).contains("markerId=6"));
				assertTrue(message(capture, 3).contains("transition=FIRST"));
				assertEquals(1, source.idReads);
				CommonClient.INSTANCE.onClientLevelChanged();
				assertEquals(0, EntityOutlineDiagnostics.INSTANCE.trackedTargetCount());
				assertTrue(EntityOutlineState.INSTANCE.hasOutlines(), "a world change is not a disconnect");
			}
		}
	}

	@Test
	void failedScanKeepsWarmTargetsAndRecoveryDoesNotDependOnWarningAdmission() {
		Entity second = TestEntitySupport.newEntity();
		world.entities = List.of(entity, second);
		select(5, entity.getUUID(), second.getUUID());
		GameContext.beginRenderEntityLookupFrame();
		assertSame(second, GameContext.getEntityForRender(second.getUUID()));
		world.nextFailure = new AssertionError("private-lookup");
		try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source);
			 var capture = new IntegrationDiagnosticCapture(Level.ALL, LoggingProfile.NORMAL)) {
			renderPass();
			assertEquals(1, source.attempts, "the second target is already warm");
			assertEquals(0, EntityOutlineDiagnostics.INSTANCE.trackedTargetCount());
			assertEquals(1, capture.events().size());
			assertEquals(Level.WARN, capture.events().getFirst().getLevel());
			assertFalse(message(capture, 0).contains("private-lookup"));

			Diagnostics.setProfile(DiagnosticSide.CLIENT, LoggingProfile.DEEP);
			source.result = EntityBlockGeometryOutcome.RENDERED;
			renderPass();
			assertEquals(3, source.attempts);

			// With both targets cold, the first lookup throws and the second cannot rescan.
			GameContext.clearRenderEntityLookupCache();
			world.nextFailure = new AssertionError("another-lookup");
			int beforeFailure = world.scans;
			renderPass();
			assertEquals(beforeFailure + 1, world.scans);
			assertEquals(3, source.attempts);
			assertFalse(EntityOutlineFrameState.INSTANCE.emitted());

			renderPass();
			assertTrue(EntityOutlineFrameState.INSTANCE.emitted());
			renderPass();
			assertEquals(7, source.attempts);
			@Unmodifiable List<String> outcomes = capture.events().stream()
				.filter(event -> event.getLevel() == Level.DEBUG)
				.map(event -> event.getMessage().getFormattedMessage()).toList();
			assertEquals(5, outcomes.size(), "two first renders, one ordinary miss and two recoveries");
			assertTrue(outcomes.getFirst().contains("transition=FIRST"));
			assertTrue(outcomes.get(2).contains("markerId=6"));
			assertTrue(outcomes.get(2).contains("outcome=UNRESOLVED"));
			assertTrue(outcomes.get(3).contains("markerId=5"));
			assertTrue(outcomes.get(3).contains("transition=RECOVERY"));
			assertTrue(outcomes.get(3).contains("mod:client-path=RENDERED"));
			assertTrue(outcomes.getLast().contains("transition=RECOVERY"));
		}
	}

	@Test
	void anUnsafeLookupErrorIsReportedOnceAndPropagatesWithoutTryingSources() {
		Error error = new Error("private-lookup");
		world.nextFailure = error;
		try (var registration = EntityOutlineSourceRegistry.INSTANCE.register(source);
			 var capture = new IntegrationDiagnosticCapture(Level.ALL, LoggingProfile.NORMAL)) {
			assertSame(error, assertThrows(Error.class, this::renderPass));
			assertEquals(0, source.probes);
			assertEquals(1, capture.events().size());
			assertEquals(Level.ERROR, capture.events().getFirst().getLevel());
			assertFalse(message(capture, 0).contains("private-lookup"));
		}
	}

	private void beginPass() {
		EntityOutlineFrameState.INSTANCE.beginFrame();
		GameContext.beginRenderEntityLookupFrame();
	}

	private void renderPass() {
		beginPass();
		CommonClient.INSTANCE.renderEntityOutlines(camera, 0.25F, buffer);
	}

	private IndexedWorld indexedWorld(Entity @Unmodifiable ... entities) {
		IndexedWorld indexed = DoubleChestFixture.allocate(IndexedWorld.class);
		indexed.index = new EntityLookup<>();
		for (Entity candidate : entities) indexed.index.add(candidate);
		indexed.getter = new CountingGetter(indexed.index);
		game.level = indexed;
		return indexed;
	}

	@NotNullByDefault
	private static final class CountingGetter extends LevelEntityGetterAdapter<Entity> {
		private int uuidLookups;
		private @Nullable RuntimeException nextFailure;

		private CountingGetter(EntityLookup<Entity> index) {
			super(index, new EntitySectionStorage<>(Entity.class, ignored -> Visibility.TRACKED));
		}

		@Override public @Nullable Entity get(UUID uuid) {
			uuidLookups++;
			@Nullable RuntimeException failure = nextFailure;
			nextFailure = null;
			if (failure != null) throw failure;
			return super.get(uuid);
		}
	}

	@NotNullByDefault
	private static final class IndexedWorld extends ClientLevel implements ClientLevelEntityAccessor {
		private EntityLookup<Entity> index;
		private CountingGetter getter;
		private int scans, idLookups, bridgeReads;

		private IndexedWorld() { super(null, null, null, null, 0, 0, null, null, false, 0); }

		@Override public ResourceKey<net.minecraft.world.level.Level> dimension() {
			return net.minecraft.world.level.Level.OVERWORLD;
		}

		@Override public LevelEntityGetter<Entity> pingforit$getEntities() {
			bridgeReads++;
			return getter;
		}

		@Override public @UnmodifiableView Iterable<Entity> entitiesForRendering() {
			scans++;
			return getter.getAll();
		}

		@Override public @Nullable Entity getEntity(int id) {
			idLookups++;
			return getter.get(id);
		}
	}

	@NotNullByDefault
	private static final class World extends ClientLevel {
		private @Unmodifiable List<Entity> entities = List.of();
		private @Nullable Error nextFailure;
		private int scans, idLookups;

		private World() { super(null, null, null, null, 0, 0, null, null, false, 0); }

		@Override public @Unmodifiable Iterable<Entity> entitiesForRendering() {
			scans++;
			@Nullable Error failure = nextFailure;
			nextFailure = null;
			if (failure != null) throw failure;
			return entities;
		}

		@Override public @Nullable Entity getEntity(int id) {
			idLookups++;
			for (Entity entity : entities) if (entity.getId() == id) return entity;
			return null;
		}
	}
}
