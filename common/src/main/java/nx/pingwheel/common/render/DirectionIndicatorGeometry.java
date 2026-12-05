package nx.pingwheel.common.render;

import net.minecraft.world.phys.Vec2;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.math.MathUtils;
import nx.pingwheel.common.math.ScreenPos;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/**
 * Headless gating and placement geometry for the off-screen direction indicator.
 *
 * <p>The screen-edge mode preserves the established bearing rules. A point
 * with a negative camera depth was perspective-divided by a negative {@code w},
 * so its projected screen position is mirrored about the camera's projection
 * center; the bearing reverses that mirror. A point exactly on the camera plane
 * ({@code w == 0}) is not divided and therefore is not mirrored, even though it
 * still counts as behind the camera for indicator eligibility. Forward targets
 * keep the established safe-zone-center bearing.
 *
 * <p>The crosshair mode anchors the arrow on the projection center at a fixed
 * GUI radius. Safe-area insets do not affect it.
 *
 * <p>A {@link Viewport} is built for one rendered frame, so a GUI resize is
 * reflected by the next frame instead of a cached screen size.
 */
@NotNullByDefault
final class DirectionIndicatorGeometry {
	static final float ARROW_ICON_SCALE = 0.25f;
	private static final double ICON_INSET = 12.0;
	/** Each screen-edge inset may consume at most this fraction of its axis. */
	private static final float MAX_EDGE_INSET_FRACTION = 0.4f;

	private DirectionIndicatorGeometry() {}

	/**
	 * Builds one frame's viewport. Left and right insets are capped by the GUI
	 * width while top and bottom insets are capped by the GUI height.
	 */
	static Viewport viewport(
		float guiWidth,
		float guiHeight,
		float leftInset,
		float rightInset,
		float topInset,
		float bottomInset) {
		final var maxHorizontalInset = guiWidth * MAX_EDGE_INSET_FRACTION;
		final var maxVerticalInset = guiHeight * MAX_EDGE_INSET_FRACTION;

		return new Viewport(
			new Vec2(guiWidth, guiHeight),
			new Vec2(Math.min(leftInset, maxHorizontalInset), Math.min(topInset, maxVerticalInset)),
			new Vec2(
				guiWidth - Math.min(rightInset, maxHorizontalInset),
				guiHeight - Math.min(bottomInset, maxVerticalInset)));
	}

	/**
	 * Resolves the indicator placement for the current frame, or {@code null}
	 * when the mode is off or the projected point is still inside the complete
	 * GUI viewport.
	 */
	static @Nullable Placement placeIfRequired(
		DirectionIndicatorPosition position,
		ScreenPos screenPos,
		Viewport viewport,
		float radius) {
		if (position == DirectionIndicatorPosition.OFF
			|| !isOutsideViewport(screenPos, viewport.screenSize())) {
			return null;
		}

		return position == DirectionIndicatorPosition.CROSSHAIR
			? placeAtCrosshair(screenPos, viewport.screenSize(), radius)
			: placeAtViewportEdge(screenPos, viewport);
	}

	/** Signed GUI-pixel offset for an eligible indicator, from its arrow tip along the bearing. */
	static float iconOffset(
		DirectionIndicatorPosition position,
		float radius,
		float bearing,
		float iconScale,
		float pingSize,
		DrawContext.PingIcon icon) {
		if (!Float.isFinite(iconScale)) {
			// Only the arrow can be drawn when the marker is at the camera position.
			return Float.NaN;
		}

		final var preferredOffset = -ICON_INSET * iconScale;
		if (position != DirectionIndicatorPosition.CROSSHAIR) {
			return (float)preferredOffset;
		}

		final var halfWidth = icon.projectedHalfWidth(bearing) * iconScale;
		final var arrowLength = DrawContext.ARROW_ICON_SIZE * ARROW_ICON_SCALE * pingSize;
		// Keep the whole icon between the crosshair and the back of the arrow if it fits.
		final var minOffset = halfWidth - radius;
		final var maxOffset = -arrowLength - halfWidth;
		if (minOffset <= maxOffset) {
			return (float)Math.clamp(preferredOffset, minOffset, maxOffset);
		}
		// A float bearing can round the projected width of a tangent fit up by a
		// few millionths of a pixel. Use the midpoint rather than clamp inverted bounds.
		if (minOffset - maxOffset <= 2.0 * Math.ulp(radius)) {
			return (float)((minOffset + maxOffset) * 0.5);
		}
		return (float)halfWidth;
	}

	static boolean isOutsideViewport(ScreenPos screenPos, Vec2 screenSize) {
		return screenPos.isBehindCamera() || !screenPos.isInBounds(Vec2.ZERO, screenSize);
	}

	private static Placement placeAtCrosshair(ScreenPos screenPos, Vec2 screenSize, float radius) {
		final var center = screenCenter(screenSize);
		final var angle = angleFrom(center, screenPos);
		final var anchor = new Vec2(
			center.x + (float)(Math.cos(angle) * radius),
			center.y + (float)(Math.sin(angle) * radius));

		return new Placement(angle, anchor);
	}

	private static Placement placeAtViewportEdge(ScreenPos screenPos, Viewport viewport) {
		final var screenCenter = screenCenter(viewport.screenSize());
		final var safeCenter = new Vec2(
			(viewport.safeZoneTopLeft().x + viewport.safeZoneBottomRight().x) * 0.5f,
			(viewport.safeZoneTopLeft().y + viewport.safeZoneBottomRight().y) * 0.5f);
		final var angle = screenPos.isBehindCamera()
			// depth <= 0 includes the un-divided w == 0 boundary. Only a
			// negative depth was mirrored, which angleFrom reverses.
			? angleFrom(screenCenter, screenPos)
			: angleFrom(safeCenter, screenPos);
		final var edgePosition = MathUtils.calculateAngleRectIntersection(
			angle,
			viewport.safeZoneTopLeft(),
			viewport.safeZoneBottomRight());

		return new Placement(angle, edgePosition);
	}

	private static Vec2 screenCenter(Vec2 screenSize) {
		return new Vec2(screenSize.x * 0.5f, screenSize.y * 0.5f);
	}

	/** Direction from {@code from} toward the target, reversing only a negative-depth projection mirror. */
	private static float angleFrom(Vec2 from, ScreenPos screenPos) {
		final var direction = isPerspectiveMirrored(screenPos)
			? new Vec2(from.x - screenPos.x, from.y - screenPos.y)
			: new Vec2(screenPos.x - from.x, screenPos.y - from.y);

		return (float)Math.atan2(direction.y, direction.x);
	}

	/**
	 * Only a negative camera depth was divided by a negative {@code w}, which
	 * mirrors the projected screen position. {@code worldToScreen} deliberately
	 * skips the divide at {@code w == 0}, so that sample is not mirrored even
	 * though it is classified as behind.
	 */
	private static boolean isPerspectiveMirrored(ScreenPos screenPos) {
		return screenPos.depth < 0f;
	}

	@NotNullByDefault
	record Viewport(Vec2 screenSize, Vec2 safeZoneTopLeft, Vec2 safeZoneBottomRight) {}

	@NotNullByDefault
	record Placement(float angle, Vec2 anchor) {}
}
