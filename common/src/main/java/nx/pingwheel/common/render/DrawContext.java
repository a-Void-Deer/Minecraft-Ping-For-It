package nx.pingwheel.common.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import lombok.Getter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import nx.pingwheel.common.math.MathUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

import static nx.pingwheel.common.CommonClient.Game;
import static nx.pingwheel.common.resource.ResourceConstants.ARROW_TEXTURE_ID;
import static nx.pingwheel.common.resource.ResourceConstants.PING_TEXTURE_ID;
import static nx.pingwheel.common.resource.ResourceReloadListener.hasCustomTexture;

public class DrawContext {

	static final int ARROW_ICON_SIZE = 10;
	private static final int SHADOW_BLACK = FastColor.ARGB32.color(64, 0, 0, 0);

	private GuiGraphics guiGraphics;
	@Getter
	private PoseStack matrices;

	public DrawContext(GuiGraphics guiGraphics) {
		this.guiGraphics = guiGraphics;
		this.matrices = guiGraphics.pose();
	}

	public void renderLabel(Component text, float yOffset, PlayerInfo player, int color) {
		var extraWidth = (player != null) ? 10 : 0;
		var textMetrics = new Vec2(
			Game.font.width(text) + extraWidth,
			Game.font.lineHeight
		);
		var textOffset = textMetrics.scale(-0.5f).add(new Vec2(0f, textMetrics.y * yOffset));

		matrices.pushPose();
		matrices.translate(textOffset.x, textOffset.y, 0);
		guiGraphics.fill(-2, -2, (int)textMetrics.x + 1, (int)textMetrics.y, SHADOW_BLACK);
		guiGraphics.drawString(Game.font, text, extraWidth, 0, color, false);

		if (player != null) {
			matrices.translate(-0.5, -0.5, 0);
			renderPlayerHead(player);
		}

		matrices.popPose();
	}

	public void renderPlayerHead(PlayerInfo player) {
		var texture = player.getSkin().texture();
		RenderSystem.enableBlend();
		guiGraphics.blit(texture, 0, 0, 0, 8, 8, 8, 8, 64, 64);
		guiGraphics.blit(texture, 0, 0, 0, 40, 8, 8, 8, 64, 64); // Overlay (hat)
		RenderSystem.disableBlend();
	}

	static PingIcon selectPingIcon(@Nullable ItemStack itemStack, boolean drawItemIcon) {
		if (itemStack != null && drawItemIcon) {
			return PingIcon.ITEM;
		}
		return hasCustomTexture() ? PingIcon.TEXTURE : PingIcon.DEFAULT;
	}

	public void renderPing(@Nullable ItemStack itemStack, boolean drawItemIcon, int color) {
		renderPing(itemStack, selectPingIcon(itemStack, drawItemIcon), color);
	}

	void renderPing(@Nullable ItemStack itemStack, PingIcon icon, int color) {
		renderPing(itemStack, icon, color, null);
	}

	void renderPing(@Nullable ItemStack itemStack, PingIcon icon, int color, @Nullable CrosshairIndicatorBatch batch) {
		switch (icon) {
			case ITEM -> renderGuiItemModel(Objects.requireNonNull(itemStack));
			case TEXTURE -> {
				if (batch == null) renderTexture(PING_TEXTURE_ID, icon.size, color);
				else batch.texture(matrices.last().pose(), false, icon.size, color);
			}
			case DEFAULT -> {
				if (batch == null) renderDefaultPingIcon(color);
				else renderDefaultPingIcon(color, batch);
			}
		}
	}

	public void renderGuiItemModel(ItemStack itemStack) {
		final var offset = -PingIcon.ITEM.size / 2;
		final var callerPose = matrices.last();
		matrices.pushPose();
		try {
			// Vanilla adds 150 for every model, but only applies guiOffset to GUI-3D models.
			matrices.translate(0f, 0f, -150f);
			guiGraphics.renderItem(itemStack, offset, offset, 0, 0);
		} finally {
			// The native path can throw after pushing its own pose.
			while (matrices.last() != callerPose && !matrices.clear()) {
				matrices.popPose();
			}
		}
	}

	public void renderDefaultPingIcon(int color) {
		renderDefaultPingIcon(color, null);
	}

	private void renderDefaultPingIcon(int color, @Nullable CrosshairIndicatorBatch batch) {
		final var icon = PingIcon.DEFAULT;
		final var offset = -icon.size / 2.0;
		matrices.pushPose();
		MathUtils.rotateZ(matrices, icon.rotation);
		matrices.translate(offset, offset, 0);
		if (batch == null) guiGraphics.fill(0, 0, icon.size, icon.size, color);
		else batch.fill(matrices.last().pose(), icon.size, color);
		matrices.popPose();
	}

	public void renderTexture(ResourceLocation texture, int size, int color) {
		final var offset = size / -2;
		final float a = FastColor.ARGB32.alpha(color) / 255f;
		final float r = FastColor.ARGB32.red(color) / 255f;
		final float g = FastColor.ARGB32.green(color) / 255f;
		final float b = FastColor.ARGB32.blue(color) / 255f;

		RenderSystem.setShaderColor(r, g, b, a);
		RenderSystem.enableBlend();

		try {
			guiGraphics.blit(
				texture,
				offset,
				offset,
				0,
				0,
				0,
				size,
				size,
				size,
				size
			);
		} finally {
			RenderSystem.disableBlend();
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		}
	}

	public void renderArrowIcon(int color) {
		renderTexture(ARROW_TEXTURE_ID, ARROW_ICON_SIZE, color);
	}

	void renderArrowIcon(int color, @Nullable CrosshairIndicatorBatch batch) {
		if (batch == null) renderArrowIcon(color);
		else batch.texture(matrices.last().pose(), true, ARROW_ICON_SIZE, color);
	}

	@NotNullByDefault
	enum PingIcon {
		ITEM(16, 0f),
		TEXTURE(12, 0f),
		DEFAULT(5, (float)(Math.PI / 4.0));

		private final int size;
		private final float rotation;

		PingIcon(int size, float rotation) {
			this.size = size;
			this.rotation = rotation;
		}

		double projectedHalfWidth(float bearing) {
			final var localBearing = (double)bearing - rotation;
			return size * 0.5 * (Math.abs(Math.cos(localBearing)) + Math.abs(Math.sin(localBearing)));
		}
	}
}
