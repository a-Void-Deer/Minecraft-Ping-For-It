package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;

import nx.pingwheel.common.client.spatial.SpatialController.DwellEnd;
import nx.pingwheel.common.client.spatial.SpatialController.DwellEndReason;
import nx.pingwheel.common.client.spatial.SpatialController.DwellFrame;
import nx.pingwheel.common.client.spatial.SpatialController.DwellRun;
import nx.pingwheel.common.render.SpatialOverlayRenderer.NodeLayout;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Per-hold paint history; detached arrows deliberately stay in absolute GUI coordinates. */
@NotNullByDefault
final class SpatialDwellArrow {

	private static final long FADE_MILLIS = 500L;
	private static final double SHORT_LENGTH = 12.0;
	private static final double WING_LENGTH = 5.0;
	static final double WING_DEGREES = 35.0;

	@NotNullByDefault
	record Pose(double tailX, double tailY, double headX, double headY, double wingLength, double alpha,
		boolean insideTitle) {}
	@NotNullByDefault
	record TitleOwner(String menuId, String choiceId) {}
	@NotNullByDefault
	record Afterimage(Pose pose, double alpha, @Nullable TitleOwner title) {}
	@NotNullByDefault
	private record Painted(long episode, Pose pose, int alpha, @Nullable TitleOwner title) {}
	@NotNullByDefault
	private record Fade(Painted arrow, long atMillis) {}

	private final List<Fade> fades = new ArrayList<>();
	private @Nullable Painted lastPainted;
	private long revision;

	void clear() {
		lastPainted = null;
		fades.clear();
		revision++;
	}

	/** A precise episode receipt can only detach the last pose actually painted for that episode. */
	long begin(DwellFrame frame, long nowMillis) {
		@Nullable DwellEnd ended = frame.ended();
		if (lastPainted != null && ended != null && ended.episode() == lastPainted.episode()) {
			if (ended.reason() == DwellEndReason.WITHDRAWN && nowMillis - ended.atMillis() < FADE_MILLIS) {
				fades.add(new Fade(lastPainted, ended.atMillis()));
			}
			lastPainted = null;
		}
		@Nullable DwellRun active = frame.active();
		if (lastPainted != null && (active == null || active.episode() != lastPainted.episode())) lastPainted = null;
		fades.removeIf(fade -> nowMillis - fade.atMillis() >= FADE_MILLIS);
		return revision;
	}

	void commit(long frameRevision, long episode, Pose pose, int submittedAlpha, @Nullable TitleOwner title) {
		if (frameRevision == revision) lastPainted = new Painted(episode, pose, submittedAlpha, title);
	}

	@Unmodifiable List<Afterimage> afterimages(long nowMillis) {
		if (fades.isEmpty()) return List.of();
		return fades.stream().map(fade -> {
			double remaining = 1.0 - Math.clamp((double) (nowMillis - fade.atMillis()) / FADE_MILLIS, 0.0, 1.0);
			return new Afterimage(fade.arrow().pose(), fade.arrow().alpha() / 255.0 * remaining, fade.arrow().title());
		}).toList();
	}

	/** Use the actual title's near edge, or its center if the origin is already on the title. */
	static @Nullable Pose plan(DwellRun run, long nowMillis, boolean reduceMotion, double alpha,
		double tailX, double tailY, double nodeX, double nodeY, double scale, NodeLayout layout) {
		double dx = nodeX - tailX, dy = nodeY - tailY;
		double distance = Math.hypot(dx, dy);
		if (!(alpha > 0.0) || !(distance > 0.0)) return null;
		double ux = dx / distance, uy = dy / distance;
		// Use the same float translation and scale the painter sends to PoseStack.
		float x = (float) nodeX, y = (float) nodeY, s = (float) scale;
		double nearX = ux == 0.0 ? Double.NEGATIVE_INFINITY
			: (x + (ux > 0.0 ? layout.left() : layout.right()) * s - tailX) / ux;
		double nearY = uy == 0.0 ? Double.NEGATIVE_INFINITY
			: (y + (uy > 0.0 ? layout.top() : layout.bottom()) * s - tailY) / uy;
		double near = Math.max(nearX, nearY);
		boolean insideTitle = near <= 0.0;
		double extent = insideTitle ? distance : near;
		double t = run.durationMillis() <= 0L ? 1.0
			: Math.clamp((double) (nowMillis - run.startedAtMillis()) / run.durationMillis(), 0.0, 1.0);
		double length = reduceMotion ? Math.min(SHORT_LENGTH, extent) : extent * t * t;
		if (!(length > 0.0)) return null;
		// Scale the wings on a short shaft so neither projects back past its origin.
		return new Pose(tailX, tailY, tailX + ux * length, tailY + uy * length,
			Math.min(WING_LENGTH, length / 2.0), alpha, insideTitle);
	}
}
