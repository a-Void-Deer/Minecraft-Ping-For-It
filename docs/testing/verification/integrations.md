# Integration verification

Use the [verification index](README.md) for the global evidence rules and the
[pending manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)
for scenarios that remain pending.

Test class names locate the automated checks. Sections note a distinctive
fixture input where it affects the evidence. [Known automated gaps](#known-automated-gaps)
and [Sable-specific gaps](#sable-specific-gaps) list the live evidence still
needed; named execution links identify prior runs.

## Shared exception diagnostics

The behavior contract is owned by
[diagnostics and logging](../../architecture/logging.md).

`SafeExceptionReportTest`, `DiagnosticPolicyTest`, `Log4jDiagnosticBackendTest`,
`DiagnosticFaultReporterTest`, `DiagnosticEmergencyWriterProcessTest`,
`DiagnosticsTest` and `GlobalExceptionLoggingTest` cover the explicit-side
profile pipeline, bounded exception formatting, self-fault reporting, owned
logger levels, the emergency writer over the real standard-error descriptor,
and the public explicit-side and `Global` routes. Fixtures use recording sinks,
a test appender, an injected output stream and a child JVM.

The [logging-profile run](build-checks.md#logging-profile-final-combined-acceptance)
records `Log4jDiagnosticOutputBoundaryTest` on an earlier input. The added
profile, self-fault, backend and public-route cases still need a recorded run.

## Optional failure diagnostics

`IntegrationFailureDiagnosticsTest` covers once-only integration disable, the
tested Sable fallback and domain-approved calls, and asynchronous Distant
Horizons completion with a throwing callback. `ExternalBlockRegistryDiagnosticsTest`
covers throwing and null-result providers across validation, materialization,
refresh, name, observation and read-source dispatch. Both are guard and
completion seams with fake providers and uninitialized server/level tokens;
separate headless Distant Horizons trace coverage and its live gap are
inventoried under [capture and acceptance range](interaction.md#capture-and-acceptance-range)
and [interaction gaps](interaction.md#known-automated-gaps).

## NeoForge logging-profile lifecycle and loader diagnostics

The NeoForge integration suite covers explicit-side logging-profile behavior at
Create registration, optional registration, entity-outline reporting and
presentation call sites through constructed lifecycle and injected-logging
fixtures. `CreateRegistrationLifecycleTest`,
`CreateAdapterLifecycleDiagnosticsTest`, `NeoClientOptionalRegistrationTest`,
`CreateEntityOutlineDiagnosticSeverityTest`,
`CreateEntityOutlineDiagnosticsTest`, `CreatePresentationLoggingProfileTest`,
`LoaderDiagnosticScopeTest` and `CreatePresentationFactoryCompatibilityTest`
cover lifecycle, probe/severity, disclosure/deduplication, client/server profile
isolation and presence/absence compatibility.

The NeoForge lifecycle cases still need a recorded loader test run.

## Create presentation adapters

NeoForge Create adapter seams cover the optional summary route.
`CreatePresentationAdapterTest`, `CreatePresentationRegistrationTest`,
`CreatePresentationCollectorBudgetTest`, `BoundedCreateSummaryTest`,
`CreatePresentationMixinPluginTest`, `CreateCachedKineticPreviewTest` and
`CreatePresentationKineticDiagnosticsTest` cover the optional summary route's
adapter, registration, budget, gate, cached-accessor and kinetic-diagnostic
seams through constructed and bytecode fixtures.
`CreateMixinLoaderGateTest` reads the resolved compile-only Create artifact and
drives both production plugins through the actual ModLauncher bytecode provider
and the repository's test-classpath Mixin provider. `CreatePresentationExternalBlockTest`
covers the production `observeSource` routing seam with a recording
`SourceAccess`.

The common presentation evidence and its live-world boundaries are recorded
under [presentation snapshot negotiation, policy and adapters](presentation.md#presentation-snapshot-negotiation-policy-and-adapters).

## Vault topology, grouping and presentation

`CreateVaultTopologyTest` covers member hits, rejected topology and recovery
using detached metadata. Its read counter measures loaded-metadata lookups
within a single topology operation. `CreateVaultProductionBoundaryTest`
exercises compiled topology, platform and resolver paths with the resolved
Create archive in an isolated loader, retaining actual metadata getters and client
read/write methods while replacing initialization-heavy ancestors. It covers
the server creation, grouping, marker/wire/client and lazy-registration paths,
with frozen audience/lifetime and a shared subject snapshot.

The behavior owner is
[Create Vault topology](../../integrations/create.md#vault-logical-target-and-presentation-topology).
Inventory sharing is under
[logical container quotas and scan sharing](inventory.md#logical-container-quotas-and-scan-sharing).

## Fluid tank topology, grouping and presentation

`CreateFluidTankTopologyTest` covers cell validation, including strict
interiors, across all widths and sampled tall structures.
`CreateFluidTankProductionBoundaryTest` covers the production optional route,
filtered publication and shell fallback using existing chunks and instantiated
block entities.

The harness uses recording ancestors and callbacks. Shell-fallback coverage
stops short of `EMPTY`/`FAILED` source outcomes, which common coverage and the
runner tests cover. The structural rule is owned by the
[tank topology contract](../../integrations/create.md#fluid-tank-logical-target-and-presentation-topology).
`CreateVaultProductionBoundaryTest` also covers the neighboring
topology/registration regression. Execution scope is in [build
checks](build-checks.md#shell-filter-tank-verification); the earlier
[tank combined-tree run](build-checks.md#fluid-tank-grouping-and-presentation-verification)
predates the shell-filter cases.

Common identity, wire and source-gate coverage is inventoried under
[identity authority](identity-authority.md#logical-container-identity-and-authority),
[presentation transport](presentation.md#logical-target-wire-coverage) and
[container rendering](rendering.md#container-presentation-subjects).

## Native fluid presentation

Fabric's `FluidPresentationServiceTest` crosses native attribute and
render-handler APIs for base descriptions and still sprites, including
overrides, handler failures, discovery and sprite replacement. Forge's version
covers discovery and atlas-independent construction; its native `FluidType`
description and base still-texture case uses the patched integration classpath,
and execution scope is recorded in the
[combined-tree and native-classpath execution](build-checks.md#native-fluid-boundary-and-presentation-verification).

NeoForge's `CreateFluidPresentationArchiveTest` inspects the tested
Create/embedded Registrate tea-registration chain through `fluid.create.tea`
and its still-texture assignment, then crosses the production loader ports, the
server freezer and localized client projection with an exact long amount.

## Create content preview

`CreatePreviewReceiptStateTest`, `CreatePreviewMixinPluginTest` and
`CreateSableContentPreviewTest` cover receipt/invalidation, a constructed
receipt gate, candidate-aware collection, budget and committed-only adapter
behavior. Common [target content preview evidence](presentation.md#target-content-preview)
records the headless and live-validation boundaries.

## Create raycast seams

The common [exact entity-local picking
evidence](interaction.md#exact-entity-local-picking-and-create-raycast-seams)
owns shared geometry coverage. Create-specific coverage exercises the
Create-free contraption engine and lazy Create adapter/loading seams with
delegate-unavailable behavior. `CreateContraptionNativeBoundsTest` drives the
production reflective lookup helper with stand-ins;
`CreateContraptionRaycastAdapterTest` covers the shell-loading failure report.

## Aeronautics rotor coverage

Headless adapter, engine and lifecycle checks cover the Aeronautics integration;
the [Aeronautics contract](../../integrations/aeronautics.md) owns the rotor
rules and failure branches. `AeronauticsPropellerRaycastAdapterTest` covers
rotor identity and metadata, registration, lazy delegate ownership and accessor
isolation. `AeronauticsPropellerRaycastEngineTest` covers the normal/gyro engine
trace, transformed shape and sweep inputs, and scan coverage.
`NeoClientAeronauticsLifecycleTest` covers client initialization, registration
retry, teardown and lifecycle reporting. The [frame-aware marker and outline
placement](rendering.md#frame-aware-marker-and-outline-placement) evidence
covers marker projection and dispatcher placement; existing Create tests guard
the four Create IDs.

## Sable integration coverage

The linked [Sable integration](../../integrations/sable.md) topic owns
[client capture and presentation](../../integrations/sable.md#client-capture-and-presentation),
[server validation and materialization](../../integrations/sable.md#server-validation-and-materialization),
[server information sampling](../../integrations/sable.md#server-information-sampling)
and [refresh lifecycle](../../integrations/sable.md#refresh-lifecycle).

`SableClientCompanionAccessContractTest` pins the access symbol;
`SableExternalBlockLocatorTest` covers locator codecs.
`ExternalBlockServerProviderRegistryTest`, `SableExternalBlockAuthorityTest`,
`SableExternalBlockObservationTest` and `SableBlockReadSourceTest` cover
production validation, materialization, refresh, observation, release and
read-source dispatch with fake access and in-memory tracking state.
`ExternalBlockFramePresentationTest` and `SableSupplementalRaycasterTest` cover
external frame presentation and transformed picking with a synthetic bound
plot, real Companion poses, native shapes and recording sublevel ports.
`SableEntityFramesTest`, `SableClientEntityFramesTest`,
`SablePickingAccessTest` and `PickingFrameContextTest` cover detached logical
frames, render interpolation, frozen picking proof and optional-scope fallback.
`SableObservationFailureDiagnosticsTest`, `SableRefreshLogGateTest`,
`SableDiagnosticsTest`, `SableServerDiagnosticsTest`,
`SableClientDiagnosticsTest` and `SablePresentationLogGateTest` cover
cause-bearing warnings, linkage handling, lazy fields and descriptor discovery.
The refresh log gate is a pure gate test without a refresh operation or sink.

Shared affine-frame and candidate-comparison coverage is inventoried under
[exact entity-local picking](interaction.md#exact-entity-local-picking-and-create-raycast-seams);
external frame details under
[external block frame presentation](rendering.md#external-block-frame-presentation).
The Vault and fluid-tank production boundary tests are ordinary-topology
coverage, not external-target evidence. Source/API review input covered Sable
`2.0.5`/`2.0.6`, Sable Companion `1.6.0`, Aeronautics `1.3.2` and Create
`6.0.10`. Live Sable evidence is listed under
[Sable-specific gaps](#sable-specific-gaps).

## Simulated integration coverage

Executable stand-in resolver tests cover paired-owner, facing, powered-owner and
owner-identity resolution, including handled-empty results. Static guards cover
production registry identities and optional registration wiring.
`SimulatedRegistryDiagnosticsTest` covers the production-used lookup helper with
injected callbacks.

## Optional rendering structural coverage

Common tests cover class loading without optional dependencies, empty versus
positive geometry output, coordinate transforms and environment policy.
`FlywheelInstanceResolutionTest`, `CreateFlywheelGeometryAttemptTest`,
`CreateFlywheelDiagnosticEvidenceTest`, `FlywheelDiagnosticsTest`,
`CreateEntityOutlineDiagnosticGateTest` and
`CreateEntityOutlineBackendProbeTest` cover attempt-local resolution,
geometry/diagnostic evidence, admission/heartbeat behavior and the cached
backend probe. Static guards cover optional reflective registration,
loader-specific host API bindings, integration wiring, and the optional
visualization mixin's target and injection signature.

## Known automated gaps

Evidence needed:

- **Launched diagnostics:** deployed appenders, layouts and asynchronous logging,
  filter selection, loader `DEBUG` placement and startup, emergency-writer
  behavior, and explicit-side disclosure at every optional-integration call site.
- **Mixed-version behavior:** optional-integration loading, registration and
  compatibility outside the test-classpath fixtures.
- **Live multiplayer:** marker delivery and synchronization for logical-container,
  Sable external and Aeronautics targets.
- **Installed Create data:** a launched loader with a live collector or handler,
  applied cached-accessor and receipt mixins, installed block-entity and
  contraption reads, live native bounds, a live block capability, installed
  Create synchronization, production collector per-member checks, real Vault/tank
  controller and member structures, and logical-container packet ordering.
- **Create and fluid rendering:** in-game tank shell appearance, strict-interior
  invisibility, wall-adjacent behind-block outlines, actual BER/baked models,
  real-neighbor occlusion and GPU output; full `AllFluids` registration, live
  resource reload and dedicated-server launch.
- **Create display:** compare the cached total on the in-game goggles/HUD with
  an authoritative recapture after the source changes.
- **Tank live topology:** observe tank splits and merges, and measure update
  cost in a running world. [Fluid inventory coverage](inventory.md#fluid-inventory-coverage)
  provides the headless work-count comparison.
- **Flywheel and visualization:** live Flywheel handle resolution, backend
  discovery, visualization support, entity dispatch, large-water-wheel master
  resolution, once-only dispatcher execution, nested mask-scope cleanup, and live
  world-aware model-data flow, culling, pose restoration and geometry emission.
- **Aeronautics:** a launched Aeronautics/Create/Sable/Flywheel set, an actual
  virtual transform, normal/gyro, sublevel, marker, outline, content, unload and
  performance behavior.
- **Simulated:** live registry lookup, a running loader lifecycle, an installed
  runtime and in-game presentation.
- **Create entity-outline full report:** construction and delivery in the private
  diagnostic path; the admission gate and backend probe have headless coverage
  above.

## Sable-specific gaps

Live Sable evidence needed:

- installed-Sable API compatibility and client capture/presentation against a
  live sublevel, including the established
  [logical-anchor/render-pose boundary](../../integrations/sable.md#client-capture-and-presentation),
  installed plots, parent-level chunks and rendered external frames;
- live server information sampling through the production registry and provider
  against a real `ServerLevel` and loaded sublevel: tracking-point relocation,
  sublevel rotation/translation, state or registry change, unload/reload,
  no-force-load behavior, and marker/session lifetime;
- live materialization, tracking-point reference counting, rollback and release,
  including the empty-audience cleanup path documented under
  [server validation and materialization](../../integrations/sable.md#server-validation-and-materialization);
- live-sublevel refresh through the available, temporarily unavailable and
  invalid outcomes in the
  [refresh lifecycle](../../integrations/sable.md#refresh-lifecycle);
- the additive content read source against a live runtime: companion containment
  and unique-id membership reflection, live sublevel identity and loaded-member
  checks, a live multi-member capability, and content-read diagnostics;
- a live client/server content preview through the wheel's Details branch:
  received-chunk and pending-prediction gates, bounded server fallback, and GUI
  and network delivery;
- installed external presentations of the optional scoped Create door,
  large-water-wheel and Simulated docking-connector resolutions, plus installed
  Sable or Aeronautics containment, actual render/logical poses and a
  Create-contraption native view;
- server-authoritative names and fail-soft behavior at the boundaries owned by
  [Sable](../../integrations/sable.md#names-permissions-and-diagnostics) and
  [target validation](../../architecture/authority/target_validation.md); and
- wall-clock performance over a large live sublevel set.

The provider-confirmed external inventory-source gap is recorded under
[inventory preview and tracking foundation](inventory.md#inventory-preview-and-tracking-foundation).
