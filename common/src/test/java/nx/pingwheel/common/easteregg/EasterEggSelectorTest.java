package nx.pingwheel.common.easteregg;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import nx.pingwheel.common.config.EasterEggFrequency;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@NotNullByDefault
class EasterEggSelectorTest {
	private static @NotNull Clock localClock(@NotNull LocalDateTime localTime) {
		@NotNull ZoneOffset zone = ZoneOffset.ofHours(8);
		return Clock.fixed(localTime.toInstant(zone), zone);
	}

	@ParameterizedTest
	@CsvSource({
		"2027-12-29T00:00, UNDEFINED,      NEW_YEAR_EARLY",
		"2027-12-31T18:00, NEW_YEAR_EARLY, NEW_YEAR",
		"2028-01-01T00:00, NEW_YEAR,       NEW_YEAR",
		"2028-01-02T04:00, NEW_YEAR,       NEW_YEAR_LATE",
		"2028-01-06T00:00, NEW_YEAR_LATE,  UNDEFINED",
		"2028-12-29T00:00, UNDEFINED,      NEW_YEAR_EARLY"
	})
	void annualWindowsFollowTheServerClockAcrossMidnightAndLeapYears(@NotNull String boundary,
		@NotNull EasterEgg before, @NotNull EasterEgg at) {
		@NotNull LocalDateTime time = LocalDateTime.parse(boundary);
		assertEquals(before, EasterEggSelector.draw(EasterEggFrequency._DEBUG_FORCE_ALWAYS,
			localClock(time.minusNanos(1)), bound -> bound - 1));
		assertEquals(at, EasterEggSelector.draw(EasterEggFrequency._DEBUG_FORCE_ALWAYS,
			localClock(time), bound -> bound - 1));
	}

	@ParameterizedTest
	@CsvSource({
		"OFF,                 0,    NONE",
		"SELDOM,              0,    UNDEFINED",
		"SELDOM,              1,    NONE",
		"MORE_OFTEN,          24,   UNDEFINED",
		"MORE_OFTEN,          25,   NONE",
		"REALLY,              1499, UNDEFINED",
		"REALLY,              1500, NONE",
		"_DEBUG_FORCE_ALWAYS, 9999, UNDEFINED"
	})
	void exactChanceCutoffsUseOneBoundedRollAndNoSingletonReroll(@NotNull EasterEggFrequency frequency,
		int roll, @NotNull EasterEgg expected) {
		@NotNull Clock clock = localClock(LocalDateTime.of(2028, 2, 29, 12, 0));
		@NotNull AtomicInteger calls = new AtomicInteger();
		assertEquals(expected, EasterEggSelector.draw(frequency, clock, bound -> {
			assertEquals(10_000, bound);
			calls.incrementAndGet();
			return roll;
		}));
		assertEquals(frequency == EasterEggFrequency.OFF ? 0 : 1, calls.get());
	}
}
