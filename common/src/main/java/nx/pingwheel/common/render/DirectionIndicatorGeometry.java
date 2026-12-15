package nx.pingwheel.common.render;

import net.minecraft.world.phys.Vec2;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.math.MathUtils;
import nx.pingwheel.common.math.ScreenPos;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import static nx.pingwheel.common.render.DrawContext.ARROW_BODY_HALF_SIDE;
import static nx.pingwheel.common.render.DrawContext.LOCAL_STROKE_ONLY;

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
		return layoutIfRequired(position, screenPos, viewport, clip, radius, iconScale, pingSize, icon, LOCAL_STROKE_ONLY);
	}

	static @Nullable Layout layoutIfRequired(
		DirectionIndicatorPosition position,
		ScreenPos screenPos,
		Viewport viewport,
		CrosshairClip clip,
		float radius,
		float iconScale,
		float pingSize,
		DrawContext.PingIcon icon,
		double framebufferScale) {
		if (position == DirectionIndicatorPosition.OFF || !isOutsideViewport(screenPos, viewport.screenSize())) {
			return null;
		}
		if (position == DirectionIndicatorPosition.SCREEN_EDGE) {
			return placeAtViewportEdge(screenPos, viewport, iconScale, pingSize, icon, framebufferScale);
		}
		if (clip.isEmpty()) {
			return null;
		}

		final var ray = crosshairRay(screenPos, viewport.screenSize());
		final var arrowHalfSide = arrowPaintHalfSide(pingSize, framebufferScale);
		final var arrow = ArrowFootprint.of(pingSize, arrowHalfSide);
		final var arrowRadii = ray.arrowRadii(clip, pingSize, arrowHalfSide);
		final var arrowOnly = arrowRadii.lastBetween(0, radius);
		// If clipping is unavoidable even for the arrow, keep its tip in the clip if possible.
		var resolvedRadius = arrowOnly >= 0f ? arrowOnly
			: Math.max(0f, ray.centersIn(clip, 0, 0, 0, 0).lastBetween(0, radius));
		if (!Float.isFinite(iconScale)) {
			return new Layout(ray.angle(), ray.anchor(resolvedRadius), Float.NaN);
		}

		final var scale = Math.abs(iconScale);
		final var halfSide = icon.paintedHalfSide(scale, framebufferScale);
		final var halfWidth = projectedIconHalfWidth(icon, scale, halfSide, ray.angle());
		final var inset = ICON_INSET * scale;
		// All current footprints are squares (the default is rotated). X and Y
		// therefore have the same extent, independent of the ray's bearing.
		final var unitExtent = icon.projectedHalfWidth(0f, halfSide);
		var fitted = -1f;
		if (arrowOnly >= 0f) {
			final var paintedCenters = PaintCenters.icon(clip, icon, iconScale, halfSide);
			final var extent = unitExtent * scale;
			final var iconCenters = ray.centersIn(clip, -extent, extent, -extent, extent);
			fitted = fitGroup(arrowRadii, iconCenters, arrowOnly, arrow, halfWidth, inset);
			if (fitted >= 0f && !ray.posedIconFitsAtRadius(paintedCenters, fitted, arrow, halfWidth, inset)) {
				fitted = -1f;
			}
			if (fitted < radius) {
				fitted = recoverRoundedFit(ray, paintedCenters, fitted, arrowOnly, arrowRadii, arrow, halfWidth, inset);
			}
		}
		if (fitted >= 0f) {
			resolvedRadius = fitted;
		}
		return new Layout(ray.angle(), ray.anchor(resolvedRadius),
			(float)crosshairIconOffset(resolvedRadius, halfWidth, arrow, inset));
	}

	static float arrowPaintHalfSide(float pingSize, double framebufferScale) {
		return ARROW_BODY_HALF_SIDE + DrawContext.visibleStrokeWidth(ARROW_ICON_SCALE * pingSize, framebufferScale);
	}

	private static float recoverRoundedFit(
		CrosshairRay ray, PaintCenters paintedCenters, float fitted, float arrowOnly, Interval arrowRadii,
		ArrowFootprint arrow, double halfWidth, double inset) {
		if (arrowOnly <= fitted || ray.posedIconFitsAtRadius(paintedCenters, arrowOnly, arrow, halfWidth, inset)) {
			return arrowOnly;
		}

		// In the two fixed-offset branches the icon moves monotonically along
		// the ray. Invert its actual float transforms to find their exact endpoints.
		final var inward = firstInwardRadius(firstInsideRadius(arrow.back(), halfWidth), arrow.back(), halfWidth);
		final var setback = Math.max(inset, inwardClearance(arrow, halfWidth));
		final var inside = ray.posedRadii(paintedCenters, (float)-setback).intersect(arrowRadii)
			.lastBetween(halfWidth + setback, arrowOnly);
		if (inside > fitted && ray.posedIconFitsAtRadius(paintedCenters, inside, arrow, halfWidth, inset)) {
			return inside;
		}

		// Where the inward icon is held at the crosshair-side boundary, its
		// center is constant except for the two rounded pose translations.
		// Check both ends of that branch, including the original tangency cells.
		final var held = arrowRadii.lastBetween(inward, Math.min(arrowOnly, halfWidth + setback));
		if (held > fitted && ray.posedIconFitsAtRadius(paintedCenters, held, arrow, halfWidth, inset)) {
			return held;
		}
		if (inward > fitted && inward <= arrowOnly && arrowRadii.contains(inward)
			&& ray.posedIconFitsAtRadius(paintedCenters, inward, arrow, halfWidth, inset)) {
			return inward;
		}

		final var outside = ray.posedRadii(paintedCenters, (float)(arrow.front() + halfWidth)).intersect(arrowRadii)
			.lastBetween(0, Math.min(arrowOnly, Math.nextDown(inward)));
		return outside > fitted && ray.posedIconFitsAtRadius(paintedCenters, outside, arrow, halfWidth, inset) ? outside : fitted;
	}

	/** Finds the largest radius in the union of the inside and outside placement ranges. */
	private static float fitGroup(
		Interval arrowRadii,
		Interval iconCenters,
		float arrowOnly,
		ArrowFootprint arrow,
		double halfWidth,
		double inset) {
		if (iconCenters.isEmpty()) {
			return -1f;
		}
		if (iconCenters.contains(arrowOnly + crosshairIconOffset(arrowOnly, halfWidth, arrow, inset))) {
			return arrowOnly;
		}

		// With room inside the ring, the icon center on the ray is
		// max(halfWidth, radius - setback). This is the larger-radius branch.
		final var back = arrow.back();
		final var firstInside = firstInsideRadius(back, halfWidth);
		if (iconCenters.max() >= halfWidth) {
			final var setback = Math.max(inset, inwardClearance(arrow, halfWidth));
			final var min = iconCenters.min() <= halfWidth ? 0.0 : iconCenters.min() + setback;
			final var inside = arrowRadii.lastBetween(Math.max(firstInside, min),
				Math.min(arrowOnly, iconCenters.max() + setback));
			if (inside >= 0f) {
				return inside;
			}
		}

		// The legacy tangency rule may still place an icon inside at up to two
		// representable radii below the cutoff. Test those before the outer branch.
		final var firstInward = firstInwardRadius(firstInside, back, halfWidth);
		for (var tangent = Math.nextDown(firstInside); tangent >= firstInward; tangent = Math.nextDown(tangent)) {
			if (tangent <= arrowOnly && arrowRadii.contains(tangent)
				&& iconCenters.contains(tangent + crosshairIconOffset(tangent, halfWidth, arrow, inset))) {
				return tangent;
			}
		}

		// With no room inside, the icon starts ahead of the painted tip. The interval
		// may be disjoint from the inside solution, so do not search across the jump.
		final var outsideOffset = arrow.front() + halfWidth;
		return arrowRadii.lastBetween(Math.max(0, iconCenters.min() - outsideOffset),
			Math.min(Math.min(arrowOnly, Math.nextDown(firstInward)), iconCenters.max() - outsideOffset));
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

	private static double crosshairIconOffset(float radius, double halfWidth, ArrowFootprint arrow, double inset) {
		// Keep the whole icon between the crosshair and the back of the arrow if it fits.
		final var minOffset = halfWidth - radius;
		final var maxOffset = -inwardClearance(arrow, halfWidth);
		if (minOffset <= maxOffset) {
			return Math.clamp(-inset, minOffset, maxOffset);
		}
		// A float bearing can round the projected width of a tangent fit up by a
		// few millionths of a pixel. Use the midpoint rather than clamp inverted bounds.
		if (isTangent(minOffset, maxOffset, radius)) {
			return (minOffset + maxOffset) * 0.5;
		}
		return arrow.front() + halfWidth;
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

	private static Layout placeAtViewportEdge(ScreenPos screenPos, Viewport viewport, float iconScale, float pingSize,
		DrawContext.PingIcon icon, double framebufferScale) {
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

		final var iconOffset = edgeIconOffset(angle, iconScale, pingSize, icon, framebufferScale);
		return new Layout(angle, edgePosition, iconOffset);
	}

	private static float edgeIconOffset(float angle, float iconScale, float pingSize, DrawContext.PingIcon icon,
		double framebufferScale) {
		if (!Float.isFinite(iconScale)) return Float.NaN;
		final var legacyOffset = (float)(-ICON_INSET * iconScale);
		if (iconScale <= 0f || pingSize <= 0f || !Float.isFinite(pingSize)) return legacyOffset;

		final var arrow = ArrowFootprint.of(pingSize, arrowPaintHalfSide(pingSize, framebufferScale));
		final var halfSide = icon.paintedHalfSide(iconScale, framebufferScale);
		final var halfWidth = projectedIconHalfWidth(icon, iconScale, halfSide, angle);
		final var clearance = inwardClearance(arrow, halfWidth);
		if (Double.isFinite(clearance) && clearance > -legacyOffset) {
			// Round toward the inside only when the nearest float would overlap.
			final var inward = (float)clearance;
			return -(inward < clearance ? Math.nextUp(inward) : inward);
		}
		return legacyOffset;
	}

	private static double projectedIconHalfWidth(DrawContext.PingIcon icon, float scale, float halfSide, float bearing) {
		return icon.projectedHalfWidth(bearing, halfSide) * scale;
	}

	private static double inwardClearance(ArrowFootprint arrow, double iconHalfWidth) {
		return arrow.back() + iconHalfWidth;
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
	}

	@NotNullByDefault
	record Layout(float angle, Vec2 anchor, float iconOffset) {}

	@NotNullByDefault
	private record ArrowFootprint(float front, float back) {
		static ArrowFootprint of(float pingSize, float halfSide) {
			final var scale = ARROW_ICON_SCALE * pingSize;
			return new ArrowFootprint((halfSide - ARROW_BODY_HALF_SIDE) * scale,
				(ARROW_BODY_HALF_SIDE + halfSide) * scale);
		}
	}

	@NotNullByDefault
	private record CrosshairRay(Vec2 center, float angle, double dx, double dy) {
		Vec2 anchor(float radius) {
			return new Vec2((float)(center.x + dx * radius), (float)(center.y + dy * radius));
		}

		Interval arrowRadii(CrosshairClip clip, float pingSize, float halfSide) {
			final var basis = new Matrix4f().rotateZ(angle)
				.scale(pingSize, pingSize, 1f).scale(ARROW_ICON_SCALE, ARROW_ICON_SCALE, 1f);
			return posedRadii(PaintCenters.quad(clip, basis, -halfSide, halfSide,
				-ARROW_BODY_HALF_SIDE, 0f), 0f);
		}

		Interval centersIn(CrosshairClip clip, double minX, double maxX, double minY, double maxY) {
			return Interval.UNBOUNDED
				.alongAxis(dx, (double)clip.left() - center.x - minX, (double)clip.right() - center.x - maxX)
				.alongAxis(dy, (double)clip.top() - center.y - minY, (double)clip.bottom() - center.y - maxY);
		}

		Interval posedRadii(PaintCenters centers, float offset) {
			if (centers.minX() > centers.maxX() || centers.minY() > centers.maxY()) return Interval.EMPTY;
			final var shiftX = (float)(dx * offset);
			final var shiftY = (float)(dy * offset);
			final var minX = inverseAdd(centers.minX(), 1, shiftX, false);
			final var maxX = inverseAdd(centers.maxX(), 1, shiftX, true);
			final var minY = inverseAdd(centers.minY(), 1, shiftY, false);
			final var maxY = inverseAdd(centers.maxY(), 1, shiftY, true);
			if (minX > maxX || minY > maxY) return Interval.EMPTY;
			return Interval.UNBOUNDED
				.alongAxis(dx, roundingBoundary(minX, false) - center.x, roundingBoundary(maxX, true) - center.x)
				.alongAxis(dy, roundingBoundary(minY, false) - center.y, roundingBoundary(maxY, true) - center.y);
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

		boolean posedIconFitsAtRadius(PaintCenters centers, float radius, ArrowFootprint arrow, double halfWidth, double inset) {
			final var offset = (float)crosshairIconOffset(radius, halfWidth, arrow, inset);
			if (!Float.isFinite(offset)) {
				return false;
			}
			final var anchor = anchor(radius);
			final var iconX = anchor.x + (float)(dx * offset);
			final var iconY = anchor.y + (float)(dy * offset);
			return iconX >= centers.minX() && iconX <= centers.maxX() && iconY >= centers.minY() && iconY <= centers.maxY();
		}
	}

	@NotNullByDefault
	private record PaintCenters(float minX, float maxX, float minY, float maxY) {
		static PaintCenters icon(CrosshairClip clip, DrawContext.PingIcon icon, float scale, float halfSide) {
			if (icon != DrawContext.PingIcon.DEFAULT) {
				final var absScale = Math.abs(scale);
				return new PaintCenters(inverseAdd(clip.left(), absScale, -halfSide, false),
					inverseAdd(clip.right(), absScale, halfSide, true), inverseAdd(clip.top(), absScale, -halfSide, false),
					inverseAdd(clip.bottom(), absScale, halfSide, true));
			}
			final var centerOffset = -icon.bodyHalfSide();
			final var basis = new Matrix4f().scaling(scale, scale, 1f).mul(new Matrix4f().rotateZ(icon.rotation()));
			return quad(clip, basis, -halfSide - centerOffset, halfSide - centerOffset, centerOffset, centerOffset);
		}

		static PaintCenters quad(CrosshairClip clip, Matrix4f basis, float min, float max, float tx, float ty) {
			return new PaintCenters(
				limit(clip.left(), basis.m00(), basis.m10(), min, max, tx, ty, false),
				limit(clip.right(), basis.m00(), basis.m10(), min, max, tx, ty, true),
				limit(clip.top(), basis.m01(), basis.m11(), min, max, tx, ty, false),
				limit(clip.bottom(), basis.m01(), basis.m11(), min, max, tx, ty, true));
		}

		private static float limit(int edge, float along, float side, float min, float max, float tx, float ty, boolean upper) {
			// Select the extreme padded vertex, then invert the rounding of the
			// exact translate/transform sequence used to submit that vertex.
			final var x = (along >= 0f) == upper ? max : min;
			final var y = (side >= 0f) == upper ? max : min;
			final var afterX = inverseAdd(edge, along, x, upper);
			final var afterY = inverseAdd(afterX, side, y, upper);
			final var beforeX = inverseAdd(afterY, along, tx, upper);
			return inverseAdd(beforeX, side, ty, upper);
		}
	}

	/** The greatest (or least) float c such that JOML's a*b+c rounds inside edge. */
	private static float inverseAdd(float edge, float a, float b, boolean upper) {
		if (a == 0f || b == 0f) return edge;
		final double product = org.joml.Options.USE_MATH_FMA ? (double)a * b : a * b;
		final var limit = CrosshairRay.roundingBoundary(edge, upper) - product;
		final var rounded = (float)limit;
		final var painted = org.joml.Math.fma(a, b, rounded);
		if (upper && painted > edge) return Math.nextDown(rounded);
		if (!upper && painted < edge) return Math.nextUp(rounded);
		return rounded;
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

		Interval intersect(Interval other) {
			return new Interval(Math.max(min, other.min), Math.min(max, other.max));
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
