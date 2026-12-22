# Shared source capture and sync

A **source** is the object or storage a provider identifies for a target, such
as an entity, a block, a chest's inventory, or a Create machine. An
**observation** is a bounded attempt to read the requested data from that source.

- [Source access](#source-access) resolves the target and limits reads to
  authorized demand. The [sharing rules](#observation-eligibility-and-sharing)
  determine which consumers can reuse an observation.
- [Cost accounting](#cost-accounting) requires the server to reserve enough
  budget for each step before reading data or allocating memory. The server
  charges measured use in each resource's own units.
- [Capture results](#capture-results) report what the server observed and
  distinguish availability, completeness, and consistency.
- [Sync publication](#sync-publication) applies the domain's rules separately
  for each consumer. The server sends each recipient only the data that
  recipient is authorized to receive.

Provider kinds and result encodings are fixed code registrations, not a user
plugin registry, dynamic type system, or second numeric catalogue. Each domain
supplies its own source, units, and sync policy. See
[budget-delay monitoring](#budget-delay-monitoring) for overload reporting and
[shared-source tests](../../testing/verification/shared-sources.md) for verification.

Related pages: see [inventory](inventory.md) for resource identity, preview and
tracking behavior, zero and identity-fallback rules, and recovery deadlines,
and [presentation snapshot](presentation_snapshot.md) for negotiation, field
policy, adapters, and the session value store.
[Network protocol](../network/protocol.md) defines route IDs, message families,
and wire encoding, and the configuration owners define keys, bounds, and
defaults. This page defines no wire key, numeric catalogue, or Java type list.
The signatures below show operation shapes only. Exact API names and types stay
implementation choices.

## Source access

A source exposes operations shaped like these:

```text
resolve(target, serverReadScope, guard) -> SourceDescriptor | Deferred | Unavailable | Unsupported
begin(descriptor, serverDerivedDemand, guard) -> ServerLocalHandle
step(handle, grant) -> CaptureResult
cancel(handle) / release(handle)
```

A descriptor carries the code-registered kind and schema, the provider's actual
source identity, the compatible visibility/facing/context, and the capability
declaration. `Deferred` is distinct from `Unavailable` and from `Unsupported`:
the guard rejects admission before any world read. A budget defer produced by
`begin` or `step` is a scheduling outcome, not an invalid source.

The source key is the provider's actual source identity plus compatible view
context. It never contains a Ping ID, and the generic layer adds no
source-instance generation counter. `sourceVersion` remains independent
observation evidence rather than identity. An external identity is established
by dimension, provider ID, stable target ID, and expected block registry ID. A
provider locator is an opaque, refreshable resolution payload, not identity,
and must not be assumed permanently stable. A detached target's external
coordinates are normalized and cannot serve as physical identity.
Provider-confirmed stable target or source keys are used instead.

A provider-confirmed physical read binding is a domain-owned resolution result,
not generic identity. It pairs the original detached target with the provider's
current physical source key. The generic layer never substitutes detached
placeholder coordinates, a raw provider locator, or a capture observation for
that binding. A candidate binding and a committed binding are distinct
resolutions of the same generic role. The domain decides when a committed
source follows a current tracking point instead of a stale locator, and when a
moved source or changed topology invalidates an old observation.

The domain provider defines the source's access unit: which physical or logical
storage one bounded observation addresses, and which internal member, layout, or
handler relationships it owns. The generic layer does not decompose that unit
into per-member authorization checks, and it does not widen the unit.
Inventory's fluid unit and trust boundary are owned by
[inventory](inventory.md#fluid-provider-trust-and-validation-exceptions).
Existing item rules remain with their owners and are not relaxed, including
certified double-chest and
[Vault](../../integrations/create.md#vault-inventory-provider) all-member
validation.

Demand is the server-derived union of already-authorized demand only. Providers
never observe baselines, HUD state, or inventory fallback policy. Compatible
views may share one physical observation under the eligibility rules below.

Generic source keys and read scopes keep exact context compatibility. No global
owner/face relaxation is defined here. Inventory's separate
[certified Tracking pool](inventory.md#certified-tracking-observation-pools)
may establish equivalent physical addressing across independently authorized
exact bindings. That domain-local certificate does not rewrite generic identity,
read scope, or the original target binding.

Capabilities are independent. The mode (one-shot or resumable) is separate from
the independent capabilities of a stable cursor, a stable version, and an
atomic snapshot. A one-shot read is not automatically atomic. Atomic snapshot
evidence requires a complete detached capture made in one contiguous
server-thread operation, with the semantic dependencies needed for later
interpretation frozen as well. Detached payload bytes alone do not certify
arbitrary later counter or decoder behavior. A tick number, a single generic
live step, or a stable cursor does not establish atomicity. A real source
version is independent evidence: it is never fabricated when absent, and it
does not by itself make a capture atomic.

A world object or provider handle lives only on the server thread, inside the
server-local handle, and only for as long as the handle is needed. Cursor state
is bounded. Each step revalidates source validity and reacquires a handle when
necessary. Source access must not force-load chunks, trigger loot-table
generation, or modify the world. When a consumer leaves, only its own demand is
removed. The handle is released when the source becomes invalid or the last
consumer leaves.

An explicit provider capability may revalidate an already admitted route and
frozen layout in place instead of constructing a replacement view. It must check
the current route, original alias, ordered membership, and local boundaries,
without discovering a new mapping or reading contents. The source still performs
its own current identity and authority checks and retains the original access's
validity check. A stable cursor, equal total slot count, or generic decorator
does not grant this capability. Other providers retain full re-resolution.
Layout reuse freezes addressing, not permission, availability, or content.

An explicitly audited provider may coordinate a synchronous resident read with
the common source through a single-use operation only under its domain's
explicit opt-in. It binds the operation's source/input proof, guarded wrapper,
provider, slot, thread, caller allowance, catalogue, and invocation. This is not
a transferable validity grant. Coordination preserves the current read and
authority boundaries under the domain's audited validation ordering. The result
remains provisional through synchronous detachment and freeze until final
validation succeeds. Missing, duplicate, reordered, reentrant, reused, or
post-close handoffs fail closed, and operation-owned references are cleared on
every exit. Merely implementing a capability or claiming a route does not
authorize fewer checks. Supported opt-in eligibility and validation ordering are
owned by [inventory provider safety](inventory.md#provider-layer-and-safety) and
[Create Vault](../../integrations/create.md#vault-inventory-provider). Admitted
operation costs follow
[inventory accounting](inventory.md#budgets-queues-and-memory).

A conservative bridge for adapters that expose no resumable or version
capability may perform only one-shot bounded calls. It must not invent
continuations, stable versions, or cross-Ping identity. In that bridge a `null`
result retains the previous demanded value as stale, and a defer is not an
invalid result. The bridge reuses the existing minimum interval, work, and
capture bounds. A migrated source wrapper maps the actual observed domain units
and the existing work or capture counters without double-charging the same
counter or dropping an independent guard. A legacy one-shot capture-budget scan
cannot be converted into domain units without an explicit bridge cost mapping.
Legacy paths without such a mapping stay on their current route. A migrated
observation uses its exclusive provider path, while unmigrated paths are
unchanged. No cross-path deduplication is claimed.

### Weak historical identity evidence

Fluid historical source proofs may retain bounded, non-owning identity evidence
after live access closes. External `Access` remains operation-local and closes
on every exit. The exception retains only a fixed code-owned schema and an
ordered vector of `WeakReference` identities. It exposes no public referent
dereference and cannot read old content or keep a native object graph alive. The
proof retains no `Context`, `Access`, world, or callback/closure, and no strong
external member block-entity reference. Common external member identity follows
the same weak boundary as native provider identity.

Identity comparison uses `Reference.refersTo`, not native `equals`, `hashCode`,
or a global identity registry. Capture occurs only during initial proof
construction, after admission of owned work, allocation/workspace, and retained
ownership under [cost accounting](#cost-accounting). Comparison uses the current
operation's identities in O(K) for K evidence entries, without constructing
another weak vector or invoking native content getters. It remains admitted
under the actual caller grant, with current owner/scope authority and every
original pre/post validation intact.

| Comparison result | Evidence meaning |
| --- | --- |
| `SAME` | The schema, vector length/order and all live identities match. |
| `CHANGED` | An exposed identity, schema, vector length or order is positively different. |
| `UNVERIFIABLE` | Cleared weak evidence prevents establishing continuity. Clearing alone proves no remapping. |

These results concern historical evidence, not permission or content freshness.
Their inventory lifecycle effects are owned by
[publication authority](inventory.md#publication-authority-and-progress).

## Observation eligibility and sharing

Matching physical source identity and compatible read context are necessary, but
not sufficient, for journal reuse. On the generic path, a new consumer records
its attachment tick as its observation floor and the next round sequence as its
first eligible round. It cannot consume a round started before attachment, even
in the same tick, or inherit an earlier consumer's completed totals. A compatible
round created after attachment may be shared. The observation sequence is local
freshness bookkeeping, not source identity or a protocol baseline.

An already attached lagging consumer may replay its eligible round's paid prefix
without another physical read. Existing tracking peers can retain a successor
handoff so a faster peer's replacement does not strand a slower one. This is
bounded continuity for those peers, not a result cache for arbitrary new
consumers. Restart releases the consumer's old scanning association and sets a
fresh observation floor on this path.

Inventory's
[certified active-observation admission](inventory.md#certified-tracking-observation-pools)
is a narrow domain exception: independently validated consumers can replay a
compatible in-progress prefix that predates attachment. Its association,
restart/recovery, policy-sealing, and completed-round exclusions are owned
there. They do not relax generic source keys, scopes, unsupported-provider
freshness, or capture consistency. The
[selected-preview bootstrap](inventory.md#selected-preview-bootstrap) remains
provisional display rather than captured scan input.

Each consumer still owns its aggregation, demand, completion, and publication.
Closing or invalidating one releases its references. It does not cancel another
valid consumer or reset that consumer's baseline. The domain owns physical read
scope, quota subjects, and scheduling. See
[inventory source identity](inventory.md#source-identity-invalidation-and-recovery)
and [budgets](inventory.md#budgets-queues-and-memory).

## Capture results

A capture result carries an optional payload, coverage facts, availability,
consistency, an optional source version, and an optional next cursor. The
payload has three bounded forms:

- a whole-unit replacement snapshot of existing presentation values, whose
  entries may be fractional, textual, or boolean scalars
- a keyed fragment whose domain key/value entries are normalized, bounded, and
  immutable
- a keyed opaque fragment whose bounded opaque domain keys map to deeply
  immutable opaque bytes under a code-registered codec identity. The opaque
  bytes are never a live or producer-owned buffer.

An untagged opaque value keeps the ordinary engineering value bound. A value
tagged through the closed, code-owned allowance set may use that allowance's
larger bounded detached size instead. Each closed codec token also fixes its
own bounded fragment page. An ordinary or untagged page, and an unknown codec
id, keep the generic opaque page bound.

A page whose values carry another or mixed tagged codec domain is rejected
rather than using any page allowance. Only a fragment whose codec id names a
registered allowance and whose every value carries that same token may use the
larger page. The registered ITEM and FLUID inventory observation codecs own a
larger closed page bound only for such a fully tagged same-domain page. The
ordinary or untagged page keeps the ordinary closed opaque page bound. The codec
descriptor owns the exact bounds, and the generic page is not widened. The
allowance does not widen the generic page, the record-value entry bound, another
codec's page, or any tagged value-byte bound.

The detached inventory observation form is one such allowance. Its encoding,
display width, and byte bound are owned by [inventory](inventory.md) and the
[network protocol](../network/protocol.md), not by this contract. A fragment
rejects a tagged value whose codec identity does not equal the fragment's codec
identity even when the carried bytes are small or empty. No caller supplies an
arbitrary identity, size, or descriptor. The generic layer never decodes an
opaque fragment: the identified codec owns the domain normalization, validation,
and its own stricter encoding bounds. The opaque form lets a domain carry
lossless values, such as an exact integer count or a display string beyond the
presentation text bound, without widening the existing presentation-value or
section bounds. The larger tagged allowance is still one finite, bounded,
detached value carried in one finite page.

No payload form carries live components, item stacks, or raw NBT, and none
enlarges the existing global record-value bounds. A `SnapshotRecord` may carry
scalar or record replacement for related units, but this introduces no general
cross-source transaction framework.

```text
CaptureResult {
  payload?: SnapshotRecord | KeyedFragment | OpaqueKeyedFragment
  coverage: { demandStamp, scanWatermark, progress }
  availability: readable | unavailable | invalid
  consistency: verified_snapshot | eventual | unknown
  sourceVersion?: opaque
  nextCursor?
}
```

When availability is unavailable or invalid the payload may be absent. That
absence must never be interpreted as an empty snapshot.

The three result states are independent. Availability
(readable/unavailable/invalid), completeness
(continue/complete-demand-sweep/incomplete-budget), and consistency
(verified-snapshot/eventual/unknown) are judged separately. Consistency is
judged from evidence: a completed detached capture that was atomic by
construction is verified-snapshot even when no source version exists, while a
complete sweep that is neither snapshot-atomic nor backed by a stable version
keeps its eventual quality. A domain may carry separate scoped acceptance
evidence without changing this generic consistency. Inventory's native sweep
and ready/uncertain policy are owned by
[inventory status presentation](inventory.md#status-presentation). Decoding the
snapshot later, across ticks or periods, does not downgrade its verification,
and a missing version never does. A defer caused by an exhausted budget is a
scheduling result, not an invalid source.

Coverage describes the truth of the whole sweep, not progress inside one page. A
completed narrow-range sweep must not be reused for a full-width demand.

Zero values and absence are distinct. A directly observed scalar, record field,
or collection value of zero is publishable under its domain's validity and
quality rules. It is not equivalent to a zero inferred from absence. A domain
may derive zero from absence only when a complete, usable scan validly proves
the key missing under that domain's rules. A complete sweep that is neither
snapshot-atomic nor backed by a stable version keeps its eventual consistency.
Display quality remains domain policy. Evidence that is unknown, incomplete, or
unavailable never synthesizes zero, even when it would display as grey. An
unknown consistency state only means consistent-version metadata is missing. It
does not mean the data or coverage is unknown, and atomicity is not a
prerequisite for producing an observed zero.

Sparse semantics distinguish an omitted key (unchanged), an explicit zero, a
deletion tombstone, and an unknown state. A tombstone is not zero. An optional
source version is evidence only and is not a protocol revision: the publication
layer assigns fences and revisions. A capture observation is likewise evidence
only. It is not source identity and does not by itself create or advance a
protocol baseline, which the owning domain establishes explicitly.

## Cost accounting

Cost accounting reserves and settles work through operations shaped like these:

```text
tryReserve(scope, codeOwnedUnit, upperBound) -> Ticket | Deferred
tryReserveAll(attempts) -> Tickets | Deferred
commit(ticket, measuredActual)
releaseUnused(ticket)
claimProgress(policySubject, watermark, boundedCoverage)
```

Admission precedes reading and allocation. A reservation covers one step or the
upper bound of a bounded call. Controlled access is charged by measured actual
use rather than self-report, and a later report cannot undo an over-budget
access. Owned copying, conversion, encoding, and hashing require admission
before they run. This includes workspace and internal allocations and traversal
of audited native or provider calls. Output-size measurement after a call is not
a bound on that call's work or allocation.

For the inventory fluid port, an operation profile separates owned work and
workspace from member checks, current-authority callback counts, and retained
ownership. The source composes those responsibilities with the caller's actual
remaining grant. A provider profile cannot hide source authority cost, retain a
successful permission result, or replace the grant with a fresh inner
allowance. One caller-owned operation carries that real grant through metadata
and content work, with attempted prefixes remaining paid on defer, denial, or
failure.

Resolution admits a bounded probe before discovering route shape, then admits
the discovered shape before finishing metadata construction. A shape change
cannot run the larger finish under the smaller probe reservation. The paid
member index reuses admitted membership bookkeeping, not permission or content.
Physical membership distinguishes positive `INSIDE`, positive `OUTSIDE`, and
`UNKNOWN`. Only positive inside evidence can authorize the physical read.
Unknown evidence is never silently promoted to inside. These are admission and
evidence boundaries, not authorization to merge repeated validation checks or to
extend the audited
[coordinated-read opt-in](#source-access) without a separate explicit provider
decision.

Lazy scratch and adaptive buffers obey the same boundary. Every replacement
array's full allocation and initialization, growth control, and written-prefix
copy are admitted before allocation or copying. Charging only the capacity delta
is insufficient. Discarded attempts remain paid. Cumulative allocation is
separate from peak simultaneous workspace, and reset or storage reuse refunds
neither attempted work nor allocation.

These guarantees cover the pipeline's owned processing and explicitly audited
call graphs, not pre-existing resident world storage, unrelated game work, total
JVM heap, GC, or wall-clock time. Memory charges are a conservative cost model,
not a measurement of total JVM allocation. The mechanism cannot preempt an
arbitrary third-party call. A domain may explicitly define an external-trusted
provider or third-party codec route and name the lookup, callback, and external
cache behavior included in its trust boundary. Admission bounds invocation
count. The named internals, including their retention, remain outside certified
work, allocation, and memory accounting. Owned wrappers and returned-data
processing still obey pre-admission, the guard, and the separate ledgers.
External trust neither widens capture payload retention nor establishes
atomicity evidence. Work outside that explicit trust boundary must be safely
bounded or report unavailable. The inventory-specific classification and native
persistent-codec route are owned by
[inventory](inventory.md#component-classification-and-encoding-trust).

Units are owned by code. A domain defines its charging unit and the logical
progress its consumers record. No shared unit conversion is defined.
Inventory's live-slot and detached-decode charging, and its explicit-adapter
fixed-work capture exception, are owned by
[inventory](inventory.md#budgets-queues-and-memory).

Four ledgers stay separate: shared scan work, logical progress, wire bytes, and
retained memory. There is no mixed or weighted unit and no universal
conversion.

A period reservation commits its measured actual use permanently for that
period: closing a settled period ticket refunds nothing further. A
retained-memory reservation is persistent instead. Its upper bound is held until
it settles, and the measured actual retained cost stays charged for the whole
lifetime of the cached object. It is released only when that object's ticket
closes. The retained-memory ledger is one finite server-wide cap. Lowering the
cap never discards or rewrites an outstanding charge. Committed retained bytes
and outstanding reservations stay accounted, the remaining budget may become
negative, and further admission defers until enough charges close.

Several ledgers may be admitted together as one all-or-none reservation.
Attempts are tried in order. When any ledger defers, every earlier grant is
released and later attempts are not invoked. An ordinary exception or error
during admission or result construction likewise releases every earlier grant
and rethrows the original failure unchanged, with any cleanup failure suppressed
under it. No read, encoding, or allocation may run before the complete grant is
held. A retained ticket's lifetime follows the object it pays for. This is
bounded admission bookkeeping, not an arbitrary rollback, weighted-unit, or
general plugin framework.

One compatible shared observation is charged once. A live read or a snapshot
decode does not multiply the scan charge across compatible consumers. Every
consumer records its applicable logical progress once per quota subject and
coverage watermark. A consumer that reuses a cached capture pays no new scan
charge but is not exempt from logical progress. The domain selects the quota
identity, and it is not multiplied by a new Ping or a new view. For example,
inventory uses the target or client, and target slots are not multiplied by the
number of recipients. Wire bytes are charged per recipient, so N recipients
mean N copies.

Consumer lag is bounded and must not block other consumers. A cache miss must
not masquerade as a complete observation.

A shared object occupies one real memory cost, and each recipient's index or
cursor is charged separately. Serialized fan-out pending delivery counts against
the logical queue bound. Both the finite queue bound and the aggregate bound are
enforced. Cache and assembly structures have their own finite engineering
bounds. Even an explicit unlimited mode keeps finite structural and memory
guards.

The send path reserves bounded memory first, then performs bounded encoding and
length measurement, and only then charges the remaining wire-byte ledger or the
reserved known upper bound. It never encodes first to bypass the guard or the
ledger. The wire-byte and retained-memory ledgers stay separate. Actual framing
and byte baselines are defined by the owning contracts.

## Sync publication

Sync publication uses operations shaped like these:

```text
publish(result, authorizedProjection, domainCodec, consumerContext, syncPolicy)
cancel(context)
rebase(context, stateFence)
```

A consumer context is opaque and includes a consumer identity, a recipient, a
session view, and its authorization context. It does not require a Ping.
Inventory tracking binds a Ping and recipient on top of that context, while a
preview owns its own request identity and must not invent a preview Ping.

Two publication forms are defined. `SnapshotOnly` carries a bounded whole-unit
replacement and can reuse the existing whole-section channel. `KeyedAbsolute`
carries a per-key absolute value. Not every simple field is fragmented. A
generic `SnapshotOnly` publication does not automatically enable heartbeat,
resynchronization, or fragmentation. The domain sync policy chooses the
heartbeat and watermark cadence.

The domain policy owns what may be published. A preview may allow partial data.
Inventory tracking publishes a normal valid quantity update only after a
complete scan. Its narrow
[selected-preview bootstrap](inventory.md#selected-preview-bootstrap) is retained
presentation, not partial tracking capture or invented completion evidence.
Control information is independent of item quotas, takes priority, and is
charged to total bytes. It includes source invalidation, hard stop, and the
corresponding status and fence. It must not generate valid quantities or fake
zeros. Recovered valid data still follows its new baseline and rescan
requirements. The generic layer does not force complete scans or heartbeats on
other content types.

Consumers are isolated. One consumer's cancellation or rebase must not reset
another's baseline or progress. Merging keeps the latest absolute value per key,
including zero. A late revision for one key must not be discarded by a
packet-global revision for a different key. Sparse updates leave a missing key
unchanged rather than re-sending or zeroing it. A tombstone has domain meaning
and is not zero.

A state or baseline fence discards data older than it. Publication projects
under the domain-owned authorization context for the consumer. A Ping uses its
[frozen recipient content authorization](presentation_snapshot.md#frozen-recipient-content-authorization),
and an Inventory Preview uses its request-start freeze under
[inventory freeze points](inventory.md#receiver-authorization-freeze-points).
Other domains keep their own authorization model. This generic layer requires
neither freezing nor current re-evaluation. Current session and schema
compatibility, source-read conditions, lifecycle, and resource policy remain
independent delivery gates.

If the remaining budget cannot cover the work, the server defers it. If the
source is unavailable or invalid, the capture result records that condition as
its availability. The domain determines which status or fence to publish.
Neither source condition is a budget deferral or evidence of a complete scan.

A logical baseline may be fragmented, but each fragment is bounded and the
baseline commits only after it completes. A temporarily displayed value does
not mean the checksum is complete. A per-item stream for a known baseline is
applied item by item, not as one atomic batch.

Watermarks distinguish offered from delivered state. A digest cut includes
updates merged into the same range. Writing to a send queue is not receipt.
Completion-barrier semantics are defined by the owning contract.

Group folding is domain-provided. A domain may define bounded group replacement
or tombstone operations. The core sees only opaque group membership and does
not understand item IDs or components. Group staging is bounded before it
commits logically, and it is charged to the domain-specified category, byte, and
memory quotas. It is not a general transaction framework.

The generic `cancel` and `rebase` tools do not make ordinary-block inventory
rules apply to entities or external leases. Other content types do not
automatically gain heartbeat, expiry, or recovery policy because a domain
chooses them.

## Budget-delay monitoring

Monitoring distinguishes resource-delayed accepted work from normal scheduling
and source availability. Its modules are presentation (including property
preview), `inventory_preview`, and `inventory_tracking`. Only actually
authorized, due, accepted work refused by a budget or retained-resource guard
counts as delayed. Cadence waits, no demand or audience, permission denial,
unsafe or unavailable sources, ordinary negotiation, fences and handoffs, and
ordinary bounded-page continuation do not establish overload. A continuation
alone is not evidence of resource pressure, and a failed optional capture is not
an inferred budget refusal. Rejected admission, permanently discarded oversized
data, and transport refusal are not retryable budget-delay events. An
unserviceable frame is reportable only while real accepted pending work remains,
without promising that the next cycle will succeed.

A presentation cycle is one completed shared tick allowance, including its
residual property-preview work. It adds no separate preview budget and does not
mislabel independent initial-create capture as periodic spending. Inventory
cycles and work units are owned by
[inventory](inventory.md#budgets-queues-and-memory). Each module emits one WARN
for every closed accounting cycle that observed resource delay, even if that
work later resolved in the same cycle. Empty skipped cycles emit no synthetic
warning, and WARN is not throttled by the administrator-message interval.

Diagnostics report accurately observed deferred work, its limiting reasons, and
separate units, never a mixed-unit total. One work item's observation is counted
once per cycle. Additional limiting reasons do not duplicate that item or its
quantity. Shared physical work is not multiplied by consumers or recipients,
while independently blocked logical or publication stages may be separate work
items for the same target. A bounded summary shows sample work-item descriptions
and an extra observed-work count. That count is the observed items not displayed,
not unique targets or an estimate of unvisited server backlog. Unknown
quantities remain unknown, and saturated counters are lower bounds, not
fabricated exact totals. General report bounds and output isolation are owned by
[diagnostics and logging](../logging.md). Monitoring context contains no source
lookup, world object, sampled field/item content, or raw NBT. Monitoring performs
no capture, provider, or world read. Recoverable notice failures cannot change
accounting, cadence, publication, or authority. Fatal resource failures are not
swallowed.

Continuous delay is evaluated from fresh final delayed evidence in authoritative
server ticks, not monotonic or wall-clock real time. Low TPS lengthens its
real-time duration. Repeated requests or observations in the same server tick do
not advance delay duration. Outstanding resource-blocked work remains delayed
until progress clears its limiting resource, cancellation, expiry, or
revocation. A not-yet-due content capture does not hide separately delayed
publication or control work. A healthy eligible opportunity without outstanding
delay, or no eligible demand and no outstanding delay, clears the streak.
Ordinary neutral waits neither start nor clear it, advance no delay evidence, and
are not eligible to dispatch a notice. Incomplete discovery cannot prove global
health or idleness while eligible sweep members remain unconsidered. Unseen work
is not counted as observed delay either.

When continuous evidenced delay reaches the notification threshold, messages are
enabled, and the global cooldown permits, the server sends one consolidated
administrator notice for the currently qualified modules to eligible recipients.
A global server-tick cooldown starts only after successful delivery to at least
one eligible recipient, not separately per module or recipient. Its real-time
duration likewise varies with tick speed. Neither an attempt without an eligible
recipient nor a failed handoff consumes delivered-notice cooldown, and elapsed
ticks without fresh final delayed evidence cannot trigger a notice. The
server-owned switch is catalogued by
[server configuration](../../config/server.md#persisted-fields). Disabling
messages leaves WARN, accounting, and delay evidence active. Live setting changes
preserve cooldown. Replacing or stopping the server lifetime clears monitoring
state.

Recipients are online players with vanilla permission greater than level two
(levels three and four), or the authoritative integrated-server host. Dedicated
servers have no host exception, and a player qualifying both ways receives the
notice once. Notice eligibility grants no settings-edit authority. The notice is
a localized vanilla system message, not a mod packet, action bar, toast, or
marker chat, and it is not filtered by ping channel or marker-chat settings. It
names the affected modules and advises review of server budgets and blacklist
policy without target details or private inventory content. Source-failure and
optional-integration diagnostics keep their independent semantics.
