package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.config.InventoryInteractionMode;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.render.SpatialInventoryTextFade.Snapshot;
import nx.pingwheel.common.render.SpatialInventoryView.Row;
import nx.pingwheel.common.render.SpatialInventoryView.Status;
import nx.pingwheel.common.render.SpatialOverlayRenderer.FooterPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.HeaderPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.PanelPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.RowPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Style;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.render.SpatialOverlayTransitions.State;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Records the production frame plan and native clipping calls, not framebuffer pixels. */
@NotNullByDefault
class SpatialInventoryMotionTest {
	private static final @NotNull Style ANIMATED = new Style(100, 100, 1, 1, 60, 1, false, false, 8, 100, 0.8, 0.8);
	private static final @NotNull Style REDUCED = new Style(100, 100, 1, 1, 60, 1, false, true, 8, 100, 0.8, 0.8);
	private static final @NotNull Style TALL_ANIMATED = new Style(100, 100, 1, 1, 60, 1, false, false, 8, 100, 0.8, 0.95);
	private static final @NotNull Style TALL_REDUCED = new Style(100, 100, 1, 1, 60, 1, false, true, 8, 100, 0.8, 0.95);
	private static final SpatialController.@NotNull Viewport VIEWPORT = new SpatialController.Viewport(1000, 360, 3, -4);

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	private static @NotNull SpatialInventoryView view(int total, int selected, double first, int count) {
		@NotNull @Unmodifiable List<@NotNull Row> rows = IntStream.range(0, total).mapToObj(i -> new Row("r" + i, "item", 1L,
			null, null, Status.UNCERTAIN, 0x100000 + i, new SpatialInventoryView.RowDisplay(Component.literal("item " + i)))).toList();
		return new SpatialInventoryView("preview", true, rows, selected, first, count, true, Status.READY, 20, -16)
			.withInteraction(InventoryInteractionMode.FREE).withNavigation(null, selected >= 0, selected >= 0);
	}

	@NotNullByDefault
	private record Label(@NotNull FormattedText text, double x, double width, int color) {}

	@NotNullByDefault
	private static final class TextHost implements SpatialInventoryTextFade.Host {
		private final @NotNull Snapshot initial = new Snapshot(0.25f, 0.75f, 0.5f, 0.625f, true, false);
		private @NotNull Snapshot state = initial;
		private @Nullable RecordingWheelGraphics checkDrained;
		private int captures;
		private float lastFade;
		@Override public @NotNull Snapshot capture() { captures++; return state; }
		@Override public void color(float red, float green, float blue, float alpha) {
			if (checkDrained != null) assertEquals(0, checkDrained.pendingGlyphs(), "no queued glyph may cross a modulation change");
			state = new Snapshot(red, green, blue, alpha, state.depthTest(), state.depthMask());
			if (alpha != initial.alpha()) lastFade = alpha;
		}
		@Override public void depthTest(boolean enabled) {
			state = new Snapshot(state.red(), state.green(), state.blue(), state.alpha(), enabled, state.depthMask());
		}
		@Override public void depthMask(boolean enabled) {
			state = new Snapshot(state.red(), state.green(), state.blue(), state.alpha(), state.depthTest(), enabled);
		}
	}

	@NotNullByDefault
	private record Glyph(Font.@NotNull DisplayMode mode, int color, @NotNull Snapshot host) {}

	@NotNullByDefault
	private static final class TextFont extends Font {
		private final @NotNull StringSplitter metrics = new StringSplitter((point, style) -> 6);
		private final @NotNull RecordingWheelGraphics graphics;
		private final @NotNull TextHost host;
		private final @NotNull List<@NotNull Glyph> glyphs = new ArrayList<>();
		private @Nullable RuntimeException failure;
		private boolean failLastRoute;

		TextFont(@NotNull RecordingWheelGraphics graphics, @NotNull TextHost host) {
			super(id -> { throw new AssertionError("no glyph rasterization"); }, false);
			this.graphics = graphics;
			this.host = host;
		}

		@Override public @NotNull StringSplitter getSplitter() { return metrics; }
		@Override public int width(@NotNull FormattedText text) { return (int) Math.ceil(metrics.stringWidth(text)); }
		@Override public int drawInBatch(@NotNull FormattedCharSequence label, float x, float y, int color, boolean shadow,
			@NotNull Matrix4f matrix, @NotNull MultiBufferSource buffers, @NotNull DisplayMode mode, int background, int light) {
			assertSame(graphics.bufferSource(), buffers);
			assertFalse(shadow);
			assertEquals(0, background);
			assertEquals(15728880, light);
			glyphs.add(new Glyph(mode, color, host.state));
			buffers.getBuffer(RecordingWheelGraphics.foreignType()).addVertex(matrix, x, y, 0).setColor(color);
			if (failure != null) throw failure;
			if (mode == DisplayMode.SEE_THROUGH) {
				// A font atlas switch can submit earlier glyphs inside drawInBatch.
				graphics.bufferSource().endBatch(RecordingWheelGraphics.foreignType());
				host.depthMask(true); // Simulate the native COLOR_WRITE shard's cleanup.
				if (failLastRoute) graphics.failWhenSubmitting(color);
				glyphs.add(new Glyph(mode, color, host.state));
				buffers.getBuffer(RecordingWheelGraphics.foreignType()).addVertex(matrix, x + 1, y, 0).setColor(color);
			}
			return 0;
		}
	}

	@NotNullByDefault
	private static final class Painter implements SpatialOverlayRenderer.FramePainter {
		private final SpatialOverlayRenderer.@NotNull Session session = new SpatialOverlayRenderer.Session();
		private final @NotNull List<@NotNull State<@NotNull VisualKey, @NotNull Paint>> states = new ArrayList<>();
		private final @NotNull StringSplitter metrics = new StringSplitter((point, style) -> 6);
		@Override public int lineHeight() { return 9; }
		@Override public int width(@NotNull FormattedText text) { return (int) metrics.stringWidth(text); }
		@Override public @NotNull StringSplitter splitter() { return metrics; }
		@Override public boolean paint(@NotNull State<@NotNull VisualKey, @NotNull Paint> state,
			SpatialOverlayRenderer.@Nullable NodeLayout layout, @NotNull Style style) {
			states.add(state);
			return true;
		}
		@Override public void connector(SpatialOverlayRenderer.@NotNull GuideLine line, double alpha) {}

		SpatialOverlayRenderer.@NotNull RowLayout draw(@NotNull SpatialInventoryView view, @NotNull Style style, long time) {
			states.clear();
			var origin = new SpatialController.Point(0, 0);
			var choices = view.retainedRowKey() == null ? List.<SpatialController.ChoiceView>of()
				: List.of(new SpatialController.ChoiceView("back", "Back", null, true, false, false, false, true, 0, 360, null));
			var radial = new SpatialController.Snapshot(true, origin, List.of(origin), null,
				List.of(new SpatialController.MenuView("surface", origin, origin, null, choices)), 12, false);
			return session.drawFrame(radial, view, null, null, style, time, VIEWPORT, VIEWPORT.width(), VIEWPORT.height(), this);
		}
		void close(long time) {
			states.clear();
			session.drawFrame(null, null, null, null, ANIMATED, time, VIEWPORT, VIEWPORT.width(), VIEWPORT.height(), this);
		}

		@NotNull State<@NotNull VisualKey, @NotNull Paint> state(@NotNull Class<? extends Paint> type) {
			return states.stream().filter(s -> type.isInstance(s.data())).findFirst().orElseThrow();
		}
		@NotNull @Unmodifiable List<@NotNull State<@NotNull VisualKey, @NotNull Paint>> rows() {
			return states.stream().filter(s -> s.data() instanceof RowPaint).toList();
		}
		SpatialInventoryMotion.@NotNull Frame motion() {
			return ((PanelPaint) state(PanelPaint.class).data()).geometry().motion();
		}
		@NotNull FormattedText header(double panelWidth) {
			@NotNull HeaderPaint header = (HeaderPaint) state(HeaderPaint.class).data();
			return SpatialOverlayRenderer.inventoryHeader(new HeaderPaint(panelWidth, header.height(), header.position(),
				header.status(), header.geometry()), 1, this::width, metrics).text();
		}
		@NotNull @Unmodifiable List<@NotNull Label> footer(double width) {
			var footer = (FooterPaint) state(FooterPaint.class).data();
			var labels = new ArrayList<Label>();
			SpatialOverlayRenderer.paintFooter(new FooterPaint(width, footer.height(), footer.backLeft(), footer.forwardAvailable(), footer.geometry()),
				1, this::width, metrics, (text, x, y, color) -> labels.add(new Label(text.text(), x, text.width(), color)));
			return List.copyOf(labels);
		}
	}

	@Test void indicatorDescribesTheWindowNotTheSelectionAndNeverDisplacesTheRows() {
		var painter = new Painter();
		painter.draw(view(4, 3, 0, 4), REDUCED, 0);
		assertNull(painter.motion().thumb());
		var before = (RowPaint) painter.state(RowPaint.class).data();
		painter.draw(view(8, 3, 0, 4), REDUCED, 1);
		var row = (RowPaint) painter.state(RowPaint.class).data();
		var panel = (PanelPaint) painter.state(PanelPaint.class).data();
		SpatialInventoryMotion.@Nullable Thumb first = painter.motion().thumb();
		assertNotNull(first);
		assertEquals(0, first.offset());
		assertEquals(2 * row.height(), first.length(), "half the list occupies half the four-row track");
		assertEquals(before.width(), row.width());
		assertTrue(row.width() < panel.width(), "the scrollbar is inside the original panel");
		painter.draw(view(8, 1, 0, 4), REDUCED, 2);
		assertEquals(first, painter.motion().thumb());
		painter.draw(view(8, 7, 4, 4), REDUCED, 3);
		SpatialInventoryMotion.@Nullable Thumb last = painter.motion().thumb();
		assertNotNull(last);
		assertEquals(4 * row.height(), last.offset() + last.length());
		painter.draw(view(300, 299, 299, 1), REDUCED, 4);
		SpatialInventoryMotion.@Nullable Thumb single = painter.motion().thumb();
		assertNotNull(single);
		assertTrue(single.length() > 0 && single.offset() > 0);
		assertEquals(row.height(), single.offset() + single.length(), 1e-9);
		painter.draw(view(300, 299, 299, 1).withInteraction(InventoryInteractionMode.FULL_MAPPING), REDUCED, 5);
		assertNull(painter.motion().thumb());
		assertEquals(((PanelPaint) painter.state(PanelPaint.class).data()).width(), ((RowPaint) painter.state(RowPaint.class).data()).width());
	}

	@Test void nativeIndicatorFitsBetweenTheRowsAndPanelEdgeAndEndsAtTheFooter() throws ReflectiveOperationException {
		var painter = new Painter();
		var last = view(8, 7, 4, 4);
		painter.draw(last, REDUCED, 0);
		var panel = painter.state(PanelPaint.class);
		var row = painter.state(RowPaint.class);
		double contentEdge = row.x() + ((RowPaint) row.data()).width() / 2;
		double panelEdge = panel.x() + ((PanelPaint) panel.data()).width() / 2;
		var header = painter.state(HeaderPaint.class);
		var footer = painter.state(FooterPaint.class);
		double top = header.y() + ((HeaderPaint) header.data()).height() / 2;
		double bottom = footer.y() - ((FooterPaint) footer.data()).height() / 2;
		var graphics = new RecordingWheelGraphics();
		var nativePainter = SpatialOverlayRenderer.nativePainter(graphics, RecordingWheelGraphics.markerFont());
		nativePainter.paint(panel, null, REDUCED);
		nativePainter.finish();
		var starts = new ArrayList<Double>();
		for (var batch : graphics.batches()) {
			for (int i = 0; i < batch.vertices().size(); i += 4) {
				var quad = batch.vertices().subList(i, i + 4);
				if (!quad.stream().allMatch(v -> v.x() >= contentEdge && v.x() < panelEdge)) continue;
				starts.add(quad.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).min().orElseThrow());
				assertEquals(bottom, quad.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).max().orElseThrow(), 1e-4);
			}
		}
		assertEquals(2, starts.size(), "the gutter must contain both the track and the thumb, not another panel edge");
		assertEquals(top, Collections.min(starts), 1e-4);
		assertEquals((top + bottom) / 2, Collections.max(starts), 1e-4, "the last half of the list is visible");
		assertTrue(graphics.pose().clear());
	}

	@Test void aFractionalWindowAndThumbReverseTogetherAndRemainStillWithoutAnotherInput() {
		@NotNull Painter painter = new Painter();
		painter.draw(view(7, 0, 0, 3), REDUCED, 0);
		painter.draw(view(7, 6, 4, 3), ANIMATED, 1);
		SpatialInventoryMotion.@Nullable Thumb end = painter.motion().thumb();
		assertNotNull(end);
		@NotNull SpatialInventoryView stopped = view(7, 1, 0.5, 3);
		painter.draw(stopped, ANIMATED, 2);
		SpatialInventoryMotion.@Nullable Thumb reversed = painter.motion().thumb();
		assertNotNull(reversed);
		assertEquals(end.offset() / 8, reversed.offset(), 1e-9, "half a row into a four-row scroll range");
		@NotNull @Unmodifiable List<@NotNull Double> positions = painter.rows().stream().map(State::y).toList();
		painter.draw(stopped, ANIMATED, 5_000_000_000L);
		assertEquals(reversed, painter.motion().thumb());
		assertEquals(positions, painter.rows().stream().map(State::y).toList());
	}

	private static @NotNull @Unmodifiable List<@NotNull String> paintedKeys(@NotNull Painter painter) {
		return painter.rows().stream().map(state -> ((RowPaint) state.data()).row().key()).toList();
	}

	private static @NotNull @Unmodifiable List<@NotNull Double> paintedYs(@NotNull Painter painter) {
		return painter.rows().stream().map(State::y).toList();
	}

	private static @NotNull SpatialInventoryView freeView(@NotNull List<@NotNull Row> rows, int selected) {
		return new SpatialInventoryView("preview", true, rows, selected, 0, 3, true, Status.READY, 20, -16)
			.withInteraction(InventoryInteractionMode.FREE).withNavigation(null, selected >= 0, selected >= 0);
	}

	private static @NotNull State<@NotNull VisualKey, @NotNull Paint> rowState(@NotNull Painter painter,
		@NotNull String key) {
		return painter.rows().stream().filter(state -> ((RowPaint) state.data()).row().key().equals(key))
			.findFirst().orElseThrow();
	}

	@Test
	void freeStableMenuReturnFadesHiddenRows() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(20, 6, 3, 13);
		painter.draw(list, TALL_ANIMATED, 0);
		painter.draw(list, TALL_ANIMATED, 400_000_000L);
		@NotNull @Unmodifiable List<@NotNull String> window = paintedKeys(painter);
		@NotNull @Unmodifiable List<@NotNull Double> ys = paintedYs(painter);
		assertEquals(13, window.size());
		@NotNull State<@NotNull VisualKey, @NotNull Paint> focus = rowState(painter, "r6");
		double focusY = focus.y(), focusBackground = focus.backgroundAlpha();
		SpatialInventoryMotion.@Nullable Thumb thumb = painter.motion().thumb();
		assertNotNull(thumb);
		@NotNull SpatialInventoryView open = list.withNavigation("r6", false, false);
		painter.draw(open, TALL_ANIMATED, 401_000_000L);
		painter.draw(open, TALL_ANIMATED, 700_000_000L);
		assertEquals(List.of("r6"), paintedKeys(painter));

		long returned = 701_000_000L;
		painter.draw(list, TALL_ANIMATED, returned);
		assertEquals(List.of("r6"), paintedKeys(painter));
		for (@NotNull String key : window) if (!key.equals("r6")) {
			assertEquals(0.0, painter.motion().opacity(key, false).foreground(), key);
			assertEquals(0.0, painter.motion().opacity(key, false).background(), key);
		}
		@NotNull State<@NotNull VisualKey, @NotNull Paint> firstFocus = painter.state(RowPaint.class);
		assertEquals(1.0, firstFocus.alpha());
		assertEquals(focusBackground, firstFocus.backgroundAlpha(), 1e-12);
		assertEquals(list.rows().get(6).outlineColor(), ((RowPaint) firstFocus.data()).outlineColor());
		assertEquals(focusY, firstFocus.y(), 1e-12);
		assertEquals(thumb, painter.motion().thumb());

		painter.draw(list, TALL_ANIMATED, returned + 80_000_000L);
		assertEquals(window, paintedKeys(painter));
		assertEquals(ys, paintedYs(painter));
		assertEquals(window.stream().map(key -> key.equals("r6") ? 1.0 : 0.5).toList(),
			painter.rows().stream().map(State::alpha).toList());
		assertEquals(thumb, painter.motion().thumb());

		painter.draw(list, TALL_ANIMATED, returned + 160_000_000L);
		assertEquals(window, paintedKeys(painter));
		assertEquals(ys, paintedYs(painter));
		assertTrue(painter.rows().stream().allMatch(state -> state.alpha() == 1.0));
		assertEquals(thumb, painter.motion().thumb());
	}

	@Test
	void freeReducedMenuReturnIsImmediate() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(20, 6, 3, 13);
		painter.draw(list, TALL_REDUCED, 0);
		painter.draw(list, TALL_REDUCED, 400_000_000L);
		@NotNull @Unmodifiable List<@NotNull String> window = paintedKeys(painter);
		assertEquals(13, window.size());
		@NotNull @Unmodifiable List<@NotNull Double> ys = paintedYs(painter);
		SpatialInventoryMotion.@Nullable Thumb thumb = painter.motion().thumb();
		assertNotNull(thumb);
		painter.draw(list.withNavigation("r6", false, false), TALL_REDUCED, 401_000_000L);
		assertEquals(List.of("r6"), paintedKeys(painter));
		painter.draw(list, TALL_REDUCED, 402_000_000L);
		assertEquals(window, paintedKeys(painter));
		assertEquals(ys, paintedYs(painter));
		assertTrue(painter.rows().stream().allMatch(state -> state.alpha() == 1.0));
		assertEquals(thumb, painter.motion().thumb());
		assertEquals(list.rows().get(6).outlineColor(), ((RowPaint) rowState(painter, "r6").data()).outlineColor());
	}

	@Test
	void freeMenuReturnKeepsPartialRowFractions() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(9, 4, 2.5, 4);
		painter.draw(list, ANIMATED, 0);
		painter.draw(list, ANIMATED, 400_000_000L);
		assertEquals(List.of("r2", "r3", "r4", "r5", "r6"), paintedKeys(painter));
		assertEquals(List.of(0.5, 1.0, 1.0, 1.0, 0.5), painter.rows().stream().map(State::alpha).toList());
		@NotNull @Unmodifiable List<@NotNull Double> ys = paintedYs(painter);
		SpatialInventoryMotion.@Nullable Thumb thumb = painter.motion().thumb();
		assertNotNull(thumb);
		@NotNull SpatialInventoryView open = list.withNavigation("r4", false, false);
		painter.draw(open, ANIMATED, 401_000_000L);
		painter.draw(open, ANIMATED, 700_000_000L);
		assertEquals(List.of("r4"), paintedKeys(painter));

		long returned = 701_000_000L;
		painter.draw(list, ANIMATED, returned);
		assertEquals(1.0, painter.motion().opacity("r4", true).foreground());
		for (@NotNull String key : List.of("r2", "r3", "r5", "r6"))
			assertEquals(0.0, painter.motion().opacity(key, false).foreground(), key);
		assertEquals(List.of("r4"), paintedKeys(painter));

		painter.draw(list, ANIMATED, returned + 80_000_000L);
		assertEquals(List.of("r2", "r3", "r4", "r5", "r6"), paintedKeys(painter));
		assertEquals(List.of(0.25, 0.5, 1.0, 0.5, 0.25), painter.rows().stream().map(State::alpha).toList());
		assertEquals(ys, paintedYs(painter));
		assertEquals(thumb, painter.motion().thumb());

		painter.draw(list, ANIMATED, returned + 160_000_000L);
		assertEquals(List.of(0.5, 1.0, 1.0, 1.0, 0.5), painter.rows().stream().map(State::alpha).toList());
		assertEquals(ys, paintedYs(painter));
		assertEquals(thumb, painter.motion().thumb());
	}

	@Test
	void freeFirstOpenUsesOnlyPanelFade() {
		@NotNull Painter painter = new Painter();
		painter.draw(view(9, 1, 0.5, 3), ANIMATED, 0);
		painter.draw(view(9, 1, 0.5, 3), ANIMATED, 60_000_000L);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> panel = painter.state(PanelPaint.class);
		assertTrue(panel.alpha() > 0.0 && panel.alpha() < 1.0);
		assertEquals(List.of("r0", "r1", "r2", "r3"), paintedKeys(painter));
		@NotNull @Unmodifiable List<@NotNull Double> fractions = List.of(0.5, 1.0, 1.0, 0.5);
		for (int index = 0; index < fractions.size(); index++)
			assertEquals(fractions.get(index) * panel.alpha(), painter.rows().get(index).alpha(), 1e-9);
	}

	@Test
	void freeOrdinaryListUpdatesStayImmediate() {
		@NotNull Painter painter = new Painter();
		painter.draw(view(0, -1, 0, 3), ANIMATED, 0);
		painter.draw(view(0, -1, 0, 3), ANIMATED, 400_000_000L);
		painter.draw(view(4, 1, 0, 3), ANIMATED, 401_000_000L);
		assertEquals(List.of("r0", "r1", "r2"), paintedKeys(painter));
		assertTrue(painter.rows().stream().allMatch(state -> state.alpha() == 1.0));
		assertTrue(rowState(painter, "r1").backgroundAlpha() > 0.0);
		assertEquals(view(4, 1, 0, 3).rows().get(1).outlineColor(), ((RowPaint) rowState(painter, "r1").data()).outlineColor());

		@NotNull List<@NotNull Row> rows = new ArrayList<>(view(4, 1, 0, 3).rows());
		@NotNull Row replacement = new Row("new", "item", 1L, null, null, Status.UNCERTAIN, 0x200001,
			new SpatialInventoryView.RowDisplay(Component.literal("new")));
		rows.set(2, replacement);
		@NotNull SpatialInventoryView replaced = freeView(rows, 2);
		painter.draw(replaced, ANIMATED, 402_000_000L);
		assertEquals(List.of("r0", "r1", "new"), paintedKeys(painter));
		assertEquals(1.0, rowState(painter, "new").alpha());
		assertEquals(replacement.outlineColor(), ((RowPaint) rowState(painter, "new").data()).outlineColor());
		assertTrue(rowState(painter, "new").backgroundAlpha() > 0.0);

		@NotNull SpatialInventoryView reselected = freeView(rows, 0);
		painter.draw(reselected, ANIMATED, 403_000_000L);
		assertEquals(List.of("r0", "r1", "new"), paintedKeys(painter));
		assertEquals(1.0, rowState(painter, "r0").alpha());
		assertTrue(rowState(painter, "r0").backgroundAlpha() > 0.0);
		assertEquals(rows.get(0).outlineColor(), ((RowPaint) rowState(painter, "r0").data()).outlineColor());
		assertEquals(0.0, rowState(painter, "new").backgroundAlpha());
		assertEquals(1.0, rowState(painter, "new").alpha());
	}

	@Test
	void freeBriefMenuReturnKeepsFadeProgress() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(4, 1, 0, 3);
		painter.draw(list, ANIMATED, 0);
		painter.draw(list, ANIMATED, 400_000_000L);
		painter.draw(list.withNavigation("r1", false, false), ANIMATED, 401_000_000L);
		long returned = 481_000_000L;
		painter.draw(list, ANIMATED, returned);
		assertEquals(0.5, painter.motion().opacity("r0", false).foreground(), 1e-9);
		assertEquals(1.0, painter.motion().opacity("r1", true).foreground());
		assertEquals(0.5, rowState(painter, "r0").alpha(), 1e-9);
		painter.draw(list, ANIMATED, returned + 80_000_000L);
		assertEquals(0.75, painter.motion().opacity("r0", false).foreground(), 1e-9);
		painter.draw(list, ANIMATED, returned + 160_000_000L);
		assertEquals(1.0, painter.motion().opacity("r0", false).foreground());
		assertTrue(painter.rows().stream().allMatch(state -> state.alpha() == 1.0));
	}

	@Test
	void freeMenuReturnKeepsNewKeysImmediate() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(4, 1, 0, 3);
		painter.draw(list, ANIMATED, 0);
		painter.draw(list, ANIMATED, 400_000_000L);
		painter.draw(list.withNavigation("r1", false, false), ANIMATED, 401_000_000L);
		painter.draw(list.withNavigation("r1", false, false), ANIMATED, 700_000_000L);
		@NotNull List<@NotNull Row> rows = new ArrayList<>(list.rows());
		@NotNull Row replacement = new Row("new", "item", 1L, null, null, Status.UNCERTAIN, 0x200001,
			new SpatialInventoryView.RowDisplay(Component.literal("new")));
		rows.set(2, replacement);
		@NotNull SpatialInventoryView next = freeView(rows, 2);
		painter.draw(next, ANIMATED, 701_000_000L);
		assertEquals(0.0, painter.motion().opacity("r0", false).foreground());
		assertEquals(1.0, rowState(painter, "new").alpha());
		assertEquals(replacement.outlineColor(), ((RowPaint) rowState(painter, "new").data()).outlineColor());
		assertEquals(1.0, rowState(painter, "r1").alpha());
		painter.draw(next, ANIMATED, 781_000_000L);
		assertEquals(0.5, painter.motion().opacity("r0", false).foreground(), 1e-9);
		assertEquals(1.0, rowState(painter, "new").alpha());
	}

	@Test
	void freeSecondMenuReturnFadesOldFocusRow() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(4, 1, 0, 3);
		painter.draw(list, ANIMATED, 0);
		painter.draw(list, ANIMATED, 400_000_000L);
		@NotNull SpatialInventoryView firstMenu = list.withNavigation("r1", false, false);
		painter.draw(firstMenu, ANIMATED, 401_000_000L);
		painter.draw(firstMenu, ANIMATED, 700_000_000L);
		painter.draw(list, ANIMATED, 701_000_000L);
		painter.draw(list, ANIMATED, 781_000_000L);
		@NotNull SpatialInventoryView secondList = view(4, 0, 0, 3);
		@NotNull SpatialInventoryView secondMenu = secondList.withNavigation("r0", false, false);
		painter.draw(secondMenu, ANIMATED, 782_000_000L);
		painter.draw(secondMenu, ANIMATED, 1_000_000_000L);
		assertEquals(List.of("r0"), paintedKeys(painter));
		long returned = 1_001_000_000L;
		painter.draw(secondList, ANIMATED, returned);
		assertEquals(0.0, painter.motion().opacity("r1", false).foreground());
		assertEquals(0.0, painter.motion().opacity("r2", false).foreground());
		assertEquals(List.of("r0"), paintedKeys(painter));
		painter.draw(secondList, ANIMATED, returned + 80_000_000L);
		assertEquals(List.of("r0", "r1", "r2"), paintedKeys(painter));
		assertEquals(1.0, rowState(painter, "r0").alpha());
		assertEquals(0.5, rowState(painter, "r1").alpha(), 1e-9);
	}

	@ParameterizedTest
	@CsvSource({"FREE,0,0.6,20,51,20", "FULL_MAPPING,3,0.4,20,51,20", "FREE,3,0.4,150,255,153",
		"FREE,3,0.34,10,26,9", "FULL_MAPPING,3,0.41,10,26,10",
		"FULL_MAPPING,0,0.1,150,255,255", "FREE,3,0.4,1,4,1", "FULL_MAPPING,3,0.5,100,255,128"})
	@SuppressWarnings("deprecation") // Exercise managed submission and a font switch before drawInBatch returns.
	void edgeTextAppliesVisibleFractionAfterTheGlyphTestAndRestoresTheNextLabel(@NotNull InventoryInteractionMode mode,
		int index, double start, int percent, int vertex, int output) throws ReflectiveOperationException {
		@NotNull Painter painter = new Painter();
		@NotNull Style style = new Style(100, percent, 1, 1, false, true);
		painter.draw(view(9, 1, start, 3).withInteraction(mode), style, 0);
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull TextHost host = new TextHost();
		host.checkDrained = graphics;
		@NotNull TextFont font = new TextFont(graphics, host);
		SpatialOverlayRenderer.@NotNull FramePainter nativePainter = SpatialOverlayRenderer.nativePainter(new WheelQuadBatch(graphics), font, null, host);
		graphics.drawManaged(() -> {
			graphics.queueMarker(RecordingWheelGraphics.foreignType(), 0xFFAABBCC);
			nativePainter.paint(painter.rows().get(index), null, style);
			assertEquals(0, graphics.pendingGlyphs(), "the last font route drained while the clip was active");
		});
		assertEquals(host.initial, host.state);
		assertEquals(1, host.captures, "state capture belongs to the row, not individual glyphs or font changes");
		assertTrue(graphics.pose().clear());
		assertNull(graphics.batches().getFirst().clip(), "queued caller content must drain before the row");
		assertEquals(0xFFAABBCC, graphics.batches().getFirst().vertices().getFirst().argb());
		assertTrue(graphics.batches().stream().skip(1).allMatch(batch -> batch.clip() != null));
		assertTrue(font.glyphs.size() >= 2);
		for (@NotNull Glyph glyph : font.glyphs) {
			assertEquals(Font.DisplayMode.SEE_THROUGH, glyph.mode());
			assertEquals(vertex, glyph.color() >>> 24);
			assertFalse(glyph.host().depthTest(), "depth must already be disabled before the font can switch routes");
			assertEquals(host.initial.red(), glyph.host().red());
			assertEquals(host.initial.green(), glyph.host().green());
			assertEquals(host.initial.blue(), glyph.host().blue());
			assertEquals(host.initial.alpha() * output, glyph.host().alpha() * vertex, 1e-5);
		}
		font.glyphs.clear();
		nativePainter.paint(painter.rows().get(1), null, style);
		nativePainter.paint(painter.state(HeaderPaint.class), null, style);
		nativePainter.paint(painter.state(FooterPaint.class), null, style);
		nativePainter.finish();
		assertFalse(font.glyphs.isEmpty());
		assertTrue(font.glyphs.stream().allMatch(g -> g.mode() == Font.DisplayMode.NORMAL && g.host().equals(host.initial)));
		assertEquals(1, host.captures, "a full row and both chrome labels stay on the ordinary path");
	}

	@Test void quantizedZeroEdgeTextSkipsTheFontEvenWhenTheUnclippedLabelWouldBeVisible() throws ReflectiveOperationException {
		@NotNull Painter painter = new Painter();
		@NotNull Style style = new Style(100, 1, 1, 1, false, true);
		painter.draw(view(9, -1, 0.18, 3), style, 0);
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull TextHost host = new TextHost();
		@NotNull TextFont font = new TextFont(graphics, host);
		SpatialOverlayRenderer.@NotNull FramePainter nativePainter = SpatialOverlayRenderer.nativePainter(new WheelQuadBatch(graphics), font, null, host);
		nativePainter.paint(painter.rows().getLast(), null, style);
		assertTrue(font.glyphs.isEmpty());
		assertEquals(0, host.captures);
		nativePainter.paint(painter.rows().getLast(), null, REDUCED);
		assertFalse(font.glyphs.isEmpty(), "the fragment intersects the text line");
	}

	@ParameterizedTest @ValueSource(booleans = {true, false})
	void failedEdgeTextRestoresTheModulatorWithoutSubmittingThePartialGlyph(boolean hud) throws ReflectiveOperationException {
		@NotNull Painter painter = new Painter();
		painter.draw(view(9, -1, 0.4, 3), REDUCED, 0);
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull TextHost host = new TextHost();
		@NotNull TextFont font = new TextFont(graphics, host);
		@NotNull IllegalStateException failure = new IllegalStateException("glyph interrupted");
		font.failure = failure;
		@NotNull WheelQuadBatch batch = new WheelQuadBatch(graphics, hud ? SpatialOverlayRenderer.FrameEntry.UNMANAGED_HUD_HEAD
			: SpatialOverlayRenderer.FrameEntry.UNKNOWN);
		SpatialOverlayRenderer.@NotNull FramePainter nativePainter = SpatialOverlayRenderer.nativePainter(batch, font, null, host);
		assertSame(failure, assertThrows(IllegalStateException.class, () -> nativePainter.paint(painter.rows().getLast(), null, REDUCED)));
		assertEquals(1, graphics.pendingGlyphs());
		assertTrue(graphics.batches().isEmpty());
		assertTrue(graphics.pose().clear());
		assertNotEquals(host.initial.alpha(), font.glyphs.getFirst().host().alpha());
		assertEquals(host.initial, host.state);
		assertEquals(hud, assertInstanceOf(RecordingWheelGraphics.ClipChange.class, graphics.events().getLast()).clip() == null);
	}

	@Test void failedLastFontSubmissionRestoresDepthAndColorWithoutRetryingTheQueue() throws ReflectiveOperationException {
		@NotNull Painter painter = new Painter();
		painter.draw(view(9, -1, 0.4, 3), REDUCED, 0);
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull TextHost host = new TextHost();
		@NotNull TextFont font = new TextFont(graphics, host);
		font.failLastRoute = true;
		@NotNull WheelQuadBatch batch = new WheelQuadBatch(graphics, SpatialOverlayRenderer.FrameEntry.UNMANAGED_HUD_HEAD);
		SpatialOverlayRenderer.@NotNull FramePainter nativePainter = SpatialOverlayRenderer.nativePainter(batch, font, null, host);
		assertThrows(IllegalStateException.class, () -> nativePainter.paint(painter.rows().getLast(), null, REDUCED));
		assertEquals(WheelRenderAttempt.Stage.BATCH, batch.attempt.stage);
		assertEquals(1, graphics.batches().size(), "only the earlier complete font route submitted");
		assertNotNull(graphics.batches().getFirst().clip());
		assertEquals(1, graphics.pendingGlyphs());
		assertEquals(1, graphics.scissorRestores());
		assertTrue(graphics.pose().clear());
		assertEquals(host.initial, host.state);
	}

	@ParameterizedTest @EnumSource(InventoryInteractionMode.class)
	void bothEdgesMoveAsOneStripWithoutGrowingThePanelOrPaintingOldRows(@NotNull InventoryInteractionMode mode) {
		@NotNull Painter painter = new Painter();
		painter.draw(view(12, 8, 8, 3).withInteraction(mode), REDUCED, 0);
		double before = ((PanelPaint) painter.state(PanelPaint.class).data()).height();
		@NotNull SpatialInventoryView next = view(12, 3, 0.25, 3).withInteraction(mode);
		for (@NotNull Style style : List.of(ANIMATED, REDUCED)) {
			SpatialOverlayRenderer.@NotNull RowLayout selected = painter.draw(next, style, 1);
			@NotNull @Unmodifiable List<@NotNull State<@NotNull VisualKey, @NotNull Paint>> rows = painter.rows();
			assertEquals(List.of("r0", "r1", "r2", "r3"), rows.stream().map(s -> ((RowPaint) s.data()).row().key()).toList());
			assertEquals(List.of(0.75, 1.0, 1.0, 0.25), rows.stream().map(State::alpha).toList());
			assertEquals(before, ((PanelPaint) painter.state(PanelPaint.class).data()).height());
			@NotNull State<@NotNull VisualKey, @NotNull Paint> header = painter.state(HeaderPaint.class);
			double top = header.y() + ((HeaderPaint) header.data()).height() / 2;
			double height = ((RowPaint) rows.getFirst().data()).height();
			for (int i = 0; i < rows.size(); i++) assertEquals(top + (i + 0.25) * height, rows.get(i).y(), 1e-8);
			assertEquals(rows.getLast().y(), selected.centerY());
			assertSame(next.rows().get(3), ((RowPaint) rows.getLast().data()).row());
			assertEquals(next.rows().get(3).outlineColor(), ((RowPaint) rows.getLast().data()).outlineColor());
			assertEquals(1, rows.stream().filter(s -> ((RowPaint) s.data()).outlineColor() != null).count());
		}
	}

	@ParameterizedTest @EnumSource(InventoryInteractionMode.class)
	void animatedEntryAndCloseKeepTheStripBetweenHeaderAndFooter(@NotNull InventoryInteractionMode mode) {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(9, 1, 0.5, 3).withInteraction(mode);
		painter.draw(list, ANIMATED, 0);
		painter.draw(list, ANIMATED, 60_000_000L);
		assertHalfRowsMeetChrome(painter, mode);
		painter.draw(list.withWindow(2.5, 3), ANIMATED, 70_000_000L);
		painter.close(80_000_000L);
		painter.close(120_000_000L);
		assertHalfRowsMeetChrome(painter, mode);
		assertEquals(List.of("r2", "r3", "r4", "r5"), painter.rows().stream().map(s -> ((RowPaint) s.data()).row().key()).toList());
	}

	private static void assertHalfRowsMeetChrome(@NotNull Painter painter, @NotNull InventoryInteractionMode mode) {
		@NotNull State<@NotNull VisualKey, @NotNull Paint> panel = painter.state(PanelPaint.class);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> header = painter.state(HeaderPaint.class);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> footer = painter.state(FooterPaint.class);
		assertTrue(panel.alpha() > 0 && panel.alpha() < 1);
		if (mode == InventoryInteractionMode.FULL_MAPPING) assertTrue(panel.scale() < 1, "the panel still animates");
		assertEquals(header.y() + ((HeaderPaint) header.data()).height() * header.scale() / 2, painter.rows().getFirst().y(), 1e-8);
		assertEquals(footer.y() - ((FooterPaint) footer.data()).height() * footer.scale() / 2, painter.rows().getLast().y(), 1e-8);
		assertEquals(panel.alpha() / 2, painter.rows().getFirst().alpha(), 1e-9);
		assertEquals(panel.alpha() / 2, painter.rows().getLast().alpha(), 1e-9);
	}

	@ParameterizedTest @CsvSource({"FREE,0", "FREE,3", "FULL_MAPPING,0", "FULL_MAPPING,3"})
	void halfRowClipsAndFadesTheOriginalBorderBackgroundAndEachTextLine(@NotNull InventoryInteractionMode mode,
		int selected) throws ReflectiveOperationException {
		@NotNull Painter painter = new Painter();
		painter.draw(view(9, selected, selected, 3).withInteraction(mode), REDUCED, 0);
		double fullCoverage = painter.rows().getFirst().backgroundAlpha();
		assertTrue(fullCoverage > 0);
		painter.draw(view(9, selected, 0.5, 3).withInteraction(mode), REDUCED, 0);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> row = painter.rows().get(selected);
		@NotNull RowPaint paint = (RowPaint) row.data();
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull TextHost host = new TextHost();
		SpatialOverlayRenderer.@NotNull FramePainter nativePainter = SpatialOverlayRenderer.nativePainter(new WheelQuadBatch(graphics),
			RecordingWheelGraphics.markerFont(), null, host);
		@NotNull PoseStack pose = graphics.pose();
		pose.pushPose();
		pose.translate(4.75, 1.25, 0);
		pose.scale(2, 2, 1);
		nativePainter.paint(row, null, REDUCED);
		nativePainter.finish();
		pose.popPose();
		assertTrue(pose.clear());
		assertNull(assertInstanceOf(RecordingWheelGraphics.ClipChange.class, graphics.events().getLast()).clip());
		double edge = row.y() * 2 + 1.25;
		int glyphs = 0, borders = 0, fills = 0, outsideEdges = 0;
		for (RecordingWheelGraphics.@NotNull Batch batch : graphics.batches()) {
			RecordingWheelGraphics.@Nullable Clip clip = batch.clip();
			assertNotNull(clip, "even the deferred border tail must submit before the scissor closes");
			if (selected == 0) assertTrue(clip.top() >= edge, "no header overpaint");
			else assertTrue(clip.bottom() <= edge, "no footer overpaint");
			assertTrue(clip.top() < clip.bottom());
			if (batch.type() == RecordingWheelGraphics.foreignType()) {
				glyphs += batch.vertices().size();
				for (RecordingWheelGraphics.@NotNull Vertex vertex : batch.vertices())
					assertEquals(128 * host.initial.alpha(), (vertex.argb() >>> 24) * host.lastFade, 1e-5);
				continue;
			}
			assertSame(RenderType.gui(), batch.type());
			for (int i = 0; i < batch.vertices().size(); i += 4) {
				int color = batch.vertices().get(i).argb();
				if ((color & 0xFFFFFF) == paint.outlineColor()) {
					borders++;
					assertEquals(128, color >>> 24);
					if (batch.vertices().subList(i, i + 4).stream().allMatch(v -> selected == 0 ? v.y() < edge : v.y() > edge))
						outsideEdges++;
				} else {
					fills++;
					assertEquals(Math.round(255 * fullCoverage / 2), color >>> 24, "half of the active selected-row overlay");
				}
			}
		}
		assertEquals(1, fills);
		assertEquals(4, borders);
		assertEquals(1, outsideEdges, "clip the original border instead of closing a new one at the cut");
		assertEquals(selected == 0 ? 1 : 2, glyphs, "upper edge exposes quality, lower edge exposes name and quantity");
	}

	@ParameterizedTest @EnumSource(InventoryInteractionMode.class)
	void oddHeightFullRowDecorationStopsAtItsActualBoundaryBeforeTheFooter(@NotNull InventoryInteractionMode mode)
		throws ReflectiveOperationException {
		@NotNull Style style = new Style(100, 100, 1, 1.5, 60, 1, false, true, 8, 100, 0.8, 0.8);
		@NotNull Painter painter = new Painter();
		painter.draw(view(5, 2, 0.005, 3).withInteraction(mode), style, 0);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> row = painter.rows().get(2);
		@NotNull RowPaint paint = (RowPaint) row.data();
		@NotNull State<@NotNull VisualKey, @NotNull Paint> footer = painter.state(FooterPaint.class);
		double footerTop = footer.y() - ((FooterPaint) footer.data()).height() / 2;
		double nextTop = painter.rows().getLast().y() - paint.height() / 2;
		assertEquals(1.0, paint.height() % 2, "exercise a half-pixel local edge");
		assertTrue(nextTop < footerTop && nextTop > footerTop - 0.5, "the next row barely enters the data strip");
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		SpatialOverlayRenderer.@NotNull FramePainter nativePainter = SpatialOverlayRenderer.nativePainter(graphics, RecordingWheelGraphics.markerFont());
		nativePainter.paint(row, null, style);
		nativePainter.finish();
		assertTrue(graphics.pose().clear());
		for (boolean border : new boolean @NotNull @Unmodifiable [] {false, true}) {
			@NotNull @Unmodifiable List<RecordingWheelGraphics.@NotNull Vertex> vertices = graphics.batches().stream()
				.filter(batch -> batch.type() == RenderType.gui()).flatMap(batch -> batch.vertices().stream())
				.filter(vertex -> ((vertex.argb() & 0xFFFFFF) == paint.outlineColor()) == border).toList();
			assertFalse(vertices.isEmpty());
			double top = vertices.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).min().orElseThrow();
			double bottom = vertices.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).max().orElseThrow();
			assertTrue(bottom <= footerTop, "even the last deferred quad must not reach the footer");
			assertEquals(nextTop, bottom, 1e-4);
			assertEquals(row.y(), (top + bottom) / 2, 1e-4, "foreground and background share the logical center");
		}
	}

	private static @NotNull Painter iconPanel(@NotNull InventoryInteractionMode mode,
		@NotNull InventoryResourceKind kind, int index, double start) {
		@NotNull Painter painter = new Painter();
		@NotNull List<@NotNull Row> rows = new ArrayList<>(view(4, index, start, 3).rows());
		@NotNull Component name = Component.literal("icon");
		SpatialInventoryView.@NotNull RowDisplay display = kind == InventoryResourceKind.ITEM
			? new SpatialInventoryView.RowDisplay(name, new ItemStack(Items.STONE)) : new SpatialInventoryView.RowDisplay(name, Fluids.WATER);
		rows.set(index, new Row(kind, "icon", "icon", 3L, null, null, Status.READY, 0x123456, display));
		painter.draw(new SpatialInventoryView("icons", true, rows, index, start, 3, true, Status.READY, 0, 0).withInteraction(mode), REDUCED, 0);
		return painter;
	}

	private static final int ICON_COLOR = 0xFF876543;

	@NotNullByDefault
	private record IconQuad(double left, double top, double right, double bottom, RecordingWheelGraphics.@NotNull Clip clip) {}

	private static @NotNull IconQuad submittedIcon(@NotNull RecordingWheelGraphics graphics) {
		RecordingWheelGraphics.@NotNull Batch icon = graphics.batches().stream()
			.filter((RecordingWheelGraphics.@NotNull Batch batch) -> batch.vertices().getFirst().argb() == ICON_COLOR)
			.findFirst().orElseThrow();
		RecordingWheelGraphics.@Nullable Clip clip = icon.clip();
		assertNotNull(clip, "even a fully visible icon needs a slot clip");
		@NotNull @Unmodifiable List<RecordingWheelGraphics.@NotNull Vertex> vertices = icon.vertices();
		assertEquals(4, vertices.size());
		return new IconQuad(vertices.stream().mapToDouble(RecordingWheelGraphics.Vertex::x).min().orElseThrow(),
			vertices.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).min().orElseThrow(),
			vertices.stream().mapToDouble(RecordingWheelGraphics.Vertex::x).max().orElseThrow(),
			vertices.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).max().orElseThrow(), clip);
	}

	/** The integer clip contains the entire transformed interval. Removing either edge pixel would cut it. */
	private static void assertTightCover(int start, int end, double near, double far) {
		assertTrue(start <= near && far <= end, () -> "clip [" + start + ", " + end + ") cuts icon [" + near + ", " + far + ")");
		assertTrue(start + 1 > near && end - 1 < far, "the clip must not grant an oversized model an extra pixel");
	}

	private static @NotNull IconQuad drawFullRowIcon(@NotNull State<@NotNull VisualKey, @NotNull Paint> row,
		double dx, double dy, int overhang) throws ReflectiveOperationException {
		@NotNull RowPaint paint = (RowPaint) row.data();
		assertEquals(1, row.alpha());
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull WheelQuadBatch batch = new WheelQuadBatch(graphics);
		graphics.pose().pushPose();
		graphics.pose().translate(row.x() + dx, row.y() + dy, 0);
		SpatialOverlayRenderer.paintRow(batch, RecordingWheelGraphics.markerFont(), paint, REDUCED, row.alpha(), row.backgroundAlpha(), new TextHost(),
			(@NotNull GuiGraphics gui, @NotNull ItemStack stack, int x, int y, float tint, float alpha,
				@NotNull Row item, @NotNull WheelRenderAttempt attempt) -> {
				assertEquals(InventoryResourceKind.ITEM, paint.row().resourceKind());
				assertTrue(stack.is(Items.STONE));
				fillIcon(gui, x, y, tint, alpha, overhang);
			}, (@NotNull GuiGraphics gui, @NotNull Fluid fluid, @Nullable String id, int x, int y, float tint, float alpha) -> {
				assertEquals(InventoryResourceKind.FLUID, paint.row().resourceKind());
				assertSame(Fluids.WATER, fluid);
				fillIcon(gui, x, y, tint, alpha, overhang);
			});
		graphics.pose().popPose();
		batch.finish();
		assertTrue(graphics.pose().clear());
		return submittedIcon(graphics);
	}

	private static void fillIcon(@NotNull GuiGraphics graphics, int x, int y, float tint, float alpha, int overhang) {
		assertEquals(1f, tint);
		assertEquals(1f, alpha);
		graphics.fill(x - overhang, y - overhang, x + 16 + overhang, y + 16 + overhang, ICON_COLOR);
	}

	@ParameterizedTest
	@CsvSource({"FREE,ITEM,0.5,0.5", "FREE,FLUID,0.5,0.5", "FULL_MAPPING,ITEM,0.5,0.5", "FULL_MAPPING,FLUID,0.5,0.5",
		"FREE,ITEM,0.25,0.75", "FREE,FLUID,0.25,0.75", "FULL_MAPPING,ITEM,0.25,0.75", "FULL_MAPPING,FLUID,0.25,0.75"})
	void aFullIconKeepsAllSixteenPixelsAndItsSubpixelPose(@NotNull InventoryInteractionMode mode,
		@NotNull InventoryResourceKind kind, double fractionX, double fractionY) throws ReflectiveOperationException {
		@NotNull State<@NotNull VisualKey, @NotNull Paint> row = iconPanel(mode, kind, 1, 0).rows().get(1);
		double x = Math.floor(row.x()) + fractionX, y = Math.floor(row.y()) + fractionY;
		@NotNull IconQuad icon = drawFullRowIcon(row, x - row.x(), y - row.y(), 0);
		assertEquals(16, icon.right() - icon.left(), 1e-5);
		assertEquals(16, icon.bottom() - icon.top(), 1e-5);
		assertEquals(fractionX, icon.left() - Math.floor(icon.left()), 1e-5, "the icon follows the row, not the scissor grid");
		assertEquals(y, (icon.top() + icon.bottom()) / 2, 1e-5);
		assertAll(() -> assertTightCover(icon.clip().left(), icon.clip().right(), icon.left(), icon.right()),
			() -> assertTightCover(icon.clip().top(), icon.clip().bottom(), icon.top(), icon.bottom()));
	}

	@ParameterizedTest @CsvSource({"FREE,ITEM", "FREE,FLUID", "FULL_MAPPING,ITEM", "FULL_MAPPING,FLUID"})
	void oversizedModelsOnFullRowsBesideASliverCannotEscapeTheirIconSlot(@NotNull InventoryInteractionMode mode,
		@NotNull InventoryResourceKind kind) throws ReflectiveOperationException {
		boolean atBottom = kind == InventoryResourceKind.ITEM;
		int index = atBottom ? 2 : 1;
		@NotNull Painter painter = iconPanel(mode, kind, index, atBottom ? 0.005 : 0.995);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> row = painter.rows().get(index);
		@NotNull RowPaint paint = (RowPaint) row.data();
		@NotNull State<@NotNull VisualKey, @NotNull Paint> header = painter.state(HeaderPaint.class);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> footer = painter.state(FooterPaint.class);
		// Compare a resource pack's 3x model with a normal icon drawn in exactly the same fractional pose.
		@NotNull IconQuad normal = drawFullRowIcon(row, 0.5, 0, 0);
		@NotNull IconQuad model = drawFullRowIcon(row, 0.5, 0, 16);
		RecordingWheelGraphics.@NotNull Clip clip = model.clip();
		assertEquals(normal.clip(), clip);
		assertTightCover(clip.left(), clip.right(), normal.left(), normal.right());
		assertTightCover(clip.top(), clip.bottom(), normal.top(), normal.bottom());
		double rowTop = row.y() - paint.height() / 2, rowBottom = row.y() + paint.height() / 2;
		assertTrue(model.top() < rowTop && model.bottom() > rowBottom);
		assertTrue(clip.top() >= rowTop && clip.bottom() <= rowBottom);
		assertTrue(clip.left() >= row.x() + 0.5 - paint.width() / 2 && clip.right() <= row.x() + 0.5 + paint.width() / 2);
		assertTrue(clip.top() >= header.y() + ((HeaderPaint) header.data()).height() / 2);
		assertTrue(clip.bottom() <= footer.y() - ((FooterPaint) footer.data()).height() / 2);
	}

	@ParameterizedTest @CsvSource({"FREE,ITEM", "FREE,FLUID", "FULL_MAPPING,ITEM", "FULL_MAPPING,FLUID"})
	@SuppressWarnings("deprecation") // Exercise the host managed buffer lifecycle, not a mock queue.
	void partialIconsShareTheRowFadeAndClipWithoutTintingOrClippingAdjacentBatches(@NotNull InventoryInteractionMode mode,
		@NotNull InventoryResourceKind kind) throws ReflectiveOperationException {
		boolean atTop = kind == InventoryResourceKind.ITEM;
		int index = atTop ? 0 : 3;
		@NotNull Painter painter = iconPanel(mode, kind, index, 0.5);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> row = painter.rows().get(index);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> header = painter.state(HeaderPaint.class);
		@NotNull State<@NotNull VisualKey, @NotNull Paint> footer = painter.state(FooterPaint.class);
		double edge = atTop ? header.y() + ((HeaderPaint) header.data()).height() / 2
			: footer.y() - ((FooterPaint) footer.data()).height() / 2;
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull WheelQuadBatch batch = new WheelQuadBatch(graphics);
		@NotNull List<@NotNull InventoryResourceKind> routes = new ArrayList<>();
		graphics.drawManaged(() -> {
			batch.fill(0, 0, 1, 1, 0xFF123123);
			batch.fill(1, 0, 2, 1, 0xFF123123);
			graphics.pose().pushPose();
			graphics.pose().translate(row.x(), row.y(), 0);
			SpatialOverlayRenderer.paintRow(batch, RecordingWheelGraphics.markerFont(), (RowPaint) row.data(), REDUCED,
				row.alpha(), row.backgroundAlpha(), new TextHost(), (@NotNull GuiGraphics gui, @NotNull ItemStack stack, int x, int y, float tint,
					float alpha, @NotNull Row item, @NotNull WheelRenderAttempt attempt) -> {
					assertTrue(stack.is(Items.STONE));
					paintHalfIcon(gui, x, y, tint, alpha);
					routes.add(InventoryResourceKind.ITEM);
				}, (@NotNull GuiGraphics gui, @NotNull Fluid fluid, @Nullable String id, int x, int y, float tint, float alpha) -> {
					assertSame(Fluids.WATER, fluid);
					paintHalfIcon(gui, x, y, tint, alpha);
					routes.add(InventoryResourceKind.FLUID);
				});
			graphics.pose().popPose();
			batch.fill(0, 2, 1, 3, 0xFF123123);
			batch.finish();
		});
		assertEquals(List.of(kind), routes);
		assertTrue(graphics.pose().clear());
		assertNull(graphics.batches().getFirst().clip());
		assertNull(graphics.batches().getLast().clip());
		assertEquals(12, graphics.batches().stream().filter(b -> b.clip() == null).flatMap(b -> b.vertices().stream())
			.filter(v -> v.argb() == 0xFF123123).count(), "all three unrelated quads submit outside the row clip");
		@NotNull IconQuad icon = submittedIcon(graphics);
		RecordingWheelGraphics.@NotNull Clip clip = icon.clip();
		assertTightCover(clip.left(), clip.right(), icon.left(), icon.right());
		assertEquals(edge, (icon.top() + icon.bottom()) / 2, 1e-5, "the data edge cuts through the original icon center");
		assertTrue(clip.top() < clip.bottom());
		if (atTop) {
			assertTrue(edge <= clip.top() && clip.top() < edge + 1, "stop at the first whole pixel below the header");
			assertTrue(icon.bottom() <= clip.bottom() && clip.bottom() < icon.bottom() + 1, "preserve the icon's lower edge");
		} else {
			assertTrue(edge - 1 < clip.bottom() && clip.bottom() <= edge, "stop at the last whole pixel above the footer");
			assertTrue(icon.top() - 1 < clip.top() && clip.top() <= icon.top(), "preserve the icon's upper edge");
		}
	}

	private static void paintHalfIcon(@NotNull GuiGraphics graphics, int x, int y, float tint, float alpha) {
		assertEquals(1.0f, tint);
		assertEquals(0.5f, alpha);
		graphics.fill(x, y, x + 16, y + 16, ICON_COLOR);
		graphics.flush(); // Submit the terminal icon while its clip is live, even in a managed GUI batch.
	}

	@ParameterizedTest @ValueSource(booleans = {true, false})
	void failingClippedItemNeverFlushesPartialWorkAndRestoresOnlyAtKnownHudEntry(boolean hud) throws ReflectiveOperationException {
		@NotNull State<@NotNull VisualKey, @NotNull Paint> row = iconPanel(InventoryInteractionMode.FULL_MAPPING,
			InventoryResourceKind.ITEM, 0, 0.5).rows().getFirst();
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull WheelQuadBatch batch = new WheelQuadBatch(graphics, hud ? SpatialOverlayRenderer.FrameEntry.UNMANAGED_HUD_HEAD
			: SpatialOverlayRenderer.FrameEntry.UNKNOWN);
		@NotNull IllegalStateException failure = new IllegalStateException("item submission");
		graphics.pose().translate(row.x(), row.y(), 0);
		assertSame(failure, assertThrows(IllegalStateException.class, () -> SpatialOverlayRenderer.paintRow(batch,
			RecordingWheelGraphics.markerFont(), (RowPaint) row.data(), REDUCED, row.alpha(), row.backgroundAlpha(), new TextHost(),
			(@NotNull GuiGraphics gui, @NotNull ItemStack stack, int x, int y, float tint, float alpha,
				@NotNull Row item, @NotNull WheelRenderAttempt attempt) -> {
				assertEquals(1f, tint);
				assertEquals(0.5f, alpha);
				RecordingWheelGraphics.@Nullable Clip clip = assertInstanceOf(RecordingWheelGraphics.ClipChange.class,
					graphics.events().getLast()).clip();
				assertNotNull(clip);
				assertTrue(clip.top() >= row.y() && clip.bottom() > clip.top());
				graphics.queueMarker(RecordingWheelGraphics.foreignType(), 0xFF010203);
				throw failure;
			}, SpatialFluidIconRenderer::draw)));
		assertEquals(hud, assertInstanceOf(RecordingWheelGraphics.ClipChange.class, graphics.events().getLast()).clip() == null);
		assertEquals(4, graphics.pendingGlyphs(), "exception cleanup must not submit the partially written host queue");
	}

	@ParameterizedTest @EnumSource(InventoryInteractionMode.class)
	void reorderSubmenuAndDetachedExitOnlyProjectTheLastWindow(@NotNull InventoryInteractionMode mode) {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView original = view(9, 4, 1.5, 3).withInteraction(mode);
		painter.draw(original, REDUCED, 0);
		@NotNull List<@NotNull Row> reordered = new ArrayList<>(original.rows());
		Collections.swap(reordered, 1, 2);
		@NotNull SpatialInventoryView next = new SpatialInventoryView("preview", true, reordered, 4, 1.5, 3, true, Status.READY, 20, -16)
			.withInteraction(mode);
		painter.draw(next, ANIMATED, 1);
		@NotNull @Unmodifiable List<@NotNull String> expected = List.of("r2", "r1", "r3", "r4");
		assertEquals(expected, painter.rows().stream().map(s -> ((RowPaint) s.data()).row().key()).toList());
		painter.draw(next.withNavigation("r4", false, false), ANIMATED, 2);
		assertEquals(1, painter.rows().size());
		assertEquals("r4", ((RowPaint) painter.rows().getFirst().data()).row().key());
		assertNull(((RowPaint) painter.rows().getFirst().data()).outlineColor());
		assertNull(painter.motion().thumb());
		assertTrue(painter.footer(600).isEmpty());
		if (mode == InventoryInteractionMode.FREE) {
			assertTrue(painter.states.stream().noneMatch(s -> s.data() instanceof SpatialOverlayRenderer.InventoryBackPaint
				|| s.data() instanceof SpatialOverlayRenderer.InventoryBackSectorPaint));
		}
		painter.close(3);
		painter.close(40_000_003L);
		assertEquals(List.of("r4"), painter.rows().stream().map(s -> ((RowPaint) s.data()).row().key()).toList());
		@NotNull State<@NotNull VisualKey, @NotNull Paint> fading = painter.rows().getFirst();
		assertFalse(fading.present());
		assertTrue(fading.alpha() > 0 && fading.alpha() < 0.5);
		assertEquals(painter.state(PanelPaint.class).alpha() / 2, fading.alpha(), 1e-9);
		painter.draw(next, ANIMATED, 41_000_000L);
		painter.draw(next, ANIMATED, 1_000_000_000L);
		assertEquals(expected, painter.rows().stream().map(s -> ((RowPaint) s.data()).row().key()).toList());
	}

	@Test void footerShowsTheWheelOnlyForHiddenRowsAndKeepsForwardOnTheOppositeSide() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView list = view(3, 0, 0, 2);
		painter.draw(list, REDUCED, 0);
		@NotNull @Unmodifiable List<@NotNull Label> wide = painter.footer(600);
		assertEquals(2, wide.size());
		assertEquals(Component.translatable("pingforit.spatial.inventory.scroll_hint"), wide.getFirst().text());
		assertTrue(wide.getFirst().x() + wide.getFirst().width() <= wide.getLast().x());
		@NotNull @Unmodifiable List<@NotNull Label> narrow = painter.footer(80);
		assertTrue(narrow.getFirst().width() < wide.getFirst().width());
		assertTrue(narrow.getFirst().x() + narrow.getFirst().width() <= narrow.getLast().x());
		painter.draw(list.withBackAffordance(true), REDUCED, 1);
		assertNotEquals(wide.getFirst().color(), painter.footer(600).getFirst().color());
		painter.draw(view(2, 0, 0, 2), REDUCED, 2);
		assertEquals(List.of(wide.getLast()), painter.footer(600), "all rows fit: only Forward remains");
		painter.draw(view(0, -1, 0, 2), REDUCED, 3);
		assertTrue(painter.footer(600).isEmpty());
		painter.draw(list, REDUCED, 4);
		assertTrue(painter.rows().getFirst().backgroundAlpha() > 0);
		painter.draw(view(3, -1, 0, 2), ANIMATED, 5);
		assertEquals(List.of(wide.getFirst()), painter.footer(600), "unselected but scrollable: only the wheel hint remains");
		assertTrue(painter.rows().stream().allMatch(s -> s.backgroundAlpha() == 0), "Free does not fade a prior highlight over a miss");
	}

	@Test void narrowScanningTitleRetainsTheProvisionalMarkThroughFinalTextClipping() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView ready = view(300, 122, 120, 4);
		SpatialInventoryView.@NotNull ResourceGroup lane = new SpatialInventoryView.ResourceGroup(InventoryResourceKind.ITEM,
			"items", Status.UPDATING);
		@NotNull SpatialInventoryView scanning = ready.withResourceGroups(List.of(lane));
		painter.draw(scanning, REDUCED, 0);
		// A 20% panel on a 320-unit viewport leaves 56 units for the title. Both the
		// ordinary numeric title and the compact partial title fit, but only one is truthful.
		assertEquals("123/300+", painter.header(64).getString());
		assertEquals(Component.translatable("pingforit.spatial.inventory.discovered_position", 123, 300),
			painter.header(600));
		assertEquals("300+", painter.header(48).getString(), "when even the position cannot fit, retain the discovered count");
		assertEquals("+", painter.header(20).getString(), "never truncate the count into a smaller, apparently final number");
		painter.draw(scanning.withStatusMessage(Component.literal("additional status")), REDUCED, 1);
		assertEquals("123/300+", painter.header(56).getString(), "a trailing ellipsis must not displace the qualifier");
		painter.draw(view(0, -1, 0, 4).withResourceGroups(List.of(lane)), REDUCED, 2);
		assertEquals("0+", painter.header(20).getString(), "an empty scan has no selected position");
		painter.draw(view(300, -1, 120.5, 4).withResourceGroups(List.of(lane)), REDUCED, 2);
		assertEquals(Component.translatable("pingforit.spatial.inventory.discovered", 300), painter.header(600));
		painter.draw(ready, REDUCED, 3);
		assertEquals("123 / 300", painter.header(64).getString());
		painter.draw(scanning.withInteraction(InventoryInteractionMode.FULL_MAPPING), REDUCED, 4);
		assertEquals("123 / 300", painter.header(64).getString());
	}

	@Test void anUpdatingLaneQualifiesTheTotalWithoutChangingTheSelectionOrTheFullMappingTitle() {
		var painter = new Painter();
		var ready = view(8, 4, 1, 4);
		var scanning = ready.withResourceGroups(List.of(new SpatialInventoryView.ResourceGroup(InventoryResourceKind.ITEM,
			"items", Status.READY), new SpatialInventoryView.ResourceGroup(InventoryResourceKind.FLUID, "fluids", Status.UPDATING)));
		painter.draw(scanning, REDUCED, 0);
		assertEquals(Component.translatable("pingforit.spatial.inventory.discovered_position", 5, 8), painter.header(600));
		painter.draw(scanning.withInteraction(InventoryInteractionMode.FULL_MAPPING), REDUCED, 1);
		assertEquals("5 / 8", painter.header(600).getString());
		assertEquals(1, painter.footer(600).size());
	}
}
