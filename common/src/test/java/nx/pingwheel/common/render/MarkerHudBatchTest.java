package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;

import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CPU ordering, batching and cleanup for marker labels, through real text RenderTypes. */
@NotNullByDefault
class MarkerHudBatchTest {

	private static final ResourceLocation PAGE_A = ResourceLocation.fromNamespaceAndPath("pingforit", "test_font_a");
	private static final ResourceLocation PAGE_B = ResourceLocation.fromNamespaceAndPath("pingforit", "test_font_b");
	private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath("pingforit", "test_skin");
	private static final int BACKGROUND = 0x40101010, TEXT = 0xFF336699, HOST = 0xCC335577;
	private static final float GLYPH_WIDTH = 12f, GLYPH_HEIGHT = 9f;

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test
	void disjointRowsInOneSlotShareSubmissions() throws Exception {
		@Unmodifiable List<Submission> two = renderRows(2);
		@Unmodifiable List<Submission> four = renderRows(4);
		assertEquals(two.size(), four.size(), "a disjoint row inside one marker must not add a submission");
		assertEquals(4, quads(two, null));
		assertEquals(8, quads(four, null));
	}

	@Test
	void overlappingBackgroundKeepsItsOrderAtEqualAndNearerDepths() throws Exception {
		assertBackgroundAfterGlyph(-16f, -16f, true);
		assertBackgroundAfterGlyph(-32f, -16f, false);
	}

	@Test
	void fontPagesAndPortraitKeepPainterOrderAndTextureCoordinates() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var sink = new RecordingSubmitter(graphics);
		var font = new DummyFont();
		var first = font.label("first", PAGE_A);
		var second = font.label("second", PAGE_B);
		var pose = new Matrix4f().translation(64f, 48f, -16f);
		try (var batch = new MarkerHudBatch(graphics, sink, new RecordingDepth())) {
			batch.beginSlot();
			batch.text(pose, font, first, 0, 0xFF44AA22);
			batch.portrait(new Matrix4f(pose).translate(4f, 0f, 0f), SKIN);
			batch.text(new Matrix4f(pose).translate(6f, 0f, 0f), font, second, 0, 0xFFCC7722);
			batch.submit();
		}
		@Unmodifiable List<Submission> submissions = sink.submissions();
		int firstIndex = indexOf(submissions, submission -> submission.type() == RenderType.text(PAGE_A));
		int portraitIndex = indexOf(submissions, submission -> submission.quads().getFirst().color() == null);
		int secondIndex = indexOf(submissions, submission -> submission.type() == RenderType.text(PAGE_B));
		assertTrue(firstIndex >= 0 && firstIndex < portraitIndex && portraitIndex < secondIndex,
			"font pages and the portrait keep painter order");
		@Unmodifiable List<Quad> portrait = submissions.get(portraitIndex).quads();
		assertEquals(new Uv(8f / 64f, 8f / 64f), portrait.get(0).uv());
		assertEquals(new Uv(40f / 64f, 8f / 64f), portrait.get(1).uv());
	}

	@Test
	void posedTextKeepsColorAndUvAfterPoseMutation() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var sink = new RecordingSubmitter(graphics);
		var font = new DummyFont();
		var glyph = font.label("typed", PAGE_A);
		var pose = new Matrix4f().translation(80.25f, 60.5f, -32f);
		try (var batch = new MarkerHudBatch(graphics, sink, new RecordingDepth())) {
			batch.beginSlot();
			batch.text(pose, font, glyph, 4, TEXT);
			pose.translate(1_000f, -500f, 7f).scale(2f, 3f, 1f);
			batch.submit();
		}
		@Unmodifiable List<Submission> submissions = sink.submissions();
		var text = submissions.get(indexOf(submissions, submission -> submission.type() == RenderType.text(PAGE_A)));
		assertEquals(new Quad(84.25f, 60.5f, -32f, TEXT, new Uv(0.25f, 0.5f)), text.quads().getFirst());
	}

	@Test
	void pendingHostFlushAndCloseDoNotReplayTheQueue() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var sink = new RecordingSubmitter(graphics);
		var depth = new RecordingDepth();
		var font = new DummyFont();
		var glyph = font.label("host", PAGE_A);
		graphics.queueMarker(RecordingWheelGraphics.foreignType(), HOST);
		var pose = new Matrix4f().translation(10f, 20f, -16f);
		int submitted;
		try (var batch = new MarkerHudBatch(graphics, sink, depth)) {
			batch.beginSlot();
			batch.text(pose, font, glyph, 0, TEXT);
			assertTrue(sink.submissions().isEmpty());
			assertEquals(0, graphics.flushCalls());
			batch.submit();
			assertTrue(sink.hostFlushedBeforeFirstSubmit, "buffered host work drains before the first private mesh");
			assertEquals(HOST, graphics.batches().getFirst().vertices().getFirst().argb());
			submitted = sink.submissions().size();
			batch.beginSlot();
			batch.fill(pose, 0f, 0f, 8f, 8f, BACKGROUND);
			batch.text(pose, font, glyph, 0, TEXT);
		}
		assertEquals(submitted, sink.submissions().size(), "close abandons the pending row");
		assertEquals(1, graphics.flushCalls(), "close does not drain the host again");
		assertEquals(1, depth.restores, "captured depth is restored once");
		assertFalse(depth.enabled);
		assertEquals(GL11.GL_GREATER, depth.function);
	}

	@Test
	void nativeItemsBracketOverlappingTextAndPortraitWithoutFlushingTheHostPerPlate() throws Exception {
		var font = new DummyFont();
		var glyph = font.label("overlap", PAGE_A);
		var stack = new ItemStack(Items.STICK);
		for (boolean plate : List.of(false, true)) {
			var graphics = new RecordingWheelGraphics();
			graphics.queueMarker(RecordingWheelGraphics.foreignType(), HOST);
			var sink = new RecordingSubmitter(graphics);
			var depth = new RecordingDepth();
			depth.write(false);
			var meshesAtItem = new ArrayList<Integer>();
			try (var batch = new MarkerHudBatch(graphics, sink, depth)) {
				var ctx = new DrawContext(graphics, (context, item) -> {
					assertTrue(depth.writeEnabled(), "even an item opening the pass needs writable depth");
					meshesAtItem.add(sink.submissions().size());
				}, DrawContext.LOCAL_STROKE_ONLY, batch);
				graphics.pose().translate(40f, 24f, -16f);
				batch.beginSlot();
				ctx.renderPing(stack, true, plate, 0xFFFF0000);
				var pose = graphics.pose().last().pose();
				batch.text(pose, font, glyph, 0, TEXT);
				batch.portrait(pose, SKIN);
				batch.beginSlot();
				graphics.pose().translate(0f, 0f, 16f);
				ctx.renderPing(stack, true, plate, 0xFF0000FF);
				batch.submit();
			}
			@Unmodifiable List<Submission> meshes = sink.submissions();
			assertEquals(plate ? List.of(1, 4) : List.of(0, 2), meshesAtItem);
			assertEquals(meshesAtItem.getLast(), meshes.size(), "no deferred or replayed plate");
			assertEquals(RenderType.text(PAGE_A), meshes.get(meshesAtItem.getFirst()).type());
			assertEquals(2, meshes.get(meshesAtItem.getFirst() + 1).quads().size(), "both portrait layers");
			if (plate) {
				assertEquals(RenderColorPolicy.itemBackplateColor(0xFFFF0000), meshes.getFirst().quads().getFirst().color());
				assertEquals(RenderColorPolicy.itemBackplateColor(0xFF0000FF), meshes.getLast().quads().getFirst().color());
			}
			assertTrue(sink.hostFlushedBeforeFirstSubmit);
			assertEquals(1, graphics.flushCalls());
			assertFalse(depth.writeEnabled(), "restore the caller's disabled write mask");
		}
	}

	@Test
	void thousandsOfOffscreenGlyphsSurvivePrivateStorageReuseWithOneHostFlush() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var sink = new RecordingSubmitter(graphics);
		var font = new DummyFont();
		var glyph = font.label("bulk", PAGE_A);
		int count = 8_000;
		try (var batch = new MarkerHudBatch(graphics, sink, new RecordingDepth())) {
			for (int index = 0; index < count; index++) {
				batch.beginSlot();
				batch.text(new Matrix4f().translation(10_000f, 10_000f, -1f - index), font, glyph, 0, TEXT);
			}
			batch.submit();
		}
		@Unmodifiable List<Submission> submissions = sink.submissions();
		assertEquals(count, quads(submissions, TEXT), "every offscreen glyph is retained");
		assertEquals(count * 4, submissions.stream().mapToInt(Submission::vertices).sum(),
			"all vertices survive private storage reuse");
		assertEquals(1, graphics.flushCalls(), "private drains keep the single host boundary");
	}

	private static @Unmodifiable List<Submission> renderRows(int count) throws Exception {
		var graphics = new RecordingWheelGraphics();
		var sink = new RecordingSubmitter(graphics);
		var font = new DummyFont();
		var glyph = font.label("row", PAGE_A);
		try (var batch = new MarkerHudBatch(graphics, sink, new RecordingDepth())) {
			batch.beginSlot();
			for (int index = 0; index < count; index++) {
				var pose = new Matrix4f().translation(100f, 20f + index * 16f, -16f);
				batch.fill(pose, -2f, -2f, 34f, 9f, BACKGROUND);
				batch.text(pose, font, glyph, 2, TEXT);
			}
			assertTrue(sink.submissions().isEmpty(), "rows must not submit while the marker slot is open");
			assertEquals(0, graphics.flushCalls(), "a row must not flush the host");
			batch.submit();
		}
		return sink.submissions();
	}

	private static void assertBackgroundAfterGlyph(float glyphZ, float backgroundZ, boolean sameSlot) throws Exception {
		var graphics = new RecordingWheelGraphics();
		var sink = new RecordingSubmitter(graphics);
		var font = new DummyFont();
		var glyph = font.label("overhang", PAGE_A);
		int background = 0x66336699;
		try (var batch = new MarkerHudBatch(graphics, sink, new RecordingDepth())) {
			batch.beginSlot();
			batch.text(new Matrix4f().translation(40f, 24f, glyphZ), font, glyph, 4, TEXT);
			if (!sameSlot) batch.beginSlot();
			// The glyph spans x 4..16 and this background starts at 12.
			batch.fill(new Matrix4f().translation(40f, 24f, backgroundZ), 12f, 0f, 48f, 9f, background);
			batch.submit();
		}
		@Unmodifiable List<Submission> submissions = sink.submissions();
		int textIndex = indexOf(submissions, submission -> submission.type() == RenderType.text(PAGE_A));
		int fillIndex = indexOf(submissions, submission -> submission.type() == RenderType.gui());
		assertTrue(textIndex >= 0 && fillIndex > textIndex, "the background paints after the earlier glyph");
		assertEquals(glyphZ, submissions.get(textIndex).quads().getFirst().z(), 1e-4f);
		assertEquals(backgroundZ, submissions.get(fillIndex).quads().getFirst().z(), 1e-4f);
	}

	private static int quads(@Unmodifiable List<Submission> submissions, @Nullable Integer color) {
		return (int)submissions.stream().flatMap(submission -> submission.quads().stream())
			.filter(quad -> color == null || color.equals(quad.color())).count();
	}

	private static int indexOf(@Unmodifiable List<Submission> submissions, Predicate<Submission> test) {
		for (int index = 0; index < submissions.size(); index++) if (test.test(submissions.get(index))) return index;
		return -1;
	}

	@NotNullByDefault private record Uv(float u, float v) {}
	@NotNullByDefault private record Quad(float x, float y, float z, @Nullable Integer color, @Nullable Uv uv) {}

	@NotNullByDefault
	private record Submission(RenderType type, int vertices, @Unmodifiable List<Quad> quads) {
		static Submission copy(RenderType type, MeshData mesh) {
			var state = mesh.drawState();
			var format = state.format();
			int stride = format.getVertexSize(), count = state.vertexCount();
			int position = format.getOffset(VertexFormatElement.POSITION);
			int color = format.contains(VertexFormatElement.COLOR) ? format.getOffset(VertexFormatElement.COLOR) : -1;
			int uv = format.contains(VertexFormatElement.UV0) ? format.getOffset(VertexFormatElement.UV0) : -1;
			var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
			var quads = new ArrayList<Quad>(count / 4);
			for (int vertex = 0; vertex < count; vertex += 4) {
				int offset = vertex * stride;
				@Nullable Integer argb = color < 0 ? null : (Byte.toUnsignedInt(bytes.get(offset + color + 3)) << 24)
					| (Byte.toUnsignedInt(bytes.get(offset + color)) << 16)
					| (Byte.toUnsignedInt(bytes.get(offset + color + 1)) << 8)
					| Byte.toUnsignedInt(bytes.get(offset + color + 2));
				@Nullable Uv texture = uv < 0 ? null : new Uv(bytes.getFloat(offset + uv), bytes.getFloat(offset + uv + 4));
				quads.add(new Quad(bytes.getFloat(offset + position), bytes.getFloat(offset + position + 4),
					bytes.getFloat(offset + position + 8), argb, texture));
			}
			return new Submission(type, count, List.copyOf(quads));
		}
	}

	@NotNullByDefault
	private static final class RecordingSubmitter implements CrosshairIndicatorBatch.MeshSubmitter {
		private final RecordingWheelGraphics graphics;
		private final List<Submission> submissions = new ArrayList<>();
		private boolean hostFlushedBeforeFirstSubmit;

		RecordingSubmitter(RecordingWheelGraphics graphics) { this.graphics = graphics; }

		@Override public void submit(RenderType type, MeshData mesh, int tint) {
			if (submissions.isEmpty()) hostFlushedBeforeFirstSubmit = graphics.flushCalls() == 1 && graphics.batches().size() == 1;
			submissions.add(Submission.copy(type, mesh));
		}

		@Unmodifiable List<Submission> submissions() { return List.copyOf(submissions); }
	}

	@NotNullByDefault
	private static final class RecordingDepth implements CrosshairIndicatorBatch.DepthAccess {
		private boolean enabled;
		private boolean write = true;
		private int function = GL11.GL_GREATER;
		private int restores;

		@Override public boolean enabled() { return enabled; }
		@Override public int function() { return function; }
		@Override public boolean writeEnabled() { return write; }
		@Override public void write(boolean enabled) { write = enabled; }
		@Override public void restore(boolean value, int valueFunction) {
			restores++;
			enabled = value;
			function = valueFunction;
		}
	}

	/** One real text-page quad; no width metrics or glyph lookups are requested. */
	@NotNullByDefault
	private static final class DummyFont extends Font {
		private static final Uv GLYPH_UV = new Uv(0.25f, 0.5f);
		private final Map<FormattedCharSequence, RenderType> pages = new IdentityHashMap<>();

		DummyFont() { super(id -> { throw new AssertionError("glyph lookup must not be requested"); }, false); }

		FormattedCharSequence label(String value, ResourceLocation page) {
			var text = FormattedCharSequence.forward(value, Style.EMPTY);
			pages.put(text, RenderType.text(page));
			return text;
		}

		@Override
		public int drawInBatch(FormattedCharSequence text, float x, float y, int color, boolean shadow,
			Matrix4f pose, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
			@Nullable RenderType page = pages.get(text);
			if (page == null) throw new AssertionError("unregistered formatted text");
			var vertices = buffers.getBuffer(page);
			float right = x + GLYPH_WIDTH, bottom = y + GLYPH_HEIGHT;
			vertices.addVertex(pose, x, y, 0f).setColor(color).setUv(GLYPH_UV.u(), GLYPH_UV.v()).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, x, bottom, 0f).setColor(color).setUv(GLYPH_UV.u(), GLYPH_UV.v()).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, right, bottom, 0f).setColor(color).setUv(GLYPH_UV.u(), GLYPH_UV.v()).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, right, y, 0f).setColor(color).setUv(GLYPH_UV.u(), GLYPH_UV.v()).setUv2(light & 0xFFFF, light >>> 16);
			return (int)right;
		}
	}
}
