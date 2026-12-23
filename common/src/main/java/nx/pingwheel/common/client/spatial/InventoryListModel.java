package nx.pingwheel.common.client.spatial;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import nx.pingwheel.common.config.InventoryInteractionMode;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Pure ordering and selection model for the streamed inventory list.
 *
 * <p>Entries are supplied by a server store as discovery batches. The model
 * owns only presentation ordering: each resource group is kept separately,
 * ordered by quantity descending with a stable first-seen tie break. A pure
 * quantity update never moves an existing row; while the player has not
 * scrolled vertically a later batch that introduces new keys re-sorts that
 * group, and after a vertical scroll existing positions stay fixed while new
 * keys are sorted internally and appended to their group. Zero-count rows are
 * retained; sparse batches and zero counts never delete a row, while an
 * explicit lane revocation or reset removes only the affected keys. Closing
 * and reopening starts a fresh discovery order and re-sorts.
 *
 * <p>Full-mapping mode preserves the original screen-wide selection mapping:
 * the window is always derived by centering the selected row. Free mode keeps
 * an explicit window first row and selection slot: an ordinary visible hit
 * leaves the window fixed, whole-row wheel/edge glides move it minimally, and
 * data or capacity changes restore the selected key into its previous slot.
 * A row whose selected key truly disappears becomes a fallback pending explicit
 * user confirmation. Nothing here calls a clock, reads configuration, or
 * touches a renderer; the returned snapshot is immutable.
 */
@NotNullByDefault
public final class InventoryListModel {

	/** One discovered inventory row; {@code quality} is an opaque caller token. */
	public record Entry(InventoryResourceKind resourceKind, String key, String label, long count, @Nullable String quality) {
		public Entry(String key, String label, long count, @Nullable String quality) {
			this(InventoryResourceKind.ITEM, key, label, count, quality);
		}

		public Entry {
			Objects.requireNonNull(key, "key");
			Objects.requireNonNull(label, "label");
		}
	}

	/** Which list side owns Back and Forward. */
	public enum Side {
		LEFT,
		RIGHT
	}

	/** Frozen return/forward side pair for the current list entry. */
	public record Direction(Side back, Side forward) {

		public Direction {
			Objects.requireNonNull(back, "back");
			Objects.requireNonNull(forward, "forward");
		}
	}

	/** Separate discovery watermark; never derived from row counts. */
	public enum Status {
		UPDATING,
		COMPLETE
	}

	/** Immutable read model for the list renderer. */
	public record Snapshot(
		boolean open,
		@Unmodifiable List<Entry> entries,
		int selectedIndex,
		@Nullable String selectedKey,
		int windowFirst,
		Direction direction,
		Status status,
		double axisX,
		double glideBaseY
	) {}

	private static final class Row {
		final InventoryResourceKind resourceKind;

		final String key;
		final long sequence;
		String label;
		long count;
		@Nullable String quality;

		Row(Entry entry, long sequence) {
			this.resourceKind = entry.resourceKind();
			this.key = entry.key();
			this.sequence = sequence;
			this.label = entry.label();
			this.count = entry.count();
			this.quality = entry.quality();
		}
	}

	private final @NotNull InventoryInteractionMode mode;
	private int visibleRows;
	private final List<Row> rows = new ArrayList<>();
	private final Map<String, Row> byKey = new HashMap<>();

	private boolean open;
	private final Set<InventoryResourceKind> scrolledKinds = EnumSet.noneOf(InventoryResourceKind.class);
	private boolean backHoverFocused;
	private long nextSequence;
	private @Nullable String selectedKey;
	private double wheelRemainder;
	private double axisX;
	private double glideBaseY;
	private Direction direction = new Direction(Side.LEFT, Side.RIGHT);
	private Status status = Status.UPDATING;
	private int windowFirst;
	private boolean confirmationPending;

	public InventoryListModel(int visibleRows) {
		this(visibleRows, InventoryInteractionMode.FULL_MAPPING);
	}

	public InventoryListModel(int visibleRows, @NotNull InventoryInteractionMode mode) {
		if (visibleRows <= 0) {
			throw new IllegalArgumentException("visibleRows must be positive");
		}

		this.visibleRows = visibleRows;
		this.mode = Objects.requireNonNull(mode, "mode");
	}

	public int visibleRows() {
		return visibleRows;
	}

	/** Non-input rewindowing: keeps the key, discovery freeze, ordering and wheel fraction. */
	public void setVisibleRows(int visibleRows) {
		if (visibleRows <= 0) throw new IllegalArgumentException("visibleRows must be positive");
		int oldSlot = 0;
		if (freeMode()) {
			int oldIndex = selectedIndex();
			oldSlot = oldIndex >= 0 ? oldIndex - windowFirst() : 0;
		}
		this.visibleRows = visibleRows;
		if (freeMode()) restoreSlot(oldSlot);
	}

	public boolean isOpen() {
		return open;
	}

	/**
	 * Starts a fresh discovery order from the initial streamed batch, freezes
	 * the list geometry and return-side bearing, and selects the first row.
	 * A close/reopen always re-sorts the newly discovered entries.
	 */
	public void open(List<Entry> discovered, double axisX, double glideBaseY, double parentBearingDegrees) {
		Objects.requireNonNull(discovered, "discovered");

		open = true;
		scrolledKinds.clear();
		backHoverFocused = false;
		nextSequence = 0L;
		wheelRemainder = 0.0;
		selectedKey = null;
		rows.clear();
		byKey.clear();
		windowFirst = 0;
		confirmationPending = false;
		this.axisX = axisX;
		this.glideBaseY = glideBaseY;
		this.direction = directionFor(parentBearingDegrees);
		this.status = Status.UPDATING;

		for (Entry entry : discovered) {
			Row row = new Row(Objects.requireNonNull(entry, "entry"), nextSequence++);
			rows.add(row);
			byKey.put(row.key, row);
		}

		sortByQuantity();
		selectFirstIfUnset();
	}

	/** Ends the session; a later {@link #open} starts a fresh discovery order. */
	public void close() {
		open = false;
		scrolledKinds.clear();
		backHoverFocused = false;
		rows.clear();
		byKey.clear();
		selectedKey = null;
		wheelRemainder = 0.0;
		windowFirst = 0;
		confirmationPending = false;
	}

	/**
	 * Rigid user-return translation: moves only the frozen panel axis and base
	 * row origin. Entries, selected key, window, ordering/discovery state,
	 * wheel remainder, status and side orientation are preserved.
	 */
	public void translate(double deltaX, double deltaY) {
		if (!Double.isFinite(deltaX) || !Double.isFinite(deltaY)) {
			return;
		}

		axisX += deltaX;
		glideBaseY += deltaY;
	}

	/**
	 * Merges a streamed batch. Existing keys are updated in place and never
	 * reorder. New keys re-sort their group while the player has not scrolled
	 * it, and are internally sorted then appended once the player has.
	 *
	 * @return whether the batch introduced at least one new key
	 */
	public boolean applyBatch(List<Entry> batch) {
		Objects.requireNonNull(batch, "batch");

		if (!open) {
			return false;
		}

		int oldSlot = 0;
		if (freeMode()) {
			int oldIndex = selectedIndex();
			oldSlot = oldIndex >= 0 ? oldIndex - windowFirst() : 0;
		}
		boolean introduced = mergeBatch(batch);
		if (freeMode()) restoreSlot(oldSlot);
		return introduced;
	}

	private boolean mergeBatch(List<Entry> batch) {
		List<Row> appended = new ArrayList<>();

		for (Entry entry : batch) {
			Objects.requireNonNull(entry, "entry");
			@Nullable Row existing = byKey.get(entry.key());

			if (existing != null) {
				// A pure quantity (or label/quality) update keeps its row.
				existing.label = entry.label();
				existing.count = entry.count();
				existing.quality = entry.quality();
			} else {
				Row row = new Row(entry, nextSequence++);
				// Index immediately so a duplicate key in this same batch, or a
				// later batch, updates this row instead of creating a twin.
				byKey.put(row.key, row);
				appended.add(row);
			}
		}

		if (appended.isEmpty()) {
			selectFirstIfUnset();
			return false;
		}

		for (InventoryResourceKind kind : InventoryResourceKind.values()) {
			List<Row> additions = appended.stream().filter(row -> row.resourceKind == kind).sorted(byQuantity()).toList();
			if (additions.isEmpty()) continue;
			int end = 0;
			while (end < rows.size() && rows.get(end).resourceKind.ordinal() <= kind.ordinal()) end++;
			rows.addAll(end, additions);
			if (!scrolledKinds.contains(kind)) {
				List<Row> group = rows.stream().filter(row -> row.resourceKind == kind).sorted(byQuantity()).toList();
				int index = 0;
				for (int i = 0; i < rows.size(); i++) if (rows.get(i).resourceKind == kind) rows.set(i, group.get(index++));
			}
		}

		selectFirstIfUnset();
		return true;
	}

	/** Lane reset/revocation removes only its keys, retaining surviving navigation and discovery order. */
	public void retainKeys(Set<String> retained) {
		applyProjection(List.of(), retained, Set.of());
	}

	/** Apply a final lane projection before adjudicating selection; intermediate removal is not discovery. */
	public void applyProjection(List<Entry> batch, Set<String> retained, Set<InventoryResourceKind> reset) {
		Objects.requireNonNull(batch, "batch");
		Objects.requireNonNull(retained, "retained");
		Objects.requireNonNull(reset, "reset");
		if (!open) return;
		int oldIndex = selectedIndex();
		int oldSlot = 0;
		@Nullable String oldSelectedKey = null;
		if (freeMode()) {
			oldSlot = oldIndex >= 0 ? oldIndex - windowFirst() : 0;
			oldSelectedKey = selectedKey;
		}
		@Nullable String fallbackKey = survivingFallbackKey(retained, reset, oldIndex);
		rows.removeIf(row -> !retained.contains(row.key) || reset.contains(row.resourceKind));
		byKey.values().removeIf(row -> !retained.contains(row.key) || reset.contains(row.resourceKind));
		resetKinds(reset);
		mergeBatch(batch);
		// Only a genuinely lost final key uses the established surviving-row fallback.
		// A key reintroduced by the final reset batch never leaves selection.
		adjudicateFallback(oldIndex, fallbackKey);
		if (oldSelectedKey != null && !byKey.containsKey(oldSelectedKey)) confirmationPending = true;
		if (freeMode()) restoreSlot(oldSlot);
	}

	private @Nullable String survivingFallbackKey(Set<String> retained, Set<InventoryResourceKind> reset, int oldIndex) {
		@Nullable String fallbackKey = null;
		int survivingIndex = 0;
		for (Row row : rows) {
			if (retained.contains(row.key) && !reset.contains(row.resourceKind)
				&& survivingIndex++ <= Math.max(0, oldIndex)) fallbackKey = row.key;
		}
		return fallbackKey;
	}

	private void adjudicateFallback(int oldIndex, @Nullable String fallbackKey) {
		if (selectedKey == null || byKey.containsKey(selectedKey)) return;
		if (fallbackKey != null) selectedKey = fallbackKey;
		else if (!rows.isEmpty()) selectedKey = rows.get(Math.max(0, Math.min(oldIndex, rows.size() - 1))).key;
		else selectedKey = null;
	}

	/**
	 * Restores the final selected key into an explicit previous slot. Sessions
	 * call this after both data and capacity changed in one update, because
	 * each of those individual operations can only preserve its own slot.
	 */
	public void restoreSlot(int previousSlot) {
		if (!freeMode()) return;
		if (!open) {
			windowFirst = 0;
			return;
		}
		int index = selectedIndex();
		if (rows.isEmpty() || index < 0) {
			windowFirst = 0;
			return;
		}
		windowFirst = restoredFirst(index, previousSlot, rows.size(), Math.min(rows.size(), visibleRows));
	}

	/**
	 * Pure slot-restoration rule shared with layout capacity shrinking.
	 * Returns zero for an empty list.
	 */
	public static int restoredFirst(int selectedIndex, int previousSlot, int total, int capacity) {
		if (total <= 0 || capacity <= 0) return 0;
		int visible = Math.min(capacity, total);
		int selected = Math.max(0, Math.min(selectedIndex, total - 1));
		int slot = Math.max(0, Math.min(previousSlot, visible - 1));
		return Math.max(0, Math.min(selected - slot, total - visible));
	}

	public void resetKinds(Set<InventoryResourceKind> kinds) {
		scrolledKinds.removeAll(kinds);
	}

	/** Updates one existing row count in place; never reorders. */
	public boolean updateCount(String key, long count) {
		Row row = byKey.get(key);

		if (row == null) {
			return false;
		}

		row.count = count;
		return true;
	}

	/** Selects by index, clamped to the list bounds. */
	public void select(int index) {
		if (rows.isEmpty()) {
			selectedKey = null;
			if (freeMode()) windowFirst = 0;
			return;
		}

		int target = Math.max(0, Math.min(index, rows.size() - 1));
		selectedKey = rows.get(target).key;
		markScrolled();
	}

	/** Selects an existing key; returns whether it was found. */
	public boolean select(String key) {
		Objects.requireNonNull(key, "key");

		if (!byKey.containsKey(key)) {
			return false;
		}

		if (!key.equals(selectedKey)) {
			selectedKey = key;
			markScrolled();
			if (freeMode()) revealSelection(selectedIndex());
		}

		return true;
	}

	/**
	 * Selects the requested row on page zero without browsing. The session
	 * calls this once when the first usable layout becomes available; it never
	 * freezes discovery ordering or confirms a pending fallback.
	 */
	public void initializeSelection(int index) {
		if (!open || rows.isEmpty()) return;
		int firstScreenRows = Math.min(rows.size(), visibleRows);
		int target = Math.max(0, Math.min(index, firstScreenRows - 1));
		selectedKey = rows.get(target).key;
		if (freeMode()) windowFirst = 0;
	}

	/** Moves the selection by whole rows; returns the rows actually moved. */
	public int glide(int steps) {
		return moveSelection(steps);
	}

	/**
	 * Adds a fractional wheel row delta, applies any whole rows, and returns
	 * the rows actually moved. Suppressed entirely while a Back hover is
	 * focused, so no stale remainder is kept.
	 */
	public int wheel(float rowDelta) {
		if (backHoverFocused) {
			return 0;
		}
		if (freeMode() && !Float.isFinite(rowDelta)) return 0;
		if (rowDelta != 0.0f) markScrolled();
		if (rows.isEmpty()) return 0;

		wheelRemainder += rowDelta;
		int steps = (int) wheelRemainder;
		wheelRemainder -= steps;

		if (steps == 0) {
			return 0;
		}

		return moveSelection(steps);
	}

	public void setBackHoverFocused(boolean focused) {
		this.backHoverFocused = focused;
	}

	/** A fractional or boundary-limited vertical scroll still freezes discovery positions. */
	public void markScrolled() {
		if (open) {
			@Nullable Row selected = byKey.get(selectedKey);
			if (selected != null) scrolledKinds.add(selected.resourceKind);
			else scrolledKinds.addAll(EnumSet.allOf(InventoryResourceKind.class));
		}
	}

	public boolean isBackHoverFocused() {
		return backHoverFocused;
	}

	/** Whether a fallback row still awaits a genuine user confirmation. */
	public boolean needsConfirmation() {
		return freeMode() && confirmationPending;
	}

	/**
	 * Explicitly confirms the current fallback after genuine user input. Only
	 * an existing row can clear the pending state; programmatic selection and
	 * scrolling never call this on the user's behalf.
	 */
	public void confirmSelection() {
		if (freeMode() && !rows.isEmpty() && selectedIndex() >= 0) confirmationPending = false;
	}

	public void setStatus(Status status) {
		this.status = Objects.requireNonNull(status, "status");
	}

	public Status status() {
		return status;
	}

	public int size() {
		return rows.size();
	}

	public int selectedIndex() {
		if (selectedKey == null) {
			return -1;
		}

		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).key.equals(selectedKey)) {
				return i;
			}
		}

		return -1;
	}

	/** Returns the row key at a legal index without exposing mutable row state. */
	@Nullable String keyAt(int index) {
		return index >= 0 && index < rows.size() ? rows.get(index).key : null;
	}

	public @Nullable String selectedKey() {
		return selectedKey;
	}

	/** First visible row: free keeps its explicit slot window; full mapping centers selection. */
	public int windowFirst() {
		if (!freeMode()) {
			if (rows.isEmpty() || rows.size() <= visibleRows) {
				return 0;
			}

			int index = Math.max(0, selectedIndex());
			int maxFirst = rows.size() - visibleRows;
			return Math.max(0, Math.min(index - visibleRows / 2, maxFirst));
		}
		if (rows.isEmpty() || rows.size() <= visibleRows) return 0;
		return Math.max(0, Math.min(windowFirst, rows.size() - visibleRows));
	}

	public Direction direction() {
		return direction;
	}

	/** The frozen return-side rule: vertical parents keep Back left. */
	public static Direction directionFor(double parentBearingDegrees) {
		double bearing = normalize(parentBearingDegrees);
		boolean vertical = bearing < 3.0 || bearing > 357.0 || Math.abs(bearing - 180.0) < 3.0;

		if (vertical) {
			return new Direction(Side.LEFT, Side.RIGHT);
		}

		if (bearing > 0.0 && bearing < 180.0) {
			return new Direction(Side.RIGHT, Side.LEFT);
		}

		return new Direction(Side.LEFT, Side.RIGHT);
	}

	/** Immutable snapshot of the current rows and selection state. */
	public Snapshot snapshot() {
		List<Entry> entries = new ArrayList<>(rows.size());

		for (Row row : rows) {
			entries.add(new Entry(row.resourceKind, row.key, row.label, row.count, row.quality));
		}

		return new Snapshot(
			open,
			List.copyOf(entries),
			selectedIndex(),
			selectedKey,
			windowFirst(),
			direction,
			status,
			axisX,
			glideBaseY);
	}

	private boolean freeMode() {
		return mode == InventoryInteractionMode.FREE;
	}

	private void revealSelection(int selectedIndex) {
		if (!freeMode() || rows.isEmpty() || selectedIndex < 0 || selectedIndex >= rows.size()) return;
		int capacity = Math.min(rows.size(), visibleRows);
		int maxFirst = rows.size() - capacity;
		int lower = Math.max(0, selectedIndex - capacity + 1);
		int upper = Math.min(selectedIndex, maxFirst);
		windowFirst = Math.max(lower, Math.min(windowFirst, upper));
	}

	private void selectFirstIfUnset() {
		if (selectedKey == null && !rows.isEmpty()) {
			selectedKey = rows.get(0).key;
		}
	}

	private int moveSelection(int steps) {
		if (steps == 0) {
			return 0;
		}
		// An attempted vertical scroll freezes positions even at an end stop or
		// before the first partial batch arrives.
		markScrolled();
		if (rows.isEmpty()) {
			if (freeMode()) windowFirst = 0;
			return 0;
		}

		int current = Math.max(0, selectedIndex());
		int target = (int) Math.max(0L, Math.min((long) current + steps, rows.size() - 1L));
		int moved = target - current;

		if (moved != 0) {
			selectedKey = rows.get(target).key;
			markScrolled();
		}
		if (freeMode()) revealSelection(target);

		return moved;
	}

	private void sortByQuantity() {
		rows.sort(byQuantity());
	}

	private static Comparator<Row> byQuantity() {
		return Comparator.comparing((Row row) -> row.resourceKind)
			.thenComparing(Comparator.comparingLong((Row row) -> row.count).reversed())
			.thenComparingLong(row -> row.sequence);
	}

	private static double normalize(double degrees) {
		return ((degrees % 360.0) + 360.0) % 360.0;
	}
}
