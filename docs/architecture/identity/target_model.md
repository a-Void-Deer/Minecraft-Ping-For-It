# Target model and stable identity

A marker points at a concrete target: an entity, a block or a pure location.
Two pings compare as the same target when they share the same frozen identity.
Identity lasts independently of the current geometry or presentation subjects
used to draw the marker.

## Domain terms

- A `Target` is the concrete entity, block or pure location resolved by the
  capture associated with the initial ping-key press. Capture may complete
  asynchronously or start through the narrow deferred-compatible path in
  [long-press compatibility](../input/long-press-compatibility.md).
- A `Target Type` is a code-defined matcher. A `Resolved Target` is the captured
  target plus the winning Target Type.
- A `Ping Type` is a predefined semantic choice for chat, outline color, text
  emphasis, wheel presentation and optional icon.
- A `Marker` is an active ping with a stable ID, owner, target identity,
  selected Ping Type and lifecycle data.

These stable concepts are separate from live renderable geometry and
[presentation subjects](../rendering/presentation_subjects.md). The
[geometry pipeline](../geometry/geometry-pipeline.md) describes their data
flow. [D0003](../../decisions/D0003-multipart-presentation-types.md) explains
the identity and presentation boundary.

## Ordinary identities and lifecycle

Entity identity uses a server-canonical tagged locator plus dimension. The
locator may be a UUID or a runtime ID. A runtime-ID request is valid only for an
Experience Orb. A runtime-ID request for any other entity is rejected. After
resolving the actual entity, the server normalizes its locator to the actual
runtime ID for an Experience Orb and to the actual UUID for every other entity.
Movement or same-dimension teleportation does not change identity. A dimension
change, death, disappearance or absence at authoritative marker creation makes
the target invalid.

The physical block target is dimension, hit block position and block type. A
`BlockState` or property change with the same block type remains valid at marker
creation. Replacement by a different type is invalid. `TargetKey.from` derives
this exact physical identity. It performs no grouping and no world lookup.

For example, moving or teleporting an entity within its dimension keeps the
same entity key. Replacing a chest with a furnace at the same position gives a
different block key.

### Frozen logical block groups

An accepted marker carries its physical `Target.BlockTarget` and anchor
separately from its server-resolved logical `TargetKey`. Supported container
groups use:

| Key | Identity |
| --- | --- |
| `DoubleChestKey` | Dimension, exact `minecraft:chest` or `minecraft:trapped_chest` registry ID, and both horizontally adjacent member positions in strict lexicographic X/Y/Z order. |
| `VaultKey` | Dimension, exact `create:item_vault` registry ID, and verified controller position. Extent and member list are not key fields. |
| `CreateTankKey` | Dimension, exact `create:fluid_tank` registry ID, and verified controller position. Shape, width, height and member list are not key fields. |

A detached grouped carrier requires an ordinary block target with matching
dimension and registry identity. A chest target must be one of the pair's two
positions. Vault and tank carriers contain no member bounds, so only
authoritative creation establishes their live membership. Other key variants
must equal the physical derivation. Carrier compatibility never certifies
current topology.

[Create adjudication](../authority/target_validation.md#create-adjudication-order)
owns the grouping resolution point.
[Container presentation](../rendering/presentation_subjects.md#vanilla-chests)
owns vanilla chest relationship evidence, and
[Create](../../integrations/create.md#metadata-only-topology-access) owns the
supported Vault and tank topology and loader gates. Other ordinary blocks keep
their exact physical key. Beds and doors expand presentation only and keep the
single-hit logical key. External targets keep their provider-stable identity
and bypass ordinary-world group lookup. This is not arbitrary multiblock
discovery.

Grouping does not replace the original hit with a controller or sibling target,
move its anchor, change its captured face or merge marker records, including
records from one owner. The group key is fixed at creation. Later splits, joins,
controller changes or unavailable metadata do not rekey an existing marker or
resize its lifetime. New markers resolve the structure present at their own
creation. Current client presentation may follow a structure verified in the
current world without changing that frozen key or granting inventory authority.
[D0016](../../decisions/D0016-logical-container-targets.md) records the
rationale.

### Committed marker lifecycle

After the server commits an ordinary entity or block marker, it does not
continuously revalidate that marker. The marker remains until normal removal or
expiry. World and HUD visuals are skipped when the target is in another
dimension. That visual filter does not remove the marker and does not by itself
filter receipt chat.
[Names and chat](../rendering/names_chat.md#new-marker-feedback-and-dimension-behavior)
owns the sound and chat trigger and the dimension distinction. An unavailable
entity may use its last known anchor or its authoritative anchor. Replacing an
ordinary committed block does not itself remove the marker. The renderer uses
the current block render state only for the same block registry identity
([Marker data versus current presentation](#marker-data-versus-current-presentation)).
Explicitly supported external-target markers keep their periodic invalidation
exception. Pure locations keep the existing location-ping rules.

[Target validation](../authority/target_validation.md) owns pre-commit
validation. [Ping feedback](../../UI/ping-feedback.md) owns the local
invalid-target message.

## Marker data versus current presentation

Canonical marker identity, lifecycle and HUD data are separate from the
current-frame presentation. The committed marker keeps its ID, owner, concrete
physical target, frozen logical key, Target and Ping Types and lifecycle state,
together with the authoritative name data used by HUD and chat, until the normal
marker lifecycle removes or expires it. Presentation resolution may still
produce no current subject. That absence does not mean the marker or its HUD
data has been removed. [Marker lifecycle](../authority/marker_lifecycle.md) owns
the server record lifetime. [Client marker state](../markers/client-state.md)
owns the client record and display state.

For a committed ordinary block, a `BlockState` or property change with the same
registry ID keeps the target valid and resolves presentation from the current
live state. The normal sources and VoxelShape fallback then consume that current
subject. If a different registry ID replaces the block, that replacement alone
does not remove the committed marker data or lifetime. Presentation resolution
returns no replacement subject, so neither the ordinary native block outline nor
the VoxelShape fallback draws the replacement block. “No marker” and “no current
outline or presentation” are therefore distinct outcomes.

## Entity-local capture metadata

Entity-local geometry detail is capture metadata only. Keep it in the frozen
context only when it belongs to the matching resolved entity identity. It does
not rewrite the whole-entity Target, marker identity or packet shape. See
[local geometry](../picking/local_geometry.md).

## External-block identity

The common external-block model, used by
[Sable](../../integrations/sable.md), distinguishes a create candidate from a
committed target:

- An uncommitted candidate has an empty stable target ID. It cannot become a
  committed Marker or TargetKey until the provider materializes it.
- Committed identity is dimension, provider ID, non-empty stable target ID and
  expected block registry ID. The opaque provider locator, current anchor and
  block-entity classification are not identity. Refreshing them must not create
  a new winner.
- The common model contains no optional-mod objects. `providerId`, a non-empty
  `stableTargetId`, and `expectedBlockRegistryId` are each bounded to 256
  characters. The opaque `providerLocator` is bounded to 32767 characters.
  `dimensionId` is required to be non-blank but is not covered by the
  256-character external-identifier limit. Provider-specific parsing is
  isolated in the provider.

These are domain constraints.
[Network protocol](../network/protocol.md#encoded-identity-constraints) owns
encoded identity constraints at the packet boundary, including the dimension
wire limit and its difference from the non-blank domain constraint.

This external-target exception is not a Create constituent-block implementation
and does not add cross-dimension tracking.

## Marker state and network continuity

Marker data must carry a stable Marker ID, owner, concrete target identity and
kind, separate frozen logical key, dimension, Target Type ID, Ping Type ID,
authoritative name data and creation, arrival and lifetime state. Marker IDs
support deterministic larger-ID comparison. Entity-local hit detail does not
change the packet shape.
[Network protocol](../network/protocol.md#encoded-identity-constraints) owns
encoded identity constraints, including Target Type ID survival across codec
round trips.

[Marker lifecycle](../authority/marker_lifecycle.md) and the
[Sable integration](../../integrations/sable.md#refresh-lifecycle) own external
locator and anchor refresh continuity, including the preserved marker fields.

Packet roles are specified in [network protocol](../network/protocol.md). The
server's selection of visible same-target state is specified in
[ping winner](../authority/ping_winner.md).
