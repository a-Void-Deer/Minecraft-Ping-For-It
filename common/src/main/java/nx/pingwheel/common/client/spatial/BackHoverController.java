package nx.pingwheel.common.client.spatial;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import nx.pingwheel.common.client.spatial.SpatialController.DwellWindow;

/**
 * One session's Back dwell and shared one-level return lock. The caller
 * supplies focus, frozen duration and already-admitted gesture hits, and owns
 * navigation. This model owns neither geometry nor a clock.
 */
@NotNullByDefault
public final class BackHoverController {

	private boolean active;
	private long durationMillis;
	private @Nullable DwellWindow dwellWindow;
	private boolean blocked;

	/** Starts unblocked with the resolved continuous-hover duration. */
	public void start(long durationMillis) {
		active = true;
		this.durationMillis = Math.max(0L, durationMillis);
		resetDwell();
		blocked = false;
	}

	/** Settles one sample whose Back focus, if any, is eligible for dwell. */
	public boolean update(@Nullable String choiceId, long nowMillis, boolean physicalMovement, boolean gestureHit) {
		return update(choiceId, true, nowMillis, physicalMovement, gestureHit);
	}

	/**
	 * Only a null choice denotes a leave: losing dwell eligibility inside Back
	 * clears the timer, not the held lock. A gesture and a dwell due on the
	 * same sample can issue only one return. Even if a blocked gesture ends
	 * outside Back, the gesture cannot also release the block.
	 * Only a separate effective physical sample outside Back releases it.
	 */
	boolean update(@Nullable String choiceId, boolean dwellEligible, long nowMillis, boolean physicalMovement, boolean gestureHit) {
		if (!active) return false;
		if (blocked) {
			if (choiceId == null && physicalMovement && !gestureHit) blocked = false;
			return false;
		}
		if (!gestureHit) {
			observeFocus(choiceId, dwellEligible, nowMillis);
			if (dwellWindow == null || !dwellWindow.completeAt(nowMillis)) return false;
		}
		resetDwell();
		blocked = true;
		return true;
	}

	/** Learns a focus change without completing dwell or unlocking Back. */
	void observeFocus(@Nullable String choiceId, boolean dwellEligible, long nowMillis) {
		retainFocus(choiceId, dwellEligible);
		if (active && !blocked && dwellEligible && choiceId != null && dwellWindow == null) {
			dwellWindow = new DwellWindow(choiceId, nowMillis, durationMillis);
		}
	}

	/** Invalidates stale dwell when focus changes without evaluating its replacement. */
	void retainFocus(@Nullable String choiceId, boolean dwellEligible) {
		if (dwellWindow != null && (!dwellEligible || !dwellWindow.choiceId().equals(choiceId))) resetDwell();
	}

	/** Relayout and surface changes discard timing without affecting the lock. */
	void resetDwell() {
		dwellWindow = null;
	}

	public @Nullable DwellWindow dwellWindow() {
		return dwellWindow;
	}

	public void end() {
		active = false;
		resetDwell();
		blocked = false;
	}

	public boolean isActive() {
		return active;
	}

	/** Read-only view of the shared held return lock. */
	boolean isBlocked() {
		return blocked;
	}
}
