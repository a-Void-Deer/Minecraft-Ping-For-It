package nx.pingwheel.common.client.spatial;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Objects;
import java.util.Optional;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Owned virtual deltas or sampled system cursor positions, with no Minecraft or GLFW dependency. */
public final class NativeSelectorInput {

	public interface Sink {
		void moveGui(double deltaX, double deltaY, long nowMillis);
		/** A continuous pointer run can use the original endpoints. Gestures still see the individual GUI deltas. */
		default void moveGui(double deltaX, double deltaY, @Nullable VerticalMotion vertical, long nowMillis) {
			moveGui(deltaX, deltaY, nowMillis);
		}
		void scrollRows(double rows, long nowMillis);
		/** Discard motion derived from the previous pointer baseline, not wheel input or selection. */
		default void resetPointerInput() {}
		/** Initial capture can reset native coordinates several times before the first owned position. */
		default void beginPointerInput() { resetPointerInput(); }
		/** Motion can leave the window during a drag without a separate cursor-leave callback. */
		default void pauseSystemCursor() {}
	}

	public record VerticalMotion(double previous, double current, @NotNull Frame frame) {
		double guiFrom(double start) { return (current - start) * frame.guiHeight() / frame.windowHeight(); }

		/** Signed GUI travel with window height as the denominator, including any raw wheel-lock adjustment. */
		@NotNull BigDecimal guiNumerator(double start, @NotNull BigDecimal adjustment) {
			return new BigDecimal(current).subtract(new BigDecimal(start)).multiply(BigDecimal.valueOf(frame.guiHeight()))
				.add(adjustment);
		}

		double scaledGuiFrom(double start, @NotNull BigDecimal adjustment, @NotNull BigDecimal sensitivity) {
			if (adjustment.signum() == 0 && sensitivity.equals(BigDecimal.ONE)) return guiFrom(start);
			// Preserve the native double and the held decimal. Rounding to GUI thirds before applying
			// sensitivity can put an exact row edge one representable position too high.
			double travel = guiNumerator(start, adjustment).multiply(sensitivity)
				.divide(BigDecimal.valueOf(frame.windowHeight()), MathContext.DECIMAL128).doubleValue();
			return Math.clamp(travel, -Double.MAX_VALUE, Double.MAX_VALUE);
		}
	}

	/** A changed window, scale, focus or capture state invalidates the previous sample. */
	public record Frame(long window, int windowWidth, int windowHeight, int guiWidth, int guiHeight,
		float projectionWidth, float projectionHeight, boolean focused, boolean grabbed, boolean nativeOwned) {
		/** Headless callers without a framebuffer use the layout as the projection. */
		public Frame(long window, int windowWidth, int windowHeight, int guiWidth, int guiHeight,
			boolean focused, boolean grabbed, boolean nativeOwned) {
			this(window, windowWidth, windowHeight, guiWidth, guiHeight, guiWidth, guiHeight, focused, grabbed, nativeOwned);
		}
		/** Compatibility for headless input callers that already supply owned capture. */
		public Frame(long window, int windowWidth, int windowHeight, int guiWidth, int guiHeight, boolean focused, boolean grabbed) {
			this(window, windowWidth, windowHeight, guiWidth, guiHeight, focused, grabbed, true);
		}
		public Frame {
			if (!validDimensions(windowWidth, windowHeight, guiWidth, guiHeight, projectionWidth, projectionHeight))
				throw new IllegalArgumentException("window, GUI and projection dimensions must be finite and positive");
		}
		/** GameRenderer's HUD ortho uses float extents, not the ceiled GUI layout dimensions. */
		public static @NotNull Optional<@NotNull Frame> fromDisplay(long window, int windowWidth, int windowHeight,
			int guiWidth, int guiHeight, int framebufferWidth, int framebufferHeight, double guiScale,
			boolean focused, boolean grabbed, boolean nativeOwned) {
			if (!Double.isFinite(guiScale) || guiScale <= 0) return Optional.empty();
			float width = (float) (framebufferWidth / guiScale);
			float height = (float) (framebufferHeight / guiScale);
			if (!validDimensions(windowWidth, windowHeight, guiWidth, guiHeight, width, height)) return Optional.empty();
			return Optional.of(new Frame(window, windowWidth, windowHeight, guiWidth, guiHeight, width, height,
				focused, grabbed, nativeOwned));
		}
		private static boolean validDimensions(int windowWidth, int windowHeight, int guiWidth, int guiHeight,
			float projectionWidth, float projectionHeight) {
			return windowWidth > 0 && windowHeight > 0 && guiWidth > 0 && guiHeight > 0
				&& projectionWidth > 0 && Float.isFinite(projectionWidth) && projectionHeight > 0 && Float.isFinite(projectionHeight);
		}
		/** The native-to-HUD transform can change even when the ceiled layout size stays the same. */
		public boolean sameCursorProjection(@Nullable Frame other) {
			return other != null && window == other.window && windowWidth == other.windowWidth && windowHeight == other.windowHeight
				&& projectionWidth == other.projectionWidth && projectionHeight == other.projectionHeight;
		}
	}
	/** A fresh native query in window units. Some platforms cache an old position until the next move. */
	public record CursorRead(double x, double y, boolean hovered, boolean requiresMove) {}
	/** GUI position and physical movement evidence since the previous sample. */
	public record CursorSample(double guiX, double guiY, boolean movedX, boolean movedY) {}

	private final @NotNull Sink sink;
	private boolean owned;
	private boolean systemCursor;
	private long outsideWindow;
	private boolean receivedMove;
	private boolean movedX;
	private boolean movedY;
	private @Nullable Frame frame;
	private boolean primed;
	private double lastX;
	private double lastY;

	public NativeSelectorInput(@NotNull Sink sink) { this.sink = Objects.requireNonNull(sink); }

	/** Call after open or any ownership/cursor warp; the first accepted position has zero travel. */
	public void open() { open(false); }
	public void open(boolean systemCursor) {
		owned = true;
		this.systemCursor = systemCursor;
		outsideWindow = 0;
		rePrime();
	}
	public void release() { owned = false; systemCursor = false; rePrime(); }
	public void rePrime() {
		boolean initial = owned && !primed;
		resetPosition();
		frame = null;
		if (initial) sink.beginPointerInput();
		else sink.resetPointerInput();
	}
	private void resetPosition() {
		primed = receivedMove = false;
		discardSystemCursorMotion();
	}
	/** A display notification alone invalidates pending travel, not the last in-window Wayland move. */
	public void discardSystemCursorMotion() { movedX = movedY = false; }
	public boolean ownsInput() { return owned; }

	/** Sample the settled native virtual coordinates so the first actual movement is not discarded. */
	public void prime(double x, double y, @NotNull Frame current) {
		rePrime();
		// A warp or a position read after switching modes is not a GLFW move callback.
		if (systemCursor) synchronize(current);
		else onMove(current.window(), x, y, current, 0);
	}

	/** Also call on focus/capture/resize changes when no mouse callback is delivered. */
	public void synchronize(@NotNull Frame current) {
		Objects.requireNonNull(current);
		if (current.equals(frame)) return;
		if (frame != null) {
			// A resize changes the conversion, not the freshness of an in-window Wayland position.
			boolean stillPresent = receivedMove && current.window() == frame.window() && accepts(current);
			rePrime();
			receivedMove = stillPresent;
		}
		frame = current;
	}
	private boolean accepts(@NotNull Frame current) {
		return owned && current.focused() && !current.grabbed() && current.nativeOwned();
	}

	/** Even an exit and return between two polls break the previous run of physical movement. */
	public void onCursorBoundary(long window, boolean entered) {
		if (!owned || !systemCursor || window == 0 || frame != null && frame.window() != window) return;
		outsideWindow = entered ? 0 : window;
		resetPosition();
		if (!entered) sink.pauseSystemCursor();
	}

	private boolean insideWindow(double x, double y, @NotNull Frame current) {
		// Frame validates both sizes. Check half-open native bounds before GUI scaling, never clamp a miss.
		return current.window() != 0 && current.window() != outsideWindow
			&& Double.isFinite(x) && x >= 0 && x < current.windowWidth()
			&& Double.isFinite(y) && y >= 0 && y < current.windowHeight();
	}

	/** Polling owns the absolute hit position. Only callbacks can supply evidence of physical movement. */
	public @Nullable CursorSample sampleSystemCursor(@NotNull Frame current, @Nullable CursorRead read) {
		if (!owned || !systemCursor) return null;
		synchronize(current);
		if (!accepts(current) || read == null || !read.hovered() || !insideWindow(read.x(), read.y(), current)) {
			resetPosition();
			return null;
		}
		if (read.requiresMove() && !receivedMove) return null;
		// A delayed mode/warp callback can disagree with an unchanged physical position. Require
		// callback evidence and actual displacement from the last valid poll on the same axis.
		@NotNull CursorSample sample = new CursorSample(read.x() * current.projectionWidth() / current.windowWidth(),
			read.y() * current.projectionHeight() / current.windowHeight(), movedX && read.x() != lastX, movedY && read.y() != lastY);
		lastX = read.x(); lastY = read.y(); primed = true;
		movedX = movedY = false;
		return sample;
	}

	/** Return true only for the current window while input is actually owned. */
	public boolean onMove(long window, double x, double y, @NotNull Frame current, long nowMillis) {
		synchronize(current);
		if (window != current.window() || !accepts(current)) return false;
		if (systemCursor) {
			if (!insideWindow(x, y, current)) {
				// Unlike an explicit leave, a drag outside can return without an enter callback.
				resetPosition();
				sink.pauseSystemCursor();
				return true;
			}
			receivedMove = true;
			movedX |= primed && x != lastX;
			movedY |= primed && y != lastY;
			return true;
		}
		if (!Double.isFinite(x) || !Double.isFinite(y)) { rePrime(); return true; }
		if (!primed) { lastX = x; lastY = y; primed = true; return true; }
		double dx = (x - lastX) * current.guiWidth() / current.windowWidth();
		@Nullable VerticalMotion vertical = y == lastY ? null : new VerticalMotion(lastY, y, current);
		double dy = vertical == null ? 0 : vertical.guiFrom(lastY);
		lastX = x; lastY = y;
		if (dx != 0.0 || dy != 0.0) sink.moveGui(dx, dy, vertical, nowMillis);
		return true;
	}

	/** Native positive-up vertical units become positive-down rows exactly once, only when owned. */
	public boolean onScroll(long window, double horizontal, double vertical, @NotNull Frame current, long nowMillis) {
		synchronize(current);
		if (window != current.window() || !accepts(current)) return false;
		if (Double.isFinite(vertical) && vertical != 0.0) sink.scrollRows(-vertical, nowMillis);
		return true;
	}
}
