package nx.pingwheel.common.render;

import java.util.List;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import nx.pingwheel.common.render.SpatialOverlayRenderer.FillPainter;
import nx.pingwheel.common.render.SpatialOverlayRenderer.NodeLayout;

import static nx.pingwheel.common.render.SpatialOverlayRenderer.withAlpha;

/** Pixel ice in the Back title's local coordinates. Both passes borrow the frame's ordinary GUI batch. */
@NotNullByDefault
final class WheelBackIce {
	private WheelBackIce() {}

	static final long BURST_MILLIS = 420L;
	private static final int WIDTH = 32, HEIGHT = 18;
	private static final int WHITE = 0xFFF5FFFF, LIGHT = 0xFFBCF4FF, CYAN = 0xFF74D8FF;
	private static final int BLUE = 0xFF399CDD, DEEP = 0xFF155387;

	// Bright cut faces at the rim, translucent diagonal reflections over the dark glass.
	private static final @Unmodifiable List<String> FROST = List.of(
		".WWWWWIIIIIIWWWWIICCCIIIIWWWWWI.",
		"WIIWWICCCCCIIIICCBBBBCCIWWWIICCB",
		"IWWICCBbbbbCCBbbbbbblCIWWIICCCIB",
		"IWICBl.....bb......slIICCBbbBCIC",
		"IICBl.....ss......slls.....bBCID",
		"ICCbl....ss......slls......bCICD",
		"ICB....sss......slls.......lICBD",
		"ICb...sss......slls.......lCIBBD",
		"CBb..sss......slls.......slCBbBD",
		"IBb.sss......slls........sBBbbBD",
		"ICblss......slls........sbBbbbBC",
		"ICls...b...slls.......ss.bBbbBCI",
		"CICl..bb..slls.......ss..bbblCID",
		"BCICBbbb.slls.......ss..bbbCCIBD",
		"BCCIIBbbllls.......ss...bBCIICBD",
		"DBBCCICBBBCClbbbbbllbBBCCIICCBBD",
		"DDBBCCBBBCCICBBBBCCBCCIICCBBBDDD",
		".DDDBBBDDDBBBBDDDDBBBBBDDDBBBDD.");

	// Successive x,y pairs along each fracture, from the rim inwards.
	private static final int @Unmodifiable [] @Unmodifiable [] CRACKS = {
		{9, 0, 9, 1, 8, 2, 7, 2, 6, 3, 5, 4, 5, 5},
		{31, 6, 30, 7, 29, 7, 28, 8, 29, 9, 29, 10, 28, 11},
		{2, 17, 3, 16, 3, 15, 4, 14, 3, 13, 2, 12}
	};

	private static final @Unmodifiable List<@Unmodifiable List<String>> CHIPS = List.of(
		List.of(".WWI", "WICB", "ICBD", "BD.."), List.of("WI.", "ICB", ".CB", ".D."),
		List.of(".WW", "ICC", "BD."), List.of("WI", "CB"), List.of("I"));

	@NotNullByDefault
	private record Piece(int x, int y, int dx, int dy, int chip) {}

	private static final @Unmodifiable List<Piece> PIECES = List.of(
		new Piece(-13, -7, -29, -69, 0), new Piece(-8, -7, -16, -92, 2), new Piece(-2, -8, 7, -72, 3),
		new Piece(7, -7, 19, -85, 1), new Piece(13, -6, 34, -54, 0), new Piece(14, 2, 37, -31, 3),
		new Piece(11, 8, 24, -14, 2), new Piece(6, 9, 13, -22, 1), new Piece(-6, 8, -9, -16, 3),
		new Piece(-12, 9, -24, -27, 1), new Piece(-15, 3, -36, -35, 2), new Piece(-14, -3, -41, -52, 3),
		new Piece(-11, -6, -12, -58, 4), new Piece(10, -5, 35, -79, 4), new Piece(9, 6, 39, -12, 4),
		new Piece(-10, 5, -33, -4, 4), new Piece(2, 8, 3, -7, 4), new Piece(-5, -8, -3, -99, 4));

	/** The caller already applied the displayed title pose. Use its rounded fill bounds, even for odd widths. */
	static void cover(WheelQuadBatch batch, NodeLayout frame, double melt, double alpha) {
		var pose = batch.graphics().pose();
		pose.pushPose();
		try {
			pose.translate(frame.left(), frame.top(), 0.0);
			pose.scale((frame.right() - frame.left()) / (float) WIDTH, (frame.bottom() - frame.top()) / (float) HEIGHT, 1.0f);
			paintCover(batch, melt, alpha);
		} finally {
			pose.popPose();
		}
		// Wide translations and large fonts can put glyphs under the bright corners.
		// Shade just the text bed, leaving the ordinary line, border and label to paint last.
		int inset = (int) SpatialOverlayRenderer.NODE_TEXT_INSET;
		int pad = (int) (SpatialOverlayRenderer.NODE_VERTICAL_PADDING / 2);
		fill(batch, frame.left() + inset, frame.top() + pad, frame.right() - inset, frame.bottom() - pad,
			0xFF031830, alpha * (0.48 - 0.28 * melt));
	}

	static void paintCover(FillPainter painter, double melt, double alpha) {
		fill(painter, 0, 0, WIDTH, HEIGHT, 0xFF11487D, alpha * (0.88 - 0.67 * melt));
		for (int y = 0; y < HEIGHT; y++) {
			String row = FROST.get(y);
			int start = 0, run = 0;
			for (int x = 0; x <= WIDTH; x++) {
				// Fixed, stepped melt front: the middle thins first, leaving ice in the corners until thaw.
				int color = 0;
				if (x < WIDTH && row.charAt(x) != '.') {
					int edge = Math.min(x, WIDTH - 1 - x) + Math.min(y, HEIGHT - 1 - y);
					int depth = 23 - edge + (x + 2 * y) % 4;
					color = withAlpha(tone(row.charAt(x)), alpha * Math.clamp((depth - 16 * melt) / 3, 0.0, 1.0));
				}
				if (run == color) continue;
				if ((run >>> 24) != 0) painter.fill(start, y, x, y + 1, run);
				start = x;
				run = color;
			}
		}
		int loss = (int) (melt * 3.8);
		icicle(painter, 4, 6 - loss, alpha);
		icicle(painter, 10, 3 - loss, alpha);
		icicle(painter, 22, 4 - loss, alpha);
		icicle(painter, 27, 5 - loss, alpha);
		int steps = 2 + (int) (5.9 * melt);
		for (int @Unmodifiable [] path : CRACKS) {
			for (int i = 0; i < Math.min(path.length, 2 * steps); i += 2) {
				int x = path[i], y = path[i + 1];
				fill(painter, x, y, x + 1, y + 1, DEEP, alpha);
				fill(painter, x - 1, y, x, y + 1, LIGHT, alpha);
			}
		}
		glint(painter, 3, 1, melt - 0.06, alpha);
		glint(painter, 29, 3, melt - 0.36, alpha);
		glint(painter, 3, 14, melt - 0.65, alpha);
		glint(painter, 28, 14, melt - 0.94, alpha);
	}

	private static void icicle(FillPainter painter, int x, int length, double alpha) {
		if (length < 1) return;
		fill(painter, x - 1, HEIGHT, x + 2, HEIGHT + Math.max(1, length - 3), BLUE, alpha);
		fill(painter, x, HEIGHT, x + 1, HEIGHT + length, CYAN, alpha);
		fill(painter, x - 1, HEIGHT, x, HEIGHT + Math.max(1, length - 2), LIGHT, alpha);
		fill(painter, x, HEIGHT + length - 1, x + 1, HEIGHT + length, WHITE, alpha);
	}

	private static void glint(FillPainter painter, int x, int y, double offset, double alpha) {
		double shine = 1.0 - Math.abs(offset) * 11.0;
		if (shine <= 0.0) return;
		fill(painter, x - 1, y, x + 2, y + 1, WHITE, alpha * shine);
		fill(painter, x, y - 2, x + 1, y + 3, WHITE, alpha * shine);
	}

	/** The detached burst uses the old frame's actual centre, size and scale, never the current pointer. */
	static void burst(WheelQuadBatch batch, NodeLayout frame, long ageMillis, double alpha) {
		var pose = batch.graphics().pose();
		pose.pushPose();
		try {
			pose.translate((frame.left() + frame.right()) / 2.0, (frame.top() + frame.bottom()) / 2.0, 0.0);
			pose.scale((frame.right() - frame.left()) / (float) WIDTH, (frame.bottom() - frame.top()) / (float) HEIGHT, 1.0f);
			paintBurst(batch, ageMillis, alpha);
		} finally {
			pose.popPose();
		}
	}

	static void paintBurst(FillPainter painter, long ageMillis, double alpha) {
		if (ageMillis < 0 || ageMillis >= BURST_MILLIS) return;
		double t = (double) ageMillis / BURST_MILLIS;
		for (Piece piece : PIECES) {
			double fade = Math.min(1.0, (1.0 - t) * 2.1 - piece.chip() * 0.08);
			if (fade <= 0.0) continue;
			@Unmodifiable List<String> tile = CHIPS.get(fade < 0.28 ? CHIPS.size() - 1 : piece.chip());
			int left = (int) Math.round(piece.x() + piece.dx() * t) - tile.getFirst().length() / 2;
			int top = (int) Math.round(piece.y() + piece.dy() * t + 60 * t * t) - tile.size() / 2;
			for (int y = 0; y < tile.size(); y++) {
				String row = tile.get(y);
				for (int x = 0; x < row.length(); x++) {
					if (row.charAt(x) != '.') fill(painter, left + x, top + y, left + x + 1, top + y + 1,
						tone(row.charAt(x)), alpha * fade);
				}
			}
		}
	}

	private static int tone(char cell) {
		return switch (cell) {
			case 'W' -> WHITE;
			case 'I' -> LIGHT;
			case 'C' -> CYAN;
			case 'B' -> BLUE;
			case 'D' -> DEEP;
			case 'l' -> 0x508CDFFF;
			case 'b' -> 0x39438CE7;
			case 's' -> 0x29B8F4FF;
			default -> throw new IllegalArgumentException("unknown ice pixel");
		};
	}

	private static void fill(FillPainter painter, int left, int top, int right, int bottom, int color, double alpha) {
		int argb = withAlpha(color, alpha);
		if ((argb >>> 24) != 0) painter.fill(left, top, right, bottom, argb);
	}
}
