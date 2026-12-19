package nx.pingwheel.common.client.outline;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.DiagnosticLogger;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.domain.EntityLocator;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Render-thread history of observed decisions, not evidence of visible pixels. */
@NotNullByDefault
public final class EntityOutlineDiagnostics {
	public static final EntityOutlineDiagnostics INSTANCE = new EntityOutlineDiagnostics();
	static final int MAX_TRACKED_TARGETS = 256;
	static final int MAX_SOURCES = 16;
	private static final int MAX_SOURCE_CHARACTERS = 512;
	private static final DiagnosticLogger DETAIL = Diagnostics.client().atDetailed();
	private static final DiagnosticChannel LOOKUP_FAILURES =
		DiagnosticChannel.interval("entity-outline/resolve", Duration.ofSeconds(10));
	private final Map<EntityLocator, Target> targets = new HashMap<>();
	private @Nullable Boolean lastPipeline = true;

	private EntityOutlineDiagnostics() {}

	private @Nullable Target target(EntityLocator locator) {
		return DETAIL.isEnabled(Level.DEBUG) ? track(locator) : null;
	}

	private @Nullable Target track(EntityLocator locator) {
		@Nullable Target target = targets.get(locator);
		if (target != null) return target;
		// Never evict a selected target just because another one rendered later in the pass.
		if (targets.size() >= MAX_TRACKED_TARGETS) return null;
		target = new Target();
		targets.put(locator, target);
		return target;
	}

	void forget(EntityLocator locator) { targets.remove(locator); }
	int trackedTargetCount() { return targets.size(); }

	public void clear() {
		targets.clear();
		lastPipeline = true;
	}

	void selectionChanged() {
		if (Boolean.FALSE.equals(lastPipeline)) lastPipeline = null;
	}

	/** Only revisit the selected snapshot on a transition, a new winner during an outage, or denied delivery. */
	public void pipeline(boolean available) {
		if (lastPipeline != null && lastPipeline == available) return;
		if (!DETAIL.isEnabled(Level.DEBUG)) return;
		lastPipeline = available;
		boolean skipped = !available;
		for (EntityOutlineSpec spec : EntityOutlineState.INSTANCE.snapshot().values()) {
			@Nullable Target target = available ? targets.get(spec.locator()) : track(spec.locator());
			if (target == null || target.skipped == skipped) continue;
			if (DETAIL.report(Level.DEBUG, "entity-outline/pipeline", available ? "recovered" : "unavailable",
				available ? "The outline pipeline is available again for this selected entity."
					: "The outline pipeline was unavailable. The optional entity outline pass was skipped.",
				() -> "target=" + spec.locator() + "; markerId=" + spec.markerId().value(), null)) {
				target.skipped = skipped;
			} else {
				lastPipeline = null;
			}
		}
	}

	void ordinaryGate(EntityLocator locator, boolean requestSucceeded, boolean claimed, boolean selected) {
		@Nullable Target target = target(locator);
		if (target == null) return;
		// Request success has no bearing on a target no source claims.
		Gate gate = !selected ? Gate.SUPPRESSED : claimed ? Gate.FALLBACK : Gate.ORDINARY;
		if (gate == target.gate) return;
		Change change = target.gate == null ? Change.FIRST
			: target.gate == Gate.SUPPRESSED ? Change.RECOVERY : Change.CHANGE;
		if (DETAIL.report(Level.DEBUG, "entity-outline/ordinary-gate", gate.handling, gate.sentence,
			() -> "transition=" + change + "; target=" + locator + "; requestSucceeded=" + requestSucceeded
				+ "; sourceClaimsTarget=" + claimed + "; pingOutlineSelected=" + selected, null)) {
			target.gate = gate;
		}
	}

	void ordinaryColor(EntityLocator locator, int color) {
		if (color == 0) return;
		@Nullable Target target = target(locator);
		if (target == null || target.color == color) return;
		Change change = target.color == 0 ? Change.FIRST : Change.CHANGE;
		if (DETAIL.report(Level.DEBUG, "entity-outline/ordinary-color", "ping-color-selected",
			"The ordinary entity outline route selected the ping color for this entity.",
			() -> "transition=" + change + "; target=" + locator + "; color=" + formatColor(color), null)) {
			target.color = color;
		}
	}

	public void optionalUnresolved(EntityOutlineSpec spec) {
		@Nullable Trace trace = beginOptional(spec);
		if (trace != null) trace.finish(spec, Outcome.UNRESOLVED);
	}

	public static void lookupFailed(EntityOutlineSpec spec, Throwable failure) {
		Diagnostics.client().atNormal().rateLimited(LOOKUP_FAILURES).report(Level.WARN,
			"entity-outline/resolve", Outcome.LOOKUP_FAILED.handling, Outcome.LOOKUP_FAILED.sentence,
			() -> "target=" + spec.locator() + "; markerId=" + spec.markerId().value(), failure);
		// The warning owns the exception. Its interval must not hide the next recovery.
		@Nullable Trace trace = INSTANCE.beginOptional(spec);
		if (trace != null) trace.remember(Outcome.LOOKUP_FAILED, List.of());
	}

	public static void lookupAborted(EntityOutlineSpec spec, Error failure) {
		Diagnostics.client().atNormal().report(Level.ERROR, "entity-outline/resolve", "aborted",
			"Entity resolution raised an error that cannot be handled safely. The error is propagating.",
			() -> "target=" + spec.locator() + "; markerId=" + spec.markerId().value(), failure);
	}

	@Nullable Trace beginOptional(EntityOutlineSpec spec) {
		@Nullable Target target = target(spec.locator());
		if (target == null) return null;
		if (target.trace == null) target.trace = new Trace();
		target.trace.begin();
		return target.trace;
	}

	static void aborted(String stage, @Nullable EntityLocator target, String sourceId, Error failure) {
		Diagnostics.client().atNormal().report(Level.ERROR, "entity-outline/source-error", stage,
			"The optional entity outline source raised an error that cannot be handled safely. The error is propagating.",
			() -> "stage=" + stage + "; target=" + target + "; sourceId=" + sourceId, failure);
	}

	private static String formatColor(int argb) { return String.format(Locale.ROOT, "0x%08X", argb); }

	@NotNullByDefault
	private static final class Target {
		private @Nullable Gate gate;
		private int color;
		private boolean skipped;
		private @Nullable Trace trace;
	}

	@NotNullByDefault
	private enum Change { FIRST, CHANGE, RECOVERY }

	@NotNullByDefault
	private enum Gate {
		ORDINARY("ordinary-route-selected",
			"No optional source claims this entity. The gate selected the ordinary ping outline."),
		FALLBACK("ordinary-fallback-selected",
			"The optional outline request did not succeed. The gate selected the ordinary ping outline."),
		SUPPRESSED("source-claimed-suppressed",
			"An optional source claims this entity and the request succeeded. The gate suppressed the ordinary ping outline.");

		private final String handling;
		private final String sentence;

		Gate(String handling, String sentence) {
			this.handling = handling;
			this.sentence = sentence;
		}
	}

	@NotNullByDefault
	enum Outcome {
		LOOKUP_FAILED("skip-target", "Resolving a selected entity failed. The outline pass skipped this target and can retry it next frame."),
		UNRESOLVED("target-unresolved", "The optional outline pass could not resolve a live entity for this target."),
		UNCLAIMED("target-unclaimed", "No optional outline source claimed this entity."),
		EMPTY("sources-empty", "The optional outline sources produced no geometry for this entity."),
		FAILED("sources-failed", "An optional outline attempt failed and no source rendered this entity."),
		RENDERED("source-rendered", "An optional outline source reported committed geometry for this entity.");

		private final String handling;
		private final String sentence;

		Outcome(String handling, String sentence) {
			this.handling = handling;
			this.sentence = sentence;
		}
	}

	@NotNullByDefault
	private record Step(String id, String result) {}

	/** Compare validated ids and finite result codes in place. Copy only after the first difference. */
	@NotNullByDefault
	static final class Trace {
		private @Nullable Outcome previous;
		private @Unmodifiable List<Step> steps = List.of();
		private int previousCount;
		private @Nullable List<Step> changed;
		private int count;

		private void begin() {
			count = 0;
			changed = null;
		}

		void source(String id, String result) {
			int index = count++;
			if (index >= MAX_SOURCES) return;
			if (changed == null) {
				if (index < steps.size()) {
					Step last = steps.get(index);
					if (last.id.equals(id) && last.result.equals(result)) return;
				}
				changed = new ArrayList<>(steps.subList(0, index));
			}
			changed.add(new Step(id, result));
		}

		void finish(EntityOutlineSpec spec, Outcome outcome) {
			if (previous == outcome && changed == null && count == previousCount) return;
			Change change = previous == null ? Change.FIRST
				: outcome == Outcome.RENDERED && previous != Outcome.RENDERED ? Change.RECOVERY : Change.CHANGE;
			@Unmodifiable List<Step> next = changed != null ? List.copyOf(changed)
				: count < steps.size() ? List.copyOf(steps.subList(0, count)) : steps;
			int omitted = count - next.size();
			if (DETAIL.report(Level.DEBUG, "entity-outline/optional-target", outcome.handling, outcome.sentence,
				() -> "transition=" + change + "; target=" + spec.locator() + "; markerId=" + spec.markerId().value()
					+ "; pingType=" + spec.pingTypeId() + "; color=" + formatColor(spec.argbColor())
					+ "; outcome=" + outcome + "; sources=" + describe(next, omitted), null)) {
				remember(outcome, next);
			}
			changed = null;
		}

		private void remember(Outcome outcome, @Unmodifiable List<Step> next) {
			previous = outcome;
			previousCount = count;
			steps = next;
		}

		private static String describe(@Unmodifiable List<Step> steps, int omitted) {
			StringBuilder text = new StringBuilder("[");
			for (int index = 0; index < steps.size(); index++) {
				Step step = steps.get(index);
				if (text.length() + step.id.length() + step.result.length() + 3 > MAX_SOURCE_CHARACTERS) {
					omitted += steps.size() - index;
					break;
				}
				if (text.length() > 1) text.append(", ");
				text.append(step.id).append('=').append(step.result);
			}
			if (omitted > 0) text.append(", ...[truncated] omitted=").append(omitted);
			return text.append(']').toString();
		}
	}
}
