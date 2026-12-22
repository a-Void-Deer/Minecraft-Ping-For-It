# Interaction verification

[Verification index](README.md) · [Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

This page inventories how input leads to capture, picking, wheel selection or
cancellation, and how the tests observe each step.

## Capture, wheel and cancellation

The press-to-wheel surface is covered in three layers.

| Layer | Tests | What the tests observe |
| --- | --- | --- |
| State machine and coordinator | `PingInteractionStateMachineTest`, `PingCaptureCoordinatorTest` and `PingSelectorReleaseTest` | Press timestamping, short and long-press boundaries, pending capture release, the boundary between reaching wheel eligibility and actually entering the selector state before wheel release rules apply, release fencing, stale and reentrant completions, target-gone actions and external supersession. |
| Snapshot construction | `TargetSnapshotTest`, `TargetSnapshotBlockClassificationTest`, `MinecraftTargetSnapshotFactoryDetailedTest`, `MinecraftTargetSnapshotFactoryFaceTest` and `MinecraftSyntheticBlockFaceTest` | Snapshot construction and block classification. |
| Compatibility, diagnostics, cancel picking and runtime ports | `LongPressCompatibilityControllerTest`, `LongPressCompatibilityDispatchTest`, `ClientBusinessDiagnosticsTest`, `CancelCandidatePickerTest`, `ClientPingRuntimeInteractionTest` and `ClientPingRuntimeCancellationSamplingTest` | Rapid-click and deferred-press compatibility, diagnostics, cancel picking and runtime input ports. |

The abort-plus-late-completion seam is covered by `PingSelectorReleaseTest` and
`ClientPingRuntimeInteractionTest`.
`ClientPingRuntimeInteractionTest#fallbackStaleOwnUnpingSendsOneRemoveWithoutDismissingTheVisual`
checks that unpinging a fallback-only stale own record sends one REMOVE and keeps
the marker in the local render list.

These are headless state, factory, controller and synthetic-level fixtures. They
do not open a game client or server.

### Gesture shortcut opening

`GestureSkipHoldTest` covers the passive pre-open model at headless level. Its
cases cover the inclusive wait and exclusive deadzone edges, GUI-scaled
displacement, single-use history, ownership handoff, invalid-scale samples and
resource bounds. A 4097th sample discards all history until a new hold.

The gesture cases in `ClientPingRuntimeInteractionTest` add crossing before and
after the wait, frozen settings, an independent long press, release and abort
paths, one-time selector entry, dwell and trail history, and native ownership. A
sensitivity case distinguishes raw GUI displacement for shortcut eligibility from
replay and subsequent pointer movement. Replay and later movement use the
press-frozen multiplier once per sample. It also covers re-priming without added
travel and fractional movement on a new hold with a different multiplier.

Configuration persistence is under
[configuration verification](configuration-ui.md#inventory-and-spatial-selector-configuration).
These are headless model and runtime fixtures, not a live client.

## Precise live candidate capture

| Area | Tests | What the tests observe |
| --- | --- | --- |
| Candidate acquisition, native scanning and provenance | `FrozenCandidateAcquisitionTest`, `CandidateCaptureLifecycleTest`, `NativeBlockCandidateScanTest`, `NativeBlockCandidateRegressionTest` and `NativeBoundaryFaceProvenanceTest` | Priority and nearest-candidate allocation, incomplete and missing evidence, one-time evidence attachment, superseded and aborted tokens, native segment scanning, boundary faces and origin containment. |
| Raw enumeration and supplemental candidates | `NativeEntityEnumerationTest` and `RaycastSupplementalCandidateTest` | Off-ray visible lookup without walking native entity sections, finite supplemental scan bounds, failure handling, blacklist and spectator filters, and canonical dragon and XP identities. |
| Production traversal and refresh | `PreciseCandidateTraversalTest` and `PreciseCaptureRefreshTest` | Real `Minecraft` view-vector cones, branch-entry and period refreshes, native-first publication, in-flight coalescing, leave and world-change fences, scheduling fallback and reentrancy. |
| Selector and runtime presentation | `SpatialSelectorSessionTest`, `PingSelectorReleaseTest`, `ClientPingRuntimeInteractionTest`, `SpatialOverlayRendererPresentationTest`, `SpatialOverlayRendererFollowerTest` and `SelectorPreciseTargetLabelsTest` | Candidate labels, frozen faces and release rules, painted-publication acknowledgement, painted-only release and follower handoff. |

The fixtures are headless and include a constructed client level and real
`Minecraft` view vectors, with recording ports for the overlay checks. The
multipart supplement is a factory fixture. The period-key configuration and
persistence coverage is under
[configuration verification](configuration-ui.md#inventory-and-spatial-selector-configuration).
The transformed Sable scanner is under
[integration evidence](integrations.md#sable-integration-coverage).

These checks cover the capture and selection model. Live network refresh timing
and the painted overlay remain outside them.

## Selection-policy and input-state seams

The [selection policy](../../architecture/picking/selection_policy.md) has
focused unit and contract evidence. `ToggleInputStateTest` and
`NativeSelectorMixinContractTest` cover the native press origin, the non-repeat
gate and the toggle hooks at contract level. `ClientConfigTargetSelectionTest`
covers target-selection choices. `EntitySelectionBlacklistTest` and
`EntitySelectionBlacklistDefaultRuleTest` cover registration, idempotent
removal, the exact default IDs and near misses. `PingClipContextTest` and
`NativeLocalShapePolicyTest` cover Cyclic block IDs and local-shape pass-through.
The Cyclic fixtures supply IDs through a resolver seam rather than loaded blocks.

These are headless state, contract and resolver-seam fixtures.

## Exact entity-local picking and Create raycast seams

`EntityLocalGeometryRegistryTest` covers registry reporting and disclosure.
`EntityParentFrameTest`, `NativeLocalShapeTraversalTest`,
`LoadedExactCandidateTest` and `PickingFrameContextTest` cover frame and
projection, traversal failure, loaded-exact discovery and pick-frame context.
`RaycastCandidateFlowTest` covers projected native competition, owned non-hit
rejection and the origin-contact cases. These are headless entity and geometry
fixtures. Create and Aeronautics coverage is under
[Create raycast seams](integrations.md#create-raycast-seams) and
[Aeronautics rotor coverage](integrations.md#aeronautics-rotor-coverage).

## Capture and acceptance range

`ServerConfigBoundsTest`, `RaycastCandidateFlowTest` and
`OptionalDependencySafetyTest` cover server clamps, native seams and absent
optional integration. An isolated class loader proves the disabled Distant
Horizons boundary without the API. The Common runtime carries the pinned 5.1.0
test-scope API.

`DistantHorizonsWorldTraceTest` covers captured-world selection, unique-match
binding, cache reuse, expiry and isolation, reader interleaving and the
client-thread binding fence. Ordinary and Precise captures retain the generation
and level fences described by
[capture](../../architecture/picking/capture.md).

`ClientPingRuntimeNativeRangeTest` covers bounded native and supplemental
endpoints, large-coordinate rounding, exact boundary misses, native face
preservation, the Precise Distant Horizons adapter and a Precise block beyond
native range. `MinecraftAuthoritativeTargetValidatorTest` covers acceptance and
rejection at the represented range boundary. The
[capture range contract](../../architecture/picking/range.md) owns the limits
and integration matrix.

These fixtures are headless range, validator and optional-boundary checks. They
do not exercise a live Distant Horizons installation, a live server connection
or real terrain.

## Back-hover return state

`BackHoverControllerTest` covers the standalone always-on model:

- The frozen resolved dwell exposes the exact deadline and read-only dwell-window progress.
- One return is reported per held focus. Focus change restarts the dwell, and a clamped clock rewind keeps the deadline.
- A gesture hit and a due dwell on the same sample share one return and one lock.
- A blocked gesture that ends outside Back does not clear the lock.
- `end` is idempotent, and an unblocked fresh session starts normally.
- Stroke-gated cases cover withdrawing below the stroke on the deadline without cancelling an independent gesture or releasing the shared lock, a fresh dwell after re-crossing, and a shortcut needing no hover credit.

`SpatialBackFreezeTest` drives real turns through `SpatialController`. It checks
the first Back contact after other choices or a content refresh, and time and
angle boundaries including wraparound, narrow sectors and fractional input.
Protection takes priority over an otherwise valid retrace. The fixture
distinguishes a physical departure from a projection correction, and the exact
timeout from the first later sample. Thaw cases check event identity, fresh
timing without frozen gesture credit, the independent held lock and one freeze
per visit. Re-entry, pruning, release and cancellation cases guard against stale
protection or spurious thaws. `SpatialControllerTest` checks that a dwell-opened
child remains unprotected.

These are headless controller fixtures. They do not run a game loop or draw a
frame.

## Headless spatial radial menu

`SpatialControllerTest` and `SpatialPreferredBearingTest` cover the radial model,
viewport handling, programmatic placement and return, preferred bearing, and
relayout. `SpatialControllerTest` also covers display eligibility at the exact
stroke boundary, an action release outside the deadzone but short of the stroke
distance, and a relayout that changes eligibility. After that relayout, the
fresh-stroke requirement needs further physical movement while accumulated real
input remains available. Its shared-threshold cases keep an exact equality
landing in the deadzone without focus. Actual movement beyond the deadzone can
still admit an eligible dwell or turn.

`SpatialControllerTest` checks when the controller reports the read-only forward
dwell window. An enterable branch with a default action reports it at the exact
frozen stroke gate. A focused branch inside the stroke band and a leaf report
none. The forward dwell window carries the latest effective movement as its start
and the frozen threshold as its duration. Reading it advances no navigation, and
the branch enters once at that threshold. Effective movement starts and restarts
the window. Zero input and projection confinement leave the start unchanged. A
replaced root re-points it to the new focus entry at that entry's start. Cancel
clears it.

`SpatialControllerTest` also covers stroke-gated Back dwell. The shared deadzone
and stroke boundary needs actual focus. Sub-stroke Back focus keeps its release
behavior without a dwell window. The stroke starts the dwell. Movement above it
preserves the window, while shrinking below it clears the dwell. Re-crossing
starts a fresh window. Completion returns once without cascading. A Back retrace
can build before the stroke, while disabled shortcuts do not preempt the
stroke-started dwell.

`SpatialSelectorSessionTest`, `NativeSelectorInputTest`,
`NativeSelectorContentTest` and `SelectorToggleLabelsTest` cover the production
facade, input normalization, content bridge and labels. A sensitivity case in
`SpatialSelectorSessionTest` clamps a finite sample whose scaled product
overflows and moves inward immediately on reversal.

These are headless model and session fixtures. They do not open a game screen or
draw an overlay.

## Gesture awareness and Back gestures

`SpatialControllerTest` covers the qualified-turn gate at headless level:

- With gesture awareness enabled, a qualified forward turn opens the focused branch at its retained corner without dwell.
- With gesture awareness disabled, the same turn contributes effective trail travel and restarts the dwell window. Ordinary dwell opens the branch at the pointer.
- The qualified-turn and forward-dwell cases run with gesture awareness both disabled and enabled. The Back exception does not change an ordinary forward branch.
- Back retrace and Back turn both require gesture awareness enabled and the Back exception off. An ordinary radial menu retraces toward its parent anchor, and a row-anchored item or fluid menu retraces toward its selected row. A blocked retrace cannot rearm itself inside a new deadzone.
- Stroke-admitted Back hover remains available under every gesture combination.
- A gesture and a due dwell on the same sample return only one level. A gesture return blocks the same physical action from cascading through the parent Back.

`ClientPingRuntimeInteractionTest` covers the pre-open trajectory with gesture
awareness disabled. The early-open shortcut still opens the root, the complete
trajectory reaches the selector, and ordinary dwell opens the focused branch at
the pointer. Its post-press edit case keeps the held wheel's gesture awareness
frozen until the next press. After that press, the edited value admits the
qualified turn without dwell.

These are headless controller and runtime fixtures. They do not exercise the live
screen or native input.

## Native client interaction runtime

`ClientPingRuntimeInteractionTest` drives the production runtime through headless
world, cursor and clock ports. `ClientPingDispatchReceiptTest`,
`WheelMouseCaptureLifecycleTest`, `WheelMouseCaptureTest` and
`NativeSelectorMixinContractTest` add send receipts and transport-failure
rollback, mouse ownership and the mapped mixin contract. The lifecycle fixture
checks that a reentrant handoff prevents a stale cursor acquisition report. The
ownership contract is
[wheel interaction](../../architecture/picking/wheel.md#mouse-ownership).
`ClientPingRuntimeInteractionTest` also covers the high-contrast preference
frozen into the native paint style at press, with an edited preference observed
on the next hold.

The runtime fixture injects wheel measurement and presentation failures. It
checks release after interruption, replacement of an interaction during a
callback, scroll ownership during a failed frame read, inventory stay-open,
virtual holds and recovery on a later press. It checks independent recovery
reports after successive inventory layout and opening failures and verifies that
a world change clears pending reports. `ClaimedInputStateTest` checks that
repeats of an interrupted key cannot rearm the hold and that a new key can still
take ownership after a rebind.

Exit animation failure and a local row display fallback exercise the distinction
between discarding optional work and aborting an active interaction.

These are headless runtime, recording-port and mixin-contract fixtures. They
drive selector state through headless ports and record paint calls, but they do
not create a game window or draw pixels in it.

## Inventory list gestures and navigation

`InventoryGestureTest`, `InventoryListModelTest` and
`SpatialSelectorSessionTest` cover the gesture helper, row model and production
session. Shared-threshold cases distinguish an exact equality landing from a
further actual outward crossing. At equality, the inclusive deadzone applies
with no side intent, and an ordinary row releases. The further crossing
establishes side intent and can enter the selected item's menu on the Forward
side. Overshoot is still discarded on reversal.

`InventoryGestureTest` compares split and batched fractional approaches to the
Back stroke in both orientations. It distinguishes a physical landing from an
equal endpoint after alignment, panel movement or discarded overshoot, and checks
withdrawal on reversal. The same fixture covers the list Back retrace corridor at
the logical midpoint of the Back-side panel edge in both orientations. It covers
the list Back turn's own approach, corner and outbound evidence, including split
outbound samples, net direction, and rejection of screen-edge or raw overshoot
that does not produce a real Back stroke.

`SpatialControllerTest` covers the row-anchored radial item or fluid submenu
retrace toward its row and its parent-row anchor. Its retrace-travel cases also
cover `repositionExternal`, rebase and viewport clipping whose follow-up tiny
input cannot supply travel. Alignment and a blocked gesture cannot release the
shared Back lock. Its external Back cases distinguish focus from a completed side
stroke and check that an item push does not arm freeze protection.

`SpatialSelectorSessionTest` adds screen-edge-clipped batched and split mixed-XY
strokes that cannot manufacture a retrace or turn. A row change after Back focus
is lost cannot reuse the prior approach bearing. True perpendicular turns use a
split or batched approach. Its list Back cases cover release suppression before
dwell, withdrawal and fresh timing, screen-edge stroke completion and the held
lock across relayout. Turning into the list preserves a genuine Details thaw
without freezing the list. Both off-axis dwell and a short in-corridor retrace
remain available.

`NativeSelectorContentTest` feeds mixed item and fluid packets through the
production content bridge. `SpatialInventoryNavigationIntegrationTest` provides
the headless session and recorded production-paint fixture for list navigation
and painted rows.

`SpatialSelectorSessionTest` checks list entry, empty and degraded states,
row-quality changes, text-only display projections and recovery across logging
profiles. Count-only updates, scrolling and stable frames exercise suppression
without disclosing healthy rows or the contents of display payloads.

The sensitivity cases in `SpatialSelectorSessionTest` distinguish raw fractional
wheel rows and signed unlock travel from scaled pointer Y, and clamped pointer
travel from unspent raw outward travel at the screen edge. They cover list
endpoint clamping and held-return rearming. They also cover direct row release
versus Back focus for edge landings, with same-endpoint batched and split
native-input streams on both sides and at 1×/1.2× sensitivity.

These are headless model, session and recorded-paint fixtures. They do not verify
rendered pixels.

## Double-click Danger and inventory stay-open

`LookInputTrackerTest` covers the signed look-sample model, generation fences,
pixel conversion and 3D angles. `RapidDangerControllerTest` covers the Danger
controller's first-create, pending-tap, adjacent-window, angle-tolerance,
look-generation and live-compatibility cases. `InventorySelectionStayControllerTest`
covers stay-open decisions, frame cancellation, path exit and reset.
`ClientPingRuntimeInteractionTest` and `SpatialSelectorSessionTest` add the
runtime paths and inventory predicate, and `NativeSelectorMixinContractTest`
covers the look-input hooks at contract level.

Configuration, catalog, option-codec and locale coverage is under
[configuration verification](configuration-ui.md#double-click-danger-and-inventory-stay-open-configuration).
These are headless fixtures.
