package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@NotNullByDefault
class InventoryWheelMotionTest {
	@ParameterizedTest
	@CsvSource({"0, 5", "100, 7", "300, 11"})
	void aFastBurstAndASingleCallbackAgreeWhileSpacedNotchesStayUnaccelerated(int percentage, int fastRows) {
		@NotNull InventoryWheelMotion wheel = new InventoryWheelMotion(BigDecimal.ONE, BigDecimal.valueOf(percentage));
		assertEquals(fastRows, wheel.displacement(5, 0));
		double fast = 0;
		for (int i = 0; i < 5; i++) fast += wheel.displacement(-1, i * 29);
		assertEquals(-fastRows, fast);
		for (int i = 1; i <= 5; i++) assertEquals(-1, wheel.displacement(-1, 116 + i * 120));
	}

	@Test void sameMillisecondFractionsCrossBothBendsAsOneAndExpireTogether() {
		@NotNull InventoryWheelMotion wheel = new InventoryWheelMotion(BigDecimal.ONE, BigDecimal.valueOf(100));
		assertEquals(0.5, wheel.displacement(0.5, 0));
		double split = 0;
		for (int i = 0; i < 600; i++) split += wheel.displacement(0.01, 1);
		assertEquals(9.5, split, 1e-12);
		assertEquals(2, wheel.displacement(1, 120), "the first half expired, not the six-row bucket");
		assertEquals(1.125, wheel.displacement(1, 121), "only the last notch remains");
	}

	@Test void aSlidingWindowExpiresOnlyOldRawAmountsEvenWhileTheWheelKeepsTurning() {
		@NotNull InventoryWheelMotion wheel = new InventoryWheelMotion(BigDecimal.ONE, BigDecimal.valueOf(100));
		assertEquals(2.125, wheel.displacement(2, 0));
		assertEquals(3, wheel.displacement(2, 1));
		assertEquals(1.875, wheel.displacement(1, 119));
		assertEquals(1.625, wheel.displacement(1, 120));
		assertEquals(1.375, wheel.displacement(1, 121));
	}

	@Test void reversalRewindAndAnOverflowingAgeEachStartAFreshBurst() {
		@NotNull InventoryWheelMotion wheel = new InventoryWheelMotion(BigDecimal.ONE, BigDecimal.valueOf(300));
		assertEquals(11, wheel.displacement(5, 0));
		assertEquals(-1, wheel.displacement(-1, 0));
		assertEquals(-1, wheel.displacement(-1, Long.MIN_VALUE));
		assertEquals(-1, wheel.displacement(-1, Long.MAX_VALUE));
		assertEquals(-1.375, wheel.displacement(-1, Long.MAX_VALUE));
	}

	@Test void offGridSettingsScaleRawTravelOnceAndDoNotSwallowTinyDeltasOnTheLinearTail() {
		@NotNull InventoryWheelMotion wheel = new InventoryWheelMotion(new BigDecimal("1.1375"), new BigDecimal("37.5"));
		assertEquals(3.62578125, wheel.displacement(3, 0));
		wheel.displacement(2, 1);
		assertEquals(0, wheel.displacement(-0.0, 2));
		assertEquals(0, wheel.displacement(Double.NaN, 3));
		assertEquals(0, wheel.displacement(Double.NEGATIVE_INFINITY, 4));
		assertEquals(1.5640625e-30, wheel.displacement(1e-30, 5));
		assertEquals(-0.56875, wheel.displacement(-0.5, 6));
	}

	@Test void extremeAmountsSaturateOnlyAfterScalingAndCannotPoisonLaterSamples() {
		@NotNull InventoryWheelMotion scaled = new InventoryWheelMotion(new BigDecimal("0.05"), BigDecimal.valueOf(300));
		assertEquals(0.2, scaled.displacement(Double.MAX_VALUE, 0) / Double.MAX_VALUE, 1e-15);
		@NotNull InventoryWheelMotion wheel = new InventoryWheelMotion(BigDecimal.valueOf(20), BigDecimal.valueOf(300));
		assertEquals(-Double.MAX_VALUE, wheel.displacement(-Double.MAX_VALUE, 0));
		assertEquals(-80, wheel.displacement(-1, 1));
		assertEquals(20, wheel.displacement(1, 2));
	}
}
