package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * CPU regression for the reload-owned arrow alpha dilation. The recorded batch
 * tests never execute {@code dilate}, so these checks compare the real helper
 * with an independent rectangle-maximum oracle on a non-square grid. No
 * texture, shader or GL state is touched.
 */
@NotNullByDefault
class DirectionArrowTextureDilateTest {

	private static final int WIDTH = 11;
	private static final int HEIGHT = 7;
	private static final int REACH_X = 2;
	private static final int REACH_Y = 1;

	@Test
	void dilateEqualsTheIndependentNeighborhoodMaximum() {
		var source = fixtureGrid();
		var dilated = source.clone();

		DirectionArrowTexture.dilate(dilated, WIDTH, HEIGHT, REACH_X, REACH_Y);

		for (int y = 0; y < HEIGHT; y++) {
			for (int x = 0; x < WIDTH; x++) {
				assertEquals(neighborhoodMaximum(source, WIDTH, HEIGHT, x, y, REACH_X, REACH_Y),
					Byte.toUnsignedInt(dilated[y * WIDTH + x]), "alpha at " + x + "," + y);
			}
		}
	}

	@Test
	void narrowPartialFeatureSpreadsWithoutFillingUnrelatedTransparentRegions() {
		var source = fixtureGrid();
		var dilated = source.clone();

		DirectionArrowTexture.dilate(dilated, WIDTH, HEIGHT, REACH_X, REACH_Y);

		// The one-pixel-wide line carries its partial alpha across both reaches.
		assertEquals(96, unsigned(dilated, WIDTH, 0, 0));
		assertEquals(96, unsigned(dilated, WIDTH, 2, 0));
		assertEquals(160, unsigned(dilated, WIDTH, 0, 1));
		assertEquals(200, unsigned(dilated, WIDTH, 0, 3));
		assertEquals(40, unsigned(dilated, WIDTH, 8, 0));
		// Column 5 sits between the disconnected features and beyond both reaches.
		for (int y = 0; y < HEIGHT; y++) {
			assertEquals(0, unsigned(dilated, WIDTH, 5, y), "unrelated transparent column at row " + y);
		}
	}

	@Test
	void horizontalReachDoesNotWrapIntoTheNextRowStart() {
		int width = 5, height = 4, reachX = 2, reachY = 1;
		var source = new byte[width * height];
		source[4] = (byte)90; // Last column of row 0.
		var dilated = source.clone();

		DirectionArrowTexture.dilate(dilated, width, height, reachX, reachY);

		assertEquals(90, unsigned(dilated, width, 2, 0));
		assertEquals(90, unsigned(dilated, width, 4, 0));
		assertEquals(90, unsigned(dilated, width, 2, 1));
		// A flat-index search would reach these cells through the end of row 0.
		assertEquals(0, unsigned(dilated, width, 0, 1));
		assertEquals(0, unsigned(dilated, width, 1, 1));
		for (int y = 2; y < height; y++) {
			for (int x = 0; x < width; x++) {
				assertEquals(0, unsigned(dilated, width, x, y), "row " + y + " lies beyond the vertical reach");
			}
		}
	}

	@Test
	void axesApplyTheirOwnReachInsteadOfOneSharedExtent() {
		int width = 5, height = 5;
		var horizontal = centerPixel();
		DirectionArrowTexture.dilate(horizontal, width, height, 2, 0);

		for (int x = 0; x < width; x++) assertEquals(111, unsigned(horizontal, width, x, 2), "horizontal reach");
		assertEquals(0, unsigned(horizontal, width, 2, 1));
		assertEquals(0, unsigned(horizontal, width, 2, 3));

		var vertical = centerPixel();
		DirectionArrowTexture.dilate(vertical, width, height, 0, 2);

		for (int y = 0; y < height; y++) assertEquals(111, unsigned(vertical, width, 2, y), "vertical reach");
		assertEquals(0, unsigned(vertical, width, 1, 2));
		assertEquals(0, unsigned(vertical, width, 3, 2));
	}

	private static byte @Unmodifiable [] fixtureGrid() {
		var grid = new byte[WIDTH * HEIGHT];
		// One-pixel-wide disconnected line at x=2 with partial alpha, including
		// values above the signed byte range.
		grid[1 * WIDTH + 2] = (byte)96;
		grid[2 * WIDTH + 2] = (byte)160;
		grid[3 * WIDTH + 2] = (byte)200;
		grid[4 * WIDTH + 2] = (byte)64;
		// Disconnected row segment at the right; clear columns separate them.
		grid[5 * WIDTH + 8] = (byte)255;
		grid[5 * WIDTH + 9] = (byte)128;
		// Isolated corner feature that a flat-index search could duplicate.
		grid[0 * WIDTH + 10] = (byte)40;
		return grid;
	}

	private static byte @Unmodifiable [] centerPixel() {
		var grid = new byte[25];
		grid[2 * 5 + 2] = (byte)111;
		return grid;
	}

	private static int neighborhoodMaximum(byte @Unmodifiable [] source, int width, int height,
		int x, int y, int reachX, int reachY) {
		int maximum = 0;
		for (int sy = Math.max(0, y - reachY); sy <= Math.min(height - 1, y + reachY); sy++) {
			for (int sx = Math.max(0, x - reachX); sx <= Math.min(width - 1, x + reachX); sx++) {
				maximum = Math.max(maximum, Byte.toUnsignedInt(source[sy * width + sx]));
			}
		}
		return maximum;
	}

	private static int unsigned(byte @Unmodifiable [] alpha, int width, int x, int y) {
		return Byte.toUnsignedInt(alpha[y * width + x]);
	}
}
