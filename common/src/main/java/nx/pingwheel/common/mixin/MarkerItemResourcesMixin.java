package nx.pingwheel.common.mixin;

import net.minecraft.client.Minecraft;
import nx.pingwheel.common.render.MarkerItemStrokeRenderer;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@NotNullByDefault
@Mixin(Minecraft.class)
public abstract class MarkerItemResourcesMixin {

	@Inject(method = "close", at = @At("HEAD"))
	private void pingforit$closeMarkerItemResources(CallbackInfo info) {
		MarkerItemStrokeRenderer.closeClientResources();
	}
}
