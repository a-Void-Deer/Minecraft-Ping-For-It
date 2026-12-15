package nx.pingwheel.common.render;

import net.minecraft.client.gui.GuiGraphics;
import nx.pingwheel.common.client.marker.MarkerOverlayState;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.math.ScreenPos;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.function.BiConsumer;

import static nx.pingwheel.common.CommonClient.Game;
import static nx.pingwheel.common.render.DrawContext.LOCAL_STROKE_ONLY;

@NotNullByDefault
public class OverlayRenderer {
	private OverlayRenderer() {}

	public static void draw(GuiGraphics guiGraphics, float tickDelta) {
		final var config = ClientConfig.HANDLER.getConfig();
		final var renderViews = MarkerOverlayState.INSTANCE.renderViews();

		if (Game.player == null || Game.level == null || renderViews.isEmpty()) {
			return;
		}

		final var layout = new MarkerHudLayout(config, Game.font);
		final @Nullable DirectionIndicatorRenderer.Frame frame = DirectionIndicatorRenderer.prepare(guiGraphics, config, layout.iconScale);
		final var framebufferScale = frame != null ? frame.framebufferScale() : Game.getWindow().getGuiScale();
		draw(guiGraphics, renderViews, Game.level.dimension().location().toString(), frame,
			(ctx, view) -> PingLocationRenderer.draw(ctx, view, config, layout),
			CrosshairIndicatorBatch::submitMesh, CrosshairIndicatorBatch.NATIVE_DEPTH, DrawContext::renderGuiItemModel, framebufferScale);
	}

	static void draw(GuiGraphics graphics, @Unmodifiable List<MarkerView> views, String dimension,
		@Nullable DirectionIndicatorRenderer.Frame frame, BiConsumer<DrawContext, MarkerView> drawMarker,
		CrosshairIndicatorBatch.MeshSubmitter submitMesh) {
		draw(graphics, views, dimension, frame, drawMarker, submitMesh, CrosshairIndicatorBatch.NATIVE_DEPTH);
	}

	static void draw(GuiGraphics graphics, @Unmodifiable List<MarkerView> views, String dimension,
		@Nullable DirectionIndicatorRenderer.Frame frame, BiConsumer<DrawContext, MarkerView> drawMarker,
		CrosshairIndicatorBatch.MeshSubmitter submitMesh, CrosshairIndicatorBatch.DepthAccess depth) {
		draw(graphics, views, dimension, frame, drawMarker, submitMesh, depth, DrawContext::renderGuiItemModel);
	}

	static void draw(GuiGraphics graphics, @Unmodifiable List<MarkerView> views, String dimension,
		@Nullable DirectionIndicatorRenderer.Frame frame, BiConsumer<DrawContext, MarkerView> drawMarker,
		CrosshairIndicatorBatch.MeshSubmitter submitMesh, CrosshairIndicatorBatch.DepthAccess depth,
		DrawContext.MarkerItemPainter markerItemPainter) {
		draw(graphics, views, dimension, frame, drawMarker, submitMesh, depth, markerItemPainter,
			frame != null ? frame.framebufferScale() : LOCAL_STROKE_ONLY);
	}

	private static void draw(GuiGraphics graphics, @Unmodifiable List<MarkerView> views, String dimension,
		@Nullable DirectionIndicatorRenderer.Frame frame, BiConsumer<DrawContext, MarkerView> drawMarker,
		CrosshairIndicatorBatch.MeshSubmitter submitMesh, CrosshairIndicatorBatch.DepthAccess depth,
		DrawContext.MarkerItemPainter markerItemPainter, double framebufferScale) {
		if (frame != null && frame.position() == DirectionIndicatorPosition.CROSSHAIR && !frame.clip().isEmpty()) {
			final var ctx = new DrawContext(graphics, markerItemPainter, framebufferScale);
			try (var batch = new CrosshairIndicatorBatch(graphics, frame.clip(), submitMesh, depth)) {
				drawPass(ctx, views, dimension, frame, batch, null, drawMarker);
				batch.submit();
			}
		}

		// Draw ordinary geometry after the clipped pass so an equal-Z marker
		// still wins its tie with its own pointer. Both passes use the same Z slots.
		try (var batch = new MarkerHudBatch(graphics, submitMesh, depth)) {
			final var ctx = new DrawContext(graphics, markerItemPainter, framebufferScale, batch);
			drawPass(ctx, views, dimension, frame, null, batch, drawMarker);
			batch.submit();
		}
	}

	private static void drawPass(DrawContext ctx, @Unmodifiable List<MarkerView> views, String dimension,
		@Nullable DirectionIndicatorRenderer.Frame frame, @Nullable CrosshairIndicatorBatch crosshairBatch,
		@Nullable MarkerHudBatch hudBatch, BiConsumer<DrawContext, MarkerView> drawMarker) {
		final var matrices = ctx.getMatrices();
		final var parentPose = matrices.last();
		final var drawIndicators = frame != null
			&& (crosshairBatch != null || frame.position() == DirectionIndicatorPosition.SCREEN_EDGE);

		matrices.pushPose();
		try {
			matrices.translate(0f, 0f, -views.size() * 16f);
			for (var view : views) {
				final @Nullable ScreenPos screenPos = view.getScreenPos();
				if (screenPos == null || !view.getDimension().equals(dimension)) {
					continue;
				}

				final var behindCamera = screenPos.isBehindCamera();
				if (behindCamera && frame == null) {
					continue;
				}

				matrices.translate(0f, 0f, 16f);

				if (hudBatch != null && (drawIndicators || !behindCamera)) {
					hudBatch.beginSlot();
				}

				if (frame != null && drawIndicators) {
					DirectionIndicatorRenderer.draw(ctx, view, screenPos, frame, crosshairBatch);
				}

				if (crosshairBatch == null && !behindCamera) {
					drawMarker.accept(ctx, view);
				}
			}
		} finally {
			// Vanilla item rendering can throw after it has pushed a pose of its own.
			while (matrices.last() != parentPose && !matrices.clear()) {
				matrices.popPose();
			}
		}
	}
}
