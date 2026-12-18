package nx.pingwheel.common.render;

import java.time.Duration;
import java.util.LinkedHashMap;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Client-thread recovery history, separated by marker, world frame and HUD layout. */
@NotNullByDefault
public final class InventoryTrackingDiagnostics {
	private static final int MAX_FAILED_MARKERS = 256;
	private static final DiagnosticChannel MARKER_FAILURES =
		DiagnosticChannel.interval("inventory-tracking/prepare-marker", Duration.ofSeconds(10));
	private static final DiagnosticChannel FRAME_FAILURES =
		DiagnosticChannel.interval("inventory-tracking/prepare-frame", Duration.ofSeconds(10));
	private static final DiagnosticChannel LAYOUT_FAILURES =
		DiagnosticChannel.interval("inventory-tracking/layout", Duration.ofSeconds(10));
	private static final DiagnosticChannel LABEL_FAILURES =
		DiagnosticChannel.interval("inventory-tracking/label", Duration.ofSeconds(10));
	private static final LinkedHashMap<Long, String> FAILED_MARKERS = new LinkedHashMap<>();
	private static @Nullable String failedFrameStage;
	private static @Nullable String failedLayoutStage;

	private InventoryTrackingDiagnostics() {}

	public static void markerPrepareFailed(long markerId, String stage, Throwable failure) {
		if (Diagnostics.client().atNormal().rateLimited(MARKER_FAILURES).report(Level.WARN,
			"inventory-tracking/prepare", "marker-omitted",
			"One inventory tracking marker could not be prepared, so it is omitted from this HUD frame.",
			() -> "marker=" + markerId + "; stage=" + stage, failure)) {
			FAILED_MARKERS.putLast(markerId, stage);
			if (FAILED_MARKERS.size() > MAX_FAILED_MARKERS) FAILED_MARKERS.pollFirstEntry();
		}
	}

	public static void markerUnavailable(long markerId) {
		if (!FAILED_MARKERS.isEmpty()) FAILED_MARKERS.remove(markerId);
	}

	public static void markerPrepared(long markerId) {
		if (FAILED_MARKERS.isEmpty()) return;
		@Nullable String previous = FAILED_MARKERS.remove(markerId);
		if (previous == null) return;
		Diagnostics.client().atDetailed().report(Level.DEBUG, "inventory-tracking/prepare-state", "recovered",
			"The inventory tracking marker can be prepared again.",
			() -> "marker=" + markerId + "; previousStage=" + previous, null);
	}

	public static void framePrepareFailed(String stage, Throwable failure) {
		if (Diagnostics.client().atNormal().rateLimited(FRAME_FAILURES).report(Level.WARN,
			"inventory-tracking/prepare", "frame-skipped",
			"The inventory tracking HUD could not prepare its display, so the client will skip it for this frame.",
			() -> "stage=" + stage, failure)) failedFrameStage = stage;
	}

	public static void framePrepared() {
		@Nullable String previous = failedFrameStage;
		failedFrameStage = null;
		if (previous == null) return;
		Diagnostics.client().atDetailed().report(Level.DEBUG, "inventory-tracking/prepare-state", "recovered",
			"The inventory tracking HUD can prepare its display again.",
			() -> "scope=frame; previousStage=" + previous, null);
	}

	static void layoutFailed(String stage, Throwable failure) {
		if (Diagnostics.client().atNormal().rateLimited(LAYOUT_FAILURES).report(Level.WARN,
			"inventory-tracking/layout", "layout-skipped",
			"The client could not lay out the inventory tracking HUD. It will skip this frame and retry next frame.",
			() -> "stage=" + stage, failure)) failedLayoutStage = stage;
	}

	static void labelFailed(int row, String stage, Throwable failure) {
		Diagnostics.client().atNormal().rateLimited(LABEL_FAILURES).report(Level.WARN,
			"inventory-tracking/label", "row-omitted",
			"The client could not prepare an inventory tracking label. The HUD will leave its row blank this frame.",
			() -> "row=" + row + "; stage=" + stage, failure);
	}

	static void layoutFinished(boolean drawn) {
		@Nullable String previous = failedLayoutStage;
		failedLayoutStage = null;
		if (previous == null || !drawn) return;
		Diagnostics.client().atDetailed().report(Level.DEBUG, "inventory-tracking/layout", "recovered",
			"The client could lay out and draw the inventory tracking HUD again.",
			() -> "previousStage=" + previous, null);
	}

	/** Normal lifecycle absence, not a failure: drop retained recoverable state silently. */
	public static void unavailable() {
		FAILED_MARKERS.clear();
		failedFrameStage = null;
		failedLayoutStage = null;
	}

	static void drawFailed(String stage, Throwable failure) {
		failedLayoutStage = null;
		Diagnostics.client().atNormal().report(Level.ERROR, "inventory-tracking/draw", stage,
			"The inventory tracking HUD could not finish drawing safely. The original failure is propagating to Minecraft.",
			() -> "stage=" + stage, failure);
	}
}
