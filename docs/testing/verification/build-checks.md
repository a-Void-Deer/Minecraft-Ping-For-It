# Build checks

[Verification index and evidence rules](README.md) ·
[Pending manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)

## Build, source-set and artifact verification

Use the [repository README](../../../README.md#install-build-and-verify) for
wrapper commands and JDK requirements.

| Check | Task | Evidence |
| --- | --- | --- |
| Common tests | `:common:test` | Shared JUnit Platform suite. |
| Loader tests | `:fabric:test`, `:forge:test`, `:neoforge:test` | Headless tests on each loader's classpath. See [native test inputs](#native-classpath-verification) for cases needing a separate classpath. |
| Compilation | `compileJava`, `compileTestJava` in the affected projects | Main and test source sets compile against their resolved dependencies. |
| Verification lifecycle | `check` in the affected projects | Runs the project's configured verification tasks. |
| API docs | `javadoc` in the affected projects | Generates Javadoc. |
| Loader packaging | `:fabric:build`, `:forge:build`, `:neoforge:build` | Builds the affected loader and its artifacts. |
| Shippable jar identity | `verifyModIdentity` | Depends on all three loader builds and inspects their expected main jars in `build/libs`. |

Each loader compiles Common Java and packages shared resources. Fabric uses the
common Mixin config and Loom's intermediary refmap; Forge and NeoForge use
loader-local official-Mojmap configs. `verifyModIdentity` checks fork metadata,
resource and Mixin packaging, and selected legacy references. Source/Javadoc
artifacts and wider archive or namespace checks need their own inspection. The
NeoForge build dependency `21.0.143` is on the Minecraft 1.21 line; the jar's
`1.21.1` label identifies the packaged target. Runtime checks are separate.

The build config has no separate Java lint, formatter or static-analysis task.
Record `UP-TO-DATE` outputs as reuse. Use the
[manual matrix](manual-integration.md#pending-manual-and-integration-matrix)
and topic inventories for pending launch, Mixin application and live checks.

## Documentation tooling coverage

| Command | Use |
| --- | --- |
| `python -B scripts/docs/broken_link_check.py` | Resolve local links and heading anchors; report external URLs without fetching them. |
| `python -B scripts/docs/count_duplicate_links.py` | Report repeated document links. Use `--ignore-chapter-anchors` to group links to sections of the same destination. |
| `python -B scripts/docs/tests/test_documentation_links.py -v` | Test the shared Markdown scanner and both CLIs. |

At `8ef60ac7`, the suite passed Markdown parsing, target resolution, Git ignore
and UTF-8 process fixtures. Its deterministic work checks count operations on
finite inputs; their scope is narrower than full CommonMark/GFM conformance or
a general complexity bound. Python AST and compilation checks passed at that
revision. The configured tooling has no separate lint, type-check or formatter.

## Automated verification results

These records describe specific historical inputs. A commit that records
tested patch bytes locates the evidence; current coverage depends on the
checks for the current input. Topic inventories own the regression cases.

### Native classpath verification

| Ordinary task | Cases skipped on the ordinary classpath | Required supplemental input |
| --- | --- | --- |
| `:common:test` | Two `InventoryFluidLoaderIntegrationTest` methods | Loader-native APIs and fixtures in `fluidSourceIntegration` on each loader. |
| `:forge:test` | 14 methods: one presentation, five amount, seven registry and one registry-freezer case | Forge's patched jar first for the dedicated presentation, amount, registry and freezer tasks. |

The native tasks below came from external Gradle init scripts. A pass there
establishes classpath coverage for the method; its ordinary result remains a skip.

#### Supplemental native-classpath verification

| Input | Coverage difference |
| --- | --- |
| `628c033b` | Both Common skip methods passed on all three loader classpaths. |
| `a4ae36fa` and `a6104986` | Seven supplemental tasks covered all 16 ordinary skips, with repeated source methods on three loader classpaths. |

On `a4ae36fa`, Forge `fluidSourceIntegration` failed at bootstrap with
`NoSuchMethodException` for `Fluid.getFluidType()`. Moving the existing patched
jar ahead of the vanilla jar let both methods pass with the same selectors and
other entries. The supplemental run left the ordinary suite and jars unchanged.
An earlier logging supplement and the monitor classpath experiment have their
own scopes below.

#### Native fluid boundary and presentation verification

At `b30c0f1e`, the native fluid source and Forge `FluidType` presentation
methods passed on dedicated classpaths. Gradle initially rejected the external
class-safety task because it lacked a dependency on `:forge:processResources`;
adding that edge to the init script allowed the remaining task to execute on
the same inputs. Selected loader registration and fixture/package checks
covered the main jars.

#### Lane policy, native amount and icon opacity verification

At `27bbb83d`, dedicated native tasks covered two Common source skips and six
Forge presentation/amount skips. The Gradle matrix includes the headless icon
tests; the [stock-GUI GPU probe](#stock-gui-gpu-probe) used a separate runner.

#### Fluid tank grouping and presentation verification

At `e281aaa4`, the two Common source methods passed in each loader's dedicated
task. Archive checks distinguished the common tank key from the NeoForge-only
topology/resolver and inspected fixture exclusion. The matrix predates the
shell-filter cases.

#### Shell-filter tank verification

The tank/Vault selection and `:neoforge:cleanTest :neoforge:check :neoforge:build`
passed with reused production compilation and jars. The record identifies the
selection and tasks; the exact worktree revision is unknown. The
[tank integration coverage](integrations.md#fluid-tank-topology-grouping-and-presentation)
describes the headless submission boundary.

### Archive and shared source-set checks

#### Archive content checks

These checks add selected package evidence to `verifyModIdentity`.

| Scope | Input and boundary |
| --- | --- |
| Certified active join and validation | At `a7fa3315`, the matrix passed and inspection located the pool classes in each main jar. Selected Forge and NeoForge sources matched after line-ending normalization; Fabric checks established source presence after remapping. Failed fixture/bootstrap attempts and their stale reports are separate from that result. |
| Test-SPI exclusion | At `27bbb83d`, inspection checked production service registrations and verified that the test network SPI stayed out of the nine main, source and Javadoc loader jars. |
| Creation-snapshot packaging | The tested input was `0b6b279d` plus the uncommitted creation-snapshot patch. Inspection checked service descriptors, protocol constants and fixture/foreign-loader exclusion. The NeoForge test resolved a real loader `4.0.21` event class at runtime only. The external classpath tasks covered the ordinary skips and separately passed cold-WATER and registry-module checks. No FML launch was performed. |

#### Patch-only full-tree matrix

All four project `test` tasks, all three loader `build` tasks and
`verifyModIdentity` passed. The evidence identifies only the D0012 patch-only
identity/display feature tree and task scope; no corresponding revision or
shared report is recorded. See the
[inventory coverage](inventory.md#patch-only-identity-and-display-coverage-and-live-gaps)
for the covered behavior.

#### Tracking pool publication-stage run

The project tests and loader package checks at `0c0b61c3` cover the v5
configuration and pool publication changes. The focused certified-validation
measurements use [different inputs](inventory.md#certified-validation-measurements).

### Fixture, compiler and harness boundaries

#### Common resident fixture-path run

On the test-only patch recorded in `6e1facb7`, `PlatformInventoryResidentTest`
and `:common:check` passed. The shortened fixture namespace reduces
checkout-root sensitivity when compiling and loading the fixture. Loader
builds were outside scope.

#### Terminal Preview admission and settings-resize run

The focused Common tests and loader matrix passed on the combined terminal
Preview and resize inputs recorded in `01674023` and `f76ce30b`. See also the
[isolated resize control](#verification-negative-controls).

#### Recipientless Tracking, diagnostics and caption-reflow verification

The focused caption-reflow selection and combined Java/loader checks passed
on the inventory input from `1964901d` and screen changes recorded in `7e42d389`.

#### Logging-profile final combined acceptance

| Input or check | Scope |
| --- | --- |
| `Log4jDiagnosticOutputBoundaryTest` | The isolated synchronous output fixture passed; loader builds were outside the Common stage's scope. |
| `b8178699` | Three loader builds and patched-first Forge coverage of the 14 ordinary skip methods, before the reentry fix. `verifyModIdentity` was outside scope. |
| `bce5bc07` | The reentry acceptance rebuilt NeoForge jars and ran identity; other projects reused same-input test outputs. The patched-first results belong to the earlier input. |

#### Alt logging profile controls

Focused settings tests and the loader matrix covered the control patch in
`71de6ebe`. Archive checks covered the UI classes and eight locale resources.
That revision identifies the patch; two later-changed Create files lacked
recoverable test-time bytes for a whole-tree comparison.

#### Inventory initial-admission and terminal-reset final verification

The external evidence init failed while configuring `buildSrc`. Restricting it
to the root build let the standard matrix run on the same sources, now located
by `a6104986`. Its [native task supplement](#supplemental-native-classpath-verification)
and [negative controls](#verification-negative-controls) are separate checks.

#### Inventory reset regression final verification

The patch recorded in `02ec9aaf` has ordinary test evidence with the native
skip points still open on that input. See the
[reset and admission controls](#verification-negative-controls).

#### Performance monitor implementation and final acceptance

| Gate | Distinct failure and valid input |
| --- | --- |
| Javadoc | An unescaped `&&` blocked all four Javadoc tasks. |
| Common tests | Creation fixtures failed; cold C2 string resolution affected `InventoryS2CPacketTest`'s strict allocation measurement. Warmup moved outside the measured window. |
| Forge tests | Global-channel registration collided. A separate patched-first experiment failed tests and bootstrap, leaving the native skips open for this input. |

Those failures blocked the dependent build and identity gates. They passed on
the repaired inputs recorded in `251f58c5`, with Fabric and NeoForge test
results reused from the earlier attempt. The foundation baseline is `f24b5b30`.

#### HUD UX final whole-tree verification

The new Common fixture used Gson `Strictness`, absent on the resolved Gson
2.10.1 classpath, so the first attempt stopped at Common test compilation. The
test-only API correction in `c2fc8756` let Common tests run; loader results came
from the preceding attempt. Locale and format controls were
[separate](#verification-negative-controls).

#### Inventory monitor queue/publication/read accounting verification

The green matrix on the `c2fc8756`-based input missed observer ownership and
ledger rotation faults. The worktree recorded by `9bcbd76a` passed with the
new detectors. The [accounting coverage](inventory.md#monitor-queuepublicationread-accounting-verification)
scopes the enabled/disabled-path measurements.

#### Stable HUD reservoir UX whole-tree verification

| Check | Input and boundary |
| --- | --- |
| Semantic wrapping | Headless wrapping checks passed on the earlier `447f7415` input. The painter check uses a computed viewport. |
| Reservoir and loader gates | `27778fd7` is the later input. Static ABI checks used all mapped targets; the focused Forge/NeoForge run omitted the truth-table case requiring a bootstrapped `LoadingModList`, which ran on Common and Fabric. |
| Stale-sample model | An isolated headless model check exercised compact controls and the return to active rows. See [reservoir coverage](inventory.md#stable-hud-reservoir-ux-coverage) for the named model fixtures and pending live HUD checks. |

### Acceptance scope and retained gaps

#### Provider trust and frozen authorization final verification

The standard matrix for
[D0019](../../decisions/D0019-provider-trust-and-frozen-recipient-authorization.md)
passed on the patch recorded in `a4ae36fa`; the commit locates the tested bytes.
Earlier Create, policy and frozen-grant failures preceded acceptance. Focused
delivery attempts stopped at compilation, so delivery evidence comes from
the final full suite. See the [native supplement](#supplemental-native-classpath-verification)
and [presentation's live gaps](presentation.md#frozen-recipient-content-authorization-coverage-and-live-gaps).

#### ITEM redundant-work final verification

The standard matrix for `0d9f8411` used same-input Fabric and Forge results;
native supplements were outside scope. Earlier policy assertion and compile
failures preceded acceptance. The two revisions used matched benchmark inputs
but different Common regression selections. For the measured paths, see the
[inventory measurement scope](inventory.md#certified-validation-measurements).

#### Final full-tree verification

At `7d64670c`, Common tests (including minimum-budget acceptance) and
`verifyModIdentity` ran fresh and passed. The matrix reused loader test and build
results with matching production inputs; MultiVault passed in that prior NeoForge
run. The [inventory acceptance scope](inventory.md#current-preview-retry-typed-outcome-and-tracking-feedback-coverage)
identifies the tested lifecycle, diagnostic and capacity boundaries.

The superseded `fe8313c6`-based snapshot had Common and NeoForge test failures
that blocked their checks, the NeoForge build and identity. In a separate
attempt, a JDK 21 C2/javac crash blocked tests. The accepted run limited tiered
compilation via Gradle JVM arguments (`-XX:TieredStopAtLevel=1`); the global
`JAVA_TOOL_OPTIONS` form polluted the `EmergencyWriter` subprocess stderr check.

#### Slot-budget final full-tree verification

The four-project matrix at `a3b7f763` included the tightened-cap network and
persistence cases added after `b486c932`. Common and NeoForge reused same-input
compilation. `javap -constants` confirmed the tightened values in each loader's
shippable jar. Diagnostic-fault messages were expected fixture output.

#### Stock-GUI GPU probe

The separate probe used icon inputs matching `27bbb83d`, stock 1.21.1 assets,
real GUI shader/flush/quad submission and a hidden OpenGL context.
Focused JUnit and framebuffer/state checks passed for opacity, tint, draw
ordering and recovery. Subsequent stock draws re-established default uniforms;
the probe establishes stock-GUI behavior within that context.

### Verification negative controls

| Scope | Distinct failure or evidence limit |
| --- | --- |
| Logical container receipt | Pre-fix control detected the receipt identity mismatch; the receipt selection passed on `735a1e8b`. |
| Settings resize | The isolated pre-fix bytecode control exposed the resize bug. The combined passing input is located under [settings resize](#terminal-preview-admission-and-settings-resize-run). |
| Guarded fluid source | Pre-fix controls detected guarded-tail and getter/codec reentry faults. The [provider-trust matrix](#provider-trust-and-frozen-authorization-final-verification) locates the repaired input. |
| Initial admission and terminal reset | An out-of-range Preview period failed fixtures. Controls distinguished `INVALID` from `INCOMPLETE` and caught canonical marker removal during creation; the sidecar-only controls passed. |
| Inventory reset | Intentional failures covered strict-view `CLOSE`, terminal `INVALID` before replacement `OPENED` and the admission trigger. The frame-count check established only frame count. A below-minimum slot value normalized to the minimum and failed its fixture. |
| Monitor | Selected pre-fix cases detected attempt and attribution faults; later accounting controls exposed publisher ownership and ledger rotation defects. |
| HUD locale and format | A pre-wrapping resource check detected Chinese accepted/phase label collisions and German ratio spacing; the resource-only repair passed that selection. This covers resources and formatting. |

## Verification limitations

Builds can pass with Javadoc, mapping/Mixin, compiler or Gradle warnings.
Headless test initialization can log atlas diagnostics. For separate fixture
scopes, see the [isolated real-jar checks](inventory.md#patch-only-identity-and-display-coverage-and-live-gaps)
and [named-host Mixin probes](inventory.md#inventory-preview-and-tracking-foundation).
Installed providers, live rendering, multiplayer and performance need live
evidence.
