# Manual and integration verification

[Verification index](README.md) · [Build checks](build-checks.md)

## Manual and integration scenarios

### Selector readability

1. Selecter readability under languages other than English(US) and Simplified Chinese.
   - Switch Minecraft to each [bundled locale](../../../README.md#languages) other than English (US) and Simplified Chinese. Hold the ping key and open the root wheel and populated submenus.
   - Move focus between entries and inspect the visible titles. Look for clipped
   or unreadable text, untranslated keys, or unintended fallback text.

### Wheel Back progress and ice

1. Compare radial and inventory-list Back before and after the entry stroke.
   Check that Back stays in place and its two-ended line grows only after the
   stroke, then withdraws smoothly on moving back inside. List Back never
   freezes. See
   [Back-hover return state](../../architecture/picking/wheel.md#back-hover-return-state).
2. Turn into a child wheel. Within the protection window, first approach Back
   outside its centerline safe band but inside its sector. Watch the ice melt.
   In separate visits, move directly to another choice or wait for the thaw.
   Shards should fly from the last visible Back frame in both cases. Check
   that the new choice can be selected and released during the burst.
3. Repeat frozen Back at different GUI Scales, after resizing, with long
   localized titles and with reduced motion: the ice follows the painted title
   frame and stays readable under its label and border, while reduced motion
   keeps the melting ice visible without moving shards.
4. Cancel, close the selector, or open a native Minecraft menu while ice or
   shards show; on the next hold or screen no stale ice or shatter appears, and
   normal menu and pointer behavior returns.

### Rendering diagnostics and wheel interruption

1. With client logging set to `DEEP`, ping a multipart block, then switch
   between native-glow attempts and shape-only rendering where applicable.
   Compare the reported [outline outcomes](../../architecture/rendering/outline.md#outline-outcome-diagnostics)
   with the actual glow and edges. Keep the camera steady to check that stable
   decisions do not repeat every frame.
2. Open a container's inventory list with an unusable item or fluid icon.
   Check the affected row's text, quantity and selection. Restore the resource
   and check that the icon returns. Check for a corresponding change in the log
   and no wheel interruption notice.
3. In a development client, inject a recoverable layout exception while the
   wheel is active. Hold the key through a keyboard repeat, then release it.
   Check mouse control and the absence of an unintended ping. Remove the
   fault and open the wheel again. Repeat the fault after reconnecting and
   after restarting the game to check the
   [localized notice and its lifetime](../../UI/ping-feedback.md#wheel-interruption).

### Entity tracking on a multiplayer client

On Fabric, Forge and NeoForge, have two players ping the same moving entity.
Keep the markers active while the receiving client leaves and re-enters the
entity's tracking range. Check that the HUD holds its last known position
while the entity is absent and resumes following it when tracking returns.
Check that the outline returns on the same target. Use a client profiler to
confirm that the [render lookup](../../architecture/rendering/outline.md#render-entity-uuid-lookup)
performs no traversal of the world's renderable entities in either interval.
Exclude vanilla rendering and fresh lookups when creating or cancelling a ping.

### Settings

1. Open [Player Info and Team Color](../../UI/settings-screen.md#dropdown-controls)
   in two locales. Narrow the window and change GUI Scale. Check the arrows,
   stacked rows, upward opening, one-row menu, wheel and scrollbar. With the
   narrator on, move between choices by mouse and Up/Down. Check that the
   selected value stays marked, the narrator follows the highlight and the
   tooltip leaves the choices visible where space permits. Rebind the player
   list key and check that Hold names the new key. Switch to Compact and
   verify that the closed button still explains what Player Info controls.
2. Click the caption or arrow to open the menu, then click a choice to confirm.
   Repeat using Enter, keypad Enter and Space. Hold a key across opening or
   confirmation and check for unintended edits. Try Escape, Tab, Shift+Tab,
   clicking the original button and clicking Back through an open menu. Check
   that cancellation preserves the value and focus traverses in both directions.
3. On Linux and macOS, test both [logging menus](../../UI/settings-screen.md#logging-profile-controls)
   by mouse and keyboard. Start each run at `NORMAL` with permission to edit
   server settings. Check that the closed help and ordinary choices do not
   reveal the hidden entry. Press Alt/Option after opening and verify that
   `DEBUG` stays hidden. Reopen with the modifier held and check that each
   choice explains whether sensitive information is logged. Release the
   modifier and choose `DEBUG`. Check the monitor subgroup,
   immediate client change and server draft. Reopen without the modifier: the
   caption still shows `DEBUG`, the menu omits it and help keeps the gesture
   hidden. Check the server row becomes read-only if permission is revoked
   during selection.
4. Start a new session with edit permission and `DEBUG` already active on the
   server. Open the server Debug page and revoke edit permission. Once the
   Preview and Tracking switches become read-only, restore permission and
   press a switch while it still appears disabled. Drag and release after it
   becomes editable. Verify that only a fresh click toggles it.
5. In Server Policy, type distinct white and black list drafts, switch target
   types and return. Check the drafts survive and switching views sends no
   request. While a field toggle is editable, open the menu over it and have
   another editor update policy. Check that a click aimed at the disappearing
   menu cannot toggle the field. Repeat the view switch as a read-only viewer.

### Marker target presentation

1. Open **Markers & Range** in English and one other bundled locale. Check the
   [row layout](../../UI/settings-screen.md#category-layout), hover and keyboard
   help, then narrow the window until the half-width controls need full rows.
2. Set the target name, icon, distance, extra text and author label to 2×,
   1.5×, 0.5×, 1× and 3× respectively. Change one at a time. Compare near and
   far targets with a diamond, a backed item, health labels and tracked items
   or fluids. Switch between compact and full author display. Check the
   [scale assignments](../../config/client.md#sound-reach-and-local-presentation)
   and inspect row separation at opposite scale extremes. In both pointer
   modes, check that distance affects the companion icon but not the arrow.
3. With the client closed, set `pingTargetTextScale` to `2.37`. Restart and
   check the caption and rendered size against the saved value. Click within
   the occupied stop, change a different setting and press Done. Confirm the
   file still holds `2.37`. Close the client, set the field to `2.375` and
   restart. Check that the handle projects to the higher stop. Move to another
   stop, return to the overview and press Done. Confirm the selected value
   persists on the next launch.
4. Close the client. Set `pingSize` to `137` and `pingIconScale` to `3`, and
   remove the other four marker scale keys. Restart and check that the icon
   control shows 3× and the other four show 1.37× after
   [migration](../../architecture/config/revisioning.md#same-version-shape-normalization).
5. With the client closed, set `pingExtraTextScale` to `4.1234567890123456789`.
   Restart at a width where the long caption puts **Extra Text Size** below
   **Distance Text Size**. Focus the extra text slider and scroll it to the top
   of the list. Press Right to select 5×. When the sliders share a row again,
   check that the focused slider remains visible and accepts the next arrow key.

### Marker names and extra information

Allow enough time for several pings to overlap. Have both players turn on
**Enable Intent Selection for Content** (`spatialSelector.contentIntentEnabled`)
and both marker color options. Compare the results with
[HUD row allocation and colors](../../architecture/rendering/hud_marker.md#target-information-rows-and-colors).

1. In **Details**, ping two different state properties of the same block in
   succession. Check for one icon, name, distance and author, with the newer
   property closest to the name. Have a teammate mark the first property with
   a different allowed annotation. Check that it appears once, then have the
   teammate cancel it while the first selection is still active. Check the
   restored annotation and current value. Each ping should produce one chat
   receipt; updates and cancellations should leave those messages intact.
2. Repeat on opposite halves of a double chest. Follow a property selection
   with a **Danger** ping. Check that the primary changes and the property
   keeps its source marker's color. **Details** uses the target type's default
   marker color even when the annotation has a different color.
3. Ping a plain block and a living entity. Check name coloring and the neutral
   health row. Select **Health** in **Details** and check that the same row
   gains emphasis once, the name keeps its original colors and the row occupies
   one slot. Turn each color option off in turn and repeat. Compare distance,
   author and chat colors separately.
4. Ping a dropped stack of 64 cobblestone blocks. Look for one centered label,
   `Cobblestone x 64` in English, with a white suffix. Vary **Target Text Size**
   and **Extra Text Size** so each part is taller in turn. Check the shared
   background, bottom alignment and spacing. Set **Maximum Target Info Lines**
   to `0` and repeat with a renamed single item. Check that its full name and
   ` x 1` remain visible. Restore the line limit.
5. Select **Item** in **Details** and have a teammate select **Item count**
   on the same drop. Check for two chat receipts and one HUD label without
   annotation prefixes. Have the teammate cancel. Only the count should lose
   its emphasis. For fresh pings, deny the count field on the server and
   check that the suffix disappears. Then allow the count and deny the item
   ID instead. Check that the suffix returns. Restore the original policy.
6. Color part of a translated item name with a resource pack. Mark **Item**
   with **Preserve Target Name Colors** enabled. Check that **Marker Content
   Color** switches the entire name between the source marker color and its
   original colors, even with **Marker Name Color** off. The count stays
   white. Repeat with only **Item count** marked: the name keeps its colors
   and the suffix switches between the source color and white. In a development
   client, supply contrasting marker colors for the two selections and verify
   that each part uses its own color.
7. Start with an unmarked container. Mark a property and track an item or
   fluid. Have a teammate track a second resource in the same container.
   Check the property first, followed by separate quantities without gaps.
   Have the teammate use **Unping** and confirm that only their row disappears.
   Have the two viewers use different limits. Set yours to `0` and change the
   remaining resource's amount. While the rows are hidden, check that the name
   keeps its original colors. Restore the limit and check that the updated
   count returns without a new chat message. In a development client, inject
   an `UNCERTAIN` tracking status and check that the row stays grey with
   content coloring on and off.
8. Use a resource pack that colors only part of a block's translated name.
   With name coloring on, toggle preservation of existing colors. Compare the
   whole name in both modes, then hide and restore the preservation control
   by toggling name coloring. Check that the previous choice returns.
9. In a development client, supply enough authorized annotations to fill the
   maximum number of rows. Reduce the limit one step at a time and check which
   rows remain closest to the name. Inspect spacing at different GUI scales,
   near the top of the screen and where two markers overlap.

### Direction indicator

Start from the default client configuration. Use a live client with a target on
screen, a target just outside the viewport in front of the camera, and a target
behind the camera. Open **Markers & Range** and:

1. Set **Off-Screen Target Pointer Position** to `Off`, `Crosshair`, and
   `Screen Edge` with both mouse and keyboard focus. Check that the controls
   below the position row expose no slider for `Off`, the radius for
   `Crosshair`, and the four margins for `Screen Edge`. Switch back to the mode
   that shows a slider and check its previous value.
2. In normal survival with the vanilla single-row hearts and armor bar visible,
   keep `Screen Edge` selected with the default bottom margin and ping a target
   below the viewport edge. Check that the bottom pointer sits above the armor
   row at the current GUI Scale, then change GUI Scale both up and down and
   check it stays there. Reduce Bottom Margin toward its minimum and confirm the
   vanilla HUD, with the hotbar still in front, may now occlude the pointer.
3. Set four distinct margin values. Ping each target while facing it, then turn
   until it is on screen or outside the viewport in front of the camera, and
   finally until it is behind the camera; ping again if a marker expires. `Off`
   must draw no pointer, including for the behind-camera target. `Crosshair`
   must place each pointer on its bearing from the crosshair at the configured
   GUI radius while the complete pointer has room; near the edge it retracts
   along that bearing instead. `Screen Edge` must place it inside the margins
   on the matching edge, with front and behind bearings preserved under
   asymmetric margins. An on-screen front target must not get a pointer.
4. In English and one other bundled locale, hover and keyboard-focus the
   position, radius and margin controls. Check that keyboard focus is visible.
   The closed position button should describe its purpose across mode changes.
   Highlight each mode and check that its tooltip and narration explain where
   the pointer appears or that it is hidden. Check both directions' effects in
   each slider's help.
5. Set left and top to maximum and right and bottom to minimum. Close settings
   with Done and note the four saved values in the client configuration file.
   With GUI Scale fixed, shrink only the width until 40% of the GUI width falls
   between the two horizontal settings. The left pointer should sit at 40% of
   the width; the right should keep its configured inset. Restore the width,
   then repeat vertically with the top and bottom pointers. While a cap is
   active, check that the four values in the file have not changed. Restoring
   the window should restore the original positions. If the window cannot
   reach a cap on a given axis, record that axis as covered only by the CPU
   fixture.
6. Change GUI Scale and confirm the crosshair radius keeps its configured
   GUI-pixel distance whenever the viewport has room, and is not clamped by
   the Screen Edge margins. If the viewport is too small, confirm the pointer
   retracts without changing the saved radius or the slider caption. Edit the
   radius in `Crosshair`, switch to `Screen Edge` to hide it, switch back to
   `Crosshair` and confirm the edit is shown again, then switch away and finish
   with Done; reopen and confirm the hidden edit persisted.
7. At an ordinary GUI Scale, select `Crosshair`, set its radius to 50 GUI
   pixels and Marker Icon Size to 1.5×, then return to the overview and press
   Done. Stand between two targets about one block to your left and right. Turn
   to ping each in turn, then face midway between them so both are off screen.
   Each icon should sit between the crosshair and its own arrow. Repeat with
   a 20-pixel radius at 3×, then at 4×, closing settings and
   renewing the pings for each observation. At the 20-pixel radius in an
   ordinary-sized window, the complete groups still have room, so both arrows
   should stay on that radius while the larger icons move beyond their arrow
   tips. If no icon moves outside, the fallback has not been verified.
8. Set the radius to 500, return to the overview, press Done, and note the saved
   value in the file. Turn to ping a target to the right and another above,
   then face forward so both are off screen. In a wide, short window the upper
   pointer should retract farther than the right one. Check each bearing and
   the 20-GUI-pixel margin for both arrow and icon. The icon may change sides
   of the arrow if it no longer fits inside at the reduced radius. Enlarge the
   window or reduce GUI Scale until the groups fit at the requested radius;
   renew the pings and check their positions and the unchanged file value.
9. With a nearby marker and Marker Icon Size at its maximum, make the
   viewport small enough that the whole group cannot fit. Check that excess is
   clipped without reducing the drawing scale. At that window size, check an
   ordinary marker near the visible edge and a `Screen Edge` pointer with a
   margin smaller than 20: neither should acquire the crosshair clip. If the
   window cannot reach the impossible-fit condition, record that part as
   unexercised.
10. Switch back to `Crosshair`, return to the overview and press Done to save
    the mode. Exit the client, set `directionIndicatorRadius` to 31 in
    `pingforit.json`, and restart. In a window with room, check the
    31-pixel radius and caption, with the handle at 30. Click or drag within
    that stop, close through Done, and confirm the file still contains 31.
    Reopen: one right arrow should select 35, then one left arrow should select
    30. Check the 20 and 500 endpoints and uneven increments, such as 23 to 25
    and 400 to 450. On reset, 100 should occupy the center stop.
11. Enable **Item Icons** and **Item Icon Background**. With no custom marker
    texture active, ping a block and a dropped diamond sword. Check on screen
    and in both pointer modes, over bright and dark terrain. The sword keeps
    its native colors over a translucent plate tinted by the Ping Type. Change
    the Ping Type and check the plate color. The default diamond and every
    arrow keep their Ping Type fill and RGB-inverse outline.
12. Repeat the diamond, sword and arrow checks at GUI scales 1, 2 and 3. Use
    the impossible-fit setup from step 9 to exercise actual clipping of the
    pointer's icon and plate. Separately, check that an ordinary on-screen near
    diamond marker overlapping a far item marker stays in front.
13. With an off-screen pointer visible, reload a test resource pack containing
    invalid JSON in `assets/pingforit/shaders/core/pingforit_direction_arrow.json`.
    Check that Minecraft reports the failed reload and recovers without a HUD
    crash. After recovery, ping again and check that the arrow draws. Repeat in
    both `Screen Edge` and `Crosshair` modes.
14. Turn **Item Icon Background** off. Check that the sword appears without a
    plate on screen, by the crosshair and at the screen edge.
    Turn **Item Icons** off: the background control should disappear
    and the fallback icon should have no plate. Save with Done, reopen settings
    and re-enable **Item Icons**. Check that the background preference is still
    off. Repeat the fallback check with a replacement marker texture.

Visible placement, scale, clipping, marker body and outline colors,
item backplates and value retention are the manual acceptance surface.
Buffer batching and flush counts are quantitative and belong to automated or
performance measurement, not visual inspection.

### Marker HUD submission and overlap

In a hidden OpenGL window, record the marker overlay's draw calls and GUI
flushes separately. Compare an empty overlay, one marker and increasing numbers
of separated markers at fixed GUI Scale. Include front-facing targets inside
and outside the viewport and targets behind the camera. Compare the two
pointer modes, repeated and alternating tints, and a native item between flat
icons. Count nonempty draws even when the GPU clips all of their pixels.

Compare color and depth against the same forms drawn in painter order. Include
a near translucent label background crossing a far glyph or diamond, two
overlapping replacement icons with low-alpha texels, and a portrait with a
translucent hat. Check that the crosshair clip ends before ordinary labels and
that later tracking annotations and the selector retain their own draw order.

### Marker outline GPU scenario

Use a hidden OpenGL window with Minecraft's `GuiGraphics` and `ItemRenderer`.
Compare stock sword and stone items with vanilla, including the native glint
on an enchanted sword. Use the same background under both the marker and the
reference, with the backplate on and off. Check a locally authored vanilla-baked
partial-alpha paper item with an interior hole and a disconnected out-of-slot
piece over nonuniform backgrounds. The hole should reveal the backing color
without changing its depth. Within a single pass, check a far diamond through
a near translucent backplate. For the
[two-pass check](../../architecture/rendering/hud_batching.md#boundaries),
verify that the farther ordinary diamond paints over the exposed part of the
nearer crosshair backplate. Check a 3D model extending behind its center plane.
Exercise direct and batched drawing at GUI scales 1, 2 and 3, including the
clip, depth and draw-order checks. Start with depth testing and writes disabled
and the depth function set to `GL_GREATER`. Check the enchanted sword's glint
and verify that both paths restore all three settings with either plate choice.

Compare warmed item-heavy scenes with both settings, logging
draw submissions and elapsed time separately from framebuffer readback. At
3840x2160 with GUI Scale 4 and `pingIconScale` 1.5, draw the same item at
GUI X 120 and 480 (left side and center). At the same distance and icon scale,
the plate should keep the same dimensions and alignment at both positions.

Substitute a low-alpha replacement arrow through the resource manager and check
its body and inverse outline. With the stock arrow at an 800x600 viewport,
GUI Scale 1 and `pingIconScale` 0.5, the due-right
`SCREEN_EDGE` arrow should keep its single body pixel and inverse cardinal
neighbors. In `CROSSHAIR` at a 100-GUI-pixel radius, check the body and inverse
stroke at `pingIconScale` 0.4, 0.5, 0.6 and 1.5; include `pingIconScale` 0.5 at
185° and `pingIconScale` 0.85 at 27°, measured clockwise from right, and vary
the subpixel position phase. Check that the layout stays the same in all
cases. Except for the due-right `SCREEN_EDGE` baseline above, a very small arrow
may lack rim pixels only beyond its original drawing bounds.

This developer GPU scenario is not a permanent repository test and does not
launch a loader or the game. It does not cover real client resource-pack
discovery, loader UI or arbitrary custom renderers.
