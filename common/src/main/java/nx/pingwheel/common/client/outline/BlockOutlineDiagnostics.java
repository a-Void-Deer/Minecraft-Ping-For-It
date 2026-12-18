package nx.pingwheel.common.client.outline;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import nx.pingwheel.common.config.EntityBlockRenderMode;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.marker.TargetKey;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Render-thread evidence, independent of success keys. Only detached facts survive a frame. */
@NotNullByDefault
public final class BlockOutlineDiagnostics {
	// Keep a stable prefix rather than evicting and re-reporting a large selection every frame.
	static final int MAX_TARGETS = 256;
	private static final int MAX_SUBJECTS = 64;
	private static final int MAX_SOURCES = 16;

	@NotNullByDefault
	public enum Models { NOT_OBSERVED, PIPELINE_UNAVAILABLE, NO_LEVEL, ENTERED }
	@NotNullByDefault
	public enum Late { NOT_APPLICABLE, NOT_OBSERVED, NO_FRAME, NO_LEVEL, NO_SELECTION, NO_CONTRIBUTION, COMPLETE, ABORTED }
	@NotNullByDefault
	private enum Post {
		NOT_APPLICABLE, NOT_OBSERVED, RESET, FAILED, PROCESSED, PROCESSED_BIND_FAILED;

		boolean completed() { return this == PROCESSED || this == PROCESSED_BIND_FAILED; }

		String describe() {
			return switch (this) {
				case NOT_APPLICABLE -> "";
				case NOT_OBSERVED -> "; post=not-observed";
				case RESET -> "; reset=missing-post-chain";
				case FAILED -> "; post=failed";
				case PROCESSED -> "; post=processed";
				case PROCESSED_BIND_FAILED -> "; post=processed; bind=failed";
			};
		}
	}
	@NotNullByDefault
	public enum Failure {
		PREPARE("prepare"), MODEL("model-pass"), POST_PROCESS("post-process"), POST_BIND("bind-write"),
		LATE_DRAW("late-draw"), END_BATCH("end-batch"), RESTORE("restore-frame");

		private final String code;
		Failure(String code) { this.code = code; }
	}

	private final Map<TargetKey, Target> selected = new LinkedHashMap<>();
	private Map<Key, Result> previous = new HashMap<>();
	private boolean tracking;
	private int omittedTargets;
	private int previousOmitted;
	private Models models = Models.NOT_OBSERVED;
	private Post post = Post.NOT_OBSERVED;
	private boolean submitted;
	private Failure lateStage = Failure.LATE_DRAW;

	BlockOutlineDiagnostics() {}

	void beginFrame() {
		finish(Late.NOT_OBSERVED);
		models = Models.NOT_OBSERVED;
		omittedTargets = 0;
		post = Post.NOT_OBSERVED;
		submitted = false;
		lateStage = Failure.LATE_DRAW;
		tracking = Diagnostics.client().atDetailed().isEnabled(Level.DEBUG);
	}

	void clear() {
		tracking = false;
		previousOmitted = 0;
		selected.clear();
		previous.clear();
	}

	@Nullable Target select(BlockOutlineSpec spec) {
		return tracking ? select(spec.blockKey(), spec.markerId().value(), spec.targetTypeId()) : null;
	}

	@Nullable Target select(ExternalBlockOutlineSpec spec) {
		return tracking ? select(spec.blockKey(), spec.markerId().value(), spec.targetTypeId()) : null;
	}

	private @Nullable Target select(TargetKey key, long marker, String type) {
		if (selected.size() >= MAX_TARGETS) {
			omittedTargets++;
			return null;
		}
		Target target = new Target(marker, type);
		selected.put(key, target);
		return target;
	}

	@Nullable Target target(TargetKey key) {
		return tracking ? selected.get(key) : null;
	}

	public void models(Models stage) { if (tracking) models = stage; }
	public void processed() { if (tracking) post = Post.PROCESSED; }
	void resetSuccesses() { if (tracking) post = Post.RESET; }

	/** The chain can finish even if restoring the main render target subsequently fails. */
	public void runPostProcess(Runnable process, Runnable bindWrite) {
		Failure stage = Failure.POST_PROCESS;
		try {
			process.run();
			processed();
			stage = Failure.POST_BIND;
			bindWrite.run();
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			failed(stage, failure);
			throw failure;
		}
	}

	/** One caller-owned custom batch. A failed flush must never be reported as a submission. */
	public void submit(Runnable endBatch) {
		lateStage = Failure.END_BATCH;
		endBatch.run();
		lateStage = Failure.RESTORE;
		if (tracking) submitted = true;
	}

	/** The outer boundary includes the captured transform's restoration, not the host world render. */
	public void runLate(Runnable draw) {
		try {
			draw.run();
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			failed(lateStage, failure);
			throw failure;
		}
		finish(Late.COMPLETE);
	}

	/** Called only by the escaping mod-owned boundary, never by a forwarding layer. */
	public void failed(Failure stage, Throwable failure) {
		boolean postFailure = stage == Failure.POST_PROCESS || stage == Failure.POST_BIND;
		if (tracking && postFailure) post = stage == Failure.POST_PROCESS ? Post.FAILED : Post.PROCESSED_BIND_FAILED;
		String site = postFailure ? "outline/post-process" : "block-outline/aborted";
		Diagnostics.client().atNormal().report(Level.ERROR, site, stage.code,
			stage == Failure.POST_BIND
				? "Outline processing finished, but rebinding the main render target failed. The original failure is propagating."
				: "The outline render step could not finish safely. The original failure is propagating to the caller.",
			() -> "stage=" + stage + "; trackedTargets=" + selected.size(), failure);
		finish(switch (stage) {
			case PREPARE, MODEL, POST_PROCESS, POST_BIND -> Late.NOT_OBSERVED;
			case LATE_DRAW, END_BATCH, RESTORE -> Late.ABORTED;
		});
	}

	public void finish(Late late) {
		if (!tracking) return;
		tracking = false;
		if (omittedTargets != previousOmitted && Diagnostics.client().atDetailed().report(Level.DEBUG,
			"block-outline/selection", omittedTargets == 0 ? "recovered" : "limited",
			omittedTargets == 0 ? "All selected block targets fit in the outline diagnostic history again."
				: "The outline diagnostic history is full. Rendering continues for the remaining targets without detailed tracking.",
			() -> "omittedTargets=" + omittedTargets, null)) previousOmitted = omittedTargets;
		if (selected.isEmpty()) {
			previous.clear();
			return;
		}
		Map<Key, Result> next = new HashMap<>();
		selected.forEach((key, target) -> {
			if (target.subjects.isEmpty()) {
				report(next, new Key(key, null), target, late, null);
			} else {
				target.subjects.forEach((id, subject) -> report(next, new Key(key, id), target, late, subject));
			}
		});
		previous = next;
		selected.clear();
	}

	private void report(Map<Key, Result> next, Key key, Target target, Late late, @Nullable Subject subject) {
		boolean success = subject != null && subject.success;
		boolean emitted = subject != null && subject.emitted;
		// Only a reset makes a model-success subject participate in the late shape pass.
		// A sibling's failed batch must not change this subject's model outcome or history.
		Post subjectPost = success ? post : Post.NOT_APPLICABLE;
		Late subjectLate = success && subjectPost != Post.RESET ? Late.NOT_APPLICABLE : late;
		if (!emitted && (subjectLate == Late.COMPLETE || (subjectLate == Late.ABORTED && lateStage != Failure.LATE_DRAW))) {
			// An empty subject did not participate in the batch, regardless of its eventual return.
			subjectLate = Late.NO_CONTRIBUTION;
		}
		Result result = new Result(target.marker, target.type, target.resolution, target.omitted,
			models, subjectPost, subjectLate, emitted && submitted,
			subject == null ? null : subject.snapshot());
		@Nullable Result last = previous.get(key);
		if (last == null && subject != null) last = previous.get(new Key(key.target, null));
		if (result.equals(last)) {
			next.put(key, last);
			return;
		}
		boolean admitted = Diagnostics.client().atDetailed().report(Level.DEBUG, "block-outline/result",
			last == null ? "first" : result.recoveredFrom(last) ? "recovered" : "changed",
			subject == null ? "The renderer obtained no subject for this selected block, so no outline geometry was attempted."
				: result.submitted ? "The renderer emitted native shape edges and the custom outline batch returned normally."
				: subjectPost.completed() ? "The outline effect processed this subject's model coverage without native fallback."
				: "The block subject has no confirmed model post-processing or native edge submission.",
			() -> result.describe(key), null);
		if (admitted) next.put(key, result);
		else if (last != null) next.put(key, last);
	}

	@NotNullByDefault
	static final class Target {
		private final long marker;
		private final String type;
		private final Map<String, Subject> subjects = new LinkedHashMap<>();
		String resolution = "not-resolved";
		private int omitted;

		Target(long marker, String type) { this.marker = marker; this.type = type; }

		void resolved(BlockPresentation presentation) {
			if (presentation.isEmpty()) {
				if (resolution.equals("not-resolved")) resolution = "empty-presentation";
				return;
			}
			resolution = "resolved";
			for (BlockRenderSubject subject : presentation.renderSubjects()) {
				if (subjects.size() == MAX_SUBJECTS) break;
				subjects.put(subject.subjectId(), new Subject(subject));
			}
			omitted = presentation.renderSubjects().size() - subjects.size();
		}

		@Nullable Subject subject(BlockRenderSubject subject) { return subjects.get(subject.subjectId()); }

		void skip(String reason, boolean model) {
			for (Subject subject : subjects.values()) subject.skip(reason, model);
		}
	}

	@NotNullByDefault
	static final class Subject {
		private final String type;
		private final String registry;
		private final BlockPresentationRelation relation;
		private final Position position;
		private final List<Source> sources = new ArrayList<>();
		private int omitted;
		String model = "not-attempted";
		String shape = "not-attempted";
		boolean success;
		boolean emitted;
		int adapterProbeFailures;
		@Nullable EntityBlockRenderMode mode;
		@Nullable String sourceReason;

		Subject(BlockRenderSubject subject) {
			type = subject.renderTargetTypeId();
			registry = subject.expectedBlockRegistryId();
			relation = subject.relation();
			var pos = subject.blockPos();
			position = new Position(pos.getX(), pos.getY(), pos.getZ());
		}

		void skip(String reason, boolean modelPass) {
			if (modelPass) model = reason;
			else shape = reason;
		}

		void source(String id, EntityBlockGeometryOutcome outcome) {
			if (sources.size() < MAX_SOURCES) sources.add(new Source(id, outcome, sourceReason));
			else omitted++;
			sourceReason = null;
		}

		private Facts snapshot() {
			return new Facts(type, registry, relation, position, model, mode, adapterProbeFailures, List.copyOf(sources), omitted,
				success, emitted ? "edges-emitted" : shape);
		}
	}

	@NotNullByDefault
	private record Key(TargetKey target, @Nullable String subject) {}
	@NotNullByDefault
	private record Position(int x, int y, int z) {}
	@NotNullByDefault
	private record Source(String id, EntityBlockGeometryOutcome outcome, @Nullable String reason) {
		@Override public String toString() { return id + ":" + outcome + (reason == null ? "" : "(" + reason + ")"); }
	}
	@NotNullByDefault
	private record Facts(String type, String registry, BlockPresentationRelation relation, Position position,
		String model, @Nullable EntityBlockRenderMode mode, int adapterProbeFailures, @Unmodifiable List<Source> sources, int omitted,
		boolean success, String shape) {}
	@NotNullByDefault
	private record Result(long marker, String type, String resolution, int omitted, Models models, Post post,
		Late late, boolean submitted, @Nullable Facts facts) {
		private boolean recoveredFrom(Result last) {
			if (marker != last.marker || last.post.completed()) return false;
			return post.completed() || (submitted && !last.submitted);
		}

		String describe(Key key) {
			String route = key.target instanceof TargetKey.ExternalBlockKey ? "external" : "ordinary";
			String context = "marker=" + marker + "; route=" + route + "; target=" + key.target + "; type=" + type
				+ "; resolution=" + resolution + (omitted == 0 ? "" : "; omittedSubjects=" + omitted)
				+ "; models=" + models + "; late=" + late;
			if (facts == null) return context + "; shape=not-attempted";
			return context + "; subject=" + key.subject + "; relation=" + facts.relation
				+ "; position=" + facts.position.x + "," + facts.position.y + "," + facts.position.z
				+ "; registry=" + facts.registry + "; renderType=" + facts.type + "; model=" + facts.model
				+ (facts.mode == null ? "" : "; mode=" + facts.mode) + "; success=" + facts.success
				+ post.describe()
				+ "; shape=" + facts.shape + "; submitted=" + submitted
				+ (facts.adapterProbeFailures == 0 ? "" : "; adapterProbeFailures=" + facts.adapterProbeFailures)
				+ (facts.omitted == 0 ? "" : "; omittedSources=" + facts.omitted) + "; sources=" + facts.sources;
		}
	}
}
