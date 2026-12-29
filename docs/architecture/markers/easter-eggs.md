# Easter eggs

An Easter egg is a series of timed messages above a Ping. When the server
selects a script, every recipient gets the same script ID. Each client shows
the messages in the player's language.

Players with permission to edit server settings can adjust the frequency
under [Debug](../../UI/settings-screen.md#easter-egg-controls). Each player
chooses whether to see the messages. See
[verification](../../testing/verification/README.md#easter-eggs) for automated
coverage and live scenarios.

## Selection

The server checks the [configured frequency](../../config/server.md#easter-egg-frequency)
once when it commits a Ping, including an inventory `SELECT`. `OFF` skips the
roll. Rejected requests, previews, removals, replays, external target refreshes
and inventory repairs never trigger a roll.

- **`OFF` or a miss:** the marker carries `NONE` and has no script to play.
- **Hit:** the server uses its local date and time to find the eligible group
  in the [script catalogue](#script-catalogue). If the group has one script,
  the server uses it directly. Only a group with multiple scripts needs a
  second draw to choose one at random.

The server freezes the choice and the [marker lifetime](../authority/marker_lifecycle.md#easter-egg-lifetime)
together. Each `CREATED` snapshot for that marker carries the same
[script ID](../network/protocol.md#what-created-installs). A change of date or
frequency cannot change an existing marker's script.

## Playback

When the client [first accepts a marker](client-state.md#client-record-and-visual-state-transitions)
with a script, it records the start time on a monotonic clock. The elapsed
time in milliseconds determines the current message, or *cue*, independently
of game ticks. A refresh or replay for the same marker ID preserves the start
time, as do language changes and resource reloads.

Turning off [Show Easter Eggs](../../config/client.md#sound-reach-and-local-presentation)
hides the line on that client. The clock runs even if the setting was off
when the client accepted the marker. Turning it on reveals the current cue
for each target, if any.

Playback never extends the marker's [local display deadline](client-state.md#visual-deadline-fixing).
A short display duration or early removal can cut the script short. Only the
owner can cancel the marker. If the owner's client retains it after `EXPIRED`,
the owner can [dismiss it locally](client-state.md#local-retention-is-not-server-cancellation-authority).
Finishing a script does not remove the marker.

### Several Pings on one target

The HUD checks the target's [renderable markers](client-state.md#hud-winner-slot-and-presentation-selection)
from newest to oldest and shows the first active cue it finds. The cue and
the primary marker's icon can come from different markers. If no marker has
an active cue, the HUD draws no Easter egg line. Changing the winner, primary
marker or source of the cue never restarts a script.

For example, Alice pings a chest and gets an Easter egg. Bob pings the same
chest while Alice's second cue is showing. Both players receive both markers,
and both markers remain renderable.

- If Bob gets no script, Alice's message continues even if Bob's marker
  supplies the icon.
- If Bob gets a script, his first cue takes over the line. If he cancels
  while Alice's marker is still renderable and her script is active, the HUD
  returns to her current cue.

## Script catalogue

A cue shows its text and any decoration from its start time until the next
cue begins or playback ends at 10,000 ms. The client resolves each cue as
`easter_egg.pingforit.<cue>` in its
[selected language](../../../README.md#languages). The
[HUD line](../rendering/hud_marker.md#easter-egg-line) can sit above the
ordinary rows or temporarily replace them. The New Year and fallback scripts
leave the ordinary rows visible.

### New Year

The windows repeat each year in the server's local time zone. Each includes
its start and excludes its end. Cue times are milliseconds since the client
began playback.

| Server local time | Script | Cue starts (ms) |
| --- | --- | --- |
| December 29 00:00 to December 31 18:00 | `NEW_YEAR_EARLY` | 0 `greeting`, 3000 `early`, 8000 `bye` |
| December 31 18:00 to January 2 04:00 | `NEW_YEAR` | 0 `greeting`, 3000 `right_time`, 5000 `celebration` |
| January 2 04:00 to January 6 00:00 | `NEW_YEAR_LATE` | 0 `greeting`, 3000 `late`, 5000 `wish` |

Only `celebration` adds a decoration. One flat firework rocket texture
(`minecraft:textures/item/firework_rocket.png`) appears on each side of the
celebration message, even when item icons are hidden.

### Fallback

A hit outside the seasonal windows selects `UNDEFINED`. It starts with
`undefined` at 0 ms and switches to `out_of_ideas` at 3000 ms.
