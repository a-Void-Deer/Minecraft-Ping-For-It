package nx.pingwheel.common.client.spatial;

import java.util.Objects;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Absolute window callbacks to owned GUI deltas; no Minecraft or native callback dependency. */
public final class NativeSelectorInput {

	public interface Sink {
		void moveGui(double deltaX, double deltaY, long nowMillis);
		/** The signed part lost in Y conversion is for compensated pointer movement, not gesture input. */
		default void moveGui(double deltaX, double deltaY, double deltaYRoundoff, long nowMillis) {
			moveGui(deltaX, deltaY, nowMillis);
		}
		void scrollRows(double rows, long nowMillis);
		/** Discard motion derived from the previous pointer baseline, not wheel input or selection. */
		default void resetPointerInput() {}
	}

	/** A changed window, scale, focus or capture state invalidates the previous sample. */
	public record Frame(long window, int windowWidth, int windowHeight, int guiWidth, int guiHeight,
		boolean focused, boolean grabbed, boolean nativeOwned) {
		/** Compatibility for headless input callers that already supply owned capture. */
		public Frame(long window, int windowWidth, int windowHeight, int guiWidth, int guiHeight, boolean focused, boolean grabbed) {
			this(window, windowWidth, windowHeight, guiWidth, guiHeight, focused, grabbed, true);
		}
		public Frame {
			if (windowWidth <= 0 || windowHeight <= 0 || guiWidth <= 0 || guiHeight <= 0)
				throw new IllegalArgumentException("window and GUI dimensions must be positive");
		}
	}

	private final @NotNull Sink sink;
	private boolean owned;
	private @Nullable Frame frame;
	private boolean primed;
	private double lastX;
	private double lastY;

	public NativeSelectorInput(@NotNull Sink sink) { this.sink = Objects.requireNonNull(sink); }

	/** Call after open or any ownership/cursor warp; the first accepted position has zero travel. */
	public void open() { owned = true; rePrime(); }
	public void release() { owned = false; rePrime(); }
	public void rePrime() {
		primed = false;
		frame = null;
		sink.resetPointerInput();
	}
	public boolean ownsInput() { return owned; }

	/** Sample the settled native virtual coordinates so the first actual movement is not discarded. */
	public void prime(double x, double y, @NotNull Frame current) {
		rePrime();
		onMove(current.window(), x, y, current, 0);
	}

	/** Also call on focus/capture/resize changes when no mouse callback is delivered. */
	public void synchronize(@NotNull Frame current) {
		Objects.requireNonNull(current);
		if (current.equals(frame)) return;
		if (frame != null) rePrime();
		frame = current;
	}

	/** Return true only for the current window while input is actually owned. */
	public boolean onMove(long window, double x, double y, @NotNull Frame current, long nowMillis) {
		synchronize(current);
		if (!owned || window != current.window() || !current.focused() || current.grabbed() || !current.nativeOwned()) return false;
		if (!Double.isFinite(x) || !Double.isFinite(y)) { rePrime(); return true; }
		if (!primed) { lastX = x; lastY = y; primed = true; return true; }
		double dx = (x - lastX) * current.guiWidth() / current.windowWidth();
		double nativeDy = y - lastY;
		double numerator = nativeDy * current.guiHeight();
		double dy = numerator / current.windowHeight();
		lastX = x; lastY = y;
		if (dx != 0.0 || dy != 0.0) {
			// Recover both the product and division remainders in GUI units without changing the raw delta.
			double roundoff = (Math.fma(nativeDy, current.guiHeight(), -numerator)
				+ Math.fma(-dy, current.windowHeight(), numerator)) / current.windowHeight();
			sink.moveGui(dx, dy, roundoff, nowMillis);
		}
		return true;
	}

	/** Native positive-up vertical units become positive-down rows exactly once, only when owned. */
	public boolean onScroll(long window, double horizontal, double vertical, @NotNull Frame current, long nowMillis) {
		synchronize(current);
		if (!owned || window != current.window() || !current.focused() || current.grabbed() || !current.nativeOwned()) return false;
		if (Double.isFinite(vertical) && vertical != 0.0) sink.scrollRows(-vertical, nowMillis);
		return true;
	}
}
