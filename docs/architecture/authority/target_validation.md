# Target validation and rejection semantics

The server decides whether to accept a marker creation or removal and who
receives an accepted marker. Marker creation applies rate, channel, target, Ping
Type and property rules in the fixed order below. Only the first failing
creation gate supplies the rejection reason, and an accepted marker carries a
frozen recipient snapshot. Marker removal follows its own check: the request
must name an active marker owned by the requester.

Packet families, the request boundary and client packet acceptance belong to
[network protocol](../network/protocol.md). How clients present rejection
outcomes belongs to [ping feedback](../../UI/ping-feedback.md).
[Security](../security.md) owns trusted input derivation, and
[rate policy](../config/rate-limit.md) owns detailed rate accounting.

## Create adjudication order

Authoritative marker creation enters through two routes: the negotiated
presentation session's `CREATE` intent and the dedicated inventory session's
`SELECT` intent. Both enter the common authority adjudication below through the
network and session boundary owned by
[network protocol](../network/protocol.md#registered-ingress-and-current-effects).
The server repeats target classification from its own game state. It does not
trust client-supplied target validity or presentation or ownership data. The
same network protocol contract owns the request field boundary.

The effective first-return order after a structurally valid request is:

1. the configured server rate gate. An exceeded check returns `RATE_LIMITED`.
2. the sender's server-stored channel and the empty-channel `DISABLED` or
   `TEAM_ONLY` admission gate. A failure returns `CHANNEL_DISABLED`.
3. recipient snapshot construction from that stored channel and current server
   context.
4. creation argument checking and authoritative target and provider validation,
   including the validation-anchor range check.
5. initial authoritative Target Type classification and requested Ping Type
   membership.
6. for an explicit external target, provider materialization followed by the
   post-materialization reclassification and Ping Type check.
7. property-selection admission. A failure rolls back any external-target
   materialization and leaves the store untouched. Uploaded property selections
   are owned by
   [presentation snapshot](../presentation/presentation_snapshot.md#property-ping),
   and the dedicated inventory item choice by
   [inventory](../presentation/inventory.md#preview).
8. resolve the logical target key once from the final accepted target, after
   classification, Ping Type and property acceptance.
9. dedicated-adapter admission using that same frozen key.
10. marker-store creation with the accepted target and that key.

The production server creation path supplies metadata-only grouping. Ordinary
validation, including inventory `OPEN` and presentation preview validation, does
not run an additional grouping pass. Missing, unloaded or inconsistent group
metadata for an otherwise valid hit falls back to its physical key. It does not
reject an ordinary ping. If the resolver returns an incompatible key, creation is
rejected as a contract violation before dedicated admission or storage.
Dedicated inventory admission keeps its independent source and read gates.
Grouping cannot authorize contents or make an unavailable inventory readable.
[Target model](../identity/target_model.md#frozen-logical-block-groups) defines
the key shapes and topology ownership.

How the network boundary answers a structurally corrupt request is owned by
[network protocol](../network/protocol.md). No response is promised for it. The
rules below start at the delivered, structurally valid request. Target, range,
initial Target Type and initial Ping Type checks therefore do not run before the
channel gate or recipient snapshot. Once validation begins, target and range
validation precede the initial authoritative Target Type classification and Ping
Type check. Initial classification precedes any external-target materialization.
[Sable](../../integrations/sable.md#server-validation-and-materialization) owns
the later materialization transaction, the post-materialization reclassification,
cleanup and release rules. The first returning gate is the reported rejection.
No later reason is inferred.

[Rate policy](../config/rate-limit.md) owns rate accounting and the client-side
courtesy token bucket.

**Which rejection comes first?** Suppose a player pings an entity that dies
before the server receives the request. The request is well formed and the
server's default channel mode is `DISABLED`. In this mode, the
[channel check](#audience-snapshot-at-create) rejects an empty stored channel.

```mermaid
flowchart TD
    accTitle: Which rejection applies if the entity dies before the request arrives?
    accDescr: With the default channel mode set to DISABLED, the server checks the rate limit first and the stored channel second. It checks the entity only if both checks pass.

    rate{"Rate limit exceeded?"} -->|"Yes"| rateLimited["RATE_LIMITED"]
    rate -->|"No"| channel{"Stored channel empty?"}
    channel -->|"Yes"| channelDisabled["CHANNEL_DISABLED"]
    channel -->|"No"| snapshot["Build recipient snapshot"]
    snapshot --> target["Check the entity"]
    target --> targetGone["TARGET_GONE"]
```

The server reports only the first failure. Of these three responses, only
`TARGET_GONE` can trigger the client's
[invalid-target notice](../../UI/ping-feedback.md).

## Creation-time validation and outcomes

After the admission gates above pass, the server validates or derives:

- The request is sender-owned and uses the current server dimension.
- The target exists and has valid live entity, block or provider state.
- The eye-to-authoritative validation-anchor distance is within the configured
  server ping range.
- The Target Type is determined by rerunning the server resolver on the
  normalized target.
- The requested Ping Type exists and belongs to that Target Type.
- The server derives the authoritative target name, owner, arrival, lifetime
  and audience data.

Authoritative names follow [names and chat](../rendering/names_chat.md). Color is
derived from the accepted server Ping Type definition. Whole-entity
local-geometry captures remain whole-entity requests. The server validates the
entity and its authoritative whole-entity anchor. It does not replay the client's
ray or validate a local constituent. [Range](../picking/range.md#server-acceptance)
owns authoritative anchor definitions. Packet-supplied fields are limited by the
request boundary in [network protocol](../network/protocol.md).

| Target | Creation-time validity |
| --- | --- |
| Entity | Stable identity in the requester's current dimension, present and alive, and a usable finite authoritative whole-entity anchor within range. Movement and same-dimension teleport keep identity. |
| Block | Loaded position in the requester's current dimension, same block type, and block-center anchor within range. Same-type state and property changes are valid. |
| Location | Finite captured coordinates in the requester's current dimension and exact location anchor within range. |
| Explicit external target | Provider validates a normalized candidate and provider-derived validation anchor, then range checks that anchor. See [Sable's two-phase materialization](../../integrations/sable.md#server-validation-and-materialization) for the later committed target and anchor transaction. |

[Target identity](../identity/target_model.md) and
[names and chat](../rendering/names_chat.md) own ordinary post-commit entity and
block behavior, current block-state presentation, world and HUD dimension
filtering, and the external periodic refresh and invalidation exception.
[Sable](../../integrations/sable.md) details the external exception. These
post-commit behavior and presentation rules are not part of create-time
validation.

[Target identity](../identity/target_model.md) defines entity locator form and
server canonicalization, including the Experience Orb runtime-ID exception. The
server applies those locator rules during create-time validation.

A malformed block registry ID or invalid provider request is an invalid request
(`INVALID_REQUEST`). A gone, dead or cross-dimension entity, an unavailable exact
rotor logical frame or unusable projection, a missing or differently typed
block, or a temporarily unavailable external target is rejected as target-gone
(`TARGET_GONE`). An authoritative anchor outside the configured range is rejected
as out-of-range. Pure location validation does not replay the client ray and
adds no obstruction test.

For an explicit external target, nonallocating provider validation establishes a
provider-derived validation anchor for that range check. Initial classification
and Ping Type membership pass before provider materialization.
[Sable](../../integrations/sable.md#server-validation-and-materialization) owns
the later materialization and reclassification transaction, including Sable's
acquired tracking-reference release. That transaction adds no
post-materialization range check. [Range](../picking/range.md) owns the range rule
for the validation anchor.

When server player tracking is disabled, a player entity request is normalized
to a location at the player's authoritative current position.

## Removal and channel roles

A negotiated presentation `REMOVE` intent identifies its marker by `MarkerId`.
The server's marker store checks that the ID names an active marker and that
the marker's owner is the requester. An ID that names no active marker produces
`NOT_FOUND`, and a marker owned by another player produces `NOT_OWNER`. A valid
removal is synchronized. Stale or unauthorized requests are safely ignored or
rejected. Ordinary marker creation and removal are not OP-gated. The ownership
contract governs removal.

Channel updates, including policy updates, are not create-only operations.
[Network protocol](../network/protocol.md#route-effects-and-channel-establishment)
owns their route effect. The [rate limiter](../config/rate-limit.md) applies its
client courtesy gate only immediately before a marker-create dispatch.
Cancellation and expiry also drive [winner recomputation](ping_winner.md).

## Audience snapshot at create

The marker-create request does not authorize its channel or recipients. The
server uses the sender's stored channel and the current server channel mode. It
then snapshots a non-empty recipient list at creation. The sender is included in
every accepted snapshot. Other recipients are online players selected by the
table below. Target and range validation, Target Type classification and Ping
Type validation occur after the channel gate and snapshot. Rate enforcement
occurs before them.

For every online candidate, snapshot construction first requires exact equality
between the candidate's stored channel and the creator's stored channel. This
applies to empty channels too. Only after that equality check does an empty,
non-`GLOBAL` channel require the same-context predicate below. The creator is
added separately before this candidate loop and is retained once for every
accepted creation. The final snapshot de-duplicates the list.

| Sender's stored channel at create | Server channel mode | Creation gate | Audience snapshot |
| --- | --- | --- | --- |
| Non-empty channel `C` | `AUTO`, `DISABLED`, `GLOBAL`, or `TEAM_ONLY` | None from the default channel mode | Sender plus every online other player whose stored channel is exactly `C`. Team/context matching is not additionally applied. |
| Empty channel | `DISABLED` | Reject creation | No marker or audience is created. |
| Empty channel | `TEAM_ONLY` | Reject when the sender has no team context | When the sender has a context, include the sender plus online other players whose stored channel is also empty and who are in the same context. |
| Empty channel | `AUTO` | No team-context admission gate | Include the sender plus online other players whose stored channel is also empty and who are in the same context, including the precise no-context equivalence below. |
| Empty channel | `GLOBAL` | No team-context admission gate | Include the sender plus every online player whose stored channel is also empty. Team or context matching is not additionally applied. |

For empty-channel `AUTO` and permitted `TEAM_ONLY`, "same context" is defined
by vanilla scoreboard-team references. Equal references match, and two `null`
references also match. Thus, `NONE` versus `NONE` is equivalent for this
predicate when neither player has a scoreboard team. The `TEAM_ONLY` admission
gate identifies the sender's context as their vanilla scoreboard team or
`NONE`. `GLOBAL` and a non-empty channel do not consult this predicate.

The server assigns arrival and expiry state and synchronizes the accepted marker
as described by [marker lifecycle](marker_lifecycle.md). Channel switches and
team or group changes after creation do not rewrite its recipient snapshot.
Successful creation also freezes those recipients'
[content authorization](../presentation/presentation_snapshot.md#frozen-recipient-content-authorization).
Disconnect cleanup is the only audience mutation.
[Marker lifecycle](marker_lifecycle.md) owns it, and it does not recalculate
channel or team policy for remaining recipients.

Coverage and gaps for this contract are inventoried in
[testing and verification](../../testing/verification/identity-authority.md).
