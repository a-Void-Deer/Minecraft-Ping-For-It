package nx.pingwheel.common.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** The native button keeps focus, sound, narration and help; the screen owns the popup. */
@NotNullByDefault
final class SettingsDropdownButton<T> extends Button {
	static final int ICON_WIDTH = 18;
	private static final ResourceLocation DOWN = ResourceLocation.withDefaultNamespace("statistics/sort_down");
	private static final ResourceLocation UP = ResourceLocation.withDefaultNamespace("statistics/sort_up");

	private final @NotNull SettingsChoice<@NotNull T> choice;
	private final @NotNull Consumer<@NotNull SettingsDropdownButton<?>> opener;
	private boolean expanded;

	SettingsDropdownButton(@NotNull SettingsChoice<@NotNull T> choice,
		@NotNull Consumer<@NotNull SettingsDropdownButton<?>> opener) {
		super(0, 0, SettingsScreenLayout.LARGE_WIDGET_WIDTH, SettingsScreenLayout.ROW_HEIGHT,
			Component.empty(), ignored -> {}, DEFAULT_NARRATION);
		this.choice = choice;
		this.opener = opener;
		this.setTooltip(choice.settingTooltip());
		this.refresh(choice.current().get());
	}

	@NotNull SettingsChoice<@NotNull T> choice() {
		return this.choice;
	}

	@Override
	public void onPress() {
		if (this.isActive() && !this.expanded) this.opener.accept(this);
	}

	@Nullable SettingsDropdownMenu<T> open(int viewportTop, int viewportBottom) {
		if (!this.isActive() || this.expanded) return null;
		final @Nullable var menu = SettingsDropdownMenu.open(this, viewportTop, viewportBottom);
		this.expanded = menu != null;
		return menu;
	}

	void finish(T openedValue, @Nullable T selection) {
		this.expanded = false;
		if (selection == null || !this.isActive()) return;
		T current = this.choice.current().get();
		if (!current.equals(openedValue)) {
			this.refresh(current);
		} else if (!current.equals(selection)) {
			this.choice.select().accept(selection);
			this.refresh(this.choice.current().get());
		}
	}

	private void refresh(@NotNull T value) {
		this.setMessage(this.choice.caption().apply(value));
	}

	@Override
	public void renderString(GuiGraphics graphics, Font font, int color) {
		int size = Math.min(ICON_WIDTH, this.getWidth() / 2);
		int iconX = this.getRight() - TEXT_MARGIN - size;
		if (iconX > this.getX() + TEXT_MARGIN) {
			renderScrollingString(graphics, font, this.getMessage(), this.getX() + this.getWidth() / 2,
				this.getX() + TEXT_MARGIN, this.getY(), iconX, this.getBottom(), color);
		}
		if (size > 0) {
			graphics.blitSprite(this.expanded ? UP : DOWN, iconX, this.getY() + (this.getHeight() - size) / 2, size, size);
		}
	}

	void renderValue(GuiGraphics graphics, Font font, T value, ScreenRectangle row) {
		renderScrollingString(graphics, font, this.choice.valueText().apply(value),
			row.left() + TEXT_MARGIN, row.top(), row.right() - TEXT_MARGIN, row.bottom(), 0xFFFFFFFF);
	}
}
