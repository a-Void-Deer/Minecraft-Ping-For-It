# Ping For It Changelog

Changes since 0.5.1 beta2 (`a51a850b`).

### Off-screen target pointers

- In **Markers & Range**, set **Off-Screen Target Pointer Position** to
  **Crosshair**, **Screen Edge** or **Off**. If you had direction indicators
  enabled, you keep **Screen Edge**, the default. If you had them disabled,
  they stay off.
- **Crosshair** places arrows around your crosshair at a radius of 20 to 500
  GUI pixels (default: 100). Each arrow moves inward as needed to fit the
  screen. If its icon won't fit between the crosshair and the arrow, it moves
  past the arrow tip.
- **Screen Edge** now lets you adjust all four margins separately in the
  settings screen. The arrow and icon move apart when they would overlap.
  Switching modes preserves your radius and margins.
- Fixed arrows pointing the wrong way for targets exactly to the side of the
  camera.

### Marker icons

- Default marker diamonds and direction arrows now have outlines in the
  inverse of their ping color.
- **Item Icon Background** adds a translucent slot tinted with the ping color
  behind item icons, both on screen and next to off-screen arrows. It's on by
  default and can be turned off independently of **Item Icons**.
- Raised the **Ping Size** limit from 300% to 400%. The slider starts at 40%,
  but you can set smaller sizes down to 0% in the client config.
- Fixed flat item icons appearing in front of nearer markers where they overlap.

### Navigating the ping wheel

- Turn gestures are now opt-in. To open a submenu, move out to the entry
  stroke ring and pause on its option. Enable **Gesture Awareness** to open
  it by turning at or beyond the ring instead of waiting.
- Hovering over **Back** now works with or without gestures. Each hover or
  gesture takes you back one level. Move away from **Back** before returning
  again. In inventory lists, hovering over **Back** also prevents the scroll
  wheel from changing rows.
- **Gesture Awareness** also lets you turn or retrace your path to go back
  unless **Return Ignores Gesture Awareness** is on. This switch appears only
  when **Gesture Awareness** is on and keeps your choice from the old
  **Require Sustained Hover to Return** setting.
- With Back gestures enabled, retrace toward the selected item or fluid row to
  return to the list. To return from the list to **Details**, move outward
  through the middle of the **Back** edge, or move at least one entry stroke
  beyond that edge before turning.
- **Virtual Pointer Sensitivity** in **Controls & Gestures** lets you adjust
  how far the pointer moves on the wheel and in inventory lists, independently
  of camera sensitivity and scroll speed. It defaults to 1× and ranges from
  0.05× to 20×.

### Wheel appearance

- Between the center deadzone and the new **Entry Stroke Length** ring, the
  wheel highlights a sector while the labels stay put. You can already release
  the Ping key here to choose an action. At the outer ring, the highlighted
  option grows, follows the pointer and takes over the gesture trail. **Back**
  stays in place. If both rings coincide, move past the ring to leave the
  deadzone.
- A stacked frame marks options that open submenus. As you hover, a line fills
  inward from both ends to show how long until the submenu opens. **Back**
  uses the same progress line on the wheel and in inventory lists.
- Wheel guides and connecting lines are easier to see. Under **Wheel
  Appearance**, enable **High Contrast Mode** to give the rings and sector
  dividers a light center with a dark outline.
- Parent wheels now show the path you took without extra **Back** labels or
  sector dividers. Opening an item or fluid submenu also hides the list's
  **Back** button until you return.
- Wheel options now sit at least one entry stroke from the center, even in
  small submenus. Item and fluid submenus leave room for this spacing beside
  the list.
- **Wheel Opacity** and **Wheel Target Opacity** now range from 20% to 150%.
  Lower values count as 20%. **Trail Opacity** ranges from 0% to
  150%, so you can still hide the trail. Values over 100% make translucent
  elements more opaque without brightening their colors.
- **Wheel Option Font Size** and **Wheel Target Font Size** now top out at
  400%, down from 1000%.

### Client settings sliders

- **Entry Stroke Length** now ranges from 30 to 100 GUI pixels. **Center
  Deadzone** ranges from 10 to 60 GUI pixels but can't exceed the stroke
  length. **Root Menu Distance** can't be shorter than the stroke. Both limits
  apply when loading or editing settings.
- **Entry Dwell** and **Back-Hover Dwell** now accept durations from 50 ms to
  4 seconds. At 1 second the display switches from milliseconds to seconds
  (for example, `1.5s`). Choose **Follow Entry Dwell setting** to use the same
  delay for entering a submenu and going back.
- For values between slider stops in the client config, the handle now sits at
  the nearest stop. For example, an **Entry Dwell** of 950 ms still displays
  and takes 950 ms even though the handle sits at 1 second. On stepped integer
  sliders, moving within the same stop keeps your exact value.

### Client defaults and upgrades

New and reset client settings use these defaults:

| Setting | Previous default | New default |
| --- | --- | --- |
| Ping Size | 100% | 150% |
| Entry Stroke Length | 50 GUI pixels | 42 GUI pixels |
| Entry Dwell | 180 ms | 450 ms |
| Back-Hover Dwell | 500 ms | Follow Entry Dwell setting |

- The wheel migration does not run in `0.5.1-pfi-beta2`. Starting with
  `0.5.2-pfi-beta1`, loading an older config (including one saved by
  `0.5.1-pfi-beta2`) updates each wheel setting in the table only if its value
  exactly matches the previous default. The migration skips **Ping Size**.
- When you upgrade from `0.5.1-pfi-beta1` or earlier, the double-click
  **Danger** window changes to 160 ms only if it was set to 100 ms.

### Rendering performance

- The ping wheel now draws guides, pointer trails and borders in batches to
  reduce draw calls.
- The HUD groups compatible marker icons, labels, player portraits and arrows
  into fewer draw calls. Inventory tracking labels are batched separately.

### Documentation

- Added `CONTRIBUTING.md` with guidance on branches, ports, pull requests,
  AI disclosure and Java style.
- Condensed the verification guides and added manual checks for off-screen
  pointers and overlapping HUD markers.
