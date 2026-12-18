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
import static nx.pingwheel.common.render.DrawContext.ARROW_BODY_HALF_SIDE;
import static nx.pingwheel.common.render.DrawContext.LOCAL_STROKE_ONLY;

@NotNullByDefault
public class DirectionIndicatorRenderer {
	private DirectionIndicatorRenderer() {}
	private static final DirectionIndicatorGeometry.CrosshairClip NO_CLIP =
		new DirectionIndicatorGeometry.CrosshairClip(0, 0, 0, 0);

	/**
	 * Builds the frame-local indicator state from the current GUI viewport and
	 * client configuration. Returns {@code null} when the indicator is off.
	 */
	static @Nullable Frame prepare(GuiGraphics guiGraphics, ClientConfig config, float iconScale) {
		final var position = config.getDirectionIndicatorPosition();

		if (position == DirectionIndicatorPosition.OFF) {
			return null;
		}

		var clip = NO_CLIP;
		final var window = Game.getWindow();
		final var framebufferScale = window.getGuiScale();
		if (position == DirectionIndicatorPosition.CROSSHAIR) {
			// GuiGraphics.guiWidth/Height are rounded up, but the HUD projection and
			// scissor conversion use the actual framebuffer dimensions and scale.
			clip = DirectionIndicatorGeometry.crosshairClip(window.getWidth() / framebufferScale, window.getHeight() / framebufferScale);
		}

		return new Frame(
			position,
			(float)config.getDirectionIndicatorRadius(),
			iconScale,
			config.isItemIconVisible(),
			config.isItemIconBackplateVisible(),
			DirectionIndicatorGeometry.viewport(
				guiGraphics.guiWidth(),
				guiGraphics.guiHeight(),
				(float)config.getSafeZoneLeft(),
				(float)config.getSafeZoneRight(),
				(float)config.getSafeZoneTop(),
				(float)config.getSafeZoneBottom()),
			clip, framebufferScale);
	}

	static void draw(DrawContext ctx, MarkerView ping, ScreenPos screenPos, Frame frame,
		@Nullable CrosshairIndicatorBatch batch) {
		final var companionScale = frame.iconScale() * ping.getDistanceFactor();
		final @Nullable ItemStack itemStack = ping.getItemStack();
		final DrawContext.PingIcon icon;
		final @Nullable DirectionIndicatorGeometry.Layout layout;
		final int pingColor;
		try {
			icon = DrawContext.selectPingIcon(itemStack, frame.drawItemIcon(), frame.drawItemBackplate());
			layout = DirectionIndicatorGeometry.layoutIfRequired(frame.position(), screenPos, frame.viewport(),
				frame.clip(), frame.radius(), companionScale, frame.iconScale(), icon, frame.framebufferScale());
			if (layout == null) return;
			pingColor = RenderColorPolicy.markerColor(ping.getPingColor());
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			MarkerHudDraw.Preparation.POINTER.failed(failure, () -> ping.diagnosticContext() + " mode=" + frame.position());
			return;
		}
		// Opening a clip can flush host geometry. Nothing after this point is a local layout failure.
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

			if (Float.isFinite(iconOffset)) {
				m.pushPose();
				// The layout already includes icon scale; translate in GUI pixels before scaling.
				m.translate(Math.cos(pingAngle) * iconOffset, Math.sin(pingAngle) * iconOffset, 0);
				m.scale(companionScale, companionScale, 1f);
				ctx.renderPing(itemStack, icon, pingColor, batch);
				m.popPose();
			}

			m.pushPose();
			{
				MathUtils.rotateZ(m, pingAngle);
				m.scale(frame.iconScale(), frame.iconScale(), 1f);

				m.scale(ARROW_ICON_SCALE, ARROW_ICON_SCALE, 1f);
				m.translate(-ARROW_BODY_HALF_SIDE, 0f, 0f);
				final var halfSide = DirectionIndicatorGeometry.arrowPaintHalfSide(frame.iconScale(), frame.framebufferScale());
				ctx.renderArrowIcon(pingColor, batch, halfSide);
			}
			m.popPose();
		}
		m.popPose();
	}

	@NotNullByDefault
	record Frame(
		DirectionIndicatorPosition position,
		float radius,
		float iconScale,
		boolean drawItemIcon,
		boolean drawItemBackplate,
		DirectionIndicatorGeometry.Viewport viewport,
		DirectionIndicatorGeometry.CrosshairClip clip,
		double framebufferScale) {
		Frame(DirectionIndicatorPosition position, float radius, float iconScale, boolean drawItemIcon, boolean drawItemBackplate,
			DirectionIndicatorGeometry.Viewport viewport, DirectionIndicatorGeometry.CrosshairClip clip) {
			this(position, radius, iconScale, drawItemIcon, drawItemBackplate, viewport, clip, LOCAL_STROKE_ONLY);
		}
	}
}
