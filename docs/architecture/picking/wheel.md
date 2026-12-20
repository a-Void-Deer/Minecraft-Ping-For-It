# Wheel interaction and cancellation

> **Coverage.** This topic states the native-selector interaction contract.
> See [headless spatial radial menu tests](../../testing/verification/interaction.md#headless-spatial-radial-menu).

## Opening and selection

Opening follows [capture readiness and the present-frame boundary](capture.md).
Every subsequent action operates on the captured context, except the Precise
branch, whose candidates are live while that branch is active
([Precise](#precise)). An actually open
selector has no elapsed-time auto close: it ends through a release, a
cancellation, or an interaction lifecycle abort. An enabled inventory surface
stay-open is the confirmed release exception, owned by
[inventory selection stay-open](#inventory-selection-stay-open). Pre-open
release behavior is owned by
[capture](capture.md#baseline-release-and-actual-wheel-opening).

One held interaction consumes one immutable, validated
[spatial-selector settings](../../config/client.md#spatial-selector-interaction)
snapshot; editing the live configuration cannot change a gesture already in
progress by mutating that snapshot. The pre-open shortcut disqualifications
below still apply. The retired persisted wheel radius and wheel timeout keys
never configure this interaction; their removal and migration are owned by
[revisioning](../config/revisioning.md#ordered-migration-and-writeback) and
[client configuration](../../config/client.md#obsolete-keys).

### Pre-open trajectory and resource fallback

While the optional
[physical-hold gesture](../input/long-press.md#optional-physical-hold-gesture)
remains active, actual opening carries the complete admitted pre-open movement
into the selector once, in its original order and with its original sample
times. The stroke, dwell, turn corners and trail therefore continue from the
press. The stored
pre-open deltas remain unchanged, so replaying a sample through the same
logical-input settlement as live movement applies the held virtual pointer
sensitivity exactly once. That multiplier never participates in shortcut
qualification, which continues to compare raw GUI net displacement under the
[physical-hold gesture](../input/long-press.md#optional-physical-hold-gesture).
This handoff does not backdate actual opening or native input ownership.
Release, abort, or an observed activation of compatibility mode discards the
pending shortcut movement instead of replaying it into another hold.

Pre-open trajectory storage and handoff work are bounded. Exceeding that
resource bound disables only this hold's gesture shortcut and discards its
entire trajectory; neither a retained prefix nor a later tail may be replayed,
and later movement cannot revive the shortcut within that hold. The current
interaction token, original press time, frozen target, capture and held state
remain intact. Nothing is sent early, and no additional notice is shown.
Ordinary long press continues from the original press time under
[capture's actual-open gates](capture.md#baseline-release-and-actual-wheel-opening);
if it opens, its selector starts at the center and accepts only subsequent
owned input. A release before an actual open keeps the ordinary default-create
path, including waiting for pending capture. The next physical press can use
the shortcut again, without changing its persisted preference.

## Native selector presentation

If an exception prevents the active selector from preparing its required
layout or display before drawing, abort that interaction under the
[lifecycle rules](capture.md#interaction-lifecycle-aborts). A release must not
commit an unseen choice, a previous frame's candidate or a default ping.
Key repeats from the interrupted hold cannot start another interaction before
the physical release. See [wheel interruption feedback](../../UI/ping-feedback.md#wheel-interruption).

A failed exit animation can be discarded on its own. A missing optional icon
leaves the row's text, quantity and selection identity intact. Failures during
rendering follow the
[client rendering isolation boundary](../security.md#isolation-and-resource-lifetime).

The selector keeps square nodes and straight interaction guides, with the
radial underlays and the center circles as its only curved elements: options are
framed by rectangular borders, the pointer is a straight crosshair, the trail
is a series of small squares, and menu guides are straight lines. A radial menu
may place a semi-transparent circular sector under each entry to make its
bearing and angular span legible and to support label contrast. This sector is
a visual underlay; it does not round or replace the node, pointer, trail or
guide geometry, and it does not change focus or release selection.

Circular sector underlays and the inventory list's Back semicircle fade
smoothly outward from their center coverage to transparency at their outer
edge. The existing focus, transition and opacity layers still determine that
center coverage. This radial fade affects only those underlay backgrounds.

Each radial menu draws a closed guide circle at its own origin at the frozen
center deadzone's radius — the deadzone's actual boundary, not a circle at half
that radius. Only the active radial menu marks the frozen entry stroke: a
separate outer circle exists when the entry-stroke radius differs from the
deadzone radius, marking the minimum distance from the origin for a
[turn into a submenu](#headless-spatial-menu-model); when the radii are equal,
the deadzone circle also marks the entry stroke. When that menu becomes an
ancestor, the outer circle disappears immediately while its deadzone circle and
menu links remain; it returns when the menu is again the active radial menu.
The active menu draws one straight divider on every actual shared boundary
between adjacent sectors, from the deadzone circle out to the outer radius of
that menu's sector underlay. The dividers follow the real sector boundaries,
including the root's unequal spans and the boundaries of any Back, disabled or
reserved entry. The center guides are interaction chrome.

An opt-in local high-contrast preference changes only the visible center guides,
giving the visible shared-boundary dividers, the deadzone circle and the active
menu's entry-stroke circle a light core inside a dark outer edge. It follows the
same retained-guide set as ordinary rendering; the existing selector layers,
focus, release and gesture rules otherwise apply unchanged, and the preference
key is owned by
[client configuration](../../config/client.md#spatial-selector-interaction).

Radial option distances are visual placement and do not change the gesture
gates. The root menu keeps the held root distance, whose configuration minimum
follows the same entry stroke
([client configuration](../../config/client.md#spatial-selector-interaction)).
Every non-root radial menu first derives its option distance from the current
GUI-scaled viewport and the held submenu multiplier, then raises that distance to
at least the held entry stroke; the multiplier value itself is not rewritten.
This applies to every ordinary radial submenu and to an inventory item's or
fluid row's radial menu.
The inventory list's own Back affordance is not a radial menu and does not use
that distance. The [inventory list](#inventory-list) owns the item menu's
clearance, which follows the child menu's actual placed radial layout.

The root presents the fixed eight-sector layout:

| Bearing | Span | Root entry |
| ---: | ---: | --- |
| 0 | 55 | Danger — enabled only when the resolved Target Type allows `danger`; otherwise disabled |
| 45 | 35 | Details |
| 90 | 55 | Reserved placeholder, disabled |
| 135 | 35 | Reserved placeholder, disabled |
| 180 | 55 | Unping |
| 225 | 35 | Precise |
| 270 | 55 | Intent |
| 315 | 35 | Target-selection settings |

Bearings are degrees, zero is up and positive is clockwise; sectors are
half-open, so an exact sector start belongs to the following sector. The danger
sector is enabled only when the resolved Target Type's ordered Ping Types
include `danger`: a release on it creates the frozen ordinary captured target
with `danger`. The center deadzone has no focus. A choice that can submit a Ping
uses the actual submitted Ping Type's outline color for a complete solid border,
including a branch with a default submission and a selectable inventory row.
Property and item annotations use their own annotation type rather than the
whole-marker type; the [fixed catalog](../identity/catalogs.md) owns those
colors. Pure navigation and Back keep neutral borders, and disabled or reserved
choices keep dashed borders.
Unping and the three target-selection toggles use distinct, fixed local-action
border colors: coral orange for Unping, cyan for fluids, violet for the entity
blacklist, and mint green for transparent blocks. These are local action roles,
not additional Ping Types, and their colors remain the same when focused or
when a toggle changes state.

Only an enabled radial branch entry carries a branch cue, whether or not its
release also commits; a leaf, Back, and a disabled or reserved entry keep their
ordinary frame, while inventory-list rows and the list's Forward affordance
never carry the cue. The cue adds a rear frame and a two-ended progress line
along the title frame's lower inside edge. The rear frame is
displaced, from the title frame's painted position, away from the origin of
the radial menu that owns that title, so a following title's offsets follow
its painted pose; a title exactly right or left of that origin resolves its
vertical offset upward, one exactly above or below resolves its horizontal
offset to the right, and a parent breadcrumb at that origin offsets up and to
the right. Every exposed segment of its four edges stays visible and
never paints beneath the title frame, so a semi-transparent title frame is not
tinted by it. The rear frame's face follows the title frame's background
coverage, while its exposed edges and the line follow that frame's foreground
alpha.

At rest each end of the progress line covers 20% of the title frame's full
width. A dwell admitted by [the existing gates](#headless-spatial-menu-model)
grows the two ends equally toward the midpoint, quickly at first and more
slowly near completion, and only that length expresses progress; a turn entry
admitted by gesture awareness or the navigation it causes never waits for
it. Withdrawing or reselecting the focus returns the painted length quickly to
rest from where it stands, and a reselected entry needs a fresh dwell rather
than resuming the earlier one.
While a deeper layer is active, an ancestor title keeps the full line, so an
opened branch stays full on its existing breadcrumb frame. The cue never
acknowledges a choice on its own.

Back keeps the two short ends visible even when unfocused. The line grows
only during an admitted [Back dwell](#back-hover-return-state) and retracts
when that dwell is withdrawn. Back has no branch rear frame.

Titles remain single-line at their configured text size and are painted
complete; each title frame takes its natural width from its own complete label.
The active menu's unfocused title frames may move vertically within a bounded
neighborhood to reduce overlap, with their centers staying in their original
sectors. This moves the complete frame and its text together; hit test, dwell,
turn and release results stay frozen. The area considered for an unfocused
frame's bounded avoidance is the union of the title frame, the exposed parts of
its rear frame, and (in [precise](#precise)) any external name preview painted
below it. Placement retains a stable solution
through small input changes and follows the existing finite transitions and
reduced-motion preference. A changed text measurement or viewport is a visual
relayout, never gesture input. Ancestor breadcrumbs, inventory rows and the
inventory item menu's Back frame retain their own positioning rules.

A frame that follows the pointer keeps its established pointer-following
geometry and is painted above other titles, inventory content, ancestors and
detached exit frames as one group of background, border, text and attached
feedback. Former focus in an exit tail has no active-focus priority. Menu
links lie below text, and the follower connector leaves painted title frames
uncovered. The final pointer feedback still follows successful node painting.
Titles may retain overlap where space is limited or content exceptionally
dense: bounded, stable placement and readable focus take precedence over
wrapping, shrinking or unbounded spreading.

Position, opacity and scale are smoothly interpolated for an unchanged entry,
for appearance and disappearance, and across a radial/list mode switch. A
removed entry keeps only detached paint data for one exit interval and is never
interactive. Reduced motion collapses the interpolation without changing
selection. A sector underlay's and a text-bearing frame's background coverage
is an independent interpolated channel: it follows the same appearance, exit,
rewind, retention, detached-exit and reduced-motion rules as the rest of the
transition, so either the foreground or the background alone can keep an entry
painted.

The distance from the logical pointer to the active radial menu's origin
determines the focused entry's emphasis. At or inside the session deadzone there
is no emphasis. Beyond the deadzone and short of the stroke distance, a focused
enabled action or branch entry, including a leaf whose release commits directly,
enhances only its own sector underlay and dims the menu's sibling sector
underlays. The hint uses the resting title layout. At or beyond the stroke
distance, that focused entry takes the full selected appearance: its sector
underlay and text-bearing frame background are both enhanced, its siblings'
two background layers are dimmed, and the node
takes the emphasis scale and following described below. Crossing either
distance reuses the existing background, scale, follower and trail transitions
and the reduced-motion collapse. Release in either range uses the same
directional focus; a qualified dwell, or a turn admitted by gesture awareness,
enters a focused branch.

A focused radial Back receives the sector-underlay emphasis and sibling
sector-underlay dimming in both ranges. Its frame background stays at base
coverage and the other frames rest. Below the stroke distance its frame stays at
the resting appearance; at or beyond it, the frame takes its established
selected frame appearance. A focused Back never follows the pointer or owns
the trail. Disabled or reserved focus and ancestor menus do not join the
emphasis and keep their established base coverage and treatments;
inventory-list surfaces and their Back affordance
instead follow the coverage rules in [Inventory list](#inventory-list).

On a frozen radial Back, pixel ice covers the frame background beneath the
label, border and progress line. As it melts, cracks spread and icicles
shorten. A thaw releases one burst of shards from the last visible frozen
frame, independent of the new focus or pointer position. Reduced motion keeps
the melting ice but suppresses the flying shards.

Opacity is split by layer: the wheel opacity preference scales only the radial
underlays' background coverage, while the target opacity preference scales the
text-bearing frames' background and the composed alpha of their foreground
(node alpha, text, borders, icons, the acknowledgement and the focused/sibling
scale emphasis); an entry stays painted while either its foreground or its
background is visible. The crosshair, guides and follower connector are not
multiplied by the wheel, target or trail percentage and follow only the
transition fade, while the trail uses its independent trail-opacity preference.
The trail is painted above the underlay and below every text-bearing frame,
label, and name preview. The font-size preferences remain the text inputs;
[client configuration](../../config/client.md#press-wheel-and-cancellation-interaction)
owns those keys and meanings. The trail and root distance are presentation-only.
Above full coverage, a wheel, target or trail percentage raises its layer's
composed alpha up to the fully opaque ceiling; the final alpha saturates there,
and the excess changes no RGB colors and does not additionally brighten texture
icons.

While the pointer is at or beyond the active menu's stroke distance and the
focused entry is an enabled action or branch that is neither Back nor reserved,
the crosshair is hidden and that entry's node follows the pointer: the node
stays on the ray from the menu origin through the hidden pointer, so the circle
center, the pointer and the node stay collinear, and a connector line joins the
center deadzone circle's boundary to the near edge of the node's actual scaled
title frame only when the frame leaves an uncovered segment between it and that
circle.
The node's radial distance eases with the existing transition and reduced motion,
and a return to rest uses that same transition. Only the active menu's own
node, successfully painted with at least part of its actual scaled title frame
visible in the viewport, can hide the crosshair or acknowledge its focused
choice; a Precise leaf's candidate is acknowledged only from that painted frame.
Hiding the crosshair leaves the trail and its preference unaffected, and the
screen confinement guarantees only the pointer center on screen; a following
frame or label is not guaranteed to stay wholly inside the screen.

While that same eligible focus is active at or beyond the stroke distance, the
selector emphasizes the focused entry and de-emphasizes that menu's sibling
entries by visual scale; the emphasis changes only the painted scale. Back,
disabled or reserved focus, and an eligible focus below the stroke distance keep
the established resting scales, and inventory-list rows are never affected by
this mode. The emphasis and its return to rest follow the existing scale
interpolation and reduced motion.

The trail is one bounded projected history shared by the pointer and the active
followed option, so duplicate overlapping histories cannot amplify alpha. When
an eligible option holds focus and the pointer is at or beyond the stroke
distance, ownership transfers smoothly from the logical pointer, including when
the pointer crosses that distance while focus stays on the same option.
Switching focus between eligible options in that range transfers the trail to
the newly focused option. Leaving eligible focus or dropping back below the
stroke distance returns it to the logical pointer. These transfers use the
existing finite selector transition and honor reduced motion. While an option owns the trail, its samples use the center of the node
as actually painted after its animation. If a new owner has not yet been
painted, the trail may show the last committed history until a painted position
is available. Deadzone or Back focus, submenu changes, or other focus changes
end the current option's ownership as appropriate; inventory rows are never
trail owners. While the inventory list surface itself is active, no trail is
painted at all, including a prior tail, and list movement records no trail
samples. An item's radial menu returns to the ordinary crosshair, follower
and trail rules. Mode handoffs start a fresh trail epoch disconnected from the
previous one. Pointer rebases, user-return translations and corrections caused
only by projection or viewport changes add no joining stroke. On ordinary
release the trail fades with its departing owner rather than snapping to the
root; a hard abort or a new hold discards the prior history.

## Submenu centering and view translation

While a menu is active, the whole selector overlay is translated so that the
active menu's origin lands on the GUI center. Every radial submenu uses this
mapping, including an inventory item's radial menu, whose logical origin is its
selected row's anchor. The translation is one rigid value for the entire
pattern: ancestor menus, the pointer, the trail, the interaction guides, and
the inventory list all move by that same value, so the pattern never shears.

A programmatic pop preserves parent-child menu placement and the inventory
list's row anchoring, and the translation only projects that controller space
onto the screen; item-to-list pointer synchronization follows
[Inventory list](#inventory-list). A user's one-level return
instead aligns the returned parent with the logical pointer: once the
trigger's physical input is admitted and the pointer confined, one level is
removed and every retained menu origin and parent/row anchor is rigidly
translated by exactly the vector from the returned parent's origin to the
pointer, so the returned parent's origin lands on the pointer while the
pointer itself stays where the trigger left it; an item-to-list return may then
synchronize its screen Y under [Inventory list](#inventory-list). Every
retained parent-child placement vector, every entry choice that opened a
level, and the list's selected key, window, ordering, discovery state and side
orientation are preserved by that translation; only the placement moves, and a
zero-distance alignment is still a user return. The root begins each hold at
its zero origin, so opening the selector leaves the established center
unchanged; after a user return within the same hold the retained root origin
moves with the pattern, and the existing view translation then centers
whichever origin is active, so the established GUI-center contract is
unchanged and no screen-pixel anchor or native warp is added. A user return
clears any stale turn candidate or pending automatic placement, resets the
returned parent's travel, arms its fresh-stroke requirement, and seeds a fresh
trail epoch. When the return lands back on a menu surface, it clears the list's
Back-side focus; it leaves the shared held-Back block as it was. When the
returned parent is a radial menu, an immediate release at the returned origin
is a deadzone release and abandons with no action. A programmatic return such
as data revocation or root pruning keeps the old placement and is not user
travel. A normal exit keeps the last
displayed translation instead of snapping back to the center, so the exit tail
does not jump; a screen, world, or connection discontinuity discards the
retained translation instead.

The pointer is confined under the same translation the frame paints: before
any gesture is evaluated, the logical pointer is clamped to the inclusive GUI
pixel centers of the viewport, so the drawn pointer stays on screen. Confined
radial movement counts as gesture travel and adds trail points. The
[inventory list](#inventory-list) instead moves the same confined pointer under
its list-specific input rules, records no trail travel, and admits bounded
horizontal screen-edge extrapolation for side intent. A correction produced
only by a changed projection or a resize is not gesture input: it adds no trail
or gesture travel, side-navigates no level, advances no dwell, re-arms no held
Back, and triggers no interaction gate. It can update the confined radial
pointer's focus, which a later release resolves; list corrections preserve a
legal selected key instead of selecting from the corrected position. The
native virtual positions stay unbounded, incremental and continuously tracked
— movement spent beyond the boundary is discarded rather than banked, so a
reversal moves the pointer at once. The rest of the pattern keeps the rigid
translation while the clamp holds the pointer at the screen boundary.

A non-input relayout of the active caller-pushed radial menu or of an item
menu, such as from a GUI resize or an updated item-menu clearance, updates
that menu's placement, re-evaluates focus and restarts any pending hover dwell
at the new geometry, while preserving the held Back block; it pays no stroke,
trail or timer progress, and only the unchanged viewport confinement may
subsequently correct the pointer.

The translation is smoothly interpolated like the other selector transitions,
and reduced motion snaps it immediately. It does not change gesture thresholds
or selection rules.

When a child opens, the title of the radial entry that opened it moves to the
origin of the parent menu that contains that entry and becomes that menu's
breadcrumb. This also applies to the Details entry that opens the inventory
list. Ancestor dividers disappear when the guide geometry changes; the Back
frame, other hidden titles and all ancestor sector backgrounds use the usual
exit transition, or disappear immediately with reduced motion.
Returning restores the newly active layer's choices and dividers. Hidden entries
retain their logical sector geometry but cannot commit an action; ancestor and
detached frames cannot acknowledge a choice or own the active follower.

## Radial release result

Before the frozen-geometry adjudication below, a release first passes the
[inventory selection stay-open](#inventory-selection-stay-open) handling; only
a release that handling leaves to the ordinary result follows this section. A
release inside the center deadzone abandons the session with no action. A
release on a sector resolves that sector: a focused leaf commits exactly one
action and ends the session; a precise leaf commits the
last actually painted selectable candidate version and never initiates a new
candidate capture; a reserved, disabled,
navigation or actionless-branch entry reports its reason and never commits. A
release outside every sector without crossing the deadzone is a silent no-action
that sends neither a create nor a cancellation request.
The down (180) cancel entry confirms the
[Cancel Marker selection](#cancel-marker-selection) locked at the press edge.

## Headless spatial menu model

The model is headless: it owns no clock, renderer, configuration or Minecraft
input, and the caller supplies monotonic timestamps, deltas and the frozen
settings snapshot. The frozen center deadzone is inclusive, including when it
coincides with the frozen stroke; at that shared boundary the deadzone still
governs, so no stroke-gated emphasis or branch entry begins there. The virtual
pointer is the only logical pointer state.
Movement admitted as logical pointer displacement passes once through the held
snapshot's virtual pointer sensitivity before it is added to the virtual
pointer, subject to confinement and the
[inventory list's input rules](#inventory-list), rather than creating a second
list pointer. The multiplier applies to the selector's single logical pointer,
whether it drives radial navigation or the inventory list; that section owns
its raw displacement gates and the input that never becomes pointer movement.
The renderer draws the bounded shared trail history according to the active
pointer or followed-option ownership in
[native selector presentation](#native-selector-presentation).
A focused ordinary branch is entered by a stationary dwell after the dwell
threshold, once two independent movement gates are met: the pointer's radius
from the menu origin reaches the entry stroke, and the menu has accumulated the
minimum effective travel. While
[gesture awareness](../../config/client.md#spatial-selector-interaction)
is enabled, a qualified direction turn also enters it at the turn corner
without waiting for the dwell: once the option has remained focused for the
minimum interval, with the pointer position before that movement and the turn
corner at least the stroke distance from the menu origin, a turn whose outbound
direction differs from the inbound radial direction by at least the turn
threshold, over an outbound segment of at least the minimum turn segment, opens
the child menu at that corner; the outbound endpoint may fall inside the stroke
distance. Gesture awareness gates only the gesture shortcuts: the stationary
dwell, sustained Back hover, the inventory list's Forward navigation, wheel
selection and release do not depend on it. The frozen mode qualifies turns
in [replayed pre-open movement](#pre-open-trajectory-and-resource-fallback)
exactly as in live movement. Disabled and reserved entries never enter. A rebase
or focus change clears any pending turn corner.

A focused Back always returns through the
[Back-hover](#back-hover-return-state) state. While gesture awareness is enabled
and its Back exception is off, a reverse stroke within the Back retrace corridor
also pops one radial level: an ordinary radial menu retraces toward its parent
anchor, while a row-anchored inventory item or fluid menu retraces toward its
selected row. A qualified direction turn is a separate Back admission under the
same gesture-awareness and Back-exception gate. Only a Back retrace or Back turn
consults that exception; an ordinary forward branch turn depends on gesture
awareness alone. An ordinary side stroke outside the retrace corridor does not
return; the [inventory list](#inventory-list) owns its own outward corridor. A
user pop arms a fresh-stroke requirement: a new full stroke
plus dwell, or a qualified turn after that stroke while the applicable gesture
shortcut is enabled. Cancel ends the session without an action and is idempotent. An
externally composed submenu is pushed at a caller-computed origin, which rebases
the virtual pointer and starts a fresh trail.

Root entries carry caller-fixed sector geometry, so a root menu never derives
its own geometry. Every non-root menu instead computes equal sectors from its
actual entry count, including its Back entry. An explicit Back entry stays
centered on the bearing from the child origin back to its parent origin, and an
automatically appended Back takes that same parent-centered position and
carries the localized Back label rather than an unlabeled frame; siblings keep
their declared order and tile with equal spans, subject only to the top-level
[Details inventory placement](#details).

### Intent

The intent branch offers only the resolved Target Type's ordered Ping Types.
Each leaf creates the frozen ordinary captured target with that Ping Type.

### Precise

The precise branch offers the five fixed Target Types in
[catalog priority order](../identity/catalogs.md#target-type-resolution-and-fixed-order).
Its candidates are captured live from the current camera ray while the branch
is active, under
[Precise live candidate capture](capture.md#precise-live-candidate-capture):
entering the branch starts capture, leaving it pauses, and the hold's frozen
settings still change only on the next hold. Leaf enablement and certification
follow [Precise live candidate capture](capture.md#precise-live-candidate-capture).
A focused fixed-type leaf keeps its focus when the live target changes. Each
available leaf creates its assigned canonical candidate using that candidate's
own Target Type default Ping Type; release
follows [Radial release result](#radial-release-result). Each enabled leaf also
shows its captured candidate's actual display name as a preview below its own
fixed type title frame and outside that frame; a leaf with no captured
candidate shows the title alone. The name is resolved from the same immutable
snapshot that carries the candidate
entries for that paint, so a shown name always belongs to the candidate version
the same frame exposes, and a newer live publication cannot retarget an already
painted node. The name follows the candidate's certified lifetime under
[Precise live candidate capture](capture.md#precise-live-candidate-capture): a
pending refresh keeps the last certified name, while a final missing or
incomplete scan clears it together with the entry. An unavailable name uses the
established unknown-name fallback, and a Location candidate uses the
established Here name, under the
[names and chat](../rendering/names_chat.md) composition rules; the branch adds
no separate name or appearance preference. The preview never changes the title
frame, and the preview is painted below it without frame background or border.
The preview carries a bounded visible code-point budget, counted after vanilla
legacy formatting; formatting sequences do not consume it. A name within the
budget is shown whole — wrapped within the width shared by the Precise slots at
a readable text size — while an over-budget name reserves the final visible
code point for one ellipsis. Wrapping and capping preserve whole code points and
each code point's explicit or legacy-resolved style; a glyph that still exceeds
the shared width at that readable size is not truncated a second time. The
preview moves, scales and fades with its node and follows the target opacity
layer, and an exit tail keeps the name it was painted with. The separate Back
entry is navigation and is never a candidate.

### Details

The Details branch presents the captured target's authorized observations
client-first: the client shows its own authorized local observation and falls
back to the server's bounded preview only for an allowed field with no local
observation. Detailed property selection, per-target-type policy and the
session value store are owned by
[presentation snapshot](../presentation/presentation_snapshot.md); the
inventory list's data, status, count and ordering rules are owned by
[inventory preview and tracking](../presentation/inventory.md).

Within the equal-sector, parent-centered Back geometry, the top-level Details
menu places its inventory choice as close to due right as the non-Back slots
permit. When a non-Back slot contains the 90-degree bearing, that is the
inventory slot. It does not force that slot's center to 90 degrees or rotate
Back away from the real parent direction. At an equal-distance shared boundary,
the existing start-inclusive/end-exclusive hit rule determines the inventory slot so a
due-right stroke focuses inventory rather than its neighbor. Other properties
and navigation groups keep their relative order; without an inventory choice
there is no reordering, a disabled inventory choice retains its slot, and
nested groups are unaffected.
The root's upper-right Details entry followed by a rightward gesture can
therefore reach inventory when the ordinary branch-entry gates admit it; this
placement bypasses none of those gates.

Whether the Details hierarchy offers its additional property and item Ping
Type menus is frozen per hold from the client's content-intent preference
([client configuration](../../config/client.md#spatial-selector-interaction)).
While it is enabled, every otherwise selectable property carries its allowed
Ping Type submenu, and the inventory list's item rows can open their item
menu. While it is disabled, each otherwise selectable property becomes a
terminal leaf whose release commits that property with the Attention
annotation, using its original reference and observed value; pure navigation
groups stay actionless branches; the list offers no item menu and no Forward
affordance; and a direct release of a selected row commits the item with the
Attention annotation, under the item annotation's eligible set owned by
[inventory preview and tracking](../presentation/inventory.md#preview). In
both modes the whole-marker Ping Type remains the frozen Target Type's
default, the Attention annotation is a property or item annotation rather
than the marker's whole-marker type, and the root Intent and Precise branches
are unchanged. The Attention annotation must be present in the entry's
authorized allowed Ping Type set; an empty or disallowed set leaves the entry
disabled and commits nothing instead of substituting another annotation or
inventing permission. The preference freezes with the hold's snapshot, while
the ordinary live preview, reference and release authorization fences remain
live and are never frozen or bypassed.

The Details menu presents property entries in a navigation hierarchy. The
`minecraft:block.state` record summary is an actionless navigation group:
its nested choices are that record's state property entries, such as
`snowy:false`, while the summary itself carries no default release action
and no Ping Type submenu of its own. Every nested state property choice
keeps its own default release action and, while content intent is enabled,
its allowed Ping Type submenu.
Every `create:`-namespace presentation field, and any nested reference to
one, belongs to a localized Create properties navigation group; generic
Minecraft properties and the separate inventory item list keep their own
positions outside it. Within Create properties, the localized Stress group
contains only `create:kinetic.stress`, `create:kinetic.capacity`, and
`create:kinetic.available_capacity`, together with any nested reference to
those fields; `create:kinetic.overstressed` and `create:kinetic.has_network`
stay directly under Create properties, and the kinetic speed entry remains
directly selectable there. These groups are pure navigation: they carry no
property intent, a release while one is focused commits nothing, and Back
returns one level.

### Inventory list

The [rendering diagnostics](../logging.md#profiles-and-disclosure) distinguish
list availability and empty results from a failure to present a particular
row. Row diagnostics use the affected resource lane and available row or
resource identity. Opening, scrolling and quantity updates do not produce an
itemized inventory log.

If drawing clipped text fails, the wheel attempts to restore the previous clip
only at a known unmanaged HUD entry. In a managed or unknown context, closing the clip
could submit incomplete text. The wheel propagates the drawing failure without
triggering that submission.

The Details branch's inventory preview opens a rectangular list surface. Its
single panel groups item and fluid rows under distinct localized resource
headings from one shared preview request. Group headings are navigation-free
labels, not selectable resource entries. Each row retains its resource lane in
selection, submenu and dispatch identity; equal opaque keys in different groups
cannot select each other. Each group's authorization and status come from its
own inventory lane, so an unavailable or updating group does not complete or
erase the other. Resource lifecycle, ordering and quantities remain owned by
[inventory](../presentation/inventory.md#resource-lanes-and-scope). The effect
of terminal failure on the Details inventory entry and on an active inventory
path, together with terminal classification and retry behavior, is owned by
[inventory preview and tracking](../presentation/inventory.md#preview-attempts-retry-and-no-progress-watchdog).
The existing item-menu gestures below apply to a fluid row's resource menu as
well; the lane's annotation policy still decides its allowed choices.

The content panel, including the header and footer, grows with the presented
content up to viewport-relative width and height maxima from the held
[preferences](../../config/client.md#spatial-selector-interaction), measured
against the current GUI-scaled viewport; these are maxima, not forced dimensions.
Inventory text keeps its configured size rather than shrinking to fit the panel.
The minimum readable panel takes precedence on a small GUI and may exceed those
proportions. The exterior Back affordance is not part of the content-panel size.

A resize within the same hold recomputes the panel against the new viewport
using those same frozen fractions. Input geometry and painting share the
resulting logical panel metrics, so the configured caps also govern row
capacity, panel-edge side intent and item-menu placement; they do not change
the held deadzone or stroke distances.

Navigation is parent-relative: the selected row remains the parent and return
anchor for its item menu, and pointer rebase starts a fresh trail. The child
menu centre is offset forward from the inventory panel edge and downward from
the selected row by the same measured clearance, placing it diagonally below
and ahead of its row while Back remains directed toward that row.
The horizontal clearance keeps the child menu's outer sector and actual
localized Back title frame disjoint from the panel: the edge-to-centre minimum
is at least the child menu's outer sector radius and also covers the measured
extent of that Back frame toward the panel, so neither the sector underlay nor
the full Back frame, not merely its label text, can intersect the panel. The
measurement follows the current GUI dimensions; a GUI resize updates the
placement through the non-input relayout described in
[submenu centering and view translation](#submenu-centering-and-view-translation),
so the disjointness holds across the resize's first and intermediate frames,
not only at settled geometry.

The list's Back/Forward sides are frozen when it opens from the parent menu
bearing: Back is placed on the side that faces the parent, and a vertical parent
keeps Back on the left. The localized rectangular Back title frame sits outside
that side of the panel at its vertical midpoint, mirrored when the Back side
changes. An outward-facing semicircular underlay sits behind it and is enhanced
while Back is focused; the rectangular frame and its [Back
dwell](#back-hover-return-state) progress remain distinct from the underlay. A
Forward stroke enters the selected row's
item menu while content intent is enabled, and has no effect while it is
disabled ([Details](#details)). Back always uses the shared Back-hover timer to
return one level. While gesture awareness is enabled and its Back exception is
off, an admitted Back retrace through the narrow corridor at the midpoint of the
list's Back-side panel edge, or a qualified Back turn under [the same Back
gesture gate](#headless-spatial-menu-model), returns one level early; other
Back-side strokes carry no return.
Once the [inventory selection stay-open](#inventory-selection-stay-open)
handling leaves it to the ordinary result, a release with a selected row commits
through the inventory owner's single-resource create path under the frozen
content-intent mode; a release while the Back side is focused leaves without
committing. Quantity, ordering, folding and
resource-selection semantics are owned by
[inventory preview and tracking](../presentation/inventory.md#preview).

While the list is the active surface, the inventory panel and its existing
header overlay are emphasized, including while the list is empty; the
established selected-row overlay is emphasized only while a direct release of
that row could commit an inventory intent and the Back side is not focused.
The existing panel, header and selected-row fill stacking and their
non-background alpha are retained, and no previously unfilled unselected row
gains a fill. While an item's radial submenu is open, the list beneath it is
not the active surface and is presented unfocused.

On the active list, only the currently selected row that a direct release can
commit carries its annotation-colored solid border. Data-quality text may remain
grey without losing that border. Unselected rows and rows that leave the visible
window do not retain that annotation border. Back-side focus, an active item
submenu, or loss of direct annotation authorization removes the direct-send
decoration; a retained row behind its item menu does not claim to be the current
release target. Border painting changes neither row fills nor selection gates.

While an item or fluid row's radial submenu is active, the list keeps its panel,
header and footer and paints only the entered row, identified by its frozen key
rather than the current selected index. Its exterior Back frame and semicircle
leave with the other rows. Returning restores the list Back and the other
visible rows through the existing appearance transitions. This filtering does
not change the row model or its order, the selection, the visible window or
the panel layout. While content intent is disabled there is no row submenu and
every ordinary row paints.

A user Back from the list returns to the parent Details menu through the
general user-return alignment
([submenu centering and view translation](#submenu-centering-and-view-translation)):
the logical pointer stays fixed while the remaining radial pattern is rigidly
translated so the returned Details origin lands on the pointer. Leaving the
inventory navigation path closes the list and clears its rows and selection.
The old programmatic placement, the logical pointer on the circumference of
the returned menu's center deadzone in the frozen direction of the
inventory-display entry center, is retained only for a programmatic return
such as data revocation or root pruning. That placement belongs to the idle
deadzone, so it neither refocuses the entry nor commits anything; it is not
physical gesture travel, does not re-arm held Back or count toward the
fresh-stroke requirement, and adds no joining stroke to the trail
([Back-hover return state](#back-hover-return-state),
[headless spatial menu model](#headless-spatial-menu-model)). The viewport
confinement still applies while the parent menu's translation settles: a
desired point that is temporarily outside the viewport resolves as the
projection makes it reachable, and fresh effective physical input supersedes
the automatic alignment.

The active list draws a moving virtual crosshair from the controller's sole
logical pointer. It never exposes a native cursor or hands camera look back to
vanilla; [mouse ownership](#mouse-ownership) remains in force. An item's radial
submenu and a return to Details use the
[ordinary radial crosshair rules](#native-selector-presentation), so a
qualifying painted follower can hide the crosshair there. List input is not
radial gesture travel; trail ownership remains as described in that section.

Vertical mouse selection uses absolute screen Y across the entire ordered
list, not the visible row window or the panel's row height. For a GUI viewport
of height `H`, the inclusive pixel-center interval from `0` to `H - 1` maps
across all `N` discovered rows: the top selects the first row, the bottom the
last, and downward movement advances toward later rows. Mouse selection leaves
the pointer at its actual confined Y rather than snapping it to the selected
row's representative screen Y. An empty list has no selected row, and a
single-row list remains selectable without dividing by a nonexistent interval.

Ordinary-wheel input retains fractional row amounts and advances the selection
by whole rows exactly, clamped at the endpoints. A whole-row wheel step
synchronizes pointer Y to the resulting row's representative screen Y and locks
mouse-driven Y and row selection against accidental drift; X remains movable.
Wheel row counts and that synchronization are not pointer input, so they never
pass through the virtual pointer sensitivity and never pay unlock travel.

Unlocking requires the existing signed-net vertical GUI travel threshold, not
the sum of absolute travel, so opposing movement cancels the pending unlock
travel. After a wheel step, the threshold is paid with raw, unscaled signed GUI
displacement; travel already spent paying it is never replayed, and only the
signed excess beyond the threshold moves pointer Y, scaled by the held virtual
pointer sensitivity. Back-side focus suppresses wheel selection, while a
release remains noncommitting. Vertical input suppressed by side intent cannot
pay unlock travel.

Initial list entry selects the first available row and places pointer Y at the
screen top. New-row discovery, a resize, publication of a changed viewport or
projection, and an item-to-list return retain a legal selected key and keep it
visible, synchronizing pointer Y to that key's representative screen Y only
when necessary to keep the mapping consistent. This is system positioning,
not user selection: it cannot change discovery ordering, pay gesture or unlock
travel, navigate, advance dwell, release the held-Back block, add a joining
trail stroke, or pass through the virtual pointer sensitivity. In particular,
an item return may synchronize Y after the general user-return translation
without being mistaken for physical input. Entering or leaving an item submenu
resets the relevant side-gesture accumulation without reopening or re-sorting
the retained list.

Horizontal side intent uses the shared, unanimated logical content-panel side
bounds, including the header and footer but excluding the exterior Back title
frame. Motion within that lateral span has no side intent. Crossing a panel
edge starts side progress at zero at that edge and counts only the actual
pointer travel outside; returning inside clears it. The panel's painted
animation is never a moving gesture boundary. Each admitted sample retains the
existing inclusive vertical-intent cone: it filters only that sample's
horizontal component and does not discard earlier side progress. Vertical-only
or cone-filtered input cannot create side intent.

The held snapshot's deadzone and stroke distances also govern list sides,
measured in GUI pixels from the panel edge rather than from the list center.
They are independent distances from that same origin, not distances added
together. Travel that stays within the deadzone carries no side intent. With a
longer stroke, progress beyond the deadzone engages the side hint and freezes
pointer Y and mouse selection; on the Back side it also establishes Back focus
and prevents a release from committing the selected row. Reaching the Back
stroke admits [Back dwell](#back-hover-return-state) rather than immediately
returning. [Back gestures](#headless-spatial-menu-model) can still return
early. On the Forward side, reaching the stroke distance can enter the
selected item's menu only under [the Details intent gate](#details).
A disabled Forward path creates
no new release-cancellation behavior: it does not turn that side into Back.
When the deadzone and stroke coincide, arriving exactly on the shared boundary
remains inside the deadzone, has no side intent, and leaves the ordinary list
release unchanged; a further sample whose actual outward travel moves past that
boundary establishes side intent, after which the saturated stroke distance can
navigate.

Screen confinement does not make a list side unreachable. An actual panel-edge
crossing takes priority: after it, the unconsumed raw outward GUI input — the
part of the sample not spent producing actual pointer travel — can continue
bounded side progress while the pointer is clamped at the screen edge; the
virtual pointer sensitivity does not consume or rescale that raw remainder. If
the panel edge lies on or beyond that screen edge so a real crossing is
impossible, outward input at the corresponding screen edge may instead start
progress there. When the deadzone and stroke coincide, raw physical outward
input beyond that shared distance still establishes side intent or the
corresponding navigation even though the pointer cannot move farther; input
that ends exactly at that distance does not. Progress saturation and discarded
overshoot describe the bounded side progress; they do not erase the raw
outward input that crosses the shared distance. A reversal acts immediately.
This extrapolation is side travel only: it never moves the crosshair off screen
and does not replace the physical Back leave required to release the shared
held-Back block. Projection, resize, and system pointer synchronization
likewise cannot release that block or manufacture side navigation.

### Inventory selection stay-open

An opt-in preference keeps an actually open selector's inventory surfaces open
after release. Its key and local meaning belong to the
[client configuration](../../config/client.md#spatial-selector-interaction); it
freezes with the held interaction's snapshot and therefore applies to the next
interaction rather than mutating the running one.

While the preference is enabled and the inventory list or an item's radial
submenu is the active surface, the first release of the held interaction
(wherever it resolves, including inside the item menu's center deadzone or over
a Back affordance) neither commits nor ends the session. It retains the
interaction token, the inventory preview data and native input ownership, and
the interaction's already-frozen settings remain in force. A later physical tap
of the same Ping key whose release resolves a committable entry on that surface
commits once
under the ordinary release result; a hold that reaches the frozen long-press
threshold cancels and closes instead, and a release is checked for that boundary
even when no render frame was delivered. Vertical mouse-wheel selection stays
available, and an item submenu's Back return to the list preserves the session.

An inventory path exit cancels the whole stay-open selector and closes it,
without sending a marker cancellation: this covers a list Back that leaves the
inventory ancestry, a content revocation, and a permission revocation. The
selector never remains open on Details after such an exit, and no stale row may
submit. Focus loss, a screen transition, a world or level discontinuity, and a
connection discontinuity abort it under
[capture](capture.md#interaction-lifecycle-aborts). A committing release keeps
the established SELECT-before-CLOSE ordering. The behavior adds no hold timeout
or heartbeat because the inventory preview has none.

This session takes precedence over
[long-press compatibility](../input/long-press-compatibility.md) and
[double-click Danger](../input/double-click-danger.md); lifecycle aborts still
run first.

### Target-selection settings

The settings branch exposes the three target-selection toggles. The toggle
meanings and their next-capture application are owned by
[selection policy](selection_policy.md#selector-settings-branch).

Each toggle entry shows its localized name followed by a localized ON/OFF
state — green for ON, red for OFF — and only the state word changes color with
the setting. The name and separator keep their text styling; the entry retains
its fixed local-action border under [native selector presentation](#native-selector-presentation). The
displayed state samples the live setting on every draw rather than the hold's
frozen raycast policy, so a setting changed while the interaction is still
held is reflected on the next draw without reopening the wheel, while the
captured target and the hold's frozen policy remain unaffected.

## Mouse ownership

Before actual opening, observing movement for the optional gesture shortcut is
passive: camera look and the existing mouse ownership continue normally. Only
actual opening starts the selector's ownership below. The ordered movement
handoff under
[pre-open trajectory and resource fallback](#pre-open-trajectory-and-resource-fallback)
does not consume the same physical sample twice, and the native-mode transition
is primed without adding a jump to the continued gesture.

The selector releases the vanilla mouse grab only while it is actually open
and no client screen is open. It re-grabs the mouse only when that grab was
released by the selector and no screen is open; an initially free pointer is
restored without grabbing. Live ownership synchronization defers while a screen
is open, and disposal may relinquish pending selector ownership rather than
stealing the cursor from a screen or another owner. Native disabled-mode
ownership is separate from that entitlement: it neither establishes nor
preserves ownership of the vanilla grab.

While the selector owns input for its current window — ownership is active,
the window is focused, and the mouse is not grabbed — it owns that window's
native disabled cursor mode: the physical pointer is hidden and confined, and
the selector receives continuous unbounded virtual cursor positions. The
vanilla mouse-grab flag remains false, so camera look remains isolated. The
selector draws its own virtual pointer and derives its owned raw GUI deltas from
GUI-scale conversions of successive virtual positions, with vanilla camera
sensitivity never applied; the held virtual pointer sensitivity is a later
logical-pointer settlement, not part of this raw derivation. The native mode
transition, its virtual-coordinate reset, and grab, focus, window and scale
handoffs are primed so the selector's first samples contribute no artificial
travel; no per-frame recenter or reset occurs. Raw mouse-button press and
release edges continue to reach the selector; only vanilla's automatic
press-time re-grab is narrowly suppressed while the wheel is open, and an
ordinary close may re-grab under that entitlement. The native input adapter
exposes no screen facade, and the selector only reads virtual positions for its
own GUI deltas.

While the selector owns input for its current window, every scroll callback is
consumed before vanilla can act on it, including in radial mode, for a
horizontal-only delta, and for a zero vertical delta. Only the inventory list
consumes the vertical scroll amount to move its rows, with pointer-Y
synchronization under [Inventory list](#inventory-list); a radial menu consumes
the callback without using a scroll value or moving its pointer. A scroll
outside that ownership passes through to vanilla unchanged.

Ending that ownership — closing the selector, a window change, focus loss, a
screen taking over, or an interaction abort — releases the selector's own cursor
mode without overriding a mode established by a newer owner. Native ownership
and its release neither move the drawn pointer nor change gesture behavior. The
screen-transition abort rule remains owned by
[capture](capture.md#interaction-lifecycle-aborts) and is unchanged.

## Cancel Marker selection

The client-side candidate collection and the server's active cancellable set
are deliberately different. The interaction locks its cancellation candidate at
the physical press edge that supplies its aiming ray;
[capture](capture.md#ordinary-and-asynchronous-capture) and
[long-press compatibility](../input/long-press-compatibility.md) own which edge
that is for each path. At that edge the client collects every **stored** marker
whose owner is the local player and whose target dimension is the current
dimension. This query does not filter for visual activity or for
`SYNCHRONIZED` versus `STALE` under the
[client-state contract](../markers/client-state.md); a stored candidate can
therefore be stale or past its local display deadline. This local collection is
only a selection aid and is not an assertion that the marker is still
server-active or removable. Confirmation uses the lock as it stands and never
re-collects candidates, re-applies the cone or re-resolves positions.

1. Take the cone origin and direction from that edge's ray. Candidates must be
   within the configured half-angle, including the boundary; a zero-distance
   candidate is eligible.
2. Resolve each candidate's position at that edge without starting a new target
   ray: a live entity uses its then-current trusted displayed top-center when
   that point is available, otherwise the same matching presentation position
   or authoritative-anchor fallback as other markers; an external block uses a
   then-current resolved provider position or its authoritative anchor. The
   live point availability boundary is owned by
   [client marker state](../markers/client-state.md#live-entity-display-position).
3. Choose the nearest candidate by world-space distance. An exact distance tie
   chooses the larger Marker ID. Lock that Marker ID, or lock the empty result,
   for the rest of the interaction, so camera or marker movement and store
   changes cannot pick another member. An empty lock makes confirmation a
   silent no-op.
4. At confirmation, if the locked marker is the local player's own locally
   stored and still locally visible record whose authoritative removal reason
   is `EXPIRED`, end only that local display: remove the local record and send
   no removal request. This local dismissal changes no server state and cannot
   affect another player's display.
5. Otherwise the locked Marker ID goes through the existing removal path, which
   dispatches at most one removal request for it. The server alone checks
   active status and ownership; it may reject the request, so dispatch does not
   guarantee removal. Another player's marker can never be cancelled.

The locked stored candidate does not authorize a new target-selection ray or
make it server-cancellable. A locked candidate that is stale, missing, or
unauthorized at confirmation can be rejected by the server; one whose
authoritative removal the client has already recorded by confirmation produces
no request. A server-side removal the client has not yet observed can still
follow the existing request path and be rejected. Neither outcome makes the
client retry the action with a farther candidate. Such removals are silent
no-ops/rejections under [target validation](../authority/target_validation.md).
Removing a valid winner triggers
[server winner recomputation](../authority/ping_winner.md).

## Back-hover return state

The return state machine is a standalone, headless client model. One held
interaction shares its timer and held-Back block across radial and
inventory-list Back affordances, including an inventory item's or fluid row's
Back. A session freezes the resolved dwell at its start, so a later preference
change cannot alter a running interaction; the follow choice resolves to the
same held snapshot's Entry Dwell. Neither gesture setting disables dwell.

Ordinary dwell starts when Back is focused outside the inclusive deadzone and
the pointer reaches the held entry stroke. Radial menus measure distance from
their origin; the inventory list uses its side progress from
the panel edge, including permitted screen-edge travel. Only focus is needed
to suppress release on Back. Movement within Back at or beyond the stroke
does not restart the timer. Moving inside the stroke or changing the focused
choice or menu clears it; meeting both conditions again starts a full dwell
at that sample's timestamp. The renderer samples the read-only dwell window
for [the Back line](#native-selector-presentation) without advancing navigation.

At the dwell threshold the model reports one return trigger and then
blocks the same held focus, so a single sustained focus never cascades through
several levels — even when the menu changes to the parent and the focus stays in
the Back direction. The same block covers a gesture return: a gesture and a due
dwell on one sample can issue only one return, and a return produced by an
admitted Back retrace or qualified Back turn cannot cascade through the parent
Back. The block is released only when effective physical movement takes focus
out of Back; projection-only or stationary focus loss and outward movement
saturated at zero effective travel leave it blocked. A deliberate physical
leave and re-entry arms exactly one new return. A rewound clock keeps its
original baseline and reports the minimum instead of restarting. Ending the
interaction clears the timer and the
block, and a new session always starts unblocked.

Only a qualified forward turn into a radial submenu enables accidental-return
protection, even when Back shortcuts are disabled. The inventory list and its
externally opened item and fluid menus do not qualify. Check the first Back
focus of that visit, including the turn endpoint, even if the pointer passed
other choices first. Back freezes if both conditions hold:

- The first focus occurs within 500 ms of entry, including the deadline.
- From the child origin, the pointer deviates from the parent direction by
  **more than** half of `min(30°, Back sector width)`. A straight first
  approach uses up the opportunity just as an off-axis approach does.

This check precedes Back shortcuts on the same sample and can trigger before
the stroke. While frozen, Back retains its normal focus and release behavior
but accepts neither dwell nor shortcuts. Moving to the centerline or inside
the stroke while still in Back does not thaw it. An effective physical move
out of Back (including into the deadzone) or a freeze lasting **more than
5000 ms** thaws it. If still eligible on timeout, dwell starts from zero on
the thaw sample. Frozen movement earns no shortcut credit. Unprotected
shortcuts keep their own gates and need not wait for the dwell stroke.

Only effective physical input counts as entering or leaving Back for this
protection. Projection, resize, relayout and content updates cannot simulate
either event. A thaw does not reset the separate held-Back block. Ending the
visit or replacing its surface discards active ice without a shatter.

The preference keys, including the follow sentinel, and their local authority
are owned by
[client configuration](../../config/client.md#spatial-selector-interaction).
