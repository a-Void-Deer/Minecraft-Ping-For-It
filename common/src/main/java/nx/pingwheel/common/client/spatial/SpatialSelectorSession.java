package nx.pingwheel.common.client.spatial;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import nx.pingwheel.common.presentation.inventory.InventoryFailureReason;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.presentation.inventory.client.ClientInventoryDiagnostics;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import nx.pingwheel.common.config.SpatialSelectorSettings;
import nx.pingwheel.common.domain.BlockFace;
import nx.pingwheel.common.domain.PingType;
import nx.pingwheel.common.domain.ResolvedTarget;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.domain.TargetTypeCatalog;
import nx.pingwheel.common.interaction.cancel.WorldVector;
import nx.pingwheel.common.interaction.CapturedPingContext;
import nx.pingwheel.common.interaction.InteractionToken;
import nx.pingwheel.common.interaction.state.SelectorReleaseProposal.Admission;
import nx.pingwheel.common.interaction.candidate.PreciseTargetType;
import nx.pingwheel.common.presentation.PresentationLimits;
import nx.pingwheel.common.presentation.PresentationPropertyIntent;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import nx.pingwheel.common.presentation.PresentationValue;
import nx.pingwheel.common.render.SpatialInventoryLayout;
import nx.pingwheel.common.render.SpatialInventoryView;
import nx.pingwheel.common.render.SpatialInventoryView.Status;

/**
 * Headless native selector facade over the radial controller and streamed list.
 * Capture allocation, observations, authorization, networking and actual-open
 * lifecycle guards are external. This instance can open and release only once.
	 * All pointer/layout positions are GUI-centre-relative; an opaque level identity
	 * fences live updates but grants no world access to this model.
 *
 * @param <R> detached opaque inventory-selection reference owned by the backend
 */
public final class SpatialSelectorSession<R> implements NativeSelectorInput.Sink {

	/** Narrow capture port, not another identity model or candidate allocator. */
	public record CapturedTarget(String candidateId, ResolvedTarget resolvedTarget,
		Optional<BlockFace> face, Optional<WorldVector> hit) {
		public CapturedTarget {
			requireId(candidateId);
			Objects.requireNonNull(resolvedTarget); Objects.requireNonNull(face); Objects.requireNonNull(hit);
			if (face.isPresent() && !(resolvedTarget.target() instanceof Target.BlockTarget)
				&& !(resolvedTarget.target() instanceof Target.ExternalBlockTarget))
				throw new IllegalArgumentException("a hit face belongs only to an ordinary or external block");
			hit.ifPresent(point -> {
				if (!Double.isFinite(point.x()) || !Double.isFinite(point.y()) || !Double.isFinite(point.z()))
					throw new IllegalArgumentException("hit must be finite");
			});
		}
	}

	/** A target/request/session fence supplied by the observation owner. */
	public record ContentFence(long selectorSession, long requestId, long previewSession, String candidateId) {
		public ContentFence { requireId(candidateId); }
	}

	/**
	 * Only already-authorized detached values and effective property Ping Types
	 * enter here. {@code groupPath} is the declared navigation-group chain this
	 * entry renders under; an empty path keeps the established top-level row.
	 */
	public record Property(String id, String labelKey, PresentationPropertyRef ref,
		PresentationValue observedValue, List<PingType> allowedTypes, PingType defaultType, List<String> groupPath) {
		public Property {
			requireId(id); Objects.requireNonNull(labelKey); Objects.requireNonNull(ref); Objects.requireNonNull(observedValue);
			PresentationLimits.validate(observedValue);
			allowedTypes = checkedTypes(allowedTypes, defaultType);
			groupPath = List.copyOf(Objects.requireNonNull(groupPath));
		}

		/** Convenience for a top-level property that renders without a navigation group. */
		public Property(String id, String labelKey, PresentationPropertyRef ref,
			PresentationValue observedValue, List<PingType> allowedTypes, PingType defaultType) {
			this(id, labelKey, ref, observedValue, allowedTypes, defaultType, List.of());
		}
	}

	/**
	 * One declared pure-navigation content group. Its own entry never commits an
	 * action. {@code path} is the stable group-step chain from the content root,
	 * one element per nesting level; every property whose {@code groupPath}
	 * starts with it renders below it. A group with no visible member choice is
	 * omitted instead of becoming a dead selectable root.
	 */
	public record ContentGroup(List<String> path, String labelKey) {
		public ContentGroup {
			path = List.copyOf(Objects.requireNonNull(path));
			Objects.requireNonNull(labelKey);
			if (path.isEmpty()) throw new IllegalArgumentException("empty content group path");
			for (String step : path) requireId(step);
		}
	}

	/**
	 * Count is display-only; null is unknown, never synthesized to zero or sent.
	 * {@code displayJson} is the immutable server-bounded encoded display value;
	 * null keeps the native registry-name fallback.
	 */
	public record InventoryRow<R>(InventoryResourceKind resourceKind, String key, String label, @Nullable Long count, @Nullable String itemId,
		@Nullable String displayJson, Status quality, R reference) {
		public InventoryRow {
			requireId(key); Objects.requireNonNull(label); Objects.requireNonNull(quality); Objects.requireNonNull(reference);
			if (count != null && count < 0) throw new IllegalArgumentException("negative display count");
		}

		/** Compatibility form without encoded display data. */
		public InventoryRow(String key, String label, @Nullable Long count, @Nullable String itemId, Status quality, R reference) {
			this(InventoryResourceKind.ITEM, key, label, count, itemId, null, quality, reference);
		}
		public InventoryRow(String key, String label, @Nullable Long count, @Nullable String itemId, @Nullable String displayJson, Status quality, R reference) {
			this(InventoryResourceKind.ITEM, key, label, count, itemId, displayJson, quality, reference);
		}
	}
	public record InventoryGroup(InventoryResourceKind resourceKind, String labelKey, Status status,
		@Unmodifiable List<PingType> allowedTypes, @Nullable PingType defaultType, boolean reset, @Nullable Component statusMessage) {
		public InventoryGroup(InventoryResourceKind resourceKind, String labelKey, Status status,
			List<PingType> allowedTypes, @Nullable PingType defaultType, boolean reset) {
			this(resourceKind, labelKey, status, List.copyOf(allowedTypes), defaultType, reset, null);
		}
		public InventoryGroup { allowedTypes = checkedTypes(allowedTypes, defaultType); }
	}

	/** Rows may be a sparse discovery/update batch; status owns completeness independently. */
	public record InventoryPreview<R>(String labelKey, Status status, @Unmodifiable List<InventoryRow<R>> rows,
		@Unmodifiable List<PingType> allowedItemTypes, @Nullable PingType defaultItemType,
		@Unmodifiable List<InventoryGroup> resourceGroups, @Nullable Component statusMessage,
		@Nullable InventoryFailureReason terminalReason) {
		public InventoryPreview(String labelKey, Status status, List<InventoryRow<R>> rows, List<PingType> allowedItemTypes,
			@Nullable PingType defaultItemType, List<InventoryGroup> resourceGroups) {
			this(labelKey, status, List.copyOf(rows), List.copyOf(allowedItemTypes), defaultItemType, List.copyOf(resourceGroups), null, null);
		}
		public InventoryPreview(String labelKey, Status status, List<InventoryRow<R>> rows, List<PingType> allowedItemTypes,
			@Nullable PingType defaultItemType, List<InventoryGroup> resourceGroups, @Nullable Component statusMessage) {
			this(labelKey, status, List.copyOf(rows), List.copyOf(allowedItemTypes), defaultItemType, List.copyOf(resourceGroups),
				statusMessage, null);
		}
		public InventoryPreview(String labelKey, Status status, List<InventoryRow<R>> rows, List<PingType> allowedItemTypes, @Nullable PingType defaultItemType) {
			this(labelKey, status, rows, allowedItemTypes, defaultItemType, List.of());
		}
		public InventoryPreview {
			resourceGroups = List.copyOf(resourceGroups);
			Objects.requireNonNull(labelKey); Objects.requireNonNull(status); rows = List.copyOf(rows);
			allowedItemTypes = checkedTypes(allowedItemTypes, defaultItemType);
			Set<String> seen = new HashSet<>();
			for (InventoryRow<R> row : rows)
				if (!seen.add(row.key())) throw new IllegalArgumentException("duplicate inventory row");
		}
		public @Unmodifiable List<PingType> allowed(InventoryResourceKind kind) {
			return resourceGroups.isEmpty() ? allowedItemTypes : resourceGroups.stream().filter(group -> group.resourceKind() == kind
				&& !unavailable(group.status())).findFirst().map(InventoryGroup::allowedTypes).orElse(List.of());
		}
		public @Nullable PingType defaultType(InventoryResourceKind kind) {
			return resourceGroups.isEmpty() ? defaultItemType : resourceGroups.stream().filter(group -> group.resourceKind() == kind
				&& !unavailable(group.status())).map(InventoryGroup::defaultType).filter(Objects::nonNull).findFirst().orElse(null);
		}
	}

	/**
	 * A complete authorized property projection, its declared pure-navigation
	 * groups, and an optional sparse inventory batch. An
	 * unavailable/invalid/expired update, or reset, clears old rows and
	 * references before applying data. Revision is monotonic within this fence.
	 * Every property group path must be declared together with its full ancestor
	 * chain, and a group path that no property references is inert.
	 */
	public record ContentProjection<R>(ContentFence fence, long revision, boolean reset, Status status,
		List<Property> properties, @Nullable InventoryPreview<R> inventory, List<ContentGroup> groups) {
		public ContentProjection {
			Objects.requireNonNull(fence); Objects.requireNonNull(status); properties = List.copyOf(properties);
			groups = List.copyOf(Objects.requireNonNull(groups));
			Set<String> seen = new HashSet<>();
			for (Property property : properties)
				if (!seen.add(property.id())) throw new IllegalArgumentException("duplicate property");
			Set<List<String>> declared = new HashSet<>();
			for (ContentGroup group : groups)
				if (!declared.add(group.path())) throw new IllegalArgumentException("duplicate content group");
			for (ContentGroup group : groups)
				for (int depth = 1; depth < group.path().size(); depth++)
					if (!declared.contains(group.path().subList(0, depth)))
						throw new IllegalArgumentException("content group parent is not declared");
			for (Property property : properties)
				for (int depth = 1; depth <= property.groupPath().size(); depth++)
					if (!declared.contains(property.groupPath().subList(0, depth)))
						throw new IllegalArgumentException("property group is not declared");
		}

		/** Convenience for a projection without navigation groups. */
		public ContentProjection(ContentFence fence, long revision, boolean reset, Status status,
			List<Property> properties, @Nullable InventoryPreview<R> inventory) {
			this(fence, revision, reset, status, properties, inventory, List.of());
		}
	}

	/**
	 * Must prefer actual authorized local observations and use server fallback only
	 * when local observation is unavailable. Null means no new update, not a clear;
	 * resets/unavailability must be returned explicitly. No raw sender/store port.
	 */
	@FunctionalInterface
	public interface ContentPort<R> {
		ContentProjection<R> read(CapturedTarget target, ContentFence fence);
	}

	/** Immutable layout supplied by the native layout owner, not prototype row literals. */
	public record ListGeometry(int visibleRows, double width, double headerHeight, double rowHeight,
		double footerHeight, double childClearance) {
		public ListGeometry {
			if (visibleRows <= 0 || !positive(width) || !positive(rowHeight)
				|| !nonNegative(headerHeight) || !nonNegative(footerHeight) || !positive(childClearance))
				throw new IllegalArgumentException("invalid list geometry");
		}
		public SpatialInventoryLayout layout(SpatialInventoryView view) {
			return SpatialInventoryLayout.of(view, 0.0, 0.0, width, headerHeight, rowHeight, footerHeight);
		}
		/** Copy dimensions from the native renderer's logical layout, never animated paint geometry. */
		public static ListGeometry fromLayout(int visibleRows, SpatialInventoryLayout layout, double childClearance) {
			return new ListGeometry(visibleRows, layout.width(), layout.headerHeight(), layout.rowHeight(),
				layout.footerHeight(), childClearance);
		}
		public static ListGeometry fromMetrics(SpatialInventoryLayout.Metrics metrics, double childClearance) {
			return new ListGeometry(metrics.visibleRows(), metrics.width(), metrics.headerHeight(), metrics.rowHeight(),
				metrics.footerHeight(), childClearance);
		}
	}

	/** Frozen radial/list frame; session/list keys fence transition identities across opens. */
	public record Snapshot(boolean active, String sessionKey, SpatialSelectorSettings.Snapshot settings,
		ContentFence contentFence, Status contentStatus, SpatialController.Snapshot radial,
		InventoryListModel.Snapshot inventory, SpatialInventoryView inventoryView, PreciseFrame preciseFrame,
		SpatialController.Viewport viewport) {
		public Snapshot(boolean active, String sessionKey, SpatialSelectorSettings.Snapshot settings,
			ContentFence contentFence, Status contentStatus, SpatialController.Snapshot radial,
			InventoryListModel.Snapshot inventory, SpatialInventoryView inventoryView, PreciseFrame preciseFrame) {
			this(active, sessionKey, settings, contentFence, contentStatus, radial, inventory, inventoryView, preciseFrame, null);
		}
	}

	/** Detached atomic paint payload, including each candidate's own capture ray and generation-scoped ID. */
	public record PreciseFrame(long revision, Map<String, CapturedTarget> choices, Map<String, CapturedPingContext> contexts) {
		public PreciseFrame { choices = Map.copyOf(choices); contexts = Map.copyOf(contexts); }
	}

	private final CapturedTarget ordinary;
	private Map<String, CapturedTarget> precise;
	private InteractionToken liveToken;
	private Object liveLevel;
	private PreciseFrame preciseFrame, issuedPreciseFrame, presentedPreciseFrame;
	private final SpatialSelectorSettings.Snapshot settings;
	private final double pointerSensitivity;
	private final ContentFence fence;
	private final ContentPort<R> contentPort;
	private ListGeometry geometry;
	private final InventoryListModel list;
	private final InventoryGesture gesture;
	private final SpatialController radial;
	private final String sessionKey;
	private final String contentMenu;
	private final String inventoryMenu;
	private final Map<String, SelectorIntent<R>> actions = new HashMap<>();
	private final Map<String, InventoryRow<R>> rows = new LinkedHashMap<>();
	private final Map<String, PreparedDisplay> displays = new HashMap<>();
	private Function<SpatialInventoryView.Row, SpatialInventoryView.RowDisplay> displayProjection;
	private Function<SpatialInventoryView, ListGeometry> geometryMeasurement;
	private record PreparedDisplay(String itemId, String label, String json, SpatialInventoryView.RowDisplay display) {}
	private ContentProjection<R> projection;
	private @Nullable InventoryPreview<R> preview;
	private boolean opened;
	private boolean active;
	private boolean revisionSeen;
	private long revision;
	private boolean listWasActive;
	private String itemKey;
	private double itemAnchorY = Double.NaN;
	private double itemClearance;
	private long returnSequence;
	private double returnTranslationX;
	private double returnTranslationY;
	private SpatialController.Viewport viewport;
	private boolean listAlignmentPending;
	/** Diagnostic-only transition key; never participates in content or navigation decisions. */
	private @Nullable String loggedInventoryDisableKey;

	/** Bounded DEEP/DEBUG list and row-projection diagnostics; never drives behavior. */
	private final SpatialInventoryDiagnostics inventoryDiagnostics = new SpatialInventoryDiagnostics();
	private boolean inventoryProjectionDirty;

	/** Precise allocations are copied as-is in catalog order; acquisition/nonreuse is external. */
	public SpatialSelectorSession(CapturedTarget ordinary, Map<String, CapturedTarget> precise,
		SpatialSelectorSettings.Snapshot settings, ContentFence fence, ContentPort<R> contentPort,
		ListGeometry geometry) {
		this.ordinary = Objects.requireNonNull(ordinary);
		this.precise = Map.copyOf(precise);
		this.settings = Objects.requireNonNull(settings);
		pointerSensitivity = settings.virtualPointerSensitivity().doubleValue();
		this.fence = Objects.requireNonNull(fence);
		this.contentPort = Objects.requireNonNull(contentPort);
		this.geometry = Objects.requireNonNull(geometry);
		if (!fence.candidateId().equals(ordinary.candidateId())) throw new IllegalArgumentException("wrong content target");
		for (Map.Entry<String, CapturedTarget> allocation : this.precise.entrySet()) {
			if (!preciseSlot(allocation.getKey()).matches(allocation.getValue().resolvedTarget()))
				throw new IllegalArgumentException("precise allocation has wrong type");
		}
		sessionKey = "selector:" + fence.selectorSession();
		contentMenu = sessionKey + ":content";
		inventoryMenu = contentMenu + ":inventory";
		list = new InventoryListModel(geometry.visibleRows());
		itemClearance = geometry.childClearance();
		var tuning = new SpatialController.Tuning(settings.deadzone(), settings.stroke(),
			settings.dwellMillis(), settings.backGestureAwarenessDisabled(), settings.effectiveBackDwellMillis(),
			settings.trailLength(), settings.gestureAwarenessEnabled());
		gesture = new InventoryGesture(list, tuning.deadzone(), tuning.stroke(), tuning.backGesturesEnabled());
		radial = new SpatialController(buildRoot(), tuning, inventoryMenu);
	}

	public boolean open(long nowMillis) {
		if (opened) return false;
		opened = true; active = true;
		loggedInventoryDisableKey = null;
		inventoryDiagnostics.clear();
		inventoryProjectionDirty = false;
		radial.start(nowMillis);
		pollContent(nowMillis);
		return true;
	}

	/** Publish the frame's exact projection, or updated dimensions with its last published offset. */
	public void constrainPointer(SpatialController.Viewport viewport, long nowMillis) {
		@Nullable SpatialController.Viewport previous = this.viewport;
		var pointer = radial.snapshot().pointer();
		this.viewport = Objects.requireNonNull(viewport);
		boolean corrected = radial.constrainPointer(viewport, nowMillis);
		if (corrected && isListActive()) gesture.resetBackEvidence();
		if (previous == null || previous.height() != viewport.height()) listAlignmentPending = true;
		else if (isListActive() && !listAlignmentPending && previous.viewY() != viewport.viewY()) {
			// A projection translation changes coordinates, not the actual screen Y
			// or the physical displacement already earned inside the selected bin.
			alignListY(pointer.y() + previous.viewY() - viewport.viewY(), viewport, nowMillis);
		}
		alignListPointer(nowMillis);
	}

	private void alignListPointer(long nowMillis) {
		if (!isListActive()) return;
		if (listAlignmentPending && viewport != null) {
			alignListY(gesture.selectedY(viewport), viewport, nowMillis);
			listAlignmentPending = false;
		}
		boolean backFocused = gesture.isBackSideFocused();
		list.setBackHoverFocused(backFocused);
		radial.alignExternalBack(backFocused, gesture.backStrokeReached());
	}

	private void alignListY(double y, SpatialController.Viewport currentViewport, long nowMillis) {
		var pointer = radial.snapshot().pointer();
		var aligned = currentViewport.confine(new SpatialController.Point(pointer.x(), y));
		if (aligned.equals(pointer)) return;
		radial.alignExternalPointer(aligned.x(), aligned.y(), nowMillis);
		gesture.resetBackEvidence();
	}

	/** Settles raw GUI movement from either the pre-open trajectory or owned live input. */
	@Override
	public void moveGui(double deltaX, double deltaY, long nowMillis) {
		if (!active || !Double.isFinite(deltaX) || !Double.isFinite(deltaY)) return;
		if (isListActive()) {
			alignListPointer(nowMillis);
			var before = radial.snapshot().pointer();
			boolean wasBackFocused = gesture.isBackSideFocused();
			double rawDx = gesture.horizontalDelta(deltaX, deltaY);
			double requestedDx = scalePointerDelta(rawDx);
			var effective = radial.moveExternalPointerWithoutTrail(requestedDx, 0, nowMillis);
			var state = radial.snapshot();
			var after = state.pointer();
			var panel = listLayout();
			double left = panel.centerX() - panel.width() / 2, right = panel.centerX() + panel.width() / 2;
			@Nullable SpatialController.Viewport currentViewport = viewport;
			InventoryGesture.Action navigation = gesture.moveHorizontal(rawDx, requestedDx, before.x(), after.x(), left, right,
				currentViewport, pointerSensitivity);
			if (currentViewport != null) {
				double admittedRawDy = gesture.verticalDelta(deltaY);
				var vertical = radial.moveExternalPointerWithoutTrail(0, scalePointerDelta(admittedRawDy), nowMillis);
				if (vertical.y() != 0) {
					after = radial.snapshot().pointer();
					gesture.selectAt(after.y(), currentViewport);
				}
			}
			var menu = state.menus().getLast();
			double parentDistance = Math.hypot(menu.parentOrigin().x() - menu.origin().x(), menu.parentOrigin().y() - menu.origin().y());
			boolean backHit = gesture.sampleBack(before, after, requestedDx, scalePointerDelta(deltaY), wasBackFocused, navigation,
				left, right, panel.centerY(), parentDistance, currentViewport, nowMillis);
			boolean backFocused = gesture.isBackSideFocused();
			list.setBackHoverFocused(backFocused);
			// Raw screen-edge extrapolation is navigation progress, not a physical
			// leave of Back. Only actual filtered X movement can release its latch.
			if (!radial.updateExternalBack(backFocused, gesture.backStrokeReached(), nowMillis, effective.x() != 0, backHit)
				&& navigation == InventoryGesture.Action.FORWARD) enterItem(nowMillis);
		} else radial.movePhysical(scalePointerDelta(deltaX), scalePointerDelta(deltaY), nowMillis);
		synchronizeNavigation(nowMillis);
	}

	private double scalePointerDelta(double rawDelta) {
		// Do not turn a valid huge sample into non-finite input the controller rejects.
		return Math.clamp(rawDelta * pointerSensitivity, -Double.MAX_VALUE, Double.MAX_VALUE);
	}

	@Override
	public void scrollRows(double rowDelta, long nowMillis) {
		if (!active || !isListActive() || !Double.isFinite(rowDelta)) return;
		if (gesture.wheelRows(rowDelta)) {
			listAlignmentPending = true;
			alignListPointer(nowMillis);
		}
	}

	public void tick(long nowMillis) {
		if (!active) return;
		pollContent(nowMillis);
		if (isListActive()) radial.updateExternalBack(gesture.isBackSideFocused(), gesture.backStrokeReached(), nowMillis, false, false);
		else radial.tick(nowMillis);
		synchronizeNavigation(nowMillis);
	}

	/** Push an immutable port update; late/wrong-fence/non-advancing updates are inert. */
	public boolean updateContent(@Nullable ContentProjection<R> update, long nowMillis) {
		if (!active || update == null || !fence.equals(update.fence())
			|| (revisionSeen && update.revision() <= revision)) return false;
		int previousSize = list.size(), previousIndex = list.selectedIndex();
		revisionSeen = true; revision = update.revision();
		inventoryProjectionDirty = true;
		boolean unavailable = unavailable(update.status());
		boolean sourceUnavailable = update.inventory() != null
			&& update.inventory().terminalReason() == InventoryFailureReason.SOURCE_UNAVAILABLE;
		boolean statusOnly = update.inventory() != null && unavailable(update.inventory().status())
			&& update.inventory().statusMessage() != null;
		if (update.reset() || unavailable || update.inventory() == null || unavailable(update.inventory().status())) {
			rows.clear();
			displays.clear();
			if (statusOnly && !unavailable && !sourceUnavailable) list.applyProjection(List.of(), Set.of(), Set.of());
			else { list.close(); inventoryDiagnostics.clear(); }
			if (itemKey != null && itemMenu().equals(activeMenuId())) radial.backProgrammatically(nowMillis);
		}
		projection = unavailable ? new ContentProjection<>(fence, revision, true, update.status(), List.of(), null) : update;
		preview = projection.inventory();
		if (preview != null && !unavailable(preview.status()) && inventoryEligible()) {
			@Unmodifiable Set<InventoryResourceKind> reset = Set.of();
			if (!preview.resourceGroups().isEmpty()) {
				Set<InventoryResourceKind> present = preview.resourceGroups().stream().filter(group -> !unavailable(group.status()))
					.map(InventoryGroup::resourceKind).collect(java.util.stream.Collectors.toSet());
				reset = preview.resourceGroups().stream().filter(InventoryGroup::reset)
					.map(InventoryGroup::resourceKind).collect(java.util.stream.Collectors.toUnmodifiableSet());
				for (var iterator = rows.values().iterator(); iterator.hasNext();) {
					InventoryRow<R> row = iterator.next();
					if (!present.contains(row.resourceKind()) || reset.contains(row.resourceKind())) iterator.remove();
				}
			}
			for (InventoryRow<R> row : preview.rows()) rows.put(row.key(), row);
			displays.keySet().retainAll(rows.keySet());
			list.applyProjection(listEntries(preview.rows()), rows.keySet(), reset);
			list.setStatus(preview.status() == Status.READY ? InventoryListModel.Status.COMPLETE : InventoryListModel.Status.UPDATING);
		}
		radial.replaceRoot(buildRoot(), nowMillis);
		if (sourceUnavailable) {
			// A terminally invalid inventory path leaves its external ancestry for
			// the nearest valid ancestor while its failure reason remains published.
			for (int guard = 0; inventoryPathActive() && guard < 8; guard++) radial.backProgrammatically(nowMillis);
			list.close(); listWasActive = false; itemKey = null; itemAnchorY = Double.NaN;
			inventoryDiagnostics.clear();
		}
		if (itemKey != null && itemMenu().equals(activeMenuId())) {
			if (!rows.containsKey(itemKey) || preview == null || allowedFor(itemKey).isEmpty()) radial.backProgrammatically(nowMillis);
			else radial.replaceExternalMenu(buildItemMenu(itemKey), nowMillis);
		}
		if (previousSize != list.size() || previousIndex != list.selectedIndex()) listAlignmentPending = true;
		synchronizeNavigation(nowMillis);
		return true;
	}

	public Snapshot snapshot() {
		issuedPreciseFrame = preciseFrame;
		return new Snapshot(active, sessionKey, settings, fence,
			projection == null ? Status.UNKNOWN : projection.status(), radial.snapshot(), list.snapshot(), inventoryView(), preciseFrame, viewport);
	}

	/** Production live mode starts empty; press-time precise attachments are not installed. */
	public void beginLivePrecise(InteractionToken token, Object level) {
		if (opened || liveToken != null || token.sequence() != fence.selectorSession()) throw new IllegalStateException("wrong live session");
		liveToken = Objects.requireNonNull(token); liveLevel = Objects.requireNonNull(level); precise = Map.of();
		radial.replaceRoot(buildRoot(), 0);
	}
	public boolean isPreciseBranchActive() { return active && (sessionKey + ":precise").equals(activeMenuId()); }

	/** Replaces the fixed type slots without moving focus, origin or ordinary/content identity. */
	public boolean updatePrecise(PreciseCaptureRefresh.Published update, long nowMillis) {
		if (!active || liveToken == null || update.inputs().token() != liveToken || update.inputs().level() != liveLevel
			|| preciseFrame != null && update.revision() <= preciseFrame.revision()) return false;
		Map<String, CapturedTarget> next = new LinkedHashMap<>(), choices = new LinkedHashMap<>();
		Map<String, CapturedPingContext> contexts = new LinkedHashMap<>();
		for (var type : PreciseTargetType.values()) {
			var slot = update.slots().get(type);
			if (slot.outcome().candidate().isEmpty()) continue;
			var candidate = slot.outcome().candidate().orElseThrow();
			String id = "live:" + liveToken.sequence() + ":" + slot.generation() + ":" + type.targetTypeId() + ":" + candidate.candidateId();
			var target = new CapturedTarget(id, candidate.resolvedTarget(), candidate.blockHitFace(), Optional.of(candidate.worldHit()));
			next.put(type.targetTypeId(), target); choices.put("precise:" + type.targetTypeId(), target);
			contexts.put(id, slot.context().orElseThrow());
		}
		precise = Map.copyOf(next); preciseFrame = new PreciseFrame(update.revision(), choices, contexts);
		radial.replaceRoot(buildRoot(), nowMillis);
		return true;
	}

	/** Only actually painted active node IDs advance the release payload; disabled paints clear their old action. */
	public Optional<PreciseFrame> markPresented(Snapshot painted, Set<String> paintedChoiceIds) {
		if (!active || liveToken == null || painted == null || !sessionKey.equals(painted.sessionKey())
			|| painted.preciseFrame() == null || painted.preciseFrame() != issuedPreciseFrame
			|| paintedChoiceIds.stream().noneMatch(id -> id.startsWith("precise:")) || !isPreciseSnapshot(painted.radial())
			|| presentedPreciseFrame != null && painted.preciseFrame().revision() < presentedPreciseFrame.revision()) return Optional.empty();
		Map<String, CapturedTarget> choices = new LinkedHashMap<>(presentedPreciseFrame == null ? Map.of() : presentedPreciseFrame.choices());
		for (String id : paintedChoiceIds) if (id.startsWith("precise:")) {
			choices.remove(id);
			var target = painted.preciseFrame().choices().get(id);
			if (target != null) choices.put(id, target);
		}
		Map<String, CapturedPingContext> contexts = new LinkedHashMap<>();
		for (var target : choices.values()) {
			var context = painted.preciseFrame().contexts().get(target.candidateId());
			if (context == null && presentedPreciseFrame != null) context = presentedPreciseFrame.contexts().get(target.candidateId());
			contexts.put(target.candidateId(), Objects.requireNonNull(context));
		}
		presentedPreciseFrame = new PreciseFrame(painted.preciseFrame().revision(), choices, contexts);
		return Optional.of(presentedPreciseFrame);
	}
	public Optional<PreciseFrame> presentedPrecise() { return Optional.ofNullable(presentedPreciseFrame); }
	private boolean isPreciseSnapshot(SpatialController.Snapshot snapshot) {
		return snapshot.active() && !snapshot.menus().isEmpty() && (sessionKey + ":precise").equals(snapshot.menus().getLast().menuId());
	}

	public SelectorIntent<R> releaseIntent(long nowMillis) {
		if (!active) return new SelectorIntent.None<>();
		SelectorIntent<R> result = new SelectorIntent.None<>();
		boolean livePrecise = liveToken != null && isPreciseBranchActive();
		String preciseFocus = livePrecise ? radial.snapshot().focusId() : null;
		if (isListActive()) {
			if (!gesture.isBackSideFocused() && preview != null && list.selectedKey() != null)
				result = inventoryIntent(list.selectedKey(), directItemType());
			radial.cancel();
		} else if (radial.release(nowMillis) instanceof SpatialController.Release.Committed committed) {
			result = actions.getOrDefault(committed.action(), new SelectorIntent.None<>());
		}
		if (livePrecise) {
			CapturedTarget painted = presentedPreciseFrame == null || preciseFocus == null ? null : presentedPreciseFrame.choices().get(preciseFocus);
			result = painted == null ? new SelectorIntent.None<>() : new SelectorIntent.CreateTarget<>(painted,
				painted.resolvedTarget().targetType().defaultPingType(), Admission.PRECISE_PRESENTED, presentedPreciseFrame.revision());
		}
		finish();
		return result;
	}

	/** Lifecycle abort is never ordinary release and cannot be revived by late observations. */
	public void abort() { opened = true; radial.cancel(); finish(); }

	private void finish() {
		active = false; list.close(); rows.clear(); actions.clear(); projection = null; preview = null;
		displays.clear(); geometryMeasurement = null; displayProjection = null;
		itemKey = null; itemAnchorY = Double.NaN; listWasActive = false;
		inventoryDiagnostics.clear(); inventoryProjectionDirty = false;
		precise = Map.of(); preciseFrame = null; issuedPreciseFrame = null; presentedPreciseFrame = null; liveToken = null; liveLevel = null;
	}

	private void pollContent(long nowMillis) { updateContent(contentPort.read(ordinary, fence), nowMillis); }

	private SpatialMenu buildRoot() {
		actions.clear();
		PingType danger = ordinary.resolvedTarget().targetType().pingTypes().stream()
			.filter(type -> type.id().equals("danger")).findFirst().orElse(null);
		SpatialMenu.Choice dangerChoice = danger == null ? SpatialMenu.Choice.disabled("danger", "pingforit.ping_type.danger")
			: targetChoice("danger", "pingforit.ping_type.danger", ordinary, danger);
		List<SpatialMenu.Choice> intents = new ArrayList<>();
		for (PingType type : ordinary.resolvedTarget().targetType().pingTypes())
			intents.add(targetChoice("intent:" + type.id(), type.displayKey(), ordinary, type));
		List<SpatialMenu.Choice> candidates = new ArrayList<>();
		for (var type : TargetTypeCatalog.builtIn().resolutionOrder()) {
			CapturedTarget candidate = precise.get(type.id());
			String id = "precise:" + type.id();
			String label = "pingforit.spatial.target_type." + type.id();
			candidates.add(candidate == null ? SpatialMenu.Choice.disabled(id, label)
				: targetChoice(id, label, candidate, candidate.resolvedTarget().targetType().defaultPingType()));
		}
		List<SpatialMenu.Choice> content = buildContent();
		List<SpatialMenu.Choice> toggles = new ArrayList<>();
		for (SelectorIntent.CaptureToggle toggle : SelectorIntent.CaptureToggle.values()) {
			String id = "settings:" + toggle.name();
			actions.put(id, new SelectorIntent.ToggleNextCapture<>(toggle));
			int color = switch (toggle) {
				case FLUIDS -> 0x4DD0E1;
				case ENTITY_BLACKLIST -> 0xB388FF;
				case TRANSPARENT_BLOCKS -> 0x80CBC4;
			};
			toggles.add(SpatialMenu.Choice.leaf(id, "pingforit.spatial.toggle." + toggle.name().toLowerCase(java.util.Locale.ROOT), id)
				.withOutlineColor(color));
		}
		actions.put("cancel-marker", new SelectorIntent.CancelOwnMarker<>());
		return SpatialMenu.of(sessionKey + ":root",
			dangerChoice.withSector(0, 55),
			(content.isEmpty() ? SpatialMenu.Choice.disabled("content", "pingforit.spatial.content")
				: SpatialMenu.Choice.branch("content", "pingforit.spatial.content",
					new SpatialMenu(contentMenu, content).withPreferredBearing(inventoryMenu, 90))).withSector(45, 35),
			SpatialMenu.Choice.reserved("reserved-ne", "pingforit.spatial.reserved").withSector(90, 55),
			SpatialMenu.Choice.reserved("reserved-se", "pingforit.spatial.reserved").withSector(135, 35),
			SpatialMenu.Choice.leaf("cancel-marker", "pingforit.spatial.cancel", "cancel-marker")
				.withOutlineColor(0xFF8A65).withSector(180, 55),
			SpatialMenu.Choice.branch("precise", "pingforit.spatial.precise", new SpatialMenu(sessionKey + ":precise", candidates)).withSector(225, 35),
			SpatialMenu.Choice.branch("intent", "pingforit.spatial.intent", new SpatialMenu(sessionKey + ":intent", intents)).withSector(270, 55),
			SpatialMenu.Choice.branch("settings", "pingforit.spatial.settings", new SpatialMenu(sessionKey + ":settings", toggles)).withSector(315, 35));
	}

	private List<SpatialMenu.Choice> buildContent() {
		List<SpatialMenu.Choice> result = new ArrayList<>();
		if (projection == null) return result;
		result.addAll(buildContentLevel(List.of()));
		if (preview != null) {
			InventoryPreview<R> currentPreview = preview;
			boolean eligible = inventoryEligible();
			@Nullable String disabledReason = inventoryDisabledReason(currentPreview, eligible);
			logInventoryDisableTransition(disabledReason, currentPreview, eligible);
			if (disabledReason != null)
				result.add(SpatialMenu.Choice.disabled(inventoryMenu, currentPreview.labelKey()));
			else {
				result.add(SpatialMenu.Choice.branch(inventoryMenu, currentPreview.labelKey(),
					SpatialMenu.of(inventoryMenu, SpatialMenu.Choice.reserved(inventoryMenu + ":surface", currentPreview.labelKey()))));
				if (itemKey != null && rows.containsKey(itemKey)) buildItemMenu(itemKey);
			}
		} else loggedInventoryDisableKey = null;
		return result;
	}

	private @Nullable String inventoryDisabledReason(InventoryPreview<R> currentPreview, boolean eligible) {
		if (!eligible) return "inventory-ineligible";
		if (currentPreview.terminalReason() == InventoryFailureReason.SOURCE_UNAVAILABLE)
			return "preview-source-unavailable";
		if (currentPreview.statusMessage() != null) return null;
		Status status = currentPreview.status();
		if (status == Status.INVALID) return "preview-invalid";
		if (status == Status.UNAVAILABLE) return "preview-unavailable";
		if (status == Status.EXPIRED) return "preview-expired";
		if (currentPreview.allowedItemTypes().isEmpty()) return "no-allowed-types";
		return null;
	}

	private void logInventoryDisableTransition(@Nullable String reason, InventoryPreview<R> currentPreview,
		boolean eligible) {
		@Nullable String key = reason == null ? null : reason + ":" + fence.requestId() + ":"
			+ currentPreview.status() + ":" + eligible + ":" + currentPreview.allowedItemTypes().size();
		if (Objects.equals(loggedInventoryDisableKey, key)) return;
		loggedInventoryDisableKey = key;
		if (reason == null) return;
		ClientInventoryDiagnostics.selectorContentDisabled(reason, fence.requestId(), fence.previewSession(),
			currentPreview.status(), eligible, currentPreview.allowedItemTypes().size());
	}

	/**
	 * One level of the content tree. Direct member properties keep their
	 * established selectable or disabled row in source order; a declared group is
	 * emitted once, at the position of its first visible descendant, as a pure
	 * navigation branch with no release action. A group with no visible member
	 * choice is omitted instead of becoming a dead selectable root.
	 */
	private List<SpatialMenu.Choice> buildContentLevel(List<String> levelPath) {
		List<SpatialMenu.Choice> result = new ArrayList<>();
		Set<List<String>> emitted = new HashSet<>();
		for (Property property : projection.properties()) {
			if (!startsWith(property.groupPath(), levelPath)) continue;
			if (property.groupPath().size() == levelPath.size()) {
				result.add(propertyChoice(property));
				continue;
			}
			List<String> childPath = property.groupPath().subList(0, levelPath.size() + 1);
			if (!emitted.add(childPath)) continue;
			ContentGroup group = declaredGroup(childPath);
			if (group == null) continue;
			List<SpatialMenu.Choice> children = buildContentLevel(childPath);
			if (children.isEmpty()) continue;
			String id = groupChoiceId(childPath);
			result.add(SpatialMenu.Choice.branch(id, group.labelKey(), new SpatialMenu(id + ":menu", children)));
		}
		return result;
	}

	private SpatialMenu.Choice propertyChoice(Property property) {
		String id = contentMenu + ":property:" + menuToken(property.id());
		if (property.allowedTypes().isEmpty()) return SpatialMenu.Choice.disabled(id, property.labelKey());
		if (!settings.contentIntentEnabled()) {
			// Frozen OFF: one Attention-annotated leaf keeps the original
			// ref/value and the whole-marker Target-Type default. A disallowed
			// or missing Attention never falls back to another annotation.
			PingType attention = attentionType(property.allowedTypes());
			if (attention == null) return SpatialMenu.Choice.disabled(id, property.labelKey());
			actions.put(id, propertyIntent(property, attention));
			return SpatialMenu.Choice.leaf(id, property.labelKey(), id).withOutlineColor(attention.outlineColor());
		}
		List<SpatialMenu.Choice> types = new ArrayList<>();
		for (PingType type : property.allowedTypes()) {
			String action = id + ":" + type.id();
			actions.put(action, propertyIntent(property, type));
			types.add(SpatialMenu.Choice.leaf(action, type.displayKey(), action).withOutlineColor(type.outlineColor()));
		}
		actions.put(id, propertyIntent(property, property.defaultType()));
		return SpatialMenu.Choice.branch(id, property.labelKey(), id, new SpatialMenu(id + ":types", types))
			.withOutlineColor(property.defaultType().outlineColor());
	}

	private ContentGroup declaredGroup(List<String> path) {
		for (ContentGroup group : projection.groups()) if (group.path().equals(path)) return group;
		return null;
	}

	/** Pure-navigation parent identity: stable group steps, distinct from property keys. */
	private String groupChoiceId(List<String> path) {
		StringBuilder id = new StringBuilder(contentMenu).append(":group");
		for (String step : path) id.append(':').append(menuToken(step));
		return id.toString();
	}

	private SpatialMenu.Choice targetChoice(String id, String label, CapturedTarget candidate, PingType type) {
		actions.put(id, new SelectorIntent.CreateTarget<>(candidate, type));
		return SpatialMenu.Choice.leaf(id, label, id).withOutlineColor(type.outlineColor());
	}

	private SelectorIntent<R> propertyIntent(Property property, PingType type) {
		return new SelectorIntent.CreateProperty<>(ordinary, ordinary.resolvedTarget().targetType().defaultPingType(),
			PresentationPropertyIntent.of(property.ref(), property.observedValue(), type.id()));
	}

	private SelectorIntent<R> inventoryIntent(String key, PingType type) {
		InventoryRow<R> row = rows.get(key);
		if (row == null || preview == null || type == null || !allowedFor(key).contains(type)) return new SelectorIntent.None<>();
		return new SelectorIntent.SelectInventory<>(ordinary, fence, row.reference(),
			ordinary.resolvedTarget().targetType().defaultPingType(), type);
	}

	private SpatialMenu buildItemMenu(String key) {
		List<SpatialMenu.Choice> choices = new ArrayList<>();
		String menu = inventoryMenu + ":item:" + menuToken(key);
		for (PingType type : allowedFor(key)) {
			String action = menu + ":" + type.id();
			actions.put(action, inventoryIntent(key, type));
			choices.add(SpatialMenu.Choice.leaf(action, type.displayKey(), action).withOutlineColor(type.outlineColor()));
		}
		return new SpatialMenu(menu, choices);
	}

	private void enterItem(long nowMillis) {
		if (!settings.contentIntentEnabled() || list.selectedKey() == null || preview == null) return;
		SpatialInventoryLayout layout = listLayout();
		double y = layout.rowCenterY(list.selectedIndex());
		if (!Double.isFinite(y)) return;
		double sign = list.direction().forward() == InventoryListModel.Side.RIGHT ? 1 : -1;
		SpatialController.Point anchor = new SpatialController.Point(layout.centerX(), y);
		SpatialController.Point origin = itemOrigin(anchor.x(), y, sign);
		itemKey = list.selectedKey();
		itemAnchorY = y;
		radial.enterExternal(buildItemMenu(itemKey), origin, anchor, nowMillis);
	}

	/**
	 * The item menu is anchored below and forward of its selected row: its
	 * horizontal clearance is measured from the panel's forward edge, and the
	 * same clearance is added below the row anchor. The row anchor itself stays
	 * the return origin.
	 */
	private SpatialController.Point itemOrigin(double axisX, double rowAnchorY, double forwardSign) {
		double clearance = itemClearance;
		return new SpatialController.Point(axisX + forwardSign * (geometry.width() / 2.0 + clearance),
			rowAnchorY + clearance);
	}

	/**
	 * Prepares the frozen item-menu clearance before the first possible entry
	 * and on every effective change. A positive finite horizontal distance from
	 * the panel's forward edge to the item-menu centre is required, and the same
	 * distance offsets the centre below the row anchor; the renderer owns the
	 * formula. While an item submenu is active, the frozen key and row anchor
	 * stay and only the external placement is repositioned.
	 */
	public void updateItemClearance(double clearance, long nowMillis) {
		if (!Double.isFinite(clearance) || !(clearance > 0.0))
			throw new IllegalArgumentException("item clearance must be positive and finite");
		if (clearance == itemClearance) return;
		itemClearance = clearance;
		repositionItem(nowMillis);
	}

	/**
	 * Installs this frame's bounded presentation ports before input. Display
	 * projection is reused until an item's transmitted identity changes; geometry
	 * is refreshed again after discovery/navigation so the first input on a new
	 * surface and the ensuing paint cannot consume different content widths.
	 */
	public void prepareInventoryGeometry(Function<SpatialInventoryView, ListGeometry> measurement,
		Function<SpatialInventoryView.Row, SpatialInventoryView.RowDisplay> displayProjection, long nowMillis) {
		this.geometryMeasurement = Objects.requireNonNull(measurement);
		this.displayProjection = Objects.requireNonNull(displayProjection);
		refreshInventoryGeometry(nowMillis);
	}

	private void refreshInventoryGeometry(long nowMillis) {
		if (geometryMeasurement != null) updateListGeometry(geometryMeasurement.apply(inventoryView()), nowMillis);
	}

	/** Refresh shared metrics without reopening the list or altering its focus or wheel state. */
	public void updateListGeometry(ListGeometry next, long nowMillis) {
		Objects.requireNonNull(next, "geometry");
		if (next.equals(geometry) && next.childClearance() == itemClearance) return;
		// The active panel keeps its center. Only a width change moves the Back
		// edge; row/capacity/clearance changes leave this physical candidate intact.
		if (next.width() != geometry.width() && isListActive()) gesture.resetBackEvidence();
		geometry = next;
		list.setVisibleRows(next.visibleRows());
		itemClearance = next.childClearance();
		repositionItem(nowMillis);
	}

	private void repositionItem(long nowMillis) {
		if (!isItemActive()) return;
		InventoryListModel.Snapshot state = list.snapshot();
		double sign = state.direction().forward() == InventoryListModel.Side.RIGHT ? 1.0 : -1.0;
		double axisX = state.axisX();
		var origin = itemOrigin(axisX, itemAnchorY, sign);
		var anchor = new SpatialController.Point(axisX, itemAnchorY);
		var menu = activeMenu();
		if (origin.equals(menu.origin()) && anchor.equals(menu.parentOrigin())) return;
		radial.repositionExternal(origin, anchor, nowMillis);
	}

	/**
	 * Consumes the controller's cumulative user-return notification after any
	 * potentially navigating operation. A return to the still-retained list
	 * rigidly translates the frozen panel geometry and cached row anchor by the
	 * applied vector before the item-to-list mode sync rebases the gesture.
	 *
	 * @return whether a new user return was observed (even for a zero vector)
	 */
	private boolean consumeUserReturn() {
		SpatialController.UserReturnPlacement placement = radial.userReturnPlacement();
		if (placement.sequence() == returnSequence) return false;
		double deltaX = placement.totalTranslation().x() - returnTranslationX;
		double deltaY = placement.totalTranslation().y() - returnTranslationY;
		returnSequence = placement.sequence();
		returnTranslationX = placement.totalTranslation().x();
		returnTranslationY = placement.totalTranslation().y();
		if (isListActive() && list.isOpen()) {
			list.translate(deltaX, deltaY);
			if (Double.isFinite(itemAnchorY)) itemAnchorY += deltaY;
		}
		return true;
	}

	private void synchronizeNavigation(long nowMillis) {
		boolean userReturn = consumeUserReturn();
		boolean hasList = radial.snapshot().menus().stream().anyMatch(menu -> menu.menuId().equals(inventoryMenu));
		if (!hasList) {
			boolean listExited = listWasActive;
			list.close(); listWasActive = false; itemKey = null; itemAnchorY = Double.NaN;
			inventoryDiagnostics.clear(); inventoryProjectionDirty = false;
			// A user return already rigidly placed the returned parent at the
			// pointer; only a programmatic exit keeps the old circumference path.
			if (listExited && !userReturn) returnToContent(nowMillis);
			return;
		}
		if (isListActive()) {
			if (!list.isOpen()) {
				var menu = activeMenu();
				list.open(listEntries(new ArrayList<>(rows.values())), menu.origin().x(), menu.origin().y(),
					bearing(menu.origin(), menu.parentOrigin()));
				list.setStatus(preview.status() == Status.READY ? InventoryListModel.Status.COMPLETE : InventoryListModel.Status.UPDATING);
				gesture.begin(list.direction());
				radial.useExternalSurface();
				radial.rebase(menu.origin().x(), menu.origin().y(), nowMillis);
				listAlignmentPending = true;
				inventoryProjectionDirty = true;
			} else if (userReturn) {
				// Item-to-list return: the model was translated by the applied
				// rigid vector; rebase the gesture without reopening the model.
				gesture.rebase();
				list.setBackHoverFocused(false);
				radial.alignExternalBack(false, false);
				listAlignmentPending = true;
			} else if (!listWasActive) {
				SpatialController.Point pointer = radial.snapshot().pointer();
				gesture.rebase();
				list.setBackHoverFocused(false);
				radial.rebase(pointer.x(), pointer.y(), nowMillis);
				listAlignmentPending = true;
			}
			itemKey = null;
			itemAnchorY = Double.NaN;
			listWasActive = true;
			alignListPointer(nowMillis);
		} else listWasActive = false;
		refreshInventoryGeometry(nowMillis);
		if (list.isOpen()) {
			if (inventoryProjectionDirty) {
				inventoryProjectionDirty = false;
				inventoryDiagnostics.observe(fence, list.status(), list.size(), preview, rows, key -> {
					@Nullable PreparedDisplay cached = displays.get(key);
					return cached == null ? null : cached.display();
				});
			}
		} else {
			inventoryDiagnostics.clear(); inventoryProjectionDirty = false;
		}
	}

	/**
	 * After the inventory surface closes, the pointer returns to the parent
	 * Content menu's inclusive deadzone circumference on the frozen
	 * InventoryDisplay slot-centre bearing, so a stationary release abandons
	 * instead of repeating the old direction and the list cannot reopen by
	 * itself. The controller applies the exact point immediately or retains it
	 * until the published projection can show it. Only the surface-to-Content
	 * exit qualifies: an item submenu's Back return stays on the list.
	 */
	private void returnToContent(long nowMillis) {
		SpatialController.MenuView parent = activeMenu();
		if (parent == null || !contentMenu.equals(parent.menuId())) return;
		SpatialController.ChoiceView inventory = null;
		for (SpatialController.ChoiceView choice : parent.choices()) {
			if (inventoryMenu.equals(choice.id())) { inventory = choice; break; }
		}
		if (inventory == null || inventory.disabled() || !(inventory.spanDegrees() > 0.0)) return;
		double radius = radial.snapshot().deadzone();
		if (!(radius > 0.0)) return;
		double radians = Math.toRadians(inventory.startDegrees() + inventory.spanDegrees() / 2.0);
		radial.placeReturn(new SpatialController.Point(parent.origin().x() + Math.sin(radians) * radius,
			parent.origin().y() - Math.cos(radians) * radius), nowMillis);
	}

	private SpatialInventoryView inventoryView() {
		InventoryListModel.Snapshot state = list.snapshot();
		SpatialInventoryView view = new SpatialInventoryView(listKey(), active && state.open(), paintRows(),
			state.selectedIndex(), state.windowFirst(), geometry.visibleRows(),
			state.direction().back() == InventoryListModel.Side.LEFT, previewStatus(), state.axisX(), state.glideBaseY());
		if (preview != null) view = view.withResourceGroups(preview.resourceGroups().stream()
			.map(group -> new SpatialInventoryView.ResourceGroup(group.resourceKind(), group.labelKey(), group.status(), group.statusMessage())).toList())
			.withStatusMessage(preview.statusMessage());
		boolean backFocused = isListActive() && gesture.isBackSideFocused();
		view = view.withBackAffordance(backFocused);
		if (itemKey != null) view = view.withSelectedRowCenterY(itemAnchorY);
		return view.withNavigation(isItemActive() ? itemKey : null, forwardAvailable(), selectedRowCommittable());
	}

	private List<SpatialInventoryView.Row> paintRows() {
		List<SpatialInventoryView.Row> paintRows = new ArrayList<>();
		for (InventoryListModel.Entry entry : list.snapshot().entries()) {
			InventoryRow<R> row = rows.get(entry.key());
			if (row == null) continue;
			@Nullable PingType type = directItemType(row.key());
			@Nullable Integer outline = type != null && allowedFor(row.key()).contains(type) ? type.outlineColor() : null;
			var paint = new SpatialInventoryView.Row(row.resourceKind(), row.key(), row.label(), row.count(), row.itemId(), row.displayJson(), row.quality(), outline, null);
			PreparedDisplay prepared = displays.get(row.key());
			if (displayProjection != null && (prepared == null || !Objects.equals(prepared.itemId(), row.itemId())
				|| !prepared.label().equals(row.label()) || !Objects.equals(prepared.json(), row.displayJson()))) {
				prepared = new PreparedDisplay(row.itemId(), row.label(), row.displayJson(), displayProjection.apply(paint));
				displays.put(row.key(), prepared);
				SpatialInventoryView.@Nullable RowDisplay display = prepared.display();
				if (display != null && active && list.isOpen()) inventoryDiagnostics.observeDisplay(row, display);
			}
			paintRows.add(new SpatialInventoryView.Row(row.resourceKind(), row.key(), row.label(), row.count(), row.itemId(), row.displayJson(),
				row.quality(), outline, prepared == null ? null : prepared.display()));
		}
		return paintRows;
	}

	/** Complete logical panel layout; navigation flags are never layout inputs. */
	private SpatialInventoryLayout listLayout() {
		InventoryListModel.Snapshot state = list.snapshot();
		SpatialInventoryView bare = new SpatialInventoryView(listKey(), active && state.open(), paintRows(),
			state.selectedIndex(), state.windowFirst(), geometry.visibleRows(),
			state.direction().back() == InventoryListModel.Side.LEFT, previewStatus(), state.axisX(), state.glideBaseY());
		return geometry.layout(bare);
	}

	private String listKey() {
		return inventoryMenu + ":" + fence.requestId() + ":" + fence.previewSession();
	}

	private Status previewStatus() {
		return preview == null ? Status.UNKNOWN : preview.status();
	}

	/**
	 * Direct-release annotation under the frozen content-intent preference:
	 * the live preview's default item type when ON, otherwise authorized Attention.
	 * Missing authorization stays null instead of inventing one.
	 */
	private @Nullable PingType directItemType() {
		return directItemType(list.selectedKey());
	}
	private @Nullable PingType directItemType(@Nullable String key) {
		if (preview == null || unavailable(preview.status())) return null;
		@Nullable InventoryRow<R> row = rows.get(key);
		if (row == null) return null;
		if (settings.contentIntentEnabled()) return preview.defaultType(row.resourceKind());
		return attentionType(allowedFor(key));
	}
	private @Unmodifiable List<PingType> allowedFor(@Nullable String key) {
		@Nullable InventoryRow<R> row = rows.get(key);
		return preview == null || row == null ? List.of() : preview.allowed(row.resourceKind());
	}

	private static PingType attentionType(List<PingType> allowedTypes) {
		for (PingType type : allowedTypes) if ("attention".equals(type.id())) return type;
		return null;
	}

	/**
	 * True only when the frozen content-intent toggle is ON and the current
	 * selected row can actually enter its item menu under the existing
	 * preview/selection gates. Back focus does not remove this affordance.
	 */
	private boolean forwardAvailable() {
		if (!settings.contentIntentEnabled() || !isListActive() || !list.isOpen()) return false;
		String key = list.selectedKey();
		if (key == null || !rows.containsKey(key) || preview == null || unavailable(preview.status())
			|| allowedFor(key).isEmpty()) return false;
		return Double.isFinite(listLayout().rowCenterY(list.selectedIndex()));
	}

	/**
	 * Direct release of the selected row would yield an inventory intent under
	 * the current preview/reference/annotation gates and no Back focus. It can
	 * remain true while the toggle is OFF and Forward is unavailable.
	 */
	private boolean selectedRowCommittable() {
		if (!isListActive() || !list.isOpen() || gesture.isBackSideFocused()) return false;
		String key = list.selectedKey();
		if (key == null || !rows.containsKey(key)) return false;
		PingType type = directItemType();
		return type != null && preview != null && allowedFor(key).contains(type);
	}

	private boolean isItemActive() {
		return active && itemKey != null && itemMenu().equals(activeMenuId());
	}

	private List<InventoryListModel.Entry> listEntries(List<InventoryRow<R>> batch) {
		return batch.stream().map(row -> new InventoryListModel.Entry(row.resourceKind(), row.key(), row.label(),
			row.count() == null ? -1 : row.count(), row.quality().name())).toList();
	}

	private boolean inventoryEligible() {
		return !(ordinary.resolvedTarget().target() instanceof Target.BlockTarget) || ordinary.face().isPresent();
	}
	/**
	 * True while the inventory list or one of its item submenus is the active
	 * navigation path. Leaving the list back to Content, or a programmatic exit
	 * through unavailable content, ends this path.
	 */
	public boolean inventoryPathActive() {
		if (!active) return false;
		String activeMenu = activeMenuId();
		return activeMenu != null && (activeMenu.equals(inventoryMenu)
			|| activeMenu.startsWith(inventoryMenu + ":item:"));
	}
	private boolean isListActive() { return active && inventoryMenu.equals(activeMenuId()); }
	private String itemMenu() { return inventoryMenu + ":item:" + menuToken(itemKey); }
	private String activeMenuId() { var menu = activeMenu(); return menu == null ? null : menu.menuId(); }
	private SpatialController.MenuView activeMenu() {
		List<SpatialController.MenuView> menus = radial.snapshot().menus();
		return menus.isEmpty() ? null : menus.get(menus.size() - 1);
	}
	private static boolean unavailable(Status status) {
		return status == Status.UNAVAILABLE || status == Status.INVALID || status == Status.EXPIRED;
	}
	private static double bearing(SpatialController.Point from, SpatialController.Point to) {
		return (Math.toDegrees(Math.atan2(to.x() - from.x(), from.y() - to.y())) + 360) % 360;
	}
	private static List<PingType> checkedTypes(List<PingType> types, PingType defaultType) {
		List<PingType> copy = List.copyOf(types);
		Set<String> ids = new HashSet<>();
		for (PingType type : copy) if (!ids.add(type.id())) throw new IllegalArgumentException("duplicate Ping Type");
		if (copy.isEmpty() ? defaultType != null : !copy.contains(defaultType)) throw new IllegalArgumentException("default must be allowed");
		return copy;
	}
	/** A precise map key names a fixed slot whose admissible canonical class may be broader than its own id. */
	private static PreciseTargetType preciseSlot(String targetTypeId) {
		for (PreciseTargetType type : PreciseTargetType.values())
			if (type.targetTypeId().equals(targetTypeId)) return type;
		throw new IllegalArgumentException("unknown precise allocation type");
	}
	private static void requireId(String id) {
		if (id == null || id.isBlank()) throw new IllegalArgumentException("blank identity");
	}
	/** UI keys are framed independently of opaque domain keys and action suffixes. */
	private static String menuToken(String value) {
		return java.util.Base64.getUrlEncoder().withoutPadding()
			.encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}
	private static boolean positive(double value) { return Double.isFinite(value) && value > 0; }
	private static boolean nonNegative(double value) { return Double.isFinite(value) && value >= 0; }
	private static boolean startsWith(List<String> path, List<String> prefix) {
		return path.size() >= prefix.size() && path.subList(0, prefix.size()).equals(prefix);
	}
}
