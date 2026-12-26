package nx.pingwheel.common.client.spatial;

import org.jetbrains.annotations.NotNullByDefault;

/** Visual center in rows. Keep only relative travel so a Preview insertion moves the whole path with its key. */
@NotNullByDefault
final class FullMappingMotion {
	private static final int IDLE_MILLIS = 200;
	private static final int FOLLOW_MILLIS = 104;
	private static final int HALF_WAVE_MILLIS = 108;

	private boolean moved;
	private long inputAt;
	private long followAt;
	private double offset;
	private double travel;

	void reset() {
		moved = false;
	}

	void move(double before, double after, long nowMillis, boolean wheel, boolean reducedMotion) {
		// A wheel step glides from the current center. Mouse deltas apply immediately, carrying
		// only the offset left by a previous glide or snap, without restarting its decay.
		if (wheel || !moved || elapsed(nowMillis, inputAt) >= IDLE_MILLIS) {
			double shown = center(before, nowMillis, reducedMotion);
			offset = reducedMotion ? 0 : Math.clamp(shown - (wheel ? after : before), -1.15, 1.15);
			followAt = nowMillis;
		}
		travel = wheel ? -offset : after - before;
		inputAt = nowMillis;
		moved = true;
	}

	double center(double position, long nowMillis, boolean reducedMotion) {
		double target = Math.round(position);
		if (!moved) return target;
		long age = elapsed(nowMillis, inputAt);
		if (age < IDLE_MILLIS) {
			long follow = elapsed(nowMillis, followAt);
			if (reducedMotion || follow >= FOLLOW_MILLIS) return position;
			double remaining = 1 - (double) follow / FOLLOW_MILLIS;
			return position + offset * remaining * remaining * remaining;
		}
		if (reducedMotion) return target;

		// A whole step is already centered. Use its travel to give it a small rebound too.
		long phase = age - IDLE_MILLIS;
		double distance = target - position;
		double amplitude = 0.136 * Math.clamp(3 * (distance == 0 ? travel : distance), -1, 1);
		if (distance != 0) {
			if (phase < FOLLOW_MILLIS) {
				// Start at rest and match the damped sine's velocity at the first crossing.
				double t = (double) phase / FOLLOW_MILLIS;
				double slope = amplitude * Math.PI * FOLLOW_MILLIS / HALF_WAVE_MILLIS;
				return position + t * t * (distance * (3 - 2 * t) - slope * (1 - t));
			}
			phase -= FOLLOW_MILLIS;
		}
		if (phase >= 2 * HALF_WAVE_MILLIS) return target;
		return target + amplitude * Math.sin(Math.PI * phase / HALF_WAVE_MILLIS) * Math.exp(-phase / 90.0);
	}

	private static long elapsed(long now, long start) {
		if (now <= start) return 0;
		long age = now - start;
		return age < 0 ? Long.MAX_VALUE : age;
	}
}
