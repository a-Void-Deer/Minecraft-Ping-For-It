package nx.pingwheel.common.client.outline;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import nx.pingwheel.common.core.RenderEntityLookupCache;
import nx.pingwheel.common.domain.EntityLocator;
import nx.pingwheel.common.topology.DoubleChestFixture;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class EntityOutlineLocatorResolverTest {

	@BeforeAll
	static void bootStrap() {
		TestEntitySupport.bootStrap();
	}

	@Test
	void uuidLocatorsResolveToTheLiveEntity() {
		TestEntitySupport.TestEntity entity = TestEntitySupport.newEntity();
		EntityLocator locator = EntityLocator.uuid(entity.getUUID());

		Entity resolved = EntityOutlineLocatorResolver.resolve(locator, key -> entity);

		assertSame(entity, resolved);
	}

	@Test
	void runtimeIdLocatorsResolveOnlyForExperienceOrbs() {
		ExperienceOrb orb = new ExperienceOrb(null, 1.0, 2.0, 3.0, 5);
		EntityLocator locator = EntityLocator.runtimeId(orb.getId());

		Entity resolved = EntityOutlineLocatorResolver.resolve(locator, key -> orb);

		assertSame(orb, resolved);
	}

	@Test
	void runtimeIdLocatorForANonOrbIsRejectedAfterCanonicalization() {
		TestEntitySupport.TestEntity entity = TestEntitySupport.newEntity();
		// A non-orb entity canonicalizes to a UUID locator, so a runtime-id
		// locator cannot match it and must be rejected.
		EntityLocator locator = EntityLocator.runtimeId(entity.getId());

		assertNull(EntityOutlineLocatorResolver.resolve(locator, key -> entity));
	}

	@Test
	void goneEntityResolvesToNull() {
		EntityLocator locator = EntityLocator.uuid(UUID.randomUUID());
		assertNull(EntityOutlineLocatorResolver.resolve(locator, key -> null));
	}

	@Test
	void nullLocatorOrLookupResolvesToNull() {
		TestEntitySupport.TestEntity entity = TestEntitySupport.newEntity();
		assertNull(EntityOutlineLocatorResolver.resolve(null, key -> entity));
		assertNull(EntityOutlineLocatorResolver.resolve(EntityLocator.uuid(entity.getUUID()), null));
	}

	@Test
	void mismatchedCanonicalLocatorIsRejected() {
		TestEntitySupport.TestEntity entity = TestEntitySupport.newEntity();
		// The lookup returns a live entity whose own locator differs from the
		// requested one (stale/miskeyed lookup); canonicalization cannot make
		// them match, so resolution must reject it rather than render it.
		EntityLocator stale = EntityLocator.uuid(new UUID(0L, 1L));

		assertNull(EntityOutlineLocatorResolver.resolve(stale, key -> entity));
	}

	@Test
	void resolverReadsTheLookupMapByRequestedLocator() {
		TestEntitySupport.TestEntity a = TestEntitySupport.newEntity();
		ExperienceOrb orb = new ExperienceOrb(null, 1.0, 2.0, 3.0, 5);
		Map<EntityLocator, Entity> map = new HashMap<>();
		map.put(EntityLocator.uuid(a.getUUID()), a);
		map.put(EntityLocator.runtimeId(orb.getId()), orb);

		assertSame(a, EntityOutlineLocatorResolver.resolve(EntityLocator.uuid(a.getUUID()), map::get));
		assertSame(orb, EntityOutlineLocatorResolver.resolve(EntityLocator.runtimeId(orb.getId()), map::get));
		assertNull(EntityOutlineLocatorResolver.resolve(EntityLocator.uuid(UUID.randomUUID()), map::get));
	}

	@Test
	void renderCacheReturnsRawEntityAndResolverStillRejectsAMismatchedLocator() {
		TestEntitySupport.TestEntity entity = TestEntitySupport.newEntity();
		Map<Integer, Entity> liveEntities = new HashMap<>();
		liveEntities.put(entity.getId(), entity);
		RenderEntityLookupCache<Map<Integer, Entity>, Entity> cache =
			new RenderEntityLookupCache<>(new RenderEntityLookupCache.Access<>() {
				@Override
				public Iterable<Entity> entitiesForRendering(Map<Integer, Entity> world) {
					return world.values();
				}

				@Override
				public Entity getById(Map<Integer, Entity> world, int id) {
					return world.get(id);
				}

				@Override
				public UUID uuid(Entity candidate) {
					return candidate.getUUID();
				}

				@Override
				public int id(Entity candidate) {
					return candidate.getId();
				}

				@Override
				public boolean removed(Entity candidate) {
					return candidate.isRemoved();
				}
			});
		EntityLocator liveLocator = EntityLocator.uuid(entity.getUUID());
		EntityLocator staleLocator = EntityLocator.uuid(new UUID(0L, 99L));
		cache.beginFrame(liveEntities);

		assertSame(entity, EntityOutlineLocatorResolver.resolve(
			liveLocator,
			locator -> locator instanceof EntityLocator.UUID uuid
				? cache.findUuid(liveEntities, uuid.value())
				: null));
		assertNull(EntityOutlineLocatorResolver.resolve(
			staleLocator,
			ignored -> cache.findUuid(liveEntities, entity.getUUID())));
	}

	@Test
	void renderResolverSkipsLocatorReadsForAnOrdinaryValidatedUuidEntity() {
		CountingEntity entity = new CountingEntity(new UUID(0L, 21L));
		EntityLocator locator = EntityLocator.uuid(entity.getUUID());
		entity.uuidReads = 0;

		assertSame(entity, EntityOutlineLocatorResolver.resolveForRender(locator, entity));
		assertEquals(0, entity.uuidReads);
	}

	@Test
	void renderResolverStillRejectsUuidForAnOrbAndRuntimeIdForANonOrb() {
		ExperienceOrb orb = new ExperienceOrb(null, 1.0, 2.0, 3.0, 5);
		EntityLocator orbUuid = EntityLocator.uuid(orb.getUUID());
		EntityLocator orbRuntimeId = EntityLocator.runtimeId(orb.getId());
		TestEntitySupport.TestEntity entity = TestEntitySupport.newEntity();

		assertNull(EntityOutlineLocatorResolver.resolveForRender(orbUuid, orb));
		assertSame(orb, EntityOutlineLocatorResolver.resolveForRender(orbRuntimeId, orb));
		assertNull(EntityOutlineLocatorResolver.resolveForRender(
			EntityLocator.runtimeId(orb.getId() + 1), orb));
		assertNull(EntityOutlineLocatorResolver.resolveForRender(
			EntityLocator.runtimeId(entity.getId()), entity));
	}

	@Test
	void renderResolverCanonicalizesDragonPartsAndRejectsAMismatchedParent() throws ReflectiveOperationException {
		EnderDragon dragon = DoubleChestFixture.allocate(EnderDragon.class);
		dragon.setUUID(new UUID(0L, 23L));
		EnderDragonPart part = DoubleChestFixture.allocate(EnderDragonPart.class);
		var parentField = EnderDragonPart.class.getDeclaredField("parentMob");
		parentField.setAccessible(true);
		parentField.set(part, dragon);
		EntityLocator locator = EntityLocator.uuid(dragon.getUUID());

		assertSame(dragon, EntityOutlineLocatorResolver.resolveForRender(locator, part));
		assertNull(EntityOutlineLocatorResolver.resolveForRender(
			EntityLocator.uuid(new UUID(0L, 24L)), part));
	}

	@NotNullByDefault
	private static final class CountingEntity extends Entity {
		private int uuidReads;

		private CountingEntity(UUID uuid) {
			super(EntityType.PIG, null);
			setUUID(uuid);
		}

		@Override
		public UUID getUUID() {
			uuidReads++;
			return super.getUUID();
		}

		@Override
		protected void defineSynchedData(SynchedEntityData.Builder builder) {}

		@Override
		protected void readAdditionalSaveData(CompoundTag tag) {}

		@Override
		protected void addAdditionalSaveData(CompoundTag tag) {}
	}
}
