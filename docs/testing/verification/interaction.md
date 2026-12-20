# Interaction verification

[Verification index](README.md) · [Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

This page inventories capture, selection, input, radial-menu and inventory-list
interaction coverage.

## Capture, wheel and cancellation

The press-to-wheel surface is covered at three levels:
`PingInteractionStateMachineTest`, `PingCaptureCoordinatorTest` and
`PingSelectorReleaseTest` exercise the state machine and coordinator;
`TargetSnapshotTest`, `TargetSnapshotBlockClassificationTest`,
`MinecraftTargetSnapshotFactoryDetailedTest`,
`MinecraftTargetSnapshotFactoryFaceTest` and `MinecraftSyntheticBlockFaceTest`
exercise snapshot construction; and `LongPressCompatibilityControllerTest`,
`LongPressCompatibilityDispatchTest`, `ClientBusinessDiagnosticsTest`,
`CancelCandidatePickerTest`, `ClientPingRuntimeInteractionTest` and
`ClientPingRuntimeCancellationSamplingTest` cover compatibility, diagnostics,
cancel picking and runtime ports. The abort-plus-late-completion seam is covered
by `PingSelectorReleaseTest` and `ClientPingRuntimeInteractionTest`.
`ClientPingRuntimeInteractionTest#fallbackStaleOwnUnpingSendsOneRemoveWithoutDismissingTheVisual`
checks that unpinging a fallback-only stale own record sends one REMOVE and keeps
the marker in the local render list. These are headless state, factory,
controller and synthetic-level fixtures.

### Gesture shortcut opening

`GestureSkipHoldTest` covers the passive pre-open model at headless level:
inclusive wait and exclusive deadzone edges, GUI-scaled displacement, single-use
history, ownership handoff and resource bounds. The gesture cases in
`ClientPingRuntimeInteractionTest` add crossing before and after the wait,
frozen settings, an independent long press, release and abort paths, one-time
selector entry, dwell and trail history, and native ownership. A sensitivity case
distinguishes raw GUI displacement for shortcut eligibility
from replay and subsequent pointer movement, which use the press-frozen
multiplier once per sample. It also covers re-priming without added travel and
fractional movement on a new hold with a different multiplier. Configuration
persistence is under
[configuration verification](configuration-ui.md#inventory-and-spatial-selector-configuration).

## Precise live candidate capture

Candidate acquisition, native scanning and provenance are covered by
`FrozenCandidateAcquisitionTest`, `CandidateCaptureLifecycleTest`,
`NativeBlockCandidateScanTest`, `NativeBlockCandidateRegressionTest` and
`NativeBoundaryFaceProvenanceTest`; raw enumeration and supplemental candidates
by `NativeEntityEnumerationTest` and `RaycastSupplementalCandidateTest`;
production traversal and refresh by `PreciseCandidateTraversalTest` and
`PreciseCaptureRefreshTest`; and selector/runtime presentation by
`SpatialSelectorSessionTest`, `PingSelectorReleaseTest`,
`ClientPingRuntimeInteractionTest`, `SpatialOverlayRendererPresentationTest`,
`SpatialOverlayRendererFollowerTest` and `SelectorPreciseTargetLabelsTest`.
Fixtures are headless, including a constructed client level and real
`Minecraft` view vectors, with recording ports for the overlay checks. The
multipart supplement is a factory fixture. The period-key configuration and
persistence coverage is under
[configuration verification](configuration-ui.md#inventory-and-spatial-selector-configuration);
the transformed Sable scanner is under
[integration evidence](integrations.md#sable-integration-coverage).

## Selection-policy and input-state seams

The [selection policy](../../architecture/picking/selection_policy.md) has
focused unit and contract evidence: `ToggleInputStateTest` and
`NativeSelectorMixinContractTest` cover the native press origin, the non-repeat
gate and the toggle hooks at contract level; `ClientConfigTargetSelectionTest`
covers target-selection choices; `EntitySelectionBlacklistTest` and
`EntitySelectionBlacklistDefaultRuleTest` cover registration, idempotent
removal, the exact default IDs and near misses; `PingClipContextTest` and
`NativeLocalShapePolicyTest` cover Cyclic block IDs and local-shape
pass-through. The Cyclic fixtures supply IDs through a resolver seam rather than
loaded blocks.

## Exact entity-local picking and Create raycast seams

`EntityLocalGeometryRegistryTest` covers registry reporting and disclosure;
`EntityParentFrameTest`, `NativeLocalShapeTraversalTest`,
`LoadedExactCandidateTest` and `PickingFrameContextTest` cover frame and
projection, traversal failure, loaded-exact discovery and pick-frame context;
`RaycastCandidateFlowTest` covers projected native competition, owned non-hit
rejection and the origin-contact cases. These are headless entity and geometry
fixtures. Create and Aeronautics coverage is under
[Create raycast seams](integrations.md#create-raycast-seams) and
[Aeronautics rotor coverage](integrations.md#aeronautics-rotor-coverage).

## Capture and acceptance range

`ServerConfigBoundsTest`, `RaycastCandidateFlowTest` and
`OptionalDependencySafetyTest` cover server clamps, native seams and absent
optional integration. The isolated class loader proves the disabled Distant
Horizons boundary without the API; the Common runtime carries the pinned 5.1.0
test-scope API.
`DistantHorizonsWorldTraceTest` covers captured-world selection, unique-match
binding, cache reuse, expiry and isolation, reader interleaving and the
client-thread binding fence; ordinary and Precise captures retain the
generation and level fences described by
[capture](../../architecture/picking/capture.md).
`ClientPingRuntimeNativeRangeTest` covers bounded native and supplemental
endpoints, large-coordinate rounding, exact boundary misses, native face
preservation, the Precise Distant Horizons adapter and a Precise block beyond
native range. `MinecraftAuthoritativeTargetValidatorTest` covers the represented
boundary accept/reject. The
[capture range contract](../../architecture/picking/range.md) owns the limits
and integration matrix.

## Back-hover return state

`BackHoverControllerTest` covers the standalone always-on model: the frozen
resolved dwell, the exact deadline and read-only dwell-window progress, one
return per held focus, restart on focus change, a clamped clock rewind, a
gesture hit and a due
dwell on the same sample sharing one return, a blocked gesture that ends outside
Back not clearing the lock, and idempotent `end` with an unblocked fresh
session. Its stroke-gated cases cover withdrawing below the stroke on the
deadline without cancelling an independent gesture or releasing the shared
lock, a fresh dwell after re-crossing, and a shortcut needing no hover credit.

`SpatialBackFreezeTest` drives real turns through `SpatialController`. It
checks the first Back contact after other choices or a content refresh, the
time and angle boundaries (including wraparound, narrow sectors and fractional
input), and protection taking priority over an otherwise valid retrace.
It distinguishes a physical departure from a projection correction and the
exact timeout from the first later sample. The thaw tests check event identity,
fresh timing without frozen gesture credit, the independent held lock and
one freeze per visit. Re-entry, pruning, release and cancellation cases guard
against stale protection or spurious thaws. `SpatialControllerTest` checks
that a dwell-opened child remains unprotected.

## Headless spatial radial menu

`SpatialControllerTest` and `SpatialPreferredBearingTest` cover the radial
model, viewport handling, programmatic placement and return, preferred bearing,
and relayout. `SpatialControllerTest` also covers display eligibility at the
exact stroke boundary, an action release outside the deadzone but short of the
stroke distance, and a relayout that changes eligibility: the fresh-stroke
requirement then needs further physical movement while accumulated real input
remains available. Its shared-threshold cases keep an exact equality landing in
the deadzone without focus, while actual movement beyond it can still admit an
eligible dwell or turn.

`SpatialControllerTest` checks when the controller reports the read-only forward
dwell window for an enterable branch with a default action at the exact frozen
stroke gate; a focused branch inside the stroke band and a leaf report none.
The forward dwell window carries the latest effective movement as its start and the
frozen threshold as its duration. Reading it advances no navigation, and the
branch enters once at that threshold. Effective movement starts and restarts the
window; zero input and projection confinement leave the start unchanged; a
replaced root re-points it to the new focus entry at that entry's start; cancel
clears it.

`SpatialControllerTest` also covers stroke-gated Back dwell: the shared
deadzone and stroke boundary needs actual focus, sub-stroke Back focus keeps
its release behavior without a dwell window, the stroke starts the dwell,
movement above it preserves the window, shrinking below it clears the dwell,
re-crossing starts a fresh window, and completion returns once without
cascading. A Back retrace can build before the stroke while disabled shortcuts
do not preempt the stroke-started dwell.

`SpatialSelectorSessionTest`, `NativeSelectorInputTest`,
`NativeSelectorContentTest` and `SelectorToggleLabelsTest` cover the production
facade, input normalization, content bridge and labels. The
`SpatialSelectorSessionTest` sensitivity case covers clamping a finite sample
whose scaled product overflows and moving inward immediately on reversal.

## Gesture awareness and Back gestures

`SpatialControllerTest` covers the qualified-turn gate at headless level. With
gesture awareness enabled, a qualified forward turn opens the focused branch at
its retained corner without dwell; with it disabled, the same turn contributes
effective trail travel and restarts the dwell window, and ordinary dwell opens
the branch at the pointer. The qualified-turn and forward-dwell cases run with
gesture awareness both disabled and enabled, and the Back exception does not
change an ordinary forward branch. Back retrace and Back turn both require
gesture awareness enabled and the Back exception off; an ordinary radial menu
retraces toward its parent anchor, a row-anchored item or fluid menu retraces
toward its selected row, and a blocked retrace cannot rearm itself inside a new
deadzone. Stroke-admitted Back hover remains available under every gesture
combination. A gesture and a due dwell on the same sample return only one level,
and a gesture return blocks the same physical action from cascading through the
parent Back. `ClientPingRuntimeInteractionTest` covers the pre-open trajectory
with gesture awareness disabled: the early-open shortcut still opens the root,
the complete trajectory reaches the selector, and ordinary dwell opens the
focused branch at the pointer. Its post-press edit case keeps the held wheel's
gesture awareness frozen until the next press, where the edited value admits
the qualified turn without dwell.

## Native client interaction runtime

`ClientPingRuntimeInteractionTest` drives the production runtime through
headless world, cursor and clock ports; `ClientPingDispatchReceiptTest`,
`WheelMouseCaptureLifecycleTest`, `WheelMouseCaptureTest` and
`NativeSelectorMixinContractTest` add send receipts and transport-failure
rollback, mouse ownership and the mapped mixin contract. The lifecycle fixture
checks that a reentrant handoff prevents a stale cursor acquisition report.
The ownership contract is [wheel interaction](../../architecture/picking/wheel.md#mouse-ownership).
`ClientPingRuntimeInteractionTest` also covers the high-contrast preference
frozen into the native paint style at press, with an edited preference observed
on the next hold.

The runtime fixture injects wheel measurement and presentation failures.
It checks release after interruption, replacement of an interaction during a
callback, scroll ownership during a failed frame read, inventory stay-open,
virtual holds and recovery on a later press. It checks independent recovery
reports after successive inventory layout and opening failures and verifies
that a world change clears pending reports. `ClaimedInputStateTest` checks
that repeats of an interrupted key cannot rearm the hold and that a new key
can still take ownership after a rebind.
Exit animation failure and a local row display fallback exercise the distinction
between discarding optional work and aborting an active interaction.

## Inventory list gestures and navigation

`InventoryGestureTest`, `InventoryListModelTest` and `SpatialSelectorSessionTest`
cover the gesture helper, row model and production session. Shared-threshold
cases distinguish an exact equality landing (inclusive deadzone, no side intent,
ordinary row release) from a further actual outward crossing that establishes
side intent and can enter the selected item's menu on the Forward side, with
overshoot still discarded on reversal. `InventoryGestureTest` compares split
and batched fractional approaches to the Back stroke in both orientations.
It distinguishes a physical landing from an equal endpoint after alignment,
panel movement or discarded overshoot, and checks withdrawal on reversal.
The same fixture covers the list Back retrace corridor at the logical
midpoint of the Back-side panel edge in both
orientations, and the list Back turn's own approach, corner and outbound
evidence, including split outbound samples, net direction and rejection of
screen-edge or raw overshoot that does not produce a real Back stroke.
`SpatialControllerTest` covers the row-anchored radial item or fluid submenu
retrace toward its row and its parent-row anchor. Its retrace-travel cases also
cover `repositionExternal`, rebase and viewport clipping whose follow-up tiny
input cannot supply travel; alignment and a blocked gesture cannot release the
shared Back lock. Its external Back cases distinguish focus from a completed
side stroke and check that an item push does not arm freeze protection.
`SpatialSelectorSessionTest` adds screen-edge-clipped batched and
split mixed-XY strokes that cannot manufacture a retrace or turn, a row change
after Back focus is lost that cannot reuse the prior approach bearing, and true
perpendicular turns whose approach is split or batched. Its list Back cases
cover release suppression before dwell, withdrawal and fresh timing, screen-edge
stroke completion and the held lock across relayout. Turning into the list
preserves a genuine Details thaw without freezing the list; both off-axis
dwell and a short in-corridor retrace remain available.
`NativeSelectorContentTest` feeds mixed
item/fluid packets through the production
content bridge. `SpatialInventoryNavigationIntegrationTest` provides the headless
session and frame-painting fixture for list navigation and painted rows.

`SpatialSelectorSessionTest` checks list entry, empty and degraded states,
row-quality changes, text-only display projections and recovery across
logging profiles. Count-only updates, scrolling and stable frames exercise
suppression without disclosing healthy rows or the contents of display payloads.

The sensitivity cases in `SpatialSelectorSessionTest` distinguish
raw fractional wheel rows and signed unlock travel from scaled pointer Y, and
clamped pointer travel from unspent raw outward travel at the screen edge. They
cover list endpoint clamping and held-return rearming, plus direct row release
versus Back focus for edge landings, with same-endpoint batched and split
native-input streams on both sides and at 1×/1.2× sensitivity.

## Double-click Danger and inventory stay-open

`LookInputTrackerTest`, `RapidDangerControllerTest` and
`InventorySelectionStayControllerTest` cover the look model, Danger controller
and stay-open controller; `ClientPingRuntimeInteractionTest` and
`SpatialSelectorSessionTest` add the runtime paths and inventory predicate, and
`NativeSelectorMixinContractTest` covers the look-input hooks at contract level.
Configuration, catalog, option-codec and locale coverage is under
[configuration verification](configuration-ui.md#double-click-danger-and-inventory-stay-open-configuration).
