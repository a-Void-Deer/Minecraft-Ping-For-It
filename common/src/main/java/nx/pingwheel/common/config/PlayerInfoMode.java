package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

@NotNullByDefault
public enum PlayerInfoMode {
	HOLD, DISABLED, ALWAYS, COMPACT;

	public static @Nullable PlayerInfoMode get(@Nullable String name) {
		if (name == null) {
			return null;
		}

		for (@NotNull PlayerInfoMode mode : values()) {
			if (mode.name().equalsIgnoreCase(name)) {
				return mode;
			}
		}

		return null;
	}

	public static @NotNull PlayerInfoMode effective(@Nullable PlayerInfoMode mode) {
		return mode == null ? ConfigDefaults.Client.PLAYER_INFO_MODE : mode;
	}

	@Override
	public @NotNull String toString() {
		return super.toString().toLowerCase(Locale.ROOT);
	}
}
