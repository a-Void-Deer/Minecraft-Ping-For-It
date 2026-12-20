package nx.pingwheel.common.render;

import java.time.Duration;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Rate-limited preparation warnings; draw failures use one fatal boundary report. */
@NotNullByDefault
final class SelectionToggleNoticeDiagnostics {
	private static final DiagnosticChannel PREPARE_FAILURES =
		DiagnosticChannel.interval("selection-toggle-notice/prepare", Duration.ofSeconds(10));
	private static boolean recoveryPending;

	private SelectionToggleNoticeDiagnostics() {}

	static void prepareFailed(@Nullable String kind, String stage, Throwable failure) {
		boolean reported = Diagnostics.client().atNormal().rateLimited(PREPARE_FAILURES).report(Level.WARN,
			"selection-toggle-notice/prepare", stage,
			"The selection toggle notice could not prepare its display, so the client will skip drawing it for this frame.",
			() -> "stage=" + stage + (kind == null ? "" : "; kind=" + kind), failure);
		if (reported) recoveryPending = true;
	}

	static void prepared() {
		if (!recoveryPending) return;
		recoveryPending = false;
		Diagnostics.client().atDetailed().report(Level.DEBUG, "selection-toggle-notice/prepare-state", "recovered",
			"The selection toggle notice can prepare its display again.", null, null);
	}

	static void drawFailed(String kind, String stage, Throwable failure) {
		Diagnostics.client().atNormal().report(Level.ERROR, "selection-toggle-notice/draw", stage,
			"The selection toggle notice could not finish drawing safely. The original failure is propagating to Minecraft.",
			() -> "stage=" + stage + "; kind=" + kind, failure);
	}

	static void resetForTesting() {
		recoveryPending = false;
	}
}
