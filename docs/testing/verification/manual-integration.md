# Manual and integration verification

[Verification index](README.md) · [Build checks](build-checks.md)

## Manual and integration scenarios

### Selector readability

1. Selecter readability under languages other than English(US) and Simplified Chinese.
   - Switch Minecraft to each [bundled locale](../../../README.md#languages) other than English (US) and Simplified Chinese. Hold the ping key and open the root wheel and populated submenus.
   - Move focus between entries and inspect the visible titles. Look for clipped
   or unreadable text, untranslated keys, or unintended fallback text.

### Settings

1. On both macOS and Linux, use a live Minecraft client with an integrated or dedicated server and permission to edit server settings. In the focused game window, repeat these steps for both [logging rows](../../UI/settings-screen.md#logging-profile-controls):
   - Set the row to `NORMAL`. Hold Option on macOS or Alt on Linux and activate the row twice. Check for `DEEP` after the first activation and `DEBUG` after the second.
   - Release the modifier without activating the row. Check that its caption stays at `DEBUG`.
   - Activate the row again with the modifier released. Check that it moves to `NORMAL`. Activate it twice more without the modifier; the caption should cycle through `DEEP` and back to `NORMAL`.
