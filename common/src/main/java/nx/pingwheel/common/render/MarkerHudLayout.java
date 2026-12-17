package nx.pingwheel.common.render;

import net.minecraft.client.gui.Font;
import nx.pingwheel.common.config.ClientConfig;
import org.jetbrains.annotations.NotNullByDefault;

import static nx.pingwheel.common.render.DrawContext.PingIcon;

/** Per-pass sizes and text origins relative to the icon slot, before distance attenuation. */
@NotNullByDefault
final class MarkerHudLayout {
	static final int PRESENTATION_ROWS = 3;
	private static final float DIAMOND_PROJECTION = (float)PingIcon.DEFAULT.projectedHalfWidth(0f, 1f);

	final Font font;
	final float iconScale, distanceTextScale, targetTextScale, extraTextScale, authorLabelScale;
	final float distanceY, targetY, authorY;
	private final float firstExtraY, extraStep;
	private final boolean drawItemIcon, drawItemBackplate;

	MarkerHudLayout(ClientConfig config, Font font) {
		this.font = font;
		drawItemIcon = config.isItemIconVisible();
		drawItemBackplate = config.isItemIconBackplateVisible();
		iconScale = config.getPingIconScale().floatValue();
		distanceTextScale = config.getPingDistanceTextScale().floatValue();
		targetTextScale = config.getPingTargetTextScale().floatValue();
		extraTextScale = config.getPingExtraTextScale().floatValue();
		authorLabelScale = config.getPingAuthorLabelScale().floatValue();

		// The portrait fits inside the native line and its top backing. Charge the
		// padding to the row it belongs to, not to its differently scaled neighbour.
		float height = font.lineHeight;
		float padding = Math.max(DrawContext.LABEL_TOP_PADDING, height * 0.25f);
		distanceY = -height * distanceTextScale;
		targetY = distanceY - padding * distanceTextScale - height * targetTextScale;
		firstExtraY = targetY - padding * targetTextScale - height * extraTextScale;
		extraStep = (height + padding) * extraTextScale;
		authorY = padding * authorLabelScale;
	}

	float extraY(int row) {
		return firstExtraY - row * extraStep;
	}

	PingIcon icon(boolean hasItemIcon) {
		return DrawContext.selectPingIcon(hasItemIcon && drawItemIcon, drawItemBackplate);
	}

	float iconHalfHeight(PingIcon icon, float distanceFactor, double framebufferScale, float adjacentTextScale) {
		float half = icon.paintedHalfSide(iconScale * distanceFactor, framebufferScale);
		if (icon == PingIcon.DEFAULT) half *= DIAMOND_PROJECTION;
		// Scale the actual footprint with the icon, but keep the spare space in
		// the original slot proportional to the smaller of the two neighbours.
		float spare = Math.max(0f, PingIcon.ITEM_WITH_BACKPLATE.bodyHalfSide() - half);
		return half * iconScale + spare * Math.min(iconScale, adjacentTextScale);
	}
}
