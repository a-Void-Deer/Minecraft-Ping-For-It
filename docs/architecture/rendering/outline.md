# Local outlines, route eligibility, and GPU submission

This document defines outline route eligibility and GPU rendering requirements.
[native VoxelShape geometry](../geometry/voxel_shape.md) defines native shape
acquisition and edge enumeration separately.

## Common entity outlines

Every pingable entity, including ordinary entities and dropped items, can
receive a local ping outline. The outline target exposed by
[client marker state](../markers/client-state.md#outline-target-and-retained-last-winner)
supplies its Ping Type color. Movement within the same dimension keeps the
outline attached to the same entity identity. Selecting that target does not
create geometry. The current frame still resolves presentation subjects and
sources under the ordinary outcome rules, so a target whose geometry cannot be
resolved contributes no outline.

Use a scoped local render pass or an equivalent. Do not persistently mutate
vanilla glowing, visibility, or scoreboard-team state, and do not clobber
unrelated rendering state. Target names and chat are required for block and
entity pings regardless of outline route. See [names and chat](names_chat.md).
When no entity outline is selected, the vanilla glowing and team-color decisions
return without resolving an entity locator.

### Render entity UUID lookup

HUD marker updates and optional entity outlines share UUID lookups within one
world-render pass. The lookup lifetime is independent of client ticks and
outline resets. A pass reads no entities through this lookup until the first
UUID request. [World replacement or unload](#world-bound-render-state-lifetime)
clears the lookup.

A hit satisfies the full live check when the entity is not removed, its current
UUID equals the requested UUID, and `currentWorld.getEntity(entityId)` resolves
to that same object.

On clients with access to Minecraft's UUID index, the first request for each
UUID in a pass queries the index and checks the returned entity. Subsequent
requests reuse the result and check only for removal. If an entity is replaced
without being marked removed, the change may take until the next pass to appear.

A miss, an invalid hit, or a failed lookup leaves that UUID unresolved for the
rest of the pass. A lookup exception reaches the first caller. The next pass can
retry the UUID. The client trusts the native index and never scans for a
replacement, even if a mod changes an entity's UUID after registration.

Without the access bridge, the compatibility path retains only successful
lookups requested across consecutive passes. It performs the full live check
before every return. The first unresolved request triggers the pass's only
traversal of renderable entities. All later cold requests share the resulting
index, which keeps the first valid entity in traversal order for each UUID.
Entities added or replaced after that traversal can appear on the next pass,
when the temporary index and misses expire.

A recoverable error reading a single entity skips that entity. A failure of the
traversal itself discards the partial index. Valid cached hits remain usable,
and the next pass can retry the traversal.

The cache stores raw entity objects only. The resolver remains responsible for
canonicalization and locator matching, so dragon-parent handling, target
identity, and source outcomes do not change. The XP locator remains a direct
integer-ID lookup that accepts only an `ExperienceOrb`. It neither consults nor
populates the UUID cache. Non-render `GameContext#getEntity` lookups for
validation, names, and cancellation remain fresh immediate lookups, unaffected
by a render-path miss. Render-time position, tick delta, and projection are
evaluated for every frame. The last-live fallback remains available.
[Testing and verification](../../testing/verification/rendering.md#render-entity-lookup-and-locator-resolver-seams)
inventories the lookup-algorithm and locator-resolver seams.

When the optional entity-outline registry is empty, skip that entity's resolve
and runner fragment. This does not change vanilla outline processing,
block-model routes, frame flags, or post-processing.

## World-bound render state lifetime

The render entity lookup and the presentation caches used by entity outlines,
the synthetic display, and external frames are bound to the exact client-world
object. A real client-world replacement or unload releases them even when the
connection remains open, the replacement keeps the same dimension, and no later
world render frame occurs. Examples include entering configuration or rebinding
the renderer without another world frame. A dimension change is not a server
leave: it does not discard the session or marker state. Release follows the
client-world object identity, not the dimension identifier.

## Live block state and native-glow attempt eligibility

The [target model](../identity/target_model.md) defines committed block lifetime,
block replacement, and same-type state or property behavior. After acceptance,
presentation uses the current live BlockState, and the current renderer will not
claim a stale presentation subject as a successful native route.

The client [whitelist and blacklist](../../config/client.md) gate native-glow
attempts. A blacklist match overrides a whitelist match. Additional route
conditions are:

- Ordinary `block`: no BlockEntity and live render shape `MODEL`. When eligible,
  attempt vanilla model glow through the ordinary-block route.
- `entity_block`: under the active entity-block mode, the permitted BER and
  loader-aware baked-model preconditions and optional-source admission are
  defined by the [source outcome contract](../geometry/geometry_sources.md).

Here `W` is the target-type whitelist result and `B` is a blacklist match. The
table describes **attempt eligibility**, never guaranteed geometry emission:

| W | B | Native-glow attempt eligible |
| ---: | ---: | --- |
| false | false | false |
| false | true | false |
| true | false | true |
| true | true | false |

An eligible `entity_block` runs all permitted sources without short-circuiting,
even after one emits. Every route consumes the same resolved
[presentation subjects](presentation_subjects.md). Whitelisting cannot turn an
absent, unsupported, zero-emitting, or failed source into a rendered result.

## Why native glow remains preferred

When eligible and successful, normal BER, baked-model, or optional geometry
follows the target's established rendering form more closely than a shape-only
outline. [D0002](../../decisions/D0002-voxel-shape-fallback.md) records the
rationale and rejected alternatives.

The [source outcome contract](../geometry/geometry_sources.md) defines source
outcomes, fallback suppression, and direct shape-route selection. A marker's
lifecycle and HUD data can remain active even when the current presentation has
no subject. That is distinct from a subject whose sources are empty. The
[target model](../identity/target_model.md) defines the presentation
consequences of replacement and same-registry live-state changes.

## Outline outcome diagnostics

For a selected block target,
[rendering diagnostics](../logging.md#profiles-and-disclosure) distinguish the
decision to skip native glow, the outcomes of attempted sources, coverage by
another subject, and the late native-shape result. An eligible fallback is not a
completed one. A native-glow result discarded because the outline effect is
unavailable cannot establish final coverage. A shape contributes geometry only
when the native edge traversal emits it. Submission is a separate observation
made after the batch completes.

For entities, distinguish an unavailable pipeline, an unresolved target, the
ordinary glow decision, and optional source outcomes. A recoverable failure to
locate a selected entity before an optional attempt skips that target for this
pass. The lookup can be retried on a later frame. Choosing a vanilla route does
not prove that vanilla emitted geometry. Neither a rendering decision nor
submission establishes on-screen visibility.

## VoxelShape GPU render invariant

Whenever the VoxelShape route is selected, including fallback from an eligible
but non-rendering native-glow attempt, production rendering must retain every
state below:

| Property | Required state |
| --- | --- |
| Primitive mode | `VertexFormat.Mode.LINES` |
| Shader | Vanilla `rendertype_lines` |
| Width | Fixed and wider than vanilla selection lines |
| Depth | `NO_DEPTH_TEST`, with the effective comparison `GL_ALWAYS` |
| Writes | `COLOR_WRITE` only. Do not write depth. |
| Submission | Late composite submission, after normal outline-source success is known |
| Visibility | Through all occluding blocks and from arbitrary camera angles |

Late submission is part of the contract. It allows successful normal geometry to
suppress only the matching subject while uncovered subjects still contribute
their native edges.

This GPU contract combines with the live `BlockState#getShape` and
`VoxelShape#forAllEdges` requirements in
[native VoxelShape geometry](../geometry/voxel_shape.md). Neither half is a
complete implementation on its own. Native-glow whitelist coverage is separate
from this VoxelShape invariant.

[model placement](model_placement.md) defines model offset and seed placement.
The optional [Create entity-outline adapter](../../integrations/create.md) has a
distinct entity claim and dispatcher contract. It must not be conflated with
the Create/Flywheel entity-block source.
