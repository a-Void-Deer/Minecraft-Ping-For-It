package nx.pingwheel.common.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WheelOverlayRendererLayoutTest {

	@Test
	void visualDimensionsUseTheHalvedWheelScale() {
		assertEquals(6, WheelOverlayRenderer.ICON_SIZE);
		assertEquals(2, WheelOverlayRenderer.SELECTED_ARC_THICKNESS);
		assertEquals(2, WheelOverlayRenderer.SELECTED_CENTER_BORDER_THICKNESS);
		assertEquals(1, WheelOverlayRenderer.CENTER_MARK_THICKNESS);
	}

	@Test
	void rasterStrokesKeepAtLeastOnePixel() {
		assertEquals(1, WheelOverlayRenderer.ARC_THICKNESS);
		assertEquals(1, WheelOverlayRenderer.SEPARATOR_THICKNESS);
		assertEquals(1, WheelOverlayRenderer.CENTER_BORDER_THICKNESS);
	}

	@Test
	void targetAndOptionFontScalesAreIndependent() {
		assertEquals(0.05, WheelOverlayRenderer.optionLabelScale(10), 0.000001);
		assertEquals(2.0, WheelOverlayRenderer.optionLabelScale(400), 0.000001);
		assertEquals(2.0, WheelOverlayRenderer.optionLabelScale(1000),
			"the former 1000% input clamps to the 400% preference ceiling");
		assertEquals(0.1, WheelOverlayRenderer.targetLabelScale(10), 0.000001);
		assertEquals(4.0, WheelOverlayRenderer.targetLabelScale(400), 0.000001);
		assertEquals(4.0, WheelOverlayRenderer.targetLabelScale(1000),
			"the target label's actual scale ceiling differs from the option label's");
	}
}
