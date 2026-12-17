package nx.pingwheel.common.screen;

import org.jetbrains.annotations.NotNullByDefault;

/** Screen-space layout for the scrolling settings page and its fixed footer. */
@NotNullByDefault
public record SettingsScreenLayout(
	int listTop,
	int listBottom,
	int footerTop,
	int footerBottom,
	int resetX,
	int resetY,
	int doneX,
	int doneY
) {
	public static final int ROOT_HEADER_HEIGHT = 57;
	public static final int LEAF_HEADER_HEIGHT = 33;
	public static final int ROOT_FOOTER_HEIGHT = 70;
	public static final int LEAF_FOOTER_HEIGHT = 33;
	public static final int RESET_BUTTON_WIDTH = 100;
	public static final int RESET_BUTTON_HEIGHT = 20;
	public static final int PRIMARY_BUTTON_WIDTH = 200;
	public static final int PRIMARY_BUTTON_HEIGHT = 20;
	public static final int SMALL_WIDGET_WIDTH = 150;
	public static final int LARGE_WIDGET_WIDTH = 310;
	public static final int ROW_HEIGHT = 20;
	public static final int TITLE_BOTTOM_MARGIN = 4;
	public static final int COLUMN_GAP = 10;
	public static final int CONTENT_SIDE_SPACE = 12;
	public static final int WIDGET_TEXT_PADDING = 4;
	private static final int SCROLLBAR_WIDTH = 6;
	private static final int SCROLLBAR_GAP = 4;

	private static final int RESET_TOP_MARGIN = 2;

	/** Shared geometry for native widget bounds, list hit testing, and its scrollbar. */
	@NotNullByDefault
	public record Content(int left, int width, int scrollbarX) {
		public int halfWidth() {
			return Math.max(0, (width - COLUMN_GAP) / 2);
		}

		public boolean fitsHalfRow(int textWidth) {
			return width == LARGE_WIDGET_WIDTH
				&& textWidth <= halfWidth() - WIDGET_TEXT_PADDING;
		}

		public boolean fitsPair(int leftTextWidth, int rightTextWidth) {
			return fitsHalfRow(leftTextWidth) && fitsHalfRow(rightTextWidth);
		}
	}

	public static Content contentFor(int screenWidth) {
		int safeWidth = Math.max(0, screenWidth);
		int contentWidth = Math.min(LARGE_WIDGET_WIDTH, Math.max(0, safeWidth - CONTENT_SIDE_SPACE * 2));
		contentWidth -= contentWidth % 2;
		int left = safeWidth / 2 - contentWidth / 2;
		int scrollbar = Math.min(left + contentWidth + SCROLLBAR_GAP, Math.max(0, safeWidth - SCROLLBAR_WIDTH));
		return new Content(left, contentWidth, scrollbar);
	}

	public static int buttonWidthFor(int screenWidth, int requestedWidth) {
		return Math.min(Math.max(0, screenWidth), Math.max(0, requestedWidth));
	}

	/**
	 * Reserves enough fixed-header height for the measured title block, keeping
	 * the established single-line header minimums on root and leaf pages.
	 */
	public static int headerHeightFor(boolean leafPage, int titleTop, int titleBlockHeight) {
		final int baseHeight = leafPage ? LEAF_HEADER_HEIGHT : ROOT_HEADER_HEIGHT;
		final int titleBottom = Math.max(0, titleTop)
			+ Math.max(0, titleBlockHeight)
			+ TITLE_BOTTOM_MARGIN;
		return Math.max(baseHeight, titleBottom);
	}

	/**
	 * Keeps the requested footer inside the area below the screen header.  The
	 * clamp also prevents a negative OptionsList viewport on unusually short
	 * screens.
	 */
	public static int footerHeightFor(int screenHeight, int headerHeight, boolean leafPage) {
		final int safeScreenHeight = Math.max(0, screenHeight);
		final int safeHeaderHeight = clamp(headerHeight, 0, safeScreenHeight);
		final int requestedHeight = leafPage ? LEAF_FOOTER_HEIGHT : ROOT_FOOTER_HEIGHT;
		return Math.min(requestedHeight, safeScreenHeight - safeHeaderHeight);
	}

	/**
	 * Calculates both sides of the OptionsList/footer boundary and the footer
	 * action positions.  Done is centered in the footer by vanilla's
	 * HeaderAndFooterLayout; Reset is kept in a separate row above it.
	 */
	public static SettingsScreenLayout calculate(int screenWidth, int screenHeight, int headerHeight, int footerHeight) {
		final int safeScreenWidth = Math.max(0, screenWidth);
		final int safeScreenHeight = Math.max(0, screenHeight);
		final int safeHeaderHeight = clamp(headerHeight, 0, safeScreenHeight);
		final int safeFooterHeight = Math.min(
			Math.max(0, footerHeight),
			safeScreenHeight - safeHeaderHeight);
		final int footerTop = safeScreenHeight - safeFooterHeight;
		final int footerBottom = safeScreenHeight;
		final int listTop = safeHeaderHeight;
		final int listBottom = Math.max(listTop, footerTop);
		final int resetX = (safeScreenWidth - buttonWidthFor(safeScreenWidth, RESET_BUTTON_WIDTH)) / 2;
		final int resetY = clamp(
			footerTop + RESET_TOP_MARGIN,
			footerTop,
			Math.max(footerTop, footerBottom - RESET_BUTTON_HEIGHT));
		final int doneX = (safeScreenWidth - buttonWidthFor(safeScreenWidth, PRIMARY_BUTTON_WIDTH)) / 2;
		final int doneY = clamp(
			footerTop + Math.max(0, (safeFooterHeight - PRIMARY_BUTTON_HEIGHT) / 2),
			footerTop,
			Math.max(footerTop, footerBottom - PRIMARY_BUTTON_HEIGHT));

		return new SettingsScreenLayout(
			listTop,
			listBottom,
			footerTop,
			footerBottom,
			resetX,
			resetY,
			doneX,
			doneY);
	}

	private static int clamp(int value, int minimum, int maximum) {
		return Math.max(minimum, Math.min(value, maximum));
	}
}
