# Rendering verification

[Verification index and evidence rules](README.md) ·
[Pending manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)

This page inventories name, geometry, presentation-subject, overlay and
renderer-seam coverage and its known automated gaps. The suites below collect CPU
geometry, recording-painter/queue or fake GL-state evidence. Offscreen GPU
readbacks cover stable native-selector frames and a root-wheel comparison
during opening, steady display and closing.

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

`DirectionIndicatorGeometryTest` feeds the production placement seam from a real
perspective projection, including behind-camera points with negative depth, and
checks the resulting edge and safe-zone bearings across asymmetric and symmetric
insets. The
[direction-indicator safe area](../../config/client.md#direction-indicator-safe-area)
owns the behavior.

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
submission state through a CPU oracle and fake GL-state seams. Its boosted-fade
case keeps the native texture alpha bound while only the composed fade changes.

## Selector overlay layout and frame rendering

`SpatialOverlayRendererTimingTest`, `SpatialOverlayTransitionsTest`,
`WheelOverlayRendererLayoutTest`, `SpatialOverlayRendererStyleTest`,
`SpatialOverlayRendererSectorTest`, `SpatialSquareProgressTest` and
`WheelOpacityTest` cover CPU overlay timing, layout, Back-progress models,
alpha-only opacity gain, final-byte saturation, above-full-coverage input and
chrome independence. Render inputs still accept zero alpha for an internal
underlay or text composition; the persisted wheel and target preference floors,
and the trail's own zero/Off value, are configuration coverage under
[configuration verification](configuration-ui.md#inventory-and-spatial-selector-configuration).

`SpatialOverlayRendererGuideTest`, `SpatialOverlayRendererGuideBatchTest`,
`SpatialOverlayRendererSolidBatchTest` and `WheelQuadBatchTest` cover radial
guides, deadzones and frame composition through recording paint and batch/queue
seams. They inspect CPU-recorded vertices and queue state.
`SpatialOverlayRendererGuideTest` also covers non-default deadzone and
entry-stroke radii, the coincident case that draws one circle, and the nested
case where each inactive ancestor retains its deadzone circle and omits its
entry-stroke circle while the active menu marks that ring. The solid-batch cases
also cover boosted underlay, target and trail contributions through the actual
entry fade and composed-background saturation.

`SpatialOverlayRendererGuideTest#childTitlesSectorsAndDividersShareTheScaledThenStrokeFlooredOrbit`
drives the production controller and recorded frame path across viewport sizes
and submenu multipliers to check that a non-root menu's title, sector and
dividers share the same radial orbit, as specified by the
[wheel's radial option-distance contract](../../architecture/picking/wheel.md#native-selector-presentation).
`SpatialOverlayRendererGuideTest#shortRootDistanceRisesWithTheHeldStrokeWithoutBlockingReleaseInsideThePaintedSector`
also covers release in the painted sector outside the deadzone when the root
menu's sector underlay and divider are visible.

`SpatialOverlayRendererFocusScaleTest` covers the scale emphasis once the stroke
distance is reached, including the active radial Back's sibling scale, together
with the established disabled and reserved resting scales.
`SpatialOverlayRendererBackgroundTest` adds recording-paint coverage for the
below-stroke hint, the full selection presentation, the active radial Back's
sector emphasis and independent hover progress, an inactive ancestor Back
contributing no frame or sector coverage, disabled/reserved independence, and the
ordinary-entry follower, connector, scale and crosshair handoff.
`SpatialOverlayTransitionsBackgroundTest` and `RadialGradientTest` cover
background interpolation and radial fill, including per-vertex saturation after
a boosted falloff.

At shared revision `55483bbe`, stable native-selector frames were read back
from the production `SpatialController` snapshot and
`Session.drawFrame` path, driven by synthetic displacement and clock, with the
Minecraft 1.21.1 font and GUI shader in a hidden GLFW offscreen framebuffer. The
recorded frames show the below-stroke sector-underlay hint with resting frames;
the crosshair remained visible. They also cover the ordinary-entry follower,
border, scale, connector and crosshair handoff at the stroke, the same-focus
retreat, and both radial-Back ranges' sector-underlay hint, retained crosshair
and hover edge. This readback predates the high-contrast option.

Stable root-wheel frames from the renderer in `a2b65698` were read back from a
GLFW framebuffer in ordinary and high-contrast modes. With deadzone/stroke
radii of 20/64, 40/64 and 40/40 GUI pixels, each circle followed its setting
and equal radii produced one circle. Changing only the stroke from 40 to 64
changed pixels only along the added ring.

The guide-color change from `a2b65698` to `c4f2d7c7` was compared through each
revision's production renderer, the Minecraft 1.21.1 GUI shader and font, and a
hidden GLFW framebuffer. Both revisions rendered the same ordinary and
high-contrast root wheel and nested frames over simulated vanilla dark-cave,
snow and stone textures, with one nested sample about 80 ms into appearance.
Across the 18 before/after pairs, the ordinary-mode sector dividers, deadzone
circle and entry-stroke circle changed color, as did the menu links and the
follower connector in both modes. Differences were confined to those strokes;
uncovered high-contrast white cores and dark rims matched between revisions.
Some sampled connector pixels over stone still matched despite the new color.

An offscreen GPU A/B comparison of `e1e94ff3` against `9163b174` rendered
ordinary and high-contrast nested selectors over simulated dark-cave, snow and
stone backgrounds. Across two-level nested steady frames and one intermediate
frame during appearance, pixel differences were confined to the two inactive
ancestors' former entry-stroke rings. Both ancestors retained their deadzone
circles, the active submenu retained both its deadzone and entry-stroke circles,
and the active root menu's control frames were byte-identical.

`SpatialOverlayRendererHighContrastTest` records native GUI submissions for child
and ancestor composition: it checks the light-core/dark-rim guides against the
ordinary single-color guide centerline, a single submission at circle/divider
junctions, guide-tone independence from wheel, target and trail opacity,
unchanged non-guide submissions and batch boundaries, menu links and the
follower connector keeping their own fade and the same color in both modes,
inactive-ancestor divider omission with the ancestor retaining its deadzone
circle and omitting its entry-stroke circle, and cache reuse. It is CPU
recording, not GPU rasterization or perceived contrast.

A root-wheel GPU comparison of `528ad6d1` against `b595361d` exercised 20% and
150% wheel opacity, with target opacity at 150% and both font preferences at
400%. Over bright, dark and vanilla block-texture backgrounds, the missing-key
and explicit-Off cases each matched the baseline pixel-for-pixel across 84 RGBA
frames during opening, steady display and closing. With the mode On, pixels
changed only along the dividers and deadzone ring. Their junctions showed no
double brightening during the fade. In the ordinary test scene, native indexed
draw counts stayed at six in managed mode and eight in unmanaged mode. Child
menus, other GUI scales and player input were outside this offscreen comparison.

`SpatialInventoryLayoutTest`, `SpatialInventoryRowDisplayTest`,
`SpatialInventoryTextTest` and `SpatialInventoryQuantityPriorityTest` cover CPU
inventory layout, row display and text submission with supplied font metrics.
`SpatialItemIconRendererTest` covers the item and glint path: opacity changes
only the composed fade, the row tint and RGB stay unchanged, and a boost cannot
brighten the base texture or glint beyond full strength.

`SpatialInventoryBackTest`, `SpatialInventoryClearanceTest` and
`SpatialInventoryNavigationIntegrationTest` cover Back navigation, clearance
geometry and native-normalized list input.
`SpatialOverlayRendererAncestorBreadcrumbTest` checks that hiding the ancestor's
Back, sectors and dividers preserves the logical menu stack, breadcrumb and
deadzone circle. It also checks the active child's Back and dividers and the
parent's restored controls after return, with and without reduced motion.
`SpatialOverlayRendererGuideTest` covers an externally opened child with no
entry id: the radial parent retains its deadzone circle and omits its
entry-stroke circle, while the empty list surface draws no circle.
`SpatialOverlayRendererBackgroundTest` covers the resting exterior Back on a
standalone list projection without a radial snapshot.
`SpatialInventoryNavigationIntegrationTest#inventoryForwardPlacementKeepsTheStrokeFlooredItemClearOnBothResizeDirections`
records the headless session frame path to check the item submenu's clearance
under the [inventory list's clearance contract](../../architecture/picking/wheel.md#inventory-list)
at both orientations, with long Back labels, a selected Back frame and both
resize directions under the held selector preferences. It also covers the
inactive Details radial Back remaining absent under an open inventory list or
item submenu, and the active list's separate Back title while the list is the
active surface. `SpatialInventoryNavigationIntegrationTest#itemOrFluidMenuHidesListBackWithoutLosingTheRetainedWindow`
drives item and fluid rows with and without reduced motion. In the resource
submenu it checks the list Back's exit and loss of progress, the resource menu's
own Back, the retained row and panel furniture. On return it checks that the
list Back reappears with the same window and selection. Additional selection
and item-return coverage is inventoried in
[interaction verification](interaction.md#inventory-list-gestures-and-navigation).

A steady-frame GPU comparison of `fbc782f4` against `3e821cb2` followed a
radial branch two levels down and one level back in both guide modes. The
inactive parent's Back and dividers disappeared; its breadcrumb, deadzone ring
and links remained visible. Returning restored that layer's Back and dividers.
On the item and fluid paths, the list's exterior Back frame and semicircle
contributed no pixels while the resource menu was active and reappeared on
return. The active resource Back, list panel and retained row remained visible.
These offscreen frames did not exercise physical input or intermediate fades.

`SpatialOverlayRendererFollowerTest`, `SpatialVisualTrailTest` and
`SpatialOverlayRendererTrailTest` cover crosshair and connector visibility,
shared trail history and paint/commit order. The
[wheel owner](../../architecture/picking/wheel.md#inventory-list) owns the
list/radial presentation handoff.

`SpatialOverlayRendererBorderTest`, `SpatialInventoryBorderTest` and
`SpatialSelectorSessionTest` cover border and selection-color projection.

`SpatialLabelAvoidanceTest` and `SpatialOverlayReadabilityTest` cover label
placement, collision resolution and readability with explicit font metrics; a
real-controller case confirms that the below-stroke sector-only preview keeps
crowded-title avoidance, final coordinates and actual paint order unchanged from
the resting frame.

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

Beyond the stable-frame readback and root-wheel transition comparison, live
checks remain for OS and in-game input, per-loader delivery, native font and
GPU output in a game window, including intermediate frames, and visibility
through occluders. Other GUI scales also remain unverified.
