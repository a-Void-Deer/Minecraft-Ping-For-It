package nx.pingwheel.common.render;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.math.MathUtils;
import nx.pingwheel.common.math.ScreenPos;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static nx.pingwheel.common.CommonClient.Game;
import static nx.pingwheel.common.render.DirectionIndicatorGeometry.ARROW_ICON_SCALE;
import static nx.pingwheel.common.render.DrawContext.ARROW_ICON_SIZE;

@NotNullByDefault
public class DirectionIndicatorRenderer {
	private DirectionIndicatorRenderer() {}
	private static final DirectionIndicatorGeometry.CrosshairClip NO_CLIP =
		new DirectionIndicatorGeometry.CrosshairClip(0, 0, 0, 0);

	/**
	 * Builds the frame-local indicator state from the current GUI viewport and
	 * client configuration. Returns {@code null} when the indicator is off.
	 */
	static @Nullable Frame prepare(GuiGraphics guiGraphics, ClientConfig config) {
		final var position = config.getDirectionIndicatorPosition();

		if (position == DirectionIndicatorPosition.OFF) {
			return null;
		}

		var clip = NO_CLIP;
		if (position == DirectionIndicatorPosition.CROSSHAIR) {
			// GuiGraphics.guiWidth/Height are rounded up, but the HUD projection and
			// scissor conversion use the actual framebuffer dimensions and scale.
			final var window = Game.getWindow();
			final var guiScale = window.getGuiScale();
			clip = DirectionIndicatorGeometry.crosshairClip(window.getWidth() / guiScale, window.getHeight() / guiScale);
		}

		return new Frame(
			position,
			(float)config.getDirectionIndicatorRadius(),
			config.getPingSize() / 100f,
			config.isItemIconVisible(),
			DirectionIndicatorGeometry.viewport(
				guiGraphics.guiWidth(),
				guiGraphics.guiHeight(),
				(float)config.getSafeZoneLeft(),
				(float)config.getSafeZoneRight(),
				(float)config.getSafeZoneTop(),
				(float)config.getSafeZoneBottom()),
			clip);
	}

	static void draw(DrawContext ctx, MarkerView ping, ScreenPos screenPos, Frame frame,
		@Nullable CrosshairIndicatorBatch batch) {
		final var pingScale = ping.getScale();
		final @Nullable ItemStack itemStack = ping.getItemStack();
		final var icon = DrawContext.selectPingIcon(itemStack, frame.drawItemIcon());
		final @Nullable DirectionIndicatorGeometry.Layout layout = DirectionIndicatorGeometry.layoutIfRequired(
			frame.position(), screenPos, frame.viewport(), frame.clip(), frame.radius(), pingScale, frame.pingSize(), icon);
		if (layout == null) {
			return;
		}
		if (batch != null) {
			batch.begin();
		}

		final var m = ctx.getMatrices();
		final var pingAngle = layout.angle();
		final var anchor = layout.anchor();
		final var iconOffset = layout.iconOffset();

		m.pushPose();
		{
			m.translate(anchor.x, anchor.y, 0f);

			final var pingColor = RenderColorPolicy.markerColor(ping.getPingColor());

			if (Float.isFinite(iconOffset)) {
				m.pushPose();
				// The layout already includes icon scale; translate in GUI pixels before scaling.
				m.translate(Math.cos(pingAngle) * iconOffset, Math.sin(pingAngle) * iconOffset, 0);
				m.scale(pingScale, pingScale, 1f);
				ctx.renderPing(itemStack, icon, pingColor, batch);
				m.popPose();
			}

			m.pushPose();
			{
				MathUtils.rotateZ(m, pingAngle);
				m.scale(frame.pingSize(), frame.pingSize(), 1f);

				m.scale(ARROW_ICON_SCALE, ARROW_ICON_SCALE, 1f);
				m.translate(-ARROW_ICON_SIZE / 2f, 0f, 0f);
				ctx.renderArrowIcon(pingColor, batch);
			}
			m.popPose();
		}
		m.popPose();
	}

	@NotNullByDefault
	record Frame(
		DirectionIndicatorPosition position,
		float radius,
		float pingSize,
		boolean drawItemIcon,
		DirectionIndicatorGeometry.Viewport viewport,
		DirectionIndicatorGeometry.CrosshairClip clip) {}
}
