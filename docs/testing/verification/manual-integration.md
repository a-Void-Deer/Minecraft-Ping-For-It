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

1. In Controls & Gestures → Spatial selector gestures, switch Gesture Selection
   Mode between Off and On, starting a fresh hold after each change. Focus an
   entry that has a submenu, then make a [qualified turn](../../architecture/picking/wheel.md#headless-spatial-menu-model)
   within that entry before Entry Dwell completes: with Off the submenu waits
   for Entry Dwell, and with On the qualified turn opens it.
2. With Require Sustained Hover to Return off, check in both modes that Back
   still returns by a turn rather than by reversing along the approach path.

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
