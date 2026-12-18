package nx.pingwheel.common.client.spatial;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.presentation.inventory.InventoryFailureReason;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.render.SpatialInventoryView.Status;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Bounded DEEP/DEBUG diagnostics for the wheel inventory list state and its
 * row-quality projection. Reports only first observations, effective changes
 * and recoveries; count, label, display and selection changes never trigger a
 * report. Only degraded rows retain their identifiers for de-duplication, and
 * that state is dropped when a row recovers, leaves the active rows or the
 * list closes. Normal rows and disabled/permission outcomes are not reported
 * as errors here; the existing inventory diagnostics own those notices.
 */
@NotNullByDefault
final class SpatialInventoryDiagnostics {
	private static final String LIST_SITE = "selector/inventory-list";
	private static final String ROW_SITE = "selector/inventory-row";

	@NotNullByDefault
	private record GroupState(InventoryResourceKind kind, Status status, boolean message) {}

	@NotNullByDefault
	private record ListState(
		boolean empty,
		Status status,
		InventoryListModel.Status modelStatus,
		@Unmodifiable List<GroupState> groups,
		boolean statusMessage,
		@Nullable InventoryFailureReason terminalReason
	) {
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

	@NotNullByDefault
	private record RowProblem(InventoryResourceKind resourceKind, @Nullable String itemId, Status quality) {}

	private @Nullable ListState listState;
	private final Map<String, RowProblem> problemRows = new LinkedHashMap<>();

	void clear() {
		listState = null;
		problemRows.clear();
	}

	<R> void observe(SpatialSelectorSession.ContentFence fence, InventoryListModel.Status modelStatus, int rowCount,
		@Nullable SpatialSelectorSession.InventoryPreview<R> preview,
		Map<String, SpatialSelectorSession.InventoryRow<R>> rows) {
		if (!Diagnostics.client().atDetailed().isEnabled(Level.DEBUG)) {
			// Below DEEP or with the backend disabled, retain no row identifiers.
			clear();
			return;
		}

		ListState current = observeListState(preview, modelStatus, rowCount);
		@Nullable ListState previousList = listState;
		if (previousList == null) {
			listState = current;
			report(LIST_SITE, "entered", enteredSentence(current),
				() -> listDetail(fence, rowCount, current, null));
		} else if (!previousList.equals(current)) {
			listState = current;
			boolean recovered = previousList.degraded() && current.normal();
			String handling = recovered ? "recovered" : "changed";
			String sentence = changedSentence(previousList, current, recovered);
			report(LIST_SITE, handling, sentence,
				() -> listDetail(fence, rowCount, current, previousList));
		}

		problemRows.keySet().removeIf(key -> !rows.containsKey(key));
		for (SpatialSelectorSession.InventoryRow<R> row : rows.values()) {
			String key = row.key();
			if (!row.quality().grey()) {
				@Nullable RowProblem recovered = problemRows.remove(key);
				if (recovered != null) {
					report(ROW_SITE, "recovered",
						"The inventory row's own quality is no longer degraded.",
						() -> rowDetail(row, recovered));
				}
				continue;
			}
			RowProblem currentProblem = new RowProblem(row.resourceKind(), row.itemId(), row.quality());
			@Nullable RowProblem previousProblem = problemRows.get(key);
			if (previousProblem == null) {
				problemRows.put(key, currentProblem);
				report(ROW_SITE, "degraded", degradedRowSentence(row.quality()),
					() -> rowDetail(row, null));
			} else if (!previousProblem.equals(currentProblem)) {
				problemRows.put(key, currentProblem);
				report(ROW_SITE, "changed",
					"An inventory row's degraded projection state changed; the list will keep that row as degraded.",
					() -> rowDetail(row, previousProblem));
			}
		}
	}

	private static <R> ListState observeListState(@Nullable SpatialSelectorSession.InventoryPreview<R> preview,
		InventoryListModel.Status modelStatus, int rowCount) {
		Status status = preview == null ? Status.UNKNOWN : preview.status();
		boolean statusMessage = preview != null && preview.statusMessage() != null;
		@Nullable InventoryFailureReason terminalReason = preview == null ? null : preview.terminalReason();
		@Unmodifiable List<GroupState> groups = preview == null ? List.of() : preview.resourceGroups().stream()
			.map(group -> new GroupState(group.resourceKind(), group.status(), group.statusMessage() != null))
			.toList();
		return new ListState(rowCount == 0, status, modelStatus, groups, statusMessage, terminalReason);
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

	private static String degradedRowSentence(Status quality) {
		if (quality == Status.COMPONENT_TOO_LONG)
			return "An inventory row was projected as an all-variants entry instead of an exact item.";
		return "An inventory row has a degraded quality projection; the list will show that row as grey.";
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
		@Nullable RowProblem previous) {
		StringBuilder detail = new StringBuilder()
			.append("resource=").append(row.resourceKind().name())
			.append(" key=").append(row.key())
			.append(" itemId=").append(identifier(row.itemId()))
			.append(" quality=").append(row.quality().name());
		if (previous != null) {
			detail.append(" previousResource=").append(previous.resourceKind().name())
				.append(" previousItemId=").append(identifier(previous.itemId()))
				.append(" previousQuality=").append(previous.quality().name());
		}
		return detail.toString();
	}

	private static String identifier(@Nullable String itemId) {
		return itemId == null ? "absent" : itemId;
	}

	private static void report(String site, String handling, String sentence,
		Supplier<@Nullable String> detail) {
		Diagnostics.client().atDetailed().report(Level.DEBUG, site, handling, sentence, detail, null);
	}
}
