package nx.pingwheel.common.client.outline;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;

/**
 * Dispatches the subjects of one resolved presentation for one frame.
 *
 * <p>This small render-loop seam owns the source-conditioned coverage decision
 * so it can be exercised without a client world. The caller owns live-state
 * validation, geometry routing, and exact fallback-success recording.</p>
 */
final class BlockPresentationSubjectDispatcher {

	@FunctionalInterface
	interface SubjectGeometryRenderer {
		boolean render(
			BlockRenderSubject subject,
			@Nullable BiConsumer<String, EntityBlockGeometryOutcome> outcomeObserver
		);
	}

	private BlockPresentationSubjectDispatcher() {}

	static void dispatch(
		BlockPresentation presentation,
		Predicate<BlockRenderSubject> isLiveAndCurrent,
		Consumer<BlockRenderSubject> recordSuccess,
		SubjectGeometryRenderer geometryRenderer
	) {
		dispatch(presentation, isLiveAndCurrent, recordSuccess, geometryRenderer, null);
	}

	static void dispatch(
		BlockPresentation presentation,
		Predicate<BlockRenderSubject> isLiveAndCurrent,
		Consumer<BlockRenderSubject> recordSuccess,
		SubjectGeometryRenderer geometryRenderer,
		@Nullable BlockOutlineDiagnostics.Target target
	) {
		Objects.requireNonNull(presentation, "presentation");
		Objects.requireNonNull(isLiveAndCurrent, "isLiveAndCurrent");
		Objects.requireNonNull(recordSuccess, "recordSuccess");
		Objects.requireNonNull(geometryRenderer, "geometryRenderer");

		@Nullable BlockPresentationCoverageTracker coverageTracker =
			BlockPresentationCoverageTracker.forPresentation(presentation);
		for (BlockRenderSubject subject : presentation.renderSubjects()) {
			if (!isLiveAndCurrent.test(subject)) {
				continue;
			}

			@Nullable var trace = target == null ? null : target.subject(subject);
			if (coverageTracker != null && coverageTracker.covers(subject.subjectId())) {
				recordSuccess.accept(subject);
				if (trace != null) {
					trace.model = "covered-by-owner-source";
					trace.success = true;
				}
				continue;
			}

			@Nullable BiConsumer<String, EntityBlockGeometryOutcome> outcomeObserver = coverageTracker == null
				? null
				: coverageTracker.outcomeObserverIfRequired(subject.subjectId());
			if (geometryRenderer.render(subject, outcomeObserver)) {
				recordSuccess.accept(subject);
				if (trace != null) trace.success = true;
			}
		}
	}
}
