package nx.pingwheel.common.client.outline;

import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;

/**
 * A tiny, injectable debug logger for block outline state transitions.
 *
 * <p>The state only ever emits aggregate counts of the snapshot diff (added /
 * removed / changed / total), so block positions, registry ids, dimensions,
 * colors, and names are structurally impossible to log. Tests use
 * {@link #noop()} or an in-memory recording implementation, so the game
 * logger ({@link Diagnostics}) is never initialized in tests unless
 * {@link #global()} is explicitly requested.
 */
@FunctionalInterface
public interface BlockOutlineLogger {

	/**
	 * Emits one transition record with the snapshot diff counts.
	 */
	void transition(int added, int removed, int changed, int total);

	/**
	 * A logger that discards every record.
	 */
	static BlockOutlineLogger noop() {
		return (added, removed, changed, total) -> {
			// intentionally empty
		};
	}

	/**
	 * A logger backed by the explicit client diagnostic side.
	 *
	 * <p>The reference to {@link Diagnostics} is deferred into the returned
	 * lambda body, so calling this factory does not initialize the backend;
	 * only the first {@code transition(...)} invocation does.
	 */
	static BlockOutlineLogger global() {
		return (added, removed, changed, total) -> Diagnostics.client().atDebug().detail(Level.DEBUG,
			() -> "The block outline state changed with added=%d, removed=%d, changed=%d, and total=%d entries."
				.formatted(added, removed, changed, total));
	}
}
