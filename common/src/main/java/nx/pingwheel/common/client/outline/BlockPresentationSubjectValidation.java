package nx.pingwheel.common.client.outline;

import java.util.Objects;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Validation shared by the model and late native-shape presentation passes.
 *
 * <p>{@link ClientLevel#getBlockState(net.minecraft.core.BlockPos)} reads the
 * client chunk cache; it does not synchronously request or load a server
 * chunk. The explicit {@link ClientLevel#hasChunkAt} guard remains important
 * because both render passes must skip an unloaded subject without querying
 * it. Resolver neighbor reads therefore remain loader-neutral and do not need
 * a widened context API.</p>
 */
final class BlockPresentationSubjectValidation {
	private static final DiagnosticChannel READ_FAILURES = DiagnosticChannel.interval(
		"block-outline/subject-state", java.time.Duration.ofSeconds(10));

	private BlockPresentationSubjectValidation() {}

	/** Returns false for an unloaded subject or a live block-type replacement. */
	static boolean isLoadedAndCurrent(ClientLevel level, BlockRenderSubject subject,
		@Nullable BlockOutlineDiagnostics.Subject trace, boolean model) {
		Objects.requireNonNull(level, "level");
		Objects.requireNonNull(subject, "subject");

		try {
			if (!level.hasChunkAt(subject.blockPos())) {
				if (trace != null) trace.skip("subject-chunk-unloaded", model);
				return false;
			}
			boolean current = hasExpectedRegistryId(subject, level.getBlockState(subject.blockPos()));
			if (!current && trace != null) trace.skip("subject-registry-mismatch", model);
			return current;
		} catch (RuntimeException | LinkageError failure) {
			readFailed(subject, trace, model, false, failure);
			return false;
		}
	}

	static void readFailed(BlockRenderSubject subject, @Nullable BlockOutlineDiagnostics.Subject trace,
		boolean model, boolean external, Throwable failure) {
		if (trace != null) trace.skip("subject-read-failed", model);
		Diagnostics.client().atNormal().rateLimited(READ_FAILURES).report(Level.WARN,
			"block-outline/subject-state", model ? "model-skipped" : "fallback-skipped",
			"The renderer could not validate the live block state and skipped this subject in the current pass.",
			() -> "external=" + external + "; subject=" + subject.subjectId() + "; position=" + subject.blockPos(), failure);
	}

	/** Checks the registry id of a live state against the frozen subject identity. */
	static boolean hasExpectedRegistryId(BlockRenderSubject subject, BlockState liveState) {
		Objects.requireNonNull(subject, "subject");
		Objects.requireNonNull(liveState, "liveState");

		var actualRegistryKey = BuiltInRegistries.BLOCK.getKey(liveState.getBlock());
		return actualRegistryKey != null
			&& subject.expectedBlockRegistryId().equals(actualRegistryKey.toString());
	}
}
