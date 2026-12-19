package nx.pingwheel.common.render;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import nx.pingwheel.common.client.marker.MarkerOverlayState;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.render.InventoryTrackingRenderer.MarkerLines;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** One GUI invocation. Never write a row allocation or a tracking label back to a cached view. */
@NotNullByDefault
public final class MarkerHudFrame {
	private static final MarkerHudFrame EMPTY = new MarkerHudFrame();
	final @Unmodifiable List<MarkerView> views;
	final @Unmodifiable List<MarkerLines> tracking;
	private final @Unmodifiable Map<MarkerId, MarkerLines> byId;
	private final int limit;
	private final boolean nameColor, contentColor, preserveColoredNames;

	public static MarkerHudFrame capture(@Unmodifiable List<MarkerLines> tracking) {
		@Unmodifiable List<MarkerView> views = MarkerOverlayState.INSTANCE.renderViews();
		if (views.isEmpty() && tracking.isEmpty()) return EMPTY;
		try {
			return new MarkerHudFrame(views, tracking, ClientConfig.HANDLER.getConfig());
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			if (views.isEmpty()) InventoryTrackingDiagnostics.layoutFailed("config", failure);
			else MarkerHudDraw.Preparation.HUD.failed(failure, () -> "views=" + views.size() + " tracking=" + tracking.size());
			return EMPTY;
		}
	}

	private MarkerHudFrame() {
		views = List.of();
		tracking = List.of();
		byId = Map.of();
		limit = 0;
		nameColor = contentColor = preserveColoredNames = false;
	}

	MarkerHudFrame(@Unmodifiable List<MarkerView> views, @Unmodifiable List<MarkerLines> tracking, ClientConfig config) {
		this.views = views;
		this.tracking = tracking;
		limit = config.getMaxTargetInfoLines();
		nameColor = config.isMarkerNameColorEnabled();
		contentColor = config.isMarkerContentColorEnabled();
		preserveColoredNames = config.isPreserveColoredTargetNames();
		// The ordinary pass is distance-sorted; the tracking pass retains its own preparation order.
		if (views.isEmpty() || tracking.isEmpty()) byId = Map.of();
		else if (tracking.size() == 1) byId = Map.of(tracking.getFirst().id(), tracking.getFirst());
		else {
			var index = HashMap.<MarkerId, MarkerLines>newHashMap(tracking.size());
			for (var marker : tracking) index.put(marker.id(), marker);
			byId = Collections.unmodifiableMap(index);
		}
	}

	int propertyRows(int candidates) {
		return Math.min(limit, candidates);
	}

	/** A reentrant refresh or removal during the first pass retires the captured tracking snapshot. */
	public boolean usesTracking(@Unmodifiable List<MarkerLines> current) {
		return tracking == current || (tracking.isEmpty() && current.isEmpty());
	}

	int trackingRows(MarkerLines marker) {
		return Math.min(limit - propertyRows(marker.propertyCandidates()), marker.lines().size());
	}

	boolean hasTrackingRows() {
		for (var marker : tracking) if (trackingRows(marker) > 0) return true;
		return false;
	}

	/** Both projections already exclude blank rows. A zero budget still suppresses the name tint. */
	boolean hasContent(MarkerView view) {
		if (!view.getPresentationLabels().isEmpty()) return true;
		@Nullable MarkerLines marker = byId.get(view.getId());
		return marker != null && !marker.lines().isEmpty() && view.matchesTarget(marker.target(), marker.target().dimensionId());
	}

	RenderColorPolicy.LabelColor targetText(MarkerView view, int markerArgb) {
		return RenderColorPolicy.targetText(markerArgb, hasContent(view), nameColor, preserveColoredNames);
	}

	RenderColorPolicy.LabelColor contentText(int markerArgb, boolean grey) {
		return RenderColorPolicy.contentText(markerArgb, contentColor, grey);
	}
}
