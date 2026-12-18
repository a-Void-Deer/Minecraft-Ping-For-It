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
import static nx.pingwheel.common.render.MarkerHudDraw.Stage;

@NotNullByDefault
public class OverlayRenderer {
	private OverlayRenderer() {}

	public static void draw(GuiGraphics guiGraphics, float tickDelta) {
		final @Unmodifiable List<MarkerView> renderViews = MarkerOverlayState.INSTANCE.renderViews();

		if (Game == null || Game.player == null || Game.level == null || renderViews.isEmpty()) {
			return;
		}

		final ClientConfig config;
		final MarkerHudLayout layout;
		final String dimension;
		try {
			config = ClientConfig.HANDLER.getConfig();
			layout = new MarkerHudLayout(config, Game.font);
			dimension = Game.level.dimension().location().toString();
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			MarkerHudDraw.Preparation.HUD.failed(failure, () -> "views=" + renderViews.size());
			return;
		}
		@Nullable DirectionIndicatorRenderer.Frame frame = null;
		double framebufferScale = LOCAL_STROKE_ONLY;
		try {
			frame = DirectionIndicatorRenderer.prepare(guiGraphics, config, layout.iconScale);
			framebufferScale = frame != null ? frame.framebufferScale() : Game.getWindow().getGuiScale();
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			MarkerHudDraw.Preparation.POINTERS.failed(failure, () -> "dimension=" + dimension + " views=" + renderViews.size());
		}
		draw(guiGraphics, renderViews, dimension, frame,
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
		var draw = new MarkerHudDraw(submitMesh, markerItemPainter);
		try {
			if (frame != null && frame.position() == DirectionIndicatorPosition.CROSSHAIR && !frame.clip().isEmpty()) {
				final var ctx = new DrawContext(graphics, draw, framebufferScale);
				try (var batch = new CrosshairIndicatorBatch(graphics, frame.clip(), draw, depth)) {
					drawPass(ctx, views, dimension, frame, batch, null, drawMarker, draw);
					draw.stage = Stage.SUBMIT;
					batch.submit();
					draw.stage = Stage.CLEANUP;
				}
			}

			// Draw ordinary geometry after the clipped pass so an equal-Z marker
			// still wins its tie with its own pointer. Both passes use the same Z slots.
			draw.stage = Stage.HUD;
			try (var batch = new MarkerHudBatch(graphics, draw, depth)) {
				final var ctx = new DrawContext(graphics, draw, framebufferScale, batch);
				drawPass(ctx, views, dimension, frame, null, batch, drawMarker, draw);
				draw.stage = Stage.SUBMIT;
				batch.submit();
				draw.stage = Stage.CLEANUP;
			}
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			draw.aborted(failure, dimension, views.size(), frame);
			throw failure;
		}
	}

	private static void drawPass(DrawContext ctx, @Unmodifiable List<MarkerView> views, String dimension,
		@Nullable DirectionIndicatorRenderer.Frame frame, @Nullable CrosshairIndicatorBatch crosshairBatch,
		@Nullable MarkerHudBatch hudBatch, BiConsumer<DrawContext, MarkerView> drawMarker, MarkerHudDraw draw) {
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
					draw.stage = Stage.SUBMIT;
					hudBatch.beginSlot();
				}

				draw.view = view;
				if (frame != null && drawIndicators) {
					draw.stage = Stage.POINTER;
					DirectionIndicatorRenderer.draw(ctx, view, screenPos, frame, crosshairBatch);
				}

				if (crosshairBatch == null && !behindCamera) {
					draw.stage = Stage.MARKER;
					drawMarker.accept(ctx, view);
				}
				draw.view = null;
				draw.stage = Stage.HUD;
			}
			draw.stage = Stage.CLEANUP;
		} finally {
			// Vanilla item rendering can throw after it has pushed a pose of its own.
			while (matrices.last() != parentPose && !matrices.clear()) {
				matrices.popPose();
			}
		}
	}
}
