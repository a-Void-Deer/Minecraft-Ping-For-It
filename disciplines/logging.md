# Logging guide for maintainers

This is the guide for adding, changing and removing a diagnostic report site.

## Diagnostic completeness

A diagnostic report must explain an observed outcome, not merely restate its symptom.

For failures, unexpected rejections, degraded outcomes, and fallback paths, preserve the diagnostic evidence already available to the owning operation.

### Required diagnostic evidence

When applicable, a report must make the following distinguishable:

1. **Failure point:** The operation, stage, or predicate that rejected or failed.
2. **Observed reason:** The specific condition or failure category responsible for that decision, rather than a generic description such as `invalid`, `failed`, or `unavailable`.
3. **Recovery decision:** Why a fallback was selected, skipped, or abandoned.
4. **Recovery outcome:** Which fallback strategies were actually attempted, in what order when relevant, and why each failed or succeeded.
5. **Final outcome:** Whether the overall operation failed, recovered, degraded, or skipped optional functionality.

Omit inapplicable evidence and never invent explanations unsupported by the execution.

### Readable report wording

Read the message without its parameters or stack trace. Can a reader tell what
happened and why it matters?

- **Readable:** `The outline source could not render the target. The renderer will try the next source. (reason=render-exception)`
- **Avoid:** `fail: render reason=render-exception next=true`

Describe a recovery action only when the operation actually chose it. Keep
parameters and exception detail within the effective disclosure profile.

### Preserve decisions, not just symptoms

- Do not replace a known rejection reason with a generic failure message.
- If distinct branches reject for different reasons, preserve those distinctions using stable domain-defined reason codes.
- When multiple fallbacks exist, preserve their actual attempted outcomes, not merely the final fallback result.
- Distinguish a fallback that was not attempted from one that was attempted and failed.
- Preserve meaningful decision inputs and observed conditions when permitted, rather than inferring a root cause from the final outcome.

### Disclosure and collection

At `NORMAL`, expose diagnostically meaningful distinctions through fixed templates and audited, finite safe codes where the API permits. Do not expose provider-controlled data, identifiers, paths, positions, messages, or other prohibited values.

At `DEEP` and `DEBUG`, use lazy detail to preserve permitted decision context, attempted recovery steps, and failure evidence.

Capture diagnostic facts from the business operation as it executes. Do not initiate new reads, repeat validation, expand source authority, or change fallback behavior for logging.

Preserve the existing one-report ownership and admission policies. Diagnostic completeness does not justify duplicate reports or an additional `NORMAL`/`DEEP` pair.

### Review requirement

For every modified failure or recovery path, ask:

**Could a maintainer reading the intended logging profile distinguish what failed, why the operation made its recovery decisions, what recovery actually attempted, why it did or did not work, and what happened finally?**

If the answer is no, the diagnostic implementation is incomplete unless the missing evidence is unavailable, inapplicable, prohibited by disclosure policy, or intentionally deferred to a higher profile.

Tests should verify representative failure and recovery outcomes, their permitted diagnostic evidence, and the absence of logging-induced behavior changes.

## Quick start

These examples use business facts already owned by the enclosing operation.

### A safe, NORMAL-eligible event

```java
// The template and codes belong to this subsystem's finite vocabulary.
Diagnostics.client().atNormal().error(
    "The target could not be rendered. The renderer selected the {} fallback (reason={}).",
    SafeDiagnosticValue.code("VoxelShape"),
    SafeDiagnosticValue.code("render-exception"));
```

`atNormal()` sets minimum `NORMAL`. The template states the operation, outcome
and reason in prose, with the scalar values as evidence. It interpolates only
explicit `SafeDiagnosticValue` scalars. `code` checks shape and length, not
meaning: pass a finite caller allowlist, not provider text, names, UUIDs, paths
or source frames; `number` can still be a coordinate or identity.

### A consumed failure with lazy detail

```java
// requestId, pingType and recipients are existing business facts.
Diagnostics.server().atNormal().report(Level.WARN, "marker-create", "store-rejected",
    "The server could not create the marker because the store rejected it.",
    () -> "request=" + requestId + " kind=" + pingType.id() + " recipients=" + recipients,
    failure);
```

Use `report` for a fixed, audited explanation with a site and handling code.
At `NORMAL` the reader sees the sentence, the codes and a bounded failure-class
token. `DEEP` and `DEBUG` add permitted context and the bounded original
exception graph to the same report. Pass `null` for the final argument when
the event has no exception.

### A DEEP- or DEBUG-only diagnostic

```java
Diagnostics.client().atDebug().report(Level.DEBUG,
    "target-name/decode", "malformed-json",
    "The target name was malformed, so the client will display the unknown name.",
    () -> "payloadBytes=" + payload.length() + " locale=" + locale, null);
```

`.atDebug()` sets minimum `DEBUG`, so this is skipped at `NORMAL` and `DEEP`
before its supplier runs. A detail-only message can use
`.atDetailed().detail(Level.DEBUG, () -> ...)` when the supplier provides the
whole explanation.
Do not use `.atNormal().detail(...)` or `.atNormal().warn(() -> ...)` for an error
that must appear in `NORMAL`; use `report` or a safe template instead.

## Choose each dimension independently

| Dimension | API | Rule |
| --- | --- | --- |
| Logical side | `Diagnostics.client()`, `Diagnostics.server()`, `Diagnostics.bootstrap()` | Select the side that owns the operation; a known-side worker captures it, an integrated server stays `SERVER`, and bootstrapping is only for genuinely early work with no owner. |
| Minimum profile | `.atNormal()`, `.atDetailed()`, `.atDebug()` | Eligibility only. A lower effective profile skips the whole call. |
| Backend severity | `debug`, `info`, `warn`, `error`, or an explicit `Level` | Assigned by the domain. A profile won't change it. |

Minimum, severity and channel are independent decisions; none substitutes for
another. The effective profile controls the detail shown by each minimum:

| Effective profile | `.atNormal()` | `.atDetailed()` | `.atDebug()` |
| --- | --- | --- | --- |
| `NORMAL` | emits a `NORMAL` summary | skipped | skipped |
| `DEEP` | emits with `DEEP` detail | emits with `DEEP` detail | skipped |
| `DEBUG` | emits with `DEBUG` detail | emits with `DEBUG` detail | emits with `DEBUG` detail |

Keep severity tied to the domain outcome. Do not raise `WARN` or `ERROR` for
visibility, because `NORMAL` already carries the assigned level. Leave
[message layout](../docs/architecture/logging.md#profiles-and-disclosure) to
the logger: line breaks in templates and detail values are escaped.

## Correct overloads

Selections are immutable; use the returned logger. `.site(...)` and
`.rateLimited(...)` preserve the other selections, so chain order is irrelevant.

| Use | Signature |
| --- | --- |
| Fixed explanation with optional evidence | `report(Level, String site, String handling, String sentence, @Nullable Supplier<@Nullable String> detail, @Nullable Throwable failure)` |
| Summary with safe scalars and profile-specific detail | `reportByProfile(Level, String site, String handling, @Nullable NormalSummary summary, @Nullable ProfileDetail detail, @Nullable Throwable failure[, boolean everyOccurrenceAtDebug])` |
| Fixed template event with safe scalars | `debug`/`info`/`warn`/`error(String template, SafeDiagnosticValue... values)` |
| Lazy high-detail text only | `debug`/`info`/`warn`/`error(Supplier<@Nullable String> detail)` or `detail(Level, Supplier<@Nullable String>)` |
| Generic template event | `event(Level, String template, SafeDiagnosticValue... values)` |
| Existing inventory gate | `domainBeforeBackend(Level, String site, String sentence, Supplier<@Nullable DomainReport> admission)` |

The older `failure` and site/reason `event` overloads and the severity
shorthands taking a site and handling code have no sentence argument. Their
lazy detail cannot explain an outcome at `NORMAL`.

`isEnabled(Level)` is only a hint: it checks minimum eligibility and the backend
level, does not consume channel admission or evaluate suppliers, and cannot
predict that a supplier-only `NORMAL` site will be rejected. Argument
expressions, `SafeDiagnosticValue` factories and bound receiver method references
run before the terminal; malformed site codes or non-positive intervals can
throw.

## Lazy collection and the NORMAL disclosure audit

The lazy boundary starts where collection starts. Build the string inside the
supplier, or use a statement block that collects only after admission:

```java
// Wrong: describeGraph(...) runs before the logger can discard the report.
String summary = describeGraph(visibleRoot);
Diagnostics.client().atNormal().report(Level.WARN, "inventory/read", "source-failed",
    "The client could not read the inventory source.", () -> summary, failure);

// Right: collection starts only if this report is eligible and admitted.
Diagnostics.client().atNormal().report(Level.WARN, "inventory/read", "source-failed",
    "The client could not read the inventory source.", () -> describeGraph(visibleRoot), failure);
```

Mandatory
business work stays outside logging conditions.

Audit every `NORMAL` site for disclosure. Use the bounded
`SafeDiagnosticValue.number(BigDecimal)` overload when rounding to a double
could hide a difference.

## Explicit admission channels

Add a channel only when the same operation can repeatedly produce the same
report and would otherwise flood the log. No channel means no clock, window or
fingerprint history; if the domain already has a gate, do not add a second.

```java
@NotNullByDefault
final class PresentationApplyDiagnostics {
    // This subsystem owns this cadence. There is no shared logging interval.
    private static final DiagnosticChannel APPLY_FAILURES =
        DiagnosticChannel.interval("presentation/apply", Duration.ofSeconds(10));

    static void applyFailed(DiagnosticLogger logger, long revision, Throwable failure) {
        logger.atNormal().rateLimited(APPLY_FAILURES).report(Level.WARN,
            "presentation/apply", "apply-failed",
            "The client could not apply the presentation snapshot.",
            () -> "revision=" + revision, failure);
    }
}
```

`interval(name, duration)` and its test-clock overload are interval channels;
`domain(name, admission)` preserves an existing gate without adding an interval.
A production channel is a stable field. Identity is object identity, while the
name is only a label: a new `interval(...)` per call loses history. The example
interval is this owner's cadence, not a project default; use the domain's
existing value. An interval channel controls repeated report admission within its
domain-owned interval; the
[explicit admission channels](../docs/architecture/logging.md#explicit-admission-channels)
contract owns first-report, suppression and saturated-count behavior. It keeps
independent state per logical side and shares that side's history across
severity and profile changes; a profile change does not reset it. A domain
channel runs the same captured callback for every side and does not partition
mutable callback state per side; the owning domain must key side-local state
itself. Split channels when outcomes need independent
suppression: a summary and its failure path, or separate offer and policy
outcomes, differ even with a shared site. Reuse intentionally shares history and
the suppressed count.

## Profile publication and runtime ownership

Ordinary sites do not call `Diagnostics.setProfile`; configuration handlers own
load, reset, recovery and save publication. The client's immediate publication and
the server draft are owned by
[logging profile controls](../docs/UI/settings-screen.md#logging-profile-controls),
and the server-side apply and persistence transaction is owned by
[server apply order and persistence](../docs/architecture/config/changing-server-config.md#server-apply-order-and-persistence).
Fields and values remain with
[client configuration](../docs/config/client.md#diagnostic-logging) and
[server configuration](../docs/config/server.md#persisted-fields).

`BOOTSTRAP` is only for genuinely early work with no owner; it is fixed `NORMAL`.

## Self-fault reporting

The terminal handles recoverable supplier, accessor, clock, formatting and sink
failures. Use `Diagnostics.faults().report(side, controlledSite, stage, profile,
@Nullable Throwable failure)` only in a pure helper that owns its own catch or
sink. Pass a stable site, a `DiagnosticFaultReporter.Stage` (`SETUP`, `ENABLED`,
`CHANNEL_CLOCK`, `ADMISSION`, `CONTEXT`, `ACCESSOR`, `FORMAT`, `SINK`, `REENTRY`)
and the `Diagnostics.profile(side)` snapshot. Report business failures through
the ordinary logger. Use only one route per throwable and run sinks after
releasing monitors.

Self-fault output is a separate best-effort record over the standard-error file
descriptor; it does not use the main logger and is not guaranteed to appear in
`latest.log`. External appender thresholds, asynchronous backend failures and
swallowed failures stay outside this path. Higher profiles remain bounded class
and message text with no stack, cause or throwable string conversion.

Implementation references: [DiagnosticLogger](../common/src/main/java/nx/pingwheel/common/diagnostics/DiagnosticLogger.java),
[DiagnosticChannel](../common/src/main/java/nx/pingwheel/common/diagnostics/DiagnosticChannel.java)
and [SafeDiagnosticValue](../common/src/main/java/nx/pingwheel/common/diagnostics/SafeDiagnosticValue.java);
evidence limits are in [shared exception diagnostics](../docs/testing/verification/integrations.md#shared-exception-diagnostics).
