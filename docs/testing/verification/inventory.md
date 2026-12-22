# Inventory verification

Use this index to locate automated evidence for inventory Preview, Tracking and
performance monitoring.

[Verification index](README.md) · [Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

Product behavior belongs to the
[inventory contract](../../architecture/presentation/inventory.md).

| Looking for | Evidence |
| --- | --- |
| Fluid lanes, native amounts and provider boundaries | [Fluid inventory](#fluid-inventory-coverage) |
| Core sessions, snapshots, codecs and diagnostics | [Preview and Tracking foundation](#inventory-preview-and-tracking-foundation), [patch-only identity and display](#patch-only-identity-and-display-coverage) |
| Native sweeps, logical quotas and pooled reuse | [Native sweeps](#native-incremental-sweep-coverage), [logical containers](#logical-container-quotas-and-scan-sharing), [certified pools](#certified-tracking-pool-and-publication-coverage) |
| Selection, receipts, authorization and repair | [Preview-seeded Tracking](#preview-seeded-tracking-coverage), [frozen authorization](#frozen-recipient-authorization-and-fluid-provider-trust-coverage), [resynchronization and budgets](#resynchronization-and-budget-policy-verification), [Preview retry and feedback](#current-preview-retry-typed-outcome-and-tracking-feedback-coverage) |
| Work, allocation, telemetry and HUD | [Vault performance](#vault-tracking-performance-tests), [monitor and HUD](#performance-monitoring-tests) |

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

| Boundary | Automated locators and evidence |
| --- | --- |
| Identity, amount and wire | `InventoryResourceFoundationTest`, `InventoryFluidCodecTest`, `InventoryFluidFreezerTest`, `InventoryFluidDisplayCodecTest`, `InventoryV2LaneTest`: lane and registry identity, checked long amounts above double precision, strict schema boundaries, and independent identity/display refusal. |
| Shared request and lane isolation | `InventoryResourceLanesTest`, `InventoryResourcePublisherTest`, `ClientInventoryLanesTest`: independent lane grants, baselines, completion and repair; one lane can fail while its sibling stays usable. |
| Runtime, admission and retry | `InventoryFluidRuntimeTest`, `FluidPortLifecycleTest`, `InventoryFluidAdmissionTest`, `InventoryValidationAdmissionTest`, `InventoryFluidPreparationRetryTest`: paid failed visits, retained rounds, bounded work and close order. Fabric's `FluidIdentityAdmissionScalingTest` tests the common source through the indexed adapter: a 2,048-address sweep under defaults, progress at the legal maximum, and callback-time budget or root replacement before a getter. |
| Weak evidence and provider replacement | `FluidAddressWitnessTest`, `InventoryFluidScopeFramesTest`, `InventoryFluidServerContextTest`, `PlatformFluidServiceTest`, `InventoryFluidLoaderIntegrationTest`: hostile native callbacks, deterministic reference clearing, equal-layout replacement and fresh recovery. See [weak historical evidence](../../architecture/presentation/shared_sources.md#weak-historical-identity-evidence). |
| Create and Sable | `CreateFluidTankArchiveTest`, `CreateFluidTankMetadataTest`, `CreateFluidTankAccessTest` exercise the archive gate, route/controller/member authority and topology replacement. The exact-limit 1,024-member shape is arithmetic; 288-member and adjacent member-limit cases are headless. `ExternalBlockMembershipTest`, `SablePhysicalMembershipTest` and `InventoryFluidWorldTest` distinguish a scope-only transition from changes that also invalidate identity or layout. |
| Client projection | `ClientFluidDisplayTest`, `InventoryQuantityFormatTest`, `InventoryListModelTest`: display fallback, checked amounts and exact/approximate text. See [base-fluid icons](rendering.md#base-fluid-icon-presentation), [native fluid presentation](integrations.md#native-fluid-presentation) and [creation receipt and chat](presentation.md#immediate-inventory-creation-snapshot-coverage). |

`InventoryFluidReadOperationTest` exercises the single-use read boundary,
including out-of-order, reentrant and post-close calls. NeoForge's
`InventoryFluidCoordinatedSourceTest` compares provider validation passes and
world bindings on the coordinated and legacy routes, with the standalone
external/Sable route as a control.

`CreateFluidTankValidationPerformanceTest` exercises deterministic headless
discovery, validation, consume and observe over the real tank algorithm and
capability probe at 3 × 3 × 32 and 2 × 2 × 256 shapes. Its detached metadata
fixture asserts each phase stays inside the admitted member-gate and authority
bounds, reads one content address in each consume and observe phase, and
releases retained and scratch memory.

### Native fluid boundary regressions

`InventoryFluidCodecTest`, `InventoryNativeFluidBoundaryTest` and
`InventoryFluidWorldTest` distinguish definition count from encoding count,
exercise refusal within a paid page, and defer final validation while retaining
the cursor. `FluidDescriptionsTest` and `ClientFluidDisplayTest` exercise bounded
detached names, native initialization refusal and fallback. `FluidPresentationClassSafetyTest`
checks the client-free classpath; `InventoryFluidRegistryLookupTest`,
`FluidRegistryClassSafetyTest`, `PlatformFluidRegistryServiceTest` and
`NativeFluidRegistryFreezerTest` locate registry lookup and patched-first Forge
evidence.

### Production lane policy and native amount regressions

`InventoryProductionPolicyTest`, `InventoryResourceLanesTest` and
`InventorySyncPublisherTest` exercise a permission change against a live Preview
or Tracking lane, including deferred policy handoff and sibling-lane continuity.
A changed hint affects only new authorization; an existing lane keeps the grant
frozen at Preview start or create. See
[frozen authorization coverage](#frozen-recipient-authorization-and-fluid-provider-trust-coverage)
for the create-time boundary.

Forge and NeoForge `NativeFluidAmountTest` drive real native stacks through the
handler adapters with fixture identity bytes and world bindings. They distinguish
a retained negative amount from native parse-to-empty behavior; failure keeps the
last complete quantity separate from a valid zero. Forge uses the patched-first
classpath.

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
| External and platform source gates | `SableInventorySourceTest`, `SableInventoryHandoffTest`, `CreateVaultInventoryAccessTest`, `CreateVaultSourceWrapperTest`, `PlatformInventoryServiceContractTest`, `PlatformInventoryMemberGateTest`, `PlatformInventoryResidentTest`: independent aliases, member-local routes, fresh source discovery and revocation. |
| Compose, publish and repair | `InventoryAuthorityOrderTest`, `InventoryPublicationIntegrationTest`, `InventoryBudgetDelayIntegrationTest`, `InventoryReconfigurationTest`, `InventorySyncPublisherTest`: create/publication ordering, per-recipient barriers, retired rows, display tightening and memory/queue/transport recovery without rerunning content work. |
| Client state and row preparation | `ClientInventoryV2Test`, `InventoryClientStoreTest`, `ClientInventoryTest`, `ClientPingRuntimeContentReceiptTest`, `SpatialInventoryRowDisplayTest`, `SpatialInventoryLayoutTest`, `NativeSelectorContentTest`: real-face ingress, epoch and baseline fencing, removal cleanup, and an owned count-one row at the CPU preparation/paint seam. |

`InventoryExternalFieldsTest` and `InventoryResidentAccessorShapeTest` locate
the untransformed field and descriptor checks. The isolated named-host probes
exercise selected compiled ports with real jars; the Forge enchantment probe
requires an active FML loading list, and the isolated NeoForge module check
models the GAME → SERVICE → MC-BOOTSTRAP chain.

### Failure diagnostic seams

| Boundary | Automated locators |
| --- | --- |
| Source, capture and cleanup | `InventoryCaptureDiagnosticsTest`, `InventoryRuntimeSourceDiagnosticsTest`, `InventorySourceUnavailableExceptionTest`, `InventoryMinecraftDiagnosticsTest`, `InventoryContainerReadsTest` and loader `PlatformInventoryDiagnosticsTest`: expected denial vs thrown failures, stage context, paid failed prefixes and close/cause handling. |
| Certified and component paths | `InventoryCertifiedFailureDiagnosticsTest`, `InventoryItemFailureDiagnosticsTest`, `InventoryFluidFreezerTest`, `ClientItemDisplayOpaqueComponentsTest`: charged failure/retirement, surviving authorized peers, typed payload-free refusal and fallback. |
| Preview requests and transport | `InventoryBackendDiagnosticsTest` and `ClientInventoryDiagnosticsTest`: separate open and selection preflight failures, server `READY` before client assembly, and a failed close notification after a successful selection. |
| Lane outcomes and publication | `InventoryFluidRouteDiagnosticsTest`, `InventoryFluidWorldTest`, `InventorySyncPublisherTest`, `InventoryAuthorityOrderTest`: lane outcomes, rejection/report isolation, retry and committed-create publication failures. |

### Tracking projection

`InventoryTrackingRendererTest` exercises received-data projection, explicit
zero versus unknown, status/grey state and bounded localized lines. Its eight
locale fixtures include quantities above double precision and `Long.MAX_VALUE`.
This is CPU text evidence; see [rendering verification](rendering.md).

`InventoryTrackingPreparationDiagnosticsTest` checks that a failed marker
does not suppress its neighbors and a failed frame does not reuse previous
annotations. It checks diagnostic disclosure and distinguishes recovery of
the primary marker's position from recovery of a source's rows. With only
a sibling supplying rows, the fixture fails distance sampling twice. The
first successful retry logs one recovery for the primary at `DEEP`.

`InventoryTrackingRendererDiagnosticsTest` checks that a failed width
measurement leaves the affected row blank without moving the next row. When
every measurement fails after a layout error, it checks that recovery waits
until a label and its background are drawn. An empty marker list clears the
pending report. The fixture also checks that submission and cleanup failures
are each reported once with the original exception.

## Logical container quotas and scan sharing

- `CompositeTargetQuotaTest` and `DoubleChestGroupingSafetyTest`: opposite hits
  share a logical quota while retaining independent physical authority and
  Preview bindings, including locked, loot-backed and unavailable chest halves.
- `InventoryFluidRuntimeTest`: different tank members share a logical quota and
  still read independently with their original owner and face.
- `CreateVaultComposedSharingTest`: two compatible early Tracking consumers
  share one 900-getter exact-path sweep; changing owner or face requires two.
  Late Preview sharing is exercised on a replacement round. Synthetic cases
  reuse one input owner with different `PreviewSubject` UUIDs; they model
  distinct logical subjects, not two players. See [Create topology](integrations.md#vault-topology-grouping-and-presentation)
  and the separate certified tests below.

## Certified Tracking pool and publication coverage

See the [pool contract](../../architecture/presentation/inventory.md#certified-tracking-observation-pools)
and [publication authority](../../architecture/presentation/inventory.md#publication-authority-and-progress).

| Boundary | Automated locators and interpretation |
| --- | --- |
| Physical proof and current route | `InventoryCertifiedReadTest`, `InventoryCertifiedVaultTest`: chest/trapped-chest and segmented Vault authority, address equivalence, callback-time revocation, replacement and simulated partner unload. Native ports are headless. |
| Pooled journals and successors | `InventoryPooledRuntimeTest`, `InventoryPooledChestRuntimeTest`, `InventoryPooledVaultRuntimeTest`: paid replay, failure/retry without keeping a failed page, partition transitions, successor adoption and cleanup. These are finite schedules. [Delay diagnostics](shared-sources.md#certified-pool-delay-diagnostics). |
| Composed partition matrix | `InventoryPooledBackendTest`, `InventoryPooledVaultBackendTest`: four Tracking markers, two owners and two faces, native sources and encoded client results. Under raised allowances and changed cadences, the fixtures compare independent partitions with both dimensions combined for chest and Vault visit counts. These are Tracking getter counts for budget-admitted cohorts. |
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
Tracking round.

### Open Preview and recurring Tracking lifetime

`InventoryActiveJoinTest` and `InventoryPooledBackendTest` exercise an open
one-shot Preview remaining settled while recurring peers advance, and protection
of a slow Tracking successor. Encoded double-chest cases use the normalized
physical cap and a stricter three-slot seam. This covers request lifetime;
[stay-open UI](interaction.md#double-click-danger-and-inventory-stay-open) is
separate.

### Terminal Preview evidence and active demand

`InventoryPooledBackendTest` contrasts a terminal category-limited Preview
retaining an incomplete journal with an active Tracking peer still eligible for
reuse. Its changed-content cases distinguish a fresh observation from historical
prefix replay; a paused-audience control exercises demand isolation.

`InventoryTerminalPreviewResetTest` and `InventoryPreviewResetLifecycleTest`
exercise same-epoch terminal `INVALID` retry after transport, byte or retained
memory refusal, plus `CLOSE`/replacement-`OPENED` races. A 91-session control
fills the legal control queue. They reach the client reset interface.

### Recipientless Tracking and successor continuity

`InventoryPooledBackendTest` models two owners on one chest with owner-only
audiences. Its recipientless cases distinguish loss of the current
inventory-field audience from loss of source-read authority, and include an
authorized cadence-wait peer that still adopts a completed successor. The live
audience gate is separate from the create-frozen content grant. See the
[frozen-policy boundary](#frozen-recipient-authorization-and-fluid-provider-trust-coverage).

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

These tests count visits, grants and deterministic ticks.

## Vault tracking performance tests

See the [metadata accounting](../../architecture/presentation/inventory.md#source-metadata-and-validation-accounting)
and [scratch and retained-capacity](../../architecture/presentation/inventory.md#scratch-journals-and-retained-capacity)
contracts. The two fixture families below use different source routes and inputs.

### Deterministic construction, authority and scratch coverage

`CreateVaultTrackingPerformanceTest` composes the segmented NeoForge provider
and common runtime over a legal 45 × 20 Vault with headless authority ports and
a test resident service. It checks that pagination reads each slot once and
completes once, that admission and idle probes do not call getters, and that
redistribution and cleanup handle layout changes. `InventoryResidentDiscoveryTest`,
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

### Certified 1620-slot baseline and measurement boundary

The test-only `CertifiedVault1620BaselineTest` baseline uses 81 × 20 exact native
`ItemStackHandler` locals. The ledger and contiguous committed addresses cover
every one of the 1,620 slots exactly once; the fixture checks one completion and
clean close. It validates the supplied `Profile.INCIDENT` unchanged, including
16 MiB pending memory and both partition switches off, and models
`Profile.DEFAULTS` separately. The typed source path uses recording world,
authority and resident ports.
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

`CertifiedVaultReflectionBaselineTest#actualArchiveGetterBodiesRetainOwnersAndNativeInventoryThroughProductionMinecraftMemberReflection`
isolates a 32-validation metadata-only loop over actual Create archive method
bodies and records dynamic load, entity and state lookups.
`CertifiedVault1620BaselineTest#recordCertifiedBeforeAfterRawCountersAndCurrentThreadAllocationWithoutTimingThresholds`
uses fresh admission, the second 32-slot page, the prepared sweep and idle
validation over both fixture profiles and three content mixes. As in the 900-slot
harness, work counters and allocation/elapsed samples use separate passes and
exclude setup and close. Common checks and provider matches are inferred only
on successful fixture paths; native getters on the exact handler are not
instrumented.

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
| Canonical create and authorization | `InventoryProductionPolicyTest`: immediate receipt, late recipient getting creation rather than Tracking quantity, source/route change, ITEM/FLUID admission refusal, and canonical versus sidecar-only removal during a suppressed initial before handoff, with different remaining-audience fallback. |

See [client receipt/chat coverage](presentation.md#immediate-inventory-creation-snapshot-coverage).

### Client creation admission capacity

`ClientInventoryCreationCapacityTest` fills the metadata channel with wire-decoded
receipts and exercises net-zero replacement across physical members of one
double-chest key, long creation quantities, stale/ineligible duplicates and
expiry release. The fixture leaves Tracking channels inactive.

## Patch-only identity and display coverage

See the [item variant contract](../../architecture/presentation/inventory.md#item-variants-and-component-fallback)
and [D0012](../../decisions/D0012-explicit-patch-identity-and-display.md).

| Boundary | Automated locators and scope |
| --- | --- |
| Explicit identity and codec oracles | `InventoryPatchesTest`, `InventoryPatchIdentityTest`, `InventoryItemCodecTest`, `InventoryComponentFidelityTest`, `InventoryVanillaComponentCoverageTest`, `VanillaInventorySourceTest`: native persistent-patch comparison, additions/removals, nested data, PROFILE and collisions. |
| Compatibility and bounds | `InventoryRegistryContextGuardTest`, `InventoryGenericComponentCompatibilityTest`, `InventoryComponentBoundsTest`, `InventoryItemFrontGuardTest`, `InventoryCatalogAdmissionTest`: unfamiliar registered codecs, guards and tree/collision bounds. The front-guard fixture uses an unregistered component; that refusal is a different case. |
| Projection and budgets | `InventoryItemDisplayProjectionTest`, `InventoryItemUnavailableDisplayTest`, `InventoryDisplayWriterTest`, `InventoryS2CPacketTest`: sparse defaults, tombstones, identity-preserving tightening, terminal versus unavailable display, and representative wire sizes. Backend flow starts with frozen keys; the corresponding publisher budget fixture starts with preprojected values. |
| Client isolation and text | `ClientItemDisplayTest`, `ClientItemDisplayOpaqueComponentsTest`, `ClientDisplayTextTest`: explicit value ownership, inherited defaults, callback/cache and text/parser bounds. |

The isolated `OwoDerivedComponentMapProbe` uses a real map from NeoForge owo-lib
`0.12.15.6-beta.1+1.21` as a manually constructed prototype. It compares wrapped
and bare native patches for canonical identity and display. The probe uses seeded
delegate values to check the post-Mixin map shape.

## Resynchronization and budget policy verification

`InventoryS2CPacketTest`, `InventoryBackendTest` and `ClientInventoryTest` locate
offer bounds, cooldown changes, unknown-baseline expiry and buffered multipart
repair. The deterministic waiting cases isolate each dominant term.
`InventoryMemoryBudgetIntegrationTest` and `InventorySettingsTest` distinguish
configurable caps from hard guards and old retained charges; the large tickets
simulate accounting rather than allocating the reported memory. See the
[budget contract](../../architecture/presentation/inventory.md#budgets-queues-and-memory)
and [configuration verification](configuration-ui.md#server-performance-contract-verification).

## Frozen recipient authorization and fluid provider trust coverage

`InventoryFrozenControlTest`, `InventoryOpenedPacketTest` and
`FrozenInitialAdmissionTest` locate current-session authority, per-recipient reset,
wire grants and bounded initial admission. `InventoryProductionPolicyTest`
distinguishes existing Preview and Tracking grants from authorization of a new
`SELECT`/create. See the
[presentation authorization inventory](presentation.md#frozen-recipient-content-authorization-coverage).

## Idle source health scheduling coverage

`InventoryIdleHealthSchedulingTest` uses counted callbacks on backend/runtime
paths for idle Preview/Tracking, overdue/deferred probes, live cadence changes,
invalid recovery and final handoff validation. See the
[scheduling contract](../../architecture/presentation/inventory.md#idle-source-health-scheduling).

## Lane policy hint refresh verification

`InventoryPolicyFrozenDemandRegressionTest` distinguishes changed permission on
the same provider from provider replacement, and locates the on-demand current
grant checks separately from the cached hint. `InventoryProductionPolicyTest`
locates first offer, deferred hints and retired-session retries. The counted
callbacks are behavioral evidence; see the
[hint contract](../../architecture/presentation/inventory.md#lane-policy-hint-and-refresh).

## Resident scope and certified mapping boundary verification

Common and loader `ResidentScopeReadBoundaryTest` cases exercise current-authority
checks at lookup and callback boundaries. Forge/NeoForge
`ResidentScopeReadBoundaryLoaderTest` uses a real native wrapper with revocation
in the last callback. `CertifiedChestFrozenMappingTest` exercises frozen ordered
chest mappings with live-identity and authority controls.

## Immutable publication work reuse verification

`CutWorkReuseTest` locates the detached fragment and tagged-page admission
checks. `InventoryChecksumsTest` and `InventorySyncPublisherTest` locate lane
golden vectors, once-per-cut work, immutable retry and separate delivered evidence.
`InventoryFanoutEncodingReuseTest` checks one encoding of identical projections
while recipient proofs, admission and session state stay independent. These are
operation-local work-count assertions. See the [sync contract](../../architecture/presentation/shared_sources.md#sync-publication).

## Performance monitoring tests

Contract routes: [measurement and sampling](../../architecture/presentation/inventory.md#performance-monitoring),
[HUD projection](../../architecture/presentation/inventory.md#hud-projection-and-presentation),
[monitor controls](../../UI/settings-screen.md#performance-monitor-controls),
[remote telemetry authority](../../architecture/authority/server-config.md#remote-performance-telemetry)
and [configuration verification](configuration-ui.md#performance-monitor-coverage).

### Monitor core

`MonitorSchemaTest`, `MonitorAccumulatorTest` and `MonitorDemandTest` locate
selector identity, independent scope and units, bounded rolling samples,
missing/invalid/saturated values, lifecycle clearing and demand separate from
collection.

### Monitor integration

Tests drive headless paths through the production classes with recording
transports, a business clock or client paint/model fixtures.

| Boundary | Automated locators |
| --- | --- |
| Server sampling and non-interference | `InventoryMonitorBackendTest`, `InventoryMonitorPublisherTest`, `InventoryMonitorSharedTest`: disabled/enable transitions, nested work, counter ownership and unchanged business frames/charges across monitoring states. |
| Client sampling and state | `ClientInventoryMonitorTest`, `ClientPingRuntimeMonitorTest`, `ClientMonitorCollectorTest`, `ClientMonitorStateTest`, `MonitorDisplayModelTest`: real packet apply, separate preparation/paint measurements, generation/demand fences, stale samples and local/remote isolation. |
| Route and lifecycle seams | `InventoryMonitorPacketsTest`, `InventoryMonitorIntegrationTest`, loader `InventoryMonitorPayloadRegistrationTest`, and Fabric/NeoForge `InventoryMonitorDispatchTest`: packet and dispatch seams. `ServerMonitorServiceTest` exercises headless same-listener respawn and connection replacement. |

### Timing attribution

`InventoryMonitorAttributionTest` uses an injected clock to check overlapping
lane intervals, nested ingress, source close, selection/publication attribution
and over-depth omission.

### Allocation and clock checks

- **Checked-in clock assertions.** `MonitorAccumulatorTest`,
  `ClientMonitorCollectorTest`, `InventoryMonitorBackendTest`,
  `ClientInventoryMonitorTest` and `ClientPingRuntimeMonitorTest` assert no
  injected clock calls in the disabled accumulator, collector and exercised
  server/client paths.
- **Checked-in allocation assertion.**
  `InventoryS2CPacketTest#measurementAllocatesNoDisplaySizedBuffersAndWorkspaceScalesWithActualPacket`
  asserts zero current-thread allocation while repeatedly sizing a warmed
  packet.
- **Isolated monitor probe.** A separate harness compares current-thread
  allocation in disabled and enabled primitive monitor API loops, measured
  separately from setup, reset, configuration, scalar wrappers and sample
  publication.

### Monitor queue/publication/read accounting verification

`InventoryMonitorPublisherTest`, `InventoryMonitorReadAttemptsTest` and
`InventoryMonitorSharedTest` exercise production publisher/runtime/queue with a
recording transport: pending and admitted work across reentrant cancellation;
successful, refused and unobserved handoff; paid native/legacy/certified/selection
attempts, failed reads, replay and shared attribution.

### HUD UX coverage

`MonitorNumberFormatTest` locates numeric/byte formatting and signed-long-scale
oracles. `MonitorHudLabelsLocalizationTest` checks compact labels and signatures
across eight bundled resources. `InventoryMonitorHudTest`,
`InventoryMonitorHudCacheTest`, `InventoryMonitorHudStateTest` and
`InventoryMonitorHudAbiTest` locate painter/layout/cache and hook ABI; loader
transformer smoke exercises bytecode. Painter tests use a computed viewport and
top-left row placement.

`InventoryMonitorPreparationDiagnosticsTest` checks invalidation after failed
layout and recovery on retry. `InventoryMonitorHudDiagnosticsTest` exercises
text, flush and scissor cleanup failures, including a second failure during
cleanup. A recording painter supplies the graphics boundary.

### Stable semantic HUD wrapping coverage

`MonitorDisplayModelTest`, `MonitorHudLabelsLocalizationTest` and
`InventoryMonitorHudTest` locate fixed semantic breaks, narrow-width and localized
CJK/Latin wrapping, and row submission at the headless paint seam.

### Stable HUD reservoir UX coverage

`MonitorDisplayModelTest` and `MonitorLayoutStateTest` locate field-level `N/A`,
reserved blanks, retained height, control transitions and lifecycle resets.
`InventoryMonitorHudPreparationTest`, `InventoryMonitorHudAbiTest`,
`InventoryMonitorHudStateTest`, `InventoryMonitorHudCacheTest` and
`InventoryMonitorHudTest` locate per-row width/backing, text/paint ordering,
restoration and reload identity.

## Current preview retry, typed outcome and tracking feedback coverage

| Boundary | Automated locators |
| --- | --- |
| Retry, terminal loss and watchdog | `InventoryPreviewLifecycleTest`, `NativeSelectorContentTest`, `InventoryDispatchIntegrationTest`: attempt retirement, sibling-lane and partial-row retention, late data/regrant fences, selector cancellation and one commit feedback. |
| Typed grammar and backend ownership | `InventoryFailurePacketsTest`, `InventoryFailureReasonTest`, `InventoryDecisionTest`, `InventoryBackendLifecycleTest`, `InventoryBackendTest`: reason and revision grammar, typed outcomes under control/retained-memory pressure, exact old-view cancellation, and replay without a second create. |
| Feedback and diagnostics | `MinecraftLocalErrorSinkTest`, `InventoryFailureLocalizationTest`, `InventoryDiagnosticsTest`, `DiagnosticPolicyTest`, `InventoryProviderLimitsTest`, `InventoryWireLimitDiagnosticsTest`: localized reasons, profile and detail admission, typed capacity versus ordinary corruption, and work isolation. |
| Work and capacity | `InventoryRuntimeScaleTest`, `InventorySyncPublisherTest`, `InventoryMemoryBudgetIntegrationTest`, `MultiVaultPipelineTest`: independent limits, single-use operations, charging on replacement/retirement and concurrent Vault pipelines. [Configuration tests](configuration-ui.md#inventory-and-spatial-selector-configuration) own range and persistence coverage. |

### Minimum-budget delivery

`InventoryMinimumBudgetServiceabilityTest` exercises minimum finite
memory/bandwidth profiles with maximum display/frame settings. A native 128 KiB
singleton reaches the real catalogue, backend, publisher and decoded client
through Preview, selection, first receipt, Tracking and resync. The fixture uses
a recording transport.
