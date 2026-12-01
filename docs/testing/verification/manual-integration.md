# Manual and integration verification

[Verification index and evidence rules](README.md) · [Build checks](build-checks.md)

Additional requirements for this file: 
- Clear manual retest steps (or multiple step groups) should be provided to facilitate retesting.
- User may delete the relevant entries after completing manual verification. Do not take this as a signal that further writing is not allowed.
- This document follows the style requirements of docs/AGENTS.md.

## Pending manual and integration matrix

### General

- General multiplayer and other-mod playtests remain pending.
  - Limited recorded observation.

### Selector readability

- Layouts in different language except en-US and zh-CN are not validated. May be truncated or missing translation.

### Settings

On macOS and Linux, on a live client and a dedicated or integrated server, with a Minecraft window and the platform modifier key (Option on macOS, Alt on Linux), exercise both logging rows through activation with the modifier held and released. Confirm that a current `DEBUG` value keeps its caption when the modifier is released, the next non-modifier activation exits to `NORMAL`, and `DEBUG` cannot be selected again without the modifier.

- Virtual Pointer Sensitivity (pending):
  1. With the client closed, set `spatialSelector.virtualPointerSensitivity` to
     `0.63` in the [client configuration](../../config/client.md#spatial-selector-interaction).
     Open the client's **Controls & Gestures** page and find Virtual Pointer
     Sensitivity under the non-interactive **Spatial selector gestures** heading.
     Use Back to return to the overview, re-enter the page, then confirm the
     [slider](../../UI/settings-screen.md#client-slider-display-and-editing)
     still reads `0.63×` with its handle at the `0.65×` stop. Without moving
     it, use Back, then Done at the root, and verify the file still contains `0.63`.
  2. At each of two GUI scales, test both a low and a high sensitivity. After
     every sensitivity change, use Back, then Done, and start a fresh Ping
     hold. Away from the screen edge, repeat the same mouse movement and
     confirm the higher sensitivity moves the pointer farther
     on the [radial menu](../../architecture/picking/wheel.md#headless-spatial-menu-model).
     In an [inventory list](../../architecture/picking/wheel.md#inventory-list)
     with at least two rows, scroll one whole step toward an adjacent row and
     confirm it becomes selected. Vertical mouse movement then leaves Y still
     through the original raw unlock threshold and only the excess moves it.
     At the screen edge, reverse mouse direction and confirm the pointer moves
     inward immediately.
