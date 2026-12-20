package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Preserves unchecked draw and cleanup failures in the order they occurred. */
@NotNullByDefault
final class RenderCleanup {
	private RenderCleanup() {}

	/**
	 * Keeps the first failure; a fatal JVM/thread error displaces a recoverable primary failure.
	 * Later distinct failures are suppressed in encounter order; a reused throwable is ignored.
	 */
	static Throwable merge(@Nullable Throwable primary, Throwable thrown) {
		if (primary == null) return thrown;
		if (primary == thrown) return primary;
		if (isFatal(thrown) && !isFatal(primary)) {
			thrown.addSuppressed(primary);
			return thrown;
		}
		primary.addSuppressed(thrown);
		return primary;
	}

	/** Fatal errors outside the renderer business catch range must bypass diagnostics. */
	@SuppressWarnings("removal") // ThreadDeath must bypass reporting just like VM failures.
	static boolean isFatal(Throwable failure) {
		return failure instanceof VirtualMachineError || failure instanceof ThreadDeath;
	}

	static void rethrow(Throwable failure) {
		if (failure instanceof RuntimeException runtime) throw runtime;
		throw (Error) failure;
	}
}
