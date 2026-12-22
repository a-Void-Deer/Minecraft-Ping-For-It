# Shared-source verification

[Verification index](README.md) ·
[Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

## Shared source identity and capture results

These model tests inspect [capture results](../../architecture/presentation/shared_sources.md#capture-results)
without reading a world.

| Test | Inputs and assertions |
| --- | --- |
| `SourceKeyCaptureResultTest` | Changing the read scope changes the source key. Copies of snapshots and keyed fragments stay immutable. A missing key differs from an observed zero, and an empty snapshot differs from an absent payload. |
| `OpaqueKeyedPayloadTest` | An integer beyond double precision survives the domain codec. Mutating input or output bytes cannot change the stored value. Only matching, tagged inventory values qualify for the larger page allowance. An inventory codec ID alone does not widen an ordinary page. |

## Shared source access contract

`SourceAccessTest` uses a fake source. If the budget is insufficient, opening
the source is deferred without a read. After one complete, non-atomic result,
a deferred step adds no read. Closing the handle twice releases it once.
The test compares a one-shot source with a stable version against a resumable
source with a stable cursor but no stable version. See the
[access contract](../../architecture/presentation/shared_sources.md#source-access).

For production paths, see the [inventory wrapper](inventory.md#inventory-preview-and-tracking-foundation),
the [segmented Vault provider on the legacy path](inventory.md#logical-container-quotas-and-scan-sharing)
and [certified sharing across owners and faces](inventory.md#certified-tracking-pool-and-publication-coverage).

## Shared source sync publication contract

The [publication contract](../../architecture/presentation/shared_sources.md#sync-publication)
separates accepting work from delivering it.

| Test | Observable result |
| --- | --- |
| `SyncPublisherTest` | A fake publisher projects values per consumer. Omitted keys stay unchanged. Cancelling or rebasing one consumer leaves the other intact. Budget deferral publishes nothing, while an unavailable source produces a control without data. |
| `CutWorkReuseTest` | Two projections can reuse a detached encoded fragment without exposing mutable bytes. A [registered inventory page](inventory.md#immutable-publication-work-reuse-verification) fits at the bound and fails one entry over it. |
| `InventoryPublicationIntegrationTest` | The production publisher passes packet objects to a recording transport. The fixture encodes and decodes each packet with the production codec before client processing. It compares completion and uncertainty for different kinds of scan evidence. |

Neither the fake publisher nor the recording transport demonstrates delivery
over a live connection.

## Shared source cost ledger

| Test | Inputs and assertions |
| --- | --- |
| `CostLedgerTest` | If a request exceeds one counter's limit, all counters stay unchanged. Committing a reservation charges measured use in each unit. |
| `RetainedMemoryLedgerTest` | A shared object incurs one charge, plus a separate charge for each recipient cursor. Lowering the cap preserves outstanding charges. Closing the ticket releases retained bytes. |
| `LedgerTicketTest` | If a later ledger defers or throws, earlier grants are released and subsequent attempts do not run. Cleanup failures do not replace the original exception. |

These are pure JVM checks of [cost accounting](../../architecture/presentation/shared_sources.md#cost-accounting).
`InventorySourceSnapshotTest` and `InventoryRuntimeTest` follow reservations
through capture, refusal and retry. `CreateVaultInventoryAccessTest` checks
which member and content reads the Vault wrapper reaches after each gate.

For [budget delays](../../architecture/presentation/shared_sources.md#budget-delay-monitoring),
the fixtures observe different stages:

| Test | Observation |
| --- | --- |
| `BudgetDelayMonitorTest` | Repeated observations in one server tick cannot advance a delay streak. Failed delivery does not consume the notice cooldown. |
| `BudgetDelayMonitoringTest` | A test appender records production summaries for consecutive closed cycles. Recipient fixtures distinguish eligibility from successful delivery. |
| `InventoryBudgetDelayStateTest` | A monitor failure produces a diagnostic self-fault, not a business handoff warning. It does not erase the delay reason. |
| `InventoryBudgetDelayIntegrationTest` | Recording sinks follow delays from physical reads through publication and control. Across multiple accounting periods, only server ticks advance the delay toward a notice. |

See also [presentation sampling](presentation.md#presentation-snapshot-negotiation-policy-and-adapters)
and [property preview](presentation.md#target-content-preview).

## Certified pool delay diagnostics

`InventoryPooledChestRuntimeTest` runs the production chest runtime and monitor
headlessly. It compares summaries after the accounting cycle closes.

- If the first page is refused, there is no prefix to replay. After a later
  refusal, retry can resume from the paid prefix.
- If work runs out before the getter, the ledger still charges validation of
  the association but records no physical slot read.
- Replaying a paid journal needs no physical allowance and produces no budget
  warning.
