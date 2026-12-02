# Domain, identity and authority

[Verification index and evidence rules](README.md) ·
[Pending manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| [Catalogs](../../architecture/identity/catalogs.md) and [target identity](../../architecture/identity/target_model.md) | `TargetTypeCatalogTest`, `PingTypeCatalogTest`, `TargetKeyTest` and `MarkerIdTest` locate headless catalog resolution, identity and codec coverage. `CapturedPingContextRayFlowTest` and `EntityBlockGeometrySourceRegistryTest` cover capture and resolver handoff seams. |
| [Winner selection](../../architecture/authority/ping_winner.md) and recipient state | `ServerMarkerStoreTest` drives the store's recipient-scoped winner, expiry and detached baseline-paging paths. |
| [Create adjudication](../../architecture/authority/target_validation.md) | `MarkerCreationServiceTest` exercises admission and reference cleanup after external materialization with headless callbacks and a reflective validator seam. A Log4j appender distinguishes quiet admission rejection from exceptional failures. |
| [Network ingress](../../architecture/network/protocol.md) | `PacketHandlerTest` checks corrupt decode, fallback failure and bounded side-specific diagnostics; `ModIdentityTest` pins registered IDs. Source inspection covers all three loader registrations, while `ForgeClientPacketDirectionTest` exercises the shared Forge receiver's direction and queued delivery. See also [preview wiring](presentation.md#target-content-preview). |
| [Server lifecycle](../../architecture/authority/marker_lifecycle.md) | `ServerCoreLifecycleTest` exercises the production stop and first-tick activation entry points with allocated server fixtures, including late stop after replacement and fresh state on restart. |

## Logical container identity and authority

`CompositeTargetIdentityTest` covers the distinction between physical hits and
[frozen grouped keys](../../architecture/identity/target_model.md#frozen-logical-block-groups)
across server selection, external refresh and client state. `DoubleChestCreationTest`
drives the production factory with headless world/chunk fixtures for both chest
kinds, including topology change, missing metadata and optional-dispatch gates.
`ClientPingRuntimeContentReceiptTest` exercises out-of-order tank winner delivery
and lost-removal recovery in the client runtime.

See the separate evidence for [logical wire keys](presentation.md#logical-target-wire-coverage),
[grouped quotas and read authority](inventory.md#logical-container-quotas-and-scan-sharing),
and NeoForge [Vault](integrations.md#vault-topology-grouping-and-presentation)
and [tank](integrations.md#fluid-tank-topology-grouping-and-presentation) topology.

## Client marker runtime coverage

For [client marker state](../../architecture/markers/client-state.md),
`ClientMarkerStoreTest` covers retained outline winners under reordered updates,
and `MarkerOverlayStateForgetTest` checks atomic batch removal at the render-view
list boundary.

`ClientPingRuntimeTest` drives the real runtime and presentation session through
readiness, create dispatch and same-ID external-locator updates with headless
ports; game-entry wiring is source-inspected. `ClientBusinessDiagnosticsTest`
uses recording logs and throwing transport callbacks for create and inventory
`SELECT`, including the receipt and rate-limit behavior on failure.

## Follow-server display and recovery time base

`ObservedServerClockTest` covers synthetic clock samples across rebaselining
and reset. `ClientMarkerFollowServerTest` and `ClientMarkerDisplayDurationTest`
exercise recovery versus a receipt-fixed display deadline;
`ClientPingRuntimeTest` exercises follow-server expiry dispatch. See the
[time-base contract](../../architecture/markers/client-state.md#synchronization-fallback-time-base)
and [interaction runtime coverage](interaction.md#native-client-interaction-runtime).

## Entity logical-frame validation

`MinecraftAuthoritativeTargetValidatorTest` drives the production validator
with deterministic frame resolution and allocated server/player/level fixtures.
It distinguishes ordinary anchors from logical frames and checks the exact
range boundary and the next representable distance. Non-finite and throwing
frame resolution and its ordering relative to the player-tracking gate are
source-inspected only. See the
[validation outcomes](../../architecture/authority/target_validation.md#creation-time-validation-and-outcomes).

## Rate-policy courtesy behavior

`ClientRateLimitPolicyTest` covers fallback and policy replacement;
`ClientPingActionDispatcherTest` and `InventoryDispatchIntegrationTest` cover
the [create-only gate](../../architecture/config/rate-limit.md#create-only-dispatch-boundary)
and shared inventory allowance headlessly, including both dispatch orders.
`ClientPingRuntimeTest` carries the notice through the runtime, and
`MinecraftLocalErrorSinkTest` checks [cooldown feedback](../../UI/ping-feedback.md#courtesy-cooldown-notice)
and configured placement at the sink boundary. No passing run is recorded here
for these courtesy cases. Isolated server-default initialization is scoped under
[configuration verification](configuration-ui.md#configuration-recovery-and-selection-grammar).

## Frozen recipient authorization coverage and live gaps

`FrozenGrantIsolationTest` covers detached per-recipient grants.
`FrozenPingCreationCutTest` exercises the production creation cut, including
opposite grants for same-type creates and a recipient not ready at create; the
permission-call check reaches wire projection, not the send loop.
`FrozenGrantDeliveryTest` drives production initial, baseline, refreshed and
cached send entry points headlessly. See the
[authorization contract](../../architecture/presentation/presentation_snapshot.md#frozen-recipient-content-authorization),
[client and wire evidence](presentation.md#frozen-recipient-content-authorization-coverage-and-live-gaps)
and [fluid provider evidence](inventory.md#frozen-recipient-authorization-and-fluid-provider-trust-coverage-and-live-gaps).

Live authority still needs creation and repair over a real connection for the
original audience, including delayed `HELLO` and actual disconnect, and a later
permission change with both an existing and a new Ping.

## Known automated gaps

- A running server and cross-loader connection exercising `ServerCore` ordering,
  channel/admission and grouped-marker lifecycle together, including external
  reference cleanup and heap retention across server replacement.
- Independent diagnostic fixtures for `ServerCore` and the game-backed
  chat-display, template-lookup and selector catch paths in `ClientPingRuntime`;
  headless admission, dispatcher and pending composition do not reach them.
- Full runtime housekeeping from natural expiry through eviction of the marker
  and presentation values to rejection of a late same-ID create.
- Exercise the live clock Mixin with vanilla time packets, `/tick rate` changes,
  pause and connection timing. See [rendering](rendering.md) for the separate
  frame evidence needed for marker-state transitions.
- Exercise server logical-frame validation with installed Sable and Aeronautics,
  and client external-locator refresh in a live world.
- Apply synchronized rate policy on reconnect and effective live configuration
  changes, verify publication and dedicated-server initialization, and test
  server sanitization of negative policy values and in-game cooldown feedback.
