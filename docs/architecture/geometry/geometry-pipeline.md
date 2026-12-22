# Geometry and presentation pipeline

This page explains the client presentation pipeline and links to the contracts
that define each stage's exact rules. The canonical target identity stays fixed
through every presentation stage. The pipeline may choose different positions
or a verified owner/master for drawing, but those choices never rewrite marker
ownership, network identity, or lifecycle.

## Pipeline overview

For a block outline, the client starts with the winning marker's target and
works out which parts to draw. Each part is a **presentation subject**.
The client considers the subjects in order. A geometry source for an earlier
subject may also cover a later one.

```mermaid
flowchart TD
    accTitle: Route for one presentation subject
    accDescr: Skip a covered subject. Otherwise try every permitted normal source. If none is permitted or none commits geometry, try the native shape edges.

    covered{"Already covered?"} -->|"Yes"| skip["Skip this duplicate"]
    covered -->|"No"| allowed{"Normal sources allowed?"}
    allowed -->|"No"| edges["Use native edges"]
    allowed -->|"Yes"| attempt["Try all allowed sources"]
    attempt --> committed{"Geometry committed?"}
    committed -->|"Yes"| normal["Use normal geometry"]
    committed -->|"No"| edges
```

A subject counts as covered only if the specific source named in the
coverage rule reports `RENDERED` for its owner. One `EMPTY` or `FAILED`
attempt cannot decide the outcome while other sources remain.
`VOXEL_SHAPE_ONLY` skips normal sources entirely. The client submits all
normal outlines before drawing the remaining native edges.

## Following one marker

A player pings the foot of a vanilla bed. That block remains the marker's
target. The two halves do not form a
[logical group](../identity/target_model.md#frozen-logical-block-groups).

If several players ping that foot, the server chooses a winner for each
recipient. The client selects the
[HUD primary marker](../markers/client-state.md#hud-winner-slot-and-presentation-selection)
and the [outline target](../markers/client-state.md#outline-target-and-retained-last-winner)
separately. The [chat receipt](../rendering/names_chat.md) uses the marker
data and does not depend on either choice.

While the bed is intact, the client can
[outline both halves](../rendering/presentation_subjects.md#beds-and-doors).
If the pair is invalid but the foot still matches the original block type,
the client considers only the foot. If a different block type replaces the
foot, the marker can remain on the HUD without outlining the replacement.

For each uncovered half, the client uses the native shape if the selected
mode requires it or if no permitted source commits geometry for that half.

## Stage responsibilities and owners

| Stage | Responsibility summary | Primary owners |
| --- | --- | --- |
| Marker selection | Select visible marker state without resolving geometry | [Client marker state](../markers/client-state.md), [Ping winner](../authority/ping_winner.md), [target model](../identity/target_model.md) |
| Presentation resolution | Choose subject positions, states, registry identity, relations, and render-target types | [Presentation subjects](../rendering/presentation_subjects.md), [D0003](../../decisions/D0003-multipart-presentation-types.md) |
| Route and source selection | Decide which sources are permitted without claiming successful rendering | [Geometry sources](geometry_sources.md), [outline rendering](../rendering/outline.md) |
| Source execution | Attempt geometry without short-circuiting and classify committed output | [Geometry sources](geometry_sources.md), [D0001](../../decisions/D0001-separate-model-from-renderable.md) |
| Coverage and fallback | Apply exact source-conditioned coverage and select the native shape when required | [Presentation subjects](../rendering/presentation_subjects.md), [geometry sources](geometry_sources.md) |
| Rendering submission | Submit normal geometry, then the required late native-edge pass | [Outline rendering](../rendering/outline.md), [native VoxelShape geometry](voxel_shape.md) |

## Identity and presentation boundaries

Each stage answers a different question:

- The canonical Target and Marker answer what was pinged, by whom, and for how
  long.
- A presentation answers which live subjects should represent that target on
  this client frame.
- A subject-level `renderTargetTypeId` answers which established rendering form
  the subject should use.
- A source outcome answers whether the source actually committed geometry this
  frame.

These values must not be substituted for one another:

- Multipart expansion does not create additional markers.
- A proxy-to-owner subject does not replace the network target.
- A subject with render shape `MODEL` is not automatically rendered.
- A source that claims or runs is not automatically `RENDERED`.
- A fallback shape does not reclassify an `entity_block` as `block`.

See [presentation subjects](../rendering/presentation_subjects.md) and
[D0003](../../decisions/D0003-multipart-presentation-types.md).

## Model, subject, and source boundaries

Minecraft `RenderShape.MODEL` is an eligibility signal on the live state. A
Minecraft `BakedModel` is one geometry source accessed through a loader-aware
world route. A Flywheel model holds backend-specific mesh and material data. It
is not a Minecraft `BakedModel`. Sources such as BER, direct entity dispatch,
and VoxelShape edges can produce geometry without being baked models. A subject
is renderable in the current frame only when an allowed source emits and commits
geometry and reports `RENDERED`. See [geometry sources](geometry_sources.md) and
[D0001](../../decisions/D0001-separate-model-from-renderable.md).

## Render entity lookup and GPU ownership

The render-pass UUID lookup is a shared lookup accelerator for HUD marker
updates and optional entity outlines. Its behavior and invariants are defined by
the [render entity UUID lookup contract](../rendering/outline.md#render-entity-uuid-lookup).
After a lookup result, position evaluation and actual source submission are
still per-frame work. Geometry documentation defines how source geometry is
acquired and classified. Rendering documentation defines GPU primitive mode,
shader, depth state, write mask, line width, and submission order. A valid
VoxelShape presentation requires both
[native VoxelShape geometry](voxel_shape.md) and
[outline GPU rendering](../rendering/outline.md).

## Optional integrations

Optional integrations may register resolvers or sources, but they remain
subject to these common contracts. [Create integration](../../integrations/create.md)
documents only Create-specific gates, extraction, and dispatch behavior.
