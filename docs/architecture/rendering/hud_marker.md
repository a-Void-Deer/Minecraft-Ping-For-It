# Marker HUD drawing

This page owns how the HUD draws and arranges marker icons, text rows and
off-screen direction arrows. Which records are presented is owned by
[client marker state](../markers/client-state.md#hud-winner-slot-and-presentation-selection).
Direction-indicator placement, safe-area insets, retraction and clipping are
owned by
[client configuration](../../config/client.md#direction-indicator-safe-area).
Geometry collection, submission and flush order are owned by
[marker HUD batching](hud_batching.md). World outlines are separate; see
[outline rendering](outline.md).

## Drawing inputs

The active marker view supplies the marker color and, when available, the item
stack drawn as an item icon. The marker color is the view's Ping Type outline
color from the [fixed catalog](../identity/catalogs.md). The item stack comes
from the authorized
[presentation projection](../presentation/presentation_snapshot.md#basic-target-fields),
so the HUD does not substitute a locally observed item entity. Item-icon
visibility and its optional backplate are separate local
[client preferences](../../config/client.md#sound-reach-and-local-presentation).

## Display failures

An unavailable authorized item icon can fall back to the ordinary marker.
Failure to prepare a portrait, a label or a direction indicator omits only
that element where possible. If an entire view cannot be prepared, the HUD
omits it for that frame without promoting a different winner. A failed frame
refresh publishes no previous frame in its place. The next frame can retry;
the [last trusted entity position](../markers/client-state.md#live-entity-display-position)
remains available for the same target.

An unreadable arrow mask falls back to a transparent mask. Shader publication
failures propagate to the resource reload owner, and an unavailable shader
means the arrow mesh is skipped. Drawing failures follow the
[rendering isolation boundary](../security.md#isolation-and-resource-lifetime)
and the [batch cleanup rules](hud_batching.md#private-ordered-queue).

## Painted forms

| Form | Body or fill | Outline or backplate |
| --- | --- | --- |
| Authorized item icon | The native item model in its own colors | Optional translucent, slot-shaped backplate in a darker shade of the marker color |
| Default HUD diamond | Marker color | RGB-inverse marker color |
| Direction arrow | Marker color | RGB-inverse marker color |

RGB-inverse means each red, green, and blue channel is complemented
(`255 - channel`) and the marker color's alpha is retained. When enabled, the
backplate is centered behind native item models only.

The icon forms, including the optional backplate on an authorized item icon,
apply to ordinary on-screen markers and to the icon drawn with an off-screen
direction arrow in both `CROSSHAIR` and `SCREEN_EDGE`. Every direction arrow
uses the arrow form, including one drawn next to an item icon.

## Independent scales and layout

For an on-screen marker, the icon stays centered on the projected point.
Above it, the distance, target name and property rows stack outward in that
order. Inventory tracking starts above the reserved property rows even when
some are empty. The full author label sits below the icon. Spacing accounts
for label backgrounds, portraits and the selected icon's footprint, including
its backplate or outline when drawn. Changing one
[client scale](../../config/client.md#sound-reach-and-local-presentation) can
move neighboring rows without resizing them.

Distance attenuation applies to all rows and to the icon, including the
off-screen companion. The direction arrow uses the icon multiplier without
distance attenuation.
