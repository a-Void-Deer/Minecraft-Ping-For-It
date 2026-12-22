# Capture range and authoritative acceptance

The client decides how far to look for a target. The server separately checks
whether that target is close enough to ping. A client hit can be too far away
for the server to accept, and a longer server range cannot extend a client ray.

## Fields and ownership

| Field / value | Sampling and owner |
| --- | --- |
| Client `pingDistance` | Read once at capture start for the hold. Local only. |
| Client `raycastDistance` | Read at the same time. Caps the native vanilla and Create trace. |
| Effective native trace distance | `min(raycastDistance, pingDistance)` bounds the ordinary world and entity trace, including Create refinement. |
| Precise live cast segment | [Precise](capture.md#precise-live-candidate-capture) periodically samples the current camera ray but keeps the hold's range settings. |
| Distant Horizons trace range | Fixed integration range after a native miss, independent of both client distance fields. |
| Server `pingDistance` | Set when the server constructs each authoritative validator. Not sent to clients as a capture setting. |

The two `pingDistance` fields belong to separate configurations. Changing
the client value in code or in the UI does not update the server. See
[client configuration](../../config/client.md) for both local fields.

## Capture pipeline application

1. **At ordinary capture start**, take the press ray and read both client
   fields once. Limit the native segment to
   `min(hidden raycastDistance, client pingDistance)`. The endpoint in final
   world coordinates must stay within that distance even with a non-unit
   view vector or coordinate rounding. This also applies when ordinary or
   Precise capture uses the endpoint as a fallback Location.
2. **Trace blocks, fluids and entities** on that segment. If Create claims
   an entity, it receives the same segment in the common raycast request.
   It transforms the segment into local space and scans its frozen shapes
   without using Create's interaction picker or adding a separate range.
3. **Follow the native result.** A block hit can go to Sable. A miss can go
   to Distant Horizons. [Precise supplements](#selector-candidate-supplements)
   use a separate live ray, not a longer ordinary segment.

**Sable** receives the native block hit and the same segment endpoints. The
transformed point must project onto that segment, allowing only Sable's small
projection epsilon. Finding transformed blocks behind obstructions requires
a separate [supplement](#selector-candidate-supplements).

**[Distant Horizons](../../integrations/distant-horizons.md)** can supply a
distant hit asynchronously. It uses the frozen press ray for ordinary capture
and the live ray of each Precise cast for Location. Both traces use the
integration's fixed range independently of the two client fields. If there is no hit for the
captured world, [capture](capture.md) keeps the native miss. Distant hits still
face the server range check.

**[Long-press compatibility](../input/long-press-compatibility.md)** retains
a ray rather than a target for rapid clicks and deferred presses. Both paths
read the range fields when the new baseline starts capture, not when a
deferred press first arrives.

## Selector candidate supplements

While Precise is active, each live cast can find surfaces behind obstructions
up to the **client `pingDistance`** frozen for the hold. This can reach past
the native cap. It does not extend, replace or resample the original press
segment, which remains bounded by `min(raycastDistance, pingDistance)`.

Each supplement uses the hold's [selection policy](selection_policy.md#raycast-use-and-blacklist-boundary).
[Sable's search for transformed blocks behind obstructions](../../integrations/sable.md#supplemental-transformed-behind-discovery)
shares the live ray and the same client `pingDistance` bound. The supplement
neither starts nor changes the separate Distant Horizons trace for Location.
See [Precise live candidate capture](capture.md#precise-live-candidate-capture)
for that trace, pending refreshes and leaf availability after a missing,
incomplete or failed result. The server still checks supplemental targets.

## Server acceptance

For every create request, the server measures from the requesting player's
current eye position to the authoritative world anchor. It rejects a squared
distance **strictly greater** than its own `pingDistance` squared as
`OUT_OF_RANGE`. Equality passes the range check.

- For an ordinary entity, use its live base position in the requester's world.
  A nearby surface on a large Create contraption can therefore be selectable
  even when the whole entity's anchor is too far away.
- For an exact retained rotor, project the native base position through the
  copied logical parent frame. The projection must be finite. Never substitute
  raw plot coordinates. See [target validation](../authority/target_validation.md#creation-time-validation-and-outcomes)
  for projection failures.
- Use the block center for a block, the exact point for a location and the
  provider's anchor for an external target.

For Sable, validation supplies a normalized candidate and match context
without allocating a target. The server checks the **validation anchor**
from the logical pose. Later materialization can replace the target and
anchor with committed values. The server does not check range a second time
on that replacement anchor. See [Sable server validation and materialization](../../integrations/sable.md#server-validation-and-materialization)
for the two phases and release handling.

Identity, current dimension, live state and classification are separate
checks. The server does not replay the client ray or infer validity from the
client's range. A local surface hit never replaces the whole entity's anchor.
See [target validation](../authority/target_validation.md) for the admission and
ordinary lifecycle contract.

## Integration matrix

| Route | Client segment / input | Range source | Result before authority |
| --- | --- | --- | --- |
| Vanilla blocks, fluids, entities | Frozen finite press segment | `min(client raycastDistance, client pingDistance)` | Native hit or location miss |
| Selector candidate supplements | Current camera ray while Precise is active, including behind obstructions | Client `pingDistance` frozen for the hold | Nearest certified candidate per type or an incomplete or unavailable result. See [Precise live candidate capture](capture.md#precise-live-candidate-capture). |
| Sable transformed-behind supplement | Live ray through the provider's local sublevel | Client `pingDistance` frozen for the hold | Provider candidate only after a complete local trace. Otherwise incomplete or unavailable. |
| Create contraption local shapes | Ordinary segment transformed locally or live Precise ray | Native segment for ordinary capture, held range for Precise. No Create picker range. | Exact hit on the whole entity. No coarse AABB fallback on miss, unavailability or failure. |
| Aeronautics normal/gyro rotor local shapes | Ordinary segment or live Precise ray against native shapes from the captured rotor view | No separate rotor range | Exact hit on the whole entity. No coarse AABB fallback on miss, unavailability or failure. |
| Sable external candidate (ordinary projection) | Native block hit with frozen segment endpoints | Point must project onto the native segment | External candidate after provider checks, otherwise projected location or vanilla fallback. |
| Distant Horizons | Press ray after a native miss or live ray for Precise Location | Fixed API range independent of both client fields | Distant block hit or native miss location. |
| Server validator | Current player eye and authoritative world anchor | Server `pingDistance` | Pass or `OUT_OF_RANGE`. Use the projected rotor base or the provider's validation anchor before materialization where applicable. |

## Evidence and remaining verification

Automated coverage and remaining end-to-end scenarios are owned by
[verification](../../testing/verification/interaction.md#capture-and-acceptance-range).
