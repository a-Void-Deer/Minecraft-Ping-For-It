package nx.pingwheel.common.render;

import net.minecraft.client.gui.GuiGraphics;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.math.MathUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

@NotNullByDefault
public class DirectionIndicatorRenderer {
	private DirectionIndicatorRenderer() {}

	/**
	 * Builds the frame-local indicator state from the current GUI viewport and
	 * client configuration. Returns {@code null} when the indicator is off.
	 */
	static @Nullable Frame prepare(GuiGraphics guiGraphics, ClientConfig config) {
		final var position = config.getDirectionIndicatorPosition();

		if (position == DirectionIndicatorPosition.OFF) {
			return null;
		}

		return new Frame(
			position,
			(float)config.getDirectionIndicatorRadius(),
			DirectionIndicatorGeometry.viewport(
				guiGraphics.guiWidth(),
				guiGraphics.guiHeight(),
				(float)config.getSafeZoneLeft(),
				(float)config.getSafeZoneRight(),
				(float)config.getSafeZoneTop(),
				(float)config.getSafeZoneBottom()));
	}

	static void draw(DrawContext ctx, MarkerView ping, Frame frame) {
		final var screenPos = ping.getScreenPos();

		if (screenPos == null) {
			return;
		}

		final var placement = DirectionIndicatorGeometry.placeIfRequired(
			frame.position(),
			screenPos,
			frame.viewport(),
			frame.radius());

		if (placement != null) {
			drawPlacement(ctx, ping, placement);
		}
	}

	private static void drawPlacement(
		DrawContext ctx,
		MarkerView ping,
		DirectionIndicatorGeometry.Placement placement) {
		final var config = ClientConfig.HANDLER.getConfig();
		final var m = ctx.getMatrices();
		final var pingScale = ping.getScale();
		final var pingSize = config.getPingSize() / 100f;
		final var pingAngle = placement.angle();
		final var anchor = placement.anchor();
		final var indicatorOffsetX = Math.cos(pingAngle + Math.PI) * 12;
		final var indicatorOffsetY = Math.sin(pingAngle + Math.PI) * 12;

		m.pushPose();
		{
			m.translate(anchor.x, anchor.y, 0f);

			final var pingColor = RenderColorPolicy.markerColor(ping.getPingColor());

			m.pushPose();
			{
				m.scale(pingScale, pingScale, 1f);
				m.translate(indicatorOffsetX, indicatorOffsetY, 0);
				ctx.renderPing(ping.getItemStack(), config.isItemIconVisible(), pingColor);
			}
			m.popPose();

			m.pushPose();
			{
				MathUtils.rotateZ(m, pingAngle);
				m.scale(pingSize, pingSize, 1f);

				m.scale(0.25f, 0.25f, 1f);
				m.translate(-5f, 0f, 0f);
				ctx.renderArrowIcon(pingColor);
			}
			m.popPose();
		}
		m.popPose();
	}

	@NotNullByDefault
	record Frame(
		DirectionIndicatorPosition position,
		float radius,
		DirectionIndicatorGeometry.Viewport viewport) {}
}
