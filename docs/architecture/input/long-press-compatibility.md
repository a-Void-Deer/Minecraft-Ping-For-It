# Long-press compatibility

With compatibility enabled, rapid clicks can act as one continuous hold after
the first tap. If the first capture is still pending, a later press outside
the rapid-click window can instead start a separate interaction once the first
tap has been sent. Each path has one slot, not a queue of creates.

See [client configuration](../../config/client.md#press-wheel-and-cancellation-interaction)
for the settings and [long-press timing](long-press.md) for how the window
(the *slice*) relates to the hold threshold.

## Observed mode and slice

The client checks the mode and effective slice at relevant raw input events
and render frames.

- **Switched on:** An ordinary first interaction already in progress continues
  until it ends. It does not start a compatibility sequence. The client clears
  [double-click Danger](double-click-danger.md) recognition without changing
  the held settings, aborting that first capture or replaying a stored press.
  Danger recognition stays off while compatibility is enabled.
- **Switched off:** The client aborts the baseline interaction and the
  compatibility sequence when it observes the change. A press that detects
  the change does not start a fresh tap.

The general [capture abort rules](../picking/capture.md#interaction-lifecycle-aborts)
also apply.

Both paths wait for **local dispatch** of the first tap's default `CreatePing`.
It must pass the courtesy limiter, be recorded as dispatched and reach the
sender. A wheel selection cannot qualify, even if it uses the default Ping
Type. Server acceptance is not required. See
[rate policy](../config/rate-limit.md#create-only-dispatch-boundary) and the
[declined-create tests](../../testing/verification/interaction.md#capture-wheel-and-cancellation).

## Rapid-click virtual hold

1. The first release goes straight to the ordinary interaction. A second
   physical press within one slice of the first press locks its own ray and
   [Cancel Marker selection](../picking/wheel.md#cancel-marker-selection).
   If that ray is unavailable, drop the rapid click rather than sampling it
   later. Further presses within one slice of the preceding press extend the
   window without replacing the second press's aim.
2. If the first tap has already reached local dispatch, start the virtual
   hold on the second press. If capture is still pending, wait for dispatch.
   Drop the rapid clicks if the window expires first or dispatch fails.
3. The new baseline measures time from the **first press** but uses the
   **second press's ray**. It reads range and selection policy when it starts
   [capture](../picking/capture.md). The client consumes the rapid clicks'
   releases and presents the key as held on render frames.

A later raw edge or frame ends the sequence only when the gap from the last
press is **greater than** the slice. Equality still qualifies. A lifecycle
abort or a switch out of compatibility mode can end it sooner.

| Wheel at the end of the window | Result |
| --- | --- |
| Open | Apply ordinary [wheel release](../picking/wheel.md#radial-release-result). |
| Never opened | Abort the still-pressed interaction without another default tap. |
| Already closed | Discard the candidate without another default tap. |

One press can end an expired candidate and start a new baseline. The client
locks the new aim and Cancel Marker choice **before** resolving the old
release. A marker dismissed by that release cannot change the new lock.

## Pending-first-capture deferred fresh press

If the first tap is still waiting for capture, a press **outside** its slice
can become a deferred fresh press. The client saves that press's timestamp,
immutable ray and [Cancel Marker selection](../picking/wheel.md#cancel-marker-selection).
It remembers whether the player released the key. It does not yet trace a
target or sample range and selection policy.

After the first tap reaches local dispatch, the client starts ordinary
[capture](../picking/capture.md) using the saved ray and the range and policy
in effect at capture start. It applies any remembered release to this new
interaction. Ordinary timing applies whether capture finishes immediately or
later. If the ray is missing or the first tap ends without a qualifying
dispatch, the client discards the deferred press.
