package nx.pingwheel.common.client.outline;

import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.DiagnosticFaultReporter.Stage;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.util.SafeExceptionReport;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Bounded delivery for the outline sources' existing domain warning gates. */
@NotNullByDefault
final class OutlineDiagnostics {

	private OutlineDiagnostics() {}

	enum Category {
		CONTEXT_CREATION("context-creation-failed", "next-source", Level.WARN,
			"The renderer could not prepare the geometry context and skipped this outline source."),
		NULL_CONTEXT("null-context", "next-source", Level.WARN,
			"The geometry context factory returned null, so the renderer skipped this outline source."),
		OBSERVER("observer-failed", "observer-ignored", Level.WARN,
			"The geometry observer failed. The renderer kept the source's original outcome."),
		NULL_OUTCOME("null-outcome", "next-source", Level.ERROR,
			"The outline source returned no result. The renderer marked this attempt as failed and can try other sources."),
		ATTEMPT("source-render-failed", "next-source-fallback-eligible", Level.ERROR,
			"The outline source failed to render the target. The renderer can still try other sources."),
		HANDLES("source-probe-failed", "next-source", Level.WARN,
			"The outline source could not determine whether it supports the target entity, so the renderer skipped it."),
		INVALID_ID("invalid-source-id", "source-id-unavailable", Level.WARN,
			"An outline source has an invalid identifier, so diagnostics use the invalid-id placeholder for that source."),
		SOURCE_ID("source-id-failed", "source-id-unavailable", Level.WARN,
			"Reading an outline source's identifier failed, so diagnostics use the unavailable-id placeholder for that source."),
		REGISTRATION("registration-failed", "registration-rejected", Level.WARN,
			"The renderer could not register the entity outline source.");

		final String code;
		final String handling;
		final Level level;
		final String sentence;
		Category(String code, String handling, Level level, String sentence) {
			this.code = code;
			this.handling = handling;
			this.level = level;
			this.sentence = sentence;
		}
	}

	static boolean enabled(Category category) {
		return Diagnostics.client().atNormal().isEnabled(category.level);
	}

	static void approved(String operation, Category category, Supplier<@Nullable String> details, @Nullable Throwable failure) {
		String site = operation + "/" + category.code;
		Diagnostics.client().atNormal().report(category.level, site, category.handling,
			category.sentence, details, failure);
	}

	static void deliver(Consumer<String> sink, Supplier<String> details, @Nullable Throwable failure) {
		LoggingProfile profile = Diagnostics.profile(DiagnosticSide.CLIENT);
		String context;
		try { context = details.get(); }
		catch (RuntimeException | LinkageError contextFailure) {
			Diagnostics.faults().report(DiagnosticSide.CLIENT, "outline/custom-sink", Stage.CONTEXT, profile, contextFailure);
			context = "[context unavailable]";
		}
		Stage stage = Stage.FORMAT;
		try {
			String message = failure == null ? context : SafeExceptionReport.formatWithContext(context, failure,
				(accessor, accessorFailure) -> Diagnostics.faults().report(DiagnosticSide.CLIENT,
					"outline/custom-sink", Stage.ACCESSOR, profile, accessorFailure));
			stage = Stage.SINK;
			sink.accept(message.length() <= SafeExceptionReport.MAX_CHARACTERS ? message
				: message.substring(0, SafeExceptionReport.MAX_CHARACTERS - 11) + "[truncated]");
		} catch (RuntimeException | LinkageError reportingFailure) {
			// Admission was already consumed. Do not recursively diagnose a sink.
			Diagnostics.faults().report(DiagnosticSide.CLIENT, "outline/custom-sink", stage, profile, reportingFailure);
		}
	}

	static void rejected(String operation, String scope, String reason, @Nullable Throwable failure) {
		// Only this finite caller-owned vocabulary may enter a NORMAL envelope.
		String category = switch (reason) {
			case "null-source", "source-id-lookup-failed", "invalid-source-id", "duplicate-id-first-registration-kept",
				"duplicate-id", "missing-anchor-or-duplicate", "null-resolver", "resolver-id-failed", "invalid-id",
				"null-adapter", "adapter-id-failed" -> reason;
			default -> "registration-rejected";
		};
		Supplier<@Nullable String> detail = () -> "scope=" + scope + "; category=" + reason;
		Diagnostics.client().atNormal().report(Level.WARN, operation + "/" + category, "registration-rejected",
			rejectionSentence(operation, category), detail, failure);
	}

	private static String rejectionSentence(String operation, String category) {
		String subject = switch (operation) {
			case "block-presentation-register" -> "A block presentation resolver registration";
			case "entity-block-source-register" -> "An entity-block geometry source registration";
			case "world-aware-model-register" -> "A world-aware baked model adapter registration";
			case "entity-outline-register" -> "An entity outline source registration";
			default -> "An outline registration";
		};
		return switch (category) {
			case "null-source", "null-resolver", "null-adapter" ->
				subject + " was rejected because the supplied object was null, so the registry was left unchanged.";
			case "source-id-lookup-failed", "resolver-id-failed", "adapter-id-failed" ->
				subject + " was rejected because reading its identifier failed, so the registry was left unchanged.";
			case "invalid-source-id", "invalid-id" ->
				subject + " was rejected because its identifier was invalid, so the registry was left unchanged.";
			case "duplicate-id-first-registration-kept", "duplicate-id" ->
				subject + " was rejected because its identifier was already registered, so the first registration was kept.";
			case "missing-anchor-or-duplicate" ->
				subject + " was rejected because its anchor was missing or its identifier was already registered, so the registry was left unchanged.";
			default -> subject + " was rejected, so the registry was left unchanged.";
		};
	}
}
