package nx.pingwheel.common.client.outline;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.boss.EnderDragonPart;
import nx.pingwheel.common.core.GameContext;
import nx.pingwheel.common.domain.EntityLocator;
import nx.pingwheel.common.interaction.MinecraftEntityTargetAdapter;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves a frozen {@link EntityLocator} to its canonical live entity.
 *
 * <p>Custom lookup results require a full locator match. The render path
 * can reuse the UUID check performed by {@link GameContext} for ordinary
 * entities. An {@link EnderDragonPart} resolves to its parent dragon, and
 * an {@link ExperienceOrb} uses its synchronized runtime id.</p>
 */
public final class EntityOutlineLocatorResolver {

	private EntityOutlineLocatorResolver() {}

	@FunctionalInterface
	public interface LocatorLookup {
		@Nullable Entity find(EntityLocator locator);
	}

	/**
	 * Resolves {@code locator} to the canonical live entity via
	 * {@code lookup}, or {@code null} when the lookup is absent, the entity is
	 * gone, or canonicalization changes the locator identity.
	 */
	public static @Nullable Entity resolve(@Nullable EntityLocator locator, @Nullable LocatorLookup lookup) {
		if (locator == null || lookup == null) {
			return null;
		}

		@Nullable Entity raw = lookup.find(locator);
		return raw == null ? null : canonicalMatch(raw, locator);
	}

	/** Uses the same world-pass lookup as the HUD. */
	public static @Nullable Entity resolveForRender(EntityLocator locator) {
		return resolveForRender(locator, GameContext.getEntityForRender(locator));
	}

	/** Resolves an entity already obtained from the render-validated lookup. */
	static @Nullable Entity resolveForRender(EntityLocator locator, @Nullable Entity raw) {
		if (raw == null) {
			return null;
		}
		if (raw instanceof EnderDragonPart || raw instanceof ExperienceOrb) {
			return canonicalMatch(raw, locator);
		}
		return locator instanceof EntityLocator.UUID ? raw : null;
	}

	private static @Nullable Entity canonicalMatch(Entity raw, EntityLocator locator) {
		Entity canonical = MinecraftEntityTargetAdapter.canonicalEntity(raw);
		return MinecraftEntityTargetAdapter.locatorFor(canonical).equals(locator) ? canonical : null;
	}
}
