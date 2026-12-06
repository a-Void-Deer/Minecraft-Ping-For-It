package nx.pingwheel.common.render;

import net.minecraft.world.phys.Vec2;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.math.MathUtils;
import nx.pingwheel.common.math.ScreenPos;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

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
 * <p>The crosshair mode uses a ray from the projection center and reduces the
 * requested GUI radius only as needed to fit the indicator in its own clip.
 *
 * <p>A {@link Viewport} is built for one rendered frame, so a GUI resize is
 * reflected by the next frame instead of a cached screen size.
 */
@NotNullByDefault
final class DirectionIndicatorGeometry {
	static final float ARROW_ICON_SCALE = 0.25f;
	private static final double ICON_INSET = 12.0;
	private static final int CROSSHAIR_INSET = 20;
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

	/** Uses the actual logical framebuffer extent, not the rounded-up projection viewport. */
	static CrosshairClip crosshairClip(double guiWidth, double guiHeight) {
		return new CrosshairClip(CROSSHAIR_INSET, CROSSHAIR_INSET,
			(int)Math.floor(guiWidth - CROSSHAIR_INSET), (int)Math.floor(guiHeight - CROSSHAIR_INSET));
	}

	/** Resolves the final arrow tip and signed icon offset, or {@code null} when not drawn. */
	static @Nullable Layout layoutIfRequired(
		DirectionIndicatorPosition position,
		ScreenPos screenPos,
		Viewport viewport,
		CrosshairClip clip,
		float radius,
		float iconScale,
		float pingSize,
		DrawContext.PingIcon icon) {
		if (position == DirectionIndicatorPosition.OFF || !isOutsideViewport(screenPos, viewport.screenSize())) {
			return null;
		}
		if (position == DirectionIndicatorPosition.SCREEN_EDGE) {
			return placeAtViewportEdge(screenPos, viewport, iconScale);
		}
		if (clip.isEmpty()) {
			return null;
		}

		final var ray = crosshairRay(screenPos, viewport.screenSize());
		final var length = arrowLength(pingSize);
		final var arrowRadii = ray.arrowRadii(clip, length, false);
		final var arrowOnly = arrowRadii.lastBetween(0, radius);
		// If clipping is unavoidable even for the arrow, keep its tip in the clip if possible.
		var resolvedRadius = arrowOnly >= 0f ? arrowOnly
			: Math.max(0f, ray.centersIn(clip, 0, 0, 0, 0).lastBetween(0, radius));
		if (!Float.isFinite(iconScale)) {
			return new Layout(ray.angle(), ray.anchor(resolvedRadius), Float.NaN);
		}

		final var halfWidth = icon.projectedHalfWidth(ray.angle()) * iconScale;
		final var inset = ICON_INSET * iconScale;
		// All current footprints are squares (the default is rotated). X and Y
		// therefore have the same extent, independent of the ray's bearing.
		final var unitExtent = icon.projectedHalfWidth(0f);
		var fitted = -1f;
		if (arrowOnly >= 0f) {
			final var extent = unitExtent * Math.abs(iconScale);
			final var iconCenters = ray.centersIn(clip, -extent, extent, -extent, extent);
			fitted = fitGroup(arrowRadii, iconCenters, arrowOnly, length, halfWidth, inset);
		}
		if (fitted < radius) {
			fitted = recoverRoundedFit(ray, clip, radius, fitted, arrowOnly, pingSize, length,
				icon, iconScale, unitExtent, halfWidth, inset);
		}
		if (fitted >= 0f) {
			resolvedRadius = fitted;
		}
		return new Layout(ray.angle(), ray.anchor(resolvedRadius),
			(float)crosshairIconOffset(resolvedRadius, halfWidth, length, inset));
	}

	private static float recoverRoundedFit(
		CrosshairRay ray, CrosshairClip clip, float requested, float fitted, float arrowOnly, float pingSize, float length,
		DrawContext.PingIcon icon, float iconScale, double unitExtent, double halfWidth, double inset) {
		// A single GUI coordinate can represent several different float radii.
		// Find candidate endpoints in screen-coordinate rounding cells, not by
		// nudging the analytical radius by a fixed number of radius ULPs.
		final var roundedArrow = ray.arrowRadii(clip, length, true);
		final var roundedLimit = roundedArrow.lastBetween(0, requested);
		var best = fitted;
		if (roundedLimit > best && ray.posedGroupFits(clip, roundedLimit, pingSize, iconScale,
			icon, unitExtent, halfWidth, inset)) {
			best = roundedLimit;
		} else if (roundedLimit > best) {
			final var extent = unitExtent * Math.abs(iconScale);
			final var roundedIcon = ray.roundedCentersIn(clip, -extent, extent, -extent, extent);
			final var candidate = fitGroup(roundedArrow, roundedIcon, roundedLimit, length, halfWidth, inset);
			if (candidate > best && candidate != roundedLimit && ray.posedGroupFits(clip, candidate, pingSize, iconScale,
				icon, unitExtent, halfWidth, inset)) {
				best = candidate;
			}
		}

		// The inside/outside jump is special: even when the rounded endpoint
		// fails a posed corner, the first inward radius may still fit. Keep the
		// exact legacy tangency boundary for that candidate, never a screen epsilon.
		final var inward = firstInwardRadius(firstInsideRadius(length, halfWidth), length, halfWidth);
		if (inward > best && inward <= requested && inward != roundedLimit
			&& ray.posedGroupFits(clip, inward, pingSize, iconScale, icon, unitExtent, halfWidth, inset)) {
			best = inward;
		}
		if (arrowOnly > best && arrowOnly != roundedLimit && arrowOnly != inward
			&& ray.posedGroupFits(clip, arrowOnly, pingSize, iconScale, icon, unitExtent, halfWidth, inset)) {
			best = arrowOnly;
		}
		return best;
	}

	/** Finds the largest radius in the union of the inside and outside placement ranges. */
	private static float fitGroup(
		Interval arrowRadii,
		Interval iconCenters,
		float arrowOnly,
		float length,
		double halfWidth,
		double inset) {
		if (iconCenters.isEmpty()) {
			return -1f;
		}
		if (iconCenters.contains(arrowOnly + crosshairIconOffset(arrowOnly, halfWidth, length, inset))) {
			return arrowOnly;
		}

		// With room inside the ring, the icon center on the ray is
		// max(halfWidth, radius - setback). This is the larger-radius branch.
		final var firstInside = firstInsideRadius(length, halfWidth);
		if (iconCenters.max() >= halfWidth) {
			final var setback = Math.max(inset, length + halfWidth);
			final var min = iconCenters.min() <= halfWidth ? 0.0 : iconCenters.min() + setback;
			final var inside = arrowRadii.lastBetween(Math.max(firstInside, min),
				Math.min(arrowOnly, iconCenters.max() + setback));
			if (inside >= 0f) {
				return inside;
			}
		}

		// The legacy tangency rule may still place an icon inside at up to two
		// representable radii below the cutoff. Test those before the outer branch.
		final var firstInward = firstInwardRadius(firstInside, length, halfWidth);
		for (var tangent = Math.nextDown(firstInside); tangent >= firstInward; tangent = Math.nextDown(tangent)) {
			if (tangent <= arrowOnly && arrowRadii.contains(tangent)
				&& iconCenters.contains(tangent + crosshairIconOffset(tangent, halfWidth, length, inset))) {
				return tangent;
			}
		}

		// With no room inside, the center is radius + halfWidth. The interval
		// may be disjoint from the inside solution, so do not search across the jump.
		return arrowRadii.lastBetween(Math.max(0, iconCenters.min() - halfWidth),
			Math.min(Math.min(arrowOnly, Math.nextDown(firstInward)), iconCenters.max() - halfWidth));
	}

	private static float firstInsideRadius(float length, double halfWidth) {
		final var cutoff = length + 2.0 * halfWidth;
		final var rounded = (float)cutoff;
		return rounded < cutoff ? Math.nextUp(rounded) : rounded;
	}

	private static float firstInwardRadius(float firstInside, float length, double halfWidth) {
		var first = Math.max(0f, firstInside);
		for (int i = 0; i < 2; i++) {
			final var previous = Math.nextDown(first);
			if (previous < 0f || !isTangent(halfWidth - previous, -length - halfWidth, previous)) {
				break;
			}
			first = previous;
		}
		return first;
	}

	private static float arrowLength(float pingSize) {
		return DrawContext.ARROW_ICON_SIZE * ARROW_ICON_SCALE * pingSize;
	}

	private static double crosshairIconOffset(float radius, double halfWidth, float arrowLength, double inset) {
		// Keep the whole icon between the crosshair and the back of the arrow if it fits.
		final var minOffset = halfWidth - radius;
		final var maxOffset = -arrowLength - halfWidth;
		if (minOffset <= maxOffset) {
			return Math.clamp(-inset, minOffset, maxOffset);
		}
		// A float bearing can round the projected width of a tangent fit up by a
		// few millionths of a pixel. Use the midpoint rather than clamp inverted bounds.
		if (isTangent(minOffset, maxOffset, radius)) {
			return (minOffset + maxOffset) * 0.5;
		}
		return halfWidth;
	}

	private static boolean isTangent(double minOffset, double maxOffset, float radius) {
		return minOffset - maxOffset <= 2.0 * Math.ulp(radius);
	}

	private static boolean isOutsideViewport(ScreenPos screenPos, Vec2 screenSize) {
		return screenPos.isBehindCamera() || !screenPos.isInBounds(Vec2.ZERO, screenSize);
	}

	private static CrosshairRay crosshairRay(ScreenPos screenPos, Vec2 screenSize) {
		final var center = screenCenter(screenSize);
		final var angle = angleFrom(center, screenPos);
		return new CrosshairRay(center, angle, Math.cos(angle), Math.sin(angle));
	}

	private static Layout placeAtViewportEdge(ScreenPos screenPos, Viewport viewport, float iconScale) {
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

		final var iconOffset = Float.isFinite(iconScale) ? (float)(-ICON_INSET * iconScale) : Float.NaN;
		return new Layout(angle, edgePosition, iconOffset);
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
	record CrosshairClip(int left, int top, int right, int bottom) {
		boolean isEmpty() {
			return right <= left || bottom <= top;
		}

		private boolean contains(float x, float y) {
			return x >= left && x <= right && y >= top && y <= bottom;
		}
	}

	@NotNullByDefault
	record Layout(float angle, Vec2 anchor, float iconOffset) {}

	@NotNullByDefault
	private record CrosshairRay(Vec2 center, float angle, double dx, double dy) {
		Vec2 anchor(float radius) {
			return new Vec2((float)(center.x + dx * radius), (float)(center.y + dy * radius));
		}

		Interval arrowRadii(CrosshairClip clip, float length, boolean rounded) {
			// The tip and tail edges each extend by half the arrow width along
			// the bearing's perpendicular. Take extrema of all four corners.
			final var tailX = -length * dx;
			final var tailY = -length * dy;
			final var sideX = Math.abs(length * 0.5 * dy);
			final var sideY = Math.abs(length * 0.5 * dx);
			final var minX = Math.min(0, tailX) - sideX;
			final var maxX = Math.max(0, tailX) + sideX;
			final var minY = Math.min(0, tailY) - sideY;
			final var maxY = Math.max(0, tailY) + sideY;
			return rounded ? roundedCentersIn(clip, minX, maxX, minY, maxY) : centersIn(clip, minX, maxX, minY, maxY);
		}

		Interval centersIn(CrosshairClip clip, double minX, double maxX, double minY, double maxY) {
			return Interval.UNBOUNDED
				.alongAxis(dx, (double)clip.left() - center.x - minX, (double)clip.right() - center.x - maxX)
				.alongAxis(dy, (double)clip.top() - center.y - minY, (double)clip.bottom() - center.y - maxY);
		}

		Interval roundedCentersIn(CrosshairClip clip, double minX, double maxX, double minY, double maxY) {
			return Interval.UNBOUNDED
				.alongAxis(dx, roundingBoundary(clip.left() - minX, false) - center.x,
					roundingBoundary(clip.right() - maxX, true) - center.x)
				.alongAxis(dy, roundingBoundary(clip.top() - minY, false) - center.y,
					roundingBoundary(clip.bottom() - maxY, true) - center.y);
		}

		private static double roundingBoundary(double limit, boolean upper) {
			final var displayed = (float)limit;
			if (!Float.isFinite(displayed)) {
				return limit;
			}
			final var adjacent = upper ? Math.nextUp(displayed) : Math.nextDown(displayed);
			final var midpoint = ((double)displayed + adjacent) * 0.5;
			// A midpoint rounds to the even float; exclude it when it rounds away
			// from the edge coordinate of this candidate cell.
			if ((Float.floatToRawIntBits(displayed) & 1) == 0) {
				return midpoint;
			}
			return upper ? Math.nextDown(midpoint) : Math.nextUp(midpoint);
		}

		boolean posedGroupFits(CrosshairClip clip, float radius, float pingSize, float iconScale, DrawContext.PingIcon icon,
			double unitExtent, double halfWidth, double inset) {
			final var offset = (float)crosshairIconOffset(radius, halfWidth, arrowLength(pingSize), inset);
			if (!Float.isFinite(offset)) {
				return false;
			}
			final var anchor = anchor(radius);
			final var iconX = anchor.x + (float)(dx * offset);
			final var iconY = anchor.y + (float)(dy * offset);
			if (!posedIconFits(clip, icon, iconScale, unitExtent, iconX, iconY)) {
				return false;
			}

			// Same float transform order as the HUD arrow. No raster allowance is
			// added: each of the four submitted vertices must be in the clip.
			final var halfArrow = DrawContext.ARROW_ICON_SIZE * 0.5f;
			final var arrowPose = new Matrix4f().translation(anchor.x, anchor.y, 0f).rotateZ(angle)
				.scale(pingSize, pingSize, 1f).scale(ARROW_ICON_SCALE, ARROW_ICON_SCALE, 1f)
				.translate(-halfArrow, 0f, 0f);
			final var corner = new Vector3f();
			for (float x = -halfArrow; x <= halfArrow; x += 2 * halfArrow) {
				for (float y = -halfArrow; y <= halfArrow; y += 2 * halfArrow) {
					arrowPose.transformPosition(x, y, 0f, corner);
					if (!clip.contains(corner.x, corner.y)) {
						return false;
					}
				}
			}
			return true;
		}

		private static boolean posedIconFits(CrosshairClip clip, DrawContext.PingIcon icon, float iconScale,
			double unitExtent, float x, float y) {
			if (icon != DrawContext.PingIcon.DEFAULT) {
				// Axis-aligned icon: the two extreme corners suffice. Match JOML's
				// float multiply-add rather than compare the unrounded projection.
				final var halfSide = (float)unitExtent;
				final var scale = Math.abs(iconScale);
				return clip.contains(org.joml.Math.fma(-halfSide, scale, x), org.joml.Math.fma(-halfSide, scale, y))
					&& clip.contains(org.joml.Math.fma(halfSide, scale, x), org.joml.Math.fma(halfSide, scale, y));
			}
			// Use a conservative bound for the default's extra float rotation and
			// centering operations. Measure their roundoff before cancellation at
			// the clip edge; do not promote an uncertain default-icon edge fit.
			final var extent = unitExtent * Math.abs(iconScale);
			return fitsRotatedAxis(x, extent, clip.left(), clip.right())
				&& fitsRotatedAxis(y, extent, clip.top(), clip.bottom());
		}

		private static boolean fitsRotatedAxis(float center, double extent, int min, int max) {
			final var roundoff = 4.0 * Math.ulp((float)(Math.abs(center) + extent));
			return center - extent - roundoff >= min && center + extent + roundoff <= max;
		}
	}

	@NotNullByDefault
	private record Interval(double min, double max) {
		private static final Interval UNBOUNDED = new Interval(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
		private static final Interval EMPTY = new Interval(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);

		boolean isEmpty() {
			return min > max;
		}

		boolean contains(double value) {
			return min <= value && value <= max;
		}

		Interval alongAxis(double direction, double near, double far) {
			if (near > far) {
				return EMPTY;
			}
			if (direction == 0.0) {
				return near <= 0.0 && far >= 0.0 ? this : EMPTY;
			}
			final var first = near / direction;
			final var second = far / direction;
			return new Interval(Math.max(min, Math.min(first, second)), Math.min(max, Math.max(first, second)));
		}

		/** Largest representable radius in the intersection, or -1 if there is none. */
		float lastBetween(double lower, double upper) {
			final var limit = Math.min(max, upper);
			final var rounded = (float)limit;
			final var last = rounded > limit ? Math.nextDown(rounded) : rounded;
			return last >= Math.max(min, lower) ? last : -1f;
		}
	}
}
