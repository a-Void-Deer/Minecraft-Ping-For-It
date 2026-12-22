# Target and Ping Type catalogs

Each ping resolves to one Target Type and carries one Ping Type. Target Types
are code-defined matchers evaluated in a fixed order. Ping Types are fixed
semantic choices for chat, outline color, text emphasis, wheel presentation and
an optional icon.

## Target Type resolution and fixed order

When the captured snapshot is available, resolution scans the catalog in
ascending numeric priority. Equal priorities use declaration order, with earlier
declarations first. A missing matcher binding is skipped. Each bound matcher
runs once. `INACTIVE` and `NO_MATCH` continue to the next entry. The first
`MATCH` wins, and resolution does not invoke later matchers. Pure location is
always the lowest-priority fallback. The resolved Target and Target Type stay
fixed for the interaction. The server independently repeats classification
from its own state.

The following declaration order, ordered Ping Type sets and defaults are fixed:

| Target Type | Priority | Kind | Ordered Ping Types | Default |
| --- | ---: | --- | --- | --- |
| `dropped_item` | 100 | entity | `loot, attention, danger` | `loot` |
| `entity` | 200 | entity | `attention, danger, go_to` | `attention` |
| `entity_block` | 250 | block | `attention, destroy, take, request, danger` | `attention` |
| `block` | 300 | block | `attention, go_to, danger` | `attention` |
| `location` | `Integer.MAX_VALUE` | location | `go_to, attention, danger` | `go_to` |

Definitions and lookup may use maps. Resolution and presentation must use
explicit ordered lists, never unordered map iteration, accidental registration
order or loader-specific ordering. Adding a code definition must not require
ad-hoc changes throughout input, networking, rendering or chat.
[Compatibility](../../compatibility.md) owns the absence of a configuration,
datapack or user-definition system and of a public plugin or scripting layer.

## Block classification

`entity_block` means the registered block implements the Minecraft 1.21.1
`EntityBlock` interface. Client and server use the same built-in matcher, and
classification does not require a live `BlockEntity`. A native
`BlockEntityRenderer` attempt separately requires a valid live `BlockEntity` and
renderer. Unknown or absent registry or classification data fails soft to
generic `block`. The virtual `minecraft:block_display` is an entity target and
can never be an `entity_block`.

How absent optional registration is handled is owned by
[compatibility](../../compatibility.md). See
[presentation subjects](../rendering/presentation_subjects.md) for the distinct
render-target classification of owner/master subjects.

## Ping Type values

The following declaration order, phrase and display keys, 24-bit RGB colors and
empty icon values must not be changed without a product decision:

| Ping Type | Phrase key | Display key | Outline | Text | Icon |
| --- | --- | --- | ---: | ---: | --- |
| `attention` | `pingforit.ping_type.attention.phrase` | `pingforit.ping_type.attention` | `0xFFC247` | `0xFFAA00` | empty/default |
| `danger` | `pingforit.ping_type.danger.phrase` | `pingforit.ping_type.danger` | `0xFF4D4D` | `0xFF5555` | empty/default |
| `go_to` | `pingforit.ping_type.go_to.phrase` | `pingforit.ping_type.go_to` | `0x4DB8FF` | `0x55FFFF` | empty/default |
| `loot` | `pingforit.ping_type.loot.phrase` | `pingforit.ping_type.loot` | `0x52D273` | `0x55FF55` | empty/default |
| `destroy` | `pingforit.ping_type.destroy.phrase` | `pingforit.ping_type.destroy` | `0xE66BDD` | `0xF0A0EA` | empty/default |
| `take` | `pingforit.ping_type.take.phrase` | `pingforit.ping_type.take` | `0x52D273` | `0x55FF55` | empty/default |
| `request` | `pingforit.ping_type.request.phrase` | `pingforit.ping_type.request` | `0x8C8CFF` | `0xB8B8FF` | empty/default |

Every built-in row stores an empty icon ID. Rendering resolves that value to
the default icon and tint behavior. A Ping Type controls chat,
outline color, text emphasis, wheel presentation and the optional icon. Exact
[chat composition](../rendering/names_chat.md) and
[wheel behavior](../picking/wheel.md) remain separate contracts.

The whole-marker Ping Type list above is independent of the code-defined
property Ping Type policy for individual presentation properties.
[Presentation snapshot](../presentation/presentation_snapshot.md#property-ping)
owns that policy and its target-selector grammar. It defines no new
whole-marker Ping Type.
