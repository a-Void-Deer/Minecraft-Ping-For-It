package nx.pingwheel.common.config;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.Arrays;

import static nx.pingwheel.common.config.ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS;
import static nx.pingwheel.common.config.ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS;

/** Ordered editing stops for the crosshair radius; persisted pixels are not quantized. */
@NotNullByDefault
public final class DirectionIndicatorRadiusScale {
	private static final int @Unmodifiable [] STOPS = {
		MIN_DIRECTION_INDICATOR_RADIUS, 21, 22, 23, 25, 27, 30, 35, 40, 45,
		50, 55, 60, 65, 70, 75, 80, 85, 90, 95, 100, 105, 110, 115, 120,
		130, 140, 150, 160, 170, 180, 190, 200, 225, 250, 275, 300, 350, 400,
		450, MAX_DIRECTION_INDICATOR_RADIUS
	};
	public static final int LAST_INDEX = STOPS.length - 1;

	private DirectionIndicatorRadiusScale() {}

	public static int valueAt(int index) {
		return STOPS[Math.clamp(index, 0, LAST_INDEX)];
	}

	/** Projects the exact pixel value onto the nearest stop, with ties going up. */
	public static int nearestIndex(int pixels) {
		int index = Arrays.binarySearch(STOPS, pixels);
		if (index >= 0) return index;
		int upper = -index - 1;
		if (upper == 0) return 0;
		if (upper > LAST_INDEX) return LAST_INDEX;
		int lower = upper - 1;
		return pixels - STOPS[lower] < STOPS[upper] - pixels ? lower : upper;
	}
}
