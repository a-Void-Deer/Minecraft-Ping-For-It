package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CPU ordering, batching and cleanup for marker labels with vanilla and extended glyph layouts. */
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
	void equivalentExtendedGlyphLayoutsMergeAndSortByActualByteStride() throws Exception {
		@NotNull var first = extendedGlyphFormat();
		@NotNull var second = extendedGlyphFormat();
		assertNotSame(first, second);
		assertEquals(first, second);
		assertEquals(51, first.getVertexSize());
		@NotNull var near = new Glyph(32, -16f, TEXT);
		assertGlyphOrder(first, second, List.of(near, new Glyph(128, -32f, 0xFFAA4488)), List.of(1, 0));
		assertGlyphOrder(first, second, List.of(near, new Glyph(128, -16f, 0xFFAA4488)), List.of(0, 1));
	}

	@Test
	void glyphSortUsesPositionOffsetInBytesNotFloats() throws Exception {
		@NotNull var format = VertexFormat.builder().add("Color", VertexFormatElement.COLOR)
			.add("Position", VertexFormatElement.POSITION).add("UV0", VertexFormatElement.UV0)
			.add("UV2", VertexFormatElement.UV2).build();
		assertGlyphOrder(format, format, List.of(new Glyph(32, -16f, TEXT), new Glyph(128, -32f, 0xFFAA4488)), List.of(1, 0));

		// POSITION starts at byte 39 and ends at the last byte of each 51-byte vertex.
		@NotNull var positionLast = VertexFormat.builder().add("Color", VertexFormatElement.COLOR)
			.add("UV0", VertexFormatElement.UV0).add("UV2", VertexFormatElement.UV2)
			.padding(23).add("Position", VertexFormatElement.POSITION).build();
		// A three-cycle distinguishes a destination-to-source order from its inverse. The far glyphs tie.
		assertGlyphOrder(positionLast, positionLast, List.of(
			new Glyph(32, -16f, TEXT),
			new Glyph(128, -32f, 0xFFAA4488, new Uv(0.125f, 0.75f), 0x003000A0),
			new Glyph(224, -32f, 0xFF117744, new Uv(0.625f, 0.25f), 0x00D00040)), List.of(1, 2, 0));
	}

	@Test
	void sameStrideAndMaskOnlyMergeConsecutiveMatchingGlyphLayouts() throws Exception {
		@NotNull var a = DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP;
		@NotNull var b = DefaultVertexFormat.PARTICLE;
		assertEquals(a.getVertexSize(), b.getVertexSize());
		assertEquals(a.getElementsMask(), b.getElementsMask());
		assertNotEquals(a.getOffset(VertexFormatElement.COLOR), b.getOffset(VertexFormatElement.COLOR));
		@NotNull var graphics = new RecordingWheelGraphics();
		graphics.queueMarker(RecordingWheelGraphics.foreignType(), HOST);
		@NotNull var sink = new RecordingSubmitter(graphics);
		@NotNull var page = new GlyphPage();
		try (@NotNull var batch = new MarkerHudBatch(graphics, sink, new RecordingDepth())) {
			page.draw(batch, a, 32, -16f, TEXT);
			page.draw(batch, a, 64, -16f, TEXT);
			page.draw(batch, b, 96, -16f, TEXT);
			page.draw(batch, b, 128, -16f, TEXT);
			page.draw(batch, a, 160, -16f, TEXT);
			batch.submit();
		}
		@NotNull @Unmodifiable List<@NotNull Submission> meshes = sink.submissions();
		assertEquals(List.of(a, b, a), meshes.stream().map(Submission::format).toList());
		assertEquals(List.of(8, 8, 4), meshes.stream().map(Submission::vertices).toList());
		assertEquals(List.of(32f, 64f, 96f, 128f, 160f), meshes.stream()
			.flatMap((@NotNull Submission mesh) -> mesh.quads().stream()).map(Quad::x).toList());
		assertEquals(new Quad(96f, 32f, -16f, TEXT, new Uv(0.25f, 0.5f)), meshes.get(1).quads().getFirst());
		assertTrue(sink.hostFlushedBeforeFirstSubmit);
		assertEquals(1, graphics.flushCalls());
	}

	@Test
	void failedSeparateGlyphSubmissionStopsWithoutReplayAndRestoresDepth() throws Exception {
		@NotNull var graphics = new RecordingWheelGraphics();
		@NotNull var depth = new RecordingDepth();
		@NotNull var page = new GlyphPage();
		@NotNull var extended = extendedGlyphFormat();
		@NotNull var failure = new IllegalStateException("second glyph submission");
		@NotNull var sink = new RecordingSubmitter(graphics);
		try (@NotNull var batch = new MarkerHudBatch(graphics, (@NotNull RenderType type, @NotNull MeshData mesh, int tint) -> {
			sink.submit(type, mesh, tint);
			if (sink.submissions.size() == 2) {
				depth.enabled = true;
				depth.function = GL11.GL_ALWAYS;
				depth.write(false);
				throw failure;
			}
		}, depth)) {
			page.draw(batch, extended, 32, -16f, TEXT);
			page.draw(batch, page.format(), 64, -16f, TEXT);
			page.draw(batch, extended, 96, -16f, TEXT);
			assertSame(failure, assertThrows(IllegalStateException.class, batch::submit));
		}
		@NotNull @Unmodifiable List<@NotNull Submission> attempts = sink.submissions();
		assertEquals(List.of(extended, page.format()), attempts.stream().map(Submission::format).toList());
		assertEquals(List.of(4, 4), attempts.stream().map(Submission::vertices).toList());
		assertEquals(32f, attempts.getFirst().quads().getFirst().x());
		assertEquals(64f, attempts.getLast().quads().getFirst().x());
		assertEquals(1, graphics.flushCalls());
		assertEquals(1, depth.restores);
		assertFalse(depth.enabled);
		assertEquals(GL11.GL_GREATER, depth.function);
		assertTrue(depth.writeEnabled());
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

	private static @NotNull VertexFormat extendedGlyphFormat() {
		// Keep UV and light at the tail: rounding 51 down to 48 reads known attributes, not padding, as Z.
		return VertexFormat.builder().add("Position", VertexFormatElement.POSITION).add("Color", VertexFormatElement.COLOR)
			.padding(23).add("UV0", VertexFormatElement.UV0).add("UV2", VertexFormatElement.UV2).build();
	}

	@NotNullByDefault
	private record Glyph(int x, float z, int color, @NotNull Uv uv, @Nullable Integer lightOverride) {
		Glyph(int x, float z, int color) { this(x, z, color, new Uv(0.25f, 0.5f), null); }
	}

	private static void assertGlyphOrder(@NotNull VertexFormat first, @NotNull VertexFormat following,
		@NotNull @Unmodifiable List<@NotNull Glyph> input, @NotNull @Unmodifiable List<@NotNull Integer> order) throws Exception {
		@NotNull var graphics = new RecordingWheelGraphics();
		@NotNull var page = new GlyphPage();
		@NotNull var draws = new ArrayList<@NotNull RenderType>();
		try (@NotNull var batch = new MarkerHudBatch(graphics, (@NotNull RenderType type, @NotNull MeshData mesh, int tint) -> {
			draws.add(type);
			assertEquals(28, type.format().getVertexSize(), "the page still declares vanilla glyphs");
			assertEquals(first, mesh.drawState().format());
			assertEquals(VertexFormat.Mode.QUADS, mesh.drawState().mode());
			assertEquals(4 * input.size(), mesh.drawState().vertexCount());
			assertEquals(4 * input.size() * first.getVertexSize(), mesh.vertexBuffer().remaining());
			assertEquals(6 * input.size(), mesh.drawState().indexCount());
			for (int slot = 0; slot < input.size(); slot++) assertDrawnGlyph(mesh, slot, input.get(order.get(slot)));
		}, new RecordingDepth())) {
			for (int i = 0; i < input.size(); i++) {
				@NotNull var glyph = input.get(i);
				page.font.uv = glyph.uv();
				page.font.lightOverride = glyph.lightOverride();
				page.draw(batch, i == 0 ? first : following, glyph.x(), glyph.z(), glyph.color());
			}
			batch.submit();
		}
		assertEquals(List.of(page), draws, "disjoint glyphs with equivalent layouts share one mesh");
	}

	private static void assertDrawnGlyph(@NotNull MeshData mesh, int slot, @NotNull Glyph glyph) {
		@NotNull var format = mesh.drawState().format();
		@NotNull var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
		@Nullable var indices = mesh.indexBuffer();
		int width = mesh.drawState().indexType().bytes;
		if (indices != null) {
			indices.order(ByteOrder.nativeOrder());
			assertEquals(mesh.drawState().indexCount() * width, indices.remaining());
		}
		// Follow the submitted triangles, including the sequential QUADS fallback when no indices are supplied.
		int @NotNull @Unmodifiable [] corners = { 0, 1, 2, 2, 3, 0 };
		for (int i = 0; i < corners.length; i++) {
			int corner = corners[i];
			int vertex = slot * 4 + corner;
			if (indices != null) {
				int index = indices.position() + (slot * 6 + i) * width;
				vertex = width == Short.BYTES ? Short.toUnsignedInt(indices.getShort(index)) : indices.getInt(index);
			}
			int base = bytes.position() + vertex * format.getVertexSize();
			int position = base + format.getOffset(VertexFormatElement.POSITION);
			int uv = base + format.getOffset(VertexFormatElement.UV0);
			assertEquals(corner >= 2 ? glyph.x() + GLYPH_WIDTH : glyph.x(), bytes.getFloat(position));
			assertEquals(corner == 1 || corner == 2 ? 32f + GLYPH_HEIGHT : 32f, bytes.getFloat(position + 4));
			assertEquals(glyph.z(), bytes.getFloat(position + 8));
			assertEquals(glyph.color(), readArgb(bytes, base + format.getOffset(VertexFormatElement.COLOR)));
			assertEquals(glyph.uv().u(), bytes.getFloat(uv));
			assertEquals(glyph.uv().v(), bytes.getFloat(uv + 4));
			int light = glyph.lightOverride() == null ? LightTexture.FULL_BRIGHT : glyph.lightOverride();
			int uv2 = base + format.getOffset(VertexFormatElement.UV2);
			assertEquals(light & 0xFFFF, Short.toUnsignedInt(bytes.getShort(uv2)));
			assertEquals(light >>> 16, Short.toUnsignedInt(bytes.getShort(uv2 + 2)));
		}
	}

	private static int readArgb(@NotNull ByteBuffer bytes, int offset) {
		return (Byte.toUnsignedInt(bytes.get(offset + 3)) << 24) | (Byte.toUnsignedInt(bytes.get(offset)) << 16)
			| (Byte.toUnsignedInt(bytes.get(offset + 1)) << 8) | Byte.toUnsignedInt(bytes.get(offset + 2));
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
	private record Submission(@NotNull RenderType type, @NotNull VertexFormat format, int vertices,
		@NotNull @Unmodifiable List<@NotNull Quad> quads) {
		static @NotNull Submission copy(@NotNull RenderType type, @NotNull MeshData mesh) {
			@NotNull var state = mesh.drawState();
			@NotNull var format = state.format();
			int stride = format.getVertexSize(), count = state.vertexCount();
			int position = format.getOffset(VertexFormatElement.POSITION);
			int color = format.contains(VertexFormatElement.COLOR) ? format.getOffset(VertexFormatElement.COLOR) : -1;
			int uv = format.contains(VertexFormatElement.UV0) ? format.getOffset(VertexFormatElement.UV0) : -1;
			@NotNull var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
			@NotNull var quads = new ArrayList<@NotNull Quad>(count / 4);
			for (int vertex = 0; vertex < count; vertex += 4) {
				int offset = vertex * stride;
				@Nullable Integer argb = color < 0 ? null : readArgb(bytes, offset + color);
				@Nullable Uv texture = uv < 0 ? null : new Uv(bytes.getFloat(offset + uv), bytes.getFloat(offset + uv + 4));
				quads.add(new Quad(bytes.getFloat(offset + position), bytes.getFloat(offset + position + 4),
					bytes.getFloat(offset + position + 8), argb, texture));
			}
			return new Submission(type, format, count, List.copyOf(quads));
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

	/** One material. Only the private builder sees the layout chosen for this glyph run. */
	@NotNullByDefault
	private static final class GlyphPage extends RenderType {
		private final @NotNull DummyFont font = new DummyFont();
		private final @NotNull FormattedCharSequence glyph = FormattedCharSequence.forward("g", Style.EMPTY);
		private @NotNull VertexFormat layout = DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP;
		private boolean building;

		GlyphPage() {
			super("test_glyph_page", DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS,
				512, false, true, () -> {}, () -> {});
			font.pages.put(glyph, this);
		}

		void draw(@NotNull MarkerHudBatch batch, @NotNull VertexFormat layout, int x, float z, int color) {
			this.layout = layout;
			batch.text(new Matrix4f().translation(x, 32f, z), font, glyph, 0, color);
		}

		@NotNull VertexConsumer buffer(@NotNull MultiBufferSource buffers) {
			building = true;
			try { return buffers.getBuffer(this); }
			finally { building = false; }
		}

		@Override public @NotNull VertexFormat format() { return building ? layout : super.format(); }
	}

	/** One real text-page quad; no width metrics or glyph lookups are requested. */
	@NotNullByDefault
	private static final class DummyFont extends Font {
		private @NotNull Uv uv = new Uv(0.25f, 0.5f);
		private @Nullable Integer lightOverride;
		private final Map<FormattedCharSequence, RenderType> pages = new IdentityHashMap<>();

		DummyFont() { super(id -> { throw new AssertionError("glyph lookup must not be requested"); }, false); }

		FormattedCharSequence label(String value, ResourceLocation page) {
			var text = FormattedCharSequence.forward(value, Style.EMPTY);
			pages.put(text, RenderType.text(page));
			return text;
		}

		@Override
		public int drawInBatch(@NotNull FormattedCharSequence text, float x, float y, int color, boolean shadow,
			@NotNull Matrix4f pose, @NotNull MultiBufferSource buffers, @NotNull DisplayMode mode, int background, int light) {
			@Nullable RenderType page = pages.get(text);
			if (page == null) throw new AssertionError("unregistered formatted text");
			@NotNull var vertices = page instanceof @NotNull GlyphPage glyph ? glyph.buffer(buffers) : buffers.getBuffer(page);
			float right = x + GLYPH_WIDTH, bottom = y + GLYPH_HEIGHT;
			if (lightOverride != null) light = lightOverride;
			vertices.addVertex(pose, x, y, 0f).setColor(color).setUv(uv.u(), uv.v()).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, x, bottom, 0f).setColor(color).setUv(uv.u(), uv.v()).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, right, bottom, 0f).setColor(color).setUv(uv.u(), uv.v()).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, right, y, 0f).setColor(color).setUv(uv.u(), uv.v()).setUv2(light & 0xFFFF, light >>> 16);
			return (int)right;
		}
	}
}
