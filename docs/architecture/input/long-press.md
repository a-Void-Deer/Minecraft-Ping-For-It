# Long-press timing

Hold the Ping key to open the wheel without moving the pointer. An optional
gesture can make the wheel eligible to open sooner. For an ordinary hold,
releasing before the wheel actually opens still counts as a tap. See
[client configuration](../../config/client.md) for the timing settings.

## Ordinary long press

The wheel becomes eligible to open when the hold reaches `wheelHoldMillis`.

Only compatibility mode uses `longPressCompatibilitySliceMillis` to decide
whether successive presses are close enough together. The effective slice is
at most half the effective hold threshold. Changing the threshold revalidates
the slice.

## Optional physical-hold gesture

The shortcut requires a continuous physical hold of the player's rebindable
Ping key, whether bound to a keyboard key or a mouse button. Measure the wait
from that press. Time spent virtually held in compatibility mode does not
count. For the preference and its relationship with compatibility mode, see
[client configuration](../../config/client.md#spatial-selector-interaction).

While the [shortcut is active](../picking/wheel.md#pre-open-trajectory-and-resource-fallback),
both conditions must hold:

1. The elapsed time is **at least** the minimum wait frozen for this hold.
2. The pointer's current net displacement from its position at press, in
   GUI-scaled units, is **strictly greater** than the frozen center deadzone.

The conditions can be met in either order. If the pointer moves outside first
and stays there, a frame can recognize the gesture when the wait ends without
another move callback. If the pointer returns inside, neither the earlier
excursion nor the total path length satisfies the distance check. Moving
outside after the wait also qualifies. Neither condition is required for an
ordinary long press.

## Actual-open boundary

[Press-time capture](../picking/capture.md#baseline-release-and-actual-wheel-opening)
defines when the client samples settings and when a frame can open the wheel.
See [mouse ownership](../picking/wheel.md#mouse-ownership) for the handoff from
passive observation to selector input and
[opening and selection](../picking/wheel.md#opening-and-selection) for what
happens next. [Long-press compatibility](long-press-compatibility.md) covers
rapid and deferred presses.
