package nx.pingwheel.common.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RenderColorPolicyTest {

	@Test
	void markerColorPassesPingColorThroughUnchanged() {
		assertEquals(0xFFFFFFFF, RenderColorPolicy.markerColor(0xFFFFFFFF));
		assertEquals(0xFF64B5F6, RenderColorPolicy.markerColor(0xFF64B5F6));
		assertEquals(0x80FF6B6B, RenderColorPolicy.markerColor(0x80FF6B6B));
		assertEquals(0x00000000, RenderColorPolicy.markerColor(0x00000000));
	}

	@Test
	void inverseMarkerColorComplementsOnlyRgbAndKeepsTheMarkerAlpha() {
		assertEquals(0xFFFFC247, RenderColorPolicy.inverseMarkerColor(0xFF003DB8));
		assertEquals(0xFF9B4A09, RenderColorPolicy.inverseMarkerColor(0xFF64B5F6));
		assertEquals(0x80009494, RenderColorPolicy.inverseMarkerColor(0x80FF6B6B));
		assertEquals(0xFF000000, RenderColorPolicy.inverseMarkerColor(0xFFFFFFFF));
		assertEquals(0x00FFFFFF, RenderColorPolicy.inverseMarkerColor(0x00000000));
		for (int color : new int[] {0xFF000000, 0xFFFFFFFF, 0xFF64B5F6, 0x80FF6B6B, 0x00000000}) {
			assertEquals(color, RenderColorPolicy.inverseMarkerColor(RenderColorPolicy.inverseMarkerColor(color)),
				"inverting twice restores 0x" + Integer.toHexString(color));
		}
	}

	@Test
	void distanceTextColorIsAlwaysOpaqueWhite() {
		assertEquals(0xFFFFFFFF, RenderColorPolicy.distanceTextColor());
	}

	@Test
	void targetTextColorIsAlwaysOpaqueWhite() {
		assertEquals(0xFFFFFFFF, RenderColorPolicy.targetTextColor());
		assertEquals(RenderColorPolicy.TARGET_TEXT_COLOR, RenderColorPolicy.targetTextColor());
	}
}
