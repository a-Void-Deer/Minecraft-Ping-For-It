package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;

/** Render-thread state for incompatible marker HUD meshes, one instance per batch context. */
@NotNullByDefault
final class MarkerHudBatchDiagnostics {
	static final @NotNull MarkerHudBatchDiagnostics MARKERS = new MarkerHudBatchDiagnostics();
	static final @NotNull MarkerHudBatchDiagnostics TRACKING = new MarkerHudBatchDiagnostics();
	private static final @NotNull String SITE = "marker-hud/combine";
	private static final @NotNull String SPLIT_CODE = "layout-split";
	private static final @NotNull String SPLIT_SENTENCE =
		"The marker HUD will submit these lane segments in separate batches because their vertex layouts differ.";
	private long observed;
	private long reported;

	private MarkerHudBatchDiagnostics() {}

	@NotNullByDefault
	enum Reason {
		NON_QUADS("non-quads",
			"The marker HUD will submit this mesh separately because its primitive mode is not quads."),
		INCOMPLETE_QUAD("incomplete-quad",
			"The marker HUD will submit this mesh separately because its vertex count does not form complete quads."),
		NON_CONSOLIDATING("non-consolidating",
			"The marker HUD will submit this mesh separately because its render type does not consolidate consecutive geometry."),
		INVALID_POSITION("invalid-position",
			"The marker HUD will submit this mesh separately because its vertex layout has no usable position."),
		BYTE_COUNT("byte-count",
			"The marker HUD will submit this mesh separately because its byte count does not match its vertex layout.");

		private final @NotNull String code;
		private final @NotNull String sentence;

		Reason(@NotNull String code, @NotNull String sentence) {
			this.code = code;
			this.sentence = sentence;
		}
	}

	@NotNullByDefault
	private enum Cause {
		NON_QUADS, INCOMPLETE_QUAD, NON_CONSOLIDATING, INVALID_POSITION,
		BYTE_COUNT_SHORT, BYTE_COUNT_LONG, BYTE_COUNT_MATCHED, LAYOUT_SPLIT;

		long bit() {
			return 1L << ordinal();
		}
	}

	void separate(@NotNull Reason reason, MeshData.@NotNull DrawState state, int actualBytes) {
		long bit = cause(reason, state, actualBytes).bit();
		observed |= bit;
		if (!Diagnostics.profile(DiagnosticSide.CLIENT).includes(LoggingProfile.DEEP) || (reported & bit) != 0) return;
		boolean success = Diagnostics.client().atDetailed().report(Level.DEBUG, SITE, reason.code, reason.sentence,
			() -> stateDetail(state) + "; " + lengthDetail(state, actualBytes), null);
		if (success) reported |= bit;
	}

	void split(MeshData.@NotNull DrawState previous, MeshData.@NotNull DrawState next, int nextIndex, int partCount) {
		long bit = Cause.LAYOUT_SPLIT.bit();
		observed |= bit;
		if (!Diagnostics.profile(DiagnosticSide.CLIENT).includes(LoggingProfile.DEEP) || (reported & bit) != 0) return;
		boolean success = Diagnostics.client().atDetailed().report(Level.DEBUG, SITE, SPLIT_CODE, SPLIT_SENTENCE,
			() -> splitDetail(previous, next, nextIndex, partCount), null);
		if (success) reported |= bit;
	}

	void endPass() {
		reported &= observed;
		observed = 0L;
	}

	private static @NotNull String stateDetail(MeshData.@NotNull DrawState state) {
		@NotNull VertexFormat format = state.format();
		@NotNull StringBuilder layout = new StringBuilder();
		for (@NotNull var element : format.getElements()) {
			if (layout.length() > 0) layout.append(',');
			layout.append(element.id()).append('@').append(format.getOffset(element));
		}
		return "mode=" + state.mode().name() + "; vertices=" + state.vertexCount()
			+ "; stride=" + format.getVertexSize() + "; mask=" + format.getElementsMask()
			+ "; layout=[" + layout + "]";
	}

	private static @NotNull String lengthDetail(MeshData.@NotNull DrawState state, int actualBytes) {
		long expectedBytes = (long)state.vertexCount() * state.format().getVertexSize();
		long delta = (long)actualBytes - expectedBytes;
		return "expectedBytes=" + expectedBytes + "; actualBytes=" + actualBytes + "; byteDelta=" + delta
			+ "; byteRelation=" + (delta < 0 ? "too-short" : delta > 0 ? "too-long" : "matched");
	}

	private static @NotNull String splitDetail(MeshData.@NotNull DrawState previous, MeshData.@NotNull DrawState next,
		int nextIndex, int partCount) {
		@NotNull VertexFormat previousFormat = previous.format();
		@NotNull VertexFormat nextFormat = next.format();
		boolean namesDiffer = !previousFormat.getElementAttributeNames().equals(nextFormat.getElementAttributeNames());
		return "nextIndex=" + nextIndex + "; partCount=" + partCount + "; attributeNamesDiffer=" + namesDiffer
			+ "; previous={" + stateDetail(previous) + "}; next={" + stateDetail(next) + "}";
	}

	private static @NotNull Cause cause(@NotNull Reason reason, MeshData.@NotNull DrawState state, int actualBytes) {
		return switch (reason) {
			case NON_QUADS -> Cause.NON_QUADS;
			case INCOMPLETE_QUAD -> Cause.INCOMPLETE_QUAD;
			case NON_CONSOLIDATING -> Cause.NON_CONSOLIDATING;
			case INVALID_POSITION -> Cause.INVALID_POSITION;
			case BYTE_COUNT -> byteCountCause(state, actualBytes);
		};
	}

	private static @NotNull Cause byteCountCause(MeshData.@NotNull DrawState state, int actualBytes) {
		long expectedBytes = (long)state.vertexCount() * state.format().getVertexSize();
		if (actualBytes < expectedBytes) return Cause.BYTE_COUNT_SHORT;
		if (actualBytes > expectedBytes) return Cause.BYTE_COUNT_LONG;
		return Cause.BYTE_COUNT_MATCHED;
	}
}
