package nx.pingwheel.common.client.spatial;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.presentation.inventory.InventoryFailureReason;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.render.SpatialInventoryView;
import nx.pingwheel.common.render.SpatialInventoryView.Status;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Bounded DEEP/DEBUG diagnostics for the wheel inventory list and row projection.
 * Reports only first observations, effective changes and recoveries; count,
 * label, selection and display-data updates never trigger a report. Only
 * problem rows retain their identifiers for de-duplication, and that state is
 * dropped when a row recovers, leaves the active rows or the list closes.
 * Display degradation is based only on an existing non-null projected display
 * with no icon, never on an absent/unprojected display or a clipped row.
 */
@NotNullByDefault
final class SpatialInventoryDiagnostics {
	private static final String LIST_SITE = "selector/inventory-list";
	private static final String ROW_SITE = "selector/inventory-row";

	@NotNullByDefault
	private record GroupState(InventoryResourceKind kind, Status status, boolean message) {}

	@NotNullByDefault
	private record ListState(boolean empty, Status status, InventoryListModel.Status modelStatus,
		@Unmodifiable List<GroupState> groups, boolean statusMessage, @Nullable InventoryFailureReason terminalReason) {
		boolean degraded() {
			if (status.grey() || statusMessage || terminalReason != null) return true;
			for (GroupState group : groups) if (group.status().grey() || group.message()) return true;
			return false;
		}
		boolean normal() {
			if (status != Status.READY || statusMessage || terminalReason != null) return false;
			for (GroupState group : groups) if (group.status() != Status.READY || group.message()) return false;
			return true;
		}
	}

	/** hasIcon is null when no non-null RowDisplay has been obtained yet. */
	@NotNullByDefault
	private record RowState(InventoryResourceKind kind, @Nullable String itemId, Status quality,
		@Nullable Boolean hasIcon) {
		boolean problem() { return quality.grey() || Boolean.FALSE.equals(hasIcon); }
	}

	private @Nullable ListState listState;
	private final Map<String, RowState> problemRows = new LinkedHashMap<>();

	void clear() {
		listState = null;
		problemRows.clear();
	}

	<R> void observe(SpatialSelectorSession.ContentFence fence, InventoryListModel.Status modelStatus, int rowCount,
		@Nullable SpatialSelectorSession.InventoryPreview<R> preview,
		Map<String, SpatialSelectorSession.InventoryRow<R>> rows,
		Function<String, SpatialInventoryView.@Nullable RowDisplay> cachedDisplays) {
		if (!Diagnostics.client().atDetailed().isEnabled(Level.DEBUG)) { clear(); return; }

		ListState current = newListState(preview, modelStatus, rowCount);
		@Nullable ListState previousList = listState;
		if (previousList == null) {
			listState = current;
			report(LIST_SITE, "entered", enteredSentence(current), () -> listDetail(fence, rowCount, current, null));
		} else if (!previousList.equals(current)) {
			listState = current;
			boolean recovered = previousList.degraded() && current.normal();
			report(LIST_SITE, recovered ? "recovered" : "changed", changedSentence(previousList, current, recovered),
				() -> listDetail(fence, rowCount, current, previousList));
		}

		problemRows.keySet().removeIf(key -> !rows.containsKey(key));
		for (SpatialSelectorSession.InventoryRow<R> row : rows.values()) {
			@Nullable RowState previous = problemRows.get(row.key());
			SpatialInventoryView.@Nullable RowDisplay cached = cachedDisplays.apply(row.key());
			@Nullable Boolean hasIcon;
			if (cached != null) hasIcon = cached.hasIcon();
			else hasIcon = previous != null && previous.kind() == row.resourceKind()
				&& java.util.Objects.equals(previous.itemId(), row.itemId()) ? previous.hasIcon() : null;
			if (previous == null && !row.quality().grey() && !Boolean.FALSE.equals(hasIcon)) continue;
			applyRow(row, new RowState(row.resourceKind(), row.itemId(), row.quality(), hasIcon), previous);
		}
	}

	/** Only a cached, non-null RowDisplay result is observed; null/absent results stay unknown. */
	<R> void observeDisplay(SpatialSelectorSession.InventoryRow<R> row, SpatialInventoryView.RowDisplay display) {
		if (!Diagnostics.client().atDetailed().isEnabled(Level.DEBUG)) { clear(); return; }
		if (listState == null) return;
		@Nullable RowState previous = problemRows.get(row.key());
		applyRow(row, new RowState(row.resourceKind(), row.itemId(), row.quality(), display.hasIcon()), previous);
	}

	private <R> void applyRow(SpatialSelectorSession.InventoryRow<R> row, RowState current,
		@Nullable RowState previous) {
		String key = row.key();
		if (!current.problem()) {
			if (previous != null) {
				problemRows.remove(key);
				report(ROW_SITE, "recovered",
					Boolean.FALSE.equals(previous.hasIcon()) && Boolean.TRUE.equals(current.hasIcon())
						? "An inventory row recovered a usable display icon; the list will draw that icon again."
						: "The inventory row's degraded quality projection cleared.",
					() -> rowDetail(row, current, previous));
			}
			return;
		}
		if (previous == null) {
			problemRows.put(key, current);
			report(ROW_SITE, "degraded", degradedSentence(current),
				() -> rowDetail(row, current, null));
		} else if (!previous.equals(current)) {
			problemRows.put(key, current);
			report(ROW_SITE, "changed",
				"An inventory row's degraded projection state changed; the list will keep that row as degraded.",
				() -> rowDetail(row, current, previous));
		}
	}

	private static <R> ListState newListState(@Nullable SpatialSelectorSession.InventoryPreview<R> preview,
		InventoryListModel.Status modelStatus, int rowCount) {
		Status status = preview == null ? Status.UNKNOWN : preview.status();
		@Nullable InventoryFailureReason terminal = preview == null ? null : preview.terminalReason();
		@Unmodifiable List<GroupState> groups = preview == null ? List.of() : preview.resourceGroups().stream()
			.map(group -> new GroupState(group.resourceKind(), group.status(), group.statusMessage() != null))
			.toList();
		return new ListState(rowCount == 0, status, modelStatus, groups,
			preview != null && preview.statusMessage() != null, terminal);
	}

	private static String enteredSentence(ListState state) {
		if (!state.empty()) return "The wheel inventory list opened.";
		if (state.degraded()) return "The wheel inventory list opened empty with a degraded status.";
		if (state.status() == Status.READY) return "The wheel inventory list opened empty and ready.";
		return "The wheel inventory list opened empty.";
	}

	private static String changedSentence(ListState previous, ListState current, boolean recovered) {
		if (recovered) return current.empty()
			? "The wheel inventory list recovered to a ready empty state."
			: "The wheel inventory list recovered to a ready state.";
		if (!previous.empty() && current.empty()) return "The wheel inventory list became empty.";
		if (previous.empty() && !current.empty()) return "The wheel inventory list now contains rows.";
		if (current.degraded() && !previous.degraded()) return "The wheel inventory list degraded.";
		if (current.normal() && !previous.normal()) return "The wheel inventory list became ready.";
		return "The wheel inventory list state changed.";
	}

	private static String degradedSentence(RowState state) {
		if (state.quality() == Status.COMPONENT_TOO_LONG)
			return "An inventory row was projected as an all-variants entry instead of an exact item.";
		if (state.quality().grey())
			return "An inventory row has a degraded quality projection; the list will show that row as grey.";
		return "An inventory row's display projection has no usable icon; the list will draw that row without an icon.";
	}

	private static String listDetail(SpatialSelectorSession.ContentFence fence, int rowCount, ListState current,
		@Nullable ListState previous) {
		StringBuilder detail = new StringBuilder()
			.append("selectorSession=").append(fence.selectorSession())
			.append(" request=").append(fence.requestId())
			.append(" previewSession=").append(fence.previewSession())
			.append(" rows=").append(rowCount)
			.append(" empty=").append(current.empty())
			.append(" status=").append(current.status())
			.append(" modelStatus=").append(current.modelStatus())
			.append(" groups=").append(describeGroups(current.groups()))
			.append(" statusMessage=").append(current.statusMessage())
			.append(" terminalReason=").append(reasonCode(current.terminalReason()));
		if (previous != null) {
			detail.append(" previousEmpty=").append(previous.empty())
				.append(" previousStatus=").append(previous.status())
				.append(" previousModelStatus=").append(previous.modelStatus())
				.append(" previousGroups=").append(describeGroups(previous.groups()))
				.append(" previousStatusMessage=").append(previous.statusMessage())
				.append(" previousTerminalReason=").append(reasonCode(previous.terminalReason()));
		}
		return detail.toString();
	}

	private static String describeGroups(@Unmodifiable List<GroupState> groups) {
		if (groups.isEmpty()) return "none";
		StringBuilder text = new StringBuilder();
		for (GroupState group : groups) {
			if (!text.isEmpty()) text.append(',');
			text.append(group.kind().name()).append(':').append(group.status().name());
			if (group.message()) text.append(":message");
		}
		return text.toString();
	}

	private static String reasonCode(@Nullable InventoryFailureReason reason) {
		return reason == null ? "none" : reason.code();
	}

	private static <R> String rowDetail(SpatialSelectorSession.InventoryRow<R> row,
		RowState current, @Nullable RowState previous) {
		StringBuilder detail = new StringBuilder()
			.append("resource=").append(current.kind().name())
			.append(" key=").append(row.key())
			.append(" itemId=").append(identifier(current.itemId()))
			.append(" quality=").append(current.quality().name())
			.append(" displayData=").append(row.displayJson() == null ? "absent" : "present")
			.append(" display=").append(displayState(current.hasIcon()));
		if (previous != null) {
			detail.append(" previousResource=").append(previous.kind().name())
				.append(" previousItemId=").append(identifier(previous.itemId()))
				.append(" previousQuality=").append(previous.quality().name())
				.append(" previousDisplay=").append(displayState(previous.hasIcon()));
		}
		return detail.toString();
	}

	private static String identifier(@Nullable String itemId) {
		return itemId == null ? "absent" : itemId;
	}

	private static String displayState(@Nullable Boolean hasIcon) {
		if (hasIcon == null) return "unknown";
		return hasIcon ? "icon" : "no-icon";
	}

	private static void report(String site, String handling, String sentence, Supplier<@Nullable String> detail) {
		Diagnostics.client().atDetailed().report(Level.DEBUG, site, handling, sentence, detail, null);
	}
}
