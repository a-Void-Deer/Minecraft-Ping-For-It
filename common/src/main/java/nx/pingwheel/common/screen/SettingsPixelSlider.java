package nx.pingwheel.common.screen;

import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.CommonInputs;
import nx.pingwheel.common.config.DirectionIndicatorRadiusScale;
import nx.pingwheel.common.resource.LanguageUtils;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;

/** A native pixel-valued slider whose arrows advance one editing stop, independent of its width. */
@NotNullByDefault
final class SettingsPixelSlider extends AbstractSliderButton {
	private final LanguageUtils label;
	private final int min;
	private final int max;
	private final IntSupplier pixelGetter;
	private final IntSupplier positionGetter;
	private final IntConsumer positionSetter;
	private final boolean snapToStop;
	private boolean adjusting;

	SettingsPixelSlider(LanguageUtils label, int min, int max, IntSupplier getter, IntConsumer setter) {
		this(label, min, max, getter, getter, setter, false);
	}

	static SettingsPixelSlider crosshairRadius(LanguageUtils label, IntSupplier getter, IntConsumer setter) {
		return new SettingsPixelSlider(label, 0, DirectionIndicatorRadiusScale.LAST_INDEX, getter,
			() -> DirectionIndicatorRadiusScale.nearestIndex(getter.getAsInt()),
			index -> setter.accept(DirectionIndicatorRadiusScale.valueAt(index)), true);
	}

	private SettingsPixelSlider(LanguageUtils label, int min, int max, IntSupplier pixelGetter,
		IntSupplier positionGetter, IntConsumer positionSetter, boolean snapToStop) {
		super(0, 0, SettingsScreenLayout.LARGE_WIDGET_WIDTH, SettingsScreenLayout.ROW_HEIGHT,
			label.get(LanguageUtils.UNIT_PIXELS.get(pixelGetter.getAsInt())), fraction(min, max, positionGetter.getAsInt()));
		this.label = label;
		this.min = min;
		this.max = max;
		this.pixelGetter = pixelGetter;
		this.positionGetter = positionGetter;
		this.positionSetter = positionSetter;
		this.snapToStop = snapToStop;
		this.setTooltip(Tooltip.create(label.path("tooltip").get()));
	}

	@Override
	protected void updateMessage() {
		this.setMessage(this.label.get(LanguageUtils.UNIT_PIXELS.get(this.pixelGetter.getAsInt())));
	}

	@Override
	protected void applyValue() {
		int selected = this.min + (int) Math.round(this.value * (this.max - this.min));
		// The exact stored pixels can differ from the editing stop that represents them.
		if (selected != this.currentPosition()) this.positionSetter.accept(selected);
		if (this.snapToStop) this.value = fraction(this.min, this.max, selected);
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
		int next = this.currentPosition() + (keyCode == GLFW_KEY_LEFT ? -1 : 1);
		this.value = fraction(this.min, this.max, next);
		this.applyValue();
		this.updateMessage();
		return true;
	}

	private int currentPosition() {
		return Math.clamp(this.positionGetter.getAsInt(), this.min, this.max);
	}

	private static double fraction(int min, int max, int position) {
		return (Math.clamp(position, min, max) - min) / (double) (max - min);
	}
}
