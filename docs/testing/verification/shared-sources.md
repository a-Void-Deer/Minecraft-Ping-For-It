# Shared-source verification

[Verification index](README.md) ·
[Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

## Shared source identity and capture results

`SourceKeyCaptureResultTest` locates the pure-model checks for read-scope
identity and detached results, including missing versus observed zero.
`OpaqueKeyedPayloadTest` covers the opaque-payload boundary, including exact
integer precision and the separate ordinary and typed inventory page allowances.
See the [capture result contract](../../architecture/presentation/shared_sources.md#capture-results).

## Shared source access contract

`SourceAccessTest` drives a fake source through open, step and close, including
budget refusal before a read and separate one-shot, cursor and version
capabilities. See the [access contract](../../architecture/presentation/shared_sources.md#source-access).
The [inventory foundation](inventory.md#inventory-preview-and-tracking-foundation)
covers the production wrapper; the [Vault sharing cases](inventory.md#logical-container-quotas-and-scan-sharing)
compose the legacy path with a segmented provider; and certified-pool fixtures
exercise cross-owner and cross-face reuse in the
[composed partition matrix](inventory.md#certified-tracking-pool-and-publication-coverage).

## Shared source sync publication contract

`SyncPublisherTest` checks per-consumer projection, rebase and deferral with a
fake publisher, not a transport or production implementer. `CutWorkReuseTest`
adds the [registered encoded-page case](inventory.md#immutable-publication-work-reuse-verification);
`InventoryPublicationIntegrationTest` drives the production publisher with real
encoded frames and a recording transport. See the
[publication contract](../../architecture/presentation/shared_sources.md#sync-publication).

## Shared source cost ledger

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| [Ledger admission](../../architecture/presentation/shared_sources.md#cost-accounting) | `CostLedgerTest`, `RetainedMemoryLedgerTest` and `LedgerTicketTest` locate pure-JVM counter, retained-memory and combined-admission checks, including shared charge and exceptional cleanup. |
| Production accounting | `InventorySourceSnapshotTest`, `InventoryRuntimeTest` and `CreateVaultInventoryAccessTest` exercise allocation and capture across snapshot, runtime and Vault-wrapper fixtures. |
| [Delay monitoring](../../architecture/presentation/shared_sources.md#budget-delay-monitoring) | `BudgetDelayMonitorTest` isolates timing and notice eligibility; `BudgetDelayMonitoringTest` checks production closed-cycle summaries with a test appender. `InventoryBudgetDelayStateTest` distinguishes a monitoring self-fault from a failed business handoff. |
| Production delay producers | `InventoryBudgetDelayIntegrationTest` exercises physical capture through publication/control with recording sinks, including server-tick qualification across multiple accounting periods. See also [presentation sampling](presentation.md#presentation-snapshot-negotiation-policy-and-adapters) and [property preview](presentation.md#target-content-preview). |

## Certified pool delay diagnostics

`InventoryPooledChestRuntimeTest` pairs the production chest runtime with the
monitor in a headless fixture. Closed-cycle summaries distinguish refusal
before a first page, refusal after retained work and already-paid journal
replay. The pre-getter case pays association validation without issuing a
physical slot read. Wider scenarios are in the
[certified-pool inventory](inventory.md#certified-tracking-pool-and-publication-coverage).
