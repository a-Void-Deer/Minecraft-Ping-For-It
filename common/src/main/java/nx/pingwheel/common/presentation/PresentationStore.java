package nx.pingwheel.common.presentation;

import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Session-scoped ordered whole-section store, including marker and section tombstones. */
public final class PresentationStore {
	// Fail closed on history exhaustion: discarding a tombstone would allow a late packet to resurrect data.
	private static final int MAX_MARKER_HISTORY = 1 << 20;
	private static final int MAX_SECTION_HISTORY = 128;
	private final Map<Long, MarkerState> markers = new HashMap<>();
	private final Map<Long, Long> tombstones = new HashMap<>();
	private boolean markerHistoryFull;
	private long epoch;
	private long viewGeneration;

	public record Entry(long revision, PresentationSection section) {}

	private static final class MarkerState {
		final Map<String, Entry> sections = new HashMap<>();
		final Map<String, Long> clearedSections = new HashMap<>();
		boolean frozen;
		boolean sectionHistoryFull;
		@Nullable String targetTypeId;
		@Nullable PresentationPropertyRef defaultRef;
		@Nullable MarkerContentGrant grant;
	}

	public long epoch() { return epoch; }
	public long viewGeneration() { return viewGeneration; }
	public @Nullable String targetTypeId(long markerId) {
		@Nullable MarkerState marker = markers.get(markerId);
		return marker == null ? null : marker.targetTypeId;
	}
	public @Nullable PresentationPropertyRef defaultRef(long markerId) {
		@Nullable MarkerState marker = markers.get(markerId);
		return marker == null ? null : marker.defaultRef;
	}
	public @Nullable MarkerContentGrant grant(long markerId) {
		@Nullable MarkerState marker = markers.get(markerId);
		return marker == null ? null : marker.grant;
	}
	public boolean isKnown(long markerId) { return markers.containsKey(markerId) || tombstones.containsKey(markerId); }
	public boolean isFrozen(long markerId) {
		MarkerState marker = markers.get(markerId);
		return marker != null && marker.frozen;
	}

	public void reset(long epoch) {
		markers.clear();
		tombstones.clear();
		markerHistoryFull = false;
		this.epoch = epoch;
		viewGeneration = 0;
	}

	public void generation(long epoch, long view) {
		if (this.epoch != epoch || view < viewGeneration) return;
		// A same-epoch reset updates the current packet view. Retained sections
		// and section tombstones belong to their markers' own frozen grants and
		// are not pruned by a later future-create mask.
		viewGeneration = view;
	}

	public void initial(long epoch, long view, long markerId, String targetTypeId,
		@Nullable PresentationPropertyRef defaultRef, PresentationSection basic) {
		initial(epoch, view, markerId, targetTypeId, defaultRef, legacyGrant(basic), basic, 0);
	}

	public void initial(long epoch, long view, long markerId, String targetTypeId,
		@Nullable PresentationPropertyRef defaultRef, PresentationSection basic, long revision) {
		initial(epoch, view, markerId, targetTypeId, defaultRef, legacyGrant(basic), basic, revision);
	}

	/**
	 * Fixture-only source compatibility for a caller that predates the
	 * per-marker grant. Production always supplies the wire-decoded grant; an
	 * old wire CREATED without one is rejected before reaching this store.
	 */
	private static MarkerContentGrant legacyGrant(PresentationSection basic) {
		Map<String, PresentationField.Kind> fields = new LinkedHashMap<>();
		basic.fields().forEach((id, value) -> fields.put(id, switch (value) {
			case PresentationValue.Text ignored -> PresentationField.Kind.TEXT;
			case PresentationValue.NumberValue ignored -> PresentationField.Kind.NUMBER;
			case PresentationValue.Flag ignored -> PresentationField.Kind.FLAG;
			case PresentationValue.Sequence ignored -> PresentationField.Kind.SEQUENCE;
			case PresentationValue.RecordValue ignored -> PresentationField.Kind.RECORD;
		}));
		return new MarkerContentGrant(new PresentationGrant(Map.of(basic.adapterId(),
			new PresentationGrant.AdapterGrant(basic.schema(), fields)), Set.of()), null);
	}

	public void initial(long epoch, long view, long markerId, String targetTypeId,
		@Nullable PresentationPropertyRef defaultRef, MarkerContentGrant grant, PresentationSection basic, long revision) {
		if (!current(epoch, view) || isKnown(markerId) || markerHistoryFull || grant == null
			|| !PresentationSettings.isKnownTargetType(targetTypeId) || defaultRef == null) return;
		if (markers.size() + tombstones.size() >= MAX_MARKER_HISTORY) {
			markHistoryFull();
			return;
		}
		MarkerState marker = new MarkerState();
		marker.targetTypeId = targetTypeId;
		marker.defaultRef = defaultRef;
		marker.grant = grant;
		marker.sections.put(basic.adapterId(), new Entry(revision, basic));
		markers.put(markerId, marker);
	}

	/** A replacement must be newer than either the current section or its clear tombstone. */
	public boolean replace(long epoch, long view, long markerId, long revision,
		PresentationSection section) {
		if (!current(epoch, view) || revision < 1) return false;
		MarkerState marker = markers.get(markerId);
		if (marker == null || marker.frozen) return false;
		String id = section.adapterId();
		Entry old = marker.sections.get(id);
		if (old != null && old.revision() >= revision) return false;
		Long cleared = marker.clearedSections.get(id);
		if (cleared != null && cleared >= revision) return false;
		if (old == null && cleared == null && !newSectionAllowed(marker)) return false;
		marker.clearedSections.remove(id);
		marker.sections.put(id, new Entry(revision, section));
		return true;
	}

	/** A section clear is revisioned and never deletes the marker or another adapter's section. */
	public boolean clearSection(long epoch, long view, long markerId, String adapterId,
		long revision) {
		if (!current(epoch, view) || revision < 1) return false;
		PresentationIds.validate(adapterId);
		MarkerState marker = markers.get(markerId);
		if (marker == null || marker.frozen) return false;
		Entry old = marker.sections.get(adapterId);
		if (old != null && old.revision() >= revision) return false;
		Long cleared = marker.clearedSections.get(adapterId);
		if (cleared != null && cleared >= revision) return false;
		if (old == null && cleared == null && !newSectionAllowed(marker)) return false;
		marker.sections.remove(adapterId);
		marker.clearedSections.put(adapterId, revision);
		return true;
	}

	private static boolean newSectionAllowed(MarkerState marker) {
		if (marker.sectionHistoryFull) return false;
		if (marker.sections.size() + marker.clearedSections.size() < MAX_SECTION_HISTORY) return true;
		marker.sectionHistoryFull = true;
		return false;
	}

	/** Expiry retains and freezes existing sections; hard removal tombstones even unseen IDs. */
	public void clear(long epoch, long markerId, long revision, boolean expired) {
		if (epoch != this.epoch) return;
		if (expired) {
			MarkerState marker = markers.get(markerId);
			if (marker != null) { marker.frozen = true; return; }
		}
		forget(markerId, revision);
	}

	public @Unmodifiable Map<String, Entry> sections(long markerId) {
		@Nullable MarkerState marker = markers.get(markerId);
		return marker == null ? Map.of() : Map.copyOf(marker.sections);
	}

	/** Local eviction still remembers the ID: a delayed initial cannot resurrect it. */
	public void evict(long markerId) { forget(markerId, 0); }

	private void forget(long markerId, long revision) {
		@Nullable MarkerState removed = markers.remove(markerId);
		if (removed == null && !tombstones.containsKey(markerId)
			&& markers.size() + tombstones.size() >= MAX_MARKER_HISTORY) {
			markHistoryFull();
			return;
		}
		tombstones.merge(markerId, revision, Math::max);
	}

	private void markHistoryFull() {
		if (markerHistoryFull) return;
		markerHistoryFull = true;
		// This sticky transition is the frequency gate; only reset restores admission.
		Diagnostics.client().atNormal().report(Level.WARN, "presentation/history", "capacity-exhausted",
			"The client presentation store reached its marker history capacity, so existing markers remain usable while further distinct marker history is refused until the store resets for a new epoch.",
			() -> "epoch=" + epoch + " view=" + viewGeneration + " markers=" + markers.size()
				+ " tombstones=" + tombstones.size() + " limit=" + MAX_MARKER_HISTORY, null);
	}

	private boolean current(long epoch, long view) {
		return this.epoch == epoch && viewGeneration == view;
	}

	/** Server authorization replaces the previous mask, including for frozen values. */
	public void restrict(Map<String, Map<String, Set<String>>> mask) {
		restrict(mask, Map.of());
	}

	/** Child revocation deletes annotations/default refs, never keys inside an authorized root record. */
	public void restrict(Map<String, Map<String, Set<String>>> mask,
		Map<String, java.util.List<PresentationPropertyRef>> childBlack) {
		if (mask == null) mask = Map.of();
		final Map<String, Map<String, Set<String>>> authoritative = mask;
		for (MarkerState marker : markers.values()) {
			Set<PresentationPropertyRef> denied = Set.copyOf(childBlack.getOrDefault(marker.targetTypeId, java.util.List.of()));
			if (marker.defaultRef != null && denied.contains(marker.defaultRef)) marker.defaultRef = null;
			marker.sections.replaceAll((adapter, entry) -> {
				var fields = new HashMap<String, PresentationValue>();
				Set<String> allowed = authoritative.getOrDefault(marker.targetTypeId, Map.of())
					.getOrDefault(adapter, Set.of());
				entry.section().fields().forEach((id, value) -> {
					if (allowed.contains(id)) fields.put(id, value);
				});
				var annotations = new HashMap<PresentationPropertyRef, String>();
				entry.section().annotations().forEach((ref, type) -> {
					if (fields.containsKey(ref.fieldId()) && !denied.contains(ref)) annotations.put(ref, type);
				});
				return new Entry(entry.revision(),
					new PresentationSection(adapter, entry.section().schema(), fields, entry.section().stale(), annotations));
			});
		}
	}
}
