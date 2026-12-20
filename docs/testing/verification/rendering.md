# Rendering verification

[Verification index](README.md) · [Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

This page inventories name, geometry, presentation-subject, overlay and
renderer-seam coverage. The suites below collect CPU geometry,
recording-painter/queue or fake GL-state evidence. Offscreen frames rasterize
the production painter and renderer for stable, transition, guide, ancestor and
inventory-list checks.

## Name and geometry outcomes

`WheelSectorTest`, `EntityBlockGeometryRunnerTest`,
`EntityBlockGeometrySourceRegistryTest` and `VoxelShapeRenderUtilTest` cover
wheel sector colors, entity-block source modes and per-attempt
`RENDERED`/`EMPTY`/`FAILED` outcomes, and behavioral native-edge rendering.
`TargetNameComposerTest` and `TargetNamePlainTextTest` cover name composition and
the UTF-8 byte bound.

`ClientTargetNameDecoderTest` and `TargetNameDiagnosticsTest` cover client
target-name decoding and the injected entity-name lookup, including fallback and
disclosure behavior. The decoder test captures `DEBUG` output for a malformed
name and checks for one bounded line with the marker ID and source frame.

`OutlineDiagnosticsTest` and `BlockPresentationResolverTest` cover outline
source, registry and resolver diagnostics.
`BlockOutlineDiagnosticsTest` checks decisions across native-glow attempts,
multipart coverage, discarded successes and the late edge pass. It distinguishes
an empty shape, a failed read, a partial write and a failed submission, and
checks that diagnostic limits do not limit rendering. `EntityOutlineDiagnosticsTest`,
`EntityOutlineClientPathDiagnosticsTest` and `EntityOutlineRenderPathDiagnosticsTest`
exercise ordinary route selection and optional-source results through headless
entity fixtures. The client path distinguishes a failed lookup from an ordinary
miss and checks that each target reports its next successful render once.
These observations do not measure visible pixels.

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
results for cardinal directions at the fit threshold. Separate cases check
sufficient `SCREEN_EDGE` baseline spacing and its minimum expansion when a
subpixel arrow rim would otherwise cover a small item. Non-finite icon scales
are rejected.

`DirectionIndicatorLayoutTest` checks the furthest fitting position for each
bearing against the four-sided GUI clip. Cases include disjoint inside and
outside fit ranges, rotated arrow corners, each icon footprint, and groups
that fit exactly at the float coordinates submitted by `PoseStack`. It also
uses supplied framebuffer scales to check the outlined-form physical-pixel floor
and poses item, diamond and replacement-texture extents against the clip.
Item cases distinguish the scaled backplate from the bare native icon when
choosing the companion's side, spacing and fit.
Other cases exercise clips too small for the group or arrow, an empty clip, and
resizing back to a viewport where the requested radius fits. The
[direction-indicator safe area](../../config/client.md#direction-indicator-safe-area)
owns the behavior.

## Marker sizes and label layout

`CrosshairIndicatorBatchTest` records text transforms, portrait and background
quads, and native item scales. It checks that changing the icon alone moves
labels without resizing them, that portraits follow the correct row in compact
and full views, and that item and fluid tracking rows follow the last allocated
property or the name if there are no properties. Mixed scale extremes exercise
spacing around bare and backed items, replacement textures and the diamond
rim. In both pointer modes, near and far markers distinguish the companion's distance
scaling from the arrow's fixed scale at a given icon setting. These CPU checks
use a recording font, not rasterized text.

The same fixture records both drawing passes. Contrasting primary, source
and annotation colors distinguish which one reaches each row. Cases include
grey inventory states with coloring on and off, neutral and explicit defaults
in the same position, and a hidden selection that prevents name coloring.
Equal text on distinct property paths and repeated plain provider text both
keep separate rows. A late default in a full list, consecutive tracking sources
and a failed measurement that retains its slot exercise the shared line limit.

For dropped items, unequal text widths and fractional scales check that the
name and count share one centered background and align at the bottom. The
fixture swaps the taller part and checks spacing to properties and tracking.
If count measurement fails, it checks for a stray name or background. Zero,
single and full row limits exercise independent source colors, fallback after
removal and the space available for other properties.

`LabelTextStyleTest` records the visual characters and styles passed to the
font. It checks whole-name preservation, forced color with other styles intact,
localized and legacy formatting, and reuse of the same name with different
marker colors. Direct and batched draws alternate the selected item field to
check that name colors, bold and italic styles stay out of the count.

`MarkerOverlayStatePresentationLookupTest` checks the marker view lookup used
to position inventory tracking rows. Position and item-icon availability come
from the same prepared view. A different target, a dimension mismatch or a
replaced payload cannot reuse that information; an observed label snapshot and
an already prepared sample remain detached from later replacements.

`InventoryTrackingPreparationDiagnosticsTest` exercises hidden tracking,
removal between preparation and draw, and reuse after the limit increases.
Opposite chest halves share a position while equal labels keep distinct
quantities and colors. Cases include a failed source and its recovery,
revoking one creation snapshot, retaining a stale marker after tracking ends,
batch removal, cancellation during distance sampling and session replacement.
`InventoryTrackingRendererTest` checks the candidate bound and that preparing
ordered, detached rows leaves the tracking entries intact.
`InventoryTrackingRendererDiagnosticsTest` records the colors and row order
when inventory renders without an ordinary view.

`MarkerHudPreparationTest` and `EntityMarkerPointTest` exercise failed view
preparation, a failed frame refresh, retained entity positions, item and color
fallbacks and recovery. The HUD fixture distinguishes a failed primary from
a failed sibling, checks source order and dimension changes, and removes
markers in both the first and last update callbacks. It verifies that other
targets survive and already prepared rows from a cancelled source disappear.
It also resolves an XP orb by runtime ID and distinguishes an absent orb, a
removed orb and a live replacement.
`CrosshairIndicatorBatchTest` distinguishes native drawing, host GUI flush and
shared mesh submission failures. It checks that each propagates the original
exception with one report. In both pointer modes, a failed host flush carries
no marker identity.

Live font rendering and multiplayer display still need the
[marker text scenarios](manual-integration.md#marker-names-and-extra-information).

## Marker HUD batching and submission

`CrosshairIndicatorBatchTest` records scissor calls, GUI flushes and submitted
CPU meshes from the production overlay. It compares one and several separated
ordinary diamonds and `SCREEN_EDGE` pointers: more markers add geometry without
adding submissions or GUI flushes. Overlapping replacement icons check tint
order, including repeated colors and a pointer sharing its ordinary icon's
depth. A native item between two diamonds checks that the earlier mesh is
submitted before the item and the later one after it. Empty or fully filtered
frames leave the caller's buffers alone.

The `CROSSHAIR` cases check the two boundary flushes, scissor lifetime, tint
grouping, per-target Z slots and exclusion of ordinary, unprojected and
wrong-dimension markers from the clip. Item cases check plate alignment,
disabled depth writes during plate submission, writable depth for the model,
and restoration after failures. Earlier clipped quads can stay buffered across
a disjoint plate but must precede an overlapping one. A large batch checks
that bare items leave the queue intact and that a visible plate drains it
under the same clip when the overlap tracker is full. The
[marker HUD batching contract](../../architecture/rendering/hud_batching.md)
owns ordering and flush boundaries.

The native-helper origin and cleanup cases cancel the native item depth offset
for flat and GUI-3D reference origins, restore the caller pose after a native
item failure, and restore the parent clip and depth-test state after item or
submission failures. A failed ordinary submission or native item draw must not
replay pending geometry.

The ring and full-ARGB cases check the default diamond's body and complemented
rim, a translucent rim that never paints under its body, arrow body grouping by
full tint, and the direct path's matching rim around the body.

`MarkerHudBatchTest` uses a recording font to check that separated label rows
can share submissions, while a glyph extending under a later translucent
background keeps its place in the draw order. It also checks font pages,
portrait layers, transformed vertices, pending host work and disposal of
unsubmitted geometry. A large run of off-screen glyphs checks that private
buffer reuse retains every quad with a single host flush. Interleaved native
items, text and a portrait check submission order with and without backplates.

`RenderColorPolicyTest` covers RGB-only inversion with alpha retention and
checks that translucent backplates darken the marker tint without swapping
color channels.
`DirectionArrowTextureDilateTest` covers non-square alpha dilation, low and
partial alpha, and horizontal reach that must not wrap into the next row.
`DirectionArrowTextureQuadTest` checks that arrow corners and depth match an
ordinary textured quad, including at a 185° rotation. It checks that tiny arrows
encode the opposite corner's coordinates in `UV0` without losing precision and
that ordinary and zero-size arrows retain their original texture coordinates.

The geometry, layout, painter-seam, dilation, arrow-quad and native-helper
fixtures are CPU checks; they submit no GPU work, render no in-game HUD frame
and dispatch no window interaction. They consume supplied viewport and
framebuffer scales but do not create or resize a game window, and they do not
measure framebuffer pixels, GL submissions, translucent blending or frame time.

`DirectionArrowTextureReloadFailureTest` checks that a missing shader fails
the reload and that the HUD skips drawing the arrow without consuming the
caller's mesh. It runs without a GL context.

For a GPU check of the pointer renderer, draw a quad across a nested scissor
in a hidden OpenGL window. Check that the last pixel inside is colored and the
first pixel outside retains its background color. Check the parent scissor,
depth-test enable and depth function after normal exit and after an injected
submission failure. This probe does not exercise the in-game HUD or measure
frame time.

For a GPU depth check of native item drawing, use a hidden OpenGL window with
Minecraft's `GuiGraphics` and `ItemRenderer`. Draw a far marker carrying a
vanilla paper item so its icon overlaps a near diamond marker. Check the near
diamond marker through both the ordinary and `CROSSHAIR` paths: it should fill
the overlap, while the far paper remains visible outside it. Compare a vanilla
3D stone item with a native reference: every foreground pixel should match in
color and depth. As a negative control, an extra -150 Z translation should
change the depth of every foreground pixel. The probe does not exercise the
in-game HUD, loader hooks or world projection.

For a framebuffer and draw-count comparison, see
[marker HUD submission and overlap](manual-integration.md#marker-hud-submission-and-overlap).
For item backplates, native models and small arrows, see the
[marker outline GPU scenario](manual-integration.md#marker-outline-gpu-scenario).

Actual marker HUD display, retraction, marker body and outline appearance,
item backplates and clipping across window sizes and GUI Scales still
require the
[direction-indicator scenario](manual-integration.md#direction-indicator).

## Selection toggle notice

`SelectionToggleNoticeRendererDiagnosticsTest` distinguishes a skipped
preparation from failures in blend setup, text drawing and cleanup. It injects
a `ServiceConfigurationError` during drawing and checks color restoration and
pose cleanup. A second failure during cleanup must preserve the original
exception and produce no second report.

## Container presentation subjects

`VanillaChestPresentationTest` exercises the production loaded-state chest
resolver and its ordered snapshot path.

The
[presentation contract](../../architecture/rendering/presentation_subjects.md#vanilla-chests)
owns source ordering and coverage.

`BlockPresentationContextTest` covers loaded-state source gates for known
containers and tanks.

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
world.

`EntityBlockGeometryTransformTest` checks large-coordinate placement and the
origin guard through the production pose path. `BlockPresentationResolverTest`
checks both public `resolve` entry points, including the ordinary-versus-external
view split.

## Base-fluid icon presentation

`SpatialFluidIconRendererTest` records production draw dispatch through a
recording sink. It checks the native and legacy sprite decisions, text-only
fallback, repeated observations beyond the history bound and recovery.
`SpatialFluidIconQuadTest` injects failures in the host flush, private draw and
state restoration, including a failed cleanup after a failed draw. Resource
replacement and graphics state are simulated.
`FluidSpritesTest` covers native, linkage and service configuration failures
without a negative cache.

### Low-opacity quad regressions

`SpatialFluidIconQuadTest` checks the stock entity-translucent-emissive shader
assets and `GameRenderer` binding, then records production mesh, uniform and
submission state through a CPU oracle and fake GL-state seams. Its boosted-fade
case keeps the native texture alpha bound while only the composed fade changes.

## Selector overlay layout and frame rendering

`SpatialWheelFailureTest` injects failures before painting, during node and
inventory-row drawing and at batch boundaries. It checks that item copy and
model lookup failures can be isolated, drawing errors keep the original
exception, and an interrupted frame cannot acknowledge a choice. The clipped
text cases compare the known unmanaged HUD entry with managed and unknown
calls, checking that cleanup never submits a partial glyph or retries a failed
clip close.

`SpatialOverlayRendererTimingTest`, `SpatialOverlayTransitionsTest`,
`WheelOverlayRendererLayoutTest`, `SpatialOverlayRendererStyleTest`,
`SpatialOverlayRendererSectorTest` and `WheelOpacityTest` cover CPU overlay
timing, layout, alpha-only opacity gain, final-byte saturation,
above-full-coverage input and chrome independence. Render inputs accept zero
alpha for an internal underlay or text composition; the persisted wheel and
target preference floors, and the trail's own zero/Off value, are configuration
coverage under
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
below-stroke hint leaving the complete Back title at rest, the full-stroke
selection presentation admitting dwell only from the crossing with growth
confined to the two line ends and no follower or restart, reduced-motion
withdrawal and a fresh re-cross, the active radial Back's sector emphasis, an
inactive ancestor Back contributing no frame or sector coverage, disabled/reserved
independence, and the ordinary-entry follower, connector, scale and crosshair
handoff.
`SpatialOverlayTransitionsBackgroundTest` and `RadialGradientTest` cover
background interpolation and radial fill, including per-vertex saturation after
a boosted falloff.

`SpatialOverlayRendererBranchCueTest` drives the production native painter and
inspects CPU-recorded GUI vertices. The four quadrant and four exact-axis cases
expect the rear frame to sit away from its owning menu origin and check the
exposed segments on all four edges against the painted title position;
they compare the submitted translucent front-frame colour with the undecorated
control, confirm that exposed rear geometry stays within the rear frame's
bounds and never intrudes into the front frame, and composite those submissions
with a CPU oracle. The dwell case checks the two-ended progress line's growth
along the easing curve, the return from the drawn length and a rearmed dwell that
does not reuse the old deadline; a cue band clipped entirely outside the viewport
carries no length into the visible exit or the next dwell, a partially visible
front still acknowledges its choice, and a detached following title reorients its
rear after crossing the menu axis. Identical content with zero, one and six
branch cues is checked for flush and non-empty submission counts unchanged from
the zero-cue baseline in managed and unmanaged modes, while the recorded cue
geometry grows. The centred breadcrumb checks both axis ties together. A
full-stroke radial Back and the list's exterior Back both use that same title
line: their lower-edge progress grows with the ordinary easing and full-width
basis, paints no rear frame or perimeter ink, tracks the list's snapshot dwell,
and returns to rest after release without seeding a retreat from offscreen ink.

`SpatialOverlayRendererBranchCueTest` compares recorded GUI vertices with and
without ice. It checks the measured Back frame, declining ice coverage, stable
text markers, progress line, batch counts and controller state. Thaw cases
check that shards disperse once from the previous visible title across a
projection change, without taking over the new focus. Reduced motion,
offscreen-only paint, another visit's thaw, reset and cancellation suppress
the burst. The recording does not sample rasterized glyphs or GPU pixels.

`SpatialOverlayRendererHighContrastTest` records native GUI submissions for child
and ancestor composition: it checks the light-core/dark-rim guides against the
ordinary single-color guide centerline, a single submission at circle/divider
junctions, guide-tone independence from wheel, target and trail opacity,
unchanged non-guide submissions and batch boundaries, menu links and the
follower connector keeping their own fade and the same color in both modes,
inactive-ancestor divider omission with the ancestor retaining its deadzone
circle and omitting its entry-stroke circle, active and freshly re-entered
full-stroke Back title growth without restarting the departed timer, and cache
reuse.

`SpatialInventoryLayoutTest`, `SpatialInventoryRowDisplayTest`,
`SpatialInventoryTextTest` and `SpatialInventoryQuantityPriorityTest` cover CPU
inventory layout, row display and text submission with supplied font metrics.
`SpatialItemIconRendererTest` covers the item and glint path: opacity changes
only the composed fade, the row tint and RGB stay unchanged, and a boost cannot
brighten the base texture or glint beyond full strength. Its failure cases
check the order of submission, disposal and state restoration. They cover both
a distinct cleanup failure and reuse of the original exception instance.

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
drives item and fluid rows with and without reduced motion. It checks that
below-stroke list Back focus paints no progress and admits no dwell, that full
stroke starts visible list progress before Forward entry, and that the resource
Back likewise starts its own progress only after full stroke. In the resource
submenu it checks the list Back's exit and loss of progress, the resource menu's
own Back, the retained row and panel furniture. On return it checks that the
list Back reappears with the same window and selection.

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

### Offscreen frame checks

These checks rasterize production frames with the Minecraft 1.21.1 font and GUI
shader in a hidden GLFW framebuffer and observe rendered pixels or native draw
submission.

- **Branch titles:** Hold the labels and layout fixed and vary the number of
  expandable entries (zero, one or four). At 35% target opacity, compare the
  exposed rear edges and translucent front with an undecorated control. Include
  exact-axis titles and an off-centre submenu to check outward placement against
  the owning wheel. Sample both line ends during dwell and withdrawal. Compare
  non-empty `RenderType.draw` and `glDrawElements` counts in each host mode.
- **Focus:** Drive the controller with synthetic movement and time. Inspect the
  sector hint below the stroke, the follower, connector and crosshair at the
  stroke, and the return to rest. Check Back's crosshair and its two-ended
  lower-edge progress line in both distance ranges, with no rear frame.
- **Guide geometry:** Vary the deadzone/stroke radii (20/64, 40/64 and 40/40
  GUI pixels). Check each ring against its radius and check that equal radii
  produce a single ring. In nested menus, check for the entry ring on the
  active layer and only the deadzone ring on each ancestor.
- **Guide contrast:** Compare a missing preference key, explicit Off and On.
  Inspect root and nested guides against dark-cave, snow and stone backgrounds.
  Check that contrast changes are confined to the visible centre guides, that
  links and the follower connector retain their own colours, and that guide
  junctions do not brighten twice during opening or closing. Exercise 20% and
  150% wheel opacity, 150% target opacity and 400% font settings.
- **Navigation:** Descend two radial levels and return one level. Check when the
  parent's Back and dividers disappear and return, and that its breadcrumb,
  deadzone ring and links stay visible. For item and fluid entries, check the
  handoff between the list's exterior Back and the resource menu's Back without
  losing the list panel or selected row.

## Render entity lookup and locator resolver seams

`ClientLevelEntityAccessorContractTest` checks the mapped client getter, the
invoker and client-only registration in the three effective Mixin configurations.
`EntityOutlineRenderPathDiagnosticsTest` counts vanilla glow and team-color
calls and checks for zero UUID reads with an empty outline selection.

`EntityOutlineClientPathDiagnosticsTest` counts UUID queries, ID lookups and
traversals against a native entity index. It covers shared hits and misses,
late arrivals, failed reads, world replacement, unload and the independent
paths for XP and fresh queries. `RenderEntityLookupCacheTest` checks when
removal, UUID changes and ID reuse invalidate a result. On the compatibility
path it counts traversals with a throwing UUID getter and checks that an
interrupted traversal preserves warm hits, discards the partial index and
permits a retry on the next render pass.

`EntityOutlineLocatorResolverTest` checks that an ordinary validated entity
needs no second UUID read. It also covers XP locators, dragon-part resolution
and mismatched identities from custom lookups.

For live loader and tracking-range checks, see
[entity tracking on a multiplayer client](manual-integration.md#entity-tracking-on-a-multiplayer-client).

## Frame-aware marker and outline placement

`EntityMarkerPointTest`, `EntityMarkerPositionTrackerTest` and
`CreateEntityOutlineDispatchTest` cover frame-aware marker points, fallback state
and direct outline dispatch through CPU pose-construction and recording-sink
seams. The
[Aeronautics rotor contract](../../integrations/aeronautics.md#geometry-and-native-shapes)
owns the frame and model formula; the
[Create outline contract](../../integrations/create.md#contraption-and-package-dispatch)
owns the single direct-dispatch requirement.

`BlockOutlineStateTest` and `EntityOutlineStateTest` cover retained and
authoritatively expired winner state through the display deadline.

## Focused native block-outline regression coverage

Native VoxelShape coverage combines production render-state assertions for the
states owned by
[outline rendering](../../architecture/rendering/outline.md#voxelshape-gpu-render-invariant),
a native `BlockState#getShape` to `VoxelShape#forAllEdges` route check, and a
separate late-submission and frame-ownership snapshot.
