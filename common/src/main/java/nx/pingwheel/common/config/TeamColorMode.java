package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

@NotNullByDefault
public enum TeamColorMode {
	FULL, DISABLED, PING_ONLY, LABELS_ONLY;

	public static @Nullable TeamColorMode get(@Nullable String name) {
		if (name == null) {
			return null;
		}

		for (@NotNull TeamColorMode mode : values()) {
			if (mode.name().equalsIgnoreCase(name)) {
				return mode;
			}
		}

		return null;
	}

	public static @NotNull TeamColorMode effective(@Nullable TeamColorMode mode) {
		return mode == null ? ConfigDefaults.Client.TEAM_COLOR_MODE : mode;
	}

	@Override
	public @NotNull String toString() {
		return super.toString().toLowerCase(Locale.ROOT);
	}
}
