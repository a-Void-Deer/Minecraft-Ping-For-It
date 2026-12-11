package nx.pingwheel.common.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Save and restore vanilla's active light pair across a marker-local flat item pass. */
@NotNullByDefault
@Mixin(value = RenderSystem.class, remap = false)
public interface MarkerItemLightsAccessor {

	@Accessor(value = "shaderLightDirections", remap = false)
	static @Nullable Vector3f[] pingforit$getLights() { throw new AssertionError(); }
}
