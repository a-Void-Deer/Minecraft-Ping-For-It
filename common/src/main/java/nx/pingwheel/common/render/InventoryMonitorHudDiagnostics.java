package nx.pingwheel.common.render;

import java.time.Duration;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Client-thread monitor HUD state. Only an admitted warning can have a recovery. */
@NotNullByDefault
public final class InventoryMonitorHudDiagnostics {
	private static final DiagnosticChannel PREPARE_FAILURES =
		DiagnosticChannel.interval("inventory-monitor/prepare", Duration.ofSeconds(10));
	private static long failedGeneration;
	private static @Nullable String failedStage;

	private InventoryMonitorHudDiagnostics() {}

	public static void prepareFailed(long generation, String stage, Throwable failure) {
		if (Diagnostics.client().atNormal().rateLimited(PREPARE_FAILURES).report(Level.WARN,
			"inventory-monitor/prepare", "prepared-empty",
			"The performance monitor HUD could not prepare its display, so it will stay empty until the next update.",
			() -> "stage=" + stage, failure)) {
			failedGeneration = generation;
			failedStage = stage;
		}
	}

	public static void prepared(long generation) {
		@Nullable String previous = failedStage;
		failedStage = null;
		if (previous == null || generation != failedGeneration) return;
		Diagnostics.client().atDetailed().report(Level.DEBUG, "inventory-monitor/prepare-state", "recovered",
			"The performance monitor HUD can prepare its display again.",
			() -> "previousStage=" + previous, null);
	}

	public static void reset() {
		failedStage = null;
	}

	static void drawFailed(String stage, Throwable failure) {
		Diagnostics.client().atNormal().report(Level.ERROR, "inventory-monitor/draw", stage,
			"The performance monitor HUD could not finish drawing safely. The original failure is propagating to Minecraft.",
			() -> "stage=" + stage, failure);
	}
}
