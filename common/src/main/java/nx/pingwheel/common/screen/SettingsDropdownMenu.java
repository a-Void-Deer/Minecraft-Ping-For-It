package nx.pingwheel.common.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import nx.pingwheel.common.resource.LanguageUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;

/** One opening of a choice list. Browsing the snapshot never edits the bound value. */
@NotNullByDefault
final class SettingsDropdownMenu<T> {
	private static final int ROW_HEIGHT = 18;
	private static final int SCROLLBAR_WIDTH = 6;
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
	private final WidgetTooltipHolder tooltip = new WidgetTooltipHolder();
	private int first;
	private int highlighted = -1;
	private boolean closed;

	static <T> @Nullable SettingsDropdownMenu<T> open(SettingsDropdownButton<T> owner, int viewportTop, int viewportBottom) {
		if (owner.getWidth() <= 2 + SCROLLBAR_WIDTH + SettingsScreenLayout.WIDGET_TEXT_PADDING
			|| owner.getY() >= viewportBottom || owner.getBottom() <= viewportTop) return null;
		// Reserve the one-pixel frame and show only whole rows, never covering the anchor or footer.
		int below = (viewportBottom - owner.getBottom() - 2) / ROW_HEIGHT;
		int above = (owner.getY() - viewportTop - 2) / ROW_HEIGHT;
		int capacity = Math.max(below, above);
		if (capacity < 1) return null;

		final @Unmodifiable List<T> values = List.copyOf(owner.choice().choicesOnOpen().get());
		if (values.isEmpty()) return null;
		int rows = Math.min(capacity, values.size());
		int height = rows * ROW_HEIGHT + 2;
		int top = below >= rows ? owner.getBottom() : owner.getY() - height;
		return new SettingsDropdownMenu<>(owner, values, new ScreenRectangle(owner.getX(), top, owner.getWidth(), height));
	}

	private SettingsDropdownMenu(SettingsDropdownButton<T> owner, @Unmodifiable List<T> values, ScreenRectangle bounds) {
		this.owner = owner;
		this.values = values;
		this.openedValue = owner.choice().current().get();
		this.bounds = bounds;
		this.visibleRows = (bounds.height() - 2) / ROW_HEIGHT;
		int scrollbar = this.visibleRows < values.size() ? SCROLLBAR_WIDTH : 0;
		this.items = new ScreenRectangle(bounds.left() + 1, bounds.top() + 1, bounds.width() - 2 - scrollbar, bounds.height() - 2);
		this.highlight(Math.max(0, values.indexOf(this.openedValue)));
		this.first = Math.clamp(this.highlighted - this.visibleRows / 2, 0, values.size() - this.visibleRows);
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
		this.tooltip.set(this.owner.choice().tooltip().apply(this.highlighted()));
	}

	private int indexAt(double x, double y) {
		if (x >= this.items.left() && x < this.items.right() && y >= this.items.top() && y < this.items.bottom()) {
			return this.first + (int) (y - this.items.top()) / ROW_HEIGHT;
		}
		return -1;
	}

	void mouseMoved(double x, double y) {
		// Only actual motion, not the cursor position in each render pass, takes over from the keyboard.
		int index = this.indexAt(x, y);
		if (!this.closed && index >= 0) this.highlight(index);
	}

	void move(int delta) {
		if (this.closed) return;
		this.highlight(Math.clamp(this.highlighted + delta, 0, this.values.size() - 1));
		this.first = Math.clamp(this.first, this.highlighted - this.visibleRows + 1, this.highlighted);
	}

	void scroll(double amount) {
		if (this.closed) return;
		int next = Math.clamp(this.first - (int) Math.signum(amount), 0, this.values.size() - this.visibleRows);
		this.highlight(this.highlighted + (next - this.first));
		this.first = next;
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
		this.owner.finish(this.openedValue, index < 0 ? null : this.values.get(index));
	}

	void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (this.closed) return;
		graphics.pose().pushPose();
		graphics.pose().translate(0.0F, 0.0F, 100.0F);
		graphics.fill(this.bounds.left(), this.bounds.top(), this.bounds.right(), this.bounds.bottom(), 0xFF101010);
		graphics.renderOutline(this.bounds.left(), this.bounds.top(), this.bounds.width(), this.bounds.height(), 0xFF555555);
		for (int offset = 0; offset < this.visibleRows; offset++) {
			int index = this.first + offset;
			T value = this.values.get(index);
			var row = new ScreenRectangle(this.items.left(), this.items.top() + offset * ROW_HEIGHT, this.items.width(), ROW_HEIGHT);
			if (index == this.highlighted) {
				graphics.fill(row.left(), row.top(), row.right(), row.bottom(), 0xFF404040);
				this.tooltip.refreshTooltipForNextRenderPass(row.containsPoint(mouseX, mouseY), true, row);
			}
			if (value.equals(this.openedValue)) {
				graphics.renderOutline(row.left(), row.top(), row.width(), row.height(), 0xFFFFFFFF);
			}
			this.owner.renderValue(graphics, Minecraft.getInstance().font, value, row);
		}
		if (this.visibleRows < this.values.size()) this.renderScrollbar(graphics);
		graphics.pose().popPose();
	}

	private void renderScrollbar(GuiGraphics graphics) {
		int height = this.items.height();
		int thumb = Math.max(4, height * this.visibleRows / this.values.size());
		int offset = this.first * (height - thumb) / (this.values.size() - this.visibleRows);
		graphics.blitSprite(TRACK, this.items.right(), this.items.top(), SCROLLBAR_WIDTH, height);
		graphics.blitSprite(SCROLLER, this.items.right(), this.items.top() + offset, SCROLLBAR_WIDTH, thumb);
	}

	void updateNarration(NarrationElementOutput output) {
		if (this.closed) return;
		output.add(NarratedElementType.TITLE, this.owner.choice().caption().apply(this.highlighted()));
		output.add(NarratedElementType.POSITION, Component.translatable("narrator.position.list", this.highlighted + 1, this.values.size()));
		this.tooltip.updateNarration(output);
		output.add(NarratedElementType.USAGE, USAGE);
	}
}
