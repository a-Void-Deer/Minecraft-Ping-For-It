package nx.pingwheel.common.platform.client;

import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Stateless draw-time discovery. Never caches atlas sprites or failed lookups across resource reloads. */
@NotNullByDefault
public final class FluidSprites {
	private FluidSprites() {}
	/** Compatibility lookup: recoverable discovery and sprite failures remain unavailable to old callers. */
	public static @Nullable TextureAtlasSprite stillSprite(Fluid fluid) {
		try {
			return lookupStillSprite(fluid);
		} catch (RuntimeException | LinkageError | ServiceConfigurationError unavailable) { return null; }
	}
	public static @Nullable TextureAtlasSprite stillSprite(Fluid fluid, @Nullable IPlatformFluidRenderService service) {
		try {
			return lookupStillSprite(fluid, service);
		} catch (RuntimeException | LinkageError | ServiceConfigurationError unavailable) { return null; }
	}

	/**
	 * One lookup for the consumer that owns fallback and diagnostics. Absence or an unusable sprite returns null;
	 * original discovery and native lookup failures propagate unchanged.
	 */
	public static @Nullable TextureAtlasSprite lookupStillSprite(Fluid fluid) {
		return lookupStillSprite(fluid, ServiceHolder.service());
	}

	/** The same lookup with an already selected service; never performs discovery. */
	public static @Nullable TextureAtlasSprite lookupStillSprite(Fluid fluid, @Nullable IPlatformFluidRenderService service) {
		return lookupStillSpriteOutcome(fluid, service).sprite();
	}

	/** Keep the reason for falling back without repeating discovery or asking the provider again. */
	public static StillSpriteLookup lookupStillSpriteOutcome(Fluid fluid) {
		return lookupStillSpriteOutcome(fluid, ServiceHolder.service());
	}

	public static StillSpriteLookup lookupStillSpriteOutcome(Fluid fluid,
		@Nullable IPlatformFluidRenderService service) {
		if (service == null) return new StillSpriteLookup(null, "unavailable");
		@Nullable var sprite = service.stillSprite(fluid);
		if (sprite == null) return new StillSpriteLookup(null, "missing");
		return usable(sprite) ? new StillSpriteLookup(sprite, "usable") : new StillSpriteLookup(null, "unusable");
	}

	@NotNullByDefault
	public record StillSpriteLookup(@Nullable TextureAtlasSprite sprite, String reason) {}

	public static boolean usable(@Nullable TextureAtlasSprite sprite) {
		if (sprite == null || !TextureAtlas.LOCATION_BLOCKS.equals(sprite.atlasLocation())) return false;
		@Nullable var contents = sprite.contents();
		if (contents == null) return false;
		@Nullable var name = contents.name();
		return name != null && !MissingTextureAtlasSprite.getLocation().equals(name)
			&& contents.width() > 0 && contents.height() > 0;
	}
	@NotNullByDefault
	private static final class ServiceHolder {
		private static @Nullable IPlatformFluidRenderService cached;
		private static @Nullable IPlatformFluidRenderService service() {
			if (cached != null) return cached;
			cached = ServiceLoader.load(IPlatformFluidRenderService.class).findFirst().orElse(null);
			return cached;
		}
	}
}
