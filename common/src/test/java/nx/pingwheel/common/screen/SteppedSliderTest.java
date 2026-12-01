package nx.pingwheel.common.screen;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;

/**
 * Stepped option sliders place an off-stop or out-of-range stored value on the
 * nearest handle stop without replacing the labelled and written value. Only
 * integer stepped controls keep that off-stop value during same-stop keyboard
 * input; float sliders have no such guarantee.
 */
@NotNullByDefault
@ResourceLock("minecraft.client")
class SteppedSliderTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void offStopAndOverLimitIntegersKeepTheirValueWhileTheHandleProjectsToTheNearestStop() throws Exception {
		var options = allocate(RecordingOptions.class);

		var opacity = new AtomicInteger(4);
		var opacityOption = OptionUtils.ofInt("test.wheel_opacity", 0, 100, 5,
			value -> Component.literal("Wheel Opacity: " + value + "%"),
			null, opacity::get, opacity::set);
		var opacitySlider = (AbstractSliderButton) opacityOption.createButton(options, 0, 0, 310);
		assertEquals(1.5 / 21.0, sliderValue(opacitySlider), 1.0E-9,
			"4% must sit on the 5% stop, not the 0% stop");
		assertEquals("Wheel Opacity: 4%", opacitySlider.getMessage().getString(),
			"the label keeps the stored percentage instead of the handle stop");
		assertEquals(4, opacity.get());

		var distance = new AtomicInteger(4096);
		var distanceOption = OptionUtils.ofInt("test.ping_distance", 0, 2048, 16,
			value -> Component.literal("Ping Distance: " + value + "m"),
			null, distance::get, distance::set);
		var distanceSlider = (AbstractSliderButton) distanceOption.createButton(options, 0, 0, 310);
		assertEquals(1.0, sliderValue(distanceSlider), 1.0E-9,
			"a value beyond the 2048 UI maximum clamps only the handle to the right endpoint");
		assertEquals("Ping Distance: 4096m", distanceSlider.getMessage().getString());
		assertEquals(4096, distance.get());

		var midpoint = new AtomicInteger(8);
		var midpointOption = OptionUtils.ofInt("test.ping_distance_midpoint", 0, 2048, 16,
			value -> Component.literal("Ping Distance: " + value + "m"),
			null, midpoint::get, midpoint::set);
		var midpointSlider = (AbstractSliderButton) midpointOption.createButton(options, 0, 0, 310);
		assertEquals(1.5 / 129.0, sliderValue(midpointSlider), 1.0E-9,
			"the 8 m midpoint between the 0 m and 16 m stops rounds to the higher stop");
		assertEquals("Ping Distance: 8m", midpointSlider.getMessage().getString());
		assertEquals(8, midpoint.get());

		assertEquals(0, options.saves, "constructing the sliders must not save or edit a value");
	}

	@Test
	void movingTheHandleStillWritesTheSelectedStop() throws Exception {
		var options = allocate(RecordingOptions.class);
		var opacity = new AtomicInteger(4);
		var option = OptionUtils.ofInt("test.wheel_opacity", 0, 100, 5,
			value -> Component.literal("Wheel Opacity: " + value + "%"),
			null, opacity::get, opacity::set);
		var slider = (AbstractSliderButton) option.createButton(options, 0, 0, 310);

		withMinecraft(() -> clickAtStop(slider, 5.5 / 21.0));

		assertEquals(25, opacity.get(), "selecting another stop still writes that stop");
		assertEquals(5.5 / 21.0, sliderValue(slider), 1.0E-9);
		assertEquals("Wheel Opacity: 25%", slider.getMessage().getString());
		assertEquals(1, options.saves, "one explicit slider edit saves once");
	}

	@Test
	void sameStopKeyboardInputKeepsTheOffStopValueUntilAStopIsCrossed() throws Exception {
		var fixture = new IntegerSliderFixture(4);
		var slider = fixture.slider;

		assertEquals(1.5 / 21.0, sliderValue(slider), 1.0E-9, "4% must start on the 5% stop");
		fixture.assertState(4, 0, 0, "constructing the slider must not edit or save");
		assertTrue(fixture.notifications.isEmpty(), "constructing the slider must not notify the host");

		withMinecraft(() -> {
			// KeyboardHandler marks a Tab focus before the screen transfers it to the widget.
			Minecraft.getInstance().setLastInputType(InputType.KEYBOARD_TAB);
			slider.setFocused(true);
			assertTrue(slider.isFocused(), "the native slider must hold keyboard focus");

			assertTrue(slider.keyPressed(GLFW_KEY_LEFT, 0, 0), "the focused slider must consume Left");
			fixture.assertState(4, 0, 0, "Left within the occupied 5% stop must not replace 4%");
			assertTrue(fixture.notifications.isEmpty(), "a same-stop move must not notify the host");

			fixture.pressUntilStopChanges(GLFW_KEY_LEFT);
			fixture.assertState(0, 1, 1, "crossing into the 0% stop must write and save exactly once");
			assertEquals(List.of(0), fixture.notifications, "the host must see the entered 0% stop");

			fixture.pressUntilStopChanges(GLFW_KEY_RIGHT);
			fixture.assertState(5, 2, 2, "crossing back into the 5% stop must write and save exactly once");
			assertEquals(List.of(0, 5), fixture.notifications, "the host must see only the entered stops");

			assertTrue(slider.keyPressed(GLFW_KEY_RIGHT, 0, 0));
			assertTrue(slider.keyPressed(GLFW_KEY_LEFT, 0, 0));
			fixture.assertState(5, 2, 2, "same-stop input after returning must keep 5% and must not resurrect 4%");
			assertEquals(List.of(0, 5), fixture.notifications, "same-stop input after returning must not notify again");
		});
	}

	@Test
	void directSetStillAppliesTheOccupiedStopWithoutWidgetCallbacks() throws Exception {
		var fixture = new IntegerSliderFixture(4);

		assertEquals(4, fixture.model.get(), "the guard starts from an off-stop stored 4%");
		assertEquals(4, fixture.option.get().intValue(), "the guard starts from an off-stop OptionInstance 4%");

		withMinecraft(() -> fixture.option.set(5));

		assertEquals(5, fixture.model.get(), "a direct set must still write the exact occupied stop");
		assertEquals(5, fixture.option.get().intValue(), "a direct set must still update the OptionInstance value");
		assertEquals(1, fixture.setterCalls.get(), "a direct set must still run the option's own update setter");
		assertEquals(0, fixture.options.saves, "a direct set must not perform the widget's host save");
		assertTrue(fixture.notifications.isEmpty(), "a direct set must not emit a widget change notification");
		assertEquals(97, fixture.option.codec().parse(JsonOps.INSTANCE, new JsonPrimitive(97)).getOrThrow().intValue(),
			"the codec must keep the real 0..100 domain, not the internal 0..20 stop indices");
	}

	@Test
	void offStopFloatHandleUsesTheNearestStopAndTheCodecCarriesActualValues() throws Exception {
		var options = allocate(RecordingOptions.class);
		var stored = new AtomicReference<>(1.4F);
		var option = OptionUtils.ofFloat("test.sensitivity", 0.0F, 20.0F, 0.25F,
			value -> Component.literal("Sensitivity: " + value),
			null, stored::get, stored::set);
		var slider = (AbstractSliderButton) option.createButton(options, 0, 0, 310);

		// The 0.25 steps over 0..20 form 81 stops; 1.4 is nearest the sixth non-zero stop.
		assertEquals(6.5 / 81.0, sliderValue(slider), 1.0E-9);
		assertEquals("Sensitivity: 1.4", slider.getMessage().getString());
		assertEquals(1.4F, stored.get().floatValue());
		assertEquals(1.4F, option.get().floatValue());

		var encoded = option.codec().encodeStart(JsonOps.INSTANCE, 1.4F).getOrThrow();
		assertEquals(1.4F, encoded.getAsFloat());
		assertEquals(1.4F, option.codec().parse(JsonOps.INSTANCE, encoded).getOrThrow());
		assertTrue(option.codec().parse(JsonOps.INSTANCE, new JsonPrimitive(20.5F)).error().isPresent(),
			"the codec range is the actual 0..20 value range, not the internal stop indices");
		assertEquals(0, options.saves);
	}

	@Test
	void fullIntegerRangeDoesNotOverflowTheHandleProjection() throws Exception {
		var options = allocate(RecordingOptions.class);
		var high = OptionUtils.ofInt("test.maximum", Integer.MIN_VALUE, Integer.MAX_VALUE, 2,
			ignored -> Component.empty(), null, () -> Integer.MAX_VALUE, ignored -> {});
		var highSlider = (AbstractSliderButton) high.createButton(options, 0, 0, 310);
		assertEquals(1.0, sliderValue(highSlider), 1.0E-9);

		var low = OptionUtils.ofInt("test.minimum", Integer.MIN_VALUE, Integer.MAX_VALUE, 2,
			ignored -> Component.empty(), null, () -> Integer.MIN_VALUE, ignored -> {});
		var lowSlider = (AbstractSliderButton) low.createButton(options, 0, 0, 310);
		assertEquals(0.0, sliderValue(lowSlider), 1.0E-9);
	}

	private static void clickAtStop(AbstractSliderButton slider, double fraction) {
		slider.onClick(
			slider.getX() + 4.0 + fraction * (slider.getWidth() - 8.0),
			slider.getY() + slider.getHeight() / 2.0);
	}

	private static double sliderValue(AbstractSliderButton slider) throws ReflectiveOperationException {
		var value = AbstractSliderButton.class.getDeclaredField("value");
		value.setAccessible(true);
		return value.getDouble(slider);
	}

	private static void withMinecraft(CheckedRunnable check) throws Exception {
		var client = allocate(Minecraft.class);
		setField(Minecraft.class, client, "running", true);
		var instanceField = Minecraft.class.getDeclaredField("instance");
		instanceField.setAccessible(true);
		@Nullable Object previousClient = instanceField.get(null);
		try {
			instanceField.set(null, client);
			check.run();
		} finally {
			instanceField.set(null, previousClient);
		}
	}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
		var unsafeField = unsafeClass.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		return type.cast(unsafeClass.getMethod("allocateInstance", Class.class).invoke(unsafeField.get(null), type));
	}

	private static void setField(Class<?> owner, Object instance, String name, Object value) throws ReflectiveOperationException {
		var field = owner.getDeclaredField(name);
		field.setAccessible(true);
		field.set(instance, value);
	}

	@NotNullByDefault
	@FunctionalInterface
	private interface CheckedRunnable {
		void run() throws Exception;
	}

	@NotNullByDefault
	private static final class IntegerSliderFixture {
		private final RecordingOptions options;
		private final AtomicInteger model;
		private final AtomicInteger setterCalls = new AtomicInteger();
		private final List<Integer> notifications = new ArrayList<>();
		private final OptionInstance<Integer> option;
		private final AbstractSliderButton slider;

		private IntegerSliderFixture(int initialValue) throws ReflectiveOperationException {
			this.options = allocate(RecordingOptions.class);
			this.model = new AtomicInteger(initialValue);
			this.option = OptionUtils.ofInt("test.wheel_opacity", 0, 100, 5,
				IntegerSliderFixture::opacityLabel, null, this.model::get, this::writeModel);
			this.slider = (AbstractSliderButton) this.option.createButton(this.options, 0, 0, 310,
				this.notifications::add);
		}

		private static Component opacityLabel(int value) {
			return Component.literal("Wheel Opacity: " + value + "%");
		}

		private void writeModel(int value) {
			this.setterCalls.incrementAndGet();
			this.model.set(value);
		}

		private void assertState(int expectedValue, int expectedSetterCalls, int expectedSaves, String message) {
			assertEquals(expectedValue, this.model.get(), message + ": backing model");
			assertEquals(expectedValue, this.option.get().intValue(), message + ": OptionInstance value");
			assertEquals("Wheel Opacity: " + expectedValue + "%", this.slider.getMessage().getString(),
				message + ": caption");
			assertEquals(expectedSetterCalls, this.setterCalls.get(), message + ": option setter calls");
			assertEquals(expectedSaves, this.options.saves, message + ": host saves");
		}

		private void pressUntilStopChanges(int key) {
			int before = this.model.get();
			for (int press = 0; press < this.slider.getWidth() && this.model.get() == before; press++) {
				assertTrue(this.slider.keyPressed(key, 0, 0));
			}
		}
	}

	@NotNullByDefault
	private static final class RecordingOptions extends Options {
		private int saves;

		private RecordingOptions() {
			super(null, new File("."));
			throw new AssertionError("allocate without the native Options lifecycle");
		}

		@Override
		public void save() {
			this.saves++;
		}
	}
}
