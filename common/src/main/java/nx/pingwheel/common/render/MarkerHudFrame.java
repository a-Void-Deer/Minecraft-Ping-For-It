package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import nx.pingwheel.common.client.marker.HudSource;
import nx.pingwheel.common.client.marker.MarkerOverlayState;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.config.ClientConfigBounds;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import nx.pingwheel.common.presentation.client.HudProperty;
import nx.pingwheel.common.render.InventoryTrackingRenderer.Line;
import nx.pingwheel.common.render.InventoryTrackingRenderer.MarkerLines;
import nx.pingwheel.common.render.RenderColorPolicy.LabelColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** One GUI invocation. Never write a row allocation or a tracking label back to a cached view. */
@NotNullByDefault
public final class MarkerHudFrame {
	@NotNullByDefault
	public record PropertyRow(@NotNull MarkerId sourceId, int markerArgb, @NotNull HudProperty property) {
		// Plain provider text has no selection identity, but remains ordinary colored content.
		private boolean isContent() { return property.explicit() || property.ref() == null; }
	}

	@NotNullByDefault
	public record TrackingRow(@NotNull MarkerId sourceId, int markerArgb, @NotNull Line line) {}

	@NotNullByDefault
	private record Plan(@NotNull @Unmodifiable List<@NotNull PropertyRow> properties, boolean hasContent,
		int firstTrackingRow, @NotNull @Unmodifiable List<@NotNull TrackingRow> trackingRows) {}

	private static final @NotNull Plan NO_ROWS = new Plan(List.of(), false, 0, List.of());
	private static final @NotNull MarkerHudFrame EMPTY = new MarkerHudFrame();
	final @NotNull @Unmodifiable List<@NotNull MarkerView> views;
	final @NotNull @Unmodifiable List<@NotNull MarkerLines> tracking;
	private final @Nullable @Unmodifiable Map<@NotNull MarkerId,
		@NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>>> capturedSources;
	private final @NotNull @Unmodifiable Map<@NotNull MarkerId, @NotNull Plan> byId;
	private final boolean hasTrackingRows;
	private final int limit;
	private final boolean nameColor, contentColor, preserveColoredNames;

	public static @NotNull MarkerHudFrame capture(@NotNull @Unmodifiable List<@NotNull MarkerLines> tracking) {
		@NotNull @Unmodifiable List<@NotNull MarkerView> views = MarkerOverlayState.INSTANCE.renderViews();
		if (views.isEmpty() && tracking.isEmpty()) return EMPTY;
		try {
			return new MarkerHudFrame(views, tracking, ClientConfig.HANDLER.getConfig(), MarkerOverlayState.INSTANCE.propertySources(), true);
		} catch (@NotNull RuntimeException | LinkageError | AssertionError failure) {
			if (views.isEmpty()) InventoryTrackingDiagnostics.layoutFailed("config", failure);
			else MarkerHudDraw.Preparation.HUD.failed(failure, () -> "views=" + views.size() + " tracking=" + tracking.size());
			return EMPTY;
		}
	}

	private MarkerHudFrame() {
		views = List.of();
		tracking = List.of();
		capturedSources = null;
		byId = Map.of();
		hasTrackingRows = false;
		limit = 0;
		nameColor = contentColor = preserveColoredNames = false;
	}

	MarkerHudFrame(@NotNull @Unmodifiable List<@NotNull MarkerView> views,
		@NotNull @Unmodifiable List<@NotNull MarkerLines> tracking, @NotNull ClientConfig config) {
		this(views, tracking, config, Map.of());
	}

	MarkerHudFrame(@NotNull @Unmodifiable List<@NotNull MarkerView> views,
		@NotNull @Unmodifiable List<@NotNull MarkerLines> tracking, @NotNull ClientConfig config,
		@NotNull @Unmodifiable Map<@NotNull MarkerId, @NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>>> sources) {
		this(views, tracking, config, sources, false);
	}

	private MarkerHudFrame(@NotNull @Unmodifiable List<@NotNull MarkerView> views,
		@NotNull @Unmodifiable List<@NotNull MarkerLines> tracking, @NotNull ClientConfig config,
		@NotNull @Unmodifiable Map<@NotNull MarkerId, @NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>>> sources,
		boolean captured) {
		this.views = views;
		this.tracking = tracking;
		capturedSources = captured ? sources : null;
		limit = config.getMaxTargetInfoLines();
		nameColor = config.isMarkerNameColorEnabled();
		contentColor = config.isMarkerContentColorEnabled();
		preserveColoredNames = config.isPreserveColoredTargetNames();
		if (tracking.isEmpty() && sources.isEmpty()) {
			byId = Map.of();
			hasTrackingRows = false;
			return;
		}

		// Join once by primary ID without changing either pass's paint order. A missing
		// or mismatched ordinary view reserves no space in the independent tracking pass.
		@NotNull Map<@NotNull MarkerId, @NotNull MarkerLines> pending = HashMap.newHashMap(tracking.size());
		for (@NotNull MarkerLines marker : tracking) pending.put(marker.id(), marker);
		@NotNull Map<@NotNull MarkerId, @NotNull Plan> plans = HashMap.newHashMap(Math.max(sources.size(), tracking.size()));
		boolean allocated = false;
		for (@NotNull MarkerView view : views) {
			@NotNull MarkerId id = view.getId();
			@Nullable MarkerLines marker = pending.remove(id);
			@NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>> group = sources.getOrDefault(id, List.of());
			if (marker == null && group.isEmpty()) continue;
			@NotNull Plan plan = plan(view, mergeProperties(id, group), marker);
			plans.put(id, plan);
			allocated |= !plan.trackingRows().isEmpty();
		}
		for (@NotNull MarkerLines marker : pending.values()) {
			@NotNull Plan plan = plan(null, List.of(), marker);
			plans.put(marker.id(), plan);
			allocated |= !plan.trackingRows().isEmpty();
		}
		byId = Collections.unmodifiableMap(plans);
		hasTrackingRows = allocated;
	}

	private static @Nullable PropertyRow defaultRow(@NotNull MarkerId primary,
		@NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>> sources) {
		@Nullable PropertyRow neutral = null;
		for (@NotNull HudSource<@NotNull HudProperty> source : sources) {
			for (@NotNull HudProperty property : source.rows()) {
				if (!property.defaultRow()) continue;
				if (property.explicit()) return new PropertyRow(source.sourceId(), source.markerArgb(), property);
				if (primary.equals(source.sourceId())) neutral = new PropertyRow(primary, source.markerArgb(), property);
			}
		}
		return neutral;
	}

	private static @NotNull @Unmodifiable List<@NotNull PropertyRow> mergeProperties(@NotNull MarkerId primary,
		@NotNull @Unmodifiable List<@NotNull HudSource<@NotNull HudProperty>> sources) {
		if (sources.isEmpty()) return List.of();
		@NotNull List<@NotNull PropertyRow> rows = new ArrayList<>();
		@NotNull Set<@NotNull PresentationPropertyRef> seen = new HashSet<>();
		// Reserve the single closest slot before a newer source can fill the hard bound.
		@Nullable PropertyRow first = defaultRow(primary, sources);
		if (first != null) {
			rows.add(first);
			@Nullable PresentationPropertyRef ref = first.property().ref();
			if (ref != null) seen.add(ref);
		}
		for (@NotNull HudSource<@NotNull HudProperty> source : sources) {
			for (@NotNull HudProperty property : source.rows()) {
				if (property.defaultRow()) continue;
				@Nullable PresentationPropertyRef ref = property.ref();
				if (ref != null && (!property.explicit() || !seen.add(ref))) continue;
				rows.add(new PropertyRow(source.sourceId(), source.markerArgb(), property));
				if (rows.size() == ClientConfigBounds.MAX_TARGET_INFO_LINES) return List.copyOf(rows);
			}
		}
		return List.copyOf(rows);
	}

	private @NotNull Plan plan(@Nullable MarkerView view, @NotNull @Unmodifiable List<@NotNull PropertyRow> properties,
		@Nullable MarkerLines marker) {
		boolean hasContent = properties.stream().anyMatch(PropertyRow::isContent);
		if (marker == null) return new Plan(properties, hasContent, 0, List.of());
		boolean matches = view != null && view.matchesTarget(marker.target(), marker.target().dimensionId());
		int first = matches ? propertyRows(properties.size()) : 0;
		// MarkerLines excludes empty sources. Even a completely hidden tracking row counts for name color.
		hasContent |= matches && !marker.sources().isEmpty();
		if (marker.sources().isEmpty() || first == limit) return new Plan(properties, hasContent, first, List.of());
		@NotNull List<@NotNull TrackingRow> rows = new ArrayList<>();
		for (@NotNull HudSource<@NotNull Line> source : marker.sources()) {
			for (@NotNull Line line : source.rows()) {
				rows.add(new TrackingRow(source.sourceId(), source.markerArgb(), line));
				if (first + rows.size() == limit) return new Plan(properties, hasContent, first, List.copyOf(rows));
			}
		}
		return new Plan(properties, hasContent, first, List.copyOf(rows));
	}

	/** Bounded candidates, before applying the viewer's line limit. */
	public @NotNull @Unmodifiable List<@NotNull PropertyRow> properties(@NotNull MarkerView view) {
		return byId.getOrDefault(view.getId(), NO_ROWS).properties();
	}

	int propertyRows(int candidates) {
		return Math.min(limit, candidates);
	}

	/** A reentrant refresh or removal in either projection retires the shared allocation. */
	public boolean usesTracking(@NotNull @Unmodifiable List<@NotNull MarkerLines> current) {
		return tracking == current && (capturedSources == null || (views == MarkerOverlayState.INSTANCE.renderViews()
			&& capturedSources == MarkerOverlayState.INSTANCE.propertySources()));
	}

	public int firstTrackingRow(@NotNull MarkerLines marker) {
		return byId.getOrDefault(marker.id(), NO_ROWS).firstTrackingRow();
	}

	public @NotNull @Unmodifiable List<@NotNull TrackingRow> trackingRows(@NotNull MarkerLines marker) {
		return byId.getOrDefault(marker.id(), NO_ROWS).trackingRows();
	}

	boolean hasTrackingRows() {
		return hasTrackingRows;
	}

	boolean hasContent(@NotNull MarkerView view) {
		return byId.getOrDefault(view.getId(), NO_ROWS).hasContent();
	}

	@NotNull LabelColor targetText(@NotNull MarkerView view, int markerArgb) {
		return RenderColorPolicy.targetText(markerArgb, hasContent(view), nameColor, preserveColoredNames);
	}

	@NotNull LabelColor propertyText(@NotNull PropertyRow row) {
		return RenderColorPolicy.contentText(row.markerArgb(), contentColor && row.isContent(), false);
	}

	@NotNull LabelColor contentText(int markerArgb, boolean grey) {
		return RenderColorPolicy.contentText(markerArgb, contentColor, grey);
	}
}
