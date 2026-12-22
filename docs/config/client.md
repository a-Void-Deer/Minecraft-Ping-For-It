# Client configuration

This topic owns the complete persisted client-file catalogue, file grammar, local
authority boundary, and shared client/server version-marker grammar. It does not
define the server field catalogue, server acceptance, marker-lifetime authority,
configuration recovery, or configuration-UI workflow.

## File, metadata, and locality

The client configuration file is `pingforit.json`. Its persisted fields are
catalogued below. `pingforit-version` is an additional handler-owned metadata
key rather than a catalogued field; its format is owned by
[Version marker](#version-marker), while comparison, migrations, and recovery belong to
[configuration revisioning](../architecture/config/revisioning.md).

Every setting below is client-local. It can affect local input, capture, or
presentation but cannot grant server range acceptance or alter server marker
lifetime. A chosen channel is notified to the server when applicable, but the
server remains authoritative for its own channel acceptance and marker state;
see [target validation](../architecture/authority/target_validation.md).

## Version marker

This format applies to both the client and server configuration files.

An existing configuration file must parse to a JSON object containing
`"pingforit-version"` as a string. A missing marker, `null`, a non-string
primitive, an object/array marker, or a blank string is invalid before version
parsing begins. The string must then match the Ping For It version grammar.

The full-string grammar is:

```text
\A([0-9]+)\.([0-9]+)\.([0-9]+)-pfi-([A-Za-z0-9]+)\z
```

It has three nonnegative decimal digit sequences (each permits leading zeros and
arbitrary width), the lowercase literal `-pfi-`, and a nonempty ASCII
alphanumeric qualifier. There is no trimming: whitespace or any other extra
character makes the string invalid. For example:

| Valid | Invalid |
| --- | --- |
| `0.3.0-pfi-beta1` | `0.3.0` |
|  | `0.3.0-beta1` |
|  | `0.3.0-PFI-beta1` |
|  | `0.3.0-pfi-beta.1` |

Version comparison, migration, serialization, protection, and recovery are owned
by [configuration revisioning](../architecture/config/revisioning.md).

## Persisted field catalogue

Numbers use JSON numeric form. Units are stated where meaningful.

### Sound, reach, and local presentation

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `pingVolume` | number | Local ping-sound volume. |
| `pingDistance` | number | Local capture-distance preference. [Range](../architecture/picking/range.md) owns its interaction with native and server limits. |
| `itemIconVisible` | boolean | Whether item-icon presentation is visible. |
| `itemIconBackplateVisible` | boolean | Whether the translucent Ping Type-colored HUD backplate behind an authorized item icon is drawn; enabled by default as a visibility aid. [Marker HUD drawing](../architecture/rendering/hud_marker.md) owns its painted form. |
| `directionIndicatorPosition` | `OFF`, `CROSSHAIR`, or `SCREEN_EDGE` | Local off-screen direction-indicator mode; [Direction-indicator safe area](#direction-indicator-safe-area) owns its behavior. |
| `directionIndicatorRadius` | integer, GUI pixels | Requested crosshair-mode pointer distance. Values within the supported interval are used exactly, even between slider stops; only out-of-range values are clamped. |
| `pingIconScale` | number, multiplier | Marker icons and optional item backplates, both on screen and beside a pointer, plus the direction arrows themselves. |
| `pingTargetTextScale` | number, multiplier | Target name. |
| `pingDistanceTextScale` | number, multiplier | Distance text and the author's portrait in compact mode. |
| `pingExtraTextScale` | number, multiplier | Dropped-item count beside the name, property labels such as health, and item and fluid tracking rows. |
| `pingAuthorLabelScale` | number, multiplier | Standalone author name and portrait. |
| `markerNameColorEnabled` | boolean | Use the marker color for the target name when there is no active displayable content. Default health and unmarked item counts allow name coloring. |
| `preserveColoredTargetNames` | boolean | When name coloring applies, preserve the whole name if any part has an explicit color. |
| `markerContentColorEnabled` | boolean | Use the source marker's color for selected properties and inventory tracking, including either selected part of the [dropped-item name line](../architecture/rendering/hud_marker.md#dropped-item-hud-line). |
| `maxTargetInfoLines` | integer, rows | Shared limit for health, property and inventory tracking rows across all visible markers for one logical target. `0` hides these rows while updates continue. The name and dropped-item count use no slots. See [HUD row allocation and color precedence](../architecture/rendering/hud_marker.md#target-information-rows-and-colors). |
| `configurationNoticeSize` | number | Local visual size for target-selection toggle notices. |
| `cooldownFeedback` | `ACTIONBAR`, `CHAT`, or `HIDDEN` | Local placement of the courtesy-cooldown notice: the action bar, the chat, or no visible notice. This is a display preference and does not change the courtesy gate; [ping feedback](../UI/ping-feedback.md#courtesy-cooldown-notice) owns the notice's trigger, text, and color. Its persisted spelling uses the uppercase enum value. When decoding persisted input, an explicit `null` or unknown value normalizes to the default placement; a missing field is initialized by the config model. |
| `markerDisplayDuration` | integer, seconds | Local marker-display-duration preference. A nonzero value is the local display duration in seconds; serialized `0` means each marker follows its frozen server-side duration, rather than a literal zero-duration display. [Client marker state](../architecture/markers/client-state.md) owns the resulting state behavior. |
| `raycastDistance` | number | Native local raycast cap; [range](../architecture/picking/range.md) owns capture-range composition. Its current screen exposure is owned by the [configuration UI](../UI/settings-screen.md). |

`pingDistance` and `raycastDistance` accept zero. A negative value restores
only that field's default.

Each marker scale is an independent positive decimal multiplier. Fields still
missing or `null` after [migration](#obsolete-keys) use their defaults. Only
values outside the supported interval are clamped; values between editing
stops are retained exactly. During loading, each clamped scale produces a
client `WARN` at [the `NORMAL` profile](../architecture/logging.md#profiles-and-disclosure)
or higher, identifying the field, supplied value and effective limit. The
[configuration UI](../UI/settings-screen.md#client-slider-display-and-editing)
owns handle projection and stop-crossing edit behavior.

### Press, wheel, and cancellation interaction

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `wheelHoldMillis` | number, milliseconds | Long-press threshold; [timing relationships](../architecture/input/long-press.md) and [capture-time consumption](../architecture/picking/capture.md#baseline-release-and-actual-wheel-opening) own its behavior. |
| `longPressCompatibilityMode` | boolean | Enables the narrow rapid/deferred compatibility sequence; [long-press compatibility](../architecture/input/long-press-compatibility.md) owns its behavior. |
| `longPressCompatibilitySliceMillis` | number, milliseconds | Compatibility adjacency slice. [Long-press timing](../architecture/input/long-press.md) owns its relation to the effective hold threshold. |
| `cancelHalfConeAngleDegrees` | number, degrees | Half-angle for local own-marker cancellation; [wheel](../architecture/picking/wheel.md#cancel-marker-selection) owns candidate selection. |
| `doubleClickDangerWindowMs` | number, milliseconds | Adjacent-press window for deriving repeated short-press `danger` creates; [double-click Danger](../architecture/input/double-click-danger.md) owns qualification and the adjacent-edge comparison. |
| `doubleClickDangerAngleDegrees` | number, degrees | Angular tolerance for that gesture; [double-click Danger](../architecture/input/double-click-danger.md) owns the comparison, its zero-disabled meaning and the angle derivation. It is independent of `cancelHalfConeAngleDegrees` and never configures own-marker cancellation. |
| `wheelOpacity` | number, percent | Local opacity input for the selector's visual underlay. |
| `wheelTargetOpacity` | number, percent | Local opacity input for text-bearing selector frames, covering their labels and both their background and foreground composition. |
| `wheelFontSize` | number | Local wheel-label text size. |
| `wheelTargetFontSize` | number | Local target-label text size. |

Both wheel opacity preferences are percentages. Neither has an Off or fully
transparent setting: each supported interval begins above zero, and a loaded or
edited value below its positive minimum, including zero, clamps to that minimum.
Values above full coverage are accepted;
[wheel](../architecture/picking/wheel.md#native-selector-presentation) owns
coverage, layering and the rendered result.

### Target selection and entity-block presentation

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `markTransparentBlocks` | boolean | Persistent block-shape selection policy, initialized enabled; see [selection policy](../architecture/picking/selection_policy.md). Version-boundary preservation of the previous toggle's actual selection effect is owned by [configuration revisioning](../architecture/config/revisioning.md#ordered-migration-and-writeback). |
| `markBlacklistedTargets` | boolean | Persistent entity-selection-blacklist policy, initialized disabled; see [selection policy](../architecture/picking/selection_policy.md). |
| `markFluids` | boolean | Persistent fluid-selection policy, initialized disabled; see [selection policy](../architecture/picking/selection_policy.md). |
| `playerInfoMode` | `HOLD`, `DISABLED`, `ALWAYS`, or `COMPACT` | Player-author presentation: `HOLD` shows verbose information while the player-list key is held; `ALWAYS` keeps it verbose; `COMPACT` puts the author in the distance label; `DISABLED` omits it. |
| `teamColorMode` | `FULL`, `DISABLED`, `PING_ONLY`, or `LABELS_ONLY` | Whether team coloring applies to both ping and labels, neither, only the ping, or only labels. |
| `entityBlockRenderMode` | `ALL`, `COMPATIBLE`, or `VOXEL_SHAPE_ONLY` | Local entity-block geometry route. [Geometry sources](../architecture/geometry/geometry_sources.md) owns route and outcome semantics. When decoding persisted input, an explicit `null` or unknown value normalizes to `COMPATIBLE`; a missing field is initialized by the config model. |

`playerInfoMode` and `teamColorMode` each use their own default when the
field is missing, explicitly `null` or an unknown enum name.

### Spatial selector interaction

`spatialSelector` holds client-local spatial-selector gesture and appearance
preferences. An absent or `null` object is initialized by the config model, and
a missing member keeps its model-initialized value. Explicit members follow
validation and the preference relationships below.

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `spatialSelector` | object | Container for the preferences below; never sent to the server. |
| `spatialSelector.gestureSkipHoldEnabled` | boolean | Opt-in gesture shortcut, disabled by default, allowing a physical Ping-key hold and displacement to qualify for early selector opening. [Long-press timing](../architecture/input/long-press.md#optional-physical-hold-gesture) owns eligibility; compatibility mode takes priority under the preference relationship below. |
| `spatialSelector.gestureSkipHoldMillis` | number, milliseconds | Minimum continuous physical hold before the optional gesture shortcut may qualify, independent of the ordinary long-press threshold. |
| `spatialSelector.virtualPointerSensitivity` | number, multiplier | Client-local exact decimal multiplier for admitted mouse movement of the selector's single logical pointer, shared by radial navigation and the inventory list. Values outside the supported interval clamp to its endpoints; any legal value inside it, including one that does not coincide with an editing stop, is retained exactly rather than rounded. It freezes into the held gesture's snapshot like the other selector preferences; [wheel](../architecture/picking/wheel.md#headless-spatial-menu-model) owns where the multiplier applies and where raw displacement still governs. |
| `spatialSelector.deadzone` | number, GUI pixels | Radial center deadzone and inventory-side intent threshold. Its effective maximum is the lower of the preference's absolute maximum and the current `spatialSelector.stroke`, so the two distances may coincide. A deadzone value above that maximum, whether loaded or edited, is lowered to it; raising the stroke later does not restore the earlier deadzone. [Wheel](../architecture/picking/wheel.md#inventory-list) owns the inclusive boundary and how the held value applies at a list panel edge. |
| `spatialSelector.stroke` | number, GUI pixels | Distance for radial submenu entry, inventory-side navigation and Back dwell admission. The [inventory list](../architecture/picking/wheel.md#inventory-list) measures it from the panel edge. |
| `spatialSelector.dwellMillis` | integer, milliseconds | Dwell threshold before a focused branch entry is entered. A value outside the supported interval clamps to its endpoints; any legal value inside it, including one that does not coincide with an editing stop, is retained exactly rather than rounded. [Configuration UI](../UI/settings-screen.md#input-interaction-controls) owns the displayed unit and slider projection of this stored value. |
| `spatialSelector.gestureSelectionModeEnabled` | boolean | Persisted key for global gesture awareness, disabled by default. It gates the gesture shortcuts, which [wheel](../architecture/picking/wheel.md#headless-spatial-menu-model) owns; it is independent of `spatialSelector.gestureSkipHoldEnabled`, which only opens the root selector early. |
| `spatialSelector.rootDistance` | number, GUI pixels | Visual root-menu distance from the center. Its effective minimum is the higher of its absolute minimum and the current `spatialSelector.stroke`; a loaded or edited value below that minimum is raised to it, raising the stroke later raises a shorter distance to the new minimum, and lowering the stroke does not shorten an already legal distance. It does not change the deadzone or entry stroke. |
| `spatialSelector.submenuRadiusScale` | number, multiplier | Client-local visual multiplier of the viewport-derived non-root radial radius, applied to every radial submenu including an inventory item's or fluid row's radial menu; it does not change the root menu's distance or any gesture threshold, and it freezes into the held gesture's snapshot like the other selector preferences. [Wheel](../architecture/picking/wheel.md#native-selector-presentation) owns the resulting option-distance layout and the inventory list's clearance. |
| `spatialSelector.inventoryMaxWidthFraction` | number, viewport-width fraction | Maximum inventory content-panel width as a fraction of the current GUI-scaled viewport width, not a fixed panel width. |
| `spatialSelector.inventoryMaxHeightFraction` | number, viewport-height fraction | Maximum inventory content-panel height as a fraction of the current GUI-scaled viewport height, not a fixed panel height. |
| `spatialSelector.hoverEnabled` | boolean | Persisted key for the Back gesture exception, disabled by default. When `true`, it disables [Back retrace and turn shortcuts](../architecture/picking/wheel.md#headless-spatial-menu-model). It controls neither sustained Back dwell nor protection after turn entry. While gesture awareness is disabled, the stored choice is retained unchanged but has no effect. |
| `spatialSelector.hoverMillis` | integer, milliseconds | Sustained Back-hover dwell. `-1` (the default) follows the Entry Dwell value from the same held snapshot; otherwise it uses the same supported interval as `spatialSelector.dwellMillis`, and every legal integer is preserved exactly without quantization. The value freezes into the held gesture's snapshot. |
| `spatialSelector.showTrail` | boolean | Whether the shared pointer/active-option trail is drawn; false hides both pointer and option trail without changing gesture selection. |
| `spatialSelector.trailLength` | integer, retained points | Maximum retained points in the shared trail history; a larger retained history can draw a longer trail when sufficient movement exists. |
| `spatialSelector.trailOpacity` | integer, percent | Independent opacity multiplier applied only to the trail. Zero makes the trail fully invisible without changing its history or gesture selection. Percentages above full coverage are accepted; [wheel](../architecture/picking/wheel.md#native-selector-presentation) owns the rendered result. |
| `spatialSelector.reduceMotion` | boolean | Reduces selector animation without changing gesture timing or selection. |
| `spatialSelector.highContrastEnabled` | boolean | Local toggle for [high-contrast center guides](../architecture/picking/wheel.md#native-selector-presentation), disabled by default. Each hold uses the value from its press-time snapshot. |
| `spatialSelector.preciseCapturePeriodTicks` | positive integer, ticks | Live candidate capture period for the Precise branch while it is active. A change applies to the next hold, not to the running one. |
| `spatialSelector.contentIntentEnabled` | boolean | Whether the Details hierarchy offers its additional property and inventory-item Ping Type selection menus; while disabled, an otherwise selectable property or a directly released inventory item requests the Attention annotation instead, without changing the whole-marker Ping Type. Frozen into the held gesture's snapshot like the other selector preferences. |
| `spatialSelector.inventorySelectionStayOpenEnabled` | boolean | Opt-in stay-open session for an open selector's inventory list and item menu, disabled by default. [Wheel](../architecture/picking/wheel.md#inventory-selection-stay-open) owns the behavior. |

The [inventory-list sizing contract](../architecture/picking/wheel.md#inventory-list)
owns which surfaces these fractions size and how content demand and readable
minima compose with the caps. Validation uses exact decimal values: missing or
`null` members use their model-initialized values, out-of-range values clamp to
the supported interval.

Missing inventory-fraction members alone do not schedule a same-version load
rewrite. Unknown nested-member preservation, guarded writeback, and
future-version protection remain owned by
[configuration revisioning](../architecture/config/revisioning.md).

The config model supplies an immutable validated snapshot for one held gesture,
so ordinary preference edits apply to the next hold rather than mutating that
snapshot. Compatibility's disabling relationship below still applies.
The gesture-shortcut choice and minimum wait belong to that snapshot. Enabling
long-press compatibility takes priority: it forces the gesture shortcut off,
clears any previously enabled preference for persistence, and prevents it from
being enabled while compatibility is active. Disabling compatibility does not
restore that choice; the player must explicitly enable it again. Observing
compatibility enabled can also end a pending shortcut under
[wheel's input-handoff contract](../architecture/picking/wheel.md#opening-and-selection).

The same priority applies to the double-click danger angle: enabling
compatibility forces its effective stored value to zero, a non-zero value is
rejected while compatibility remains active, and disabling compatibility leaves
it at zero rather than restoring or retaining a previous angle.
[Double-click Danger](../architecture/input/double-click-danger.md) owns the
gesture itself.

A loaded client document with both `longPressCompatibilityMode` and
`spatialSelector.gestureSkipHoldEnabled` explicitly `true` is normalized by
clearing the latter and scheduling the existing guarded writeback even at the
same version. Missing shortcut members alone do not trigger a load rewrite. A
loaded client document whose double-click danger angle is non-zero while
compatibility is enabled, or whose angle member is missing or `null` in that
mode, resolves to the disabled zero value and schedules that same guarded
writeback even at the same version; with compatibility disabled, a missing angle
member keeps the model-initialized value and does not force a rewrite. A
malformed non-numeric angle member is left to typed deserialization and
invalid-file recovery. The shared normalization, changed-source guard,
future-version protection and invalid-file recovery
remain owned by
[configuration revisioning](../architecture/config/revisioning.md#same-version-shape-normalization),
and the controls' disabled presentation is owned by the
[configuration UI](../UI/settings-screen.md#input-interaction-controls).

Trail visibility, length, and opacity are frozen in that snapshot; explicit
persisted values are retained, and missing or `null` members use the model's
initialized values without a migration that rewrites or rescales them.
Gesture behavior is owned by
[wheel](../architecture/picking/wheel.md#headless-spatial-menu-model), which
also owns the
[Back-hover return state](../architecture/picking/wheel.md#back-hover-return-state)
and the model's native-integration boundary.

### Block display lists

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `blockDisplayWhitelist` | array of strings | Enables matching blocks for client-local native-glow/outline attempts. |
| `blockShapeBlacklist` | array of strings | Excludes matching blocks from those attempts. A blacklist match takes precedence over a whitelist match. |

These display lists are separate from the entity-selection blacklist controlled
by `markBlacklistedTargets`; see
[the blacklist boundary](../architecture/picking/selection_policy.md#raycast-use-and-blacklist-boundary).

### Diagnostic logging

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `loggingProfile` | `NORMAL`, `DEEP`, or `DEBUG` | Local disclosure profile for client-side diagnostic reports. The persisted spelling is the uppercase value. |

The client default is `NORMAL`. A missing, explicit `null`, or unknown value
resolves to `NORMAL`. The field is additive: a same-version document without it
loads the default without a shape migration or rewrite. The model setter stores
the preference only; runtime publication and disclosure effects are owned by
[diagnostics and logging](../architecture/logging.md).

### Performance monitor

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `monitorHudEnabled` | boolean; default `false` | Local performance-monitor HUD master switch. It is effective only while the final validated client `loggingProfile` is `DEBUG`; a final validated profile other than `DEBUG` clears it, and returning to `DEBUG` does not restore it. |
| `monitorMetrics` | object with an `overrides` object | Client-local metric-selection preferences. Each metric is selected independently; the default selects only the summary metrics described under the sparse override grammar below. |

`monitorMetrics` persists selection state only through its `overrides` member.
`overrides` is a JSON object mapping a metric identifier to a JSON boolean and
is sparse: an entry is stored only when the choice differs from that metric's
default. A serialized `monitorMetrics` always contains `overrides`, empty when
no choice differs from its default. The five default-selected summary
identifiers are
`summary.processing`, `summary.requests_queue`, `summary.budget`,
`summary.memory`, and `summary.sync_rate`; every detailed metric and per-item
peak defaults to unselected. An explicit entry equal to its default is accepted
on load but is not retained as typed override state, so a later actual save omits
it. The five summary identifiers above plus the closed patterns under
[Metric selector identifiers](#metric-selector-identifiers) are the complete
legal identifier set; any other identifier is invalid.

Missing or `null` `monitorMetrics` or `overrides`, and a `null` override value,
use the corresponding defaults. A non-object `monitorMetrics` or `overrides`, or
a value other than a JSON boolean or `null` for a known identifier, makes the
client file invalid and follows
[invalid-file recovery](../architecture/config/revisioning.md#invalid-file-recovery-differs-by-config-type).
Unknown members of `monitorMetrics` and unknown identifiers in `overrides` are
ignored regardless of their raw values. They never enter the selection model,
have no display or demand meaning, and cannot be selected; they are not an
extension mechanism.

For example, this document fragment disables one default-selected summary and
enables one detailed metric while leaving the other summary selections in
effect:

```json
{
  "pingforit-version": "0.5.0-pfi-beta1",
  "loggingProfile": "DEBUG",
  "monitorHudEnabled": true,
  "monitorMetrics": {
    "overrides": {
      "summary.processing": false,
      "local.preview.timing.apply.max": true
    }
  }
}
```

Both fields are additive. Missing or explicit `null` values use the
model-initialized defaults without a same-version shape migration or rewrite.
The HUD clear uses the final resolved client profile, so a temporary load-time
`NORMAL` publication does not clear a legitimately loaded `DEBUG` document.
Turning the HUD off, leaving `DEBUG`, or changing a metric selection does not
reset the other preference.

The selections affect local display and outgoing demand only. They never enable,
disable, or gate server Preview or Tracking collection; that server authority is
owned by [server configuration](server.md) and its remote transaction by
[changing server configuration](../architecture/config/changing-server-config.md).

A guarded writeback, whether ordered version migration or a same-version
normalization conflict, preserves unknown top-level members, unknown
`monitorMetrics` members, and unknown `overrides` identifiers and values from
its source. Known override identifiers are replaced by the sparse serialized
state, so a known override reverted to its default is removed rather than
restored from the preservation base. When an ordinary save writes, it serializes
only modeled state and does not preserve unknown members or unknown identifiers.
The guard, changed-source check, and future-version protection remain owned by
[configuration revisioning](../architecture/config/revisioning.md#ordered-migration-and-writeback).

#### Metric selector identifiers

Each `overrides` key is a metric identifier. Identifiers are case-sensitive
lowercase dotted strings. The five summary identifiers listed above and the
following forms are the complete legal set; a combination absent from the table
is invalid.

- `<scope>.timing.<phase>` and the separate peak form
  `<scope>.timing.<phase>.max`;
- `<scope>.<counter>`;
- `<scope>.<gauge>`;
- `<scope>.budget.<budget>`; and
- `shared.memory`.

`<scope>` is exactly `local.preview`, `local.tracking`, `server.preview`,
`server.tracking`, or `shared`. Only timing identifiers have a `.max` form. The
table gives the legal scope combinations and leaf names for every form; a leaf
listed for a scope is concatenated using that form. The memory row is already
the complete identifier.

| Form | Allowed scopes | Allowed leaf names |
| --- | --- | --- |
| timing | `server.preview`, `server.tracking` | `ingress`, `tick_work`, `capture`, `read`, `detached_encode`, `measure`, `publish` |
| timing | `local.preview`, `local.tracking` | `apply`, `prepare`, `draw` |
| counter | `server.preview`, `server.tracking` | `requests.received`, `requests.admitted`, `work.consumers`, `work.defer_attempts`, `work.logical_slots`, `sync.publications_installed`, `sync.cuts_completed`, `sync.budget_charged_bytes`, `sync.handoff_bytes`, `sync.handoff_frames`, `sync.not_handed_off_frames`, `sync.unobserved_handoff_frames`, `sync.unobserved_handoff_candidate_bytes` |
| counter | `local.preview`, `local.tracking` | `apply.accepted`, `apply.rejected`, `sync.repair_requests` |
| counter | `local.preview`, `server.preview` | `sync.frames_preview` |
| counter | `local.tracking`, `server.tracking` | `sync.frames_snapshot`, `sync.frames_stream` |
| counter | `shared` | `work.defer_attempts`, `work.read_attempts`, `work.read_failures` |
| gauge | `server.preview`, `server.tracking` | `requests.open`, `queue.logical_cost`, `queue.cap`, `queue.pending_entries`, `queue.admitted_frames` |
| gauge | `local.preview`, `local.tracking` | `state.channels`, `state.sessions`, `buffer.frames`, `buffer.entries`, `buffer.estimated_bytes` |
| gauge | `shared` | `state.sessions`, `state.consumers`, `state.active_observations`, `memory.outstanding_leases` |
| budget | `server.preview`, `server.tracking` | `logical_slots`, `wire_bytes` |
| budget | `shared` | `physical_slots`, `capture_reads`, `probes`, `provider_work`, `processing_charge`, `publication_work` |
| memory | `shared` | exact identifier `shared.memory` |

No timing identifier uses a `shared` scope, and no budget identifier uses a
`local` scope. Timing selects a phase timing and its optional peak; counter,
gauge, and budget select their raw ledger entries; `shared.memory` selects the
shared retained-memory entry; and the five summary identifiers are aggregate
selectors. This page owns only selector syntax and values; measurement meaning
and summary composition are outside it.

### Obsolete keys

`spatialSelector.targetGlide` is not a modeled preference and has no input,
gesture, or settings-screen effect. It has no dedicated version boundary or
migration. Existing unknown-key preservation may leave it in a raw document
under [configuration revisioning](../architecture/config/revisioning.md), but a
retained value is never read or applied.

`presentationReceive` and `presentationDisplay` are obsolete keys with no
persisted meaning. The handler removes them from a loaded or serialized
document rather than retaining them, so no client-local receive or display
policy exists. The removal and recovery behavior is owned by
[configuration revisioning](../architecture/config/revisioning.md). The
versioned presentation field policy is server-owned; its persisted shape is
catalogued in [server configuration](server.md#presentation-policy-object).

`wheelInnerRadius`, `wheelOuterRadius`, and `wheelTimeoutMillis` are retired keys
with no persisted meaning. Their removal, migration, and serialization behavior
are owned by
[configuration revisioning](../architecture/config/revisioning.md#ordered-migration-and-writeback).
They configure neither the live wheel's radial boundaries nor its interaction
lifetime; those behaviors are owned by [wheel](../architecture/picking/wheel.md).

The legacy `pingSize` percentage is
[migrated to individual scales](../architecture/config/revisioning.md#same-version-shape-normalization).

### Channel preferences

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `channel` | string | Current local preference and fallback while disconnected. It is not server configuration. |
| `serverChannels` | object mapping raw server-address strings to strings | Remembered preference keyed by the current server's raw address string. It is a managed client record, not server configuration. |

`/pingforit channel <channel_name>` reports whether the client saved the
preference. A protected client file makes the command fail before it changes
the preference or notifies the server. If a disk write fails instead, the
command reports the save failure, but a channel update may already have been
sent. A successful local save is not a server acknowledgement; see
[audience at marker creation](../architecture/authority/target_validation.md#audience-snapshot-at-create).

### Direction-indicator safe area

`directionIndicatorPosition` selects the off-screen pointer mode. `OFF` draws
none. `CROSSHAIR` places each arrow on its target's bearing at the requested
radius, without drawing a ring. If the arrow's outline-inclusive bounds or the
icon's painted bounds would enter the fixed margin measured in
logical GUI pixels from any viewport edge, that pointer retracts along its own
bearing just enough to fit. This margin is independent of the `SCREEN_EDGE`
settings. Window resizing and GUI Scale changes do not edit the configured
radius.

At the resolved radius, the icon stays between the crosshair and arrow if their
painted bounds fit; otherwise it sits beyond the tip on the same bearing.
Both pointer modes reserve the scaled backplate when it is visible and the
nominal item box alone when it is hidden. Resource-pack geometry can exceed
that boundary and still overlap the arrow or be clipped. If even retraction cannot
fit the group, the arrow and icon keep their scale and any excess is clipped.
Crosshair pointers are clipped as a group; ordinary on-screen markers are drawn
outside that clip. Their geometry submission, flush boundaries, overlap order
and depth behavior are owned by
[marker HUD batching](../architecture/rendering/hud_batching.md).

`SCREEN_EDGE`, the default mode, anchors the arrow at its own safe-area boundary
on the original bearing. Its companion icon uses the usual inward offset when
that leaves enough space; otherwise it moves farther inward just enough to keep
the painted boundaries separate, so the arrow outline does not cover the icon.

In `CROSSHAIR` and `SCREEN_EDGE`, a target in front of the camera is indicated
only while its projected position lies outside the complete viewport; a target
behind the camera is indicated as well.

In `SCREEN_EDGE` mode, a target behind the camera uses the camera's projection
center for its bearing and the safe-area boundary for its placement. An
off-screen target in front of the camera uses the center of the safe area for its
bearing instead. The four insets are used only in `SCREEN_EDGE` mode; each is an
independent inset measured inward from its named screen edge. At render time,
each side is clamped to a limit for its corresponding GUI width or height;
shrinking the window does not rewrite the persisted inset.

| Key | JSON form | Local meaning |
| --- | --- | --- |
| `safeZoneLeft` | number, GUI pixels | Left inset from the screen's left edge. |
| `safeZoneRight` | number, GUI pixels | Right inset from the screen's right edge. |
| `safeZoneTop` | number, GUI pixels | Top inset from the screen's top edge. |
| `safeZoneBottom` | number, GUI pixels | Bottom inset from the screen's bottom edge. |

The default bottom inset keeps the pointer above the armor row in the ordinary
vanilla single-row health HUD. Vanilla HUD elements such as the hotbar keep their
draw priority, so a smaller custom bottom inset can leave the pointer covered.
Insets use logical GUI coordinates that follow GUI Scale; the render-time
per-axis limit still applies.

When `directionIndicatorPosition` is absent, the legacy
`directionIndicatorVisible` value selects `OFF` for `false` and `SCREEN_EDGE`
for `true`. A present `directionIndicatorPosition` takes precedence: `null` or
an unknown enum name uses the default, while a value that cannot be decoded as
an enum follows normal invalid-file recovery. Existing side insets within the
allowed range are retained; ordinary client validation clamps out-of-range values.

The [configuration UI](../UI/settings-screen.md) owns which file fields have
interactive controls. `blockDisplayPolicy` is derived transient state, not a
persisted key.

## Block-list grammar and file decoding

Each block-display list accepts exactly these entry forms:

- exact block ID: `namespace:block`;
- namespace wildcard: `namespace:*`;
- global wildcard: `*:*`; and
- block tag: `#namespace:tag`.

For example, `minecraft:stone`, `minecraft:*`, `*:*`, and
`#minecraft:planks` are valid. Entries within one list have union semantics. A
grammatically valid entry whose block, tag, or optional-mod content is absent
does not match.

A list match is only client-local display eligibility. Target-type and live-state
conditions remain owned by [outline attempt eligibility](../architecture/rendering/outline.md).

Direct matcher input ignores blank or malformed entries. Persisted-file decoding
is stricter: each persisted entry must decode to a non-null, nonblank,
grammatically valid block selector. A null list or a null, blank, or malformed
decoded entry makes the file invalid; only
[configuration revisioning](../architecture/config/revisioning.md#invalid-file-recovery-differs-by-config-type)
owns the resulting handler behavior. The lists are neither a datapack system nor
a server-synchronized policy.

Canonical enum spellings are the uppercase values shown in the catalogue. No
claim is made here about accepting alternative JSON casing.
