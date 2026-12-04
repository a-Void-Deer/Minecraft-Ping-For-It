package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.client.spatial.SpatialController.ChoiceView;
import nx.pingwheel.common.client.spatial.SpatialController.DwellEnd;
import nx.pingwheel.common.client.spatial.SpatialController.DwellEndReason;
import nx.pingwheel.common.client.spatial.SpatialController.DwellFrame;
import nx.pingwheel.common.client.spatial.SpatialController.DwellRun;
import nx.pingwheel.common.client.spatial.SpatialController.MenuView;
import nx.pingwheel.common.client.spatial.SpatialController.Point;
import nx.pingwheel.common.client.spatial.SpatialController.Snapshot;
import nx.pingwheel.common.client.spatial.SpatialController.Tuning;
import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.client.spatial.SpatialMenu;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Session;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Style;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.jetbrains.annotations.UnmodifiableView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.joml.Matrix4f;

import static org.junit.jupiter.api.Assertions.*;

/** Native HUD composition and viewport evidence from submitted GUI runs. */
@NotNullByDefault
class SpatialOverlayRendererDwellCompositionTest {

	private static final int CORE = 0x00FFFFFF;
	private static final int RIM = 0x00101010;
	private static final String WIDE_TITLE = "Choose a ping style";
	private static final Point ZERO = new Point(0, 0);
	private static final Viewport STANDARD = new Viewport(320, 240, 0, 0);
	private static final Style MOTION = new Style(0, 150, 1, 1, 42, 1, false, false);

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test void completelyOffscreenPoseCannotReplaceWhatWasPaintedBeforeAShrink() throws ReflectiveOperationException {
		var session = new Session();
		var origin = new Point(-100, 0);
		var wide = new Viewport(400, 240, 0, 0);
		var narrow = new Viewport(50, 240, 0, 0);
		var focused = radial(origin, ZERO, true, true, 0, "A");
		var unfocused = radial(origin, ZERO, false, true, 0, "A");
		assertTrue(narrow.centerX() + ZERO.x() > 0 && narrow.centerX() + ZERO.x() < narrow.width());
		draw(session, focused, wide, MOTION, 0, DwellFrame.NONE);
		var before = draw(session, focused, wide, MOTION, 200, active(0));
		@Unmodifiable Set<Pixel> expected = pixels(before, quad -> quad.rgb() == RIM);
		assertFalse(expected.isEmpty());
		var outside = draw(session, focused, narrow, MOTION, 240, active(0));
		assertTrue(pixels(outside, quad -> quad.rgb() == RIM).isEmpty(), "the full arrow is outside, but not the pointer");
		draw(session, unfocused, narrow, MOTION, 250, withdrawn(250));
		var restored = draw(session, unfocused, wide, MOTION, 260, DwellFrame.NONE);
		assertEquals(expected, pixels(restored, quad -> quad.rgb() == RIM), "recover the last real screen pose, not its offscreen replacement");
	}

	@Test void aSingleVisibleRimColumnIsEnoughToRememberThePose() throws ReflectiveOperationException {
		var session = new Session();
		var origin = new Point(-100, 0);
		var view = new Viewport(198, 240, 0, 0);
		var focused = radial(origin, ZERO, true, true, 0, "A");
		var unfocused = radial(origin, ZERO, false, true, 0, "A");
		draw(session, focused, view, MOTION, 0, DwellFrame.NONE);
		var before = draw(session, focused, view, MOTION, 201, active(200));
		// The almost-zero shaft rounds to column -1; only its one-pixel rim reaches the screen.
		@Unmodifiable Set<Pixel> expected = pixels(before, quad -> quad.rgb() == RIM);
		assertTrue(expected.stream().anyMatch(pixel -> pixel.x() == 0));
		assertTrue(expected.stream().noneMatch(pixel -> pixel.x() > 0));
		var canceled = draw(session, unfocused, view, MOTION, 202, withdrawn(202));
		assertEquals(expected, pixels(canceled, quad -> quad.rgb() == RIM));
	}

	@Test void firstFadeByteStartsAtTheByteActuallySubmitted() throws ReflectiveOperationException {
		var session = new Session();
		var pointer = new Point(110, 0);
		var focused = radial(ZERO, pointer, true, true, 0, "A");
		var unfocused = radial(ZERO, pointer, false, true, 0, "A");
		draw(session, focused, STANDARD, MOTION, 0, active(0));
		var halfway = draw(session, focused, STANDARD, MOTION, 80, active(0));
		var firstFade = draw(session, unfocused, STANDARD, MOTION, 101, withdrawn(100));
		for (var graphics : List.of(halfway, firstFade)) {
			@Unmodifiable List<Quad> dark = quads(graphics).stream().filter(quad -> quad.rgb() == RIM).toList();
			assertFalse(dark.isEmpty());
			assertTrue(dark.stream().allMatch(quad -> quad.color() >>> 24 == 128),
				"one millisecond from byte 128 still rounds to 128; fading the raw half would round to 127");
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void oversizedOpaqueTitlePaintsArrowAboveItsFillButBelowItsText(boolean reduced) throws ReflectiveOperationException {
		var session = new Session();
		var wide = wideTitleStyle(reduced);
		var radial = radial(ZERO, new Point(-42, 0), true, true, 8, WIDE_TITLE);
		var font = new StrokeFont();
		draw(session, radial, STANDARD, wide, 0, DwellFrame.NONE, font);
		var graphics = draw(session, radial, STANDARD, wide, 200, active(0), font);
		var area = new Pixel(155, 120);
		@Unmodifiable List<Quad> all = quads(graphics);
		var title = all.stream().filter(quad -> quad.color() == 0xFF1A1A1A && quad.contains(area)).findFirst().orElseThrow();
		var core = all.stream().filter(quad -> quad.rgb() == CORE && quad.contains(area)).findFirst().orElseThrow();
		assertTrue(all.indexOf(title) < all.indexOf(core), "even an opaque focused fill cannot overpaint its interior arrow");
		assertTitleStrokeOverlapsArrowOnTop(graphics);
		assertTrue(all.stream().anyMatch(quad -> quad.rgb() == RIM && quad.batch() == core.batch()));
		assertTrue(core.right() - core.left() >= 1 && core.bottom() - core.top() == 1,
			"the 400% title text transform must not scale the arrow pixels");
		assertTrue(session.paintedChoiceIds().contains("a"));
	}

	@Test void onePixelRetreatKeepsTheOldTitleLayerAndCoversTheOldArrowWithTheNewOne() throws ReflectiveOperationException {
		var session = new Session();
		var wide = wideTitleStyle(true);
		var font = new StrokeFont();
		var child = SpatialMenu.of("intent-child", SpatialMenu.Choice.leaf("send", "Send", "send"));
		var controller = new SpatialController(SpatialMenu.of("root",
			SpatialMenu.Choice.branch("intent", WIDE_TITLE, child).withSector(270, 360)), new Tuning(24, 42, 320, false, 500));
		controller.start(0);
		controller.movePhysical(-42, 0, 40);
		var reached = controller.snapshot();
		assertTrue(reached.radialStrokeReached());
		var active = draw(session, reached, STANDARD, wide, 100, controller.takeDwellFrameForPaint(), font);
		var pixel = new Pixel(155, 120);
		assertEquals(0xFFFFFFFF, lastColorAt(active, pixel));
		@Unmodifiable Set<Pixel> rim = pixels(active, quad -> quad.rgb() == RIM);
		assertFalse(rim.isEmpty());

		controller.movePhysical(1, 0, 100);
		var retreated = controller.snapshot();
		assertEquals("intent", retreated.focusId());
		assertFalse(retreated.radialStrokeReached(), "the same logical title is now a resting node rather than a follower");
		var ended = controller.takeDwellFrameForPaint();
		assertEquals(DwellEndReason.WITHDRAWN, java.util.Objects.requireNonNull(ended.ended()).reason());
		var withdrawn = draw(session, retreated, STANDARD, wide, 100, ended, font);
		assertEquals(0xFFFFFFFF, lastColorAt(withdrawn, pixel), "at the withdrawal instant the title cannot extinguish its own arrow");
		assertEquals(rim, pixels(withdrawn, quad -> quad.rgb() == RIM));
		assertEquals(List.of(255), whitePixelsAt(withdrawn, pixel), "draw the frozen arrow once, not above and below the title");
		assertTitleStrokeOverlapsArrowOnTop(withdrawn);
		var movedTitle = draw(session, retreated, new Viewport(320, 240, 8, -3), wide, 105, DwellFrame.NONE, font);
		assertEquals(rim, pixels(movedTitle, quad -> quad.rgb() == RIM), "keep borrowing the layer, never its new screen position");

		controller.movePhysical(-1, 0, 110);
		var reentered = draw(session, controller.snapshot(), STANDARD, wide, 110, controller.takeDwellFrameForPaint(), font);
		assertEquals(List.of(250, 255), whitePixelsAt(reentered, pixel), "same-layer afterimage submits before the new active arrow");
	}

	@Test void aMissingTitleOwnerReturnsTheAfterimageToTheOrdinaryLayer() throws ReflectiveOperationException {
		var session = new Session();
		var wide = wideTitleStyle(true);
		var pointer = new Point(-42, 0);
		var original = radial(ZERO, pointer, true, true, 0, WIDE_TITLE);
		var active = draw(session, original, STANDARD, wide, 0, active(0));
		var pixel = new Pixel(155, 120);
		assertEquals(0xFFFFFFFF, lastColorAt(active, pixel));
		var differentMenu = new MenuView("unrelated", ZERO, ZERO, "a", original.menus().getFirst().choices());
		var replacement = new Snapshot(true, pointer, List.of(), "a", List.of(differentMenu), 0, 0, 42, true, 0, 0, 0, 0);
		var canceled = draw(session, replacement, STANDARD, wide, 100, withdrawn(100));
		assertEquals(List.of(255), whitePixelsAt(canceled, pixel), "ordinary fallback still emits the afterimage once");
		assertEquals(0xFF1A1A1A, lastColorAt(canceled, pixel), "same choice ID in another menu cannot borrow its title layer");
	}

	@Test void lateFollowerConnectorCannotDarkenAnActiveOrDetachedArrow() throws ReflectiveOperationException {
		var session = new Session();
		var control = new Session();
		var pointer = new Point(115, 31);
		var branch = radial(ZERO, pointer, true, true, 8, "A");
		var leaf = radial(ZERO, pointer, true, false, 8, "A");
		draw(session, branch, STANDARD, MOTION, 0, DwellFrame.NONE);
		draw(control, branch, STANDARD, MOTION, 0, DwellFrame.NONE);
		var waiting = draw(session, branch, STANDARD, MOTION, 300, active(0));
		var ordinary = draw(control, branch, STANDARD, MOTION, 300, DwellFrame.NONE);
		var ordinaryLeaf = draw(control, leaf, STANDARD, MOTION, 300, DwellFrame.NONE);
		var canceled = draw(session, leaf, STANDARD, MOTION, 300, withdrawn(300));
		@Unmodifiable Set<Pixel> intact = connectorPixels(ordinary);
		assertEquals(intact, connectorPixels(ordinaryLeaf), "ordinary leaves keep the same full connector without an arrow");
		int waitingText = textBatch(waiting);
		@Unmodifiable Set<Pixel> arrow = pixels(waiting, quad -> (quad.rgb() == CORE || quad.rgb() == RIM)
			&& quad.batch() < waitingText);
		Set<Pixel> uncovered = new HashSet<>(intact);
		uncovered.removeAll(arrow);
		assertFalse(uncovered.isEmpty(), "keep the rest of the conventional connector");
		assertTrue(uncovered.size() < intact.size(), "fixture must exercise real overlap on that diagonal");
		assertEquals(uncovered, connectorPixels(waiting), "the late gray line must not cover even one submitted arrow pixel");
		assertEquals(uncovered, connectorPixels(canceled), "a new connector cannot cover a still-visible afterimage either");
		assertEquals(pixels(waiting, quad -> quad.color() == 0xFF101010), pixels(canceled, quad -> quad.color() == 0xFF101010));
		assertEquals(waiting.batches().size(), ordinary.batches().size(), "no extra arrow or connector flush");
	}

	private static DwellFrame active(long at) { return new DwellFrame(new DwellRun(1, "root", "a", "child", at, 400), null); }
	private static DwellFrame withdrawn(long at) { return new DwellFrame(null, new DwellEnd(1, at, DwellEndReason.WITHDRAWN)); }
	private static Style wideTitleStyle(boolean reduced) {
		return Style.fromLegacyFontSizes(0, 150, 400, 100, 42, 1, false, reduced);
	}

	private static Snapshot radial(Point origin, Point pointer, boolean focused, boolean branch, double deadzone, String label) {
		@Nullable String id = focused ? "a" : null;
		var node = new ChoiceView("a", label, branch ? null : "action", false, false, false, branch, focused, 0, 360, null);
		return new Snapshot(true, pointer, List.of(), id, List.of(new MenuView("root", origin, ZERO, id, List.of(node))),
			0, deadzone, 42, focused, 0, 0, 0, 0);
	}

	private static RecordingWheelGraphics draw(Session session, Snapshot radial, Viewport view, Style style, long at,
		DwellFrame dwell) throws ReflectiveOperationException {
		return draw(session, radial, view, style, at, dwell, new RecordingWheelGraphics.MarkerFont());
	}

	private static RecordingWheelGraphics draw(Session session, Snapshot radial, Viewport view, Style style, long at,
		DwellFrame dwell, Font font) throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		session.drawFrame(radial, null, choice -> Component.literal(choice.label()), null, style, TimeUnit.MILLISECONDS.toNanos(at),
			view, view.width(), view.height(), SpatialOverlayRenderer.nativePainter(graphics, font), dwell);
		return graphics;
	}

	@NotNullByDefault private record Pixel(int x, int y) {}
	@NotNullByDefault private record Quad(int batch, int color, double left, double top, double right, double bottom) {
		int rgb() { return color & 0xFFFFFF; }
		boolean contains(Pixel pixel) {
			return pixel.x() + .5 >= left && pixel.x() + .5 < right && pixel.y() + .5 >= top && pixel.y() + .5 < bottom;
		}
	}

	private static int textBatch(RecordingWheelGraphics graphics) {
		@Unmodifiable List<RecordingWheelGraphics.Batch> submitted = graphics.batches();
		for (int i = submitted.size() - 1; i >= 0; i--) {
			if (submitted.get(i).type() == RecordingWheelGraphics.foreignType()) return i;
		}
		throw new AssertionError("expected title glyphs");
	}

	private static @Unmodifiable Set<Pixel> connectorPixels(RecordingWheelGraphics graphics) {
		int text = textBatch(graphics);
		return pixels(graphics, quad -> quad.batch() > text && quad.color() == SpatialOverlayRenderer.GUIDE_COLOR);
	}

	private static int lastColorAt(RecordingWheelGraphics graphics, Pixel pixel) {
		return quads(graphics).reversed().stream().filter(quad -> quad.contains(pixel)).findFirst().orElseThrow().color();
	}

	private static @Unmodifiable List<Integer> whitePixelsAt(RecordingWheelGraphics graphics, Pixel pixel) {
		return quads(graphics).stream().filter(quad -> quad.rgb() == CORE && quad.contains(pixel))
			.map(quad -> quad.color() >>> 24).toList();
	}

	private static void assertTitleStrokeOverlapsArrowOnTop(RecordingWheelGraphics graphics) {
		@Unmodifiable List<Quad> fills = quads(graphics);
		@Unmodifiable List<Quad> glyphs = quads(graphics, true);
		boolean overlap = false;
		// The west-facing arrow occupies this short section of the menu's center row.
		for (int x = 148; x <= 160; x++) {
			var pixel = new Pixel(x, 120);
			@Nullable Quad arrow = fills.stream().filter(quad -> quad.rgb() == CORE && quad.contains(pixel)).findFirst().orElse(null);
			@Nullable Quad glyph = glyphs.stream().filter(quad -> quad.contains(pixel)).findFirst().orElse(null);
			if (arrow != null && glyph != null) {
				overlap = true;
				assertTrue(glyph.batch() > arrow.batch(), "the overlapping title stroke, not the arrow, wins pixel " + pixel);
			}
		}
		assertTrue(overlap, "the title stroke and arrow must cover at least one actual pixel together");
	}

	private static @Unmodifiable Set<Pixel> pixels(RecordingWheelGraphics graphics, Predicate<Quad> matches) {
		Set<Pixel> result = new HashSet<>();
		for (var quad : quads(graphics)) {
			if (!matches.test(quad)) continue;
			for (int y = (int) Math.floor(quad.top()); y < quad.bottom(); y++) {
				for (int x = (int) Math.floor(quad.left()); x < quad.right(); x++) {
					var pixel = new Pixel(x, y);
					if (quad.contains(pixel)) result.add(pixel);
				}
			}
		}
		return Set.copyOf(result);
	}

	private static @Unmodifiable List<Quad> quads(RecordingWheelGraphics graphics) {
		return quads(graphics, false);
	}

	private static @Unmodifiable List<Quad> quads(RecordingWheelGraphics graphics, boolean glyphs) {
		@Unmodifiable List<RecordingWheelGraphics.Batch> submitted = graphics.batches();
		List<Quad> result = new ArrayList<>();
		for (int i = 0; i < submitted.size(); i++) {
			var batch = submitted.get(i);
			if ((batch.type() == RecordingWheelGraphics.foreignType()) != glyphs) continue;
			@Unmodifiable List<RecordingWheelGraphics.Vertex> vertices = batch.vertices();
			for (int j = 0; j < vertices.size(); j += 4) {
				@UnmodifiableView List<RecordingWheelGraphics.Vertex> corners = vertices.subList(j, j + 4);
				result.add(new Quad(i, corners.getFirst().argb(),
					corners.stream().mapToDouble(RecordingWheelGraphics.Vertex::x).min().orElseThrow(),
					corners.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).min().orElseThrow(),
					corners.stream().mapToDouble(RecordingWheelGraphics.Vertex::x).max().orElseThrow(),
					corners.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).max().orElseThrow()));
			}
		}
		return List.copyOf(result);
	}

	/** Records one stem per non-space glyph via stock drawString, under the real text transform. */
	@NotNullByDefault private static final class StrokeFont extends Font {
		private static final int ADVANCE = 6;
		private final StringSplitter metrics = new StringSplitter((code, style) -> ADVANCE);

		private StrokeFont() { super(id -> { throw new AssertionError("recorded font needs no glyph atlas"); }, false); }
		@Override public StringSplitter getSplitter() { return metrics; }
		@Override public int width(FormattedText text) { return (int) Math.ceil(metrics.stringWidth(text)); }

		@Override public int drawInBatch(FormattedCharSequence label, float x, float y, int color, boolean shadow,
			Matrix4f matrix, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
			label.accept((index, style, code) -> {
				if (!Character.isWhitespace(code)) {
					var sink = buffers.getBuffer(RecordingWheelGraphics.foreignType());
					for (var vertex : RecordingWheelGraphics.quad(x + index * ADVANCE + 1, y, 1, lineHeight, 0, color))
						sink.addVertex(matrix, vertex.x(), vertex.y(), vertex.z()).setColor(vertex.argb());
				}
				return true;
			});
			return (int) x;
		}
	}
}
