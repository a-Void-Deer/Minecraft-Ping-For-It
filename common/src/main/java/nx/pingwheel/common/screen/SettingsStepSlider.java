package nx.pingwheel.common.screen;

import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.network.chat.Component;
import nx.pingwheel.common.config.DirectionIndicatorRadiusScale;
import nx.pingwheel.common.config.MarkerScale;
import nx.pingwheel.common.resource.LanguageUtils;
import org.jetbrains.annotations.NotNullByDefault;

import java.math.BigDecimal;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;

/** A native stepped slider whose caption is supplied by a formatter and whose arrows cross one stop. */
@NotNullByDefault
final class SettingsStepSlider extends AbstractSliderButton {
	private final int min;
	private final int max;
	private final IntSupplier positionGetter;
	private final IntConsumer positionSetter;
	private final Supplier<Component> formatter;
	private final boolean snapToStop;
	private boolean adjusting;

	/** Continuous integer slider: each track position edits its exact value. */
	SettingsStepSlider(LanguageUtils label, int min, int max, IntSupplier getter, IntConsumer setter) {
		this(label, min, max, getter, setter, false,
			() -> label.get(LanguageUtils.UNIT_PIXELS.get(getter.getAsInt())));
	}

	static SettingsStepSlider crosshairRadius(LanguageUtils label, IntSupplier getter, IntConsumer setter) {
		return new SettingsStepSlider(label, 0, DirectionIndicatorRadiusScale.LAST_INDEX,
			() -> DirectionIndicatorRadiusScale.nearestIndex(getter.getAsInt()),
			index -> setter.accept(DirectionIndicatorRadiusScale.valueAt(index)), true,
			() -> label.get(LanguageUtils.UNIT_PIXELS.get(getter.getAsInt())));
	}

	/** Marker scales keep their exact stored multiplier; only the handle projects to the nearest stop. */
	static SettingsStepSlider markerScale(LanguageUtils label, Supplier<BigDecimal> getter,
		Consumer<BigDecimal> setter) {
		return new SettingsStepSlider(label, 0, MarkerScale.LAST_INDEX,
			() -> MarkerScale.nearestIndex(getter.get()),
			index -> setter.accept(MarkerScale.valueAt(index)), true,
			() -> label.get(LanguageUtils.UNIT_MULTIPLIER.get(OptionUtils.formatDecimal(getter.get()))));
	}

	private SettingsStepSlider(LanguageUtils label, int min, int max, IntSupplier positionGetter,
		IntConsumer positionSetter, boolean snapToStop, Supplier<Component> formatter) {
		super(0, 0, SettingsScreenLayout.LARGE_WIDGET_WIDTH, SettingsScreenLayout.ROW_HEIGHT,
			formatter.get(), fraction(min, max, positionGetter.getAsInt()));
		this.min = min;
		this.max = max;
		this.positionGetter = positionGetter;
		this.positionSetter = positionSetter;
		this.formatter = formatter;
		this.snapToStop = snapToStop;
		this.setTooltip(Tooltip.create(label.path("tooltip").get()));
	}

	@Override
	protected void updateMessage() {
		this.setMessage(this.formatter.get());
	}

	@Override
	protected void applyValue() {
		int selected = this.min + (int) Math.round(this.value * (this.max - this.min));
		// The exact stored value can differ from the editing stop that represents it.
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
