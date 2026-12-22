# Exact entity-local geometry picking

Aim through a gap in a contraption and the ray can still reach a block behind
it. The dashed box in these two cross-sections encloses the same contraption.
The contraption can be the target only if the ray hits one of its surfaces.

![The left ray passes through the gap and hits the block behind the contraption. The right ray hits the lower part of the contraption and targets the whole entity.](../../assets/diagrams/exact-picking.svg)

When a geometry provider handles an entity, a hit on one of its blocks or
fluids identifies the whole entity. The server still validates the ping
before creating a marker.

## Immutable ownership and candidate admission

Each ray takes one immutable snapshot of the registry of geometry owners.
Check owners in numeric priority and source ID order, independently of Target
Type declaration order and rendering source registration order. The first
match claims the candidate. Its admission rule is fixed in that snapshot.

| Admission | Discovery boundary |
| --- | --- |
| `NATIVE_BOUNDS` | The ordinary native entity query finds candidates. A broad bounding-box check can still decide whether to run the exact trace. |
| `LOADED_EXACT` | The owner declares the native entity AABB insufficient for discovery and exact testing. Bypass its relevance checks and consider loaded entities even if the native query missed them. The AABB never supplies the exact hit. |

Ordinary picking starts with candidates in native query order. Only if the
snapshot contains a `LOADED_EXACT` owner does it also walk the client's loaded
entities. Append only entities whose first matching owner uses `LOADED_EXACT`.
Exclude the camera entity, apply spectator and blacklist filters, and trace
each object at most once by identity.

Precise iterates lazily over one unfiltered view of loaded entities until it
reaches the end. It visits every entity and dragon part. The same spectator,
blacklist and camera filters decide which objects to trace, at most once per
object identity. If the first matching owner uses `LOADED_EXACT`, skip native
AABB checks. Unowned candidates still use broad bounds.

| Ownership/result | Candidate handling |
| --- | --- |
| No registered owner | Preserve existing inflated-AABB candidate selection |
| Owned `HIT` | Admit the precise world-space surface hit |
| Owned `MISS` | Reject this candidate |
| Owned `UNAVAILABLE` | Reject this candidate |
| Owned `FAILED` | Reject this candidate |

An owned non-hit never falls back to its coarse AABB.

For an unowned entity, ordinary and Precise picking use the same inflated pick
box. If a nonzero ray starts strictly inside the box, compare the direction
from the ray origin to the box center with the view direction. An angle of 60°
or less qualifies, as does a box center exactly at the origin. The contact is
at the ray origin and competes at zero distance under the usual tie rules. On
or outside a box face, the ordinary box intersection rule applies.

## Traversal completion and incomplete attempts

If an exact trace fails, reject that candidate even if it had a provisional
hit. Other candidates, including entities of the same type, and the world hit
remain eligible. Rejecting one candidate does not decide the whole category.
For category outcomes and leaf availability, see
[Precise live candidate capture](capture.md#precise-live-candidate-capture).

The native cell scan reports incomplete when a padded endpoint is not
representable, a crossing cannot advance, or a required block or fluid read
fails. It never reads an illegal or wrapped cell. A stationary axis and a
representable tiny delta component remain valid, and a zero-length ray may
finish with no hit.

## Distance and native local shapes

Compare exact candidates at their actual world-space surface points. If two
entities tie, keep the first one encountered. A world hit must be strictly
nearer to displace an entity hit. An entity hit exactly at the finite
segment's far endpoint is excluded.

The selection preserves the native hit result separately from its trusted world
comparison point. An ordinary-world hit uses its native location. A
provider-local block uses a proven projection without rewriting its native
position or face. When the block's world point is unknown, retain the native
block result rather than allow an entity to win an unprovable comparison.
See [Sable](../../integrations/sable.md#transformed-entity-frames-and-frozen-block-proof)
for proof of the projection and [capture](capture.md) for the effect on
candidate acquisition and Location fallback.

The common scanner obtains the selected native block and fluid shapes through
`ClipContext.getBlockShape` and `getFluidShape` under the frozen
[selection policy](selection_policy.md). It intersects the finite segment with
exact boxes emitted by native `VoxelShape.forAllBoxes`, considering all candidate
positions, including shapes extending outside their owning cells. These are
native shape decompositions, not unit-cube approximations. The intersection
test handles rays starting inside a box or on its boundary without scaling an
interior probe to the length of the segment.

Native block and fluid shapes compete by surface distance. A block wins an
exact block/fluid tie. Equal-distance local child hits of the same kind use
deterministic local-position ordering by x, then y, then z. The
[Create supplement](../../integrations/create-contraption-raycast.md) owns its
provider-specific transform, captured view, collision context and cache/cost
limitations, and [Aeronautics](../../integrations/aeronautics.md) owns the
separate exact rotor frame and geometry.

Use `forAllBoxes` for picking only. For the `VoxelShape#forAllEdges` outline
route and its render state, see the
[native outline route](../geometry/voxel_shape.md) and its
[GPU contract](../rendering/outline.md).

## Frozen metadata and whole-entity identity

Capture copies the source ID, block or fluid kind, local block position,
expected block and fluid registry identities, and hit points in local and
world coordinates. The frozen metadata retains no live entity, world, block
state, fluid state or shape.

Snapshot construction rejects metadata belonging to a different entity.
Resolution keeps the metadata only when the resolved target has the same entity
identity as the captured target. The Target and packets identify the whole
entity. The server checks identity, liveness and classification and measures
range from the entity's [authoritative anchor](range.md#server-acceptance). It
does not replay the local ray or validate a constituent.

For Create's exact IDs, lazy owner shell and unavailable-delegate handling see
[Create](../../integrations/create.md). The rejected coarse-bound and alternative
kernel approaches are explained in
[D0006](../../decisions/D0006-exact-owned-geometry.md).
