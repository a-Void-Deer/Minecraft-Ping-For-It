package nx.pingwheel.common.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import nx.pingwheel.common.CommonClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Gui.class)
public abstract class GuiMixin {

	@Inject(method = "render", at = @At(value = "HEAD"))
	public void render(GuiGraphics guiGraphics, DeltaTracker deltaTracker, CallbackInfo callbackInfo) {
		final var matrixStack = guiGraphics.pose();
		final var parent = matrixStack.last();
		matrixStack.pushPose();
		try {
			// The hotbar is rendered at Z -90 by Gui.renderItemHotbar.
			matrixStack.translate(0, 0, -90);
			CommonClient.INSTANCE.onRenderGUI(guiGraphics, deltaTracker.getGameTimeDeltaPartialTick(true));
		} finally {
			while (matrixStack.last() != parent && !matrixStack.clear()) matrixStack.popPose();
		}
	}

	@Inject(method = "render", at = @At("TAIL"))
	public void renderSelectionToggleNotice(
		GuiGraphics guiGraphics,
		DeltaTracker deltaTracker,
		CallbackInfo callbackInfo) {
		CommonClient.INSTANCE.onRenderToggleNotice(guiGraphics);
	}
}
