package nx.pingwheel.common.render;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.ToIntFunction;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import nx.pingwheel.common.client.spatial.InventoryListModel;
import nx.pingwheel.common.config.SpatialSelectorSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/**
 * Pure GUI-space geometry. The visible area is {@code count} full row heights
 * tall. When the window starts partway through a row, {@link #first()} through
 * {@link #endExclusive()} (exclusive) can include one extra row.
 */
@NotNullByDefault
public record SpatialInventoryLayout(double windowStart, int count, double centerX, double centerY,
	double width, double height, double headerHeight, double rowHeight, double footerHeight, double gutterWidth) {

	public static final int ITEM_ICON_SIZE = 16;
	static final int SCROLL_GUTTER = 6;
	static final @NotNull String SCROLL_HINT = "pingforit.spatial.inventory.scroll_hint";
	static final @NotNull String FORWARD = "pingforit.spatial.inventory.forward";

	/** Standalone geometry without a reserved scrollbar strip. */
	public SpatialInventoryLayout(double windowStart, int count, double centerX, double centerY,
		double width, double height, double headerHeight, double rowHeight, double footerHeight) {
		this(windowStart, count, centerX, centerY, width, height, headerHeight, rowHeight, footerHeight, 0.0);
	}

	private static int reservedGutter(@Nullable SpatialInventoryView view) {
		return view != null && view.free() ? SCROLL_GUTTER : 0;
	}

	/** Shared unanimated metrics for input, row capacity and paint, in scaled GUI pixels. */
	@NotNullByDefault
	public record Metrics(int visibleRows, double width, double headerHeight, double rowHeight, double footerHeight) {
		public @NotNull SpatialInventoryLayout layout(@NotNull SpatialInventoryView view, double guiCenterX, double guiCenterY) {
			return of(window(view), guiCenterX, guiCenterY, width, headerHeight, rowHeight, footerHeight);
		}

		/** Rewindow detached/independent views too: a retained old capacity cannot bypass a resize. */
		public @NotNull SpatialInventoryView window(@NotNull SpatialInventoryView view) {
			int capacity = Math.min(view.visibleRows(), visibleRows);
			if (capacity == view.visibleRows()) return view;
			double start = view.windowStart();
			int selected = view.selectedIndex(), total = view.rows().size();
			if (selected >= 0 && selected < total) {
				if (view.free()) {
					start = InventoryListModel.restoredStart(selected, selected - start, total, capacity);
				} else {
					// If the window start is fractional and its old midpoint is within half
					// a row of the selected row, keep that midpoint and center the new
					// capacity on it. Otherwise center the selected row instead.
					double center = start + (view.visibleRows() - 1) * 0.5;
					start = start != view.windowFirst() && Math.abs(center - selected) <= 0.5
						? center - (capacity - 1) * 0.5 : selected - capacity / 2;
					start = Math.clamp(start, 0, Math.max(0, total - capacity));
				}
			}
			return view.withWindow(start, capacity);
		}
	}

	/**
	 * Caps the content box, not its external navigation. Natural text/icon chrome
	 * is never scaled down: when even one row cannot fit, the readable minimum
	 * takes precedence. Width reserves the icon, existing insets/gap and two
	 * line-height units for clipped name/count glyphs, rather than a new fixed
	 * minimum that would override the cap on ordinary Minecraft GUI viewports.
	 * Zero viewport dimensions retain the dimensionless compatibility measure.
	 */
	public static @NotNull Metrics measure(double guiWidth, double guiHeight, int fontLineHeight, double textScale) {
		return measure(guiWidth, guiHeight, fontLineHeight, textScale,
			SpatialSelectorSettings.DEFAULT_INVENTORY_MAX_WIDTH_FRACTION.doubleValue(),
			SpatialSelectorSettings.DEFAULT_INVENTORY_MAX_HEIGHT_FRACTION.doubleValue());
	}

	/** Explicit held proportions; the current viewport is measured again after a resize. */
	public static @NotNull Metrics measure(double guiWidth, double guiHeight, int fontLineHeight, double textScale,
		double maxWidthFraction, double maxHeightFraction) {
		return measure(guiWidth, guiHeight, fontLineHeight, textScale, maxWidthFraction, maxHeightFraction, 0.0);
	}

	/**
	 * Measure all bounded discovered rows, not the moving window or selection.
	 * Prepared display text/icon metadata is detached once by the presentation
	 * owner; this pass only reads it and font widths, never item/world providers.
	 * Reserving the largest position label and Forward slot keeps scrolling,
	 * Back focus and item retention from changing the panel's width.
	 */
	public static @NotNull Metrics measure(@NotNull SpatialInventoryView view, double guiWidth, double guiHeight,
		int fontLineHeight, double textScale, @NotNull ToIntFunction<@NotNull FormattedText> widths) {
		return measure(view, guiWidth, guiHeight, fontLineHeight, textScale,
			SpatialSelectorSettings.DEFAULT_INVENTORY_MAX_WIDTH_FRACTION.doubleValue(),
			SpatialSelectorSettings.DEFAULT_INVENTORY_MAX_HEIGHT_FRACTION.doubleValue(), widths);
	}

	public static @NotNull Metrics measure(@Nullable SpatialInventoryView view, double guiWidth, double guiHeight,
		int fontLineHeight, double textScale, double maxWidthFraction, double maxHeightFraction,
		@NotNull ToIntFunction<@NotNull FormattedText> widths) {
		return measure(view, guiWidth, guiHeight, fontLineHeight, textScale, maxWidthFraction, maxHeightFraction, widths, null);
	}

	/** The input port can remeasure inside navigation. Identify only the row actually being measured. */
	public static @NotNull Metrics measureForInput(@NotNull SpatialInventoryView view, double guiWidth, double guiHeight,
		int fontLineHeight, double textScale, double maxWidthFraction, double maxHeightFraction,
		@NotNull ToIntFunction<@NotNull FormattedText> widths) {
		@NotNull WheelRenderAttempt measurement = new WheelRenderAttempt();
		try {
			return measure(view, guiWidth, guiHeight, fontLineHeight, textScale, maxWidthFraction, maxHeightFraction, widths, measurement);
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			measurement.failed(failure);
			throw failure;
		}
	}

	static @NotNull Metrics measure(@Nullable SpatialInventoryView view, double guiWidth, double guiHeight,
		int fontLineHeight, double textScale, double maxWidthFraction, double maxHeightFraction,
		@NotNull ToIntFunction<@NotNull FormattedText> widths, @Nullable WheelRenderAttempt attempt) {
		if (attempt != null) attempt.plan(WheelRenderAttempt.Stage.INVENTORY_LAYOUT);
		double naturalWidth = 0.0;
		int gutter = reservedGutter(view);
		if (view != null) {
			if (!view.resourceGroups().isEmpty()) naturalWidth = widths.applyAsInt(view.groupSummary()) * textScale + 80;
			int total = view.rows().size();
			boolean discovering = view.discovering();
			@Nullable String statusKey = view.status().translationKey();
			if (view.free() && view.resourceGroups().isEmpty() && view.statusMessage() != null)
				naturalWidth = Math.max(naturalWidth, 8.0 + widths.applyAsInt(view.statusMessage()) * textScale);
			else if (statusKey != null)
				naturalWidth = Math.max(naturalWidth, 8.0 + widths.applyAsInt(Component.translatable(statusKey)) * textScale);
			if (view.free()) {
				// Reserve both sides even before a second row arrives or a row is selected.
				int action = widths.applyAsInt(Component.translatable(FORWARD));
				int hint = widths.applyAsInt(Component.translatable(SCROLL_HINT));
				naturalWidth = Math.max(naturalWidth, 12.0 + (action + (double) hint) * textScale);
				if (discovering)
					naturalWidth = Math.max(naturalWidth, 8.0 + widths.applyAsInt(position(-1, total, true)) * textScale);
			} else if (view.forwardAvailable() || view.retainedRowKey() != null) {
				naturalWidth = Math.max(naturalWidth, 16.0 + 2.0 * widths.applyAsInt(Component.translatable(FORWARD)) * textScale);
			}
			for (int index = 0; index < total; index++) {
				SpatialInventoryView.@NotNull Row row = view.rows().get(index);
				if (attempt != null) attempt.row = row;
				naturalWidth = Math.max(naturalWidth,
					8.0 + widths.applyAsInt(position(index, total, discovering)) * textScale);
				SpatialInventoryView.@Nullable RowDisplay display = row.display();
				@NotNull Component name = display == null ? Component.translatable(row.label()) : display.name();
				double icon = display != null && display.hasIcon() ? ITEM_ICON_SIZE + 3.0 : 0.0;
				double quantity = widths.applyAsInt(quantity(row)) * textScale;
				double nameWidth = widths.applyAsInt(name) * textScale;
				// The quantity slot uses at most half the row: give both complete
				// strings their natural room before the viewport cap clips either.
				double content = Math.max(nameWidth + 4.0 + quantity, quantity * 2.0);
				if (row.quality().translationKey() != null)
					content = Math.max(content, widths.applyAsInt(Component.translatable(row.quality().translationKey())) * textScale);
				naturalWidth = Math.max(naturalWidth, 9.0 + icon + content + gutter);
			}
			if (attempt != null) attempt.row = null;
		}
		int groupLines = view == null || view.resourceGroups().isEmpty() ? 2 : 1 + view.resourceGroups().size();
		return measure(guiWidth, guiHeight, fontLineHeight, textScale, maxWidthFraction, maxHeightFraction, naturalWidth,
			Math.max(2, groupLines), gutter);
	}

	static @NotNull Component position(int index, int total, boolean discovering) {
		boolean selected = index >= 0 && index < total;
		if (!discovering) return Component.literal(selected ? (index + 1) + " / " + total : "");
		return selected ? Component.translatable("pingforit.spatial.inventory.discovered_position", index + 1, total)
			: Component.translatable("pingforit.spatial.inventory.discovered", total);
	}

	public static @NotNull Component quantity(@Nullable Long count) {
		return count == null ? Component.empty() : Component.literal("x" + count);
	}
	public static @NotNull Component quantity(SpatialInventoryView.@NotNull Row row) {
		return nx.pingwheel.common.presentation.inventory.client.InventoryQuantityFormat.quantity(row.resourceKind(), row.count());
	}

	private static @NotNull Metrics measure(double guiWidth, double guiHeight, int fontLineHeight, double textScale,
		double maxWidthFraction, double maxHeightFraction, double contentWidth) {
		return measure(guiWidth, guiHeight, fontLineHeight, textScale, maxWidthFraction, maxHeightFraction, contentWidth, 2, 0);
	}
	private static @NotNull Metrics measure(double guiWidth, double guiHeight, int fontLineHeight, double textScale,
		double maxWidthFraction, double maxHeightFraction, double contentWidth, int headerLines, int gutter) {
		if (!Double.isFinite(guiWidth) || guiWidth < 0 || !Double.isFinite(guiHeight) || guiHeight < 0
			|| fontLineHeight <= 0 || !Double.isFinite(textScale) || textScale <= 0
			|| !Double.isFinite(maxWidthFraction) || maxWidthFraction <= 0
			|| !Double.isFinite(maxHeightFraction) || maxHeightFraction <= 0)
			throw new IllegalArgumentException("invalid inventory metrics");
		double textHeight = fontLineHeight * textScale;
		// Whole-pixel chrome prevents a final rounded border from exceeding a
		// fractional budget even when the font preference itself is fractional.
		double rowHeight = Math.ceil(Math.max(12.0, Math.max(ITEM_ICON_SIZE + 2.0, textHeight * 2.0 + 4.0)));
		double headerHeight = Math.ceil(textHeight * headerLines + 8.0);
		double footerHeight = Math.ceil(textHeight + 6.0);
		double readableWidth = Math.ceil(5.0 + ITEM_ICON_SIZE + 3.0 + 8.0 + textHeight * 2.0 + gutter);
		double naturalWidth = Math.max(Math.ceil(contentWidth), readableWidth);
		double width = guiWidth == 0 ? naturalWidth
			: Math.max(readableWidth, Math.min(naturalWidth, wholePixelBudget(guiWidth, maxWidthFraction)));
		int capacity = guiHeight == 0 ? Integer.MAX_VALUE : Math.max(1,
			(int) Math.floor((wholePixelBudget(guiHeight, maxHeightFraction) - headerHeight - footerHeight) / rowHeight));
		return new Metrics(capacity, width, headerHeight, rowHeight, footerHeight);
	}

	private static double wholePixelBudget(double viewport, double fraction) {
		// Restore the decimal inputs before multiplying: binary 680 * 0.7 falls
		// below 476. Chrome and rows use whole pixels, so flooring the exact cap
		// loses no fitting geometry and never borrows pixels from a smaller cap.
		return BigDecimal.valueOf(viewport).multiply(BigDecimal.valueOf(fraction))
			.setScale(0, RoundingMode.FLOOR).doubleValue();
	}

	public static @NotNull SpatialInventoryLayout of(@NotNull SpatialInventoryView view, double guiCenterX, double guiCenterY,
		double width, double headerHeight, double rowHeight, double footerHeight) {
		if (!Double.isFinite(width) || width <= 0.0 || !Double.isFinite(rowHeight) || rowHeight <= 0.0
			|| !Double.isFinite(headerHeight) || headerHeight < 0.0
			|| !Double.isFinite(footerHeight) || footerHeight < 0.0) {
			throw new IllegalArgumentException("invalid panel dimensions");
		}
		int total = view.rows().size();
		int first = Math.max(0, Math.min(view.windowFirst(), Math.max(0, total - 1)));
		int count = Math.min(view.visibleRows(), total - first);
		// A detached caller may request only the tail. Never expose a fraction of a nonexistent row.
		double start = Math.clamp(view.windowStart(), first, total - count);
		double height = headerHeight + count * rowHeight + footerHeight;
		double centerY = guiCenterY + view.glideBaseY();
		if (!Double.isNaN(view.selectedRowCenterY()) && view.selectedIndex() >= first
			&& view.selectedIndex() < endExclusive(start, count)) {
			double selectedOffset = -height / 2.0 + headerHeight + (view.selectedIndex() - start + 0.5) * rowHeight;
			centerY = guiCenterY + view.selectedRowCenterY() - selectedOffset;
		}
		return new SpatialInventoryLayout(start, count, guiCenterX + view.axisX(), centerY,
			width, height, headerHeight, rowHeight, footerHeight, reservedGutter(view));
	}

	/** The intersecting indices are [first, endExclusive), including both partially exposed rows. */
	public int first() { return (int) Math.floor(windowStart); }
	public int endExclusive() { return endExclusive(windowStart, count); }

	private static int endExclusive(double start, int count) {
		// Round before adding count so a small positive fraction cannot disappear in the sum.
		return count == 0 ? (int) Math.floor(start) : (int) Math.ceil(start) + count;
	}

	/** Unanimated data area in the layout's own coordinates, excluding header and footer. */
	public double rowsTop() { return centerY - height / 2.0 + headerHeight; }
	public double rowsBottom() { return rowsTop() + count * rowHeight; }
	public boolean containsRowY(double y) { return y >= rowsTop() && y < rowsBottom(); }

	/** Free reserves the right-hand strip even when the scrollbar is hidden. Side gestures still use the outer panel. */
	public double rowRight() { return centerX + width / 2.0 - gutterWidth; }

	/**
	 * Returns whether {@code x} is inside a row's horizontal span. The right-hand
	 * gutter owns the boundary at its left edge, so rows end before
	 * {@link #rowRight()}. Without a gutter, both panel edges belong to the row.
	 */
	public boolean containsRowX(double x) {
		return x >= centerX - width / 2.0 && (gutterWidth > 0.0 ? x < rowRight() : x <= rowRight());
	}

	public int hitRow(double x, double y) {
		return hitRow(x, y, null);
	}

	/** Input can retain a more precise window than the double used for painting. */
	public int hitRow(double x, double y, @Nullable BigDecimal exactWindow) {
		return containsRowX(x) && containsRowY(y) ? rowAt(y, exactWindow) : -1;
	}

	/**
	 * Returns the row at {@code y}, saturating to the first or last visible row
	 * outside the strip. A point exactly on a row edge belongs to the row that
	 * starts there, and a point just short of the edge stays in the earlier row
	 * instead of rounding across it.
	 */
	public int rowAt(double y) {
		return rowAt(y, null);
	}

	public int rowAt(double y, @Nullable BigDecimal exactWindow) {
		if (count == 0 || !Double.isFinite(y)) return -1;
		int low = first(), high = endExclusive();
		while (low + 1 < high) {
			int middle = low + (high - low) / 2;
			if (aboveRow(y, middle, exactWindow)) high = middle;
			else low = middle;
		}
		return low;
	}

	private boolean aboveRow(double y, int index, @Nullable BigDecimal exactWindow) {
		double edge = rowTop(index);
		if (exactWindow == null || !Double.isFinite(edge)) return y < edge;
		// Bound projection, subtraction, multiplication and translation roundoff. This only
		// chooses the comparison path: it never counts a nearby point as a tie.
		double slot = index - windowStart;
		double uncertainty = (Math.ulp(windowStart) + Math.ulp(slot)) * rowHeight + slot * Math.ulp(rowHeight)
			+ Math.ulp(slot * rowHeight) + Math.ulp(rowsTop()) + Math.ulp(edge) + Math.ulp(y);
		if (Math.abs(y - edge) > uncertainty) return y < edge;
		return BigDecimal.valueOf(y).subtract(BigDecimal.valueOf(rowsTop()))
			.compareTo(BigDecimal.valueOf(index).subtract(exactWindow).multiply(BigDecimal.valueOf(rowHeight))) < 0;
	}

	/** Logical row edges, before clipping to the strip. */
	public double rowTop(int index) { return rowsTop() + (index - windowStart) * rowHeight; }

	/** Absolute GUI Y of the full row, not the midpoint of the visible fragment. */
	public double rowCenterY(int index) {
		return index < first() || index >= endExclusive() ? Double.NaN
			: rowsTop() + (index - windowStart + 0.5) * rowHeight;
	}

	/**
	 * Returns the fraction of a row's full height inside the visible rows area:
	 * 1 for a whole row, the exposed share for a partially clipped row at either
	 * end, and 0 outside the window. Computed from the window offset in row units
	 * so translation and scale cannot change edge opacity.
	 */
	public double visibleFraction(int index) {
		int first = first();
		if (index < first || index >= endExclusive()) return 0.0;
		double clipped = windowStart - first;
		if (index == first) return 1.0 - clipped;
		return index == first + count ? clipped : 1.0;
	}
}
