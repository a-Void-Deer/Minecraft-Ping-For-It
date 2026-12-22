package nx.pingwheel.common.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import nx.pingwheel.common.resource.LanguageUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Vector2i;
import org.joml.Vector2ic;

import java.util.List;

import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;

/** One opening of a choice list. Browsing the snapshot never edits the bound value. */
@NotNullByDefault
final class SettingsDropdownMenu<T> implements ClientTooltipPositioner {
	private static final int ROW_HEIGHT = 18;
	private static final int SCROLLBAR_WIDTH = 6;
	private static final int TOOLTIP_MARGIN = TooltipRenderUtil.PADDING_LEFT + 1; // Include the outer frame.
	private static final ResourceLocation TRACK = ResourceLocation.withDefaultNamespace("widget/scroller_background");
	private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
	private static final Component USAGE = CommonComponents.joinForNarration(
		Component.translatable("narration.selection.usage"), LanguageUtils.settings("dropdown.usage").get());

	private final SettingsDropdownButton<T> owner;
	private final @Unmodifiable List<T> values;
	private final T openedValue;
	private final ScreenRectangle bounds;
	private final ScreenRectangle items;
	private final int visibleRows;
	private final int maxFirst;
	private final int scrollbarWidth;
	private final int thumbHeight;
	private @Nullable Double dragOriginY;
	private @NotNull Tooltip tooltip;
	private int first;
	private int highlighted = -1;
	private boolean closed;

	static <T> @Nullable SettingsDropdownMenu<T> open(SettingsDropdownButton<T> owner, int viewportTop, int viewportBottom) {
		// Match SettingsOptionsList.hasUsableViewport even when the scrollbar has to narrow.
		if (owner.getWidth() <= 8 || viewportBottom - viewportTop < ROW_HEIGHT + 2
			|| owner.getHeight() <= 0 || owner.getY() >= viewportBottom || owner.getBottom() <= viewportTop) return null;
		final @Unmodifiable List<T> values = List.copyOf(owner.choice().choicesOnOpen().get());
		if (values.isEmpty()) return null;

		// If neither side fits one framed row, overlap only as much of the button as necessary.
		int below = viewportBottom - owner.getBottom();
		int above = owner.getY() - viewportTop;
		int rows = Math.clamp((Math.max(below, above) - 2) / ROW_HEIGHT, 1, values.size());
		int height = rows * ROW_HEIGHT + 2;
		int top = below >= height || below >= above
			? Math.min(owner.getBottom(), viewportBottom - height) : Math.max(owner.getY() - height, viewportTop);
		return new SettingsDropdownMenu<>(owner, values, new ScreenRectangle(owner.getX(), top, owner.getWidth(), height));
	}

	private SettingsDropdownMenu(SettingsDropdownButton<T> owner, @Unmodifiable List<T> values, ScreenRectangle bounds) {
		this.owner = owner;
		this.values = values;
		this.openedValue = owner.choice().current().get();
		this.bounds = bounds;
		this.visibleRows = (bounds.height() - 2) / ROW_HEIGHT;
		this.maxFirst = values.size() - this.visibleRows;
		this.scrollbarWidth = this.maxFirst > 0 ? Math.min(SCROLLBAR_WIDTH, bounds.width() / 4) : 0;
		this.items = new ScreenRectangle(bounds.left() + 1, bounds.top() + 1,
			bounds.width() - 2 - this.scrollbarWidth, bounds.height() - 2);
		this.thumbHeight = Math.max(4, this.items.height() * this.visibleRows / values.size());
		this.highlight(Math.max(0, values.indexOf(this.openedValue)));
		this.first = Math.clamp(this.highlighted - this.visibleRows / 2, 0, this.maxFirst);
	}

	SettingsDropdownButton<T> owner() {
		return this.owner;
	}

	@Unmodifiable List<T> values() {
		return this.values;
	}

	T highlighted() {
		return this.values.get(this.highlighted);
	}

	ScreenRectangle bounds() {
		return this.bounds;
	}

	private void highlight(int index) {
		if (index == this.highlighted) return;
		this.highlighted = index;
		this.tooltip = this.owner.choice().valueTooltip().apply(this.highlighted());
	}

	private int indexAt(double x, double y) {
		if (x >= this.items.left() && x < this.items.right() && y >= this.items.top() && y < this.items.bottom()) {
			return this.first + (int) (y - this.items.top()) / ROW_HEIGHT;
		}
		return -1;
	}

	void mouseMoved(double x, double y) {
		// Only actual motion, not the cursor position in each render pass, takes over from the keyboard.
		if (this.closed || this.dragOriginY != null) return;
		int index = this.indexAt(x, y);
		if (index >= 0) this.highlight(index);
	}

	void move(int delta) {
		if (this.closed) return;
		this.highlight(Math.clamp(this.highlighted + delta, 0, this.values.size() - 1));
		this.first = Math.clamp(this.first, this.highlighted - this.visibleRows + 1, this.highlighted);
	}

	void scroll(double amount) {
		if (this.closed || this.dragOriginY != null) return;
		this.scrollTo(this.first - (int) Math.signum(amount));
	}

	private void scrollTo(long target) {
		int next = Math.clamp(target, 0, this.maxFirst);
		this.highlight(this.highlighted + (next - this.first));
		this.first = next;
	}

	private double thumbOffset() {
		return (double) this.first * (this.items.height() - this.thumbHeight) / this.maxFirst;
	}

	/** Consume the frame and scrollbar without dismissing the menu or activating a row. */
	boolean beginScroll(double mouseX, double mouseY, int button) {
		if (this.closed || mouseX < this.bounds.left() || mouseX >= this.bounds.right()
			|| mouseY < this.bounds.top() || mouseY >= this.bounds.bottom() || this.indexAt(mouseX, mouseY) >= 0) return false;
		if (button == GLFW_MOUSE_BUTTON_LEFT && mouseX >= this.items.right() && mouseX < this.bounds.right() - 1
			&& mouseY >= this.items.top() && mouseY < this.items.bottom()) {
			double offset = this.thumbOffset();
			int top = this.items.top() + (int) offset;
			// Preserve the fractional offset on a grab, even when several rows share one pixel.
			this.dragOriginY = mouseY >= top && mouseY < top + this.thumbHeight
				? mouseY - offset : this.items.top() + this.thumbHeight / 2.0;
			this.dragScroll(mouseY, button);
		}
		return true;
	}

	void dragScroll(double mouseY, int button) {
		if (button != GLFW_MOUSE_BUTTON_LEFT || this.dragOriginY == null) return;
		double offset = mouseY - this.dragOriginY;
		this.scrollTo(Math.round(offset * this.maxFirst / (this.items.height() - this.thumbHeight)));
	}

	void endScroll(int button) {
		if (button == GLFW_MOUSE_BUTTON_LEFT) this.dragOriginY = null;
	}

	void click(double x, double y, int button) {
		this.finish(button == GLFW_MOUSE_BUTTON_LEFT ? this.indexAt(x, y) : -1);
	}

	void confirm() {
		this.finish(this.highlighted);
	}

	void close() {
		this.finish(-1);
	}

	private void finish(int index) {
		if (this.closed) return;
		this.closed = true;
		this.dragOriginY = null;
		this.owner.finish(this.openedValue, index < 0 ? null : this.values.get(index));
	}

	void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (this.closed) return;
		final @Nullable var client = Minecraft.getInstance();
		if (client == null || client.font == null) return;
		graphics.pose().pushPose();
		graphics.pose().translate(0.0F, 0.0F, 100.0F);
		graphics.fill(this.bounds.left(), this.bounds.top(), this.bounds.right(), this.bounds.bottom(), 0xFF101010);
		graphics.renderOutline(this.bounds.left(), this.bounds.top(), this.bounds.width(), this.bounds.height(), 0xFF555555);
		for (int offset = 0; offset < this.visibleRows; offset++) {
			int index = this.first + offset;
			T value = this.values.get(index);
			var row = new ScreenRectangle(this.items.left(), this.items.top() + offset * ROW_HEIGHT,
				this.items.width(), ROW_HEIGHT);
			if (index == this.highlighted) {
				graphics.fill(row.left(), row.top(), row.right(), row.bottom(), 0xFF404040);
				final @Nullable var screen = client.screen;
				final @Nullable var input = client.getLastInputType();
				if (this.dragOriginY == null && screen != null
					&& (row.containsPoint(mouseX, mouseY) || input != null && input.isKeyboard())) {
					screen.setTooltipForNextRenderPass(this.tooltip, this, true);
				}
			}
			if (value.equals(this.openedValue)) {
				graphics.renderOutline(row.left(), row.top(), row.width(), row.height(), 0xFFFFFFFF);
			}
			this.owner.renderValue(graphics, client.font, value, row);
		}
		if (this.maxFirst > 0) {
			graphics.blitSprite(TRACK, this.items.right(), this.items.top(), this.scrollbarWidth, this.items.height());
			graphics.blitSprite(SCROLLER, this.items.right(), this.items.top() + (int) this.thumbOffset(),
				this.scrollbarWidth, this.thumbHeight);
		}
		graphics.pose().popPose();
	}

	/** Keep the native tooltip's entire frame clear of the list, not just the highlighted row. */
	@Override
	public Vector2ic positionTooltip(int screenWidth, int screenHeight, int mouseX, int mouseY,
		int tooltipWidth, int tooltipHeight) {
		int maxX = Math.max(TOOLTIP_MARGIN, screenWidth - tooltipWidth - TOOLTIP_MARGIN);
		int maxY = Math.max(TOOLTIP_MARGIN, screenHeight - tooltipHeight - TOOLTIP_MARGIN);
		int rowTop = this.items.top() + (this.highlighted - this.first) * ROW_HEIGHT;
		int y = Math.clamp(rowTop, TOOLTIP_MARGIN, maxY);
		int right = this.bounds.right() + TOOLTIP_MARGIN;
		int left = this.bounds.left() - tooltipWidth - TOOLTIP_MARGIN;
		if (right <= maxX) return new Vector2i(right, y);
		if (left >= TOOLTIP_MARGIN) return new Vector2i(left, y);

		int x = Math.clamp(this.bounds.left() + TOOLTIP_MARGIN, TOOLTIP_MARGIN, maxX);
		int below = this.bounds.bottom() + TOOLTIP_MARGIN;
		int above = this.bounds.top() - tooltipHeight - TOOLTIP_MARGIN;
		if (below <= maxY) return new Vector2i(x, below);
		if (above >= TOOLTIP_MARGIN) return new Vector2i(x, above);
		// No side fits. Keep as much of the highlighted row visible as possible.
		return new Vector2i(this.bounds.left() >= screenWidth - this.bounds.right() ? TOOLTIP_MARGIN : maxX,
			rowTop + ROW_HEIGHT / 2 < screenHeight / 2 ? maxY : TOOLTIP_MARGIN);
	}

	void updateNarration(NarrationElementOutput output) {
		if (this.closed) return;
		output.add(NarratedElementType.TITLE, this.owner.choice().caption().apply(this.highlighted()));
		output.add(NarratedElementType.POSITION, Component.translatable("narrator.position.list", this.highlighted + 1, this.values.size()));
		this.tooltip.updateNarration(output);
		output.add(NarratedElementType.USAGE, USAGE);
	}
}
