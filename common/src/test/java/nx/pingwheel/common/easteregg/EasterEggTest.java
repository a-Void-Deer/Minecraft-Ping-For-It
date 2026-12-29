package nx.pingwheel.common.easteregg;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@NotNullByDefault
class EasterEggTest {
	@ParameterizedTest
	@CsvSource({"0, NONE", "1, NEW_YEAR_EARLY", "2, NEW_YEAR", "3, NEW_YEAR_LATE", "4, UNDEFINED", "5, RICKROLL"})
	void stableWireIdsIdentifyScripts(int wireId, @NotNull EasterEgg script) {
		assertEquals(wireId, script.wireId());
		assertEquals(script, EasterEgg.fromWireId(wireId));
	}

	@ParameterizedTest
	@ValueSource(ints = {-1, 6, 7, 127, 128, 255, 256, Integer.MAX_VALUE})
	void unknownWireIdsAreRejected(int wireId) {
		assertThrows(IllegalArgumentException.class, () -> EasterEgg.fromWireId(wireId));
	}

	@ParameterizedTest
	@CsvSource({
		"NEW_YEAR_EARLY, 0,    3000,  greeting,     false",
		"NEW_YEAR_EARLY, 3000, 8000,  early,        false",
		"NEW_YEAR_EARLY, 8000, 10000, bye,          false",
		"NEW_YEAR,       0,    3000,  greeting,     false",
		"NEW_YEAR,       3000, 5000,  right_time,   false",
		"NEW_YEAR,       5000, 10000, celebration,  true",
		"NEW_YEAR_LATE,  0,    3000,  greeting,     false",
		"NEW_YEAR_LATE,  3000, 5000,  late,         false",
		"NEW_YEAR_LATE,  5000, 10000, wish,         false",
		"UNDEFINED,      0,    3000,  undefined,    false",
		"UNDEFINED,      3000, 10000, out_of_ideas, false",
		"RICKROLL,       0,    4000,  rickroll,     false",
		"RICKROLL,       4000, 10000, jukebox,      false"
	})
	void eachCueIsActiveUntilTheNextBoundaryWithoutReplacingInfo(@NotNull EasterEgg script, long start,
		long end, @NotNull String suffix, boolean fireworks) {
		EasterEgg.@NotNull Frame expected = new EasterEgg.Frame("easter_egg.pingforit." + suffix, fireworks, false);
		assertEquals(expected, script.frameAt(start));
		assertEquals(expected, script.frameAt(end - 1));
	}

	@Test
	void noFrameBeforeArrivalAfterTenSecondsOrForAMiss() {
		for (@NotNull EasterEgg script : EasterEgg.values()) {
			assertNull(script.frameAt(-1));
			assertNull(script.frameAt(10_000));
			assertNull(script.frameAt(Long.MAX_VALUE));
		}
		assertNull(EasterEgg.NONE.frameAt(0));
		assertNull(EasterEgg.NONE.frameAt(9_999));
	}
}
