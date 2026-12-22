# Domain, identity and authority

[Verification index](README.md) ·
[Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

| Verification surface | Representative checks |
| --- | --- |
| [Catalogs](../../architecture/identity/catalogs.md) and [target identity](../../architecture/identity/target_model.md) | `TargetTypeCatalogTest`, `PingTypeCatalogTest`, `TargetKeyTest` and `MarkerIdTest` cover headless catalog resolution, identity and codec behavior. `CapturedPingContextRayFlowTest` and `EntityBlockGeometrySourceRegistryTest` cover capture and resolver handoff seams. |
| [Winner selection](../../architecture/authority/ping_winner.md) and recipient state | `ServerMarkerStoreTest` drives the store's recipient-scoped winner, expiry and detached baseline-paging paths. |
| [Create adjudication](../../architecture/authority/target_validation.md) | `MarkerCreationServiceTest` exercises admission and reference cleanup after external materialization with headless callbacks and a reflective validator seam. A Log4j appender distinguishes quiet admission rejection from exceptional failures. |
| [Network ingress](../../architecture/network/protocol.md) | `PacketHandlerTest` checks corrupt decode, fallback failure and bounded side-specific diagnostics; `ModIdentityTest` pins registered IDs. `ForgeClientPacketDirectionTest` exercises the shared Forge receiver's direction and queued delivery. See also [preview wiring](presentation.md#target-content-preview). |
| [Server lifecycle](../../architecture/authority/marker_lifecycle.md) | `ServerCoreLifecycleTest` exercises the production stop and first-tick activation entry points with allocated server fixtures, including late stop after replacement and fresh state on restart. |

## Logical container identity and authority

`CompositeTargetIdentityTest` covers the distinction between physical hits and
[frozen grouped keys](../../architecture/identity/target_model.md#frozen-logical-block-groups)
across server selection, external refresh and client state. `DoubleChestCreationTest`
drives the production factory with headless world/chunk fixtures for both chest
kinds, including topology change, missing metadata and optional-dispatch gates.
`ClientPingRuntimeContentReceiptTest` exercises out-of-order tank winner delivery
and lost-removal recovery in the client runtime. See
[content receipt coverage](presentation.md#content-receipt-chat-and-pending-completion)
for its grouped property HUD and receipt cases.

See the separate checks for [logical wire keys](presentation.md#logical-target-wire-coverage),
[grouped quotas and read authority](inventory.md#logical-container-quotas-and-scan-sharing),
and NeoForge [Vault](integrations.md#vault-topology-grouping-and-presentation)
and [tank](integrations.md#fluid-tank-topology-grouping-and-presentation) topology.

## Client marker runtime coverage

For [client marker state](../../architecture/markers/client-state.md),
`ClientMarkerStoreTest` covers retained outline winners under reordered updates.
Its HUD cases compare the announced primary with the newest source, including
different authors, equal arrival ticks, opposite halves of a double chest and
distinct dimensions. They check that the immutable groups follow visual
deadlines, stale retention and removal without changing the winner slot.
`MarkerOverlayStateForgetTest` checks atomic batch removal of views and rows.
Forgetting a sibling marker that supplied the last property row invalidates the
previous inventory row allocation even when the primary view and inventory
data stay unchanged; a fresh allocation gives the inventory row the freed slot.

`ClientPingRuntimeTest` drives the real runtime and presentation session through
readiness, create dispatch and same-ID external-locator updates with headless
ports. `ClientBusinessDiagnosticsTest` uses recording logs and throwing
transport callbacks for create and inventory `SELECT`, including the receipt
and rate-limit behavior on failure.

Live multiplayer winner changes and equal-arrival ties still need verification.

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
range boundary and the next representable distance. See the
[validation outcomes](../../architecture/authority/target_validation.md#creation-time-validation-and-outcomes).

## Rate-policy courtesy behavior

`ClientRateLimitPolicyTest` covers fallback and policy replacement;
`ClientPingActionDispatcherTest` and `InventoryDispatchIntegrationTest` cover
the [create-only gate](../../architecture/config/rate-limit.md#create-only-dispatch-boundary)
and shared inventory allowance headlessly, including both dispatch orders.
`ClientPingRuntimeTest` carries the notice through the runtime, and
`MinecraftLocalErrorSinkTest` checks [cooldown feedback](../../UI/ping-feedback.md#courtesy-cooldown-notice)
and configured placement at the sink boundary. Isolated server-default
initialization is scoped under
[configuration verification](configuration-ui.md#configuration-recovery-and-selection-grammar).

## Frozen recipient authorization coverage

`FrozenGrantIsolationTest` covers detached per-recipient grants.
`FrozenPingCreationCutTest` exercises the production creation cut, including
opposite grants for same-type creates and a recipient not ready at create; the
permission-call check reaches wire projection, not the send loop.
`FrozenGrantDeliveryTest` drives production initial, baseline, refreshed and
cached send entry points headlessly. See the
[authorization contract](../../architecture/presentation/presentation_snapshot.md#frozen-recipient-content-authorization),
[client and wire checks](presentation.md#frozen-recipient-content-authorization-coverage)
and [fluid provider checks](inventory.md#frozen-recipient-authorization-and-fluid-provider-trust-coverage).
