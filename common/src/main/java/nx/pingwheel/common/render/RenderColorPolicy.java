package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNullByDefault;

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
 *   <li>target names keep opaque white unless name coloring applies to a
 *       marker without extra content; explicit name colors are either
 *       preserved as a whole line or uniformly replaced according to policy;</li>
 *   <li>content text keeps ordinary opaque white unless content coloring is
 *       enabled, and explicit grey status always takes priority.</li>
 * </ul>
 *
 * <p>Pure functions: safe to unit-test without a running game.
 */
@NotNullByDefault
public final class RenderColorPolicy {
	private RenderColorPolicy() {}

	/** Opaque white used for the distance text. */
	public static final int DISTANCE_TEXT_COLOR = 0xFFFFFFFF;

	/** Opaque white used for untinted target names and ordinary content text. */
	public static final int TARGET_TEXT_COLOR = 0xFFFFFFFF;

	private static final LabelColor ORIGINAL_TEXT = new LabelColor(TARGET_TEXT_COLOR, Mode.ORIGINAL);
	private static final LabelColor GREY_TEXT = new LabelColor(0xFF7A7A7A, Mode.OVERRIDE);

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

	/** Base color for unstyled characters when the target name keeps its own colors. */
	public static int targetTextColor() {
		return TARGET_TEXT_COLOR;
	}

	static LabelColor originalText(int argb) {
		return argb == TARGET_TEXT_COLOR ? ORIGINAL_TEXT : new LabelColor(argb, Mode.ORIGINAL);
	}

	static LabelColor targetText(int markerArgb, boolean hasContent, boolean enabled,
		boolean preserveColoredNames) {
		if (!enabled || hasContent) return ORIGINAL_TEXT;
		return new LabelColor(markerArgb, preserveColoredNames ? Mode.PRESERVE_COLORED : Mode.OVERRIDE);
	}

	static LabelColor contentText(int markerArgb, boolean enabled, boolean grey) {
		if (grey) return GREY_TEXT;
		return enabled ? new LabelColor(markerArgb, Mode.OVERRIDE) : ORIGINAL_TEXT;
	}

	@NotNullByDefault
	record LabelColor(int argb, Mode mode) {}

	@NotNullByDefault
	enum Mode { ORIGINAL, PRESERVE_COLORED, OVERRIDE }
}
