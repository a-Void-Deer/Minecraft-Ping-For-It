package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNullByDefault;

/**
 * Screen side of one title frame's rear layer, and the local geometry that layer
 * adds around the caller's front frame.
 *
 * <p>{@link #awayFrom} compares the title frame's final painted centre with the
 * origin of the radial menu that owns it, because the rear frame is displaced
 * from that painted centre away from that origin. An exact axis match resolves
 * the perpendicular offset to the right or upward, and a title centred on its
 * origin resolves to the upper right. The value is a paint key: a following
 * title takes its side from its painted pose, not from its bearing.
 *
 * <p>{@link #paintRear} keeps every rear-layer rect outside the front frame, so a
 * translucent front keeps its own colour. The independently paintable progress
 * ends lie inside it. Neither adds a flush, render-type change, scissor or independent
 * target, and the caller keeps the front fill, border and text in their
 * established order.
 */
@NotNullByDefault
enum WheelBranchTitle {

	/** Rear layer displaced up and right of the title frame. */
	UP_RIGHT(1, -1),
	/** Rear layer displaced up and left of the title frame. */
	UP_LEFT(-1, -1),
	/** Rear layer displaced down and left of the title frame. */
	DOWN_LEFT(-1, 1),
	/** Rear layer displaced down and right of the title frame. */
	DOWN_RIGHT(1, 1);

	/** Shadow displacement magnitude, in local GUI units; {@link #shadowX()} and {@link #shadowY()} carry its sign. */
	static final int SHADOW_OFFSET = 3;

	/** Rear frame displacement, one unit less than the shadow so the shadow stays outside both frames. */
	private static final int REAR_OFFSET = 2;
	/** Positions narrower than this are the same axis: the title centre is a float-transformed pose. */
	private static final double AXIS_TOLERANCE = 1.0e-6;

	private final int axisX;
	private final int axisY;

	WheelBranchTitle(int axisX, int axisY) {
		this.axisX = axisX;
		this.axisY = axisY;
	}

	/** Signed horizontal offset of the rear frame's shadow, in local GUI units. */
	int shadowX() {
		return axisX * SHADOW_OFFSET;
	}

	/** Signed vertical offset of the rear frame's shadow, in local GUI units. */
	int shadowY() {
		return axisY * SHADOW_OFFSET;
	}

	/**
	 * The rear side for a title frame centred at {@code titleX,titleY} whose
	 * radial menu is centred at {@code centerX,centerY}, in GUI coordinates where
	 * positive y points down. The side follows the title's outward offset; a
	 * difference this small on one axis is an exact match, which resolves that
	 * axis to the right or upward.
	 */
	static WheelBranchTitle awayFrom(double titleX, double titleY, double centerX, double centerY) {
		double dx = titleX - centerX;
		double dy = titleY - centerY;
		// The rear layer moves away from the menu origin, so both axes keep the
		// outward sign; an exact match on an axis still resolves right and up.
		if (dx >= -AXIS_TOLERANCE) return dy <= AXIS_TOLERANCE ? UP_RIGHT : DOWN_RIGHT;
		return dy <= AXIS_TOLERANCE ? UP_LEFT : DOWN_LEFT;
	}

	/**
	 * Whether the length {@code coverage} adds beyond the two resting ends of the
	 * progress line is visible in a {@code viewWidth} by {@code viewHeight}
	 * viewport. {@code x,y} is the final GUI centre of the frame that
	 * {@link #paintProgress} was given, {@code scale} its GUI scale, and
	 * {@code left,right,bottom} the same local bounds. The test uses that line's
	 * own row and ends, so the caller's outer border hides the extreme ends and
	 * pixel bounds that only touch contribute nothing.
	 */
	static boolean growthIntersects(int left, int right, int bottom, double coverage,
		double x, double y, double scale, double viewWidth, double viewHeight) {
		if (!(coverage > WheelBranchProgress.REST) || !(scale > 0.0) || right <= left) {
			return false;
		}
		if (!(y + lineTop(bottom) * scale < viewHeight && y + lineBottom(bottom) * scale > 0.0)) {
			return false;
		}
		double rest = endWidth(left, right, WheelBranchProgress.REST);
		double grown = endWidth(left, right, coverage);
		// The caller strokes one unit over each end of the line.
		double edge = SpatialOverlayRenderer.BORDER_THICKNESS;
		double visibleLeft = left + edge, visibleRight = right - edge;
		return overlaps(x + Math.max(left + rest, visibleLeft) * scale,
			x + Math.min(left + grown, visibleRight) * scale, viewWidth)
			|| overlaps(x + Math.max(right - grown, visibleLeft) * scale,
				x + Math.min(right - rest, visibleRight) * scale, viewWidth);
	}

	/** Half-open pixel bounds, so a boundary that only touches the viewport contributes no ink. */
	private static boolean overlaps(double left, double right, double viewWidth) {
		return right > left && left < viewWidth && right > 0.0;
	}

	/** One progress-line end's local width for a combined coverage, capped at completion. */
	private static double endWidth(int left, int right, double coverage) {
		return (right - left) * Math.min(coverage, 1.0) / 2.0;
	}

	/** The progress line's row, directly inside the caller's one-unit lower border. */
	private static int lineTop(int bottom) {
		return bottom - 2 * SpatialOverlayRenderer.BORDER_THICKNESS;
	}

	private static int lineBottom(int bottom) {
		return bottom - SpatialOverlayRenderer.BORDER_THICKNESS;
	}

	/**
	 * Paints the shadow and rear frame around the front frame's half-open local
	 * bounds, before the caller strokes the front border and draws the text.
	 */
	void paintRear(WheelQuadBatch batch, int left, int top, int right, int bottom,
		int shadowArgb, int faceArgb, int edgeArgb) {
		if (right <= left || bottom <= top) {
			return;
		}
		int edge = SpatialOverlayRenderer.BORDER_THICKNESS;
		int width = right - left, height = bottom - top;
		// The shadow is the outermost offset rect minus both frames: one band
		// beyond the rear frame and one beyond the front frame on the other axis.
		rearRect(batch, left, top, right, bottom,
			width + REAR_OFFSET, SHADOW_OFFSET, width + SHADOW_OFFSET, height + SHADOW_OFFSET, shadowArgb);
		rearRect(batch, left, top, right, bottom,
			SHADOW_OFFSET, height + REAR_OFFSET, width + REAR_OFFSET, height + SHADOW_OFFSET, shadowArgb);
		// The rear face is the rear frame's inner area outside the front frame, so
		// a translucent front keeps its own colour.
		rearRect(batch, left, top, right, bottom,
			width, REAR_OFFSET + edge, width + edge, height + REAR_OFFSET - edge, faceArgb);
		rearRect(batch, left, top, right, bottom,
			REAR_OFFSET + edge, height, width, height + edge, faceArgb);
		// Both long exposed edges, then the short exposed ends of the near edges.
		// The shared corner belongs to the long horizontal edge alone.
		rearRect(batch, left, top, right, bottom,
			width + REAR_OFFSET - edge, REAR_OFFSET, width + REAR_OFFSET, height + REAR_OFFSET - edge, edgeArgb);
		rearRect(batch, left, top, right, bottom,
			REAR_OFFSET, height + REAR_OFFSET - edge, width + REAR_OFFSET, height + REAR_OFFSET, edgeArgb);
		rearRect(batch, left, top, right, bottom,
			REAR_OFFSET, height, REAR_OFFSET + edge, height + edge, edgeArgb);
		rearRect(batch, left, top, right, bottom,
			width, REAR_OFFSET, width + edge, REAR_OFFSET + edge, edgeArgb);
	}

	/** Paints the two ends with a combined share of the title frame's full width, before stroking the border. */
	static void paintProgress(WheelQuadBatch batch, int left, int right, int bottom, double coverage, int markArgb) {
		if (!(coverage > 0.0) || (markArgb >>> 24) == 0) {
			return;
		}
		// Both ends grow equally from the frame's own ends, along the row directly
		// inside the front frame's lower border.
		double clamped = Math.min(coverage, 1.0);
		int markTop = lineTop(bottom), markBottom = lineBottom(bottom);
		if (clamped == 1.0) {
			fill(batch, left, markTop, right, markBottom, markArgb);
			return;
		}
		double markWidth = endWidth(left, right, clamped);
		fillEnd(batch, left, markTop, markWidth, markBottom - markTop, markArgb);
		fillEnd(batch, right - markWidth, markTop, markWidth, markBottom - markTop, markArgb);
	}

	/**
	 * One rear-layer rect authored in the down-right direction, then mirrored into
	 * this title's side: the shadow is the outermost offset rect minus both
	 * frames, the face is the rear frame's inner area outside the front frame,
	 * and the stroke is the exposed part of the rear frame's one-unit rim.
	 */
	private void rearRect(WheelQuadBatch batch, int left, int top, int right, int bottom,
		int u1, int v1, int u2, int v2, int argb) {
		int x1 = axisX > 0 ? left + u1 : right - u1, x2 = axisX > 0 ? left + u2 : right - u2;
		int y1 = axisY > 0 ? top + v1 : bottom - v1, y2 = axisY > 0 ? top + v2 : bottom - v2;
		fill(batch, Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), argb);
	}

	private static void fill(WheelQuadBatch batch, int left, int top, int right, int bottom, int argb) {
		if (right <= left || bottom <= top || (argb >>> 24) == 0) {
			return;
		}
		batch.fill(left, top, right, bottom, argb);
	}

	/** One fractional-width end mark, scaled locally because the batch submits integer rects. */
	private static void fillEnd(WheelQuadBatch batch, double left, double top, double width, int height, int argb) {
		if (!(width > 0.0)) {
			return;
		}
		var pose = batch.graphics().pose();
		pose.pushPose();
		try {
			pose.translate(left, top, 0.0);
			pose.scale((float) width, (float) height, 1.0f);
			batch.fill(0, 0, 1, 1, argb);
		} finally {
			pose.popPose();
		}
	}
}
