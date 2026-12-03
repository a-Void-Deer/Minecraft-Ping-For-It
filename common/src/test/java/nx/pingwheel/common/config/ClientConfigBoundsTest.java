package nx.pingwheel.common.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientConfigBoundsTest {
	@Test
	void wheelOpacitySettersClampTheFormerOffValueAndRetainExplicitValues() {
		ClientConfig config = new ClientConfig();
		config.setWheelOpacity(0);
		assertEquals(20, config.getWheelOpacity(), "the former Off value is below the preference floor");
		config.setWheelOpacity(ClientConfigBounds.MIN_WHEEL_OPACITY - 1);
		assertEquals(ClientConfigBounds.MIN_WHEEL_OPACITY, config.getWheelOpacity());
		config.setWheelOpacity(127);
		assertEquals(127, config.getWheelOpacity());
		config.setWheelOpacity(ClientConfigBounds.MAX_WHEEL_OPACITY + 1);
		assertEquals(ClientConfigBounds.MAX_WHEEL_OPACITY, config.getWheelOpacity());

		config.setWheelTargetOpacity(0);
		assertEquals(20, config.getWheelTargetOpacity(), "the former Off value is below the preference floor");
		config.setWheelTargetOpacity(ClientConfigBounds.MIN_WHEEL_TARGET_OPACITY - 1);
		assertEquals(ClientConfigBounds.MIN_WHEEL_TARGET_OPACITY, config.getWheelTargetOpacity());
		config.setWheelTargetOpacity(149);
		assertEquals(149, config.getWheelTargetOpacity());
		config.setWheelTargetOpacity(ClientConfigBounds.MAX_WHEEL_TARGET_OPACITY + 1);
		assertEquals(ClientConfigBounds.MAX_WHEEL_TARGET_OPACITY, config.getWheelTargetOpacity());
	}

	@Test
	void wheelHoldMillisClampsDirectValues() {
		int inRange = ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS + 1;
		assertEquals(ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS, ClientConfigBounds.clampWheelHoldMillis(Integer.MIN_VALUE));
		assertEquals(inRange, ClientConfigBounds.clampWheelHoldMillis(inRange));
		assertEquals(ClientConfigBounds.MAX_WHEEL_HOLD_MILLIS, ClientConfigBounds.clampWheelHoldMillis(Integer.MAX_VALUE));
	}

	@Test
	void compatibilitySliceMaximumFitsTheHoldAndUiStep() {
		int step = ClientConfigBounds.LONG_PRESS_COMPATIBILITY_SLICE_MILLIS_STEP;
		for (int hold : new int[] {
			ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS, 213, ClientConfigBounds.MAX_WHEEL_HOLD_MILLIS
		}) {
			int maximum = ClientConfigBounds.effectiveLongPressCompatibilitySliceMaxMillis(hold);
			assertTrue(maximum >= ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS);
			assertTrue(maximum <= ClientConfigBounds.MAX_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS);
			assertTrue(maximum <= Math.max(hold / 2, ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS));
			assertEquals(0, maximum % step);
			if (hold / 2 >= ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS
				&& hold / 2 <= ClientConfigBounds.MAX_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS) {
				assertTrue(hold / 2 - maximum < step);
			}
		}
		int invalidHoldMaximum = ClientConfigBounds.effectiveLongPressCompatibilitySliceMaxMillis(Integer.MIN_VALUE);
		assertTrue(invalidHoldMaximum >= ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS);
		assertTrue(invalidHoldMaximum <= Math.max(ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS / 2,
			ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS));
		if (ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS / 2
			>= ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS) {
			assertTrue(ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS / 2 - invalidHoldMaximum < step);
		}
	}

	@Test
	void compatibilitySliceClampHonorsAnExplicitValidHold() {
		int hold = 210;
		assertEquals(
			ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS,
			ClientConfigBounds.clampLongPressCompatibilitySliceMillis(Integer.MIN_VALUE, hold));
		assertEquals(35, ClientConfigBounds.clampLongPressCompatibilitySliceMillis(35, hold));
		assertEquals(hold / 2, ClientConfigBounds.clampLongPressCompatibilitySliceMillis(Integer.MAX_VALUE, hold));
	}

	@Test
	void cancelHalfConeAngleClampsDirectValues() {
		int inRange = ClientConfigBounds.MIN_CANCEL_HALF_CONE_ANGLE_DEGREES + 1;
		assertEquals(ClientConfigBounds.MIN_CANCEL_HALF_CONE_ANGLE_DEGREES,
			ClientConfigBounds.clampCancelHalfConeAngleDegrees(Integer.MIN_VALUE));
		assertEquals(inRange, ClientConfigBounds.clampCancelHalfConeAngleDegrees(inRange));
		assertEquals(ClientConfigBounds.MAX_CANCEL_HALF_CONE_ANGLE_DEGREES,
			ClientConfigBounds.clampCancelHalfConeAngleDegrees(Integer.MAX_VALUE));
	}

	@Test
	void visualWheelRadiiClampAtTheirEndpoints() {
		assertEquals(ClientConfigBounds.MIN_WHEEL_INNER_RADIUS, ClientConfigBounds.clampWheelInnerRadius(Integer.MIN_VALUE));
		assertEquals(ClientConfigBounds.MAX_WHEEL_INNER_RADIUS, ClientConfigBounds.clampWheelInnerRadius(Integer.MAX_VALUE));
		assertEquals(ClientConfigBounds.MIN_WHEEL_OUTER_RADIUS, ClientConfigBounds.clampWheelOuterRadius(Integer.MIN_VALUE));
		assertEquals(ClientConfigBounds.MAX_WHEEL_OUTER_RADIUS, ClientConfigBounds.clampWheelOuterRadius(Integer.MAX_VALUE));
	}

	@Test
	void crossFieldRadiusClampUsesOuterThenInnerOrder() {
		var minimum = ClientConfigBounds.clampWheelRadii(Integer.MIN_VALUE, Integer.MIN_VALUE);
		assertEquals(ClientConfigBounds.MIN_WHEEL_INNER_RADIUS, minimum.innerRadius());
		assertEquals(ClientConfigBounds.MIN_WHEEL_OUTER_RADIUS, minimum.outerRadius());

		var constrained = ClientConfigBounds.clampWheelRadii(Integer.MAX_VALUE, Integer.MIN_VALUE);
		assertEquals(ClientConfigBounds.MIN_WHEEL_OUTER_RADIUS, constrained.outerRadius());
		assertEquals(
			ClientConfigBounds.MIN_WHEEL_OUTER_RADIUS - ClientConfigBounds.MIN_WHEEL_ANNULUS_THICKNESS,
			constrained.innerRadius());

		var maximum = ClientConfigBounds.clampWheelRadii(Integer.MAX_VALUE, Integer.MAX_VALUE);
		assertEquals(ClientConfigBounds.MAX_WHEEL_INNER_RADIUS, maximum.innerRadius());
		assertEquals(ClientConfigBounds.MAX_WHEEL_OUTER_RADIUS, maximum.outerRadius());
		assertTrue(maximum.outerRadius() - maximum.innerRadius() >= ClientConfigBounds.MIN_WHEEL_ANNULUS_THICKNESS);

		var wide = ClientConfigBounds.clampWheelRadii(Integer.MIN_VALUE, Integer.MAX_VALUE);
		assertEquals(ClientConfigBounds.MIN_WHEEL_INNER_RADIUS, wide.innerRadius());
		assertEquals(ClientConfigBounds.MAX_WHEEL_OUTER_RADIUS, wide.outerRadius());
	}

	@Test
	void opacityAndFontSizeClampDirectValues() {
		assertEquals(ClientConfigBounds.MIN_WHEEL_OPACITY, ClientConfigBounds.clampWheelOpacity(Integer.MIN_VALUE));
		assertEquals(50, ClientConfigBounds.clampWheelOpacity(50));
		assertEquals(127, ClientConfigBounds.clampWheelOpacity(127));
		assertEquals(ClientConfigBounds.MAX_WHEEL_OPACITY, ClientConfigBounds.clampWheelOpacity(Integer.MAX_VALUE));
		assertEquals(ClientConfigBounds.MIN_WHEEL_TARGET_OPACITY,
			ClientConfigBounds.clampWheelTargetOpacity(Integer.MIN_VALUE));
		assertEquals(50, ClientConfigBounds.clampWheelTargetOpacity(50));
		assertEquals(149, ClientConfigBounds.clampWheelTargetOpacity(149));
		assertEquals(ClientConfigBounds.MAX_WHEEL_TARGET_OPACITY,
			ClientConfigBounds.clampWheelTargetOpacity(Integer.MAX_VALUE));
		assertEquals(ClientConfigBounds.MIN_WHEEL_FONT_SIZE, ClientConfigBounds.clampWheelFontSize(Integer.MIN_VALUE));
		assertEquals(100, ClientConfigBounds.clampWheelFontSize(100));
		assertEquals(400, ClientConfigBounds.clampWheelFontSize(400), "the 400% ceiling is a legal value");
		assertEquals(400, ClientConfigBounds.clampWheelFontSize(1000), "the former 1000% value clamps to the ceiling");
		assertEquals(ClientConfigBounds.MAX_WHEEL_FONT_SIZE, ClientConfigBounds.clampWheelFontSize(Integer.MAX_VALUE));
		assertEquals(ClientConfigBounds.MIN_WHEEL_TARGET_FONT_SIZE, ClientConfigBounds.clampWheelTargetFontSize(Integer.MIN_VALUE));
		assertEquals(400, ClientConfigBounds.clampWheelTargetFontSize(1000),
			"the target setting shares the persisted-percent ceiling but not the option label's actual scale");
		assertEquals(ClientConfigBounds.MAX_WHEEL_TARGET_FONT_SIZE, ClientConfigBounds.clampWheelTargetFontSize(Integer.MAX_VALUE));
	}

	@Test
	void fontSettersClampTheSharedBoundsAndRetainLegalOffStopValues() {
		ClientConfig config = new ClientConfig();
		config.setWheelFontSize(397);
		assertEquals(397, config.getWheelFontSize(), "a legal off-stop value must not be snapped by the setter");
		config.setWheelFontSize(1000);
		assertEquals(400, config.getWheelFontSize(), "the removed 1000% ceiling must clamp to the new ceiling");
		config.setWheelFontSize(0);
		assertEquals(10, config.getWheelFontSize(), "the 10% minimum must remain the floor");

		config.setWheelTargetFontSize(397);
		assertEquals(397, config.getWheelTargetFontSize(), "the target setter must also retain a legal off-stop value");
		config.setWheelTargetFontSize(1000);
		assertEquals(400, config.getWheelTargetFontSize(), "the target setter must use the shared 400% ceiling");
		config.setWheelTargetFontSize(0);
		assertEquals(10, config.getWheelTargetFontSize(), "the target minimum must remain 10%");
	}

	@Test
	void doubleClickDangerClampsUseTheirOwnBounds() {
		assertEquals(ClientConfigBounds.MIN_DOUBLE_CLICK_DANGER_WINDOW_MS,
			ClientConfigBounds.clampDoubleClickDangerWindowMs(Integer.MIN_VALUE));
		assertEquals(ClientConfigBounds.MAX_DOUBLE_CLICK_DANGER_WINDOW_MS,
			ClientConfigBounds.clampDoubleClickDangerWindowMs(Integer.MAX_VALUE));
		assertEquals(0.0, ClientConfigBounds.clampDoubleClickDangerAngleDegrees(-1.0),
			"zero is the explicit disabled value and not a clamped negative angle");
		assertEquals(ClientConfigBounds.DEFAULT_DOUBLE_CLICK_DANGER_ANGLE_DEGREES,
			ClientConfigBounds.clampDoubleClickDangerAngleDegrees(Double.NaN),
			"NaN recovers to the owning default rather than a clamp endpoint");
		assertEquals(12.5, ClientConfigBounds.clampDoubleClickDangerAngleDegrees(12.5));
		assertEquals(ClientConfigBounds.MAX_DOUBLE_CLICK_DANGER_ANGLE_DEGREES,
			ClientConfigBounds.clampDoubleClickDangerAngleDegrees(Double.POSITIVE_INFINITY));
	}

	@Test
	void directionIndicatorRadiusClampsAtItsOwnEndpoints() {
		assertEquals(ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS,
			ClientConfigBounds.clampDirectionIndicatorRadius(Integer.MIN_VALUE));
		assertEquals(ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS + 1,
			ClientConfigBounds.clampDirectionIndicatorRadius(ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS + 1));
		assertEquals(ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS,
			ClientConfigBounds.clampDirectionIndicatorRadius(Integer.MAX_VALUE));
	}

	@Test
	void safeZoneClampUsesTheSharedInsetRange() {
		assertEquals(ClientConfigBounds.MIN_SAFE_ZONE, ClientConfigBounds.clampSafeZone(Integer.MIN_VALUE));
		assertEquals(ClientConfigBounds.MIN_SAFE_ZONE + 1,
			ClientConfigBounds.clampSafeZone(ClientConfigBounds.MIN_SAFE_ZONE + 1));
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, ClientConfigBounds.clampSafeZone(Integer.MAX_VALUE));
	}

	@Test
	void markerDisplayDurationKeepsFollowServerSentinelAndClampsCustomValues() {
		assertEquals(0, ClientConfigBounds.clampMarkerDisplayDuration(Integer.MIN_VALUE));
		assertEquals(0, ClientConfigBounds.clampMarkerDisplayDuration(0));
		assertEquals(ClientConfigBounds.MIN_MARKER_DISPLAY_DURATION,
			ClientConfigBounds.clampMarkerDisplayDuration(ClientConfigBounds.MIN_MARKER_DISPLAY_DURATION));
		assertEquals(ClientConfigBounds.MAX_MARKER_DISPLAY_DURATION,
			ClientConfigBounds.clampMarkerDisplayDuration(ClientConfigBounds.MAX_MARKER_DISPLAY_DURATION + 1));
		assertEquals(ClientConfigBounds.MAX_MARKER_DISPLAY_DURATION,
			ClientConfigBounds.clampMarkerDisplayDuration(Integer.MAX_VALUE));
	}
}
