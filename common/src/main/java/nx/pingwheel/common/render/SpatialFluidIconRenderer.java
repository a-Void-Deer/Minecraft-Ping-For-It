package nx.pingwheel.common.render;

import java.util.ServiceConfigurationError;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import nx.pingwheel.common.platform.client.FluidSprites;
import nx.pingwheel.common.render.SpatialFluidIconDiagnostics.Route;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Base-fluid sprite route used by vanilla's liquid renderer, with no item or network texture. */
@NotNullByDefault
final class SpatialFluidIconRenderer {
	private static final SpatialFluidIconRenderer INSTANCE = new SpatialFluidIconRenderer();
	private final SpatialFluidIconDiagnostics diagnostics = new SpatialFluidIconDiagnostics();

	static void draw(GuiGraphics graphics, @Nullable Fluid fluid, @Nullable String fluidId, int x, int y, float tint, float alpha) {
		INSTANCE.draw(graphics, fluid, fluidId, x, y, tint, alpha, SpatialFluidIconQuad::draw);
	}

	void draw(GuiGraphics graphics, @Nullable Fluid fluid, @Nullable String fluidId, int x, int y, float tint, float alpha,
		SpriteDraw draw) {
		if (fluid == null || alpha <= 0) return;
		var resolution = resolve(fluid, fluidId, FluidSprites::lookupStillSpriteOutcome, state ->
			Minecraft.getInstance().getModelManager().getBlockModelShaper().getBlockModel(state).getParticleIcon());
		if (resolution.sprite == null) return;
		int color;
		try {
			color = fluid.defaultFluidState().is(FluidTags.WATER) ? 0x3F76E4 : 0xFFFFFF;
		} catch (RuntimeException | LinkageError | ServiceConfigurationError failure) {
			diagnostics.drawFailed(fluidId, resolution.route, "tint", x, y, tint, alpha, failure);
			return;
		}
		// Only a fully isolated failure is returned. Exceptions belong to the outer wheel pass.
		@Nullable Throwable failure = draw.draw(graphics, resolution.sprite, x, y, ((color >> 16) & 255) / 255f * tint,
			((color >> 8) & 255) / 255f * tint, (color & 255) / 255f * tint, alpha);
		if (failure != null) diagnostics.drawFailed(fluidId, resolution.route, "quad", x, y, tint, alpha, failure);
		else diagnostics.drawn(fluidId, resolution.route);
	}

	@NotNullByDefault
	interface SpriteDraw {
		@Nullable Throwable draw(GuiGraphics graphics, TextureAtlasSprite sprite, int x, int y,
			float red, float green, float blue, float alpha);
	}

	@NotNullByDefault
	interface NativeSprite { FluidSprites.StillSpriteLookup get(Fluid fluid); }
	@NotNullByDefault
	interface LegacySprite { @Nullable TextureAtlasSprite get(BlockState state); }
	@NotNullByDefault
	record Resolution(@Nullable TextureAtlasSprite sprite, Route route) {}

	/** The legacy AIR check fences only legacy particle lookup, never the loader's native still route. */
	Resolution resolve(Fluid fluid, @Nullable String fluidId, NativeSprite nativeSprite, LegacySprite legacySprite) {
		FluidSprites.@Nullable StillSpriteLookup lookup = null;
		@Nullable Throwable failure = null;
		try {
			lookup = nativeSprite.get(fluid);
		} catch (RuntimeException | LinkageError | ServiceConfigurationError nativeFailure) {
			failure = nativeFailure;
		}
		if (lookup != null && lookup.sprite() != null) {
			diagnostics.observed(fluidId, Route.NATIVE);
			return new Resolution(lookup.sprite(), Route.NATIVE);
		}

		@Nullable TextureAtlasSprite legacy = null;
		String legacyReason = "block-failed";
		try {
			var state = fluid.defaultFluidState().createLegacyBlock();
			if (state.isAir()) {
				legacyReason = "not-attempted-air";
			} else {
				legacyReason = "lookup-failed";
				@Nullable var sprite = legacySprite.get(state);
				if (FluidSprites.usable(sprite)) {
					legacy = sprite;
					legacyReason = "used";
				} else legacyReason = sprite == null ? "missing" : "unusable";
			}
		} catch (RuntimeException | LinkageError | ServiceConfigurationError legacyFailure) {
			failure = failure == null ? legacyFailure : new ResolutionFailure(failure, legacyFailure);
		}
		var route = new Route(lookup == null ? "failed" : lookup.reason(), legacyReason, legacy == null ? "text-only" : "legacy-sprite");
		if (failure == null) diagnostics.observed(fluidId, route);
		else diagnostics.resolutionFailed(fluidId, route, failure);
		return new Resolution(legacy, route);
	}

	/** Preserve both independent failures in one report without mutating either provider's exception. */
	@NotNullByDefault
	private static final class ResolutionFailure extends RuntimeException {
		private ResolutionFailure(Throwable nativeFailure, Throwable legacyFailure) {
			super("Fluid sprite resolution failed in both routes", nativeFailure, true, false);
			addSuppressed(legacyFailure);
		}
	}
}
