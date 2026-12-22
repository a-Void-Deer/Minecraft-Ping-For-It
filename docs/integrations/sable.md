# Sable external-block integration

## Scope and optional boundary

Sable support is optional. When Sable is installed and provides the expected
API, pings can target blocks inside a Sable sub-level as external block targets.
When Sable is absent, unavailable or drifted, ordinary entity, block and
location pings keep working, and Sable-specific presentation or content reads
are unavailable or use their normal fallback.

Sable is an optional provider for external block targets. Its common contract
contains identifiers and opaque strings only. It does not expose Sable objects
through the common target model.

Missing Sable classes, an unavailable provider, API shape drift or a linkage
failure disables this integration. There is no cross-dimension entity tracking
or Immersive Portals behavior here.

The additive content read source has its own discovery gate. An absent or
drifted content API, including the additive membership discovery that identifies
the sub-level containing a position, disables only the additive content reads
and preview. Established capture, validation, materialization, leases and Basic
observation keep their existing lifecycle.

## Client capture and presentation

Client capture creates an external candidate only after it confirms positive
Sable sub-level containment. Without that confirmation, capture keeps the
existing projected-position or location fallback. Server validation and
materialization are still required before the candidate can become a marker.
This is the ordinary projected capture path. The separate supplemental
transformed-behind discovery is described below.

During server validation, Sable uses its logical pose to derive the external
validation anchor. On the client, presentation binds the current active local
plot, freezes that frame's render pose and applies that scope to live local
block data. Validation pose and render pose are separate roles. Neither changes
the candidate or committed identity defined below.

A candidate from an actual native block hit carries that provider-local hit
face. A synthetic miss, an inside hit or an unobserved containment contact
carries no face. The face is never a world-transformed direction. That
provider-local face is the frozen read scope for the candidate's inventory
source access. [Capture](../architecture/picking/capture.md#ordinary-and-asynchronous-capture)
defines the face contract.

For a client content preview, Sable's client companion resolves the candidate's
live local block. Positive sub-level membership and loaded local state precede
any content read. The resolved physical block then goes through the same client
block-observation gates as an ordinary block. A generic block-entity name
without synchronization evidence is not a local value, so that field falls back
to the authorized server preview.
[Target content preview](../architecture/presentation/presentation_snapshot.md#target-content-preview)
defines that fallback.

External outline presentation binds the marker's current active Sable sub-level
and its actual loaded plot once per frame. It freezes that frame's render pose,
then supplies the resulting membership-proof read view and transform to the
shared
[presentation-subject contract](../architecture/rendering/presentation_subjects.md#required-contract-and-external-conformance).
Every state or resident block-entity read proves that the position still belongs
to that plot and has a loaded local chunk. An unavailable plot yields no
presentation instead of a parent-level read or a forced load.

External targets still use the existing provider-scoped resolutions for vanilla
beds and doors, ordinary and trapped double chests, the scoped Create door and
large-water-wheel resolvers, and the Simulated docking-connector resolver. These
resolutions do not promote a target into arbitrary multiblock topology. The
marker and HUD anchor, canonical marker identity and grouping, and presentation
wire protocol stay unchanged.

## Transformed entity frames and frozen block proof

Sable can supply a detached optional parent frame for the exact retained rotor
identity defined by
[Aeronautics](aeronautics.md#scope-and-optional-boundary). The server-safe
logical lookup and the client render lookup both require positive native
containment of the entity's current base position. Resolution has three states:

| State | Meaning |
| --- | --- |
| `WORLD` | Sable is absent, the entity is outside the exact rotor scope, or native containment confirms no containing sub-level. The frame is identity. |
| `CONTAINED` | The entity is positively contained. The result carries a copied affine parent frame and the sub-level ID. |
| `UNAVAILABLE` | The exact rotor's containment, optional lookup or pose failed or produced unusable data. It is never converted to identity. |

Positive containment only supplies the optional frame. It does not establish
standing or support, server authority, a tracking reference or any lease.

The three consumers use different poses:

- Picking uses a query-local frozen logical pose for the local native ray.
- The client marker path uses the current render pose at the render tick.
- The server uses the copied logical pose to project the rotor's native base
  position for authoritative acceptance.

Repositioning the provider's live pose after a copy does not move the retained
frame.
[Range](../architecture/picking/range.md#server-acceptance) and
[target validation](../architecture/authority/target_validation.md) define range
and rejection behavior.
[Client marker state](../architecture/markers/client-state.md#live-entity-display-position)
defines marker fallback.

A Sable-scoped native clip can return a provider-local `BlockHitResult`. A
successful clip freezes the queried logical pose. It may attach a detached proof
that binds the sub-level ID, immutable local block position, local hit location
and frozen parent frame. The native hit result, face and local position are
preserved. World comparison separately uses the proof frame's projection of the
local hit location. It never uses the native plot coordinate.

If the optional pose scope cannot be used, the native clip runs unscoped. If
freezing a queried pose fails, the previous scope is restored before a retry. A
confirmed ordinary-world block still receives its ordinary world point. It may
occlude a farther entity and may create an ordinary candidate acquisition.

A provider-local block without observed frozen proof, or a block whose
containment lookup fails, has no trusted world point. Its preserved native result
follows
[local-geometry comparison](../architecture/picking/local_geometry.md#distance-and-native-local-shapes)
and
[capture eligibility](../architecture/picking/capture.md#precise-live-candidate-capture).
A capture using a proof validates the current provider identity, local binding
and loaded state. It then uses the frozen proof instead of resolving a newer
pose for the candidate.

The transformed-frame capability is independently optional. Its absence or
failure does not affect the established external-block provider's capture,
validation, materialization, leases, Basic observation, content reads or block
and content link guard. Optional clip-scope failure also stays independent of
stable entity-frame lookup.

## Supplemental transformed-behind discovery

The native selector's Precise live candidate capture includes a separate Sable
provider ray. This is the adopted discovery route for a Sable surface behind a
blocker or after a native miss. It is independent of the ordinary projected
capture above and never changes, replaces or extends that capture. Each live
cast uses the current camera ray, bounded by the hold-frozen client
`pingDistance` under the
[range contract](../architecture/picking/range.md#selector-candidate-supplements),
and the hold's frozen selection policy.

The provider walks its raw loaded-sub-level list directly. It checks each entry
it visits and rechecks the raw list size before reporting completion. It skips
removed sub-levels and plots with empty local bounds. A mismatched or
unresolvable sub-level makes the attempt incomplete.

For each visited sub-level, the provider freezes the logical pose for the
attempt. It inverse-transforms the frozen world endpoints into local space,
intersects the local bounds, and runs the direct local native pick against that
sub-level's own loaded local view under the frozen selection policy. It does not
recursively project a world hit through candidate sub-levels to locate the
source.

A local hit is transformed back to world space. It is counted at its world
distance from the frozen ray origin only when it lies on the frozen world segment
within the integration's small projection epsilon. A transformed hit outside the
segment is not counted. An off-segment deviation beyond that epsilon makes the
attempt incomplete.

A discovered candidate carries positive capture-local provider equivalence and,
when the local native pick actually hit a face, the provider-local native hit
face. It keeps the canonical external identity unmaterialized under the ordinary
[candidate and committed identity](#candidate-and-committed-identity) contract
below. The provider ray never materializes a tracking identity itself. This path
only discovers targets. It reads no inventory and grants no inventory preview or
tracking. The integration's established provider API gate still applies.

## Candidate and committed identity

A client-side external candidate has an empty `stableTargetId`. It is not a
committed `TargetKey` or Marker. The server provider must validate and
materialize it before it becomes a committed target. The candidate carries its
dimension, provider ID, expected block registry ID, opaque provider locator and
block-entity classification metadata.

Materialization generates or reuses a provider tracking UUID and produces a
committed target.
[Target model](../architecture/identity/target_model.md#external-block-identity)
defines the committed stable identity and its common provider-independent domain
constraints. These include the identity quartet, the non-identity status of the
locator, anchor and classification fields, and the field bounds. The
provider-owned candidate fields listed above remain part of this integration.

## Server validation and materialization

Provider validation is the first phase and allocates no tracking reference. It
checks the provider ID, candidate status, current dimension, locator encoding
and expected registry ID. It resolves the declared sub-level in the current
parent level and confirms that the candidate's local position belongs to its
plot. Validation reads block state only from the plot's matching resident chunk
and never forces a load.

An unresolved sub-level or plot, or an unloaded plot chunk, makes the target
temporarily unavailable. A position outside the resolved plot, or a loaded chunk
that does not match the plot chunk, makes the target invalid.

Validation checks for non-air state and a matching block registry ID. It then
uses the logical pose to compute a finite transformed validation anchor. The
normal server range check uses that anchor.

After validation, server marker creation first classifies the normalized target
and checks the requested Ping Type's membership. Only then does the provider
recheck live state against the same plot and resident-chunk rule. On success,
materialization creates or reuses a tracking reference and replaces the target
and anchor with committed values.

The service reclassifies the committed target and repeats the requested Ping
Type membership check. It does **not** range-check the replacement anchor a
second time. If the acquired materialization later fails reclassification, the
post-materialization Ping Type check or marker storage, the service releases
that reference instead of committing the target.

A successfully committed reference is counted. Marker removal, expiry, owner
disconnect, audience-empty cleanup and server shutdown release it. The last
reference retires the tracking point.

## Refresh lifecycle

The server refreshes committed external markers periodically. Before applying
the outcomes below, refresh applies the
[plot and resident-chunk checks](#server-validation-and-materialization) to the
tracked local position.

- Temporary provider unavailability retains the marker.
- An available target with the same stable identity updates its locator and
  anchor when they changed. It keeps the marker ID, owner, Target and Ping Types,
  arrival, expiry and immutable audience.
- Invalid live state or identity drift removes the marker through the ordinary
  server removal path and recomputes the winner.

Refresh keeps the expected registry identity and committed block-entity
classification stable. A changed Java-side flag observed by the provider does
not create a new classification or winner. Refresh and materialization are
provider lifecycle operations. Ordinary entity and block markers do not acquire
this continuous revalidation behavior.

## Server information sampling

Server presentation may observe a committed Sable target through the generic
[external-block Basic sampling contract](../architecture/presentation/presentation_snapshot.md#external-block-basic-sampling).
Observation is read-only. It follows the committed stable tracking ID and
requires an active existing reference. It resolves the tracking point's current
Sable sub-level and local block position. It does not substitute a stale
provider locator or the logical-pose world anchor for the current local
position.

The same active-reference rule governs the provider's committed content read
binding. It resolves the current tracking point's sub-level and local position,
ignores a stale committed locator, and cannot resolve after the reference is
released. A candidate content read resolves the candidate's own encoded locator
with positive membership and allocates no tracking reference. Both bindings keep
the original detached target identity separate from the provider-confirmed
physical position and logical range anchor. Neither force-loads a chunk or
sub-level. The
[generic contract](../architecture/presentation/presentation_snapshot.md#external-block-basic-sampling)
defines these binding rules.

The inventory source uses the same bindings. An `ITEM` preview request reads a
candidate's members only under its provider-confirmed positive scope. A tracking
lease follows the committed tracking point. Every item member position is gated
before reading its state, block entity, capability or content.

A `FLUID` source uses the provider's positive scope endorsement for its internal
storage unit under
[fluid provider trust](../architecture/presentation/inventory.md#fluid-provider-trust-and-validation-exceptions).
It does not independently gate every member. That contract defines the
target-level checks. `UNKNOWN` root membership is never a positive endorsement.

A moved source or changed member topology follows ordinary invalidation and
fresh-baseline recovery, except for the narrow fluid transition below. Internal
member-layout evidence for a `FLUID` unit remains provider-owned. Ordinary-block
recovery tolerance never resurrects an expired or released external lease.
[Inventory](../architecture/presentation/inventory.md) defines inventory
identity, read-scope and recovery rules.

The resolved Sable sub-level must expose the same `ServerLevel` as the marker's
parent server level. Observation applies the
[plot and resident-chunk checks](#server-validation-and-materialization) to the
tracked local position. The local coordinates remain distinct from the
logical-pose world anchor used for authoritative validation. A removed,
unloaded, mismatched, unregistered or released source is unavailable.
Observation never force-loads a chunk or sub-level.

Observation cannot materialize a target, acquire, release, migrate an index,
persist or create provider tracking state. It also cannot create a new target
from a sample. Provider failures stay isolated from unrelated sampling.
[Presentation snapshot: external-block Basic sampling](../architecture/presentation/presentation_snapshot.md#external-block-basic-sampling)
defines the sampling requirements, failure behavior and stale-value retention.

### Fluid sub-level transition

The fluid sub-level transition has a narrow exception. It applies only when the
same live lease still follows the same target, only its Sable sub-level changes
and all other source identity and layout remain continuous. Fluid tracking then
enters `UPDATING` and keeps the quantity already displayed while it recomputes.
This transition alone sends no `INVALID`, does not clear the retained quantity
and does not repeat a content receipt. It preserves the marker and its original
expiry. Item tracking and ordinary multiblock topology invalidation do not
acquire this exception. Simultaneous scope and structural changes still take
ordinary invalidation. Scope smoothing cannot conceal a changed source or layout.

The new scope must be resolved and authorized afresh. It needs new physical
source evidence and an independent zero-based accumulator. Old queued success
data is fenced from the new scope. The retained quantity is presentation history
only. The old cut, preview seed, historical proof and old partial accumulator
cannot establish new-scope completion or an absence-derived zero. A fresh usable
complete observation, with its delivery barrier satisfied, atomically replaces
the displayed quantity. Actual revocation, an unreadable or missing source,
lease release, removal and expiry still follow the ordinary
[inventory failure and lifetime rules](../architecture/presentation/inventory.md#source-identity-invalidation-and-recovery).
The transition authorizes no new target or storage context.

## Names, permissions and diagnostics

Sable names come from authoritative live block state and, when present, the live
`Nameable` block entity. Sable adds no administrator permission.

Reflection and provider failures are reported under
[diagnostics and logging](../architecture/logging.md).

Related contracts: [target identity](../architecture/identity/target_model.md),
[presentation subjects](../architecture/rendering/presentation_subjects.md),
[server validation](../architecture/authority/target_validation.md),
[server authority decision](../decisions/D0004-server-authority.md) and
[Sable coverage and pending scenarios](../testing/verification/integrations.md#sable-integration-coverage).
