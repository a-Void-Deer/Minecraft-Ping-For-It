package nx.pingwheel.common.util;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * Small allocation-free state holder for one claimed physical input edge.
 *
 * <p>The generic key keeps the press/release and rebinding rules independent
 * of Minecraft's mapping implementation, so the event boundary can be tested
 * without a client instance or a tick loop.
 */
public final class ClaimedInputState<K> {

	private @Nullable K claimedKey;
	private @Nullable K interruptedKey;

	/** Arms the state for the exact physical key observed at press time. */
	public void arm(K key) {
		claimedKey = Objects.requireNonNull(key, "key");
	}

	/** A mapping click may be a keyboard repeat, even after an interrupted wheel stopped being held. */
	public boolean tryArm(K key) {
		if (isArmed() || key.equals(interruptedKey)) return false;
		arm(key);
		return true;
	}

	/** Drop the logical hold, but consume the rest of this physical key's press without a release action. */
	public void interrupt() {
		if (claimedKey != null) interruptedKey = claimedKey;
		claimedKey = null;
	}

	/**
	 * Observes a raw state transition and claims only the matching release.
	 * Press/repeat transitions and unrelated keys are cheap no-ops.
	 */
	public boolean observe(@Nullable K key, boolean isDown) {
		if (isDown || key == null) return false;
		if (key.equals(interruptedKey)) interruptedKey = null;
		if (!key.equals(claimedKey)) return false;

		claimedKey = null;
		return true;
	}

	public boolean isArmed() {
		return claimedKey != null;
	}

	public void reset() {
		claimedKey = null;
		interruptedKey = null;
	}
}
