# Marker HUD drawing

This page owns how the marker HUD paints an item icon, the default diamond and
the off-screen direction arrow. Which records are presented is owned by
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
