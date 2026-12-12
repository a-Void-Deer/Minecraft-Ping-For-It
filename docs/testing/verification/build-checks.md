# Build checks

[Verification index](README.md) ·
[Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

## Build, source-set and artifact verification

Use the [repository README](../../../README.md#install-build-and-verify) for
wrapper commands and JDK requirements.

| Check | Task | Purpose |
| --- | --- | --- |
| Common tests | `:common:test` | Exercise the shared JUnit Platform suite. |
| Loader tests | `:fabric:test`, `:forge:test`, `:neoforge:test` | Exercise headless fixtures on each loader's classpath. Native tests with additional requirements are listed [below](#native-classpath-verification). |
| Compilation | `compileJava`, `compileTestJava` | Compile main and test source sets against their resolved dependencies. |
| Verification lifecycle | `check` | Run the project's configured verification tasks. |
| API docs | `javadoc` | Generate Javadoc. |
| Loader packaging | `:fabric:build`, `:forge:build`, `:neoforge:build` | Build each loader and its artifacts. |
| Shippable jar identity | `verifyModIdentity` | Build all three loader packages and inspect their expected main jars in `build/libs` for fork metadata, resource and Mixin packaging, and selected legacy references. The effective loader `pingforit.mixins.json` must register `MarkerItemFixedBuffersAccessor`, `MarkerItemLightsAccessor` and the `MarkerItemResourcesMixin` shutdown hook exactly once in its client list and not in its common or server lists. |

Each loader compiles Common Java and packages shared resources. Fabric uses the
common Mixin config and Loom's intermediary refmap; Forge and NeoForge use
loader-local official-Mojmap configs. Archive content and loader launch are
separate check scopes.

## Documentation tooling coverage

| Command | Purpose |
| --- | --- |
| `python -B scripts/docs/broken_link_check.py` | Resolve local links and heading anchors; report external URLs without fetching them. |
| `python -B scripts/docs/count_duplicate_links.py` | Report repeat document links, optionally grouping sections of the same destination with `--ignore-chapter-anchors`. |
| `python -B scripts/docs/tests/test_documentation_links.py -v` | Exercise the shared Markdown scanner and both CLIs with parser, target resolution, Git ignore and UTF-8 process fixtures. Deterministic work checks count operations over finite inputs, rather than measuring runtime or proving full Markdown conformance. |

## Native classpath verification

| Fixture | Classpath and assertions |
| --- | --- |
| `InventoryFluidLoaderIntegrationTest` | An external Gradle init script supplies `fluidSourceIntegration` for each loader's native classpath and selects the fixture with `pingforit.test.fluidLoader`. The fixtures check that re-acquiring a native route with the same detached layout cannot reuse stale source proof, and that a fresh scan recovers after proof is cleared. A Common-only classpath lacks the required loader fixtures. |
| Forge fluid presentation, amount, registry and freezer | Dedicated tests require the patched Forge jar first; `:forge:test` is vanilla-first and lacks the patched `Fluid.getFluidType()` API. The native fixtures exercise `FluidType` descriptions and still textures, native amount handling, registry lookup and freezing. The Forge fluid source selection also uses the patched-first classpath. |
| `FluidPresentationClassSafetyTest`, `FluidRegistryClassSafetyTest` | Use a client-free classpath to check that service discovery and selected failure cases do not require client classes. The registry fixture also exercises discovery through a real service-loader module layer. |

These are headless classpath checks, not Forge ModLauncher/FML or game launch
tests. See [native fluid regressions](inventory.md#native-fluid-boundary-regressions)
for individual test locators.

## Archive content checks

| Artifact or input | What to check |
| --- | --- |
| Main jars | Inspect pool classes and the common tank key in all three loaders; check that the tank topology and resolver are NeoForge-only. Inspect selected production service descriptors, protocol constants and exclusions for test fixtures and foreign-loader packages. |
| Main, source and Javadoc jars | Check that the test network SPI is absent from the loader archives. For shared pool sources, compare selected Forge/NeoForge sources after line-ending normalization and check presence, not text equality, in Fabric's remapped sources. |
| NeoForge creation-snapshot classpaths | Check that the native loader event class resolves on the test runtime classpath and is absent from the compile classpath. This checks class resolution, not FML launch. |

### Slot-budget artifact check

Use `javap -constants` on each loader's shippable jar to check the packaged slot
cap constants. The network and persistence fixtures are listed under
[configuration verification](configuration-ui.md#server-performance-contract-verification).

## Focused test harnesses

| Fixture | Input and assertion |
| --- | --- |
| `PlatformInventoryResidentTest` (Common) | Compare inherited and overridden methods with a generated overlong class name. Refusal at the lookup bound must remain unclassified, not proof of an override. |
| `Log4jDiagnosticOutputBoundaryTest` | Use a synchronous appender fixture to check logger and appender filtering and which escaping output failures are reported as diagnostics self-faults. |
| `InventoryMonitorHudAbiTest` | Check the hook and render contract on mapped target bytecode. The executable gate truth table substitutes only the terminal draw and needs `LoadingModList` bootstrap on the Forge and NeoForge classpaths; the static ABI checks do not require it. |

## Stock-GUI GPU probe

Use stock game assets, real GUI shaders, `GuiGraphics.flush` and production quad
submission in a hidden OpenGL context. Check framebuffer opacity and tint,
queued and following draw order, caller-state preservation, injected-failure
recovery and default uniforms on subsequent stock draws. This exercises the
stock-GUI path, not live Minecraft or a loader launch. See
[base-fluid icon presentation](rendering.md#base-fluid-icon-presentation) for the
headless icon fixtures.

## Verification negative controls

| Fixture | Controlled input | Expected behavior |
| --- | --- | --- |
| `InventoryFluidCoordinatedSourceTest` | Sibling removal during the guarded fluid source's tail authority check; getter or codec reentry | Sibling removal prevents the getter. Reentry refuses the outer read without publishing the provisional value. |
| `InventoryProductionPolicyTest` | Canonical marker or only its sidecar removed at creation handoff | Canonical removal prevents `CREATED` delivery to all recipients; sidecar-only removal preserves the remaining audience fallback. |
| `InventoryTerminalPreviewResetTest` | Transport, byte-budget or retained-memory refusal defers terminal `INVALID` across a same-epoch reset | Retry preserves `INVALID` rather than substituting `INCOMPLETE`. |
| `InventoryPreviewResetLifecycleTest` | A full control queue defers replacement `OPENED` | Deliver the replacement `OPENED` before the retained terminal outcome. |
| `InventoryPreviewResetLifecycleTest` | Old-view `CLOSE` with matching and mismatched session identity | Permit cancellation only for the matching request in the matching session. |
