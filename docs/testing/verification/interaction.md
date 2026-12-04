# Interaction verification

This page inventories capture, selection, input, radial-menu and inventory-list
interaction coverage and its known automated gaps. Read the
[verification guide](README.md) for shared evidence rules; pending gameplay
checks remain in the [manual and integration
matrix](manual-integration.md#pending-manual-and-integration-matrix).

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
by `PingSelectorReleaseTest` and `ClientPingRuntimeInteractionTest`. These are
headless state, factory, controller and synthetic-level fixtures.

### Gesture shortcut opening

`GestureSkipHoldTest` covers the passive pre-open model at headless level:
inclusive wait and exclusive deadzone edges, GUI-scaled displacement, single-use
history, ownership handoff and resource bounds. The gesture cases in
`ClientPingRuntimeInteractionTest` add crossing before and after the wait,
frozen settings, an independent long press, release and abort paths, one-time
selector entry, dwell and trail history, and native ownership. A source-reviewed
sensitivity case distinguishes raw GUI displacement for shortcut eligibility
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
pass-through. The Cyclic fixtures supply IDs through a resolver seam, not loaded
blocks; the ordinary world-clip route is covered by source and bytecode review.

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
Horizons boundary without the API; the Common runtime also carries the pinned
5.1.0 test-scope API, so absence is not established by the whole runtime.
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
model, viewport handling, programmatic placement and return, relayout and
preferred bearing. `SpatialControllerTest` also covers display eligibility at
the exact stroke boundary, an action release outside the deadzone but short of
the stroke distance, and menu relayout that changes display eligibility, with
further physical movement needed to satisfy the fresh-stroke requirement and
accumulated real input still available. It also covers the shared radial
threshold: an exact equality landing stays in the deadzone without focus, while
actual movement beyond it can still admit an eligible dwell or turn.
`SpatialSelectorSessionTest`, `NativeSelectorInputTest`,
`NativeSelectorContentTest` and
`SelectorToggleLabelsTest` cover the production facade, input normalization,
content bridge and labels. These are headless model, session,
input-normalization and client-facade fixtures. The source-reviewed
`SpatialSelectorSessionTest` sensitivity case covers clamping a finite sample
whose scaled product overflows and moving inward immediately on reversal.

## Native client interaction runtime

`ClientPingRuntimeInteractionTest` drives the production runtime through
headless world, cursor and clock ports; `ClientPingDispatchReceiptTest`,
`WheelMouseCaptureLifecycleTest`, `WheelMouseCaptureTest` and
`NativeSelectorMixinContractTest` add send receipts and transport-failure
rollback, mouse ownership and the mapped mixin contract. The ownership contract
is [wheel interaction](../../architecture/picking/wheel.md#mouse-ownership).
The level-change case drives the runtime entry directly, not the
`LevelRenderer.setLevel` injection or a live game/heap unload.
`ClientPingRuntimeInteractionTest` also covers the high-contrast preference
frozen into the native paint style at press, with an edited preference observed
on the next hold.

## Inventory list gestures and navigation

`InventoryGestureTest`, `InventoryListModelTest` and `SpatialSelectorSessionTest`
cover the gesture helper, row model and production session. Shared-threshold
cases distinguish an exact equality landing (inclusive deadzone, no side intent,
ordinary row release) from a further actual outward crossing that establishes
side intent and can navigate, with overshoot still discarded on reversal. The
mixed-lane `NativeSelectorContentTest` cases feed packets through the production
content bridge and passed headlessly at `b30c0f1e`. The headless navigation and
frame-painting fixture in `SpatialInventoryNavigationIntegrationTest` is
source-reviewed only.

The sensitivity cases in `SpatialSelectorSessionTest` distinguish
raw fractional wheel rows and signed unlock travel from scaled pointer Y, and
clamped pointer travel from unspent raw outward travel at the screen edge. They
cover list endpoint clamping and held-Back rearming, plus direct row release
versus Back focus for edge landings, with same-endpoint batched and split
native-input streams on both sides and at 1×/1.2× sensitivity. Real wheel
callbacks and live GUI-scale behavior at low and high sensitivity remain
unverified. Panel, text and Back paint coverage is under [rendering
verification](rendering.md#selector-overlay-layout-and-frame-rendering).

## Double-click Danger and inventory stay-open

`LookInputTrackerTest`, `RapidDangerControllerTest` and
`InventorySelectionStayControllerTest` cover the look model, Danger controller
and stay-open controller; `ClientPingRuntimeInteractionTest` and
`SpatialSelectorSessionTest` add the runtime paths and inventory predicate, and
`NativeSelectorMixinContractTest` covers the look-input hooks at contract level.
Configuration, catalog, option-codec and locale coverage is under
[configuration verification](configuration-ui.md#double-click-danger-and-inventory-stay-open-configuration).

## Known automated gaps

Every surface above is headless or contract-level. Shared live-client and
end-to-end gaps remain: real input and GUI callbacks, vanilla saved-binding
restoration and physical key-repeat across Fabric, Forge and NeoForge,
GLFW/loader delivery, Mixin application, native cursor and desktop behavior,
rendered frames, GPU submission, loader gameplay and multiplayer sessions.

- the shared client/server `entity_block` classification path end to end,
  including synthetic-face provenance from every optional producer;
- the cancellation of a display-hidden or fallback-only `STALE` record without
  authoritative expiry, from rejection of its `REMOVE` to keeping the record
  without retrying another candidate; the covered
  `ClientPingRuntimeInteractionTest#fallbackStaleOwnUnpingSendsOneRemoveWithoutDismissingTheVisual`
  case receives `CANCELLED` instead. Real transport and server adjudication,
  natural-expiry eviction and same-ID replay, and live press-edge and
  moving-target behavior remain open;
- rapid and deferred long-press beyond controller and config slices: the
  focus-loss `KeyMapping.releaseAll` hook, screen and level lifecycle, and
  genuinely asynchronous completion;
- live camera and rebound-key delivery for the gesture shortcut; live entity
  lookup and a complete client frame for cancellation sampling;
- a live asynchronous edit between press and release for the content-intent
  toggle; OFF-mode declared-navigation-group behavior and an inventory whose
  allowed set lacks Attention have no dedicated fixture in either mode;
- asynchronous completion after lifecycle abort in a real input or loader
  context, including token invalidation and ownership clear;
- in-game Create and Aeronautics validation for the exact entity-local picking
  seams; live Cyclic or TIAB validation for the selection-policy seams;
- the complete range pipeline across native, Distant Horizons, Create and Sable,
  packet transport and authoritative acceptance, including an installed Distant
  Horizons runtime, a live single-player session and unbounded-geometry
  wall-clock behavior;
- deterministic local-position ordering of equal-distance, same-kind local child
  hits: the x/y/z comparator is source-confirmed, no test exercises position
  ordering, and the focused tie case pins only block versus fluid;
- Back-hover in-game timing and input route; radial native input callback,
  configuration or world-candidate source, whose content bridge is not native
  input or HUD evidence;
- the [double-click Danger](../../architecture/input/double-click-danger.md)
  look-input bridge on a live client: real spyglass, invert and
  ignored-initial-callback behavior across loaders;
- Precise game-world and chunk lifecycle, full client ticks and installed
  provider behavior;
- native-window delivery and gameplay confirmation of inventory selection
  reachability after the item-Back resize handoff; the navigation fixture does
  not instantiate the complete `ClientPingRuntime`, GLFW or `GuiGraphics`.
