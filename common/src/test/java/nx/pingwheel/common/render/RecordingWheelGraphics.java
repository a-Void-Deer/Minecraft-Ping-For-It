package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.SequencedMap;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stock GuiGraphics fill, text and managed lifecycle; only terminal buffers and clip changes are recorded. */
@NotNullByDefault
public final class RecordingWheelGraphics extends GuiGraphics {

	@NotNullByDefault record Vertex(float x, float y, float z, int argb) {}
	@NotNullByDefault record Clip(int left, int top, int right, int bottom) {}
	@NotNullByDefault interface Event {}
	@NotNullByDefault record Batch(RenderType type, @Unmodifiable List<Vertex> vertices, @Nullable Clip clip) implements Event {}
	@NotNullByDefault record ClipChange(@Nullable Clip clip) implements Event {}

	private final RecordingBuffers buffers;
	private int flushCalls;
	private int scissorRestores;
	private @Nullable RuntimeException scissorRestoreFailure;

	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	public RecordingWheelGraphics() throws ReflectiveOperationException { this(new RecordingBuffers()); }
	public static Font markerFont() { return new MarkerFont(); }

	private RecordingWheelGraphics(RecordingBuffers buffers) throws ReflectiveOperationException {
		super(headlessMinecraft(), buffers);
		this.buffers = buffers;
	}

	private static Minecraft headlessMinecraft() throws ReflectiveOperationException {
		// GuiGraphics reads only the unused sprite manager in its constructor.
		var unsafe = Class.forName("sun.misc.Unsafe");
		var field = unsafe.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return Minecraft.class.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), Minecraft.class));
	}

	static RenderType foreignType() { return RenderType.guiOverlay(); }

	void queueMarker(RenderType type, int color) {
		queueMarker(type, 0, -24, color);
	}

	void queueMarker(RenderType type, int x, int y, int color) {
		var consumer = bufferSource().getBuffer(type);
		for (Vertex vertex : quad(x, y, 1, 1, 0, color)) {
			consumer.addVertex(vertex.x(), vertex.y(), vertex.z()).setColor(vertex.argb());
		}
	}

	@Unmodifiable List<Event> events() { return List.copyOf(buffers.events); }

	@Unmodifiable List<Batch> batches() {
		return buffers.events.stream().filter(Batch.class::isInstance).map(Batch.class::cast).toList();
	}

	public void failWhenSubmitting(int argb) { buffers.failingColor = argb; }
	void failWhenRestoringScissor(RuntimeException failure) { scissorRestoreFailure = failure; }
	int scissorRestores() { return scissorRestores; }
	int pendingGlyphs() { return buffers.foreign.pending.size(); }

	@Override public int guiWidth() { return 640; }
	@Override public int guiHeight() { return 360; }

	int flushCalls() { return flushCalls; }

	@Override public void flush() {
		flushCalls++;
		buffers.endBatch();
	}

	// Record clip calls, not their GL or implicit managed flush effects.
	@Override public void enableScissor(int left, int top, int right, int bottom) {
		assertNull(buffers.clip, "the fixture only uses non-nested clips");
		buffers.clip = new Clip(left, top, right, bottom);
		buffers.events.add(new ClipChange(buffers.clip));
	}

	@Override public void disableScissor() {
		scissorRestores++;
		if (scissorRestoreFailure != null) throw scissorRestoreFailure;
		buffers.clip = null;
		buffers.events.add(new ClipChange(null));
	}

	static @Unmodifiable List<Vertex> quad(float left, float top, float width, float height, float z, int argb) {
		float right = left + width, bottom = top + height;
		// Vanilla GuiGraphics.fill starts at the bottom right and walks up that edge.
		return List.of(new Vertex(right, bottom, z, argb), new Vertex(right, top, z, argb),
			new Vertex(left, top, z, argb), new Vertex(left, bottom, z, argb));
	}

	static void assertQuad(@Unmodifiable List<Vertex> vertices, int index, @Unmodifiable List<Vertex> expected) {
		@Unmodifiable List<Vertex> actual = vertices.subList(index * 4, index * 4 + 4);
		int start = actual.indexOf(expected.getFirst());
		assertTrue(start >= 0, () -> "missing expected corner of quad " + index + ": " + actual);
		for (int i = 0; i < 4; i++) {
			assertEquals(expected.get(i), actual.get((start + i) % 4), "GUI corners and winding of quad " + index);
		}
	}

	/** A single fixed foreign route suffices to exercise the real BufferSource.endBatch drain order. */
	@NotNullByDefault
	private static final class RecordingBuffers extends MultiBufferSource.BufferSource {
		private final List<Event> events = new ArrayList<>();
		private final Vertices gui = new Vertices();
		private final Vertices foreign = new Vertices();
		private @Nullable Clip clip;
		private @Nullable Integer failingColor;

		RecordingBuffers() { super(null, fixedRoutes()); }

		private static SequencedMap<RenderType, @Nullable ByteBufferBuilder> fixedRoutes() {
			var fixed = new LinkedHashMap<RenderType, @Nullable ByteBufferBuilder>();
			fixed.put(foreignType(), null); // Only the key participates in the inherited batch drain.
			return fixed;
		}

		@Override public VertexConsumer getBuffer(RenderType type) {
			if (type == foreignType()) return foreign;
			assertSame(RenderType.gui(), type, "wheel fills must use the vanilla GUI route");
			lastSharedType = type;
			return gui;
		}

		@Override public void endBatch(RenderType type) {
			var lane = type == foreignType() ? foreign : gui;
			assertFalse(lane.needsColor, "a GUI vertex cannot be submitted without its color");
			@Nullable Integer fail = failingColor;
			if (fail != null && lane.pending.stream().anyMatch(v -> v.argb() == fail)) {
				throw new IllegalStateException("injected submission failure");
			}
			if (!lane.pending.isEmpty()) {
				events.add(new Batch(type, List.copyOf(lane.pending), clip));
				lane.pending.clear();
			}
			if (type == lastSharedType) lastSharedType = null;
		}
	}

	@NotNullByDefault
	private static final class Vertices implements VertexConsumer {
		private final List<Vertex> pending = new ArrayList<>();
		private float x, y, z;
		private boolean needsColor;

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

	/** Fixed metrics, and one foreign marker in lieu of a rasterized glyph. Real drawString still drains it. */
	@NotNullByDefault
	static final class MarkerFont extends Font {
		private final StringSplitter metrics = new StringSplitter((code, style) -> 6);

		MarkerFont() { super(id -> { throw new AssertionError("no glyph rasterization"); }, false); }
		@Override public StringSplitter getSplitter() { return metrics; }
		@Override public int width(FormattedText text) { return (int) Math.ceil(metrics.stringWidth(text)); }

		@Override public int drawInBatch(FormattedCharSequence label, float x, float y, int color, boolean shadow,
			Matrix4f matrix, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
			buffers.getBuffer(foreignType()).addVertex(matrix, x, y, 0).setColor(color);
			return 0;
		}
	}
}
