# Marker HUD batching and flushing

This page describes how the marker HUD batches geometry, submits meshes, and
flushes the host GUI. [Marker HUD drawing](hud_marker.md) defines painted forms.
[Client configuration](../../config/client.md#direction-indicator-safe-area)
defines direction-indicator placement, safe-area behavior, retraction, and
clipping.

## Private ordered queue

The ordinary marker pass and `SCREEN_EDGE` pointers use one private ordered
queue for fills, textured icons, arrows, native-font glyphs, and player
portraits. Native item models are not part of that queue.

Compatible geometry accumulates across fills, labels, and markers. The queue
submits its meshes at the end of the pass, before a native item, or after a
complete run reaches the queue's vertex budget. A single run may exceed that
budget so that a glyph or text effect stays intact. Empty batches do no work.
After a failure, closing the batch discards pending geometry without replaying
it.

A GUI flush submits pending work from the host's buffers. It cannot submit
private marker meshes. The ordered pass flushes the host once before its first
private submission, so earlier GUI work stays behind the markers. Subsequent
private submissions need no extra GUI flush. A native item painter can still
flush the host independently.

## Mesh format compatibility

Within a layer and material, the queue combines consecutive fragments that share
the same draw mode and complete vertex layout, including attribute offsets and
stride (bytes per vertex). The combined mesh uses the fragments' actual format
for both allocation and drawing. [D0014](../../decisions/D0014-marker-hud-mesh-formats.md)
explains how a builder can produce a different format from the one declared by
the render type.

Each fragment must contain complete `QUADS`, have a usable position attribute
and supply exactly its own vertex count × stride bytes. If a fragment fails
these checks or its material disallows combining consecutive geometry, the queue
submits earlier work and then submits the original mesh separately. A layout
change within a group splits it at that boundary. Compatible fragments on each
side can still share a submission in paint order. Quad sorting reads positions
by byte offset even when the stride is not a multiple of four.

At `DEEP` and `DEBUG`, [client diagnostics](../logging.md#who-reports-a-failure)
record why a mesh required separate submission or a group split, with the
relevant layout and size information. Ordinary markers and inventory Tracking
record each reason independently. A reason is reported once while it persists.
It can be reported again after a pass with meshes completes without that reason.
Compatible fragments need no such report, whether submitted alone or combined
with others that share the same extended layout.

## Order and coverage

When a near label's translucent background overlaps a far label's glyph, the
background must darken that glyph. Drawing every background before every glyph
would instead hide the far glyph at the overlap.

The queue uses transformed vertex bounds to group compatible materials,
including separate label rows. Overlapping graphics retain their paint order
even at equal depth. Each marker keeps its depth slot and shares it with its
pointer. The ordinary pass follows the clipped crosshair pass, so an ordinary
marker paints over its own pointer at equal depth.

## Boundaries

In `CROSSHAIR`, flat textures group by texture and full ARGB tint. Overlapping
translucent colors in this clipped pass may blend in group order rather than
strictly by marker distance. Private meshes can span native item draws, but
earlier geometry that could overlap a backplate must be submitted before the
plate. All pointer submissions stay under the clip. The pass explicitly flushes
the host before applying the clip and again before removing it.

In the ordinary and `SCREEN_EDGE` pass, the private queue drains before each
native item. In every mode, the optional backplate draws immediately before the
item with depth testing but no depth writes. This lets the model extend behind
its center plane without being cut by the plate. The item pass cancels the
native renderer's fixed forward depth offset and keeps the model's own depth.
Where the plate alone is visible, the later ordinary pass can paint over a
crosshair backplate, even for a more distant marker. Opaque item pixels still
participate in depth testing across passes.

Inventory tracking annotations use their own private queue and a separate pass
after the marker HUD. That boundary is independent of the marker batch.
