# Client marker state and display

The server sends marker snapshots, removals and same-target winner assignments.
The client stores each marker record and shows it only until its local display
deadline, which is an upper bound. An authoritative removal can end display
earlier, and packet loss has a separate synchronization fallback. The server
chooses the same-target winner for each recipient. The client uses that winner
as the HUD primary when it is available, chooses what content to show, and keeps
outline target selection separate from the HUD.

The server record lifetime is defined by
[marker lifecycle](../authority/marker_lifecycle.md), and recipient-scoped
authoritative winner selection by [ping winner](../authority/ping_winner.md).
[Network protocol](../network/protocol.md) owns state-message acceptance.
[Presentation snapshot](../presentation/presentation_snapshot.md) owns the
marker-scoped authorization, retention and pruning rules for the presentation
values delivered with a record. [Names and chat](../rendering/names_chat.md)
owns new-marker receipt notifications.

## Record states and lifetimes

A server-active marker, a synchronized client record and a locally visible
marker are related, but they are not the same thing. The client record state
enum has only `SYNCHRONIZED` and `STALE`. `EXPIRED` is an authoritative removal
reason, not a third client state. Client bookkeeping is main-thread local and
retains enough state to tolerate packet ordering and packet loss.

The client retains the server-carried logical key separately from the physical
target and anchor. It keeps that key through upserts, copies, stale transitions
and winner fallback. All same-target sibling, HUD, outline and winner
comparisons below use that frozen key. Client structure resolution changes
presentation subjects only. It cannot reconstruct or replace the key from the
current world. [Target model](../identity/target_model.md#frozen-logical-block-groups)
owns the identity boundary.

- The record has an independent visual deadline. It is visually active only
  while its display time base is strictly before that deadline. Reaching the
  deadline does not by itself delete a synchronized record.
- The synchronization fallback deadline is a per-record derived value, not a
  user display setting. It recovers from a missing authoritative removal and
  governs a possible transition to `STALE`. It is not the independently selected
  visual deadline. Its time base follows the record's display mode as described
  below.

During fallback housekeeping, the client considers a `SYNCHRONIZED` record for
transition or deletion only once its own fallback deadline is due. Before then,
an elapsed visual deadline leaves the synchronized record stored.

## Visual deadline fixing

The display-duration policy is sampled for the first successful insertion of an
ID. That sample fixes the record's visual deadline.
[Client configuration](../../config/client.md) catalogues the
`markerDisplayDuration` configuration key, its follow-server sentinel and its
legal values.

Follow-server mode takes the snapshot's frozen server tick span, from the
authoritative arrival and expiry ticks, as the full visual span. Counting starts
at the first received game-time sample after the record is inserted. It advances
only with later received vanilla world `gameTime` increments. The sample
interval containing receipt is not charged, so server-to-client delay does not
shorten the span. The client does not substitute wall-clock time or an assumed
20 TPS. A mid-session server tick-rate change and a genuinely paused world
therefore affect the remaining display. A same-ID retransmission does not move
the already fixed visual deadline.

A custom local duration is measured in local client ticks. Its configured value
is a local-duration preference, not a promise of the same real elapsed time
under a non-20 TPS timeline.

Every non-tombstoned upsert for the same ID refreshes the stored payload and the
synchronization fallback. It preserves the already recorded visual deadline.
Changing the local setting therefore affects later insertions, not stored
records. A same-ID retransmission or external-target refresh cannot extend that
deadline.

## Synchronization fallback time base

The synchronization fallback is independent of the fixed visual deadline. In
follow-server mode it starts at the most recent valid same-ID upsert. It consumes
the record's frozen server tick span using received vanilla world `gameTime`
increments from the next observed sample. The sample interval containing that
upsert is not charged. Once received progress reaches the end of the span, the
existing local grace allowance applies. A retransmission therefore refreshes the
fallback relative to the latest upsert without moving the visual deadline.

A custom-duration record derives the fallback in local ticks. The follow-server
game-progress rule does not apply to it.

In follow-server mode, the sample span consumed from first receipt or the latest
upsert is a computed visual or recovery budget. It is not a guarantee that the
record remains displayable after a valid authoritative `EXPIRED` arrives. A valid
`EXPIRED` is applied when received. The transition table below owns its
mode-specific result.

## Live entity display position

For an entity target, the marker follows a live world point only when the render
lookup and the optional current parent frame both yield a trusted finite point.
An absent or removed entity, an unavailable render frame or a non-finite
projection leaves the existing position tracker at its last live point, or at
the authoritative anchor before any live point has resolved. A later successful
point resumes following. A frame failure is not a permanent invalidation.

The render frame projects only the interpolated base position. The current
native bounding-box height is added along world up and is not rotated or scaled
by the parent. The cancellation candidate helper uses the same current-tick
top-center definition. When that point is unavailable, cancellation falls
through to the existing presentation or anchor fallback owned by
[wheel](../picking/wheel.md#cancel-marker-selection).
[Sable](../../integrations/sable.md#transformed-entity-frames-and-frozen-block-proof)
owns parent-frame resolution and provider failure boundaries.

## Client record and visual-state transitions

**What if no removal arrives?** This example follows one record with a custom
local duration and no same-target siblings. The arrows to the end symbol show
when fallback housekeeping deletes the record. The visual deadline can hide it
earlier.

```mermaid
stateDiagram-v2
    accTitle: Local loss recovery for a single marker
    accDescr: With no removal or sibling, fallback keeps a visually active record as STALE. A same-ID snapshot can restore synchronization without extending display.
    direction LR
    SYNCHRONIZED --> STALE: Fallback due, visual active
    STALE --> SYNCHRONIZED: Same-ID snapshot
    SYNCHRONIZED --> [*]: Both deadlines reached
    STALE --> [*]: Visual deadline reached
```

The return arrow applies only while the client still holds a record that
became `STALE` through local fallback and has no removal tombstone. Restoring
synchronization does not move its visual deadline. An authoritative removal
always tombstones the ID, even when `EXPIRED` leaves a stale visual.

| From | Event or condition | Record result | Visual result |
| --- | --- | --- | --- |
| No record | A created-marker snapshot for an ID not tombstoned by an authoritative removal | Insert `SYNCHRONIZED`. Derive the fallback expiry and fix the visual deadline. | It participates in the renderable-record projection until its visual deadline. |
| `SYNCHRONIZED` or locally fallback-`STALE` | A later snapshot for the same non-tombstoned ID | Upsert the newest payload and refresh the synchronization fallback. The state becomes `SYNCHRONIZED`, but the existing visual deadline is retained. | A deadline that has already elapsed is not extended by this upsert. |
| `SYNCHRONIZED` | The local visual deadline is reached before its synchronization fallback is due | The synchronized stored record remains available for late authoritative packets. | It stops appearing in the renderable-record projection and cannot be exposed by the HUD winner slot or the outline target. |
| `SYNCHRONIZED` or `STALE` | Reason-aware authoritative removal `EXPIRED` in follow-server display mode | Tombstone and delete the record immediately. | No stale visual is retained after the client accepts `EXPIRED`. |
| `SYNCHRONIZED` or `STALE` | Reason-aware authoritative removal `EXPIRED` in custom local display mode, while the visual is active and no synchronized same-target sibling exists | Tombstone the ID and retain or change the record as `STALE`. | Keep the stale visual until its independent visual deadline. Here the server expires first, while a longer local display duration remains. |
| `SYNCHRONIZED` or `STALE` | Authoritative `EXPIRED` when the visual has already elapsed, or when a synchronized same-target sibling supersedes it | Tombstone and delete the record. | No stale visual is retained. |
| `SYNCHRONIZED` or `STALE` | Authoritative `CANCELLED`, `TARGET_INVALID` or `OWNER_DISCONNECTED` removal | Tombstone and hard-delete immediately. | The visual deadline does not defer these reasons. |
| `SYNCHRONIZED` | Its fallback deadline is due. Fallback housekeeping first removes stale same-target siblings, then finds either an elapsed visual deadline or another synchronized same-target record | Delete the synchronized record. | It is not renderable. |
| `SYNCHRONIZED` | Its fallback deadline is due, its visual remains active, and no other synchronized same-target record exists | Remove stale same-target siblings, then change this record to `STALE`. | Keep this record's visual to its fixed visual deadline as loss recovery. |
| `STALE` | Its own fallback-housekeeping branch finds its visual deadline elapsed | Delete the stale record. | It is not renderable. |
| `STALE` | Its own fallback-housekeeping branch finds its visual still active | Retain the stale record. Its already-past fallback deadline is not a second deletion condition. | It remains renderable. |
| `STALE` | A synchronized same-target record reaches its own fallback deadline and is processed | Delete this stale record as a same-target sibling before the synchronized record's transition or deletion decision, even if this stale record's visual remains active. | It is not renderable. |
| `STALE` | A newly synchronized marker for the same target but a different ID arrives | Delete stale same-target records before exposing the new synchronized record. | The fresh marker supersedes stale visuals for that target. |
| `STALE` | An authoritative winner update names an already-known synchronized marker for the same target | Delete stale same-target records before the synchronized winner is exposed. | The synchronized marker supersedes stale visuals for that target. |
| No record | An authoritative removal arrives before its created-marker snapshot | Tombstone the ID and clear any winner slot or retained outline history that named it. | A later delayed create is ignored, so it never becomes visible. |
| Any stored record | Client-store clear | Delete all records, winner slots, retained outline history and removal tombstones. | No records remain visible. The clear is not a permanent cross-clear history. |

When local housekeeping deletes a record after its visual deadline, the client
also evicts that marker's retained presentation values and leaves a
session-scoped eviction tombstone. A delayed same-ID create therefore cannot
resurrect the marker in that session.
[Presentation snapshot](../presentation/presentation_snapshot.md#client-retention-and-display)
owns the eviction-tombstone retention rule. Automated coverage of the complete
production orchestration remains a gap tracked in
[verification](../../testing/verification/identity-authority.md).

The fallback branches above depend on the record's state. A visually expired
`SYNCHRONIZED` record remains stored until its own fallback deadline is due. At
that due pass it is deleted rather than first becoming stale. A `STALE` record's
own branch tests only visual activity, but it can also be removed as a stale
same-target sibling while a due synchronized record is processed. `EXPIRED`
remains an authoritative removal reason and is never a client record state.

## HUD winner slot and presentation selection

The renderable-record projection includes every stored record whose independent
visual deadline is still active. This includes non-winners and `STALE` records.

The **HUD winner slot** normally holds the server-assigned winner for a target.
The server chooses that winner for each recipient. The client exposes the slot
only while the referenced record is known, matches the key and is visually
active.
Loss-recovery cleanup can locally recompute the slot among visually active
same-target records (see [Temporary local winner](#temporary-local-winner)). A
later authoritative update replaces the local choice.

The HUD groups renderable records by frozen logical target key. For each group,
the client considers sources from all senders, ordered newest first by the
[server's arrival and ID order](../authority/ping_winner.md#deterministic-authoritative-ordering).
Each source contributes its own authorized information for as long as its record
and content remain eligible. Updates and removals apply independently, subject
to the sibling cleanup rules above.

Only one **primary marker** supplies the icon and position for a group, so
repeated pings do not accumulate opacity. The HUD chooses the primary for each
group as follows:

1. Use the record exposed by the HUD winner slot when it is one of the group's
   renderable sources.
2. Otherwise use the newest renderable same-target record in source order.

This primary choice is a client display decision. It can differ from the
server-assigned winner when the winner slot is unknown, mismatched, hidden by an
elapsed visual deadline or locally replaced after packet loss. Outline selection
does not follow the HUD primary or the HUD winner slot. It has its own rule in
[Outline target and retained last winner](#outline-target-and-retained-last-winner).

Selecting groups, sources and a primary is a read-only projection. It leaves
records, visual deadlines, synchronization state, the winner slot and outline
history intact. The newest-source fallback is a display choice only. It does not
write the newest source into the HUD winner slot or change any record.

| Question | Who decides | Result |
| --- | --- | --- |
| Which same-target marker is the announced winner? | Server, by recipient | Uses the [authoritative ordering](../authority/ping_winner.md#deterministic-authoritative-ordering). Feeds the outline assignment and the HUD winner slot. |
| Which marker is the HUD primary? | Client | One primary per target group. It supplies the icon and position. |
| Which content appears for a HUD target? | Client | Sources from all senders, including non-winners and displayable `STALE` records, may each contribute their own authorized information while eligible. |
| What recovers from lost packets? | Client housekeeping | The synchronization fallback can mark records `STALE`, sibling cleanup removes superseded stale records, and fallback cleanup may locally recompute a HUD winner slot. It never assigns an outline target. |
| Which marker supplies the outline? | Client, from the current server assignment or retained expiry history | Separate from HUD grouping, sources and local winner recomputation. See [Outline target](#outline-target-and-retained-last-winner). |

For example, Alice and Bob ping the same chest. The server announces Alice's
marker as the winner. If Alice's marker reaches its display deadline first
while Bob's remains visible and the server has not reassigned the winner, the
HUD can use Bob's marker as the primary. The chest does not gain an outline from
that HUD choice. Outline selection follows the server assignment and retained
expiry history below, not the HUD primary.

## Outline target and retained last winner

For each frozen target key, the client retains the ID most recently assigned as
the visible winner by the server. A later non-empty assignment replaces that ID.
An empty assignment retires the current assignment without erasing the
remembered ID. Deleting the remembered record from the client store clears its
history for that key. Accepting `EXPIRED` while retaining a custom-duration
record keeps that history.

An accepted same-connection presentation `RESET` retires the old view's current
assignment. If the remembered record is still stored, its history carries into
the new view. It needs a new assignment to supply an outline unless it already
carries, or later receives, an authoritative `EXPIRED` and remains visually
active. A non-empty assignment in the new view replaces the remembered ID.
Packets from the old view are rejected. A new session or store clear discards
all history.

Outline rendering consumes this projection. While the key's current
authoritative assignment yields a known, matching, visually active record, that
record is the outline target. A non-empty assignment that does not resolve that
way leaves the key with no outline target. The projection does not revert to an
earlier remembered ID. When the current assignment is empty, the remembered last
winner supplies the outline target only if it carries an authoritative `EXPIRED`
tombstone and remains within its local visual deadline. If the remembered record
is unknown, belongs to another key, is not authoritatively expired or is no
longer visually active, the key has no outline target. The projection never
substitutes another visually active same-target record, whether that record is a
`STALE` non-winner, a synchronized non-winner or a HUD presentation selection.
The HUD primary, group sources and local HUD winner recomputation are not outline
inputs.

Only the record selected here is the outline target.
[Outline rendering](../rendering/outline.md#common-entity-outlines) owns its
consumption.

## Temporary local winner

When fallback cleanup has to remove an announced winner, the client may locally
recompute the affected HUD winner slot among remaining visually active
same-target records. It consumes the authoritative ordering defined in
[ping winner](../authority/ping_winner.md) rather than restating its comparator.
This HUD-slot recomputation is packet-loss recovery only. It never supplies the
outline target. A later authoritative winner update replaces it. It does not
change the server rule.

## Local retention is not server cancellation authority

Fallback, stale visibility and a locally elapsed visual deadline are client
bookkeeping only. They do not grant cancellation authority or extend the
server-active lifetime. [Wheel interaction](../picking/wheel.md) owns the local
own-marker candidate rule and the local dismissal of an owner's own
authoritatively `EXPIRED` display. That dismissal removes only the client record
and asserts no server cancellation. Any dispatched removal request still passes
the server's active-status and ownership check under
[target validation](../authority/target_validation.md).
