package nx.pingwheel.common.screen;

import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.CommonInputs;
import nx.pingwheel.common.resource.LanguageUtils;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;

/** A native slider whose arrows advance one GUI pixel, not one track pixel. */
@NotNullByDefault
final class SettingsPixelSlider extends AbstractSliderButton {
	private final LanguageUtils label;
	private final int min;
	private final int max;
	private final IntSupplier getter;
	private final IntConsumer setter;
	private boolean adjusting;

	SettingsPixelSlider(LanguageUtils label, int min, int max, IntSupplier getter, IntConsumer setter) {
		super(0, 0, SettingsScreenLayout.LARGE_WIDGET_WIDTH, SettingsScreenLayout.ROW_HEIGHT,
			label.get(LanguageUtils.UNIT_PIXELS.get(getter.getAsInt())), fraction(min, max, getter.getAsInt()));
		this.label = label;
		this.min = min;
		this.max = max;
		this.getter = getter;
		this.setter = setter;
		this.setTooltip(Tooltip.create(label.path("tooltip").get()));
	}

	@Override
	protected void updateMessage() {
		this.setMessage(this.label.get(LanguageUtils.UNIT_PIXELS.get(this.getter.getAsInt())));
	}

	@Override
	protected void applyValue() {
		int selected = this.min + (int) Math.round(this.value * (this.max - this.min));
		int stored = this.getter.getAsInt();
		if (selected != Math.clamp(stored, this.min, this.max)) this.setter.accept(selected);
	}

	@Override
	public void setFocused(boolean focused) {
		super.setFocused(focused);
		if (!focused) {
			this.adjusting = false;
		} else {
			InputType input = Minecraft.getInstance().getLastInputType();
			if (input.isMouse() || input == InputType.KEYBOARD_TAB) this.adjusting = true;
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (!this.active || !this.visible) return false;
		if (CommonInputs.selected(keyCode)) {
			// Keep the native focus/adjustment visuals in sync with our key handling.
			super.keyPressed(keyCode, scanCode, modifiers);
			this.adjusting = !this.adjusting;
			return true;
		}
		if (!this.adjusting || (keyCode != GLFW_KEY_LEFT && keyCode != GLFW_KEY_RIGHT)) return false;
		int current = Math.clamp(this.getter.getAsInt(), this.min, this.max);
		int next = current + (keyCode == GLFW_KEY_LEFT ? -1 : 1);
		this.value = fraction(this.min, this.max, next);
		this.applyValue();
		this.updateMessage();
		return true;
	}

	private static double fraction(int min, int max, int pixels) {
		return (Math.clamp(pixels, min, max) - min) / (double) (max - min);
	}
}
