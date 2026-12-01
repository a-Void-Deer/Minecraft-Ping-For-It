package nx.pingwheel.common.screen;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stepped option sliders place an off-stop or out-of-range stored value on the
 * nearest handle stop without replacing the labelled and written value.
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
			ignored -> Component.literal("Wheel Opacity: " + opacity.get() + "%"),
			null, opacity::get, opacity::set);
		var opacitySlider = (AbstractSliderButton) opacityOption.createButton(options, 0, 0, 310);
		assertEquals(1.5 / 21.0, sliderValue(opacitySlider), 1.0E-9,
			"4% must sit on the 5% stop, not the 0% stop");
		assertEquals("Wheel Opacity: 4%", opacitySlider.getMessage().getString(),
			"the label keeps the stored percentage instead of the handle stop");
		assertEquals(4, opacity.get());

		var distance = new AtomicInteger(4096);
		var distanceOption = OptionUtils.ofInt("test.ping_distance", 0, 2048, 16,
			ignored -> Component.literal("Ping Distance: " + distance.get() + "m"),
			null, distance::get, distance::set);
		var distanceSlider = (AbstractSliderButton) distanceOption.createButton(options, 0, 0, 310);
		assertEquals(1.0, sliderValue(distanceSlider), 1.0E-9,
			"a value beyond the 2048 UI maximum clamps only the handle to the right endpoint");
		assertEquals("Ping Distance: 4096m", distanceSlider.getMessage().getString());
		assertEquals(4096, distance.get());

		var midpoint = new AtomicInteger(8);
		var midpointOption = OptionUtils.ofInt("test.ping_distance_midpoint", 0, 2048, 16,
			ignored -> Component.literal("Ping Distance: " + midpoint.get() + "m"),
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
			ignored -> Component.literal("Wheel Opacity: " + opacity.get() + "%"),
			null, opacity::get, opacity::set);
		var slider = (AbstractSliderButton) option.createButton(options, 0, 0, 310);

		withMinecraft(() -> clickAtStop(slider, 5.5 / 21.0));

		assertEquals(25, opacity.get(), "selecting another stop still writes that stop");
		assertEquals(5.5 / 21.0, sliderValue(slider), 1.0E-9);
		assertEquals("Wheel Opacity: 25%", slider.getMessage().getString());
		assertEquals(1, options.saves, "one explicit slider edit saves once");
	}

	@Test
	void offStopFloatHandleUsesTheNearestStopAndTheCodecCarriesActualValues() throws Exception {
		var options = allocate(RecordingOptions.class);
		var stored = new AtomicReference<>(1.4F);
		var option = OptionUtils.ofFloat("test.sensitivity", 0.0F, 20.0F, 0.25F,
			ignored -> Component.literal("Sensitivity: " + stored.get()),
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
