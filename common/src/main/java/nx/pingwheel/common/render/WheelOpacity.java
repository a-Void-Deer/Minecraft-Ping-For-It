package nx.pingwheel.common.render;

import nx.pingwheel.common.config.ClientConfigBounds;

/**
 * Pure alpha handling for the wheel overlay.
 *
 * <p>Wheel opacity changes alpha without changing RGB or selection semantics.
 * A boost can exceed the output range until the final byte is packed. The
 * persisted preference has a higher floor than these render inputs so an
 * internal zero can still suppress an underlay or text-bearing frame.
 */
public final class WheelOpacity {

	private static final int MIN_RENDER_OPACITY = 0;
	private static final int MIN_FONT_ALPHA = 4;

	private WheelOpacity() {}

	public static int clampPercent(int percent) {
		return Math.clamp(percent, MIN_RENDER_OPACITY, ClientConfigBounds.MAX_WHEEL_OPACITY);
	}

	/**
	 * Returns whether visual work should be performed for the configured
	 * opacity. A zero alpha can still be promoted to opaque by Minecraft's font
	 * renderer, so the wheel must skip rendering entirely at zero.
	 */
	public static boolean shouldRender(int opacityPercent) {
		return clampPercent(opacityPercent) > 0;
	}

	/**
	 * Returns {@code argb} with its alpha multiplied by {@code opacityPercent}.
	 * Alpha multiplication is rounded to the nearest integer and clamped to the
	 * ARGB channel range.
	 */
	public static int apply(int argb, int opacityPercent) {
		int alpha = alphaChannel((argb >>> 24) * clampPercent(opacityPercent) / 100.0);
		return (argb & 0x00FFFFFF) | (alpha << 24);
	}

	/** The unrounded alpha of a coverage-authored fill (not an ARGB-authored alpha). */
	static double coverageAlpha(double coverage, double opacityPercent) {
		return 255.0 * Math.clamp(coverage, 0.0, 1.0)
			* Math.clamp(opacityPercent, MIN_RENDER_OPACITY, ClientConfigBounds.MAX_WHEEL_OPACITY) / 100.0;
	}

	/** Quantizes and saturates only the fully composed output alpha. */
	static int alphaChannel(double alpha) {
		return (int) Math.round(Math.clamp(alpha, 0.0, 255.0));
	}

	/**
	 * Applies wheel opacity to a font color while preserving Minecraft's
	 * distinction between transparent text and the minimum visible alpha.
	 */
	public static int applyText(int argb, int opacityPercent) {
		int color = apply(argb, opacityPercent);
		int alpha = (color >>> 24) & 0xFF;

		if (alpha > 0 && alpha < MIN_FONT_ALPHA) {
			return (color & 0x00FFFFFF) | (MIN_FONT_ALPHA << 24);
		}

		return color;
	}
}
