# D0019: Provider trust and frozen recipient authorization

## Status

Confirmed product decision represented by the linked topic contracts.

## Decision

At a successful create, the server decides which Basic, Property, SECTION,
Inventory and receipt content each recipient may receive, and stores that
complete effective result with the marker. The result records native and custom
permission, selector constraints and child-reference constraints. Later delivery
uses the stored result without repeating the authorization checks. An Inventory
Preview resolves its own grants separately when the Preview starts. The later
`SELECT` create resolves the new Ping's authorization again from the inputs
current at creation, so the Preview result does not carry into it. The
[presentation snapshot contract](../architecture/presentation/presentation_snapshot.md#frozen-recipient-content-authorization)
owns the global rule, and the
[inventory contract](../architecture/presentation/inventory.md#receiver-authorization-freeze-points)
owns the freeze points.

Later revocation or grant affects only new authorization and new Pings. Values
may still update from their sources, and current source-owner read authority,
session and schema checks, marker expiry and resource settings still apply. An
original audience member already authorized at create may still receive delivery
or repair if it becomes presentation-ready later. Disconnect cleanup still
removes that recipient from the audience.

For Inventory Preview and Tracking, fluid reads trust the target provider's
validation unit. Ping does not treat every physical member as an independent
access-check object. The hardcoded exception set for targets that need stricter
validation is empty. A future built-in or external plugin may provide a dedicated
provider that takes over validation. The
[inventory provider contract](../architecture/presentation/inventory.md#fluid-provider-trust-and-validation-exceptions)
owns that boundary. This decision defines no provider API, matching rules or
fallback.

Example: A is authorized at creation and B is not. If A later loses authorization
and B gains it, the old Ping keeps A's create-authorized content and does not
backfill B. A new Ping uses the new result.

## Rationale

The priority is low overhead, followed by a trade-off between timeliness and
correctness that leans toward timeliness. Repeating permission, selector and
child-reference checks for every recipient and content update would cost work
that the create boundary can settle once. The resulting staleness is intentional
and limited to the recorded authorization result. Source authority remains
separate. Recipient authorization does not prove a source read is allowed, and
source-read revocation still applies.

For fluids, trusting the provider to expose its target's validation unit does
not claim that the provider guarantees every internal scope check or that Ping
independently re-checks each physical member. Stricter target validation would
need explicit approval and matching rules, which this decision does not invent.

## Consequences

The complete create-time authorization result is retained with the Ping. This adds
per-Ping state and can deliver content under a later-revoked grant. This choice
claims neither a measured benefit nor freedom from staleness. A future
dedicated-provider interface, whether built in or provided externally, remains
undefined and unimplemented, including its matching rules and fallback. See the
tests for
[identity and authority](../testing/verification/identity-authority.md#frozen-recipient-authorization-coverage),
[presentation](../testing/verification/presentation.md#frozen-recipient-content-authorization-coverage)
and [inventory](../testing/verification/inventory.md#frozen-recipient-authorization-and-fluid-provider-trust-coverage).

The historical version approvals in
[D0016](D0016-logical-container-targets.md) and
[D0017](D0017-certified-tracking-observation-pools.md) remain in force. This
decision's wire-visible part joins the current protocol update without another
version bump. The [network protocol](../architecture/network/protocol.md) owns the
wire contract.
