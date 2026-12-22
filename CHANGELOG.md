# Ping For It Changelog

Changes since 0.5.1 beta2 (`128ff2ae`)

## Marker text and target info

- The HUD now shows details from several pings on the same target under one
  marker. If you track apples in a chest and a teammate tracks iron ingots in
  the same chest, you can see both counts together.
- **Maximum Target Info Lines** sets a shared limit of 0–10 extra lines per
  target (default: 3). Health and other properties come first, followed by
  tracked items and fluids. Choose **Hidden** to hide the lines while tracking
  continues.
- Three new color options in **Markers & Range** are on by default:
  - **Marker Name Color** tints the target name with the ping color when no
    specific details are marked.
  - **Preserve Target Name Colors** keeps the whole name as it is if any part
    already has a color.
  - **Marker Content Color** gives each highlighted property or tracking line
    the color of the ping that marked it. If several pings highlight the same
    property, the latest one wins.
- Dropped items now show the count beside the name, as in `Cobblestone x 64`,
  without using an extra line. In **Details**, you can highlight **Item** and
  **Item count** separately.

## Off-screen target pointers

- **Off-Screen Target Pointer Position** replaces the old on/off switch.
  - **Crosshair** places arrows around your crosshair at a radius of 20 to
    500 GUI pixels (default: 100).
  - **Screen Edge** (default) keeps the arrows along the edges of the screen.
    You can now adjust all four margins separately.
  - **Off** hides the arrows.
- If you had arrows enabled, you keep **Screen Edge**. If you had them
  disabled, they stay off.
- Fixed arrows pointing the wrong way for targets exactly to the side of the
  camera.

## Marker icons and label sizes

- Default marker diamonds and direction arrows now have outlines in the inverse
  of their ping color.
- **Item Icon Background** adds a translucent slot behind item icons, tinted
  with the ping color. It's on by default.
- Fixed flat item icons appearing in front of nearer markers where they overlap.

You can now enlarge icons and arrows without enlarging the text. **Ping Size**
has been split into five sliders, each ranging from 0.1× to 20×.

| Setting | What it resizes | Default |
| --- | --- | --- |
| Marker Icon Size | On-screen and off-screen icons, item backgrounds and direction arrows | 1.5× |
| Target Text Size | Target names | 2× |
| Distance Text Size | Distances and player portraits in Compact mode | 1× |
| Extra Text Size | Dropped item counts, target properties and inventory tracking lines | 1× |
| Author Label Size | Separate player names and portraits | 1× |

Your old **Ping Size** carries over to each slider you haven't already set
separately. For example, 125% becomes 1.25×.

## Navigating the ping wheel

- **Gesture Awareness** is now off by default. To open a submenu, point at
  its option and pause at the outer ring. The default wait is **450 ms**.
  Turn on **Gesture Awareness** to skip the wait with a sharp turn.
- **Virtual Pointer Sensitivity** lets you adjust how fast the pointer moves
  on the wheel and in inventory lists without changing camera sensitivity.

### Going back

- Hovering over **Back** now works with gestures on or off. The timer starts
  when you reach the outer ring on a wheel, or move one **Entry Stroke Length**
  past the **Back** edge of an inventory list. **Back-Hover Dwell** follows
  **Entry Dwell** by default, but you can set a separate delay.
- With gestures on, you can also retrace your path or make a sharp turn on
  **Back**. In an item or fluid submenu, retrace toward the selected row to
  return to the list.
- **Return Ignores Gesture Awareness** lets you use gestures to enter submenus
  while keeping **Back** hover-only. It appears when **Gesture Awareness** is
  on and keeps your choice from **Require Sustained Hover to Return**.
- A single hover or gesture takes you back one level. Move off **Back** before
  using it again.
- To prevent accidental returns, **Back** can freeze if you graze the side of
  its sector within half a second of turning from one wheel into another.
  While covered in ice, it ignores hovers and gestures. Move off **Back** to
  thaw it immediately, or wait just over five seconds and start a fresh hover
  or gesture.

## Wheel appearance

- A new outer ring shows your **Entry Stroke Length**.
  - **Between the center deadzone and the ring**, the wheel highlights a
    sector while the labels stay put. You can release the Ping key here to
    choose a direct action.
  - **At the ring**, the selected option grows, replaces the crosshair and
    follows your pointer with the gesture trail. Other options shrink and fade.
    **Back** highlights without following the pointer.
  - If the two rings overlap, move past the shared ring to leave the deadzone.
- A stacked frame marks options that open submenus. As you hover, a line along
  the bottom fills from both ends. On wheels and inventory lists, **Back** now
  uses this line in place of the animation around its border.
- Parent wheels keep the path you chose and hide the extra **Back** buttons
  and sector dividers. Item and fluid lists also hide **Back** while a submenu
  is open.
- Even small submenus now leave room for a full entry stroke between the
  center and each option, including beside inventory lists.
- Wheel guides and connecting lines are brighter.
- **High Contrast Mode** adds dark outlines to the rings and sector dividers.
- **Wheel Opacity** and **Wheel Target Opacity** now range from 20% to 150%.
  Saved values below 20% are raised to 20%. **Trail Opacity** ranges from 0%
  to 150%, so you can still hide the trail. Above 100%, translucent elements
  become more opaque without getting brighter.
- Both **Wheel Option Font Size** and **Wheel Target Font Size** now top out
  at 400%, down from 1000%.

## Settings dropdowns

- **Team Color**, **Player Info** and other settings now use dropdowns. Each
  choice has its own tooltip. Long menus scroll independently of the page.
- `Enter` or `Space` opens a dropdown and confirms a choice. Use `↑` and `↓`
  to browse without changing the setting, or `Esc` to cancel.
- You can browse **Server Policy** by target type even with read-only access.
  Fixed clicks carrying over to newly enabled settings when permissions change.
- Fixed keyboard focus moving out of view when settings appear or disappear.
- Missing or invalid **Player Info** and **Team Color** values now fall back
  to **Hold** and **Full**, respectively.

## Client settings sliders

- **Entry Stroke Length** now ranges from 30 to 100 GUI pixels. **Center
  Deadzone** (10–60 px) can't exceed the stroke length, and **Root Menu
  Distance** (32–120 px) can't fall below it. Both adjust as needed when you
  change the stroke length or load a config.
- **Entry Dwell** and **Back-Hover Dwell** now range from 50 ms to 4 seconds.
  At its leftmost position, **Back-Hover Dwell** follows **Entry Dwell**.
- Integer sliders preserve saved values that fall between steps until you move
  the handle to a different step. For example, with **Entry Dwell** set to
  950 ms, the handle sits at 1 second, but the slider reads `950ms` and the
  wheel waits 950 ms.

## Client defaults and upgrades

New client configs and **Reset All** use these wheel defaults:

| Setting | Previous default | New default |
| --- | --- | --- |
| Entry Stroke Length | 50 GUI pixels | 42 GUI pixels |
| Entry Dwell | 180 ms | 450 ms |
| Back-Hover Dwell | 500 ms | Follow Entry Dwell setting |

`0.5.1` keeps your saved values for these three settings. Starting
with `0.5.2-pfi-beta1`, loading an older config updates each setting only if
it still matches its previous default. For example, if you set **Entry Dwell**
to 300 ms and left **Back-Hover Dwell** at 500 ms, **Entry Dwell** stays at
300 ms and **Back-Hover Dwell** starts following it.

## Rendering performance

- The ping wheel now draws guides, pointer trails and borders in batches to
  reduce draw calls. (Huge performance improvement - about 60% less frame time
  when rendering the wheel)
- The HUD groups compatible marker icons, labels, player portraits and arrows
  into fewer draw calls. Inventory tracking labels are batched separately.
- Markers and outlines now use Minecraft's entity index when available and
  share lookup results. The renderer skips outline lookups when no entity
  outlines are active.

## Error handling and logs

- If the ping wheel fails to prepare its display, it cancels the interaction
  without sending a ping or applying an unseen selection. Release the Ping key
  before trying again. A red chat message points you to the log at most once
  per game launch.
- If an inventory icon fails to load, you can still see the name and quantity
  and select the row. Recoverable errors preparing a marker label or outline
  now affect only that element.
- Diagnostic messages now explain what failed, which fallback was used and
  when rendering recovered. Entries below `WARN` stay on one line.

## Documentation

- Added `CONTRIBUTING.md` with guidelines for branches, pull requests and Java
  style. Updated `docs/AGENTS.md` with an example of how to keep upgrade notes
  focused on the settings that change.
- Shortened the verification guides and updated `docs/testing/verification/README.md`
  to explain where to document coverage, known gaps and manual checks.
  The manual checks now cover off-screen pointers, overlapping HUD markers,
  **Back** gestures and rendering failures.
- Updated `disciplines/logging.md` with guidance on stating the outcome of an
  operation before listing diagnostic details.
- Reorganized the documentation index by topic and added visual guides
  explaining how to pick targets through gaps, read off-screen arrows and
  open submenus on the ping wheel.
- Other documentation changes related to changes above.
