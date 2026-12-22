# Multipart presentation subjects and ownership

## Canonical identity and presentation are orthogonal

The marker keeps the original physical target and anchor, server-frozen logical
key, Target Type, owner, and lifecycle. A presentation resolver may expand that
target into several subjects or redirect presentation to a verified real
owner/master. It must not rewrite the network target or canonical marker
identity.

A presentation subject is the current-frame work item consumed by geometry
sources. It carries its own position, live state snapshot, expected registry
identity, relationship to the source, and `renderTargetTypeId`. This is distinct
from the canonical target and from whether any source actually renders the
subject. [D0001](../../decisions/D0001-separate-model-from-renderable.md) defines
the model/source versus rendered-outcome distinction.
[D0003](../../decisions/D0003-multipart-presentation-types.md) defines identity
and multipart-type decisions. Server-side logical grouping is a separate
creation decision under the
[target model](../identity/target_model.md#frozen-logical-block-groups) and
[D0016](../../decisions/D0016-logical-container-targets.md).

## Required contract and external conformance

D0003 applies uniformly to every optional or external integration. There is no
conformance exemption from the presentation-subject rules defined here. An
external presentation uses the same per-frame ordered subject and coverage
contract as an ordinary presentation. The provider binds one loaded read scope
and frozen render transform for that frame. Only resolvers that explicitly
support provider-scoped reads participate. Both normal sources and the late
native fallback consume the shared snapshot.

Ordinary-only topology resolvers, including Create Vault and fluid-tank
specialization, are therefore not applied to an external target. Each
integration records the provider-owned plot, pose, and read binding.
[Sable](../../integrations/sable.md#client-capture-and-presentation) defines
that boundary for its external blocks.

## Render-target type rules

Normal composite resolvers preserve the source target type on every subject.
Spanning multiple positions is never a reason to coerce a subject to ordinary
`block`. A proxy resolver may select a different subject-level
`renderTargetTypeId` only when it has verified and selected the real
owner/master's established rendering form. That choice controls presentation
routing only. It does not reclassify the marker.

Every permitted source (BER, loader-aware baked model, optional geometry, and
VoxelShape fallback) must consume the same resolved subject list and the same
subject-level type decision. Resolve subjects once for the presentation, then
carry those decisions through both normal sources and fallback.

## Beds and doors

- A vanilla bed resolves to foot and head composite subjects while preserving
  its source type. Because a vanilla bed is classified as `entity_block`, both
  subjects remain `entity_block` and attempt permitted BER, baked-model, and
  optional geometry before VoxelShape fallback.
- A vanilla door resolves to lower and upper composite subjects while preserving
  its source type. An ordinary vanilla door is therefore still ordinary
  `block`. Multipart structure does not promote or demote it.
- The Create door specialization applies only to the five supported door IDs
  and only when the source is an EntityBlock door already classified as
  `entity_block`. It reuses the validated lower/upper composite and preserves
  that `entity_block` type. The exact integration gate is listed in
  [Create integration](../../integrations/create.md).

If a live pair is damaged or inconsistent, resolution falls back to a direct
source subject rather than inventing a valid composite. A resolver may also
return a handled empty presentation when a verified proxy relationship is no
longer valid. That must not silently become a direct rendering of the wrong
owner.

## Vanilla chests

Only the exact vanilla `minecraft:chest` and `minecraft:trapped_chest` blocks
participate. Metadata must establish reciprocal LEFT/RIGHT halves with the same
facing and exact block registry identity. Each half's connection must point
back to the other. Waterlogged values may differ. This check reads loaded block
states only: it neither reads contents nor consults lock or loot state.
Inventory reads remain subject to independent
[inventory authority](../presentation/inventory.md#preview).

A verified pair presents LEFT then RIGHT from either hit, preserving the source
Target Type and original physical source. When no valid pair can be verified,
resolution uses the direct source subject and physical grouping fallback. Each
chest BER draws its own half. A successful half never grants whole-pair
coverage.

Supported Create Vaults and fluid tanks use the integration-owned
[topology and published-subject presentation contract](../../integrations/create.md#metadata-only-topology-access).

## Source-conditioned coverage

Coverage is declared separately for each presentation and frame. Each declaration
links one owner subject and one required source to one duplicate subject. It is
neither transitive nor inferred from a multipart relation alone.

For a supported Create door, the lower subject's BER may cover the upper subject
only after that exact BER source reports `RENDERED`. Lower baked-model success,
optional-source success, source invocation, ownership, or any other source
result does not cover the upper subject.

Within every uncovered subject, sources remain non-short-circuiting. Successful
coverage or geometry suppresses only the declared duplicate work for the current
frame, under the common
[source outcome contract](../geometry/geometry_sources.md). Any uncovered shape
fallback still uses the live [native edge route](../geometry/voxel_shape.md) and
the GPU invariant in [outline rendering](outline.md).
