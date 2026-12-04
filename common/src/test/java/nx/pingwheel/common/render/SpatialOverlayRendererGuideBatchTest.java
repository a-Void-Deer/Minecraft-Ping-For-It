package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.render.RecordingWheelGraphics.Batch;
import nx.pingwheel.common.render.RecordingWheelGraphics.Vertex;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuideLine;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuidePaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.render.SpatialOverlayTransitions.State;

import static nx.pingwheel.common.render.RecordingWheelGraphics.assertQuad;
import static nx.pingwheel.common.render.RecordingWheelGraphics.quad;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Records the production GUI guide submission up to the vertex and flush boundary, without GL. */
@NotNullByDefault
class SpatialOverlayRendererGuideBatchTest {

	private static final int BEFORE = 0xA1325476;
	private static final int AFTER = 0xB1674523;
	private static final GuidePaint SHORT_GUIDE = new GuidePaint(
		List.of(new GuideLine(-1.25, -0.5, 1.25, 1.0)),
		List.of(new GuideLine(1.25, 1.0, -0.25, 1.0)));

	@BeforeAll
	static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test
	void batchesTheDividerStrokeCircleAndCallerPoseDepthAndArgb() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.pose().translate(10, 20, 7);
		graphics.pose().scale(2, 3, 4);
		var caller = new Matrix4f(graphics.pose().last().pose());
		var batch = new WheelQuadBatch(graphics);
		SpatialOverlayRenderer.drawGuides(batch, SHORT_GUIDE, state(SHORT_GUIDE, 2.5, -1.5, 0.5, 0.5), 0.5);
		batch.finish();

		// Hand-rounded legacy samples: the divider's four core pixels and dark rim,
		// then the three circle pixels. The circle's middle sample repeats its
		// predecessor, preserving the established line rasterization.
		@Unmodifiable List<Vertex> pixels = graphics.batches().stream().flatMap(b -> b.vertices().stream()).toList();
		assertEquals(11 * 4, pixels.size());
		// The composed XY map is (15 + x, 15.5 + 1.5y); local z=0 maps to 7.
		// Half the divider layers' alpha bytes are 0x80; half the guide alpha byte
		// 0x55 is 42.5, rounded to 0x2B.
		int edge = 0x80101010;
		int core = 0x80FFFFFF;
		assertQuad(pixels, 0, quad(13, 14, 4, 1.5f, 7, edge));
		assertQuad(pixels, 1, quad(13, 15.5f, 1, 1.5f, 7, edge));
		assertQuad(pixels, 2, quad(16, 15.5f, 2, 1.5f, 7, edge));
		assertQuad(pixels, 3, quad(13, 17, 2, 1.5f, 7, edge));
		assertQuad(pixels, 4, quad(17, 17, 1, 1.5f, 7, edge));
		assertQuad(pixels, 5, quad(14, 18.5f, 4, 1.5f, 7, edge));
		assertQuad(pixels, 6, quad(14, 15.5f, 2, 1.5f, 7, core));
		assertQuad(pixels, 7, quad(15, 17, 2, 1.5f, 7, core));
		assertQuad(pixels, 8, quad(16, 17, 1, 1.5f, 7, 0x2B8A8A8A));
		assertQuad(pixels, 9, quad(16, 17, 1, 1.5f, 7, 0x2B8A8A8A));
		assertQuad(pixels, 10, quad(15, 17, 1, 1.5f, 7, 0x2B8A8A8A));
		assertEquals(caller, graphics.pose().last().pose());
		assertTrue(graphics.pose().clear(), "the guide cannot leave a frame on the caller's pose stack");
	}

	@Test
	void keepsTheDefaultSizeRootGuidesInOneBatchAfterAKnownHardDrain() throws ReflectiveOperationException {
		var choices = new ArrayList<SpatialController.ChoiceView>();
		for (int i = 0; i < 8; i++) {
			double span = i % 2 == 0 ? 55.0 : 35.0;
			String id = "entry-" + i;
			choices.add(new SpatialController.ChoiceView(id, id, null, false, false, false, false, false,
				i * 45.0 - span / 2.0, span, null));
		}
		int radius = 24;
		int chordCount = 96;
		var circle = new ArrayList<GuideLine>(chordCount);
		for (int i = 0; i < chordCount; i++) {
			double start = 2.0 * Math.PI * i / chordCount;
			double end = 2.0 * Math.PI * ((i + 1) % chordCount) / chordCount;
			circle.add(new GuideLine(radius * Math.sin(start), -radius * Math.cos(start),
				radius * Math.sin(end), -radius * Math.cos(end)));
		}
		var guide = new GuidePaint(SpatialOverlayRenderer.menuBoundaries(choices, radius, 67), circle);
		var graphics = new RecordingWheelGraphics();
		graphics.queueMarker(RenderType.gui(), BEFORE);
		var batch = new WheelQuadBatch(graphics);
		batch.hardFlush();
		SpatialOverlayRenderer.drawGuides(batch, guide, state(guide, 0, 0, 1, 0.8), 0.8);
		batch.finish();
		graphics.fill(0, -24, 1, -23, AFTER);

		@Unmodifiable List<Batch> batches = graphics.batches();
		assertEquals(3, batches.size(), "earlier GUI layer, one guide batch, then later GUI layer");
		assertEquals(quad(0, -24, 1, 1, 0, BEFORE), batches.getFirst().vertices());
		assertEquals(quad(0, -24, 1, 1, 0, AFTER), batches.getLast().vertices());
		@Unmodifiable List<Vertex> vertices = batches.get(1).vertices();
		assertEquals(Set.of(SpatialOverlayRenderer.withAlpha(SpatialOverlayRenderer.DIVIDER_EDGE_COLOR, 0.8),
			SpatialOverlayRenderer.withAlpha(SpatialOverlayRenderer.DIVIDER_CORE_COLOR, 0.8),
			SpatialOverlayRenderer.withAlpha(SpatialOverlayRenderer.GUIDE_COLOR, 0.8)),
			vertices.stream().map(Vertex::argb).collect(Collectors.toSet()),
			"dividers use their rim and core layers while the circle keeps the translucent guide grey");
		for (int i = 0; i < vertices.size(); i += 4) {
			assertHorizontalPixelRun(vertices, i / 4);
		}
	}

	@Test
	void quantizedTransparentGuidesLeavePendingGuiWorkUnsubmitted() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.queueMarker(RenderType.gui(), BEFORE);
		// Positive fade, but both the 255-alpha divider base and the 0x55 circle
		// base quantize to zero: 255 * 0.001 and 0x55 * 0.001 are below half an alpha byte.
		var batch = new WheelQuadBatch(graphics);
		SpatialOverlayRenderer.drawGuides(batch, SHORT_GUIDE, state(SHORT_GUIDE, 0, 0, 1, 0.001), 0.001);
		batch.finish();
		assertTrue(graphics.batches().isEmpty(), "a transparent guide cannot flush the earlier layer");
		graphics.fill(0, -24, 1, -23, AFTER);
		assertEquals(List.of(Stream.concat(quad(0, -24, 1, 1, 0, BEFORE).stream(),
			quad(0, -24, 1, 1, 0, AFTER).stream()).toList()),
			graphics.batches().stream().map(Batch::vertices).toList(),
			"both markers remain together, without any guide vertices");
	}

	private static State<VisualKey, Paint> state(GuidePaint guide, double x, double y, double scale, double alpha) {
		return new State<>(new VisualKey("guide", "root", ""), x, y, scale, alpha, true, guide, 0);
	}

	/** Every guide layer emits integer, one-pixel-tall horizontal runs. */
	private static void assertHorizontalPixelRun(@Unmodifiable List<Vertex> vertices, int index) {
		float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
		float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
		for (int i = index * 4; i < index * 4 + 4; i++) {
			Vertex vertex = vertices.get(i);
			minX = Math.min(minX, vertex.x());
			maxX = Math.max(maxX, vertex.x());
			minY = Math.min(minY, vertex.y());
			maxY = Math.max(maxY, vertex.y());
		}
		assertEquals(1.0f, maxY - minY, "a guide run is exactly one pixel tall");
		assertTrue(maxX - minX >= 1.0f);
		assertEquals(minX, (float) Math.round(minX), "left edge is on a GUI pixel");
		assertEquals(minY, (float) Math.round(minY), "top edge is on a GUI pixel");
		assertEquals(maxX, (float) Math.round(maxX), "right edge is on a GUI pixel");
		assertEquals(maxY, (float) Math.round(maxY), "bottom edge is on a GUI pixel");
	}
}
