package nx.pingwheel.common.render;

/**
 * Pure rendering color policy shared by the marker HUD renderers.
 *
 * <p>Decides which color feeds each part of the ping overlay without touching
 * {@link com.mojang.blaze3d.systems.RenderSystem}:
 * <ul>
 *   <li>marker point, custom texture, and direction icon colors pass the
 *       {@link nx.pingwheel.common.client.marker.MarkerView#getPingColor()}
 *       value through unchanged;</li>
 *   <li>only the optional item backplate takes a darkened, translucent
 *       marker color; the native item receives no tint;</li>
 *   <li>the distance text is always opaque white, independent of
 *       {@code TeamColorMode} and the owner's team color;</li>
 *   <li>the target name text is always opaque white: the authoritative target
 *       name never inherits a ping-type or team color.</li>
 * </ul>
 *
 * <p>Pure functions: safe to unit-test without a running game.
 */
public final class RenderColorPolicy {
	private RenderColorPolicy() {}

	/** Opaque white used for the distance text. */
	public static final int DISTANCE_TEXT_COLOR = 0xFFFFFFFF;

	/** Opaque white used for the target name text. */
	public static final int TARGET_TEXT_COLOR = 0xFFFFFFFF;

	/**
	 * The color for the marker point, custom texture, and direction icon:
	 * the ping color passed through unchanged.
	 */
	public static int markerColor(int pingColor) {
		return pingColor;
	}

	/** Complements only the marker's RGB channels, leaving its alpha intact. */
	public static int inverseMarkerColor(int pingColor) {
		return pingColor ^ 0x00FFFFFF;
	}

	/** Halve each RGB channel independently and retain 60% of the incoming alpha. */
	public static int itemBackplateColor(int markerArgb) {
		final int alpha = Math.round((markerArgb >>> 24) * 0.6f);
		return alpha == 0 ? 0 : (alpha << 24) | ((markerArgb >>> 1) & 0x007F7F7F);
	}

	/**
	 * The color for the distance text: always opaque white, never the team
	 * color.
	 */
	public static int distanceTextColor() {
		return DISTANCE_TEXT_COLOR;
	}

	/**
	 * The color for the target name text: always opaque white, never a
	 * ping-type or team color.
	 */
	public static int targetTextColor() {
		return TARGET_TEXT_COLOR;
	}
}
