# Same-target ping winner

For each recipient, the server chooses one visible winner among active markers
that share the same frozen target key. If the markers have different audiences,
two players may see different winners.
[Client marker state and display](../markers/client-state.md) owns the client
record and fallback projection. [Marker lifecycle](marker_lifecycle.md) owns the
server record lifetime.

## Deterministic authoritative ordering

For each recipient, the server considers only active same-target markers whose
current frozen audience contains that recipient. It chooses the visible winner
by:

1. latest **server arrival time**.
2. larger Marker ID when arrival times are equal.

For example, two pings on the same block arrive at the same server tick as
markers 4 and 9. For a recipient in both markers' frozen audiences, the server
chooses marker 9, the larger ID. For a recipient in only marker 4's frozen
audience, the server chooses marker 4 because marker 9 is not eligible there.

Marker IDs must support deterministic larger-ID comparison. Client timestamps,
receipt order, render order and unordered traversal on an individual client are
not substitutes for this ordering. Same-target comparison uses the frozen
logical key defined by [stable identity](../identity/target_model.md), including
supported container groups. It does not derive a new key from the physical hit,
current render subjects or the local constituent hit on a whole entity.

[Target validation](target_validation.md#audience-snapshot-at-create) owns the
audience snapshot at creation. Winner selection consumes that frozen recipient
snapshot. It does not independently re-evaluate a player's later channel, group
or team. [Marker lifecycle](marker_lifecycle.md) owns later disconnect cleanup
that can shrink the snapshot.

## Presentation and lifecycle

[Client marker state](../markers/client-state.md#outline-target-and-retained-last-winner)
selects the outline target from the server's assignments.
[Outline rendering](../rendering/outline.md#common-entity-outlines) draws it.
The HUD may show one primary marker per target while gathering target
information from all visible same-target markers. Non-winning markers remain
active, and each keeps its own owner, audience, selected content, tracking
association and removal or expiry boundary. A later winner removal can
therefore reveal a surviving marker created through a different member of the
group.

On cancellation, expiry, authoritative invalidation or owner disconnect, the
server recomputes each affected recipient's winner among the remaining active
candidates and synchronizes the resulting state. Removal requires the
active-status and ownership checks owned by
[target validation](target_validation.md). [Marker lifecycle](marker_lifecycle.md)
owns the reasons and audience shrink.

An external locator or anchor refresh preserves the committed identity and does
not manufacture a new arrival or winner event. See
[target identity](../identity/target_model.md) and
[Sable](../../integrations/sable.md).

Coverage and remaining verification gaps are inventoried in
[testing and verification](../../testing/verification/identity-authority.md).
Rationale is in [D0004](../../decisions/D0004-server-authority.md).
