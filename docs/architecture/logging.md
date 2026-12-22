# Diagnostics and logging

When an operation fails or loses a capability, the subsystem that handles the
failure explains what happened and what it did next. This applies to capture,
presentation, inventory, networking, rendering and optional integrations.
Logging records the decision. It does not decide whether the operation can
[recover safely](security.md), fall back, retry or reset.

For example, if a client sends a malformed inventory request, the server's
decoder can report why it discarded the packet. Suppressing that report does
not make the request valid. Whether the player sees a message is a separate
decision under [security](security.md#diagnostic-detail-and-user-feedback) and
[ping feedback](../UI/ping-feedback.md).

## Profiles and disclosure

The **logical side** that owns the operation supplies the effective profile.
Each production report explicitly selects `CLIENT`, `SERVER` or `BOOTSTRAP`.
An integrated server uses `SERVER` even when it shares a JVM with a client.
Asynchronous work and decoding before a packet reaches its handler keep the
side that owns the operation.

The client and server each default to `NORMAL` independently. Early startup
uses `BOOTSTRAP`, which is fixed at `NORMAL`. It has no persisted setting and
does not initialize configuration or platform services to find one.

### What a report can include

Each report site specifies a minimum profile. If the effective profile falls
below that minimum, the logger skips the report. Otherwise the **effective**
profile determines how much detail the report may disclose.

| Effective profile | Eligible site minimums | Permitted detail |
| --- | --- | --- |
| `NORMAL` | `NORMAL` | Audited summary, stable codes and a bounded failure-class token |
| `DEEP` | `NORMAL`, `DEEP` | Summary plus permitted context and the bounded original exception graph |
| `DEBUG` | `NORMAL`, `DEEP`, `DEBUG` | Same disclosure as `DEEP`, including at sites reserved for `DEBUG` |

When the caller supplies a stable summary, the logger keeps it at every
eligible profile. Higher profiles add detail to that same report. If optional
detail generation fails, the summary remains and the report marks the detail
as unavailable.

At `NORMAL`, the caller supplies stable side, site and handling codes and a
fixed template. Only audited scalar arguments from a finite allowlist of
numbers, booleans or codes can enter the template. The failure token
distinguishes known classes without exposing the class name, original message,
stack, causes or suppressed exceptions. Free-form context, provider messages,
identifiers, names, positions, payloads and arbitrary reasons are excluded.

At `DEEP` and `DEBUG`, the report may include all detached context the
subsystem permits. It may show original messages, types, source frames, causes
and suppressed exceptions without redaction, within finite limits on text,
nodes, depth and frames. Explicit markers distinguish truncation, cycles and
unavailable detail from an absent failure.

Every subsystem, including capture coordination, may disclose less than its
profile permits but never more. For example, a summary can omit the target's
contents. A higher profile does not authorize another source read,
capture or payload traversal, or expand the set of failures an operation can
catch.

### Severity and layout

The subsystem chooses backend severity independently of the minimum profile
and any [admission channel](#explicit-admission-channels). For example, a
`WARN` or `ERROR` remains at that severity even at `NORMAL`.

| Severity | When the subsystem reports at this level |
| --- | --- |
| `DEBUG` | Expected probes, ordinary absence, rejection or recovery details |
| `INFO` | Ordinary status messages, which may also use another established status level |
| `WARN` | An unexpected failure led to a fallback, rejection or disabled capability. Significant degradation also qualifies without an exception. |
| `ERROR` | The subsystem classifies the outcome as an error, including a render failure that must propagate to Minecraft |

Below `WARN`, the entire message occupies one line, including the envelope,
summary, context and any permitted exception detail. At `WARN` and above, the
report may use structural line breaks. At every severity the logger escapes
control characters and line separators in scalar values so they remain
recognizable.

### Who reports a failure

Each report explains in a sentence what operation took place and its outcome.
Include the known reason, recovery action or affected capability when applicable.
Structured fields and exception details support that explanation. For an event
without an exception, use a stable reason and scalar context rather than
inventing an exception or reporting a null one.

Report once, where the operation handles the failure and still has the original
exception. Layers that merely forward it do not report it again. If a
[client render failure](security.md#isolation-and-resource-lifetime) must escape
to Minecraft, the mod's rendering pass reports it once at `ERROR` and propagates
the original failure. A later report can describe a distinct outcome, such as
the final outline route, without repeating the source exception.

For ordinary route decisions, fallbacks and recoveries, the common outline,
marker HUD and selector reports use `DEBUG` severity starting at the `DEEP`
profile. They report the first relevant observation and changes in cause or
outcome rather than repeating an unchanged observation every frame. They rely
on facts already obtained, without another lookup, traversal or draw. If a
shared batch fails, the report identifies the submission stage rather than
blaming the target that happened to trigger the flush.

## Configuration publication

Setting a preference in the configuration model only stores it. Publishing
the profile makes it effective for reports on that side.

Configuration loading starts from `NORMAL` for the affected side. The handler
publishes the resulting profile on load, reset, recovery, invalid-file
protection and save, including a save without a domain update. If a file comes
from a protected future version, the handler preserves its bytes and keeps the
in-memory defaults, including `NORMAL`.

The [configuration UI](../UI/settings-screen.md#logging-profile-controls)
publishes client changes immediately. For the order in which the server
publishes the profile and attempts to save it, see
[changing server configuration](config/changing-server-config.md#server-apply-order-and-persistence).

## Report pipeline

For each report the logger normally proceeds in this order:

1. Take one snapshot of the effective profile for the logical side. A concurrent
   profile change applies only to later reports.
2. Stop if the profile is below the site's minimum. Detail-only sites also
   require a non-`NORMAL` profile.
3. Prepare the backend. Stop if it has disabled the assigned severity.
4. If the caller supplied a channel, ask it to admit the report. Stop if it
   declines.
5. Collect the permitted context. Format the report with its identifying
   codes, summary, context and permitted exception detail.
6. Submit one bounded string to the backend. Do not attach the exception for a
   second, unbounded expansion.

The backend's enabled check is a hint, not a promise of delivery. Neither that
check nor an explicit `isEnabled` query evaluates detail or consumes a channel
opportunity.

### When the logger reads detail

Disabled, below-minimum and channel-suppressed reports do not evaluate detail
suppliers or read exception accessors. After admission the logger evaluates a
permitted supplier at most once, outside channel locks. Collection itself must
be lazy. Wrapping a string that was already built from the raw source is too
late.

The logger may use a target, world, provider or payload during the attempt but
must not keep it alive afterward. If the logger can recover from a failure
while collecting context, it marks the context as unavailable and preserves
the original failure.

### Two inventory checks that run before the backend

`inventory/fluid-route` and `inventory/snapshot-discovery` consume a reporting
opportunity even when the backend disables the severity. Only these two sites
use this order:

1. Take the profile snapshot and check the minimum as usual. A below-minimum
   report stops before the callback.
2. Run the subsystem's admission callback in the same invocation. If it returns
   null, stop without consulting the backend.
3. Prepare the backend and check the severity. If disabled, stop without
   refunding the opportunity.
4. Format the context and original failure using the initial profile snapshot,
   then submit the report.

This check adds no channel or rate limit and exposes no reusable admission
permit. The logger retains neither the callback nor the throwable.

`inventory/snapshot` is a different site. It reports limits with a fixed site
and reason through the inventory limit helper. Applying the early check there
would suppress the [per-occurrence reports at `DEBUG`](#explicit-admission-channels).

## Explicit admission channels

Only an explicit channel or a subsystem's own check controls report frequency.
Production logging has no implicit severity window, fingerprint store, capacity
gate or global duplicate suppression. Without a channel the logger reads no
clock and keeps no window history.

Two channel objects with the same name are distinct. The controlled name is
only a label.
The channel keeps independent state for `CLIENT`, `SERVER` and `BOOTSTRAP`.
Reports on the same side share that history across severities and profile
changes.

- **Interval channel.** The first report passes. Another can pass only after
  the interval has elapsed on a monotonic clock. Suppressed attempts increment
  a saturating count, and the next admitted report includes the accumulated
  count without losing permitted detail. The channel retains only bounded
  counters and timing facts, never an exception, world, provider handle or
  deferred context.
- **Domain channel.** After the profile and backend checks pass, the channel
  runs the subsystem's admission callback once. It adds no interval, clock or
  capacity check. The subsystem still decides what to observe, how often and
  for how long, including whether disabled output consumes an opportunity
  outside the channel. A below-minimum report neither collects logging-only
  material nor consumes an opportunity.

### Reporting each limit occurrence

A site may opt to bypass an **interval** channel only when an operation
actually triggers limit handling and the effective profile is `DEBUG`.
Below `DEBUG` the interval still applies. Successes and ordinary non-limit
events never use the bypass.

The report explicitly marks the bypass. It consumes no interval admission and
adds nothing to the suppressed count. The minimum profile, severity and single
report containing both summary and permitted detail stay the same. A domain
channel always runs its callback for each otherwise eligible report, even
through the inventory limit helper.

For example, the packet decoder reports an ordinary malformed inventory frame
as `corrupt-fallback` under an interval limit. If it detects a specific wire
limit instead, it reports `wire-limit` with the bound, requested size or count
and limit. Both sites require the `DEBUG` profile and use `DEBUG` severity.
Only the latter reports each occurrence. The decoder discards the packet in
either case and does not report the same failure twice.

## Self-fault reporting

If the logger itself fails, a separate reporter records the fault instead of
sending another ordinary diagnostic through the failing pipeline. It groups
occurrences by logical side, controlled site, pipeline stage and fault kind.
The stage identifies where the failure occurred: setup, backend enablement,
channel clock, admission, context, exception access, formatting, output sink
or reentry. The kind distinguishes runtime, linkage and reentry faults.

For each distinct fault the reporter tracks which detail it has attempted to
write, not whether the record arrived:

- At `NORMAL` it attempts one summary without the exception class or message.
- At `DEEP` or `DEBUG` it can include one bounded class name and message. It
  omits the stack, causes and suppressed exceptions and never converts the
  throwable itself to a string.
- If the first occurrence permits detail, the reporter can include it directly.
  If it attempted only a summary, a later occurrence at a higher profile can
  add detail once. Lowering the profile does not reset this history.

Raising the profile alone emits nothing. The reporter retains no throwable or
deferred context to replay. Occurrence, repeat and attempted-disclosure
counters saturate and remain observable. They do not act as channels or clocks
for ordinary reports.

If a callback tries to log while another report is active, the logger counts
the nested attempt and saves only detached information about the reentry. It
reports the fault after the outer report releases its channel, clock and
backend callbacks. The self-fault reporter stops recursive formatting. If its
own formatter fails, it attempts one fixed fallback record. Further formatting
failures only increment counters.

### Emergency output

One emergency writer serves the process for its lifetime. It writes directly
to the standard-error file descriptor, not the `System.err` stream. It never
closes the descriptor, installs a shutdown hook or global appender, replaces
the main logger or takes over a status listener.

The writer formats and encodes each bounded UTF-8 record outside the descriptor
lock. It marks overflow inside the record and ends the record with a newline.
It writes and flushes the complete record in one attempt. If opening, writing
or flushing fails, the writer stops permanently rather than retrying or
calling the main logger.

Emergency output is synchronous and may block on the descriptor. It is best
effort, with no delivery acknowledgement or replay. It cannot capture every
failure the backend swallows or encounters asynchronously, and a record may
never reach `latest.log`.

## Backend and output isolation

Ordinary reports use the main logging backend. It sets an explicit `DEBUG`
level only on `pingforit.client`, `pingforit.server` and `pingforit.bootstrap`
so each severity selected for reporting can reach the backend. It leaves the
root logger, other mods' loggers, appenders, filters and additivity untouched.
Initialization can recover from a lookup or setup failure. Whenever Log4j
reconfigures, the backend restores the same three levels. Repeating this
operation has no further effect.

External logging configuration remains authoritative. An appender threshold
or filter can discard an enabled report. On Forge and NeoForge, a `DEBUG`
record may appear only in the loader's debug log rather than `latest.log`.

The logger isolates recoverable runtime and linkage failures while collecting
context, formatting or writing output. It does not recursively issue another
ordinary report. An admitted attempt may consume its opportunity even if the
sink fails. Delivery is not guaranteed and there is no automatic replay.
Neither suppression nor output failure changes authority, accounting, fallback,
retry, publication or marker lifetime. The operation's own recovery rules
still apply, not a blanket catch-all.

See [shared diagnostics evidence](../testing/verification/integrations.md#shared-exception-diagnostics)
for formatter, profile, self-fault and backend checks and their deployment
limits. Subsystem checks cover
[restricted capture paths](../testing/verification/interaction.md#capture-wheel-and-cancellation),
[presentation](../testing/verification/presentation.md),
[inventory](../testing/verification/inventory.md) and
[optional integrations and rendering](../testing/verification/integrations.md).
These checks do not establish deployed appender behavior or completion of
the [live scenarios](../testing/verification/manual-integration.md#manual-and-integration-scenarios).
