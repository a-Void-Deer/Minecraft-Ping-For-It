package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Stream;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuideLine;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuidePaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.render.SpatialOverlayTransitions.State;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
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
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void batchesTheLegacyPixelSequenceWithCallerPoseDepthAndArgb() throws ReflectiveOperationException {
		var graphics = new RecordingGraphics();
		graphics.pose().translate(10, 20, 7);
		graphics.pose().scale(2, 3, 4);
		var caller = new Matrix4f(graphics.pose().last().pose());
		SpatialOverlayRenderer.drawGuides(graphics, SHORT_GUIDE, state(SHORT_GUIDE, 2.5, -1.5, 0.5, 0.5), 0.5);

		// Hand-rounded legacy samples: four divider pixels, then three circle pixels.
		// The divider's last pixel is also the first two samples of the reversed stroke.
		@Unmodifiable List<Vertex> pixels = graphics.buffers.batches.getLast();
		assertEquals(7 * 4, pixels.size());
		// The composed XY map is (15 + x, 15.5 + 1.5*y); local z=0 maps to 7.
		// Half the legacy guide alpha byte 0x55 is 42.5, rounded to 0x2B.
		int argb = 0x2B8A8A8A;
		assertQuad(pixels, 0, quad(14, 15.5f, 1, 1.5f, 7, argb));
		assertQuad(pixels, 1, quad(15, 15.5f, 1, 1.5f, 7, argb));
		assertQuad(pixels, 2, quad(15, 17, 1, 1.5f, 7, argb));
		for (int i = 3; i <= 5; i++) assertQuad(pixels, i, quad(16, 17, 1, 1.5f, 7, argb));
		assertQuad(pixels, 6, quad(15, 17, 1, 1.5f, 7, argb));
		assertEquals(caller, graphics.pose().last().pose());
		assertTrue(graphics.pose().clear(), "the guide cannot leave a frame on the caller's pose stack");
	}

	@Test
	void keepsTheDefaultSizeRootGuidesInOneBatchBetweenGuiLayers() throws ReflectiveOperationException {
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
		var graphics = new RecordingGraphics();
		graphics.queueEarlierLayer();
		SpatialOverlayRenderer.drawGuides(graphics, guide, state(guide, 0, 0, 1, 0.8), 0.8);
		graphics.fill(0, -24, 1, -23, AFTER);

		var batches = graphics.buffers.batches;
		assertEquals(3, batches.size(), "earlier GUI layer, one guide batch, then later GUI layer");
		assertEquals(quad(0, -24, 1, 1, 0, BEFORE), batches.getFirst());
		assertEquals(quad(0, -24, 1, 1, 0, AFTER), batches.getLast());
		@Unmodifiable List<Vertex> vertices = batches.get(1);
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
			assertQuad(vertices, i / 4, quad(left, top, 1, 1, 0, 0x448A8A8A));
		}
	}

	@Test
	void quantizedTransparentGuidesLeavePendingGuiWorkUnsubmitted() throws ReflectiveOperationException {
		var graphics = new RecordingGraphics();
		graphics.queueEarlierLayer();
		// Positive fade, but 0x55 * 0.005 < half an alpha byte.
		SpatialOverlayRenderer.drawGuides(graphics, SHORT_GUIDE, state(SHORT_GUIDE, 0, 0, 1, 0.005), 0.005);
		assertTrue(graphics.buffers.batches.isEmpty(), "a transparent guide cannot flush the earlier layer");
		graphics.fill(0, -24, 1, -23, AFTER);
		assertEquals(List.of(Stream.concat(quad(0, -24, 1, 1, 0, BEFORE).stream(),
			quad(0, -24, 1, 1, 0, AFTER).stream()).toList()), graphics.buffers.batches,
			"both markers remain together, without any guide vertices");
	}

	private static State<VisualKey, Paint> state(GuidePaint guide, double x, double y, double scale, double alpha) {
		return new State<>(new VisualKey("guide", "root", ""), x, y, scale, alpha, true, guide, 0);
	}

	@NotNullByDefault
	private record Vertex(float x, float y, float z, int argb) {}

	private static @Unmodifiable List<Vertex> quad(float left, float top, float width, float height, float z, int argb) {
		float right = left + width, bottom = top + height;
		// Minecraft 1.21.1 GuiGraphics.fill starts at the bottom right and walks up that edge.
		return List.of(new Vertex(right, bottom, z, argb), new Vertex(right, top, z, argb),
			new Vertex(left, top, z, argb), new Vertex(left, bottom, z, argb));
	}

	private static void assertQuad(@Unmodifiable List<Vertex> vertices, int index, @Unmodifiable List<Vertex> expected) {
		@Unmodifiable List<Vertex> actual = vertices.subList(index * 4, index * 4 + 4);
		int start = actual.indexOf(expected.getFirst());
		assertTrue(start >= 0, () -> "missing expected corner of quad " + index + ": " + actual);
		for (int i = 0; i < 4; i++) {
			assertEquals(expected.get(i), actual.get((start + i) % 4), "GUI corners and winding of quad " + index);
		}
	}

	@NotNullByDefault
	private static final class RecordingGraphics extends GuiGraphics {
		private final RecordingBuffers buffers;

		RecordingGraphics() throws ReflectiveOperationException { this(new RecordingBuffers()); }

		private RecordingGraphics(RecordingBuffers buffers) throws ReflectiveOperationException {
			super(headlessMinecraft(), buffers);
			this.buffers = buffers;
		}

		private static Minecraft headlessMinecraft() throws ReflectiveOperationException {
			// Only GuiGraphics' constructor reads the unused sprite manager. Do not launch the client.
			var unsafe = Class.forName("sun.misc.Unsafe");
			var field = unsafe.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			return Minecraft.class.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), Minecraft.class));
		}

		void queueEarlierLayer() {
			var consumer = bufferSource().getBuffer(RenderType.gui());
			for (Vertex vertex : quad(0, -24, 1, 1, 0, BEFORE)) {
				consumer.addVertex(vertex.x(), vertex.y(), vertex.z()).setColor(vertex.argb());
			}
		}

		@Override public void flush() { buffers.commit(); }
	}

	@NotNullByDefault
	private static final class RecordingBuffers extends MultiBufferSource.BufferSource implements VertexConsumer {
		private final List<@Unmodifiable List<Vertex>> batches = new ArrayList<>();
		private final List<Vertex> pending = new ArrayList<>();
		private float x, y, z;
		private boolean needsColor;

		RecordingBuffers() { super(null, new LinkedHashMap<>()); } // No native builder: only the recording route is used.

		@Override public VertexConsumer getBuffer(RenderType type) {
			assertSame(RenderType.gui(), type, "guides use the same layer as vanilla GUI fill");
			return this;
		}

		void commit() {
			assertFalse(needsColor, "a GUI vertex cannot be submitted without its color");
			batches.add(List.copyOf(pending));
			pending.clear();
		}

		@Override public VertexConsumer addVertex(float x, float y, float z) {
			assertFalse(needsColor, "previous vertex is missing its color");
			this.x = x;
			this.y = y;
			this.z = z;
			needsColor = true;
			return this;
		}

		@Override public VertexConsumer setColor(int r, int g, int b, int a) {
			assertTrue(needsColor, "color must belong to a vertex");
			pending.add(new Vertex(x, y, z, (a << 24) | (r << 16) | (g << 8) | b));
			needsColor = false;
			return this;
		}

		@Override public VertexConsumer setUv(float u, float v) { throw new AssertionError("unexpected UV"); }
		@Override public VertexConsumer setUv1(int u, int v) { throw new AssertionError("unexpected UV1"); }
		@Override public VertexConsumer setUv2(int u, int v) { throw new AssertionError("unexpected UV2"); }
		@Override public VertexConsumer setNormal(float x, float y, float z) { throw new AssertionError("unexpected normal"); }
	}
}
