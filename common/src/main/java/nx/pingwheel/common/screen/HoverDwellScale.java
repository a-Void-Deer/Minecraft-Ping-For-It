package nx.pingwheel.common.screen;

import nx.pingwheel.common.config.EntryDwellScale;
import nx.pingwheel.common.config.SpatialSelectorSettings;
import org.jetbrains.annotations.NotNullByDefault;

/**
 * Editing stops of the Back-Hover Dwell slider. The leftmost stop is the
 * independent follow choice stored as
 * {@link SpatialSelectorSettings#FOLLOW_ENTRY_DWELL_MILLIS}; every later stop
 * reuses the confirmed Entry Dwell table. A stored duration between stops stays
 * exact: this table only projects the slider handle, never the preference.
 *
 * <p>{@link #valueAt(int)} clamps an out-of-range position, while
 * {@link #nearestIndex(int)} selects the exact nearest stop and gives an exact
 * midpoint to the higher stop.
 */
@NotNullByDefault
public final class HoverDwellScale {

	public static final int FOLLOW_INDEX = 0;
	/** Last handle position; the first positive stop follows the independent choice. */
	public static final int LAST_INDEX = EntryDwellScale.LAST_INDEX + 1;

	private HoverDwellScale() {}

	/** The duration at an ordered position; out-of-range positions saturate at the endpoints. */
	public static int valueAt(int index) {
		int clamped = Math.clamp(index, FOLLOW_INDEX, LAST_INDEX);
		if (clamped == FOLLOW_INDEX) return SpatialSelectorSettings.FOLLOW_ENTRY_DWELL_MILLIS;
		return EntryDwellScale.valueAt(clamped - 1);
	}

	/**
	 * The index of the exact nearest position. The follow value selects its own
	 * stop; every other value projects onto the reused Entry Dwell stops, where
	 * an exact midpoint selects the higher one.
	 */
	public static int nearestIndex(int millis) {
		if (millis == SpatialSelectorSettings.FOLLOW_ENTRY_DWELL_MILLIS) return FOLLOW_INDEX;
		return EntryDwellScale.nearestIndex(millis) + 1;
	}
}
