package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;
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
	void batchesTheLegacyPixelSequenceWithCallerPoseDepthAndArgb() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.pose().translate(10, 20, 7);
		graphics.pose().scale(2, 3, 4);
		var caller = new Matrix4f(graphics.pose().last().pose());
		var batch = new WheelQuadBatch(graphics);
		SpatialOverlayRenderer.drawGuides(batch, SHORT_GUIDE, state(SHORT_GUIDE, 2.5, -1.5, 0.5, 0.5), 0.5);
		batch.finish();

		// Hand-rounded legacy samples: four divider pixels, then three circle pixels.
		// The divider's last pixel is also the first two samples of the reversed stroke.
		@Unmodifiable List<Vertex> pixels = graphics.batches().stream().flatMap(b -> b.vertices().stream()).toList();
		assertEquals(7 * 4, pixels.size());
		// The composed XY map is (15 + x, 15.5 + 1.5*y); local z=0 maps to 7.
		// Half the 0xAA guide base alpha is the exact 0x55 fade byte.
		int argb = 0x55A0A0A0;
		assertQuad(pixels, 0, quad(14, 15.5f, 1, 1.5f, 7, argb));
		assertQuad(pixels, 1, quad(15, 15.5f, 1, 1.5f, 7, argb));
		assertQuad(pixels, 2, quad(15, 17, 1, 1.5f, 7, argb));
		for (int i = 3; i <= 5; i++) assertQuad(pixels, i, quad(16, 17, 1, 1.5f, 7, argb));
		assertQuad(pixels, 6, quad(15, 17, 1, 1.5f, 7, argb));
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
		// Fixed default-size fixture: divider dominant span is 43*cos(27.5°) (38..39),
		// and every radius-24 circle chord's dominant span is between 1.11 and 1.58 px.
		// Including both ends gives 8*40 + 96*3 = 608 rectangles, not a configurable default assertion.
		assertEquals(608 * 4, vertices.size());
		for (int i = 0; i < vertices.size(); i += 4) {
			float left = Float.POSITIVE_INFINITY, top = Float.POSITIVE_INFINITY;
			for (int j = i; j < i + 4; j++) {
				left = Math.min(left, vertices.get(j).x());
				top = Math.min(top, vertices.get(j).y());
			}
			assertQuad(vertices, i / 4, quad(left, top, 1, 1, 0, 0x88A0A0A0));
		}
	}

	@Test
	void quantizedTransparentGuidesLeavePendingGuiWorkUnsubmitted() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.queueMarker(RenderType.gui(), BEFORE);
		// Positive fade, but 0xAA * 0.002 stays below half an alpha byte.
		var batch = new WheelQuadBatch(graphics);
		SpatialOverlayRenderer.drawGuides(batch, SHORT_GUIDE, state(SHORT_GUIDE, 0, 0, 1, 0.002), 0.002);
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
}
