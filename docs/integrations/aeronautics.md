# Aeronautics rotor targeting

## Scope and optional boundary

On Minecraft 1.21.1, the NeoForge client can refine ping targeting for an
assembled Aeronautics rotor. The normal and gyro assembled forms share the same
exact entity registry identity, `aeronautics:propeller_bearing_contraption`. This
integration claims no other entity type. It is separate from the four Create
contraption IDs and does not require Flywheel or an outline backend.

When Aeronautics is absent, the integration is not registered and ordinary
picking applies. When it is present, an exact hit on the rotor's local geometry
makes the whole rotor entity a candidate. A marker is created only if the
ping targets that entity and the server accepts the request. A miss, failure
or unavailable result on the claimed entity is rejected and never falls back to
the coarse entity AABB.

The source identifier is `pingforit:aeronautics_propeller_raycast`. After the
client checks for the `aeronautics` mod ID during initialization and join, it
resolves the owner. The Create-dependent delegate and native-shape view load
lazily on the first exact rotor trace, so registration itself resolves no
optional type. When Aeronautics is absent, no owner class loads. Registration is
idempotent across initialization and join. Leaving closes it, and a later join
can register it again.

If the delegate is missing, has drifted or fails, the owner keeps its exact
claim for the rotor. A delegate load or linkage failure makes the rotor `UNAVAILABLE`.
A null result or a runtime callback failure makes it `FAILED`. Candidate handling
follows the shared
[owned-result contract](../architecture/picking/local_geometry.md#immutable-ownership-and-candidate-admission).

## Geometry and native shapes

The rotor's anchor is its current raw native base position, not an interpolated
or rendered float. The query uses the optional frozen logical parent frame
supplied by [Sable](sable.md#transformed-entity-frames-and-frozen-block-proof).
It samples the active local model transform from the rotor's own virtual
transforms at partial tick `1.0`, which includes the active normal or gyro pivot.

The placed model is `T(P(nativeAnchor)) * R(parent) * L(localModel)`. Here `P`
is the full parent placement and `R` is the parent rotation. Parent translation,
rotation and scale move the anchor. Only the parent rotation orients the local
rotor model, so the local model is not multiplied by parent scale.

The rotor uses the captured local view and collision context from
[Create contraption ray targeting](create-contraption-raycast.md#local-geometry-and-optional-loading).
It uses the native-shape kernel from
[entity-local picking](../architecture/picking/local_geometry.md#distance-and-native-local-shapes).

## Discovery, traversal and failure

The rotor's native entity AABB does not decide exactness or discovery. A
parented rotor can stay at remote native plot coordinates, or its native bound
can be unrelated to its placed geometry. The source therefore registers with
`LOADED_EXACT` admission.
[Entity-local picking](../architecture/picking/local_geometry.md#immutable-ownership-and-candidate-admission)
defines its discovery and ordering rules.

The Aeronautics adapter traces the captured geometry in the rotor's resolved
local frame.
[Entity-local picking](../architecture/picking/local_geometry.md#traversal-completion-and-incomplete-attempts)
defines the shared traversal completion rules.

## Consumers

An accepted rotor ping identifies the whole entity, even when the ray hits
just one blade. [Capture range](../architecture/picking/range.md#server-acceptance)
defines the anchor the server uses to check distance.
[Target validation](../architecture/authority/target_validation.md#creation-time-validation-and-outcomes)
defines how a frame failure is adjudicated.

[Client marker state](../architecture/markers/client-state.md#live-entity-display-position)
defines the client marker display and fallback. When the optional Create
entity-outline dispatcher handles the rotor, it applies the parent placement once
around the renderer's own local model. See
[Create](create.md#contraption-and-package-dispatch) for that placement and its
failure outcome.

See [Aeronautics rotor coverage](../testing/verification/integrations.md#aeronautics-rotor-coverage)
for the automated checks and their limits.
