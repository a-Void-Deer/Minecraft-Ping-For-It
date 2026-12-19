package nx.pingwheel.common.render;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
	void itemBackplateDarkensThePingTintWithoutSwappingChannelsOrMakingItOpaque() {
		// Primary colors expose channel bleed; a mixed, faded color must not regain opacity.
		for (int marker : List.of(0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0x804DB8FF)) {
			int plate = RenderColorPolicy.itemBackplateColor(marker);
			assertTrue((plate >>> 24) > 0 && (plate >>> 24) < (marker >>> 24));
			for (int shift : List.of(0, 8, 16)) {
				int source = (marker >>> shift) & 0xFF;
				int channel = (plate >>> shift) & 0xFF;
				if (source == 0) assertEquals(0, channel);
				else assertTrue(channel > 0 && channel < source);
			}
		}
		int blue = RenderColorPolicy.itemBackplateColor(0x804DB8FF);
		assertTrue((blue & 0xFF) > (blue >>> 8 & 0xFF) && (blue >>> 8 & 0xFF) > (blue >>> 16 & 0xFF),
			"a mixed Ping Type color must retain its hue, not turn gray");
		assertEquals(0, RenderColorPolicy.itemBackplateColor(0x004DB8FF) >>> 24);
	}

	@Test
	void distanceTextColorIsAlwaysOpaqueWhite() {
		assertEquals(0xFFFFFFFF, RenderColorPolicy.distanceTextColor());
	}

	@Test
	void nameAndContentColoringAreMutuallyExclusive() {
		int marker = 0x80336699;
		for (boolean enabled : List.of(false, true)) {
			assertEquals(0xFFFFFFFF, RenderColorPolicy.targetText(marker, true, enabled, false).argb());
			assertEquals(enabled ? marker : 0xFFFFFFFF, RenderColorPolicy.targetText(marker, false, enabled, false).argb());
			assertEquals(enabled ? marker : 0xFFFFFFFF, RenderColorPolicy.contentText(marker, enabled, false).argb());
			assertEquals(0xFF7A7A7A, RenderColorPolicy.contentText(marker, enabled, true).argb());
		}
	}
}
