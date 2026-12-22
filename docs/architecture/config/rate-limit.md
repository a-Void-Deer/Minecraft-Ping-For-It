# Send-rate policy and client courtesy gate

The server and client share a send-rate policy. The server publishes the
effective `rateLimit` and `msToRegenerate` values and enforces the per-player
create limit. The client applies a courtesy gate only to create dispatch.
Zero in either field disables the client gate, but only a zero `rateLimit`
bypasses the server check. The server normalizes negative values from the
configuration file before publication. If a policy packet is corrupt or
contains a negative value, the client ignores it and keeps its current policy.

See [server configuration](../../config/server.md) for the persisted fields and
[target validation](../authority/target_validation.md) for when the server
reports `RATE_LIMITED`. [Security](../security.md) explains what the server
can trust and report. [Ping feedback](../../UI/ping-feedback.md) describes
what the player sees. For marker lifetime rather than send frequency, see
[marker lifecycle](../authority/marker_lifecycle.md).

## Policy synchronization and effective values

The rate-policy payload contains exactly `rateLimit` and `msToRegenerate`. The
server synchronizes their effective values to clients on reconnect or channel
update and whenever effective configuration changes. A reconnect-only cache is
insufficient. The two fields are server-authoritative: persisted server values
are validated and normalized before publication. A persisted negative
`rateLimit` is normalized to the disabled/zero policy before publication. A
persisted negative `msToRegenerate` is replaced by the valid server
configuration interval before publication. Neither negative value is sent as a
client policy. [Configuration revisioning](revisioning.md) owns persistence and
recovery policy. This contract does not restate fallback constants.

A client accepts a synchronized policy only when it is a safe policy value. A
corrupt or negative synchronized packet is ignored, retaining the current
policy. An equal policy is a no-op. Initial state and connection reset use the
transport's default fallback policy. An accepted synchronized value replaces it
for that connection. The fallback is not independently client-configurable.

Applying a synchronized policy at runtime changes the effective limit and
regeneration interval while preserving the limiter's existing history. An
already-consumed allowance is not replayed, dropped, or reset by the policy
update.

## Boundary-specific zero handling

- On the server, a zero `rateLimit` bypasses the server-side rate check.
- With a positive server `rateLimit`, a zero `msToRegenerate` is still passed
  through the existing server limiter. It is not an unconditional server-side
  unlimited guarantee, because the limiter still evaluates wall-clock time and
  a wall-clock rollback can cause a rejection.
- On the client, the courtesy gate is disabled when either synchronized value
  is zero. The local gate therefore permits the committed create rather than
  rejecting it.

## Server enforcement and client courtesy

For a positive effective `rateLimit`, the server independently enforces the
limit for every client, including modified clients that skip the courtesy gate.
The client mirror is not an authority or trust boundary. The server limiter is
per-player and is reached before the channel, recipient, target, range,
classification, or Ping Type stages. Its admission ordering and rejection
reporting are owned by [target validation](../authority/target_validation.md).
A permitted or exceeded check is not rolled back by a later rejection.

`syncDuration` is not a rate-policy field and does not feed the courtesy token
bucket. Its persisted catalogue entry is
[server configuration](../../config/server.md), and its lifetime behavior is
owned by [marker lifecycle](../authority/marker_lifecycle.md).

## Create-only dispatch boundary

The client applies the synchronized policy through a token-bucket courtesy gate
only to `MarkerCreate` dispatch, immediately before sending it. If the gate
rejects a committed create:

- drop it
- do not queue it for later
- do not send it
- do not record it as dispatched.

The separate pending-capture input sequence is defined in
[long-press compatibility](../input/long-press-compatibility.md).

## Feedback and evidence

Diagnostic reporting is owned by [diagnostics and logging](../logging.md). The
rate/integration user-feedback boundary is owned by [security](../security.md).
Client processing of rejection responses and the local invalid-target
presentation are owned by
[ping feedback](../../UI/ping-feedback.md). Rejection outcomes are owned by
[target validation](../authority/target_validation.md).

Automated evidence and remaining reconnect, live-update, and sanitization
coverage gaps are maintained centrally in
[verification](../../testing/verification/identity-authority.md#rate-policy-courtesy-behavior).
This contract describes required behavior rather than evidence that those
integration paths have been exercised.
