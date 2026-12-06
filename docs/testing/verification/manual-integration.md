# Manual and integration verification

[Verification index and evidence rules](README.md) · [Build checks](build-checks.md)

## Pending manual and integration matrix

### General

1. Join the same server and dimension from two clients on the same non-empty
   ping channel. Pick a nearby ordinary block both can see with no other marker
   on it. Have one client ping the block and confirm that both see the marker.
   While it is still active, have its creator cancel it and check that it clears
   on both clients. Swap creator and observer, then repeat.
2. For a separate [expiry control](../../architecture/markers/client-state.md#client-record-and-visual-state-transitions),
   set both clients to follow-server display duration before sending another
   marker. Let it expire without cancelling and check that it clears on both
   clients without a lingering display.
3. With the other mods under test installed on the appropriate client or
   server, repeat the appearance, cancellation and expiry checks above for
   ordinary pings. Record any differences on either client.

### Selector readability

1. Switch Minecraft to each [bundled locale](../../../README.md#languages)
   other than English (US) and Simplified Chinese. Hold the ping key and open
   the root wheel and populated submenus.
2. Move focus between entries and inspect the visible titles. Look for clipped
   or unreadable text, untranslated keys, or unintended fallback text. Record
   the locale and menu for each finding.

### Settings

On both macOS and Linux, use a live Minecraft client with an integrated or
dedicated server and permission to edit server settings. In the focused game
window, repeat these steps for both [logging rows](../../UI/settings-screen.md#logging-profile-controls):

1. Set the row to `NORMAL`. Hold Option on macOS or Alt on Linux and activate
   the row twice. Check for `DEEP` after the first activation and `DEBUG` after
   the second.
2. Release the modifier without activating the row. Check that its caption stays
   at `DEBUG`.
3. Activate the row again with the modifier released. Check that it moves to
   `NORMAL`. Activate it twice more without the modifier; the caption should
   cycle through `DEEP` and back to `NORMAL`.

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
4. Hover and keyboard-focus the position, radius, and margin controls in English
   and one other bundled locale. Check readable help that names every mode and
   states both directions' effects for each slider.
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
   pixels and Ping Size to 150%, then return to the overview and press Done.
   Stand between two targets about one block to your left and right. Turn to
   ping each in turn, then face midway between them so both are off screen.
   Each icon should sit between the crosshair and its own arrow. Repeat with
   a 20-pixel radius at 300%, then at the 400% maximum, closing settings and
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
9. With a nearby marker and Ping Size at 400%, make the viewport small enough
   that the whole group cannot fit. Check that excess is clipped without
   reducing the drawing scale. At that window size, check an ordinary marker
   near the visible edge and a `Screen Edge` pointer with a margin smaller than
   20: neither should acquire the crosshair clip. If the window cannot reach
   the impossible-fit condition, record that part as unexercised.
10. Switch back to `Crosshair`, return to the overview and press Done to save
    the mode. Exit the client, set `directionIndicatorRadius` to 31 in
    `pingforit.json`, and restart. In a window with room, check the
    31-pixel radius and caption, with the handle at 30. Click or drag within
    that stop, close through Done, and confirm the file still contains 31.
    Reopen: one right arrow should select 35, then one left arrow should select
    30. Check the 20 and 500 endpoints and uneven increments, such as 23 to 25
    and 400 to 450. On reset, 100 should occupy the center stop.

Visible placement, scale, clipping and value retention are the manual
acceptance surface. Buffer batching and flush counts are quantitative and
belong to automated or performance measurement, not visual inspection.
