# Inventory verification

Use this index to locate automated evidence and its limits for inventory Preview,
Tracking and performance monitoring. The [verification guide](README.md) defines
evidence scope; [build checks](build-checks.md) records execution, and the
[manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)
routes live checks. Product behavior belongs to the
[inventory contract](../../architecture/presentation/inventory.md).

| Looking for | Evidence |
| --- | --- |
| Fluid lanes, native amounts and provider boundaries | [Fluid inventory](#fluid-inventory-coverage) |
| Core sessions, snapshots, codecs and diagnostics | [Preview and Tracking foundation](#inventory-preview-and-tracking-foundation), [patch-only identity and display](#patch-only-identity-and-display-coverage-and-live-gaps) |
| Native sweeps, logical quotas and pooled reuse | [Native sweeps](#native-incremental-sweep-coverage), [logical containers](#logical-container-quotas-and-scan-sharing), [certified pools](#certified-tracking-pool-and-publication-coverage) |
| Selection, receipts, authorization and repair | [Preview-seeded Tracking](#preview-seeded-tracking-coverage), [frozen authorization](#frozen-recipient-authorization-and-fluid-provider-trust-coverage-and-live-gaps), [resynchronization and budgets](#resynchronization-and-budget-policy-verification), [Preview retry and feedback](#current-preview-retry-typed-outcome-and-tracking-feedback-coverage) |
| Work, allocation, telemetry and HUD | [Vault performance](#vault-tracking-performance-evidence), [monitor and HUD](#performance-monitoring-coverage-and-production-evidence), [pending production checks](#pending-production-test-matrix) |
| Remaining evidence across subsystems | [Known automated gaps](#known-automated-gaps) |

Selector [list gestures](interaction.md#inventory-list-gestures-and-navigation),
[stay-open submission](interaction.md#double-click-danger-and-inventory-stay-open)
and [overlay paint](rendering.md#selector-overlay-layout-and-frame-rendering)
have separate evidence.

## Fluid inventory coverage

Contract routes: [resource lanes](../../architecture/presentation/inventory.md#resource-lanes-and-scope),
[fluid identity and quantity](../../architecture/presentation/inventory.md#fluid-variants-and-quantities),
[operation accounting](../../architecture/presentation/shared_sources.md#cost-accounting),
[Create tanks](../../integrations/create.md#fluid-tank-inventory-provider) and
[Sable transitions](../../integrations/sable.md#fluid-sub-level-transition).
The [supplemental native-classpath record](build-checks.md#supplemental-native-classpath-verification)
identifies the loader inputs used to exercise cases skipped by ordinary test tasks.

| Boundary | Automated locators and evidence |
| --- | --- |
| Identity, amount and wire | `InventoryResourceFoundationTest`, `InventoryFluidCodecTest`, `InventoryFluidFreezerTest`, `InventoryFluidDisplayCodecTest`, `InventoryV2LaneTest`: lane and registry identity, checked long amounts above double precision, strict schema boundaries, and independent identity/display refusal. |
| Shared request and lane isolation | `InventoryResourceLanesTest`, `InventoryResourcePublisherTest`, `ClientInventoryLanesTest`: independent lane grants, baselines, completion and repair; one lane can fail while its sibling stays usable. |
| Runtime, admission and retry | `InventoryFluidRuntimeTest`, `FluidPortLifecycleTest`, `InventoryFluidAdmissionTest`, `InventoryValidationAdmissionTest`, `InventoryFluidPreparationRetryTest`: paid failed visits, retained rounds, bounded work and close order. Fabric's `FluidIdentityAdmissionScalingTest` tests the common source through the indexed adapter: a 2,048-address sweep under defaults, progress at the legal maximum, and callback-time budget or root replacement before a getter. [Admission execution](build-checks.md#inventory-initial-admission-and-terminal-reset-final-verification). |
| Weak evidence and provider replacement | `FluidAddressWitnessTest`, `InventoryFluidScopeFramesTest`, `InventoryFluidServerContextTest`, `PlatformFluidServiceTest`, `InventoryFluidLoaderIntegrationTest`: hostile native callbacks, deterministic reference clearing, equal-layout replacement and fresh recovery. See [weak historical evidence](../../architecture/presentation/shared_sources.md#weak-historical-identity-evidence); live GC is pending. |
| Create and Sable | `CreateFluidTankArchiveTest`, `CreateFluidTankMetadataTest`, `CreateFluidTankAccessTest` exercise the archive gate, route/controller/member authority and topology replacement. The exact-limit 1,024-member shape is arithmetic; 288-member and adjacent member-limit cases are headless. `ExternalBlockMembershipTest`, `SablePhysicalMembershipTest` and `InventoryFluidWorldTest` distinguish a scope-only transition from changes that also invalidate identity or layout. |
| Client projection | `ClientFluidDisplayTest`, `InventoryQuantityFormatTest`, `InventoryListModelTest`: display fallback, checked amounts and exact/approximate text. See [base-fluid icons](rendering.md#base-fluid-icon-presentation), [native fluid presentation](integrations.md#native-fluid-presentation) and [creation receipt and chat](presentation.md#immediate-inventory-creation-snapshot-coverage). |

`InventoryFluidReadOperationTest` exercises the single-use read boundary,
including out-of-order, reentrant and post-close calls. NeoForge's
`InventoryFluidCoordinatedSourceTest` composes the guarded ordinary route with
the common source and capability adapter, with the standalone external/Sable
route as a control. [Negative controls](build-checks.md#verification-negative-controls)
scope the exercised regressions.

`CreateFluidTankValidationPerformanceTest` supplies deterministic headless
operation counts; it uses the real tank algorithm and capability discovery over
recording world/authority inputs. For the 288- and 1,024-member provider-only
observe fixtures, context/member/authority counts fall from 99,168 to 47,280
and from 352,352 to 167,984, respectively. The composed guarded-source comparison
counts 4 → 3 current passes and 315 → 237 binds; first-Preview source constructions
fall from two to one in the backend fixture. The provider-only rows exclude the
common guard. These are work counts with one content getter in the observe and
consume controls; live 288-member cadence, latency, allocation and TPS remain
pending.

### Native fluid boundary regressions

`InventoryFluidCodecTest`, `InventoryNativeFluidBoundaryTest` and
`InventoryFluidWorldTest` distinguish definition count from encoding count,
exercise refusal within a paid page, and defer final validation while retaining
the cursor. `FluidDescriptionsTest` and `ClientFluidDisplayTest` exercise bounded
detached names, native initialization refusal and fallback. `FluidPresentationClassSafetyTest`
checks the client-free classpath; `InventoryFluidRegistryLookupTest`,
`FluidRegistryClassSafetyTest`, `PlatformFluidRegistryServiceTest` and
`NativeFluidRegistryFreezerTest` locate registry lookup and patched-first Forge
evidence. See the [native boundary run](build-checks.md#native-fluid-boundary-and-presentation-verification)
and [supplemental native classpath](build-checks.md#supplemental-native-classpath-verification).
Dedicated-server startup and real FML remain live checks.

### Production lane policy and native amount regressions

The [lane-policy and native-amount record](build-checks.md#lane-policy-native-amount-and-icon-opacity-verification)
includes historical **dynamic** permission cases for `InventoryProductionPolicyTest`,
`InventoryResourceLanesTest` and `InventorySyncPublisherTest`, including deferred
policy handoff and sibling-lane continuity. Use [frozen authorization coverage](#frozen-recipient-authorization-and-fluid-provider-trust-coverage-and-live-gaps)
for the later create-time boundary.

Forge and NeoForge `NativeFluidAmountTest` drive real native stacks through the
handler adapters with fixture identity bytes and world bindings. They distinguish
a retained negative amount from native parse-to-empty behavior; failure keeps the
last complete quantity separate from a valid zero. Forge uses the patched-first
classpath. Full native identity-codec composition and installed play remain
separate checks.

## Inventory preview and tracking foundation

These headless model and production-path tests use bootstrapped block entities,
recording providers or encoded frames and a recording transport. Explicit
snapshot atomicity is exercised on the snapshot-capable branch; see
[native sweeps](#native-incremental-sweep-coverage) for traversals across ticks.

| Boundary | Automated locators |
| --- | --- |
| Wire and envelope | `InventoryC2SPacketTest`, `InventoryS2CPacketTest`, `InventoryStrictDecodeTest`, `InventoryDomainCodecTest`, `InventoryChecksumsTest`, `InventoryWireWindowTest`: `OPEN` target/face, display/frame admission, atomic encode failure, malformed input, status and version fences. [Network contract](../../architecture/network/protocol.md#inventory-previewtracking-route-inventory-v2). |
| Dedicated delivery | `InventoryPresentationTest`, `DedicatedDeliveryBoundaryTest`, `ClientDedicatedDeliveryTest`: negotiation and policy visibility with inventory kept on its own delivery route. `InventoryItemPingTypesTest` exercises tag-gated item actions. |
| Session and runtime | `InventoryBackendLifecycleTest`, `InventoryBackendTest`, `InventoryRuntimeTest`: request and epoch isolation, sharing and separation, memory refusal/resume, paid work across close/reopen, and evidence handoff. |
| Snapshot-capable capture | `InventorySourceSnapshotTest`, `InventoryObservationSnapshotTest`, `InventoryNbtSnapshotTest`, `InventorySnapshotLayoutTest`, `InventoryMinecraftSourcesTest`, `InventoryMinecraftSnapshotCaptureTest`: detached capture, schema and member bounds, topology/revocation, refusal cleanup and snapshot/live route separation. Native fixtures include a single chest and both double-chest members. |
| External and platform source gates | `SableInventorySourceTest`, `SableInventoryHandoffTest`, `CreateVaultInventoryAccessTest`, `CreateVaultSourceWrapperTest`, `PlatformInventoryServiceContractTest`, `PlatformInventoryMemberGateTest`, `PlatformInventoryResidentTest`: independent aliases, member-local routes, fresh source discovery and revocation. The [Common resident record](build-checks.md#common-resident-fixture-path-run) identifies its fixture path. |
| Compose, publish and repair | `InventoryAuthorityOrderTest`, `InventoryPublicationIntegrationTest`, `InventoryBudgetDelayIntegrationTest`, `InventoryReconfigurationTest`, `InventorySyncPublisherTest`: create/publication ordering, per-recipient barriers, retired rows, display tightening and memory/queue/transport recovery without rerunning content work. |
| Client state and row preparation | `ClientInventoryV2Test`, `InventoryClientStoreTest`, `ClientInventoryTest`, `ClientPingRuntimeContentReceiptTest`, `SpatialInventoryRowDisplayTest`, `SpatialInventoryLayoutTest`, `NativeSelectorContentTest`: real-face ingress, epoch and baseline fencing, removal cleanup, and an owned count-one row at the CPU preparation/paint seam. |

`InventoryExternalFieldsTest` and `InventoryResidentAccessorShapeTest` locate
the untransformed field and descriptor checks. The isolated named-host probes
exercise selected compiled ports; Forge registry/builder checks pass but its
enchantment probe is blocked by the absent active FML loading list. Native
public RGB results were compared across all four profiles. The isolated NeoForge
module check modeled the GAME → SERVICE → MC-BOOTSTRAP chain; Fabric and Forge
module-runtime behavior, actual FML ordering, Fabric API coexistence and shipped
intermediary/SRG namespaces remain open.

### Failure diagnostic seams

| Boundary | Automated locators |
| --- | --- |
| Source, capture and cleanup | `InventoryCaptureDiagnosticsTest`, `InventoryRuntimeSourceDiagnosticsTest`, `InventorySourceUnavailableExceptionTest`, `InventoryMinecraftDiagnosticsTest`, `InventoryContainerReadsTest` and loader `PlatformInventoryDiagnosticsTest`: expected denial vs thrown failures, stage context, paid failed prefixes and close/cause handling. |
| Certified and component paths | `InventoryCertifiedFailureDiagnosticsTest`, `InventoryItemFailureDiagnosticsTest`, `InventoryFluidFreezerTest`, `ClientItemDisplayOpaqueComponentsTest`: charged failure/retirement, surviving authorized peers, typed payload-free refusal and fallback. |
| Backend, client and transport | `InventoryBackendDiagnosticsTest`, `ClientInventoryDiagnosticsTest`, `InventoryFluidRouteDiagnosticsTest`, `InventoryFluidWorldTest`, `InventorySyncPublisherTest`, `InventoryAuthorityOrderTest`: lane outcomes, rejection/report isolation, retry and committed-create publication failures. |

Open log-event coverage includes cached external-field access failure, other
probe/projection branches, capture-handle source close, and standalone snapshot
or ticket close. File-appender delivery and low-frequency live behavior remain
pending; see [shared exception diagnostics](integrations.md#shared-exception-diagnostics).

### Tracking projection

`InventoryTrackingRendererTest` exercises received-data projection, explicit
zero versus unknown, status/grey state and bounded localized lines. Its eight
locale fixtures include quantities above double precision and `Long.MAX_VALUE`.
This is CPU text evidence; see [rendering verification](rendering.md).

## Logical container quotas and scan sharing

- `CompositeTargetQuotaTest` and `DoubleChestGroupingSafetyTest`: opposite hits
  share a logical quota while retaining independent physical authority and
  Preview bindings, including locked, loot-backed and unavailable chest halves.
- `InventoryFluidRuntimeTest`: different tank members share a logical quota and
  still read independently with their original owner and face. See the
  [grouped tank record](build-checks.md#fluid-tank-grouping-and-presentation-verification).
- `CreateVaultComposedSharingTest`: two compatible early Tracking consumers
  share one 900-getter exact-path sweep; changing owner or face requires two.
  Late Preview sharing is exercised on a replacement round. Earlier synthetic
  cases with different Preview UUIDs and one input owner model distinct logical
  subjects rather than two players. See [Create topology](integrations.md#vault-topology-grouping-and-presentation)
  and the separate certified tests below.

## Certified Tracking pool and publication coverage

See the [pool contract](../../architecture/presentation/inventory.md#certified-tracking-observation-pools)
and [publication authority](../../architecture/presentation/inventory.md#publication-authority-and-progress).

| Boundary | Automated locators and interpretation |
| --- | --- |
| Physical proof and current route | `InventoryCertifiedReadTest`, `InventoryCertifiedVaultTest`: chest/trapped-chest and segmented Vault authority, address equivalence, callback-time revocation, replacement and simulated partner unload. Native ports are headless. |
| Pooled journals and successors | `InventoryPooledRuntimeTest`, `InventoryPooledChestRuntimeTest`, `InventoryPooledVaultRuntimeTest`: paid replay, failure/retry without keeping a failed page, partition transitions, successor adoption and cleanup. All-adopted abandoned successors reach 32/32 admissions versus 0/32 against runtime `0369f4c`; exact-path controls reach 32/32. These are finite schedules. [Delay diagnostics](shared-sources.md#certified-pool-delay-diagnostics). |
| Composed partition matrix | `InventoryPooledBackendTest`, `InventoryPooledVaultBackendTest`: four Tracking markers, two owners and two faces, native sources and encoded client results. Under raised allowances and changed cadences, independent partitions versus both dimensions combined visit 216 → 54 chest slots and 3,600 → 900 Vault slots. These are Tracking getter counts for budget-admitted cohorts, not default-budget or CPU measurements. |
| Independent publication authority | `InventoryPublicationAuthorizationTest`, `InventoryPublicationReservationTest`, `InventoryPublicationReviewTest`, `InventoryPreviewFailurePublicationTest`: per-recipient fences, evidence and tickets; revocation between handoffs; retirement and replay. The Preview-failure fixture uses distinct Preview and Tracking rounds and tests proof propagation. |

### Certified active-prefix and 1620-slot coverage

`InventoryActiveJoinTest` locates pre-attachment replay, policy sealing,
completed-round exclusion and staggered cohorts. `CertifiedVault1620BackendTest`
composes the backend, publisher, wire codecs and client with 81 × 20 exact native
locals. The supplied scenario profile and normalized defaults are distinct test
inputs. Compatible partial-Preview sequences share one 1,620-visit initial round
and complete four Tracking replacements before expiry. The mutation control
distinguishes old already-read values from new unread values without adding the
seed. A metadata-budget deferred join still commits selection and takes a fresh
Tracking round. The [archive content checks](build-checks.md#archive-content-checks)
record loader packaging for the certified pool classes.

### Open Preview and recurring Tracking lifetime

`InventoryActiveJoinTest` and `InventoryPooledBackendTest` exercise an open
one-shot Preview remaining settled while recurring peers advance, and protection
of a slow Tracking successor. Encoded double-chest cases use the normalized
physical cap and a stricter three-slot seam; Tracking stalls at 756 on
`9f41bf59` and advances on `7e435d4f`. This covers request lifetime;
[stay-open UI](interaction.md#double-click-danger-and-inventory-stay-open) is
separate. Related pool execution is in the
[publication-stage run](build-checks.md#tracking-pool-publication-stage-run).

### Terminal Preview evidence and active demand

`InventoryPooledBackendTest` contrasts a terminal category-limited Preview
retaining an incomplete journal with an active Tracking peer still eligible for
reuse. Its changed-content cases distinguish a fresh observation from historical
prefix replay; a paused-audience control exercises demand isolation. See the
[terminal Preview record](build-checks.md#terminal-preview-admission-and-settings-resize-run).

`InventoryTerminalPreviewResetTest` and `InventoryPreviewResetLifecycleTest`
exercise same-epoch terminal `INVALID` retry after transport, byte or retained
memory refusal, plus `CLOSE`/replacement-`OPENED` races. A 91-session control
fills the legal control queue. They reach the client reset interface; the full
presentation `RESET` network route remains open. [Reset execution](build-checks.md#inventory-reset-regression-final-verification).

### Recipientless Tracking and successor continuity

`InventoryPooledBackendTest` models two owners on one chest with owner-only
audiences. Its historical dynamic-permission cases distinguish recipient loss
from loss of source authority and include a still-authorized cadence-wait
control. See the [recipientless Tracking record](build-checks.md#recipientless-tracking-diagnostics-and-caption-reflow-verification)
and the [frozen-policy boundary](#frozen-recipient-authorization-and-fluid-provider-trust-coverage-and-live-gaps).

## Native incremental sweep coverage

The [native read contract](../../architecture/presentation/inventory.md#native-incremental-reads)
and [D0013](../../decisions/D0013-native-incremental-inventory-sweeps.md) explain
why these mixed-time sweeps differ from explicit detached snapshots.

| Boundary | Automated locators and material inputs |
| --- | --- |
| Native read and replay | `InventoryCatalogNativeReadWiringTest`: production source/freezer/journal over 540/900 native slots, a slower replay peer, blanks and large long amounts; the sweeps combine default memory with 7 physical visits/tick and 11 logical slots/client period. A >20 KiB-display replay tests a one-short scratch grant, and a 4,096-slot case tests pre-resolution refusal and cleanup. |
| Encoded completion | `InventoryCatalogNativeReadWiringTest`, `InventoryPublicationIntegrationTest`: partial Preview, fresh Tracking, retained totals, repair, true empty, trailing blanks, and incomplete/invalid outcomes. Explicit atomic snapshots and generic eventual empty/absence are separate comparison inputs. |
| Capacity and admission | `InventoryStepTest`, `InventorySlotJournalTest`, `InventoryCatalogAdmissionTest`, `InventorySourceRetentionTest`, `InventoryValidationAdmissionTest`, `InventoryProbeAttemptTest`: detached pages, paid prefixes, retained ownership, callback-free cost and refusal before resolution. `InventoryItemDiscoveryAdmissionTest` reaches a 1,024-member ITEM layout at 128 MiB; neither lower default memory nor the separate 1,024-member FLUID case establishes that result for ITEM. |
| Current route and publisher | `CreateVaultInventoryAccessTest`, `InventoryBackendLifecycleTest`, `InventorySyncPublisherTest`: descriptor reuse with dynamic replacement checks, restart/retirement, multipart boundary and corrective replay. |

These tests count visits, grants and deterministic ticks. Runtime load, actual
heap and installed-provider behavior remain separate checks.

## Vault tracking performance evidence

See the [metadata accounting](../../architecture/presentation/inventory.md#source-metadata-and-validation-accounting)
and [scratch and retained-capacity](../../architecture/presentation/inventory.md#scratch-journals-and-retained-capacity)
contracts. The two fixture families below use different source routes and inputs.

### Deterministic construction, authority and scratch coverage

`CreateVaultTrackingPerformanceTest` composes the segmented NeoForge provider
and common runtime over a legal 45 × 20 Vault with headless authority ports and
a test resident service. It asserts 900 getter visits in 29 pages, one final
completion, and zero getters during admission and idle evidence probes. It also
checks layout redistribution and cleanup. `InventoryResidentDiscoveryTest`,
`PlatformInventoryScopeFactoryTest`, `InventoryResidentScopeFactoryTest`,
`InventoryInPlaceSourceContractTest`, `VaultCurrentSourceValidationTest` and
`VaultInPlaceAccessContractTest` locate resident discovery, in-place route checks
and paid refusal. `InventoryCanonicalWriterTest`, `InventoryDisplayWriterTest`,
`InventoryEncodingCostOracleTest` and `InventoryScratchAllocationTest` locate
bounded growth, independent encoding oracles and scratch admission.

### Prepared 900-slot work comparison

`CreateVaultTrackingPerformanceTest#recordRepresentativeBeforeOrAfterCostsWithoutTimingAssertions`
uses a **noncertified 900-slot** forwarding-handler fixture with raised memory
and display/frame allowances. It runs empty, repeated and mixed contents through
four windows: fresh-runtime admission, the second 32-slot page, a prepared sweep
and an idle evidence probe. The sweep includes page and ledger work. Setup and
close are outside the windows.

The harness records getter, validation, factory and completion counts in a pass
separate from allocation and elapsed sampling. `ThreadMXBean` samples
current-thread allocated bytes; `System.nanoTime` samples elapsed time.
Allocation and elapsed samples are diagnostic, with no pass thresholds.

Every stage of the prepared `MIXED` sweep made 900 getter calls. Lazy resident
scopes reduced resident service constructions from 2,729 to zero, current-route
validation reduced common view and provider-factory calls from 1,829 each to
zero, and on-demand scratch left those operation counts unchanged.

### Certified 1620-slot baseline and measurement boundary

The test-only baseline `18b1539f` (`CertifiedVault1620BaselineTest`) uses 81 × 20
exact native `ItemStackHandler` locals. The ledger and contiguous committed
addresses account for 1,620 visits in 51 pages, one completion and clean close.
It validates the supplied `Profile.INCIDENT` unchanged (including 16 MiB pending
memory and both partition switches off) and models `Profile.DEFAULTS` separately.
The typed source path uses recording world, authority and resident ports.
`CertifiedVaultReflectionBaselineTest` is a separate, metadata-only comparison
over actual Create archive method bodies with isolated ancestors and a stand-in
world.

### Fixed metadata and coordinated-validation coverage

`CreateVaultMetadataPortTest` and `InventoryVaultMetadataCostTest` distinguish
fixed discovery from dynamic validation and cold versus warm acquisition.
`InventoryCoordinatedVaultReadTest` and `InventoryCoordinatedCostTest` exercise
current-operation stages, handler replacement, denial/reentry, paid failed pages
and retained operation/profile ownership.

### Certified validation measurements

| Matched headless inputs | Reproducible work counters |
| --- | --- |
| Fixed metadata (`015b37a9` → `9f41bf59`); 32 actual-archive metadata validations | Dynamic load and entity lookup counts are unchanged. |
| Coordinated read (`7e435d4f` → `a7fa3315`); prepared 1,620-slot sweep | Inferred common current checks 8,253 → 6,633; inferred provider matches 19,746 → 13,266; provider load calls 3,502,404 → 2,439,684. Both inputs retain 1,620 visits and one completion. |

`CertifiedVaultReflectionBaselineTest#actualArchiveGetterBodiesRetainOwnersAndNativeInventoryThroughProductionMinecraftMemberReflection`
isolates the metadata-only loop.
`CertifiedVault1620BaselineTest#recordCertifiedBeforeAfterRawCountersAndCurrentThreadAllocationWithoutTimingThresholds`
uses fresh admission, the second 32-slot page, the prepared sweep and idle
validation over both fixture profiles and three content mixes. As in the 900-slot
harness, work counters and allocation/elapsed samples use separate passes and
exclude setup and close. Common checks and provider matches are inferred only
on successful fixture paths; native getters on the exact handler are not
instrumented. The typed sweep excludes backend selection and real Create member
reflection.

The [matched ITEM workload comparison](build-checks.md#item-redundant-work-final-verification)
found identical operation counts for the certified 1,620-slot sweeps and the
900-slot mixed-content sweep. Lane-policy hints, the chest route and most
fan-out paths were outside those measurement windows.

The reported installed Create/Refined Storage incident still needs independent
live reproduction. Whole-path allocation rate, heap, CPU, TPS, GC and update
latency remain open.

## Preview-seeded tracking coverage

See [selected Preview bootstrap](../../architecture/presentation/inventory.md#selected-preview-bootstrap).
`InventoryCatalogNativeReadWiringTest` changes a previously observed slot before
selection, creates without a new getter, and replaces the provisional quantity
with a fresh equal, positive or absence-derived result. Its 540/900-slot cases
exercise an independent fresh sweep; [certified active-prefix replay](#certified-active-prefix-and-1620-slot-coverage)
is a separate route. `InventoryBackendTest`, `InventoryPatchIdentityFlowTest`,
`InventoryAuthorityOrderTest` and `SableInventoryHandoffTest` locate binding,
opaque-reference, one-create and replay controls. `InventoryBootstrapPublicationTest`
locates encoded baseline/receipt ordering, dropped/reordered parts, refused
handoff, cap reduction, stale proof and seed retirement/recovery.

### Creation snapshot server coverage

| Boundary | Automated locators |
| --- | --- |
| Selected quantity and creation cut | `InventoryBackendTest`, `InventoryCreationPublicationTest`, `InventoryAuthorityOrderTest`: retained exact/folded values, real cumulative Preview handoff and committed create ordering. |
| Basic sizing, capacity and retry | `InventoryInitialPayloadTest`, `InventoryInitialRetryPagingTest`, `InventoryBudgetDelayIntegrationTest`: checked initial size, paged retry, lifecycle cleanup and memory delay versus source failure. |
| Canonical create and authorization | `InventoryProductionPolicyTest`: immediate receipt, late recipient getting creation rather than Tracking quantity, source/route change, ITEM/FLUID admission refusal and removal during encoding. Callback-time removal is executed on the seeded-Basic path; the empty-source-seed branch received static review only. |

See the [provider-trust record](build-checks.md#provider-trust-and-frozen-authorization-final-verification),
[initial admission record](build-checks.md#inventory-initial-admission-and-terminal-reset-final-verification)
and [client receipt/chat coverage](presentation.md#immediate-inventory-creation-snapshot-coverage).

### Client creation admission capacity

`ClientInventoryCreationCapacityTest` fills the metadata channel with wire-decoded
receipts and exercises net-zero replacement across physical members of one
double-chest key, long creation quantities, stale/ineligible duplicates and
expiry release. The fixture leaves Tracking channels inactive. Server capacity,
clock skew and the full presentation `RESET` route remain open. See the
[reset execution](build-checks.md#inventory-reset-regression-final-verification).

## Patch-only identity and display coverage and live gaps

See the [item variant contract](../../architecture/presentation/inventory.md#item-variants-and-component-fallback),
[D0012](../../decisions/D0012-explicit-patch-identity-and-display.md), and
[patch-only full-tree matrix](build-checks.md#patch-only-full-tree-matrix).

| Boundary | Automated locators and scope |
| --- | --- |
| Explicit identity and codec oracles | `InventoryPatchesTest`, `InventoryPatchIdentityTest`, `InventoryItemCodecTest`, `InventoryComponentFidelityTest`, `InventoryVanillaComponentCoverageTest`, `VanillaInventorySourceTest`: native persistent-patch comparison, additions/removals, nested data, PROFILE and collisions. |
| Compatibility and bounds | `InventoryRegistryContextGuardTest`, `InventoryGenericComponentCompatibilityTest`, `InventoryComponentBoundsTest`, `InventoryItemFrontGuardTest`, `InventoryCatalogAdmissionTest`: unfamiliar registered codecs, guards and tree/collision bounds. The front-guard fixture uses an unregistered component; that refusal is a different case. |
| Projection and budgets | `InventoryItemDisplayProjectionTest`, `InventoryItemUnavailableDisplayTest`, `InventoryDisplayWriterTest`, `InventoryS2CPacketTest`: sparse defaults, tombstones, identity-preserving tightening, terminal versus unavailable display, and representative wire sizes. Backend flow starts with frozen keys; the corresponding publisher budget fixture starts with preprojected values. |
| Client isolation and text | `ClientItemDisplayTest`, `ClientItemDisplayOpaqueComponentsTest`, `ClientDisplayTextTest`: explicit value ownership, inherited defaults, callback/cache and text/parser bounds. Native nested decode can still enqueue PROFILE callbacks, so the fixtures do not establish general asynchronous isolation. |

The isolated `OwoDerivedComponentMapProbe` used a real map from NeoForge owo-lib
`0.12.15.6-beta.1+1.21` as a manually constructed prototype. Wrapped and bare
native patches matched for canonical identity and display. The probe uses seeded
delegate values to check the post-Mixin map shape; automatic Mixin application,
`derive` and native name/rendering remain separate checks. Live identity
fidelity, installed-mod defaults, GUI rows and asynchronous multiplayer delivery
remain open.

## Resynchronization and budget policy verification

`InventoryS2CPacketTest`, `InventoryBackendTest` and `ClientInventoryTest` locate
offer bounds, cooldown changes, unknown-baseline expiry and buffered multipart
repair. The deterministic waiting cases isolate each dominant term.
`InventoryMemoryBudgetIntegrationTest` and `InventorySettingsTest` distinguish
configurable caps from hard guards and old retained charges; the large tickets
simulate accounting rather than allocating the reported memory. See the
[budget contract](../../architecture/presentation/inventory.md#budgets-queues-and-memory),
[configuration verification](configuration-ui.md#server-performance-contract-verification)
and [execution index](build-checks.md#automated-verification-results).

## Frozen recipient authorization and fluid provider trust coverage and live gaps

`InventoryFrozenControlTest`, `InventoryOpenedPacketTest` and
`FrozenInitialAdmissionTest` locate current-session authority, per-recipient reset,
wire grants and bounded initial admission. `InventoryProductionPolicyTest`
distinguishes existing Preview and Tracking grants from authorization of a new
`SELECT`/create. See the [provider-trust record](build-checks.md#provider-trust-and-frozen-authorization-final-verification)
and the [presentation authorization inventory](presentation.md#frozen-recipient-content-authorization-coverage-and-live-gaps).

Live provider validation and de-op/re-op across a retained Ping and new creation
remain pending under [D0019](../../decisions/D0019-provider-trust-and-frozen-recipient-authorization.md),
including the existing stricter [fluid provider exceptions](../../architecture/presentation/inventory.md#fluid-provider-trust-and-validation-exceptions).
The dedicated-provider path and its live performance have no implementation or
measurement evidence recorded here.

## Idle source health scheduling coverage and live gaps

`InventoryIdleHealthSchedulingTest` uses counted callbacks on backend/runtime
paths for idle Preview/Tracking, overdue/deferred probes, live cadence changes,
invalid recovery and final handoff validation. See the
[scheduling contract](../../architecture/presentation/inventory.md#idle-source-health-scheduling)
and [provider-trust execution](build-checks.md#provider-trust-and-frozen-authorization-final-verification).
Live timing remains pending.

## Lane policy hint refresh verification

`InventoryPolicyFrozenDemandRegressionTest` distinguishes changed permission on
the same provider from provider replacement, and locates the on-demand current
grant checks separately from the cached hint. `InventoryProductionPolicyTest`
locates first offer, deferred hints and retired-session retries. The counted
callbacks are behavioral evidence; see the
[hint contract](../../architecture/presentation/inventory.md#lane-policy-hint-and-refresh)
and [ITEM execution](build-checks.md#item-redundant-work-final-verification).

## Resident scope and certified mapping boundary verification

Common and loader `ResidentScopeReadBoundaryTest` cases exercise current-authority
checks at lookup and callback boundaries. Forge/NeoForge
`ResidentScopeReadBoundaryLoaderTest` uses a real native wrapper with revocation
in the last callback. `CertifiedChestFrozenMappingTest` exercises frozen ordered
chest mappings with live-identity and authority controls. The fixtures do not
establish callback-free lookups.

## Immutable publication work reuse verification

`CutWorkReuseTest` locates the detached fragment and tagged-page admission
checks. `InventoryChecksumsTest` and `InventorySyncPublisherTest` locate lane
golden vectors, once-per-cut work, immutable retry and separate delivered evidence.
`InventoryFanoutEncodingReuseTest` checks one encoding of identical projections
while recipient proofs, admission and session state stay independent. These are
operation-local work-count assertions; live transport and performance remain
open. See the [sync contract](../../architecture/presentation/shared_sources.md#sync-publication)
and [ITEM execution](build-checks.md#item-redundant-work-final-verification).

## Performance monitoring coverage and production evidence

Contract routes: [measurement and sampling](../../architecture/presentation/inventory.md#performance-monitoring),
[HUD projection](../../architecture/presentation/inventory.md#hud-projection-and-presentation),
[monitor controls](../../UI/settings-screen.md#performance-monitor-controls),
[remote telemetry authority](../../architecture/authority/server-config.md#remote-performance-telemetry)
and [configuration verification](configuration-ui.md#performance-monitor-coverage).

### Monitor-core evidence

`MonitorSchemaTest`, `MonitorAccumulatorTest` and `MonitorDemandTest` locate
selector identity, independent scope and units, bounded rolling samples,
missing/invalid/saturated values, lifecycle clearing and demand separate from
collection. [Monitor build evidence](build-checks.md#performance-monitor-implementation-and-final-acceptance).

### Production monitor evidence

Here production evidence means headless paths through the production classes,
using recording transports, a business clock or client paint/model fixtures.

| Boundary | Automated locators |
| --- | --- |
| Server sampling and non-interference | `InventoryMonitorBackendTest`, `InventoryMonitorPublisherTest`, `InventoryMonitorSharedTest`: disabled/enable transitions, nested work, counter ownership and unchanged business frames/charges across monitoring states. |
| Client sampling and state | `ClientInventoryMonitorTest`, `ClientPingRuntimeMonitorTest`, `ClientMonitorCollectorTest`, `ClientMonitorStateTest`, `MonitorDisplayModelTest`: real packet apply, separate preparation/paint measurements, generation/demand fences, stale samples and local/remote isolation. |
| Route and lifecycle seams | `InventoryMonitorPacketsTest`, `InventoryMonitorIntegrationTest`, loader `InventoryMonitorPayloadRegistrationTest`, and Fabric/NeoForge `InventoryMonitorDispatchTest`: packet and dispatch seams. `ServerMonitorServiceTest` exercises headless same-listener respawn and connection replacement. |

### Timing attribution evidence

`InventoryMonitorAttributionTest` uses an injected clock to check overlapping
lane intervals, nested ingress, source close, selection/publication attribution
and over-depth omission.

### Hot-allocation and clock evidence

- **Checked-in clock assertions.** `MonitorAccumulatorTest`,
  `ClientMonitorCollectorTest`, `InventoryMonitorBackendTest`,
  `ClientInventoryMonitorTest` and `ClientPingRuntimeMonitorTest` assert no
  injected clock calls in the disabled accumulator, collector and exercised
  server/client paths.
- **Checked-in allocation assertion.**
  `InventoryS2CPacketTest#measurementAllocatesNoDisplaySizedBuffersAndWorkspaceScalesWithActualPacket`
  asserts zero current-thread allocation while repeatedly sizing a warmed
  packet. Encoding, transport and cold initialization are outside that loop.
- **Isolated monitor probe.** A separate harness compared current-thread
  allocation in disabled and enabled primitive monitor API loops. It measured
  the loops separately from setup, reset, configuration, scalar wrappers and
  sample publication. Whole-path overhead remains in the
  [pending production test matrix](#pending-production-test-matrix).

### Monitor queue/publication/read accounting verification

`InventoryMonitorPublisherTest`, `InventoryMonitorReadAttemptsTest` and
`InventoryMonitorSharedTest` exercise production publisher/runtime/queue with a
recording transport: pending and admitted work across reentrant cancellation;
successful, refused and unobserved handoff; paid native/legacy/certified/selection
attempts, failed reads, replay and shared attribution. See the [accounting run](build-checks.md#inventory-monitor-queuepublicationread-accounting-verification)
and [negative controls](build-checks.md#verification-negative-controls). Enabled
shared `SELECT` is outside the disabled hot-path probe.

### Pending production test matrix

| Surface | Evidence still needed |
| --- | --- |
| Negotiated route | Real connection handshake and delivery, stale/corrupt samples, permission/collection transitions and respawn. |
| Loader lifecycle | Actual optional-payload registration/dispatch and client callbacks under loader launch; integrated/dedicated startup and stop. |
| Live subscribers | Zero/one/many real clients, changes in viewing demand, disconnect and permission-loss cleanup. |
| Live HUD | GPU/font output at varied scales and narrow windows, CJK/Latin wrapping, resource/font reload, backing/clipping and actual totem/F3/chat/inventory/pause layering. |
| Live performance | Whole-path allocation and heap, allocation rate, TPS/GC, HUD GL-query allocation and CPU cost, and measured real transport bytes. |

### HUD UX redesign coverage

`MonitorNumberFormatTest` locates numeric/byte formatting and signed-long-scale
oracles. `MonitorHudLabelsLocalizationTest` checks compact labels and signatures
across eight bundled resources. `InventoryMonitorHudTest`,
`InventoryMonitorHudCacheTest`, `InventoryMonitorHudStateTest` and
`InventoryMonitorHudAbiTest` locate painter/layout/cache and hook ABI; loader
transformer smoke exercises bytecode, not a running game. The earlier
lower-left painter evidence applies only to the replaced layout. See the
[HUD whole-tree run](build-checks.md#hud-ux-final-whole-tree-verification) and
[negative controls](build-checks.md#verification-negative-controls).

### Stable semantic HUD wrapping coverage

`MonitorDisplayModelTest`, `MonitorHudLabelsLocalizationTest` and
`InventoryMonitorHudTest` locate fixed semantic breaks, narrow-width and localized
CJK/Latin wrapping, and row submission at the headless paint seam. The
[HUD build record](build-checks.md#stable-hud-reservoir-ux-whole-tree-verification)
distinguishes the earlier wrapping input from the later reservoir changes below.

### Stable HUD reservoir UX coverage

`MonitorDisplayModelTest` and `MonitorLayoutStateTest` locate field-level `N/A`,
reserved blanks, retained height, control transitions and lifecycle resets.
`InventoryMonitorHudPreparationTest`, `InventoryMonitorHudAbiTest`,
`InventoryMonitorHudStateTest`, `InventoryMonitorHudCacheTest` and
`InventoryMonitorHudTest` locate per-row width/backing, text/paint ordering,
restoration and reload identity. The
[reservoir build record](build-checks.md#stable-hud-reservoir-ux-whole-tree-verification)
scopes the isolated stale-sample model check and the `LoadingModList` gate case
omitted from the focused Forge/NeoForge run. See the
[pending production checks](#pending-production-test-matrix) for live paint and
performance.

## Current preview retry, typed outcome and tracking feedback coverage

| Boundary | Automated locators |
| --- | --- |
| Retry, terminal loss and watchdog | `InventoryPreviewLifecycleTest`, `NativeSelectorContentTest`, `InventoryDispatchIntegrationTest`: attempt retirement, sibling-lane and partial-row retention, late data/regrant fences, selector cancellation and one commit feedback. |
| Typed grammar and backend ownership | `InventoryFailurePacketsTest`, `InventoryFailureReasonTest`, `InventoryDecisionTest`, `InventoryBackendLifecycleTest`, `InventoryBackendTest`: reason and revision grammar, typed outcomes under control/retained-memory pressure, exact old-view cancellation, and replay without a second create. |
| Feedback and diagnostics | `MinecraftLocalErrorSinkTest`, `InventoryFailureLocalizationTest`, `InventoryDiagnosticsTest`, `DiagnosticPolicyTest`, `InventoryProviderLimitsTest`, `InventoryWireLimitDiagnosticsTest`: localized reasons, profile and detail admission, typed capacity versus ordinary corruption, and work isolation. |
| Work and capacity | `InventoryRuntimeScaleTest`, `InventorySyncPublisherTest`, `InventoryMemoryBudgetIntegrationTest`, `MultiVaultPipelineTest`: independent limits, single-use operations, charging on replacement/retirement and concurrent Vault pipelines. [Configuration tests](configuration-ui.md#inventory-and-spatial-selector-configuration) own range and persistence coverage. |

See the [final full-tree record](build-checks.md#final-full-tree-verification)
for the tested revision and the distinction between fresh Common verification
and the reused NeoForge MultiVault result.

### Minimum-budget complete-delivery acceptance evidence

`InventoryMinimumBudgetServiceabilityTest` passed in the fresh Common run. Its
cases include minimum finite memory/bandwidth profiles with maximum display/frame
settings. A native 128 KiB singleton reaches the real catalogue, backend,
publisher and decoded client through Preview, selection, first receipt, Tracking
and resync. Live transport, heap and TPS are separate checks.

## Known automated gaps

| Boundary | Remaining evidence |
| --- | --- |
| Installed providers and live world | Reproduce the reported installed-container selection/import-export failure. Exercise Create/Sable/Refined Storage, active FML/Mixins, real member/lock/chunk/topology revocation and recovery, proof expiry and getter-free handoff across loaders. |
| Scheduler, quotas and transport | Dedicated regression for active selected-variant capacity across periods; live two-owner and mixed-version/policy traffic, delayed/lost/reordered repair, and prolonged connection or heap soak. Cross-target byte accounting is evidenced for `SNAPSHOT`; the zero-heartbeat repair fixture does not assert absence of periodic heartbeats. |
| Size and retention | Maximum-size delivery with a live provider and transport under byte/queue pressure; asynchronous transport retention and actual heap. The native 128 KiB case uses a bootstrapped catalogue and recording transport; the large tickets are accounting fixtures. |
| Reviewed bounds | The independent composed fast-path review is limited to the versioned source-event model, finite caller-backed grants, fresh lazy-read scratch and guarded JDK 21/25 initialization assumptions. Independent review of on-demand scratch is unrecorded. External-trusted providers, generic codecs, callbacks and caches remain outside that certification. |
| Client integration | Live input, PROFILE service and asynchronous mutation, language/font reload, narrow-window row/HUD/GPU output and real multiplayer. Patch-only probe and headless renderer/model evidence is scoped above. |
| Diagnostics and performance | [Diagnostic seam gaps](#failure-diagnostic-seams), [installed Vault profiling](#vault-tracking-performance-evidence) and [production monitor checks](#pending-production-test-matrix). |
