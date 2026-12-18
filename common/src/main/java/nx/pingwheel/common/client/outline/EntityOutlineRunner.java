package nx.pingwheel.common.client.outline;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import nx.pingwheel.common.client.outline.EntityOutlineDiagnostics.Outcome;
import nx.pingwheel.common.client.outline.EntityOutlineDiagnostics.Trace;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the registered entity-outline sources for one resolved live entity.
 *
 * <p>The registry is iterated in its deterministic registration order. A
 * source that does not {@link EntityOutlineSource#handles} the entity is
 * skipped. The first {@link EntityBlockGeometryOutcome#RENDERED} result
 * short-circuits immediately (a modded source owning the entity fully
 * controls its outline for this frame); {@code EMPTY} and {@code FAILED}
 * results and recoverable throwing sources continue to the next source.
 * Fatal JVM {@link Error}s always propagate.</p>
 *
 * <p>This runner is an internal compatibility seam for the loader-neutral
 * entity-outline infrastructure, not a stable public API; no API stability is
 * guaranteed. Sources must not retain the per-attempt context. Every call
 * retries every source — a source that failed this frame is attempted again
 * on the next frame; only the warning log is rate-limited per source and
 * failure category, and the warning message supplier is evaluated lazily so a
 * suppressed warning never pays for building its detailed diagnostic.</p>
 */
public final class EntityOutlineRunner {
	private final EntityOutlineSourceRegistry registry;
	private final Set<String> warnedFailureKeys = ConcurrentHashMap.newKeySet();
	private final @Nullable WarningSink warningSink;

	@FunctionalInterface
	interface WarningSink {
		void warn(String message, @Nullable Throwable failure);
	}

	/**
	 * Creates a runner over the given registry, typically the production
	 * {@link EntityOutlineSourceRegistry#INSTANCE}.
	 */
	public EntityOutlineRunner(EntityOutlineSourceRegistry registry) {
		this(registry, null);
	}

	EntityOutlineRunner(EntityOutlineSourceRegistry registry, @Nullable WarningSink warningSink) {
		this.registry = Objects.requireNonNull(registry, "registry");
		this.warningSink = warningSink;
	}

	/**
	 * Runs one attempt for {@code context}'s live entity.
	 *
	 * @return {@link EntityBlockGeometryOutcome#RENDERED} when a source emitted
	 *         geometry (and the first such source short-circuited the rest);
	 *         {@link EntityBlockGeometryOutcome#FAILED} when no source rendered
	 *         but at least one failed; {@link EntityBlockGeometryOutcome#EMPTY}
	 *         when every handled source was empty or none handled the entity.
	 */
	@SuppressWarnings("removal") // ThreadDeath must bypass reporting just like VM failures.
	public EntityBlockGeometryOutcome run(EntityOutlineContext context) {
		Objects.requireNonNull(context, "context");
		EntityOutlineSpec spec = context.spec();
		@Nullable Trace trace = EntityOutlineDiagnostics.INSTANCE.beginOptional(spec);
		EntityBlockGeometryOutcome result = EntityBlockGeometryOutcome.EMPTY;
		boolean anyHandled = false;
		for (EntityOutlineSourceRegistry.Entry entry : registry.entries()) {
			boolean claimed = false;
			@Nullable EntityBlockGeometryOutcome outcome;
			try {
				claimed = entry.source().handles(context.entity());
				outcome = claimed ? entry.source().attempt(context) : null;
			} catch (Exception | LinkageError | AssertionError failure) {
				if (!claimed) {
					warnOnce("handles:" + entry.id(), OutlineDiagnostics.Category.HANDLES,
						() -> "entity outline source handles() failed; id=" + entry.id() + "; spec=" + spec, failure);
					if (trace != null) trace.source(entry.id(), "HANDLES_FAILED");
					continue;
				}
				warnOnce("attempt:" + entry.id(), OutlineDiagnostics.Category.ATTEMPT,
					() -> "entity outline source attempt failed; id=" + entry.id() + "; spec=" + spec, failure);
				outcome = EntityBlockGeometryOutcome.FAILED;
			} catch (Error failure) {
				if (failure instanceof VirtualMachineError || failure instanceof ThreadDeath) throw failure;
				EntityOutlineDiagnostics.aborted(claimed ? "attempt" : "handles", spec.locator(), entry.id(), failure);
				throw failure;
			}

			if (!claimed) {
				if (trace != null) trace.source(entry.id(), "SKIPPED");
				continue;
			}

			anyHandled = true;
			if (outcome == null) {
				warnOnce("null-outcome:" + entry.id(), OutlineDiagnostics.Category.NULL_OUTCOME,
					() -> "entity outline source returned null; id=" + entry.id() + "; spec=" + spec, null);
				outcome = EntityBlockGeometryOutcome.FAILED;
			}
			if (trace != null) trace.source(entry.id(), outcome.name());
			if (outcome != EntityBlockGeometryOutcome.EMPTY) result = outcome;
			if (outcome == EntityBlockGeometryOutcome.RENDERED) break;
		}
		if (trace != null) {
			trace.finish(spec, switch (result) {
				case RENDERED -> Outcome.RENDERED;
				case FAILED -> Outcome.FAILED;
				case EMPTY -> anyHandled ? Outcome.EMPTY : Outcome.UNCLAIMED;
			});
		}
		return result;
	}

	/**
	 * Rate-limited warning: the message supplier is only evaluated for a
	 * category that has not been warned before, so a broken source cannot
	 * spam per-frame logs while still being retried on every call.
	 */
	void warnOnce(String key, OutlineDiagnostics.Category category, Supplier<String> message, @Nullable Throwable failure) {
		if (warningSink == null && !OutlineDiagnostics.enabled(category)) {
			return;
		}
		if (!warnedFailureKeys.add(key)) {
			return;
		}
		if (warningSink == null) {
			OutlineDiagnostics.approved("entity-outline", category, message, failure);
		} else {
			OutlineDiagnostics.deliver(text -> warningSink.warn(text, null), message, failure);
		}
	}

}
