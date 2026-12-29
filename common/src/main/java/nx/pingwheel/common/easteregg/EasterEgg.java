package nx.pingwheel.common.easteregg;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Server-selected script identity. Only the stable ID travels on the wire. */
@NotNullByDefault
public enum EasterEgg {
	NONE(0),
	NEW_YEAR_EARLY(1, cue(0, "greeting"), cue(3_000, "early"), cue(8_000, "bye")),
	NEW_YEAR(2, cue(0, "greeting"), cue(3_000, "right_time"), cue(5_000, "celebration", true)),
	NEW_YEAR_LATE(3, cue(0, "greeting"), cue(3_000, "late"), cue(5_000, "wish")),
	UNDEFINED(4, cue(0, "undefined"), cue(3_000, "out_of_ideas")),
	RICKROLL(5, cue(0, "rickroll"), cue(4_000, "jukebox"));

	public static final long DURATION_MILLIS = 10_000L;
	public static final long DURATION_TICKS = DURATION_MILLIS / 50L;
	private static final @NotNull @Unmodifiable Map<@NotNull Integer, @NotNull EasterEgg> BY_WIRE_ID =
		Arrays.stream(values()).collect(Collectors.toUnmodifiableMap(EasterEgg::wireId, Function.identity()));

	private final int wireId;
	private final @NotNull @Unmodifiable List<@NotNull Cue> script;

	EasterEgg(int wireId, @NotNull Cue @NotNull ... script) {
		this.wireId = wireId;
		this.script = List.of(script);
	}

	public int wireId() {
		return wireId;
	}

	public static @NotNull EasterEgg fromWireId(int wireId) {
		@Nullable EasterEgg egg = BY_WIRE_ID.get(wireId);
		if (egg == null) throw new IllegalArgumentException("Unknown Easter egg wire id: " + wireId);
		return egg;
	}

	/** Returns the active frame without allocating or advancing any playback state. */
	public @Nullable Frame frameAt(long elapsedMillis) {
		if (elapsedMillis < 0 || elapsedMillis >= DURATION_MILLIS) return null;
		for (int i = script.size() - 1; i >= 0; i--) {
			@NotNull Cue cue = script.get(i);
			if (elapsedMillis >= cue.startMillis()) return cue.frame();
		}
		return null;
	}

	@NotNullByDefault
	public record Frame(@NotNull String translationKey, boolean fireworks, boolean replacesInfo) {
		public Frame {
			Objects.requireNonNull(translationKey, "translationKey");
		}
	}

	@NotNullByDefault
	private record Cue(long startMillis, @NotNull Frame frame) {}

	private static @NotNull Cue cue(long startMillis, @NotNull String suffix) {
		return cue(startMillis, suffix, false);
	}

	private static @NotNull Cue cue(long startMillis, @NotNull String suffix, boolean fireworks) {
		return new Cue(startMillis, new Frame("easter_egg.pingforit." + suffix, fireworks, false));
	}
}
