# Rendering verification

[Verification index and evidence rules](README.md) ·
[Pending manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)

This page inventories name, geometry, presentation-subject, overlay and
renderer-seam coverage and its known automated gaps. The suites below collect CPU
geometry, recording-painter/queue or fake GL-state evidence.

## Name and geometry outcomes

`WheelSectorTest`, `EntityBlockGeometryRunnerTest`,
`EntityBlockGeometrySourceRegistryTest` and `VoxelShapeRenderUtilTest` cover
wheel sector colors, entity-block source modes and per-attempt
`RENDERED`/`EMPTY`/`FAILED` outcomes, and behavioral native-edge rendering.
`TargetNameComposerTest` and `TargetNamePlainTextTest` cover name composition and
the UTF-8 byte bound; the composer's event-named case builds no click or hover
fixtures.

`ClientTargetNameDecoderTest` and `TargetNameDiagnosticsTest` cover client
target-name decoding and the injected entity-name lookup, including fallback and
disclosure behavior. Real client-world getters, server name encoding and
production logger admission are separate checks. Shared production-helper
evidence is inventoried in
[shared exception diagnostics](integrations.md#shared-exception-diagnostics).

`OutlineDiagnosticsTest` and `BlockPresentationResolverTest` cover outline
source, registry and resolver diagnostics. Optional Flywheel and Create
diagnostic seams are inventoried under
[optional rendering coverage](integrations.md#optional-rendering-structural-coverage).

## Direction-indicator placement

`DirectionIndicatorGeometryTest` drives the production placement seam from a real
perspective projection. It covers `OFF` suppression, on-screen and
viewport-boundary suppression, and the distinct `CROSSHAIR` and `SCREEN_EDGE`
placements: crosshair projection-center anchors, with separate camera-plane
zero-depth and negative-depth mirror regressions; forward and behind safe-zone
bearings across asymmetric and symmetric insets; and independent per-side
render-time inset clamps for short and odd viewports. It also builds frame-local
viewports so a resize uses the new rectangle rather than a previous one. At
small crosshair radii, the icon cases check inside placement, exact fits and
outside placement for item, custom-texture and default icons. They include
opposite and diagonal bearings, near and far distance scales, and symmetric
results for cardinal directions at the fit threshold. Separate cases check the
`SCREEN_EDGE` inward offset and reject non-finite icon scales.

`DirectionIndicatorLayoutTest` checks the furthest fitting position for each
bearing against the four-sided GUI clip. Cases include disjoint inside and
outside fit ranges, rotated arrow corners, each icon footprint, and groups
that fit exactly at the float coordinates submitted by `PoseStack`. Other
cases exercise clips too small for the group or arrow, an empty clip, and
resizing back to a viewport where the requested radius fits. The
[direction-indicator safe area](../../config/client.md#direction-indicator-safe-area)
owns the behavior.

`CrosshairIndicatorBatchTest` records the production overlay's scissor calls,
two explicit boundary flushes, and submitted CPU meshes. It checks grouping
across repeated and different tints, a separate solid mesh for default icons,
per-target Z slots, and exclusion of ordinary, unprojected and wrong-dimension
markers from the pointer batch. It also exercises restoration of the parent
clip and caller pose after an item-render failure, and restoration of the
caller's depth-test state and comparison function across batch failures. A
native `GuiGraphics` transform case checks that flat and GUI-3D item origins
use the far marker's depth slot and remain behind the near marker, and a direct
item-draw case checks that a native failure restores the caller pose without
outer overlay cleanup. The 24 geometry, 18 layout and 7 batch cases (49 total)
passed in the focused five-suite regression on `7efb98a6`. These JUnit tests
do not measure actual framebuffer pixels, GL submissions, translucent blending
or frame time.

A separate hidden OpenGL window probe on the same renderer drew a quad across
a nested scissor. The last pixel inside was colored and the first pixel
outside kept its background color. The parent scissor, depth-test enable and
depth function were restored on normal exit and after an injected submission
failure. This probe did not exercise the in-game HUD or measure frame time.

A hidden OpenGL depth probe ran on `00ba596b` and `7efb98a6` using Minecraft's
`GuiGraphics` and `ItemRenderer`. The final run used the Common classes and
resources built by Gradle. At
`00ba596b`, all 24 pixels of the overlap between the vanilla paper item and a
near diamond marker came from the far paper item at both the ordinary and
`CROSSHAIR` near-marker entries; at `7efb98a6`, all 24 came from the near
diamond marker, while the 103 non-overlapping paper pixels remained. On
`7efb98a6`, all 176 foreground pixels of the vanilla 3D stone item matched the
native reference in both color and depth. Applying an extra -150 Z translation
in that run changed the depth of all 176 pixels. The probe used a hidden window
and did not exercise the in-game HUD, loader hooks or world projection.

## Container presentation subjects

`VanillaChestPresentationTest` exercises the production loaded-state chest
resolver and its ordered snapshot path.

NeoForge Vault registration and archive-backed metadata are inventoried under
[Create topology verification](integrations.md#vault-topology-grouping-and-presentation).
The
[presentation contract](../../architecture/rendering/presentation_subjects.md#vanilla-chests)
owns source ordering and coverage.

`BlockPresentationContextTest` covers loaded-state source gates for known
containers and tanks. The tank production optional route, filtered publication
and shell fallback are inventoried under
[tank topology verification](integrations.md#fluid-tank-topology-grouping-and-presentation).

## External block frame presentation

`ExternalBlockFramePresentationTest` exercises the production external frame path
with a synthetic bound plot and frozen render pose. `BlockModelOutlineStateTest`,
`BlockOutlineStateTest` and `VanillaChestPresentationTest` cover the related
state and prepared-snapshot seams; `NeoForgeExternalBakedModelReadTest` exercises
the NeoForge adapter through a restricted view. Together they cover resolution,
selection, state, native-AO and native-edge seams.
`CreateVaultProductionBoundaryTest` and `CreateFluidTankProductionBoundaryTest`
provide ordinary-topology controls at the same frame entry.

`clientLevelReplacementDropsPreparedExternalSnapshotsBoundToTheOldWorld` checks
that a client-level change clears prepared external snapshots bound to the old
world. Render-entity lookup and synthetic-display clears, the loader's
`LevelRenderer.setLevel` injection and heap release in a running game are
separate checks.

`EntityBlockGeometryTransformTest` checks large-coordinate placement and the
origin guard through the production pose path. `BlockPresentationResolverTest`
checks both public `resolve` entry points, including the ordinary-versus-external
view split.

## Base-fluid icon presentation

`SpatialFluidIconRendererTest` records production draw dispatch through a
recording sink, covering sprite fallback, diagnostics and lookup recovery.
Resource replacement is simulated rather than a live reload.
`FluidSpritesTest` covers native, linkage and service configuration failures
without a negative cache. Loader API and actual tea-asset assertions are
inventoried under
[native fluid presentation](integrations.md#native-fluid-presentation).

### Low-opacity quad regressions

`SpatialFluidIconQuadTest` checks the stock entity-translucent-emissive shader
assets and `GameRenderer` binding, then records production mesh, uniform and
submission state through a CPU oracle and fake GL-state seams.

## Selector overlay layout and frame rendering

`SpatialOverlayRendererTimingTest`, `SpatialOverlayTransitionsTest`,
`WheelOverlayRendererLayoutTest`, `SpatialOverlayRendererStyleTest`,
`SpatialOverlayRendererSectorTest` and `SpatialSquareProgressTest` cover CPU
overlay timing, layout and Back-progress models.

`SpatialOverlayRendererGuideTest`, `SpatialOverlayRendererGuideBatchTest`,
`SpatialOverlayRendererSolidBatchTest` and `WheelQuadBatchTest` cover radial
guides, deadzones and frame composition through recording paint and batch/queue
seams. They inspect CPU-recorded vertices and queue state.

`SpatialOverlayRendererFocusScaleTest`, `SpatialOverlayTransitionsBackgroundTest`
and `RadialGradientTest` cover focus scaling, background coverage and radial fill.

`SpatialInventoryLayoutTest`, `SpatialInventoryRowDisplayTest`,
`SpatialInventoryTextTest` and `SpatialInventoryQuantityPriorityTest` cover CPU
inventory layout, row display and text submission with supplied font metrics.

`SpatialInventoryBackTest`, `SpatialOverlayRendererAncestorBreadcrumbTest`,
`SpatialInventoryClearanceTest` and `SpatialInventoryNavigationIntegrationTest`
cover Back navigation, breadcrumb and clearance geometry, and native-normalized
list input. Selection and item-return coverage is inventoried in
[interaction verification](interaction.md#inventory-list-gestures-and-navigation).

`SpatialOverlayRendererFollowerTest`, `SpatialVisualTrailTest` and
`SpatialOverlayRendererTrailTest` cover crosshair and connector visibility,
shared trail history and paint/commit order. The
[wheel owner](../../architecture/picking/wheel.md#inventory-list) owns the
list/radial presentation handoff.

`SpatialOverlayRendererBorderTest`, `SpatialInventoryBorderTest` and
`SpatialSelectorSessionTest` cover border and selection-color projection.

`SpatialLabelAvoidanceTest` and `SpatialOverlayReadabilityTest` cover label
placement, collision resolution and readability with explicit font metrics.

`SpatialViewOffsetTest` and its projection suite cover the single rigid view
translation through the real headless controller and session, including
projection and detached-exit behavior.

`SpatialOverlayRendererNodeLayoutTest` covers controller snapshots through radial
planning, node layout, bounded avoidance and frame recording, including localized
titles and previews.

Tracking-line projection and provider/runtime limitations are inventoried in
[inventory verification](inventory.md#inventory-preview-and-tracking-foundation).

## Render entity lookup and locator resolver seams

`RenderEntityLookupCacheTest` covers the render-only lookup algorithm across
cache lifecycle and world changes. `EntityOutlineLocatorResolverTest` covers UUID
and XP locators and resolver mismatch handling. Dragon renderer, canonicalization
beyond the resolver, real frame hooks and HUD callers are separate checks; the
fresh non-render lookup bypass is source-inspected only.

## Frame-aware marker and outline placement

`EntityMarkerPointTest`, `EntityMarkerPositionTrackerTest` and
`CreateEntityOutlineDispatchTest` cover frame-aware marker points, fallback state
and direct outline dispatch through CPU pose-construction and recording-sink
seams. Loaded Sable and Aeronautics frames are separate checks. The
[Aeronautics rotor contract](../../integrations/aeronautics.md#geometry-and-native-shapes)
owns the frame and model formula; the
[Create outline contract](../../integrations/create.md#contraption-and-package-dispatch)
owns the single direct-dispatch requirement.

`BlockOutlineStateTest` and `EntityOutlineStateTest` cover retained and
authoritatively expired winner state through the display deadline. The marker
helper's non-finite live-point rejection is source-inspected and has no dedicated
test.

## Focused native block-outline regression coverage

Native VoxelShape coverage combines production render-state assertions for the
states owned by
[outline rendering](../../architecture/rendering/outline.md#voxelshape-gpu-render-invariant),
a native `BlockState#getShape` to `VoxelShape#forAllEdges` route check, and a
separate late-submission and frame-ownership snapshot. Native-glow eligibility is
covered separately.

## Known automated gaps

- off-screen direction-indicator placement, retraction and clipping in a live
  HUD across real window sizes and GUI scales, including front and behind
  targets, rendered crosshair and edge anchors, and on-screen suppression; the
  geometry suites and recorded batch boundaries are CPU-only, and the assembled
  settings cases do not render the overlay
  ([manual scenario](manual-integration.md#direction-indicator));
- continuous list/item crosshair handoff and crosshair/trail feedback during a
  direct active-list detached exit, aligned with the list presentation contract;
- repeated-ping HUD compositing for one target: winner selection and independent
  visual lifetimes are covered, but no test checks whether several display-active
  same-target records change the displayed HUD alpha; the invariant is owned by
  [client marker state](../../architecture/markers/client-state.md#hud-winner-slot-and-presentation-selection);
- the `ModelBlockRendererMixin` position-seed guard is a bytecode constant-count
  check, not proof that both `RandomSource#setSeed` call sites remain covered at
  runtime;
- render-entity lookup on same-dimension world unload or rejoin, runtime-ID reuse
  in a live session, shared epochs between real HUD and outline callers, and
  integration proof that non-render callers bypass the render-path cache;
- CPU frame cost and allocation for one, ten or fifty entity marks in a dense
  world at high frame rates.

Running-client evidence is needed for framebuffer readback, native font and GPU
output, and visibility through occluders.
