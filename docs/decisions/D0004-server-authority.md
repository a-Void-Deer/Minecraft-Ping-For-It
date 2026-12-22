# D0004: Server authority

## Status

Confirmed product decision represented by the linked topic contracts.

## Decision

Treat client MarkerCreate data as intent. The server validates the captured
target against its own state, reclassifies the normalized target, validates the
selected Ping Type, and derives owner, authoritative name/color, channel,
audience, arrival and lifetime. MarkerRemove is accepted only for an active
marker owned by the requester. Same-target winner selection is server-owned and
recipient-scoped. The exact authoritative ordering is owned by
[ping winner](../architecture/authority/ping_winner.md). Losing markers remain
active.

The server enforces create rate limits for every client. The client token bucket
is only a create-time courtesy gate, so rejected courtesy creates are dropped and
not tracked as dispatched. External providers may have an explicitly documented
refresh exception. Ordinary committed markers are not continuously revalidated.

## Rationale

Client-supplied presentation, classification, ownership and timing are not
authoritative in a multiplayer system. Server state is the common source of
truth for target validity and permissions. Recipient-scoped winner calculation
also respects the audience captured at creation. Later channel switches do not
recalculate that audience.
[Target validation](../architecture/authority/target_validation.md) specifies
the disconnect cleanup rule for it. Retaining losers permits deterministic
recovery after removal or expiry.

## Why not other approaches

- Do not trust client classification or display data: modified clients can alter
  those values.
- Do not use client timestamps or local packet/render order: they are not a
  shared ordering source.
- Do not delete non-winning markers: a later removal would lose the correct
  fallback state.
- Do not continuously revalidate ordinary markers the way external targets are
  refreshed. External targets need periodic refresh of provider-owned live
  state. Ordinary entity and block identity is validated at creation and then
  remains fixed until removal or expiry. Applying periodic refresh to ordinary
  markers would change their established lifecycle without supporting their
  identity model.
- Do not make server configuration permission imply ping or marker-removal
  permission: those operations have separate policy and ownership boundaries.

## Consequences

The server owns rejection reasons, presentation data, audience and winner
updates. The client must distinguish local pre-commit invalidation from a
`TARGET_GONE` response for the latest actually dispatched create. Optional
provider state needs explicit materialization and refresh handling.

## Related docs

[Target validation](../architecture/authority/target_validation.md),
[ping winner](../architecture/authority/ping_winner.md),
[security](../architecture/security.md),
[server configuration authority](../architecture/authority/server-config.md),
[rate policy](../architecture/config/rate-limit.md), and
[Sable](../integrations/sable.md).

Coverage and remaining verification gaps are owned by
[identity and authority verification](../testing/verification/identity-authority.md)
and [integration verification](../testing/verification/integrations.md).
