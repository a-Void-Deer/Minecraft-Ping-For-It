package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import nx.pingwheel.common.client.spatial.SpatialController.ChoiceView;
import nx.pingwheel.common.client.spatial.SpatialController.DwellEnd;
import nx.pingwheel.common.client.spatial.SpatialController.DwellEndReason;
import nx.pingwheel.common.client.spatial.SpatialController.DwellFrame;
import nx.pingwheel.common.client.spatial.SpatialController.DwellRun;
import nx.pingwheel.common.client.spatial.SpatialController.MenuView;
import nx.pingwheel.common.client.spatial.SpatialController.Point;
import nx.pingwheel.common.client.spatial.SpatialController.Snapshot;
import nx.pingwheel.common.client.spatial.SpatialController.Viewport;
import nx.pingwheel.common.render.SpatialDwellArrow.Pose;
import nx.pingwheel.common.render.SpatialOverlayRenderer.ChromePaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.FramePainter;
import nx.pingwheel.common.render.SpatialOverlayRenderer.GuideLine;
import nx.pingwheel.common.render.SpatialOverlayRenderer.NodeLayout;
import nx.pingwheel.common.render.SpatialOverlayRenderer.NodePaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Session;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Style;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.render.SpatialOverlayTransitions.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class SpatialOverlayRendererDwellArrowTest {

	private static final Point ZERO = new Point(0, 0);
	private static final Viewport VIEW = new Viewport(320, 240, 0, 0);
	private static final Style MOTION = new Style(100, 100, 1, 1, 70, 1, false, false);
	private static final Style STILL = new Style(100, 100, 1, 1, 70, 1, false, true);
	private static final double EPS = 1.0e-6;

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test void acceleratesAlongTheDisplayedRayToTheActualScaledTitle() {
		var session = new Session();
		var view = new Viewport(320, 240, -11, 7);
		var origin = new Point(22, 9);
		var radial = radial("a", origin, new Point(122, 17));
		var run = new DwellRun(1, "root", "a", "details:inventory", 100, 400);
		frame(session, radial, view, MOTION, 0, DwellFrame.NONE);
		var a = frame(session, radial, view, MOTION, 200, active(run)).arrows.getFirst().pose();
		var b = frame(session, radial, view, MOTION, 300, active(run)).arrows.getFirst().pose();
		var c = frame(session, radial, view, MOTION, 400, active(run)).arrows.getFirst().pose();
		var last = frame(session, radial, view, MOTION, 500, active(run));
		var full = last.arrows.getFirst().pose();
		assertEquals(171, full.tailX(), EPS);
		assertEquals(136, full.tailY(), EPS);
		assertEquals(.08, (full.headY() - full.tailY()) / (full.headX() - full.tailX()), EPS,
			"use the real followed ray, not the branch's nominal sector bearing");
		assertEquals((float) last.focusX + last.focusLeft * (float) last.focusScale, full.headX(), EPS,
			"a wide title limits the shallow ray at its real left edge");
		assertEquals(length(full) / 16, length(a), EPS);
		assertEquals(length(full) / 4, length(b), EPS);
		assertEquals(length(full) * 9 / 16, length(c), EPS);
		assertTrue(length(b) - length(a) < length(c) - length(b));
		assertTrue(last.pointerHidden);
		assertTrue(session.paintedChoiceIds().contains("a"));
	}

	@Test void withdrawalFreezesLastPaintedPoseAndAlphaAtOriginalScreenLocationUntilTheEventDeadline() {
		var session = new Session();
		var radial = radial("a", ZERO, new Point(100, 0));
		var run = run(1, "a", 0);
		frame(session, radial, VIEW, MOTION, 0, active(run));
		var painted = frame(session, radial, VIEW, MOTION, 80, active(run)).arrows.getFirst();
		assertTrue(painted.alpha() > 0.0 && painted.alpha() < 1.0, "retain genuinely interpolated alpha");

		var changed = radial("b", new Point(19, 38), new Point(19, 148));
		var newView = new Viewport(400, 320, 40, -26);
		var canceled = frame(session, changed, newView, MOTION, 350, withdrawn(1, 100)).arrows.getFirst();
		assertEquals(painted.pose(), canceled.pose(), "pan, resize, focus and pointer cannot drag a detached arrow");
		double paintedAlpha = Math.round(painted.alpha() * 255.0) / 255.0;
		assertEquals(paintedAlpha * .5, canceled.alpha(), EPS, "fade from actual withdrawal and submitted alpha, not observation");
		var almostGone = frame(session, changed, newView, MOTION, 599, DwellFrame.NONE).arrows.getFirst();
		assertEquals(painted.pose(), almostGone.pose());
		assertEquals(paintedAlpha * .002, almostGone.alpha(), EPS);
		assertTrue(frame(session, changed, newView, MOTION, 600, DwellFrame.NONE).arrows.isEmpty());
	}

	@Test void episodeReceiptsPrecedeTheNewActiveRunAndOnlyPaintedWithdrawalsAccumulate() {
		var session = new Session();
		var a = radial("a", ZERO, new Point(95, 0));
		var b = radial("b", ZERO, new Point(0, 100));
		var first = frame(session, a, VIEW, STILL, 10, active(run(1, "a", 10))).arrows.getFirst();
		// B had no paint between A1 and A2. The receipt belongs to A1, not the current choice A2.
		var again = frame(session, a, VIEW, STILL, 40, new DwellFrame(run(3, "a", 30),
			new DwellEnd(1, 20, DwellEndReason.WITHDRAWN)));
		assertEquals(2, again.arrows.size());
		assertEquals(first.pose(), again.arrows.getFirst().pose());
		assertEquals(.96, again.arrows.getFirst().alpha(), EPS);
		assertEquals(1, again.arrows.getLast().alpha(), EPS);
		var restarted = frame(session, a, VIEW, STILL, 55, active(run(3, "a", 55)));
		assertEquals(2, restarted.arrows.size(), "same-episode restart does not create another tail");
		var both = frame(session, b, VIEW, STILL, 75, new DwellFrame(run(4, "b", 73),
			new DwellEnd(3, 66, DwellEndReason.WITHDRAWN)));
		assertEquals(3, both.arrows.size(), "two independently painted withdrawals can coexist with active paint");
		var entered = frame(session, b, VIEW, STILL, 90, new DwellFrame(null, new DwellEnd(4, 77, DwellEndReason.ENTERED)));
		assertEquals(2, entered.arrows.size(), "successful entry discards only its own active pose");
		var late = frame(session, b, VIEW, STILL, 600, withdrawn(2, 29));
		assertTrue(late.arrows.isEmpty(), "an unpainted run must not materialize at a later observation");
	}

	@Test void reducedMotionUsesOneShortPoseWithWingsThatStayAheadOfTheOrigin() {
		var session = new Session();
		var radial = radial("a", ZERO, new Point(120, 36));
		var run = run(1, "a", 10);
		var first = frame(session, radial, VIEW, STILL, 10, active(run)).arrows.getFirst();
		assertEquals(first, frame(session, radial, VIEW, STILL, 300, active(run)).arrows.getFirst());
		assertTrue(length(first.pose()) > 0 && length(first.pose()) < 60);
		var pose = first.pose();
		for (var stroke : SpatialOverlayRenderer.entryArrowStrokes(pose.tailX(), pose.tailY(), pose.headX(), pose.headY(),
			pose.wingLength(), SpatialDwellArrow.WING_DEGREES).subList(1, 3)) {
			assertTrue((stroke.x2() - pose.tailX()) * (pose.headX() - pose.tailX())
				+ (stroke.y2() - pose.tailY()) * (pose.headY() - pose.tailY()) > 0.0);
		}
		var fade = frame(session, radial, VIEW, STILL, 460, withdrawn(1, 335)).arrows.getFirst();
		assertEquals(first.pose(), fade.pose());
		assertEquals(.75, fade.alpha(), EPS);
	}

	@Test void failedFinishCannotPublishANewArrowOrReplaceTheLastSuccessfulGeometry() {
		var session = new Session();
		var radial = radial("a", ZERO, new Point(100, 0));
		var run = run(1, "a", 0);
		var failing = new Probe();
		failing.failFinish = true;
		assertThrows(IllegalStateException.class, () -> draw(session, radial, VIEW, STILL, 0, active(run), failing));
		assertTrue(session.paintedChoiceIds().isEmpty());
		assertTrue(frame(session, radial, VIEW, STILL, 2, withdrawn(1, 1)).arrows.isEmpty());

		var next = run(2, "a", 4);
		var prior = frame(session, radial, VIEW, STILL, 4, active(next)).arrows.getFirst();
		assertThrows(IllegalStateException.class, () -> draw(session, radial, new Viewport(320, 240, 16, 3),
			STILL, 8, active(next), failing));
		var canceled = frame(session, radial, VIEW, STILL, 12, withdrawn(2, 11)).arrows.getFirst();
		assertEquals(prior.pose(), canceled.pose());
	}

	@Test void ordinaryCloseClearsDwellChromeButKeepsNodeTailAndResetFencesNewHold() {
		var session = new Session();
		var radial = radial("a", ZERO, new Point(100, 0));
		frame(session, radial, VIEW, MOTION, 0, active(run(1, "a", 0)));
		frame(session, radial, VIEW, MOTION, 200, active(run(1, "a", 0)));
		var both = frame(session, radial, VIEW, MOTION, 250, new DwellFrame(run(2, "a", 210),
			new DwellEnd(1, 210, DwellEndReason.WITHDRAWN)));
		assertEquals(2, both.arrows.size());
		session.clearDwellArrows();
		var tail = frame(session, null, VIEW, MOTION, 270, DwellFrame.NONE);
		assertTrue(tail.arrows.isEmpty());
		assertTrue(tail.paintedNodes > 0 && session.isAnimating(), "ordinary node exits are unrelated to dwell history");
		frame(session, radial, VIEW, STILL, 300, active(run(1, "a", 300)));
		session.reset();
		assertFalse(session.isAnimating());
		assertTrue(frame(session, radial, VIEW, STILL, 320, withdrawn(1, 315)).arrows.isEmpty());
	}

	@Test void arrowCannotAcknowledgeAnUnpaintedTitleOrHideThePointer() {
		var session = new Session();
		var radial = radial("a", ZERO, new Point(100, 0));
		var run = run(1, "a", 0);
		var painter = new Probe();
		painter.rejectFocus = true;
		draw(session, radial, VIEW, STILL, 0, active(run), painter);
		assertFalse(painter.arrows.isEmpty());
		assertFalse(session.paintedChoiceIds().contains("a"));
		assertFalse(painter.pointerHidden);
	}

	@Test
	@SuppressWarnings("deprecation") // Exercise stock managed GuiGraphics queue ordering.
	void nativeActiveAndDetachedArrowsShareTheOrdinaryRunBelowTitles() throws ReflectiveOperationException {
		var session = new Session();
		var baseline = new Session();
		var a = radial("a", ZERO, new Point(100, 0));
		var b = radial("b", ZERO, new Point(0, 100));
		var font = new RecordingWheelGraphics.MarkerFont();
		draw(session, a, VIEW, STILL, 0, active(run(1, "a", 0)),
			SpatialOverlayRenderer.nativePainter(new RecordingWheelGraphics(), font));
		draw(baseline, a, VIEW, STILL, 0, DwellFrame.NONE,
			SpatialOverlayRenderer.nativePainter(new RecordingWheelGraphics(), font));
		var recorded = new RecordingWheelGraphics();
		var noArrows = new RecordingWheelGraphics();
		int caller = 0xCC124578;
		for (var graphics : List.of(recorded, noArrows)) {
			graphics.drawManaged(() -> {
				graphics.queueMarker(RecordingWheelGraphics.foreignType(), caller);
				var dwell = new DwellFrame(run(2, "b", 10), new DwellEnd(1, 10, DwellEndReason.WITHDRAWN));
				draw(graphics == recorded ? session : baseline, b, VIEW, STILL, 20, graphics == recorded ? dwell : DwellFrame.NONE,
					SpatialOverlayRenderer.nativePainter(graphics, font));
			});
		}
		@Unmodifiable List<RecordingWheelGraphics.Batch> batches = recorded.batches();
		assertEquals(noArrows.batches().size(), batches.size(), "no new hard flush for either arrow or either color");
		assertEquals(caller, batches.getFirst().vertices().getFirst().argb());
		@Unmodifiable List<RecordingWheelGraphics.Batch> arrowRuns = batches.stream().filter(batch -> batch.vertices().stream().anyMatch(v ->
			v.argb() == SpatialOverlayRenderer.DIVIDER_EDGE_COLOR || v.argb() == 0xFA101010)).toList();
		assertEquals(1, arrowRuns.size());
		@Unmodifiable List<RecordingWheelGraphics.Vertex> vertices = arrowRuns.getFirst().vertices();
		assertTrue(vertices.stream().anyMatch(v -> v.argb() == 0xFA101010 && v.x() > 167));
		assertTrue(vertices.stream().anyMatch(v -> v.argb() == SpatialOverlayRenderer.DIVIDER_EDGE_COLOR && v.y() > 127));
		assertTrue(batches.subList(batches.indexOf(arrowRuns.getFirst()) + 1, batches.size()).stream()
			.anyMatch(batch -> batch.type() == RecordingWheelGraphics.foreignType()), "text follows arrows");
	}

	private static double length(Pose pose) { return Math.hypot(pose.headX() - pose.tailX(), pose.headY() - pose.tailY()); }
	private static DwellRun run(long episode, String choice, long at) { return new DwellRun(episode, "root", choice, "child", at, 400); }
	private static DwellFrame active(DwellRun run) { return new DwellFrame(run, null); }
	private static DwellFrame withdrawn(long episode, long at) {
		return new DwellFrame(null, new DwellEnd(episode, at, DwellEndReason.WITHDRAWN));
	}

	private static Snapshot radial(String focus, Point origin, Point pointer) {
		@Unmodifiable List<ChoiceView> choices = List.of(
			new ChoiceView("a", "Wide branch A", null, false, false, false, true, focus.equals("a"), 45, 180, null),
			new ChoiceView("b", "B", null, false, false, false, true, focus.equals("b"), 225, 180, null));
		return new Snapshot(true, pointer, List.of(), focus, List.of(new MenuView("root", origin, ZERO, focus, choices)), 0, 0, true);
	}

	private static Probe frame(Session session, @Nullable Snapshot radial, Viewport view, Style style, long now, DwellFrame dwell) {
		var probe = new Probe();
		draw(session, radial, view, style, now, dwell, probe);
		return probe;
	}

	private static void draw(Session session, @Nullable Snapshot radial, Viewport view, Style style, long now,
		DwellFrame dwell, FramePainter painter) {
		session.drawFrame(radial, null, choice -> Component.literal(choice.label()), null, style,
			TimeUnit.MILLISECONDS.toNanos(now), view, view.width(), view.height(), painter, dwell);
	}

	@NotNullByDefault private record Arrow(Pose pose, double alpha) {}

	@NotNullByDefault private static final class Probe implements FramePainter {
		private final StringSplitter widths = new StringSplitter((code, style) -> 6);
		private final List<Arrow> arrows = new ArrayList<>();
		private boolean failFinish, rejectFocus, pointerHidden;
		private double focusX, focusScale;
		private int focusLeft, paintedNodes;

		@Override public int lineHeight() { return 9; }
		@Override public int width(FormattedText text) { return (int) widths.stringWidth(text); }
		@Override public StringSplitter splitter() { return widths; }
		@Override public void connector(GuideLine line, double alpha) {}
		@Override public void finish() { if (failFinish) throw new IllegalStateException("submission failed"); }
		@Override public int entryArrow(Pose pose, double alpha, double width, double height) {
			arrows.add(new Arrow(pose, alpha));
			return WheelOpacity.alphaChannel(255 * alpha);
		}
		@Override public boolean paint(State<VisualKey, Paint> state, @Nullable NodeLayout layout, Style style) {
			if (state.data() instanceof ChromePaint chrome) pointerHidden = chrome.pointerHidden();
			if (state.data() instanceof NodePaint node) {
				if (node.selected() && state.present() && layout != null) {
					if (rejectFocus) return false;
					focusX = state.x(); focusScale = state.scale(); focusLeft = layout.left();
				}
				paintedNodes++;
			}
			return true;
		}
	}
}
