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

`BackHoverControllerTest` covers the standalone timing model: a single threshold
trigger, no repeat while focus is held, restart on leave and re-entry, a blocked
parent Back through held focus, clamped rewinds, idempotent `end`, and inert or
disabled sessions.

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
stroke gate; a focused branch inside the stroke band, a leaf and Back report
none. The window carries the latest effective movement as its start and the
frozen threshold as its duration. Reading it advances no navigation, and the
branch enters once at that threshold. Effective movement starts and restarts the
window; zero input and projection confinement leave the start unchanged; a
replaced root re-points it to the new focus entry at that entry's start; cancel
clears it.

`SpatialSelectorSessionTest`, `NativeSelectorInputTest`,
`NativeSelectorContentTest` and `SelectorToggleLabelsTest` cover the production
facade, input normalization, content bridge and labels. The
`SpatialSelectorSessionTest` sensitivity case covers clamping a finite sample
whose scaled product overflows and moving inward immediately on reversal.

## Gesture selection mode

`SpatialControllerTest` covers the qualified-turn gate at headless level. With
the mode enabled, a qualified forward turn opens the focused branch at its
retained corner without dwell; with it disabled, the same turn contributes
effective trail travel and restarts the dwell window, and ordinary dwell opens
the branch at the pointer. The qualified-turn and forward-dwell cases run with
the mode both disabled and enabled. A separate Back trajectory stays outside the
retrace corridor and crosses both mode choices with both hover choices: with
hover off, a qualified Back turn returns under either mode; with hover on, the
shared Back-hover deadline still controls the return under either mode.

`ClientPingRuntimeInteractionTest` covers the pre-open trajectory with the mode
disabled: the early-open shortcut still opens the root, the complete trajectory
reaches the selector, and ordinary dwell opens the focused branch at the
pointer. Its post-press edit case keeps the held wheel's mode frozen until the
next press, where the edited mode admits the qualified turn without dwell.

## Native client interaction runtime

`ClientPingRuntimeInteractionTest` drives the production runtime through
headless world, cursor and clock ports; `ClientPingDispatchReceiptTest`,
`WheelMouseCaptureLifecycleTest`, `WheelMouseCaptureTest` and
`NativeSelectorMixinContractTest` add send receipts and transport-failure
rollback, mouse ownership and the mapped mixin contract. The ownership contract
is [wheel interaction](../../architecture/picking/wheel.md#mouse-ownership).
`ClientPingRuntimeInteractionTest` also covers the high-contrast preference
frozen into the native paint style at press, with an edited preference observed
on the next hold.

## Inventory list gestures and navigation

`InventoryGestureTest`, `InventoryListModelTest` and `SpatialSelectorSessionTest`
cover the gesture helper, row model and production session. Shared-threshold
cases distinguish an exact equality landing (inclusive deadzone, no side intent,
ordinary row release) from a further actual outward crossing that establishes
side intent and can navigate, with overshoot still discarded on reversal.
`NativeSelectorContentTest` feeds mixed item/fluid packets through the production
content bridge. `SpatialInventoryNavigationIntegrationTest` provides the headless
session and frame-painting fixture for list navigation and painted rows.

The sensitivity cases in `SpatialSelectorSessionTest` distinguish
raw fractional wheel rows and signed unlock travel from scaled pointer Y, and
clamped pointer travel from unspent raw outward travel at the screen edge. They
cover list endpoint clamping and held-Back rearming, plus direct row release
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
