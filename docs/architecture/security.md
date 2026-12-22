# Authority, failure isolation and diagnostics

## Trust boundaries

The authenticated connection tells the server **who** sent a request. It does
not establish that the request is valid. The server treats presentation
`CREATE` and `REMOVE` messages and all dedicated inventory requests as untrusted.
It uses its own state to decide whether to create or remove a marker.

The [network protocol](network/protocol.md) defines what the client can send.
When [validating a target](authority/target_validation.md), the server
distinguishes the player's choice from the facts it must establish:

- **Audience.** `UpdateChannelC2SPacket` asks the server to change the
  authenticated sender's [stored channel](network/protocol.md#route-effects-and-channel-establishment).
  A create request cannot specify its own channel or audience.
- **Properties.** [Presentation snapshot](presentation/presentation_snapshot.md)
  values come from server-side capture. For an accepted selection the server
  recaptures the properties rather than trusting the client's observations.
- **Inventory.** The client selects an entry by reference. The server looks up
  the [inventory entry](presentation/inventory.md) it retained to determine
  the target and count.
- **Entities.** The server checks the identity and anchor of the whole entity.
  [Entity-local geometry](picking/local_geometry.md#frozen-metadata-and-whole-entity-identity)
  describes the client's capture. The server does not replay the client's ray.
- **External blocks.** An opaque locator identifies a candidate. The provider
  must validate and materialize that candidate before it has a committed
  identity. See [Sable](../integrations/sable.md).

## Server configuration update enforcement

Reading a configuration snapshot or a presentation policy rule view does not
grant permission to edit it. Neither an edit hint from the client nor a request
identifier is a credential.

Before applying a [configuration update](config/changing-server-config.md) or
changing a [presentation policy rule](presentation/presentation_snapshot.md),
the server identifies the requester and rechecks their current
[editing permission](authority/server-config.md) against trusted server state.
Corrupt, invalid or unauthorized requests leave configuration state unchanged.

## Rate and malformed-state handling

The server enforces the send rate even if the client skips its courtesy check.
The client uses a synchronized copy of the policy only to decide whether to
send. If a policy packet is corrupt, the client keeps its previous policy.
See [rate policy](config/rate-limit.md) for synchronization and how each side
handles zero and negative values.

A corrupt packet need not produce a rejection response. When the server
rejects `CREATE` or `REMOVE`, the [ping feedback rules](../UI/ping-feedback.md)
determine whether the client shows the invalid-target error, logs the outcome
only for debugging or stays silent.

## Isolation and resource lifetime

The mod checks for optional integrations and loads them lazily or through
reflection so that a linkage failure does not break unrelated pings. Render
registries use immutable snapshots and retain registration handles that are
safe to close more than once. See [outline rendering](rendering/outline.md#common-entity-outlines)
for how each pass isolates render state and [Create/Flywheel](../integrations/create.md#createflywheel-entity-block-geometry)
for access to live visual handles.

Recovery depends on what the failed operation could have changed:

- **Trying a geometry source.** Only `Exception`, `LinkageError` and
  `AssertionError` are recoverable in the shared source attempt. Fatal JVM or
  resource errors propagate. If the source emitted some geometry before a
  recoverable failure, follow the [source outcome contract](geometry/geometry_sources.md)
  to avoid drawing it twice. This exception list does not apply generally to
  optional integrations or registries.
- **Preparing the UI or looking up a resource.** The client can isolate a
  recoverable failure if it can discard the affected work or use a known
  fallback. A failed preparation must not publish stale or partially prepared UI.
- **Drawing or publishing resources.** If a failure may leave shared buffers,
  Minecraft's rendering state or resource publication inconsistent, the
  renderer must clean up and propagate the failure under the
  [single-report rule](logging.md#profiles-and-disclosure). Restoring a local
  pose alone does not establish that drawing can continue.

The client and server follow [different recovery rules for invalid files](config/revisioning.md#invalid-file-recovery-differs-by-config-type)
when loading configuration.

## Diagnostic detail and user feedback

A more detailed [logging profile](logging.md) changes what a report may
disclose. It does not authorize a source read, let the operation catch
more failures or change what the player sees.

Server rate-limit rejections and integration failures must not trigger a toast
or action-bar message. If the client's courtesy check blocks an ordinary
create before dispatch, the client can show a separate
[local cooldown notice](../UI/ping-feedback.md#courtesy-cooldown-notice) in
the action bar or chat, or hide it. That preference does not affect the
[inventory tracking failure message](../UI/ping-feedback.md#inventory-tracking-creation-failure).

See [ping feedback](../UI/ping-feedback.md) for the required local invalid-target
chat message and its color.

These rules do not establish that a security audit has been completed. See
[verification](../testing/verification/README.md) for coverage limitations.
