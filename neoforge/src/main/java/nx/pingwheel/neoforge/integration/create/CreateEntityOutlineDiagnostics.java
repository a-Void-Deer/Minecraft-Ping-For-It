package nx.pingwheel.neoforge.integration.create;

import net.minecraft.world.entity.Entity;
import nx.pingwheel.common.client.outline.EntityBlockGeometryOutcome;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.DiagnosticLogger;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Create-free report boundary; the domain gate retains only detached target/transition/timing facts. */
@NotNullByDefault
final class CreateEntityOutlineDiagnostics {
	private final CreateEntityOutlineDiagnosticGate gate;
	private final Supplier<String> backendDescription;

	CreateEntityOutlineDiagnostics(Supplier<String> backendDescription) {
		this(backendDescription, System::nanoTime);
	}

	CreateEntityOutlineDiagnostics(Supplier<String> backendDescription, LongSupplier clock) {
		this.backendDescription = backendDescription;
		gate = new CreateEntityOutlineDiagnosticGate(clock);
	}

	void report(@Nullable Entity entity, String reason, String backend, boolean scope, int vertexCount,
		@Nullable Throwable failure, @Nullable EntityBlockGeometryOutcome outcome) {
		String key = entity == null ? "<null>"
			: entity.getClass().getName() + '@' + Integer.toHexString(System.identityHashCode(entity));
		String result = outcome == null ? "UNKNOWN" : outcome.name();
		Level level = CreateEntityOutlineDiagnosticSeverity.level(reason, backend, failure, outcome);
		DiagnosticLogger selected = level == Level.DEBUG ? Diagnostics.client().atDebug() : Diagnostics.client().atNormal();
		if (!selected.isEnabled(level)) {
			// Observe recovery even below DEBUG, but never consume a report opportunity.
			gate.admit(key, reason, result, false, level == Level.DEBUG);
			return;
		}
		selected = selected.rateLimited(DiagnosticChannel.domain("create-entity-outline",
			() -> gate.admit(key, reason, result, true, level == Level.DEBUG)));
		Supplier<String> details = () -> fullDetails(entity, reason, result, backend, scope, vertexCount);
		selected.report(level, "create-entity-outline", failure == null ? reason : "render-route-fallback",
			sentence(reason, backend, outcome), details, failure);
	}

	void clear() { gate.clear(); }

	private static String sentence(String reason, String backend, @Nullable EntityBlockGeometryOutcome outcome) {
		return switch (reason) {
			case "backend-check-skipped-in-mask-scope" -> "The Create outline source skipped the backend check because an outline mask was already being rendered.";
			case "renderer-entry-already-in-scope" -> "The Create outline source rejected a nested render attempt while the mask was active.";
			case "backend-unavailable" -> switch (backend) {
				case "class-missing" -> "The Create outline source skipped this entity because the Flywheel visualization manager was absent.";
				case "method-missing" -> "The Create outline source skipped this entity because the Flywheel visualization check was missing.";
				case "method-signature-invalid" -> "The Create outline source skipped this entity because the Flywheel visualization check had an incompatible signature.";
				default -> "The Create outline source skipped this entity because the Flywheel visualization probe was unavailable.";
			};
			case "backend-off" -> "The Create outline source skipped this entity because Flywheel visualization was off.";
			case "backend-check-failed" -> "The Flywheel visualization check threw an error, so the Create outline source skipped this entity.";
			case "outline-buffer-unavailable" -> "not-required".equals(backend)
				? "The Super Glue mask could not be drawn because the shared outline buffer was missing."
				: "The Create entity outline could not be drawn because the shared outline buffer was missing.";
			case "nonfinite-interpolated-position" -> "The Create outline source skipped dispatch because the interpolated position or yaw was not finite.";
			case "entity-frame-unavailable" -> "The Create outline source skipped dispatch because it could not place the entity in its render frame.";
			case "render-setup-failed" -> "The Create outline source failed to prepare the entity render, so dispatch never started.";
			case "renderer-failed-before-vertices" -> "The Create entity render failed before emitting any outline vertices. Other sources remain eligible.";
			case "renderer-emitted-zero-vertices" -> "The Create renderer emitted no outline vertices. Other sources remain eligible.";
			case "partial-render-exception" -> "The Create entity render failed after committing outline vertices. The partial outline counts as rendered to avoid drawing it twice.";
			case "rendered" -> "The Create renderer submitted entity outline vertices to the shared buffer.";
			case "nonfinite-camera" -> "The Super Glue outline source skipped the mask because it had no finite camera position.";
			case "nonfinite-or-empty-aabb" -> "The Super Glue outline source could not build a valid camera-relative mask from the entity bounds.";
			case "glue-mask-quad-count-mismatch" -> "The Super Glue outline source rejected the mask because it did not contain exactly six quads.";
			case "glue-mask-vertex-count-mismatch" -> outcome == EntityBlockGeometryOutcome.RENDERED
				? "The Super Glue mask emitted an unexpected number of vertices. The committed geometry counts as rendered to avoid drawing it twice."
				: "The Super Glue mask failed its vertex count check because it emitted no vertices.";
			case "glue-render-setup-failed" -> "The Super Glue outline source failed to prepare the buffer before mask emission began.";
			case "glue-render-failed-before-vertices" -> "Super Glue mask emission failed before committing any vertices. Other sources remain eligible.";
			case "partial-glue-render-exception" -> "Super Glue mask emission failed after committing vertices. The partial mask counts as rendered to avoid drawing it twice.";
			case "glue-mask-emitted-zero-vertices" -> "The Super Glue mask emitted no vertices. Other sources remain eligible.";
			case "rendered-glue-aabb" -> "The Create outline source submitted the Super Glue bounding box mask to the shared buffer.";
			default -> "The Create outline source reported an unrecognized entity rendering outcome.";
		};
	}

	private String fullDetails(@Nullable Entity entity, String reason, String outcome, String backend, boolean scope, int vertexCount) {
		StringBuilder details = new StringBuilder()
			.append("sourceId=").append(CreateEntityOutlineAdapter.SOURCE_ID)
			.append("; reason=").append(reason)
			.append("; outcome=").append(outcome)
			.append("; backend=").append(backend)
			.append("; backendProbeState=").append(backendDescription.get())
			.append("; scope=").append(scope)
			.append("; vertexCount=").append(vertexCount);
		if (entity == null) return details.append("; entity=<null>").toString();
		// Rendering already supplies its outcome, scope and vertex count. Higher
		// disclosure does not authorize another live entity descriptor read.
		details.append("; class=").append(entity.getClass().getName())
			.append("; identity=").append(Integer.toHexString(System.identityHashCode(entity)));
		return details.toString();
	}

}
