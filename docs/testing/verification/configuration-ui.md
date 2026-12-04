# Configuration and settings UI verification

[Verification index and evidence rules](README.md) ·
[Pending manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)

## Configuration recovery and selection grammar

`BlockDisplayWhitelistTest` covers block-whitelist grammar and evaluation.
`ConfigHandlerResetTest` and `ConfigDefaultsIsolationTest` cover reset and
isolated-default state; `ConfigHandlerDiagnosticsTest`,
`ConfigHandlerPersistenceTest`, `ConfigHandlerVersionTest` and
`ConfigPresentationMigrationTest` cover handler persistence, diagnostics and
migration; `ClientConfigValidationTest` and
`ClientConfigRangePersistenceTest` cover client distance validation;
`TransparentBlockSelectionMigrationTest` covers transparent-selection migration
and guarded writeback; and `ClientChannelCommandTest` covers the
`pingforit channel` command with temporary files and bundled locales. These are
headless model, handler, filesystem, command and resource fixtures; the
reset-isolation, isolated-defaults, distance-validation and
transparent-selection cases are source-reviewed and await a passing run.

The transformation and recovery contracts remain owned by
[configuration revisioning](../../architecture/config/revisioning.md#ordered-migration-and-writeback);
the selection grammar by [client configuration](../../config/client.md).

## Inventory and spatial-selector configuration

`InventorySettingsTest`, `InventoryConfigRangeTest`, `InventoryConfigValuesTest`,
`InventorySettingsPersistenceTest` and `InventorySizeScaleTest` cover the
inventory budget, size-scale and persistence model. `ByteMultiplierDefaultsTest`
covers owning-field fallback, explicit values, unlimited mode and compatibility
APIs; it is source-reviewed and awaits a passing run.

`SpatialSelectorSettingsTest`, `SpatialSelectorMigrationTest`,
`SpatialSelectorStrokeMigrationTest` and `GestureSkipHoldConfigTest` cover
selector settings, migrations, gesture-skip configuration and the
inventory-panel fraction fixtures, including the obsolete keys catalogued by
[client configuration](../../config/client.md#obsolete-keys). The settings
cases include the stroke-bounded deadzone maximum, equality, frozen snapshots,
non-restoring stroke edits and extended trail-opacity clamping.
`SpatialSelectorSettingsTest` covers root-distance normalization against the
stroke; `SettingsScreenInputLayoutTest` covers the Wheel Appearance lower bound
and displayed value after switching pages. The stroke migration covers the 0.5.2
boundary, old-source-only rewrite, target and later retention, malformed-shape
preservation and guarded handler writeback. The positive wheel and target
opacity preference floors and clamping of an explicit zero are covered by
`ClientConfigBoundsTest`; `ClientConfigValidationTest` covers JSON validation and
round trip across those floors alongside a trail-opacity value;
`SpatialSelectorSettingsTest` covers trail-opacity clamping including its zero
Off value, and `ConfigHandlerPersistenceTest` covers the combined load/save
round trip. These are headless model, persistence and handler fixtures; the
inventory-panel fraction fixtures are source-reviewed and await recorded runs.
`ClientConfigBoundsTest` also covers the 400% wheel and target font-size ceilings
and the former 1000% value clamping to them; `SettingsScreenInputLayoutTest`
covers both mounted font-size sliders displaying and reaching the 400% ceiling.
`SpatialSelectorSettingsTest` covers the high-contrast default Off for fresh,
missing and null input, explicit choices and held-snapshot freezing;
`ConfigHandlerPersistenceTest` covers its load/save round trip;
`SettingsScreenInputLayoutTest` covers the mounted toggle updating the preference.
These are headless model, persistence and mounted-screen cases; in-game behavior
remains outside their scope. The render seam's separate zero-alpha inputs are
inventoried under
[selector overlay layout and frame rendering](rendering.md#selector-overlay-layout-and-frame-rendering).

`VirtualPointerSensitivityScaleTest` covers stop ordering, spacing and index
round trips, including out-of-range, nearest-stop and midpoint inputs.
`VirtualPointerSensitivityConfigTest` covers defaults and reset, clamping,
frozen snapshots and filesystem-backed persistence, including loads without a
rewrite and exact off-stop save/reload. Both are source-reviewed headless
fixtures with no execution record here. Runtime eligibility and pointer motion
are covered under
[interaction verification](interaction.md#gesture-shortcut-opening). The
preference contract remains owned by
[client configuration](../../config/client.md#spatial-selector-interaction).
Performance controls are covered under
[server performance contract verification](#server-performance-contract-verification).

## Double-click Danger and inventory stay-open configuration

`DoubleClickDangerConfigTest`, `ClientConfigBoundsTest`,
`DoubleClickDangerWindowMigrationTest`, `SpatialSelectorSettingsTest`,
`ClientConfigLocalizationTest`, `SettingsCategoryCatalogTest` and
`OptionUtilsDecimalTest` cover the window/angle preferences, beta2 migration,
stay-open choice, localization and catalog placement. The beta2 migration
fixtures passed a recorded focused configuration run; the remaining cases are
source-reviewed. These are headless model, handler, codec and resource fixtures.
The transformation and exact values remain owned by
[configuration revisioning](../../architecture/config/revisioning.md#ordered-migration-and-writeback);
screen presentation by
[configuration UI](../../UI/settings-screen.md#input-interaction-controls).

## Server-settings snapshots and updates

`ServerSettingsModelTest`, `ServerConfigUpdateTest`,
`ServerConfigUpdateServiceTest`, the focused server-config packet fixtures,
`ChannelPlaceholderTest` and `ChannelPlaceholderScreenTest` cover the
server-settings request/session model, partial-merge and packet seams, and the
channel hint/page behavior. The channel fixtures await a passing run. These are
headless model, packet and widget seams. The
[transaction](../../architecture/config/changing-server-config.md) and
[wire](../../architecture/network/protocol.md#server-configuration-routes-server-config-request-v5-server-config-update-v5-server-config-snapshot-v5)
owners retain exact field selection and grammar.

`InventoryConfigValuesTest`, `ServerInventoryConfigPacketsTest`,
`ServerConfigVarNumbersTest`, `ServerInventoryDraftTest`,
`BudgetDelayConfigPersistenceTest`, `InventorySettingsPersistenceTest`,
`ServerSettingsModelTest`, `ModIdentityTest` and `ServerCoreTrackingConfigTest`
cover inventory administration, Tracking partition additions, draft and
persistence seams and the packet-facing server core. The update-stage diagnostics
case in `ServerCoreTrackingConfigTest` still needs a recorded run. The later
[logging-control verification](#logging-profile-configuration-and-controls)
records a separate settings UI run.

Each loader's `ServerConfigTransportDiagnosticsTest` exercises the production
config send seam with headless diagnostics.

## Logging-profile configuration and controls

`LoggingProfileConfigTest`, `ServerConfigLoggingProfileTest`,
`ServerSettingsLoggingProfileTest`, `LoggingProfileControlTest`,
`LoggingProfileScreenTest`, `SettingsCategoryCatalogTest`,
`SettingsLocalizationCoverageTest` and `ServerConfigVarNumbersTest` cover the
client and server profile configuration, remote leaf, drafts, controls, mounted
rows, catalog placement and bundled locales. These are headless configuration,
control, mounted-screen and resource fixtures. The focused result and combined
execution are recorded under
[Alt logging profile controls](build-checks.md#alt-logging-profile-controls).

## Performance monitor coverage

The [performance monitor controls](../../UI/settings-screen.md#performance-monitor-controls)
have headless catalog, navigation, model, mounted-screen and localization
coverage in
`SettingsCategoryCatalogTest`, `SettingsNavigationModelTest`,
`LoggingProfileScreenTest`, `ServerSettingsMonitorTest` and
`SettingsLocalizationCoverageTest`. The historical
`MonitorLabelsLocalizationTest` result covered the earlier `MonitorLabels`
vocabulary. The
[build-checks monitor record](build-checks.md#performance-monitor-implementation-and-final-acceptance)
covers implementation and acceptance gates.

### HUD UX redesign coverage

The HUD compact-label vocabulary, formatter, display model, layout, cache, paint
and ABI evidence is owned by
[inventory HUD UX redesign coverage](inventory.md#hud-ux-redesign-coverage).
Related HUD reservoir and wrapping evidence is owned by
[stable HUD reservoir UX coverage](inventory.md#stable-hud-reservoir-ux-coverage)
and [stable semantic HUD wrapping coverage](inventory.md#stable-semantic-hud-wrapping-coverage).
The [HUD UX whole-tree run](build-checks.md#hud-ux-final-whole-tree-verification)
records the Common compile repair and reused loader results. Disabled-path
allocation and clock evidence is under
[hot-allocation and clock evidence](inventory.md#hot-allocation-and-clock-evidence).
The projection contract is
[HUD projection and presentation](../../architecture/presentation/inventory.md#hud-projection-and-presentation).

## Server performance contract verification

The [UI](../../UI/settings-screen.md#server-performance-category),
[configuration](../../config/server.md#inventory-policy-object),
[revisioning](../../architecture/config/revisioning.md#same-version-shape-normalization)
and
[wire](../../architecture/network/protocol.md#server-configuration-routes-server-config-request-v5-server-config-update-v5-server-config-snapshot-v5)
contracts have automated evidence in the
[combined-tree run](build-checks.md#automated-verification-results) for the
earlier numeric surface and in the
[publication-stage run](build-checks.md#tracking-pool-publication-stage-run) for
the v5 and boolean additions.

`InventoryPerformanceOptionTest`, `InventoryPerformanceScaleTest` and
`InventoryConfigRangeTest` cover the performance controls, slider scales and
range parsing headlessly. The five slot sliders add native track coverage at
compact and standard widths. The focused coverage addresses the original
slot-slider fix (`b486c932`) and the later tightened cap (`a3b7f763`); the
pre-fix implementation failed 14 selected tests. Both cases in the persistence
fixture failed against the implementation before the cap was tightened. Focused
Common coverage spans the range, values, persistence, settings, packet, draft,
slider-option, scale, runtime-scale and pooled-backend classes. The runtime-scale
fixture retains its 16,384-address source, 64 physical slots and 512-tick window.
The four-project matrix is recorded in the
[slot-budget final full-tree verification](build-checks.md#slot-budget-final-full-tree-verification).

`PendingMemoryMigrationTest` covers pending-memory migration and guarded
writeback, with unknown-data evidence scoped to that path.
`ServerInventoryConfigPacketsTest`, `ServerConfigVarNumbersTest` and
`ModIdentityTest` cover version-five packet IDs and strict raw fixtures. Their
execution input for the boolean additions is scoped to the publication-stage
run. Source inspection confirms all three loaders register these packets; their
builds compile that wiring, while running-loader and old-peer fallback remain
unexercised. Inventory `OFFER` value-bound evidence is owned by
[inventory verification](inventory.md#resynchronization-and-budget-policy-verification).
The server Performance localization fixtures cover all eight bundled locales.

## Settings-screen navigation, catalog, layout and localization

The [configuration UI](../../UI/settings-screen.md) has source-reviewed model,
catalog, geometry, headless native-widget/list and resource coverage.
`SettingsNavigationModelTest`, `SettingsCategoryCatalogTest` and
`PresentationFieldOutcomeTest` cover navigation, catalog and the server
presentation policy role; the client receive/display policy model and native
placement/focus dispatch remain outside those fixtures. The
[UI contract](../../UI/settings-screen.md#category-layout) owns category and
grouping rules.

`SettingsScreenLayoutTest`, `SettingsRowWidgetsTest`, `SettingsOptionsListTest`,
`SettingsEnumOptionTest`, `SettingsTitleWidgetTest`,
`DeferredActionCoordinatorTest`, `SettingsScreenFocusKeyTest`,
`SettingsListFocusTest`, `InventorySizeOptionTest`, `OptionUtilsDecimalTest` and
`ClientConfigValidationTest` cover layout, native widget/list, focus, codec,
formatting and cooldown-feedback coverage.

`SteppedSliderTest` covers headless integer and float slider projection,
off-stop value and caption retention, and value codecs. The integer edit cases
distinguish no-op and stop-crossing input from direct option edits by counting
setter, save and change callbacks, not file writes. The
[settings-screen contract](../../UI/settings-screen.md#client-slider-display-and-editing)
owns the display and editing rules.

`ClientConfigLocalizationTest`, `SettingsLocalizationCoverageTest`,
`ConfigEnumLocalizationTest`, `InventorySettingsLocalizationTest`,
`BudgetDelayLocalizationTest`, `SpatialInventoryLocalizationTest`,
`SpatialSelectorLocalizationTest`,
`SpatialSelectorSettingsLocalizationTest` and
`PresentationSettingsLocalizationTest` cover localization resources and format
expectations across all eight bundled locales. `ConfigEnumLocalizationTest` is
source-reviewed and awaits a passing execution.

## Assembled settings-screen input and close coverage

`SettingsScreenInputLayoutTest` assembles the production screen and dispatches
native mouse, keyboard, wheel and slider-drag input headlessly, with caption
reflow, dialog recovery and binding/close-path cases. Its mounted sensitivity
slider cases check off-stop caption and value retention with handle projection
through resize and re-entry. They distinguish same-stop input from drag and
keyboard edits, and compare an unchanged source file on untouched close with
the persisted final value after editing.

The seven caption-reflow cases' execution is recorded in the
[combined Java run](build-checks.md#recipientless-tracking-diagnostics-and-caption-reflow-verification),
which also built all three loaders. The additional binding, close and
sensitivity-slider cases are source-reviewed, with no execution record here.
The same headless fixture also covers the linked Center Deadzone and Entry
Stroke Length sliders under mouse drag and keyboard edit, including immediate
deadzone clamping, the refreshed slider cap and no restoration on a later
increase. It also covers the mounted Wheel and Wheel Target Opacity sliders at
their positive minimum, the Trail Opacity slider at zero, and legal off-stop
retention. The fixture injects snapshot, permission, parent-screen, file-writer
and failure state while bypassing GPU, mouse/window and title work.

## Assembled settings-screen resize

`SettingsScreenResizeTest` assembles production widgets and runs four headless
resize cases. Execution evidence is scoped in the
[combined-tree Java verification and loader builds](build-checks.md#terminal-preview-admission-and-settings-resize-run).

## Known automated gaps

- Logging-profile controls still need live Alt/Option activation, keyboard and
  wheel delivery, rendered localized help and a live profile switch.
- The complete settings screen still needs native-list reflow and input, enum
  captions and tooltips, assembled resize behavior, font-driven pair stacking,
  rendered help, wrapping, text entry, footer traversal, GUI-scale resizing,
  Performance monitor mouse dispatch, localized tooltip layout and translation
  quality.
- Client inventory-cap sliders, the Wheel and Wheel Target Opacity floor
  captions, the Trail Opacity Off stop, gesture OFF/disabled presentation and
  compatibility refresh, the constructed disabled state and zero-angle label,
  stay-open input and the local marker display duration label need assembled
  live-screen coverage. Their model, codec, catalog, resource and filesystem
  fixtures cover headless behavior; the complete localized Follow and
  explicit-duration label remains unassembled
  ([configuration UI](../../UI/settings-screen.md#marker-display-duration-option)).
- Inventory administration and server-settings workflows still need live
  administration, screen-level input and focus, scheduler consumption, selector
  integration, real request/response/update handling and read-only viewing below
  the required level; live page navigation and a mixed-version client/server
  pair remain unexercised.
- Performance-monitor controls, mounted rows, compact labels and HUD
  layout/cache/ABI have headless coverage; live permission-provider transitions
  and production sampling are owned by
  [inventory verification](inventory.md#performance-monitoring-coverage-and-production-evidence),
  which also owns the
  [pending production test matrix](inventory.md#pending-production-test-matrix).
