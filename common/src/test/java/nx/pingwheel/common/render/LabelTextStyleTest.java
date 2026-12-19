package nx.pingwheel.common.render;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Inspect glyphs at the native font boundary, through both direct and batched GUI drawing. */
@NotNullByDefault
class LabelTextStyleTest {
	private static final int MARKER = 0xFF336699;
	private static final int WHITE = 0xFFFFFFFF;

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void aSingleColoredCharacterProtectsTheEntireLocalizedName(boolean batch) throws Exception {
		var preserve = RenderColorPolicy.targetText(MARKER, false, true, true);
		var inherited = Component.empty().withColor(0x123456)
			.append(Component.literal("B").withStyle(style -> style.withBold(true)));
		var mixed = Component.translatableWithFallback("test.marker.name", "A%sC", inherited);
		var original = draw(mixed, preserve, batch);
		assertEquals("ABC", original.text.toString());
		assertEquals(List.of(WHITE, 0xFF123456, WHITE), original.colors);
		assertTrue(original.styles.get(1).isBold());

		var plain = Component.empty().append(Component.literal("A").withStyle(style -> style.withItalic(true)));
		var painted = draw(plain, preserve, batch);
		assertEquals(List.of(MARKER), painted.colors, "a non-color style does not prevent tinting");
		assertTrue(painted.styles.getFirst().isItalic());
		for (Component white : List.of(Component.literal("B").withColor(0xFFFFFF), Component.literal("§fB"))) {
			var name = Component.literal("A").append(white);
			assertEquals(List.of(WHITE, WHITE), draw(name, preserve, batch).colors, "even explicit white protects A");
		}
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void overridesKeepNonColorStylesAndLeaveTheCachedNameIntact(boolean batch) throws Exception {
		var name = Component.translatableWithFallback("test.marker.legacy", "A§a§lB§rC")
			.append(Component.literal("D").withStyle(Style.EMPTY.withColor(0xAB1234).withItalic(true)));
		var cached = name.getVisualOrderText();
		@Unmodifiable List<Integer> original = List.of(WHITE, 0xFF55FF55, WHITE, 0xFFAB1234);
		for (int marker : List.of(MARKER, 0xFFFF8800)) {
			var forced = draw(name, RenderColorPolicy.targetText(marker, false, true, false), batch);
			assertEquals("ABCD", forced.text.toString());
			assertEquals(List.of(marker, marker, marker, marker), forced.colors);
			assertTrue(forced.styles.get(1).isBold());
			assertFalse(forced.styles.get(2).isBold(), "legacy reset ends bold");
			assertTrue(forced.styles.getLast().isItalic());
			assertSame(cached, name.getVisualOrderText());
			assertEquals(original, draw(name, RenderColorPolicy.targetText(marker, false, true, true), batch).colors);
			assertEquals(original, draw(name, RenderColorPolicy.targetText(marker, true, true, false), batch).colors);
			assertEquals(original, draw(name, RenderColorPolicy.targetText(marker, false, false, false), batch).colors);
		}
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void contentUsesMarkerAlphaAndGreyTakesPrecedenceOverExplicitColors(boolean batch) throws Exception {
		var line = Component.literal("A§cB");
		int marker = 0x80336699;
		assertEquals(List.of(WHITE, 0xFFFF5555), draw(line, RenderColorPolicy.contentText(marker, false, false), batch).colors);
		assertEquals(List.of(marker, marker), draw(line, RenderColorPolicy.contentText(marker, true, false), batch).colors);
		for (boolean enabled : List.of(false, true)) {
			assertEquals(List.of(0xFF7A7A7A, 0xFF7A7A7A), draw(line, RenderColorPolicy.contentText(marker, enabled, true), batch).colors);
		}
	}

	private static GlyphFont draw(Component text, RenderColorPolicy.LabelColor color, boolean batch) throws Exception {
		var graphics = new RecordingWheelGraphics();
		var font = new GlyphFont();
		try (var queue = new MarkerHudBatch(graphics, (type, mesh, tint) -> {}, new NoDepth())) {
			var context = batch ? new DrawContext(graphics, (ctx, stack) -> fail("no item"), DrawContext.LOCAL_STROKE_ONLY, queue)
				: new DrawContext(graphics);
			if (batch) queue.beginSlot();
			assertTrue(context.renderLabel(font, text, 0, 1, null, color, failure -> fail(failure)));
			if (batch) queue.submit();
		}
		assertTrue(graphics.pose().clear());
		return font;
	}

	@NotNullByDefault
	private static final class GlyphFont extends Font {
		private final StringBuilder text = new StringBuilder();
		private final List<Integer> colors = new ArrayList<>();
		private final List<Style> styles = new ArrayList<>();

		GlyphFont() { super(id -> { throw new AssertionError("unexpected glyph lookup"); }, false); }
		@Override public int width(FormattedText text) { return 10; }
		@Override public int drawInBatch(FormattedCharSequence line, float x, float y, int color, boolean shadow,
			Matrix4f pose, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
			line.accept((index, style, codePoint) -> {
				text.appendCodePoint(codePoint);
				styles.add(style);
				@Nullable var rgb = style.getColor();
				colors.add(rgb == null ? color : (color & 0xFF000000) | rgb.getValue());
				return true;
			});
			return 0;
		}
	}

	@NotNullByDefault
	private static final class NoDepth implements CrosshairIndicatorBatch.DepthAccess {
		@Override public boolean enabled() { return false; }
		@Override public int function() { return 0; }
		@Override public boolean writeEnabled() { return true; }
		@Override public void write(boolean enabled) {}
		@Override public void restore(boolean enabled, int function) {}
	}
}
