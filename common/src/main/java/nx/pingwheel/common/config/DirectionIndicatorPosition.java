package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Selects where the local client draws the off-screen ping direction indicator.
 *
 * <p>This is a client-only presentation preference. It is deliberately not part
 * of any marker packet or server configuration state. Persisted values use the
 * uppercase enum names; translation keys and value labels use {@link #toString()}.
 */
@NotNullByDefault
public enum DirectionIndicatorPosition {
	OFF,
	CROSSHAIR,
	SCREEN_EDGE;

	/** Returns the safe runtime value for a missing or malformed persisted preference. */
	public static DirectionIndicatorPosition effective(@Nullable DirectionIndicatorPosition position) {
		return position == null ? ConfigDefaults.Client.DIRECTION_INDICATOR_POSITION : position;
	}

	@Override
	public String toString() {
		return super.toString().toLowerCase(Locale.ROOT);
	}
}
