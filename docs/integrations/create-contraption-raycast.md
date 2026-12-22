# Create contraption ray targeting

On NeoForge with Minecraft 1.21.1, Create support can refine ping targeting for
four Create contraption entity types. An exact hit on the contraption's local
geometry makes the whole contraption entity a candidate. A marker is created
only if the ping targets that entity and the server accepts the request.
When the exact trace returns no hit or cannot run, the owned candidate is
rejected rather than accepted through its coarse entity AABB. Create remains
optional, so this path is active only when Create is installed.

Shared geometry ownership and the native picking kernel are described by
[entity-local picking](../architecture/picking/local_geometry.md).
[D0006](../decisions/D0006-exact-owned-geometry.md) explains that boundary. The
integration overview is [Create](create.md).

## Scope

On Minecraft 1.21.1, the NeoForge integration refines ping targeting for these Create entity types:

| Entity ID | Create entity |
| --- | --- |
| `create:stationary_contraption` | Controlled contraption |
| `create:contraption` | Oriented/moving contraption, including minecart-mounted structures |
| `create:carriage_contraption` | Carriage contraption |
| `create:gantry_contraption` | Gantry contraption |

This table is the complete set of Create-owned entity IDs. The Aeronautics rotor
is a separate optional exact owner with its own mod gate and frame-aware
transform, described by [Aeronautics](aeronautics.md). It is not a fifth Create
ID.

The adapter is compiled against Create `6.0.10-281`. Create remains optional.
The adapter is independent of Flywheel and of the outline-rendering backend.

## Existing target-selection settings

Contraption picking uses the same frozen ray and immutable
[selection policy](../architecture/picking/selection_policy.md) as world
picking. [Press-time capture](../architecture/picking/capture.md) defines
sampling, including the
[deferred compatibility boundary](../architecture/input/long-press-compatibility.md).
The integration adds no separate block or fluid toggle and no separate capture
range. Native shape selection and competition follow
[local geometry](../architecture/picking/local_geometry.md).

A fluid hit keeps two registry IDs separately: the hosting block's registry ID
and the fluid's registry ID.

Only fluid state represented by captured contraption block states is available.
This includes represented waterlogged states or fluid blocks. Neighbor-sensitive
fluid queries use the captured local view. Native `getHeight` and cached
`getShape` may differ after a canonical fluid state's shape has been computed.
Targeting follows the native shape returned for the request.

## Selection pipeline

The source ID is `pingforit:create_contraption_raycast`. It joins the existing
world clip and broad-phase entity query. The owner snapshot, admission, ordering
and failure rules are defined by
[entity-local picking](../architecture/picking/local_geometry.md).

For an owned Create candidate, the source runs these steps:

1. Transform the captured finite segment into contraption-local coordinates
   with Create's native transform at partial tick `1.0`.
2. Capture local block states, represented fluid states, portal-hidden positions
   and available existing client block entities for this synchronous attempt.
3. Pass those native shapes at their actual local positions to the common
   picking kernel, then return the precise whole-entity hit to common nearest-hit
   competition.

[Capture](../architecture/picking/capture.md#integration-and-authority-boundaries)
defines how the returned hit interacts with Sable and Distant Horizons.

## Local geometry and optional loading

After the Create mod-ID check, the client registers a Create-free ownership shell
that claims the four entity IDs without loading Create classes. The shell loads
the Create-dependent delegate lazily. Its ownership of the known IDs survives
delegate unavailability, so an optional linkage failure cannot release a claimed
candidate to coarse AABB picking. Client-session teardown closes the registration
and resets it for registration on a later session.
[Diagnostics and logging](../architecture/logging.md) defines failure reports,
and [security](../architecture/security.md#diagnostic-detail-and-user-feedback)
defines player-feedback limits.

The integration gives the common scanner a snapshot-local block view and
collision context. Missing or portal-hidden local positions count as air. Fluid
state is derived from the captured block state. Block entities come only from
existing Create client state. The integration does not query the ordinary world
at local coordinates.

Positional collision-context checks use the camera's transformed local feet.
Non-positional context behavior is delegated.
[Local geometry](../architecture/picking/local_geometry.md#distance-and-native-local-shapes)
defines the common native-shape algorithm.
[D0006](../decisions/D0006-exact-owned-geometry.md#alternatives-considered)
records why the integration uses this algorithm instead of Create's interaction
picker or native `VoxelShape.clip`.

## Captured detail and future constituent markers

Create contributes entity-local capture metadata under the common
[identity-retention contract](../architecture/picking/local_geometry.md#frozen-metadata-and-whole-entity-identity).
Its result remains subject to [target locking](../architecture/picking/capture.md).

A future whole-versus-constituent option can derive its target from this frozen
hit. A moving constituent must not be identified by an ordinary world
`BlockTarget`. Such a provider would need the dimension, the exact contraption
owner UUID, the local block position and the expected registry identity. It
would also need authoritative validation and lifecycle handling. Existing
external-block provider facilities are a possible foundation. They are not an
implemented Create constituent provider.

[Range acceptance](../architecture/picking/range.md#server-acceptance) defines
the difference between the exact surface distance and the server-anchor
distance.

## Cost and validation boundaries

Snapshotting and scanning cost approximately linear time in the number of
captured entries plus native shape boxes. They run once per ping capture, not
every rendered frame. This integration has no fixed traversal-cell cap,
persistent shape index or global geometry cache. Very large overlapping
contraptions need performance measurement, and the mod makes no latency
guarantee.

The separate Aeronautics owner shares this native kernel.
[Aeronautics](aeronautics.md#discovery-traversal-and-failure) defines its
traversal and failure handling.

Discovery still depends on Create's entity bounds. Native selection shapes and
Create transforms do not promise pixel-perfect agreement with GPU-rendered
meshes or every render-only minecart correction.

Automated coverage is inventoried in
[verification](../testing/verification/interaction.md#exact-entity-local-picking-and-create-raycast-seams).
