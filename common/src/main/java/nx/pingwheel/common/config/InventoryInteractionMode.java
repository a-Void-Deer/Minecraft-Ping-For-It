package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Selects how pointer movement chooses rows in the spatial inventory page.
 *
 * <p>This is a client-only interaction preference. Persisted values use the
 * uppercase enum names; translation keys and value labels use
 * {@link #toString()}.</p>
 */
@NotNullByDefault
public enum InventoryInteractionMode {
	FULL_MAPPING,
	FREE;

	/** Returns the safe runtime value for a missing or malformed persisted preference. */
	public static @NotNull InventoryInteractionMode effective(@Nullable InventoryInteractionMode mode) {
		return mode == null ? ConfigDefaults.Client.SpatialSelector.INVENTORY_INTERACTION_MODE : mode;
	}

	@Override
	public @NotNull String toString() {
		return super.toString().toLowerCase(Locale.ROOT);
	}
}
