package nx.pingwheel.common.config;

import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;

/**
 * Pure bounds and clamps for client-side interaction settings.
 *
 * <p>The class deliberately has no Minecraft, loader, or file-system
 * dependency. {@link ClientConfig#validate()} delegates here so values read
 * from JSON and values changed directly have the same safe boundaries.
 */
public final class ClientConfigBounds {

	public static final int DEFAULT_WHEEL_HOLD_MILLIS = ConfigDefaults.Client.WHEEL_HOLD_MILLIS;
	public static final int MIN_WHEEL_HOLD_MILLIS = 20;
	public static final int MAX_WHEEL_HOLD_MILLIS = 2000;
	public static final int WHEEL_HOLD_MILLIS_STEP = 10;

	public static final int DEFAULT_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS = ConfigDefaults.Client.LONG_PRESS_COMPATIBILITY_SLICE_MILLIS;
	public static final int MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS = 10;
	public static final int MAX_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS = 500;
	public static final int LONG_PRESS_COMPATIBILITY_SLICE_MILLIS_STEP = 5;

	public static final int DEFAULT_CANCEL_HALF_CONE_ANGLE_DEGREES = ConfigDefaults.Client.CANCEL_HALF_CONE_ANGLE_DEGREES;
	public static final int MIN_CANCEL_HALF_CONE_ANGLE_DEGREES = 1;
	public static final int MAX_CANCEL_HALF_CONE_ANGLE_DEGREES = 90;
	public static final int CANCEL_HALF_CONE_ANGLE_DEGREES_STEP = 1;

	/**
	 * Adjacent-press window and danger angle derived from active mouse input.
	 * They are independent from the own-marker cancel half-cone.
	 */
	public static final int DEFAULT_DOUBLE_CLICK_DANGER_WINDOW_MS = ConfigDefaults.Client.DOUBLE_CLICK_DANGER_WINDOW_MS;
	public static final int MIN_DOUBLE_CLICK_DANGER_WINDOW_MS = 25;
	public static final int MAX_DOUBLE_CLICK_DANGER_WINDOW_MS = 300;
	public static final int DOUBLE_CLICK_DANGER_WINDOW_MS_STEP = 5;

	public static final double DEFAULT_DOUBLE_CLICK_DANGER_ANGLE_DEGREES = ConfigDefaults.Client.DOUBLE_CLICK_DANGER_ANGLE_DEGREES;
	public static final double MIN_DOUBLE_CLICK_DANGER_ANGLE_DEGREES = 0.0;
	public static final double MAX_DOUBLE_CLICK_DANGER_ANGLE_DEGREES = 20.0;
	public static final double DOUBLE_CLICK_DANGER_ANGLE_DEGREES_STEP = 0.5;

	public static final int DEFAULT_WHEEL_INNER_RADIUS = 8;
	public static final int MIN_WHEEL_INNER_RADIUS = 6;
	public static final int MAX_WHEEL_INNER_RADIUS = 120;
	public static final int WHEEL_INNER_RADIUS_STEP = 1;

	public static final int DEFAULT_WHEEL_OUTER_RADIUS = 54;
	public static final int MIN_WHEEL_OUTER_RADIUS = 20;
	public static final int MAX_WHEEL_OUTER_RADIUS = 300;
	public static final int WHEEL_OUTER_RADIUS_STEP = 1;
	public static final int MIN_WHEEL_ANNULUS_THICKNESS = 8;

	public static final int DEFAULT_WHEEL_OPACITY = ConfigDefaults.Client.WHEEL_OPACITY;
	/** Preference floor only; render-side opacity inputs still accept zero. */
	public static final int MIN_WHEEL_OPACITY = 20;
	public static final int MAX_WHEEL_OPACITY = 150;
	public static final int WHEEL_OPACITY_STEP = 5;
	public static final int DEFAULT_WHEEL_TARGET_OPACITY = ConfigDefaults.Client.WHEEL_TARGET_OPACITY;
	/** Preference floor only; render-side opacity inputs still accept zero. */
	public static final int MIN_WHEEL_TARGET_OPACITY = 20;
	public static final int MAX_WHEEL_TARGET_OPACITY = 150;
	public static final int WHEEL_TARGET_OPACITY_STEP = 5;

	public static final int DEFAULT_WHEEL_FONT_SIZE = ConfigDefaults.Client.WHEEL_FONT_SIZE;
	public static final int MIN_WHEEL_FONT_SIZE = 10;
	/** Shared persisted-percent ceiling; option and target labels use different actual text scales. */
	public static final int MAX_WHEEL_FONT_SIZE = 400;
	public static final int WHEEL_FONT_SIZE_STEP = 10;

	/** Shares the persisted-percent font bounds; the target's actual text scale differs. */
	public static final int DEFAULT_WHEEL_TARGET_FONT_SIZE = ConfigDefaults.Client.WHEEL_TARGET_FONT_SIZE;
	public static final int MIN_WHEEL_TARGET_FONT_SIZE = MIN_WHEEL_FONT_SIZE;
	public static final int MAX_WHEEL_TARGET_FONT_SIZE = MAX_WHEEL_FONT_SIZE;
	public static final int WHEEL_TARGET_FONT_SIZE_STEP = WHEEL_FONT_SIZE_STEP;

	public static final int DEFAULT_CONFIGURATION_NOTICE_SIZE = ConfigDefaults.Client.CONFIGURATION_NOTICE_SIZE;
	public static final int MIN_CONFIGURATION_NOTICE_SIZE = 0;
	public static final int MAX_CONFIGURATION_NOTICE_SIZE = 1000;
	public static final int CONFIGURATION_NOTICE_SIZE_STEP = 10;

	/** Target info rows per marker; zero hides the rows. */
	public static final int DEFAULT_MAX_TARGET_INFO_LINES = ConfigDefaults.Client.MAX_TARGET_INFO_LINES;
	public static final int MIN_TARGET_INFO_LINES = 0;
	public static final int MAX_TARGET_INFO_LINES = 10;
	public static final int TARGET_INFO_LINES_STEP = 1;

	/** Shared exact marker-presentation multiplier bounds; persistence is never quantized to stops. */
	public static final BigDecimal MIN_MARKER_SCALE = MarkerScale.valueAt(0);
	public static final BigDecimal MAX_MARKER_SCALE = MarkerScale.valueAt(MarkerScale.LAST_INDEX);

	/** Zero is the explicit persisted value for using the server duration. */
	public static final int FOLLOW_SERVER_MARKER_DISPLAY_DURATION = 0;
	public static final int DEFAULT_MARKER_DISPLAY_DURATION = ConfigDefaults.Client.MARKER_DISPLAY_DURATION;
	public static final int MIN_MARKER_DISPLAY_DURATION = ServerConfigBounds.MIN_PING_DURATION;
	public static final int MAX_MARKER_DISPLAY_DURATION = ServerConfigBounds.MAX_PING_DURATION;
	public static final int MARKER_DISPLAY_DURATION_STEP = 1;

	/** Direction-indicator radius range in GUI-scaled pixels. */
	public static final int MIN_DIRECTION_INDICATOR_RADIUS = 20;
	public static final int MAX_DIRECTION_INDICATOR_RADIUS = 500;

	/** Shared direction-indicator safe-area inset range in GUI-scaled pixels. */
	public static final int MIN_SAFE_ZONE = 5;
	public static final int MAX_SAFE_ZONE = 100;

	private ClientConfigBounds() {}

	public record WheelRadii(int innerRadius, int outerRadius) {}

	public static int clampWheelHoldMillis(int value) {
		return Math.clamp(value, MIN_WHEEL_HOLD_MILLIS, MAX_WHEEL_HOLD_MILLIS);
	}

	/**
	 * Calculates the maximum compatibility gap for a validated wheel-hold
	 * duration.  The floor is intentional: a slice never becomes a value that
	 * is not representable by the five-millisecond UI step.
	 */
	public static int effectiveLongPressCompatibilitySliceMaxMillis(int wheelHoldMillis) {
		int effectiveHoldMillis = clampWheelHoldMillis(wheelHoldMillis);
		int halfHoldMillis = Math.floorDiv(effectiveHoldMillis, 2);
		int steppedMaximum = Math.floorDiv(
			halfHoldMillis,
			LONG_PRESS_COMPATIBILITY_SLICE_MILLIS_STEP)
			* LONG_PRESS_COMPATIBILITY_SLICE_MILLIS_STEP;

		// Keep the range valid even if the wheel-hold lower bound changes in a
		// future version.  The current bounds produce a maximum of at least 50.
		return Math.clamp(
			Math.max(MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS, steppedMaximum),
			MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS,
			MAX_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS);
	}

	public static int clampLongPressCompatibilitySliceMillis(int value, int wheelHoldMillis) {
		return Math.clamp(
			value,
			MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS,
			effectiveLongPressCompatibilitySliceMaxMillis(wheelHoldMillis));
	}

	public static int clampCancelHalfConeAngleDegrees(int value) {
		return Math.clamp(
			value,
			MIN_CANCEL_HALF_CONE_ANGLE_DEGREES,
			MAX_CANCEL_HALF_CONE_ANGLE_DEGREES);
	}

	public static int clampDoubleClickDangerWindowMs(int value) {
		return Math.clamp(value, MIN_DOUBLE_CLICK_DANGER_WINDOW_MS, MAX_DOUBLE_CLICK_DANGER_WINDOW_MS);
	}

	/** Zero is the explicit disabled value; NaN recovers to the default like other clamps. */
	public static double clampDoubleClickDangerAngleDegrees(double value) {
		if (Double.isNaN(value)) return ConfigDefaults.Client.DOUBLE_CLICK_DANGER_ANGLE_DEGREES;
		return Math.clamp(
			value,
			MIN_DOUBLE_CLICK_DANGER_ANGLE_DEGREES,
			MAX_DOUBLE_CLICK_DANGER_ANGLE_DEGREES);
	}

	public static int clampWheelInnerRadius(int value) {
		return Math.clamp(value, MIN_WHEEL_INNER_RADIUS, MAX_WHEEL_INNER_RADIUS);
	}

	public static int clampWheelOuterRadius(int value) {
		return Math.clamp(value, MIN_WHEEL_OUTER_RADIUS, MAX_WHEEL_OUTER_RADIUS);
	}

	/**
	 * Clamps both wheel radii while preserving the minimum visible annulus.
	 * The outer radius is normalized first, then the inner radius is limited to
	 * the space left inside it. This makes invalid loaded pairs converge to one
	 * deterministic result and gives setters the same reconciliation policy.
	 */
	public static WheelRadii clampWheelRadii(int innerRadius, int outerRadius) {
		int clampedOuterRadius = clampWheelOuterRadius(outerRadius);
		int maximumInnerRadius = Math.min(
			MAX_WHEEL_INNER_RADIUS,
			clampedOuterRadius - MIN_WHEEL_ANNULUS_THICKNESS);
		int clampedInnerRadius = Math.clamp(
			innerRadius,
			MIN_WHEEL_INNER_RADIUS,
			maximumInnerRadius);

		return new WheelRadii(clampedInnerRadius, clampedOuterRadius);
	}

	public static int clampWheelOpacity(int value) {
		return Math.clamp(value, MIN_WHEEL_OPACITY, MAX_WHEEL_OPACITY);
	}

	public static int clampWheelTargetOpacity(int value) {
		return Math.clamp(value, MIN_WHEEL_TARGET_OPACITY, MAX_WHEEL_TARGET_OPACITY);
	}

	public static int clampWheelFontSize(int value) {
		return Math.clamp(value, MIN_WHEEL_FONT_SIZE, MAX_WHEEL_FONT_SIZE);
	}

	public static int clampWheelTargetFontSize(int value) {
		return Math.clamp(value, MIN_WHEEL_TARGET_FONT_SIZE, MAX_WHEEL_TARGET_FONT_SIZE);
	}

	public static int clampConfigurationNoticeSize(int value) {
		return Math.clamp(value, MIN_CONFIGURATION_NOTICE_SIZE, MAX_CONFIGURATION_NOTICE_SIZE);
	}

	/** Missing or null values gain the owning field's default; interior values stay exact. */
	public static BigDecimal clampMarkerScale(@Nullable BigDecimal value, BigDecimal defaultValue) {
		if (value == null) return defaultValue;
		if (value.compareTo(MIN_MARKER_SCALE) < 0) return MIN_MARKER_SCALE;
		if (value.compareTo(MAX_MARKER_SCALE) > 0) return MAX_MARKER_SCALE;
		BigDecimal stripped = value.stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

	/**
	 * Clamps the local marker display duration, retaining zero as the explicit
	 * follow-server sentinel and constraining custom values to one minute.
	 */
	public static int clampMarkerDisplayDuration(int value) {
		return Math.clamp(
			value,
			FOLLOW_SERVER_MARKER_DISPLAY_DURATION,
			MAX_MARKER_DISPLAY_DURATION);
	}

	/** Clamps target info rows to the supported range, retaining zero as the hidden choice. */
	public static int clampMaxTargetInfoLines(int value) {
		return Math.clamp(value, MIN_TARGET_INFO_LINES, MAX_TARGET_INFO_LINES);
	}

	/**
	 * Clamps the direction-indicator radius without deriving it from the current
	 * window or GUI viewport size.
	 */
	public static int clampDirectionIndicatorRadius(int value) {
		return Math.clamp(value, MIN_DIRECTION_INDICATOR_RADIUS, MAX_DIRECTION_INDICATOR_RADIUS);
	}

	/** Clamps one safe-area inset without deriving it from the current window size. */
	public static int clampSafeZone(int value) {
		return Math.clamp(value, MIN_SAFE_ZONE, MAX_SAFE_ZONE);
	}

	/**
	 * A negative client capture distance cannot form a finite trace segment, so
	 * it restores the field's default. Zero and every non-negative value remain
	 * valid; this deliberately does not apply the server or settings-screen range.
	 */
	public static int clampPingDistance(int value) {
		return value < 0 ? ConfigDefaults.Client.PING_DISTANCE : value;
	}

	/** See {@link #clampPingDistance(int)}; the raycast cap has its own default. */
	public static int clampRaycastDistance(int value) {
		return value < 0 ? ConfigDefaults.Client.RAYCAST_DISTANCE : value;
	}
}
