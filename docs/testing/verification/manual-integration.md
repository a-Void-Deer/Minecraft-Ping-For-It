# Manual and integration verification

[Verification index](README.md) · [Build checks](build-checks.md)

## Manual and integration scenarios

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
   ordinary pings.

### Selector readability

1. Switch Minecraft to each [bundled locale](../../../README.md#languages)
   other than English (US) and Simplified Chinese. Hold the ping key and open
   the root wheel and populated submenus.
2. Move focus between entries and inspect the visible titles. Look for clipped
   or unreadable text, untranslated keys, or unintended fallback text.
3. In Wheel Appearance → Opacity & text, switch High Contrast Mode between Off
   and On. Start a fresh hold after each change. Compare the [center guides](../../architecture/picking/wheel.md#native-selector-presentation)
   on dark, bright, textured and grayscale backgrounds. At the circle–divider
   junctions, look for bright seams during opening and closing.
4. Set Wheel Opacity and Wheel Target Opacity to their lowest supported values
   and Trail Opacity to zero. Confirm the first two sliders display percentages
   at their lowest stops and only Trail Opacity displays Off.

### Selector gestures

1. In Controls & Gestures → Spatial selector gestures, switch Gesture Awareness
   between Off and On, starting a fresh hold after each change. Focus an entry
   that has a submenu, then make a [qualified turn](../../architecture/picking/wheel.md#headless-spatial-menu-model)
   within that entry before Entry Dwell completes: with Off the submenu waits
   for Entry Dwell, and with On the qualified turn opens it.
2. Confirm that Return Ignores Gesture Awareness appears only while Gesture
   Awareness is on. With Gesture Awareness on and that exception off, return
   one level from a radial submenu by reversing toward the parent anchor, from
   an item or fluid row menu by reversing toward the selected row, and from a
   focused Back option by a qualified Back turn. With the exception on, confirm
   none of those gesture returns and that sustained Back hover still does.
3. In the inventory list, confirm an ordinary Back-side stroke does not
   return. With Gesture Awareness on and the exception off, reverse outward
   through the narrow corridor centered on the list's Back-edge midpoint and
   confirm one return, then confirm a qualified Back turn on the Back side also
   returns one level. After a return, keep the Ping key held, move the pointer
   out of Back focus and back into it, and confirm exactly one further return;
   releasing and starting a new session does not satisfy this check.
4. Hover Back on a radial menu, the list, and an item or fluid row's menu.
   Confirm each returns once, that its progress is the two-ended line along
   the bottom inside edge of the Back frame without a rear frame, and that
   holding the same focus does not cascade through levels. Confirm Forward
   enters the selected row's menu when content intent allows it, a wheel step
   selects the expected row, and releasing while Back is focused does not
   commit the selected row.
5. In Back-Hover Dwell, select the leftmost Follow Entry Dwell stop and check
   that the return waits the current Entry Dwell. Change Entry Dwell and
   confirm a fresh hold follows the new value. After a client restart with a
   hand-edited duration between slider stops, open the page, resize it, and
   save; confirm the exact value stays displayed and effective.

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
