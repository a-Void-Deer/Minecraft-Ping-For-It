# D0015: Inventory metadata reuse and bounded scratch

## Status

Confirmed technical decision represented by the linked topic contracts. This
record explains the reuse and accounting boundary rather than reporting live
performance or a completed review result.

[D0017](D0017-certified-tracking-observation-pools.md) separately permits certified
observation reuse across exact bindings. It retains this decision's prohibition on
authority and content caches rather than making metadata reuse a pooling grant.

[D0019](D0019-provider-trust-and-frozen-recipient-authorization.md) records the
rationale for the create-time recipient/content authorization result. The
[presentation snapshot](../architecture/presentation/presentation_snapshot.md#frozen-recipient-content-authorization)
owns that authorization rule. A recipient's content grant does not establish
source read authority. This decision's no-authority-cache boundary still covers
source validity and read authority, which the source contracts linked below own.

## Decision

Reuse resident-access discovery that is fixed for the process, along with
explicitly admitted immutable source metadata, instead of reconstructing them
for each slot. Allocate processing scratch local to each root on demand, and
admit its complete growth cost before use. Neither optimization permits caching
a successful authority check or resident item contents. The later refinement
for fixed Vault metadata and coordinated reads keeps that boundary. It allows
caching declaration evidence, and it removes duplicate validation only through
one audited synchronous operation whose final check cannot be reused.

[Inventory](../architecture/presentation/inventory.md#provider-layer-and-safety)
owns discovery and scope semantics. Its
[budget contract](../architecture/presentation/inventory.md#budgets-queues-and-memory)
owns inventory processing and retained ownership.
[Shared sources](../architecture/presentation/shared_sources.md#source-access)
owns the explicit revalidation capability and generic accounting boundary.
[Create](../integrations/create.md#vault-inventory-provider) owns the ordinary
Vault opt-in, fixed reflection gates and current-route ordering. The linked
shared source contract also owns the single-use operation's generic safety boundary.

## Rationale

Slot budgeting alone does not make a read cheap when each slot rebuilds source
views, scope scratch or service discovery. A frozen mapping can be reused without
freezing its authority. The provider must explicitly support checking its current
route against that mapping, and the source must still check current world and
owner evidence. This develops the distinction already recorded in
[D0013](D0013-native-incremental-inventory-sweeps.md), rather than replacing its
mixed-time read decision.

Fixed reflection declarations do not change with a slot's contents. A current
handler, backing list or successful permission check can change inside a
callback. Reusing only the fixed declarations removes discovery without
extending the lifetime of that current state. Cold discovery and unfamiliar
replacement-local classes still need conservative admission rather than an
assumption that every path is warm.

Repeated full checks at adjacent common/provider boundaries can perform the same
work without adding an intervening authority boundary. A single-use coordinated
operation makes the retained before/after boundaries explicit and fails closed if
the provider does not complete the required sequence. This is narrower than
memoizing validity. Callback-time revocation still requires full current checks,
and detachment remains provisional until the final gate. Generic providers do not
gain this optimization by claiming an interface.

Maximum-sized scratch for every small patch pays for unused capacity. On-demand
storage avoids that cost while keeping the same logical bounds. Growth creates
real replacement allocation and copying, so charging only net retained capacity
would hide attempted work and old/new overlap. Cumulative charging can therefore
refuse a pathological near-budget input even when a fixed-buffer allocation
schedule accepted it.

## Why not other approaches

- Do not memoize validity by tick or infer it from a stable alias or slot total:
  callbacks can revoke authority or change topology inside one operation.
- Do not cache item stacks or bypass full canonical comparison for repeated
  items: mutable resident contents and digest collisions remain independent risks.
- Do not grant reuse to arbitrary capabilities, decorators or external bindings:
  their current-route and scope guarantees have not been established by the
  ordinary Vault opt-in.
- Do not raise processing budgets or refund failed growth to preserve every old
  threshold acceptance: that would conceal the work the implementation performs.

## Consequences

Live source and scratch reuse stays bounded by the owning handle or root rather
than a global world cache. Fixed declarations follow the defining-loader lifetime.
Dynamic checks still scale with visited members, so this is not a constant-time
validation promise. Coordination adds admitted operation state and does not
promise lower retained memory. Allocation measurements and live-world costs need
their own evidence. Explicit-patch identity and display semantics remain owned by
[item variants and component fallback](../architecture/presentation/inventory.md#item-variants-and-component-fallback),
and [D0012](D0012-explicit-patch-identity-and-display.md) records their rationale.
Preview-seeded display remains independent under the
[bootstrap contract](../architecture/presentation/inventory.md#selected-preview-bootstrap).

See [Vault tracking performance tests](../testing/verification/inventory.md#vault-tracking-performance-tests).
