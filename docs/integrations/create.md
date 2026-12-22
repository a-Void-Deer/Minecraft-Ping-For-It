# NeoForge Create integration

Create support is optional and available only on NeoForge. It provides three
separate primary routes:

- exact press-time picking for Create contraption entities
- an entity-outline source for Create contraptions, packages and Super Glue
- Flywheel entity-block geometry for `entity_block` presentation in mode `ALL`

Other routes add block presentation resolvers, a server-side presentation
summary adapter, and Vault and fluid tank inventory providers. Create and
Flywheel are compile-only dependencies and are not shipped or declared as
loader dependencies. Optional classes load lazily behind the relevant mod-ID
checks, and common registries and outcome contracts do not depend on Create or
Flywheel classes.

If Create is absent, all Create integration routes are unavailable, while
ordinary entity, block and location pings continue to work. When Create is
present, each feature still depends on its own required mods, tested-version
checks, API shape and registration checks. Their gates and lifecycles are
independent, so a missing class, API drift or rejected registration can disable
the affected feature without disabling every Create route. When live state is
unavailable for a single attempt, the affected target keeps its documented
fallback or unavailable result, and other markers continue.

## Contraption press-time picking

On a claimed Create contraption entity, press-time picking traces that entity's
local geometry instead of using its coarse entity AABB. The Create raycast
source refines only the four supported contraption entity types and keeps
whole-entity marker identity. It does not depend on Flywheel or either outline
backend. An owned candidate is accepted only after an exact local-shape `HIT`.
An owned non-hit never recovers through the coarse entity AABB.

The [Aeronautics rotor](aeronautics.md) is a separate optional exact owner, not
a fifth Create ID. It shares the Create-free scanning engine for captured views
and native shapes, but it has its own mod gate, frame-aware transform and
lifecycle. The four Create IDs remain the complete set of Create-owned IDs.

[Create contraption ray targeting](create-contraption-raycast.md) defines the
transform, immutable local view, represented fluids, cost and limitations.
[Entity-local picking](../architecture/picking/local_geometry.md) defines the
generic owner-result rules, native kernel and capture metadata.
[D0006](../decisions/D0006-exact-owned-geometry.md) explains why a rejected
coarse-bound fallback is not used. Manual scenarios are listed in
[verification](../testing/verification/manual-integration.md#manual-and-integration-scenarios).

## Create entity-outline source

After checking for the Create mod ID, the client uses reflection to register the
entity-outline source `pingforit:create_entity_outline`. It retains the
registration handle so it can close it deterministically.

### Claim rules

The entity-outline source claims entities under these rules:

- It claims `SuperGlueEntity` regardless of Flywheel visualization.
- It claims `AbstractContraptionEntity` and `PackageEntity` only when
  `VisualizationManager.supportsVisualization` is enabled and execution is
  outside the adapter's nesting-safe mask scope.
- When these conditions are not met, the adapter does not claim the entity.
  The common ping outline remains the only route.

### Contraption and package dispatch

For a claimed contraption or package entity, the render thread makes exactly one
direct `EntityRenderDispatcher.render` call into the shared outline buffer. The
call writes through an outline-only buffer source with a fresh PoseStack. It uses
the interpolated camera-relative position and yaw, the current partial tick,
dispatcher light, the block-atlas texture fallback and a fixed vertex budget that
bounds the dispatch. The call runs inside the nesting-safe mask scope.

The dispatcher and mask scope follow this contract:

- For a claimed exact rotor in a `CONTAINED` render frame, use its interpolated
  native base anchor. Apply `T(P(anchor) - camera) * R(parent)` once to the fresh
  PoseStack, pass zero coordinate arguments to the dispatcher, and let the
  renderer apply its own actual local model transform once.
- When Sable resolution is `WORLD`, or for an unrelated entity, keep the
  camera-relative native coordinates and an identity pose.
- If the required frame is unavailable, skip that entity's dispatcher call and
  report `EMPTY` so normal fallback remains eligible.

[Aeronautics](aeronautics.md#geometry-and-native-shapes) defines the rotor's
exact frame and model formula. This dispatcher does not select the optional
source or guarantee its presence.

The dispatch must not flush the shared buffer, call `endOutlineBatch`, change
entity visibility or glowing state, or invoke separate state-mutating render
helpers. The mask scope may disable Flywheel visualization only during this
dispatcher call. That lets Create's complete fallback renderer contribute
structure, child block entities, actors, bogeys and package models in one
dispatch.

### Super Glue mask

The `SuperGlueEntity` outline is a camera-relative AABB mask with exactly six
quads and 24 vertices. Each quad uses the fixed UVs
`(0,0)-(1,0)-(1,1)-(0,1)`, the Create glue texture and the exact opaque ping
color. This direct mask does not depend on Flywheel visualization support.

The entity-outline source follows the common
[source outcome contract](../architecture/geometry/geometry_sources.md#common-per-attempt-outcome-contract).
Diagnostics follow the shared [logging contract](../architecture/logging.md).
The adapter retains the registration handle and closes it during deterministic
teardown.

## Create/Flywheel entity-block geometry

The Flywheel geometry source handles `entity_block` presentation under mode
`ALL`. It is separate from the entity-outline dispatcher route and does not
combine with it. The client loads it lazily only after both Create and Flywheel
mod-ID checks, then registers it through the common optional entity-block
geometry registry. If Create or Flywheel is absent, this source is not registered
and normal `entity_block` presentation applies. Its source ID is an
implementation identifier, not a public compatibility or stability promise.

The Flywheel **1.0.6** support contract covers both direct instancing and
indirect backends. It is not a compatibility promise for arbitrary Flywheel
versions.

Each attempt resolves the current live state instead of retaining stale visual
handles. Prefer a direct live `AbstractInstancer`. Otherwise, resolve the active
indirect backend with `IndirectInstancer.fromState(state)`. The adapter never
revives, unhides, deletes or otherwise mutates stale, hidden, deleted, foreign
or non-live handles. It skips an invalid handle and keeps valid sibling handles.
If no live instance remains, it reports `EMPTY`, so the normal next-frame retry
and fallback rules apply.

Before committing any mask, the source checks the live visual, instances,
models, full vertex data, materials and indexed triangles. It builds a complete
immutable camera-relative plan. If any part is unusable, it rejects the whole
plan rather than submitting a usable prefix. It submits every material texture
through vanilla's `OutlineBufferSource` and emits each indexed triangle as
`(v0,v1,v2,v2)` with its original UVs. It preserves Create's scrolling-UV
calculation exactly:

```text
diff + fract(speed * renderTicks + offset) * scale
```

The source follows the common
[source outcome contract](../architecture/geometry/geometry_sources.md#common-per-attempt-outcome-contract).
It retains and closes the registration handle. Diagnostics follow the shared
[logging contract](../architecture/logging.md).

## Create presentation summary adapter

Create can add a server-side presentation section for kinetic state and item or
fluid summaries. The integration registers adapter `create:presentation`
(schema 1) in the versioned presentation snapshot. This route is independent of
rendering. On the client, summary adapter registration includes only the
manifest and does not load Create classes. That no-load guarantee applies only
to this registration path. The separate client kinetic preview reader described
below can load Create classes lazily when it reads a preview. The server
registers a lazy sampling source whose observations run on the server thread.
[Presentation snapshot](../architecture/presentation/presentation_snapshot.md)
defines negotiation, demand-driven capture, policy and projection.

The manifest declares the following fields.

| Field | Kind | Default grant | Display |
| --- | --- | --- | --- |
| `create:kinetic.speed` | Record of effective/theoretical signed RPM and a moving flag | Enabled by default | RPM HUD line |
| `create:kinetic.has_network` | Flag | Enabled by default | Property display |
| `create:kinetic.overstressed` | Flag | Enabled by default | Property display |
| `create:kinetic.stress` | Number | Enabled by default | Property display |
| `create:kinetic.capacity` | Number | Enabled by default | Property display |
| `create:kinetic.available_capacity` | Derived number | Enabled by default | Property display |
| `create:inventory.summary` | Item-vault record keyed by registry ID | Disabled by default | Property display |
| `create:fluid.summary` | Fluid-tank record keyed by registry ID | Disabled by default | Property display |

`create:kinetic.capacity` and `create:kinetic.stress` are numbers that hold the
network's total stress capacity and its used stress. The derived number
`create:kinetic.available_capacity` is `create:kinetic.capacity` minus
`create:kinetic.stress` and may be negative. A demand for the derived field reads
the raw capacity/stress pair once. Projection still carries only the demanded,
authorized fields. The derived field adds no new annotation, and no property
create requires a capacity context.

Kinetic quantities use the SU unit. Stress keeps its raw used-stress meaning
even when the field is disabled or omitted. The game's overstress state remains
the separate `create:kinetic.overstressed` flag. A used-stress display may
include a percent only when the same authorized, received projection also
contains a capacity greater than zero. With zero capacity, the percent is
undefined and omitted. There is no utilization field. The percent is never
clamped to 100%.

The kinetic fields are enabled by default. Under the recipient's policy, an
unmatched kinetic field is therefore authorized for capture and projection
unless a block rule matches or whitelist-only mode is on. The outcome label on
the server policy page reflects that default.

Authorization does not display a field by itself. The RPM HUD line appears only
when the default display reference selects it or a create carries a non-null
property Ping annotation naming it. No target type's default reference selects
RPM. The disabled item and fluid summaries stay disabled until explicitly
allowed.

Item and fluid summaries are record values keyed by registry ID. An uploaded
property selection may address one nested registry-ID entry of such a summary.
[Presentation snapshot](../architecture/presentation/presentation_snapshot.md#property-ping)
defines property references, recapture, authority and display. Its
[per-target-type field policy](../architecture/presentation/presentation_snapshot.md#per-target-type-field-policy)
defines selector evaluation and outcome labels.

Sampling runs only for demanded fields and supported whole-block inputs.
Supported inputs are an ordinary whole block and a committed, validated Sable
external-block target whose current provider registry identity still matches the
committed expected identity.

For a committed external target, the read resolves the provider's active
committed source binding and its member scope. The whole-block collector uses
the provider's current tracking-point position. It does not use the detached
placeholder coordinates or the opaque locator as a sampling position, and no
legacy observation fallback serves a committed external read. On this committed
route, these cases are unavailable rather than asserted:

- an unrecognized provider
- a missing or inactive lease
- wrong dimensions
- unloaded chunks
- mismatched state
- a member outside the resolved scope

This route does not add entity, contraption-constituent, partial-geometry or
generic foreign-provider targets. A server interval override can only raise the
adapter's declared minimum sampling cadence.

Vault and tank member verification charges each visited member before its gate
or read and never refunds a failed attempt. A rejected, throwing or
budget-exhausted member keeps the whole visited prefix paid. A rejected structure
therefore cannot appear cheaper than the work it performed.

A separate preview entry accepts an uncommitted Sable external candidate through
a provider-confirmed read source. It resolves the candidate through the same
provider source as the generic external-block preview. It keeps the original
detached candidate identity instead of the physical coordinates and admits only
positions inside the resolved source's member scope. The root and every
controller, item-vault or fluid-tank member must pass that positive membership
check before the read of its state, block entity or capability. A candidate
without a resolved positive binding, or a member outside that binding, is
unavailable rather than read. This preview entry is separate from the committed
collection route and does not widen it. It remains under the same tested-version
and lazy-loading gates.

Kinetic reads use Create's public speed, network and overstress getters. Cached
network stress and capacity, and the available capacity derived from them, also
require a signature-gated accessor. That accessor is minimal: it shadows exactly
the two protected instance `float` fields that hold stress and capacity. The
derived field adds no third shadowed field.

The tested Create version is `6.0.10` (`6.0.10-281` artifact). The summary
adapter is registered only when the runtime Create mod metadata reports a tested
version. An absent or untested version registers no Create adapter and disables
the whole summary route. There is no public bridge for an unknown version.

Within that version gate, the dedicated cached-accessor mixin also requires an
ASM shape check that `KineticBlockEntity` still has the two protected instance
`float` fields that the accessor shadows. A shape mismatch disables only the
cached route for stress, capacity and available capacity. Speed, network and
overstress continue through the public getters, and the adapter remains
optional.

### Client kinetic preview

A separate client preview reader can answer three kinetic fields locally for a
live block whose kinetic block entity has a reliable client receipt:
`create:kinetic.speed`, `create:kinetic.has_network` and
`create:kinetic.overstressed`.

The reader accepts a receipt only for a client-applied update of a non-virtual,
non-moved block entity with the expected field shape. A later failed or empty
update invalidates the earlier receipt. A removed or virtual block entity yields
no local value. A provider-confirmed external candidate may use this reader only
through its provider source and the same receipt gate. Without that evidence,
its kinetic fields fall back field by field.

The same reader answers the cached network totals (`create:kinetic.stress`,
`create:kinetic.capacity` and the derived
`create:kinetic.available_capacity`) for an ordinary live block or a
provider-confirmed external candidate. It requires the reliable receipt, the
client cached-field accessor, and the network-present and finite, non-negative
gates. A missing receipt or network, a removed or virtual block entity, or a raw
value that fails its gate gives no local value for that field instead of
asserting zero. A genuinely received zero remains valid observed data.

Those local totals are last-synchronized values, not guaranteed current world
state. An authoritative property create still recaptures them, as described for
[property Ping](../architecture/presentation/presentation_snapshot.md#property-ping).
A field the reader cannot observe locally falls back field by field to the
authorized server preview. Registry-ID summaries have no local quantity
guarantee and always use that fallback, described under
[target content preview](../architecture/presentation/presentation_snapshot.md#target-content-preview).

The receipt gate is independent of the cached-accessor gate. The reader loads
Create classes lazily, so speed, network and overstress stay receipt-backed
without that accessor. Cached totals need both gates.

Inventory and fluid sampling verify the whole controller structure before asking
for a capability. Item vaults are read from the verified controller's
block item-handler capability. Fluid tanks are read from the verified
controller's block fluid-handler capability. Creative tanks, an active boiler's
input-only water handler, removed parts, mismatched controllers and incomplete
verification are unavailable rather than reported as empty.

The sampling detaches amounts and aggregates them by registry ID only. Fluid
amounts use NeoForge 1.21.1 millibuckets. Summaries carry explicit `partial` and
`scanned` markers. Scan work is bounded independently of output cardinality, and
the summaries never retain block entities, handlers, stacks or components.

When Create is absent, untested, drifted or throwing, this route either
registers no Create adapter or returns an unavailable or stale section. Other
presentation stays available.

## Vault inventory provider

The Vault inventory source is a NeoForge-only inventory provider for preview and
Tracking. It is independent of the registry-ID `create:inventory.summary`
presentation field above and is an ordinary inventory source, not a registry-ID
aggregate. It is available only under the tested Create version gate.

Before reading any member content, the source requires every member position to
be loaded and recognized and requires the original position to be inside the
verified controller structure. An unloaded, removed, mismatched or incomplete
member makes the source unavailable. A provider-confirmed read scope gates the
root, the controller and every member before reading its state, relation or
local handler. The gate is checked again for reads through an already acquired
member or handler, so a revoked member or handler is unavailable rather than
read.

The source identity is a canonical controller alias. The captured layout keeps
each member's position, controller or member role, and its own inventory
segments, so per-member slot boundaries and variants stay distinct. Unlike the
summary, this source reads each verified member's local inventory rather than
the controller's combined item-handler capability.

Validation reuses the immutable layout descriptor and absolute slot prefix
indices while comparing the current structure in place. Every member's loaded
state, scope and controller relation, and every local slot boundary must still
pass its dynamic gates. Redistributing local slot counts invalidates the layout
even if the combined total is unchanged. This stable indexed mapping is not a
content-version guarantee. No Create wrapper version is assumed to certify
unchanged contents.

The ordinary-block source explicitly uses
[in-place revalidation](../architecture/presentation/shared_sources.md#source-access).
Each source validity check keeps the original access check. It checks the loaded
state, registry and object identity of the current root and ordered members,
then checks fresh owner, lock and loot authority. It also checks the current
tested-version route and Vault topology.

A replacement root or member invalidates the old observation even when the
registry and total slot count are unchanged. A local-handler replacement with
the same layout is read fresh. Native ownership classification runs before the
getter, and the existing resident pre-getter and post-getter gates and
held-member gates remain in place. Synchronous detachment still happens before
later metadata callbacks. No successful validity result or content is cached.

Generic capability sources keep full rerouting. Provider-confirmed external
bindings still resolve their current scope for each operation instead of using
this ordinary-source shortcut.

Inventory reflection discovery is lazy, fixed to the adapter's defining class
loader and gated by the tested version. It requires the exact public Vault class
and the declaration owners, public instance no-argument signatures and exact
return types of `getController`, `isController`, `getWidth`, `getHeight`,
`getMainConnectionAxis` and `getInventoryOfBlock`. The check includes the
virtual `isController` dependency of `getController`. An untested version,
foreign class, shape mismatch or linkage failure does not select a permissive
fallback or a thread-context-loader implementation.

The integration resolves the native `ItemStackHandler.stacks` field once. It
requires the exact declaration, a protected instance field with no `final`,
`volatile` or synthetic modifier, the `NonNullList` type and accessibility.
Every consuming boundary still reads the current handler's backing value and
performs its native ownership audit. Caching the field does not cache a handler,
list, item or successful audit. Initial resolution keeps conservative cold
discovery costs, and replacement-local classification remains cold-bounded. The
cached invocation profile applies only to this fixed Vault metadata.

The exact ordinary tested-version Vault local inventory handlers can also
certify their ordered member-local address graph for
[Tracking pooling](../architecture/presentation/inventory.md#certified-tracking-observation-pools).
Certification requires the known native route and declaration owners, current
world and member object identities, and unchanged ordered boundaries. An
arbitrary handler, wrapper, decorator or equal total does not qualify. Hit-root
and face labels do not split an identical proven graph, but each participant
keeps its own current owner-authorized port. Provider-confirmed external Vault
bindings and generic capabilities remain on exact isolation. This opt-in does
not widen their scope or certify other Create versions or containers. The linked
inventory pool contract defines Preview and Tracking eligibility, including
pre-attachment active prefixes.
[Verification inventory](../testing/verification/inventory.md#certified-tracking-pool-and-publication-coverage)
distinguishes historical tuned cohorts from sequential certified native cases.
Neither establishes live throughput.

Only this exact audited, ordinary certified Vault access opts into the
[single-use coordinated read](../architecture/presentation/shared_sources.md#source-access).
A successful slot keeps four full common checks:

1. entry
2. after registry or catalogue context acquisition
3. after selected-local metadata and audit, and the pre-getter all-member held
   gate
4. after synchronous freeze or intern, and the post-getter held gate

Each full check keeps both original-access and current-layout provider matches,
all-member owner checks around provider callbacks, and final checks on current
owner and member identity and on removal. The selected current local still passes
native declaration, mapping and current backing audits before the getter. The
resident detaches immediately, before later metadata callbacks. The provider
returns without callbacks after the final full check.

Coordination omits only the standalone provider pre and post matches and the
extra outer final common check that the final gate already covers. It does not
merge the two matches inside a full check. It does not reduce all-member
authority to a selected-member check. Exceptions receive fresh typed authority,
structure or unavailable reclassification. Failed pages append no partial
results, and capacity keeps its existing validated-prefix semantics. Generic
chests, unknown or decorated providers, external bindings and noncertified reads
keep their existing flow.

Vault access performs its own local resident validation and declines the
optional generic resident-scope factory. This avoids unused scope scratch
without bypassing the common source's eager member and owner prechecks.
[Inventory preview and tracking](../architecture/presentation/inventory.md)
defines native incremental reads, explicit snapshot capture, recovery, budget and
variant semantics.

## Fluid tank inventory provider

The NeoForge fluid inventory route reads a verified Create fluid tank through
the ordinary NeoForge block fluid-handler capability. It is independent of the
disabled-by-default registry-ID `create:fluid.summary` presentation field. The
route runs only after the Create-specific tested-version and metadata gates. It
shares the
[inventory fluid contract](../architecture/presentation/inventory.md#fluid-variants-and-quantities).

The existing NeoForge and tested Create version strategy remains the gate. This
route adds no Fabric or Forge Create integration and no version upgrade. The
ordinary NeoForge capability access for this provider may use the audited
single-use
[coordinated read](../architecture/presentation/shared_sources.md#source-access).
That coordination preserves the provider applicability and target-level
conditions below.

The route applies the
[inventory fluid provider trust](../architecture/presentation/inventory.md#fluid-provider-trust-and-validation-exceptions)
before any capability or content access.
The Create route also accepts only the supported static, nonvirtual tank state.
The original hit must belong to the verified structure. The provider's
controller and member metadata structure remains a source applicability
condition, not recipient authorization.

Only the verified current controller's active-boiler mode selects the tank
capability mode. A former controller's retained boiler state does not. Creative
tanks and active-boiler input handlers are unavailable. A rejected Create route
cannot fall through to a generic handler. Reads and publication recheck the
current controller and the known capability mode. The linked inventory fluid
contract defines the remaining target-level conditions. A structure merge, split
or detachment, or a controller or mode change, retires old observations under
[inventory recovery](../architecture/presentation/inventory.md#source-identity-invalidation-and-recovery).

The route reads only the verified current controller's fluid-handler quantity.
The provider-owned member layout defines the internal structure. It does not supply
additional copies to sum. Every capability lookup uses the frozen real face.
The summary adapter's unsided sampling semantics do not authorize this route.
This provider supplies no fluid observation-pool certificate and no atomic
snapshot promise. The separate `create:fluid.summary` presentation sampling and
metadata-only topology rules remain presentation-adapter requirements. They do
not define this inventory provider's access unit or recipient authorization.

## Create block presentation resolvers

Create block presentation resolvers add whole-structure and proxy presentation
for specific Create blocks. They do not change marker identity or grant
inventory read authority.

### Metadata-only topology access

On NeoForge, supported Vaults and fluid tanks use logical grouping and
whole-structure presentation under the tested Create version gate described
above. Fabric and Forge keep the exact physical key and direct presentation until
an explicitly supported integration exists. This metadata-only route is
independent of the [Vault](#vault-inventory-provider) and
[fluid tank inventory providers](#fluid-tank-inventory-provider). It never
resolves an inventory, handler, capability or contents and does not authorize
reads.

The root and every member must match the exact supported block type,
block-entity type and registry identities at their current level positions. They
must also be nonremoved and nonvirtual and satisfy the structure's required axis
and controller relationships. Fixed metadata methods must keep their tested
declaration owners and signatures. A non-null last-known position must equal the
current position. An absent last-known position is allowed. Only the controller
supplies extents, so a noncontroller member's stale local extent fields do not
invalidate an otherwise verified structure.

Reads use existing chunks only: server `getChunkNow`, client `FULL` with
`create=false`, and already-instantiated entries in the chunk's block-entity map.
Pending NBT is never promoted to a block entity. The complete member set and its
current metadata are validated before a detached topology is published. No
level, chunk, block entity or handler escapes into that result.

A missing, unloaded, replaced, inconsistent or drifted member yields exact
physical grouping or direct presentation. It does not yield an invented box or
a usable prefix. Absent Create, an untested version or optional linkage failure
takes the same normal fallback. Server platform dispatch and client resolver
registration are lazy. Client registration keeps independent state from other
Create routes.

For presentation, each published verified cell contributes one ordered COMPOSITE
subject with a controller-relative identity and the source Target Type. The
original physical hit remains the source. Normal sources and late shape fallback
use one shared per-frame subject snapshot defined by
[presentation subjects](../architecture/rendering/presentation_subjects.md).
Each published cell's baked model covers that cell. The controller BER or one
cell's geometry does not cover sibling cells. Metadata is resolved within the
bounded structure for each frame rather than by caching live block entities.
Client metadata may lag or arrive out of order, so a later frame can recover from
direct fallback without changing the marker's frozen group or lifetime.

### Vault logical target and presentation topology

Ordinary `create:item_vault` structures use
[metadata-only topology access](#metadata-only-topology-access). All members
have matching horizontal axes. The controller width is 1 through 3, and the
longitudinal length is 1 through three times the width. The controller anchors
the positive bounded prism along X or Z. Width spans the other horizontal axis
and Y. The original hit must lie inside the prism.

### Fluid tank logical target and presentation topology

Static ordinary `create:fluid_tank` structures use
[metadata-only topology access](#metadata-only-topology-access). The controller
anchors the positive vertical prism. Width is square across X and Z, height runs
along Y, width is 1 through 3, height is positive, and the whole prism must fit
the current dimension's build height. Every member must have the vertical
connection axis, point to that controller and have the correct controller or
member role. The original hit must belong to the complete verified structure.
`create:creative_fluid_tank` is a different registry identity and does not
participate.

Topology verification covers the entire prism. The detached result retains every
verified cell, including cells not published for presentation. After
verification succeeds, a tank of width 3 and height at least 3 omits its strict
interior cells from presentation: the center X and Z column below the top layer
and above the bottom layer. The center cells on the bottom and top layers remain
published. A tank without such a cell publishes every verified cell.

The omission depends only on structural coordinates, not on whether the
surrounding space is air, and adds no general occlusion. A shell cell against a
wall keeps the existing through-block outline. Normal sources and late
VoxelShape fallback use the same published subject list, so a strict interior
cell invokes neither a normal source nor fallback. The omission changes only the
subject list. It creates no rendered outcome and no coverage relation.

Every published shell cell presents as an `entity_block` subject. Boiler activity
does not gate this geometry.
[Target model](../architecture/identity/target_model.md#frozen-logical-block-groups)
defines logical identity, and the
[fluid tank inventory provider](#fluid-tank-inventory-provider) defines fluid
read eligibility.

### EntityBlock doors

The door specialization applies only to:

- `create:andesite_door`
- `create:copper_door`
- `create:brass_door`
- `create:train_door`
- `create:framed_glass_door`

The source must be a supported `DoorBlock` that also implements `EntityBlock` and
is already classified as `entity_block`. The specialized resolver runs before
the generic vanilla door resolver. It reuses the validated lower and upper
composite and preserves the source `entity_block` type on both subjects.

Create's lower door block-entity renderer draws the complete two-block door. The
upper subject is covered only after the lower subject's exact BER source reports
`RENDERED`. This follows the
[source-conditioned coverage](../architecture/rendering/presentation_subjects.md#source-conditioned-coverage)
contract. Until then, upper-subject sources and fallback remain eligible.

### Large water-wheel master proxy

An invisible structural large-water-wheel block may present through Create's
verified live terminal master. The resolver follows Create's structural-block
relationship and master lookup. It does not scan entities, chunks, block
entities or Flywheel visuals to discover an owner. A valid master is presented
as the real `create:large_water_wheel` `entity_block` subject with a
proxy-to-owner relation. An invalid relationship yields no invented direct
presentation. The captured structural target remains the marker identity. Only
presentation selects the master rendering form.

## Verification boundary

Automated coverage is inventoried in
[Create integration verification](../testing/verification/integrations.md#create-presentation-adapters).
