package nx.pingwheel.common.integration.sable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.time.Duration;

import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.DiagnosticLogger;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import org.jetbrains.annotations.NotNullByDefault;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Structured, injectable diagnostics for the optional Sable boundary.
 *
 * <p>The Sable integration is deliberately the only place where the detailed
 * provider payload is emitted.  Keeping the logger at this boundary makes the
 * capture and provider implementations testable without initializing the game
 * logger, while the global implementation still gives every event a stable
 * channel prefix.</p>
 */
@NotNullByDefault
public interface SableDiagnostics {

	String CAPTURE_PREFIX = "[sable-capture]";
	String SERVER_PREFIX = "[sable-server]";
	String REFRESH_PREFIX = "[sable-refresh]";

	/** Finite handling codes owned by this optional integration. */
	String CONTENT_UNAVAILABLE = "content-unavailable";
	String CAPTURE_PROJECTED_FALLBACK = "capture-projected-fallback";
	String OBSERVATION_TEMPORARILY_UNAVAILABLE = "observation-temporarily-unavailable";
	String INTEGRATION_DISABLED = "integration-disabled";
	String SUPPLEMENTAL_INCOMPLETE = "supplemental-incomplete";
	String OPERATION_UNAVAILABLE = "operation-unavailable";

	/** Emits one structured DEBUG event. Fields are supplied as key/value pairs. */
	void debug(String prefix, String stage, String reason, @Nullable Object... fields);

	/**
	 * Emits a controlled WARN failure with a finite handling code and the original
	 * cause in a bounded report.
	 */
	void debugException(
		String prefix, String stage, String handling, String reason, Throwable throwable,
		@Nullable Object... fields
	);

	default boolean enabled(Level level) { return true; }

	/** Values wrapped here are evaluated only in an admitted high-detail report. */
	static Object lazy(Supplier<@Nullable Object> value) { return value; }

	/** These routes require admission by an existing Sable domain gate. */
	default void approvedEvent(String prefix, String stage, String reason, @Nullable Object... fields) {
		debug(prefix, stage, reason, fields);
	}

	default void approvedException(
		String prefix, String stage, String handling, String reason, Throwable failure,
		@Nullable Object... fields
	) {
		debugException(prefix, stage, handling, reason, failure, fields);
	}

	default void warning(String prefix, String stage, String reason, @Nullable Object... fields) {
		debug(prefix, stage, reason, fields);
	}

	default void capture(String stage, String reason, @Nullable Object... fields) {
		debug(CAPTURE_PREFIX, stage, reason, fields);
	}

	default void captureException(
		String stage, String handling, String reason, Throwable throwable, @Nullable Object... fields
	) {
		debugException(CAPTURE_PREFIX, stage, handling, reason, throwable, fields);
	}

	default void server(String stage, String reason, @Nullable Object... fields) {
		debug(SERVER_PREFIX, stage, reason, fields);
	}

	default void serverException(
		String stage, String handling, String reason, Throwable throwable, @Nullable Object... fields
	) {
		debugException(SERVER_PREFIX, stage, handling, reason, throwable, fields);
	}

	default void refresh(String stage, String reason, @Nullable Object... fields) {
		debug(REFRESH_PREFIX, stage, reason, fields);
	}

	default void refreshException(
		String stage, String handling, String reason, Throwable throwable, @Nullable Object... fields
	) {
		debugException(REFRESH_PREFIX, stage, handling, reason, throwable, fields);
	}

	/** A no-op seam for tests and for callers that do not want logging. */
	static SableDiagnostics noop() {
		return new SableDiagnostics() {
			@Override
			public void debug(String prefix, String stage, String reason, @Nullable Object... fields) {
				// intentionally empty
			}

			@Override
			public void debugException(
				String prefix, String stage, String handling, String reason, Throwable throwable,
				@Nullable Object... fields
			) {
				// intentionally empty
			}
		};
	}

	/**
	 * Uses the shared backend and keeps formatting lazy until admission.
	 */
	public static SableDiagnostics global(DiagnosticLogger logger) {
		return new SableDiagnostics() {
			@Override
			public boolean enabled(Level level) {
				return (level == Level.DEBUG ? logger.atDebug() : logger.atNormal()).isEnabled(level);
			}

			@Override
			public void debug(String prefix, String stage, String reason, @Nullable Object... fields) {
				logger.atDebug().report(Level.DEBUG, "sable/" + stage, "sable-status",
					eventSentence(stage, reason), () -> format(prefix, stage, reason, fields), null);
			}

			@Override
			public void debugException(
				String prefix, String stage, String handling, String reason, Throwable throwable,
				@Nullable Object... fields
			) {
				FailureChannel.select(logger, stage).atNormal().report(Level.WARN, "sable/" + stage, handling,
					failureSentence(stage, handling), () -> format(prefix, stage, reason, fields), throwable);
			}

			@Override
			public void approvedException(
				String prefix, String stage, String handling, String reason, Throwable failure,
				@Nullable Object... fields
			) {
				logger.atNormal().report(Level.WARN, "sable/" + stage, handling,
					failureSentence(stage, handling), () -> format(prefix, stage, reason, fields), failure);
			}

			@Override
			public void warning(String prefix, String stage, String reason, @Nullable Object... fields) {
				String sentence = "provider-selection".equals(stage) && "type-mismatch".equals(reason)
					? "The server skipped Sable registration because the adapter was not an external block provider."
					: "The Sable integration issued a warning with an unrecognized reason code.";
				logger.atNormal().report(Level.WARN, "sable/" + stage, "sable-status",
					sentence, () -> format(prefix, stage, reason, fields), null);
			}
		};
	}

	private static String eventSentence(@Nullable String stage, @Nullable String reason) {
		String operation = Objects.requireNonNullElse(stage, "");
		String outcome = Objects.requireNonNullElse(reason, "");
		@Nullable String sentence = switch (operation) {
			case "attempt" -> "The client started checking the hit for a Sable block.";
			case "containment" -> "The client checked which Sable sub-level contains the hit.";
			case "candidate-query", "capture", "external-capture", "fallback" -> captureSentence(outcome);
			case "candidate-rejection" -> "The client ruled out a Sable block candidate for this hit.";
			case "registry-resolution" -> "The client identified the candidate block in the registry.";
			case "classification" -> "The client determined whether the candidate block has a block entity.";
			case "projection" -> switch (outcome) {
				case "success" -> "Sable returned a projected position for the local hit.";
				case "no-containing-sublevel" -> "No Sable sub-level contained the hit, so the client skipped projection.";
				case "failed", "no-result", "non-finite-result" -> "Sable returned no usable projection for this hit.";
				default -> null;
			};
			case "supplemental-ray" -> supplementalSentence(operation);
			case "presentation" -> "The client could not resolve the requested display data for the Sable block.";
			case "provider-selection", "provider-init", "reflection-discovery" -> providerSentence(operation, outcome);
			case "locator", "distance-validation", "candidate-validation", "materialization" ->
				blockSentence(operation, outcome);
			case "live-resolution" -> liveBlockSentence(outcome);
			case "name-resolution" -> switch (outcome) {
				case "success" -> "The server resolved the name of the live Sable block.";
				case "rejected" -> "The server rejected the name lookup for this Sable target.";
				case "registry-id-decode-failure" -> "An invalid block ID prevented the server from resolving the name.";
				default -> null;
			};
			case "observe-block" -> "The server could not observe the tracked Sable block.";
			case "release", "cleanup", "refresh" -> trackingSentence(outcome);
			default -> null;
		};
		return Objects.requireNonNullElse(sentence, "The Sable integration reported an unrecognized event.");
	}

	private static @Nullable String captureSentence(String outcome) {
		return switch (outcome) {
			case "start" -> "The client started searching Sable sub-levels along the ray.";
			case "complete" -> "The client finished checking Sable sub-levels for candidate blocks.";
			case "internal-access-unavailable" -> "The client could not access Sable sub-levels to search for blocks.";
			case "success" -> "The client selected a Sable block candidate for server validation.";
			case "no-winner" -> "No Sable block candidate matched the hit.";
			case "ambiguity" -> "The best Sable candidates tied, so the client selected neither.";
			case "invalid-ray-or-hit" -> "The client skipped Sable capture because the ray or local hit was invalid.";
			case "failed", "EXTERNAL_CAPTURE_FAILED" -> "The client could not identify a Sable block for this hit.";
			case "PROJECTED_LOCATION" -> "The client used the projected location instead of a Sable block.";
			case "VANILLA_TARGET_FACTORY" -> "With no Sable candidate or projection, the client will try ordinary capture.";
			default -> null;
		};
	}

	private static @Nullable String providerSentence(String stage, String outcome) {
		return switch (outcome) {
			case "sable-not-loaded" -> "The server skipped block provider registration because Sable is not loaded.";
			case "start" -> "provider-selection".equals(stage)
				? "The server started loading the Sable block provider."
				: "Sable block provider initialization started.";
			case "success" -> "The Sable block provider initialized.";
			case "disabled" -> "The server disabled the Sable block provider because initialization failed.";
			case "selected" -> "The server selected Sable as the external block provider.";
			case "class-found" -> "The server found a required Sable class.";
			case "method-found" -> "The server found a required Sable method.";
			case "server-level-overload-missing" -> "No ServerLevel lookup was found. The server will try the Level overload.";
			default -> null;
		};
	}

	private static @Nullable String liveBlockSentence(String outcome) {
		return switch (outcome) {
			case "available" -> "Sable verified the live block and computed its world anchor.";
			case "sublevel-container-unavailable", "sublevel-unresolved-or-removed", "sublevel-plot-unavailable" ->
				"The block is temporarily unavailable because Sable could not resolve its sub-level or plot.";
			case "position-outside-build-height" -> "The Sable block is outside build height and temporarily unavailable.";
			case "plot-chunk-unloaded" -> "The Sable block is temporarily unavailable because its plot chunk is unloaded.";
			case "air-or-missing-state", "registry-identity-mismatch" ->
				"Sable rejected the target because it could not verify the expected block at that position.";
			case "logical-pose-missing", "non-finite-anchor" -> "The Sable target lacks a valid world anchor.";
			case "sublevel-level-mismatch", "position-outside-sublevel-plots", "position-in-different-sublevel-plot",
				"plot-local-chunk-position-unavailable", "plot-chunk-mismatch" ->
				"Sable rejected the target because it failed the level, plot or chunk checks.";
			default -> null;
		};
	}

	private static @Nullable String blockSentence(String stage, String outcome) {
		return switch (outcome) {
			case "decode-failure" -> "The server could not decode the Sable block locator.";
			case "decoded" -> "The server decoded the Sable sub-level and local block position.";
			case "within-range" -> "The Sable block's world anchor is within ping range.";
			case "out-of-range" -> "The server rejected the ping because the Sable block's world anchor is out of range.";
			case "start" -> "materialization".equals(stage)
				? "The server started rechecking the Sable candidate before acquiring a tracking reference."
				: "The server started validating the Sable block candidate.";
			case "accepted" -> "The Sable candidate passed block validation and is ready for the range check.";
			case "rejected" -> "The server rejected the Sable block candidate.";
			case "registry-id-decode-failure" -> "The server rejected the Sable candidate because its block ID was invalid.";
			case "invalid" -> "Sable could not track the candidate because the server was unavailable.";
			case "reused-tracking-point-missing" -> "Sable rejected the candidate because its tracking point was missing.";
			case "tracking-point-reused" -> "Sable reused the block's existing tracking point.";
			case "tracking-point-generation-start" -> "Sable started creating a tracking point for the block.";
			case "tracking-point-generated" -> "Sable created a tracking point for the block.";
			case "lease-prepared" -> "The server prepared a lease on the Sable tracking point.";
			case "lease-commit-failure" -> "The server could not commit the lease, so it rejected the Sable candidate.";
			case "lease-committed" -> "The server acquired a reference to the Sable tracking point.";
			default -> null;
		};
	}

	private static @Nullable String trackingSentence(String outcome) {
		return switch (outcome) {
			case "temporary-unavailable" -> "The server keeps the marker while the Sable block is temporarily unavailable.";
			case "invalidation" -> "The tracked Sable block is invalid, so the server will remove the marker.";
			case "locator-or-anchor-changed" -> "Sable detected a change to the tracked block's locator or world anchor.";
			case "ignored-invalid-target" -> "Sable could not release the reference with the supplied server and target.";
			case "tracking-state-missing" -> "Sable skipped release because it could not find the tracking state.";
			case "ignored-inactive" -> "Sable found no active tracking reference to release.";
			case "start" -> "The server started releasing a Sable tracking reference.";
			case "lease-released" -> "The server released a Sable tracking reference.";
			case "tracking-point-retired" -> "The server dropped its tracking entry after the last reference was released.";
			case "server-close-start" -> "The server started clearing its Sable tracking state.";
			case "tracking-point-closed" -> "The server closed a Sable tracking entry during shutdown.";
			case "server-close-complete" -> "The server cleared its Sable tracking state.";
			case "tracking-point-removed" -> "Sable removed the tracking point.";
			default -> null;
		};
	}

	private static String supplementalSentence(String stage) {
		return switch (stage) {
			case "supplemental-member-scan" -> "A Sable plot membership check failed. The nearest target is unconfirmed.";
			case "supplemental-sublevel-scan" -> "A Sable sub-level lookup failed. The nearest target is unconfirmed.";
			default -> "The supplemental Sable scan was incomplete, so it cannot confirm the nearest target.";
		};
	}

	private static String failureSentence(@Nullable String stage, @Nullable String handling) {
		String operation = Objects.requireNonNullElse(stage, "");
		return switch (Objects.requireNonNullElse(handling, "")) {
			case CONTENT_UNAVAILABLE -> "Sable could not verify the block source, so the server cannot read its contents.";
			case OBSERVATION_TEMPORARILY_UNAVAILABLE -> "The tracked Sable block is temporarily unavailable for sampling.";
			case CAPTURE_PROJECTED_FALLBACK -> "projection".equals(operation)
				? "Projection failed, leaving this hit without a Sable world position."
				: "Capture failed, so the client has no Sable block candidate for this hit.";
			case SUPPLEMENTAL_INCOMPLETE -> supplementalSentence(operation);
			case INTEGRATION_DISABLED -> disabledSentence(operation);
			case OPERATION_UNAVAILABLE -> switch (operation) {
				case "provider-init" -> "The client cannot query Sable sub-levels for candidates but can still try projection.";
				case "provider-selection" -> "The server could not register the Sable block provider.";
				case "reflection-discovery" -> "The server disabled the block provider because Sable API discovery failed.";
				case "frozen-frame-capture" -> "The client could not identify a Sable block from the frozen hit proof.";
				case "candidate-rejection" -> "The client skipped a Sable candidate after an error and continued the search.";
				case "materialization" -> "Sable could not create a tracked target, so the server rejected the candidate.";
				case "live-resolution" -> "The live block lookup failed, so Sable treats the target as invalid.";
				case "refresh" -> "Sable could not revalidate the tracked block, so the server will remove the marker.";
				case "cleanup" -> "Removal failed, so the tracking point may remain in Sable.";
				case "presentation" -> "The client could not retrieve the requested Sable block data for display.";
				default -> "The requested Sable operation is unavailable.";
			};
			default -> "The Sable operation failed.";
		};
	}

	private static String disabledSentence(String stage) {
		return switch (stage) {
			case "provider-selection" -> "A linkage error prevented the server from registering the Sable block provider.";
			case "supplemental-ray" -> "Sable block capture is disabled. The supplemental scan cannot confirm the nearest target.";
			case "capture" -> "A linkage error disabled Sable block capture. This hit has no Sable candidate.";
			case "projection" -> "A linkage error disabled Sable block capture. This hit has no Sable projection.";
			case "materialization" -> "A linkage error disabled the Sable provider. The server rejected the candidate.";
			case "observe-block" -> "A linkage error disabled the Sable provider. The block sample is temporarily unavailable.";
			case "cleanup" -> "A linkage error disabled the Sable provider. The tracking point may remain in Sable.";
			case "live-resolution" -> "A linkage error disabled the Sable provider. The live block failed validation.";
			default -> "A linkage error disabled the Sable block provider.";
		};
	}

	/** @deprecated Production callers must bind the owning side explicitly. */
	@Deprecated
	static SableDiagnostics global() {
		return noop();
	}

	/** Creates an in-memory recording implementation for focused tests. */
	static Recording recording() {
		return new Recording();
	}

	/** Immutable event captured by {@link Recording}. */
	record Event(
		String prefix, String stage, @Nullable String handling, String reason,
		@Unmodifiable List<@Nullable Object> fields, @Nullable Throwable throwable
	) {
		public Event {
			Objects.requireNonNull(prefix, "prefix");
			Objects.requireNonNull(stage, "stage");
			Objects.requireNonNull(reason, "reason");
			Objects.requireNonNull(fields, "fields");
			fields = Collections.unmodifiableList(new ArrayList<>(fields));
		}
	}

	/** Thread-safe enough for test collection and deliberately not a game logger. */
	final class Recording implements SableDiagnostics {
		private final List<Event> events = new ArrayList<>();

		private Recording() {
		}

		@Override
		public synchronized void debug(String prefix, String stage, String reason, @Nullable Object... fields) {
			events.add(new Event(prefix, stage, null, reason, copyFields(fields), null));
		}

		@Override
		public synchronized void debugException(
			String prefix, String stage, String handling, String reason, Throwable throwable,
			@Nullable Object... fields
		) {
			Objects.requireNonNull(handling, "handling");
			events.add(new Event(
				prefix, stage, handling, reason, copyFields(fields), Objects.requireNonNull(throwable, "throwable")));
		}

		public synchronized @Unmodifiable List<Event> events() {
			return List.copyOf(events);
		}

		private static List<@Nullable Object> copyFields(@Nullable Object[] fields) {
			Objects.requireNonNull(fields, "fields");
			return new ArrayList<>(Arrays.asList(fields.clone()));
		}
	}

	/**
	 * Renders detached context; the shared reporter bounds the resulting string.
	 */
	static String format(String prefix, String stage, String reason, @Nullable Object... fields) {
		Objects.requireNonNull(prefix, "prefix");
		Objects.requireNonNull(stage, "stage");
		Objects.requireNonNull(reason, "reason");
		Objects.requireNonNull(fields, "fields");

		StringBuilder message = new StringBuilder(prefix)
			.append(" stage=").append(stage)
			.append(" reason=").append(reason);

		for (int index = 0; index + 1 < fields.length; index += 2) {
			@Nullable Object value = fields[index + 1];
			if (value instanceof Supplier<?> deferred) value = deferred.get();
			message.append(' ').append(String.valueOf(fields[index])).append('=').append(String.valueOf(value));
		}

		if ((fields.length & 1) != 0) {
			message.append(" fields_odd_tail=").append(String.valueOf(fields[fields.length - 1]));
		}

		return message.toString();
	}

	/** Ungated retry capabilities keep the previous ten-second cadence; domain-approved routes bypass these. */
	@NotNullByDefault
	enum FailureChannel {
		PROVIDER_INIT("provider-init"), CANDIDATE("candidate-rejection"), CAPTURE("capture"),
		SUPPLEMENTAL_RAY("supplemental-ray"), SUPPLEMENTAL_MEMBER("supplemental-member-scan"),
		SUPPLEMENTAL_SUBLEVEL("supplemental-sublevel-scan"), PROJECTION("projection"),
		DISCOVERY("reflection-discovery"), MATERIALIZATION("materialization"), OBSERVATION("observe-block"),
		LIVE_RESOLUTION("live-resolution"), REFRESH("refresh"), CLEANUP("cleanup"), PROVIDER_SELECTION("provider-selection");

		private final String stage;
		private final DiagnosticChannel channel;
		FailureChannel(String stage) {
			this.stage = stage;
			this.channel = DiagnosticChannel.interval("sable/" + stage, Duration.ofSeconds(10));
		}
		static DiagnosticLogger select(DiagnosticLogger logger, String stage) {
			for (FailureChannel entry : values()) if (entry.stage.equals(stage)) return logger.rateLimited(entry.channel);
			return logger;
		}
	}
}
