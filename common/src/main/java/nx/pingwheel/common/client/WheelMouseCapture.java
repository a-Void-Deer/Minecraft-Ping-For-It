package nx.pingwheel.common.client;

import java.nio.DoubleBuffer;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import nx.pingwheel.common.client.spatial.NativeSelectorInput;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.integration.ixeris.client.IxerisCursorDispatch;
import nx.pingwheel.common.interaction.state.PingInteractionLogger;
import nx.pingwheel.common.interaction.state.PingInteractionPhase;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;

/** Owns virtual or visible native input without giving vanilla ownership of camera look. */
public final class WheelMouseCapture {

	public enum Action { NONE, RELEASE, GRAB }
	static final int CURSOR_MODE_NORMAL = GLFW.GLFW_CURSOR_NORMAL;
	static final int CURSOR_MODE_DISABLED = GLFW.GLFW_CURSOR_DISABLED;
	static final int CURSOR_MODE_UNKNOWN = -1;
	private static final @NotNull DiagnosticChannel CURSOR_FAILURES =
		DiagnosticChannel.interval("wheel-cursor", Duration.ofSeconds(10));

	/** Implemented by the mouse mixin, including for native-only capture transitions. */
	public interface MouseState {
		void pingforit$clearAccumulatedMovement();
		void pingforit$syncAbsolutePosition(double x, double y);
	}

	/** Reset before native changes and sample the settled position afterwards. */
	public interface InputTransition {
		void before();
		void after(double x, double y);
	}
	private static final @NotNull InputTransition NO_INPUT = new InputTransition() {
		public void before() {}
		public void after(double x, double y) {}
	};

	interface MouseAccess {
		boolean screenOpen();
		boolean grabbed();
		default boolean focused() { return true; }
		void release();
		void grab();
		default @Nullable Options options() { return null; }
		default long window() { return 0L; }
		default int cursorMode() { return CURSOR_MODE_UNKNOWN; }
		default void setCursorMode(int mode) {}
		default int windowWidth() { return 0; }
		default int windowHeight() { return 0; }
		default boolean requiresMove() { return false; }
		default void setCursorPosition(double x, double y) {}
		/** A null result means the native operation ran inline. */
		default @Nullable CompletableFuture<@Nullable Void> requestSystemCursor() {
			setCursorMode(CURSOR_MODE_NORMAL);
			return null;
		}
		default @Nullable CompletableFuture<@Nullable Void> requestCenter(double x, double y) {
			setCursorPosition(x, y);
			return null;
		}
		void syncAbsolutePosition(double x, double y);
		default NativeSelectorInput.@Nullable CursorRead readCursor() { return null; }
		/** Same position-before-mode ordering as InputConstants. */
		default void applyCursorMode(int mode, double x, double y) { setCursorMode(mode); }
		default void beforeTransition() {}
		NativeSelectorInput.@Nullable CursorRead afterTransition(boolean systemAcquisition);
	}

	private record MinecraftMouseAccess(@NotNull Minecraft game, @NotNull InputTransition input) implements MouseAccess {
		public boolean screenOpen() { return game.screen != null; }
		public boolean grabbed() { return game.mouseHandler.isMouseGrabbed(); }
		public boolean focused() { return game.isWindowActive(); }
		public void release() { game.mouseHandler.releaseMouse(); }
		public void grab() { game.mouseHandler.grabMouse(); }
		public @NotNull Options options() { return game.options; }
		public long window() { return game.getWindow().getWindow(); }
		public int windowWidth() { return game.getWindow().getScreenWidth(); }
		public int windowHeight() { return game.getWindow().getScreenHeight(); }
		public boolean requiresMove() { return GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_WAYLAND; }
		public void setCursorPosition(double x, double y) { GLFW.glfwSetCursorPos(window(), x, y); }
		@Override public @Nullable CompletableFuture<@Nullable Void> requestSystemCursor() {
			return dispatch(window(), false, 0, 0);
		}
		@Override public @Nullable CompletableFuture<@Nullable Void> requestCenter(double x, double y) {
			return dispatch(window(), true, x, y);
		}
		private static @Nullable CompletableFuture<@Nullable Void> dispatch(long targetWindow, boolean center, double x, double y) {
			try {
				return IxerisCursorDispatch.submit(() -> {
					// Check on the window thread, after earlier queued writes. Cancellation fences a later return to NORMAL.
					int mode = GLFW.glfwGetInputMode(targetWindow, GLFW.GLFW_CURSOR);
					if (!canWriteSystemCursor(mode, center)) throw new CancellationException();
					if (center) GLFW.glfwSetCursorPos(targetWindow, x, y);
					else GLFW.glfwSetInputMode(targetWindow, GLFW.GLFW_CURSOR, CURSOR_MODE_NORMAL);
				});
			} catch (@NotNull CancellationException takeover) {
				return CompletableFuture.failedFuture(takeover); // Inline dispatch has no future to cancel.
			}
		}
		public void syncAbsolutePosition(double x, double y) { ((MouseState) game.mouseHandler).pingforit$syncAbsolutePosition(x, y); }
		public int cursorMode() {
			int mode = GLFW.glfwGetInputMode(window(), GLFW.GLFW_CURSOR);
			return mode > 0 ? mode : CURSOR_MODE_UNKNOWN;
		}
		public void setCursorMode(int mode) { GLFW.glfwSetInputMode(window(), GLFW.GLFW_CURSOR, mode); }
		public void applyCursorMode(int mode, double x, double y) { InputConstants.grabOrReleaseMouse(window(), mode, x, y); }
		private void clearLook() { ((MouseState) game.mouseHandler).pingforit$clearAccumulatedMovement(); }
		public void beforeTransition() { clearLook(); input.before(); }
		public NativeSelectorInput.@NotNull CursorRead readCursor() {
			long window = window();
			return position(window, GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_HOVERED) == GLFW.GLFW_TRUE, requiresMove());
		}
		private static NativeSelectorInput.@NotNull CursorRead position(long window, boolean hovered, boolean requiresMove) {
			try (@NotNull MemoryStack stack = MemoryStack.stackPush()) {
				@NotNull DoubleBuffer x = stack.mallocDouble(1);
				@NotNull DoubleBuffer y = stack.mallocDouble(1);
				GLFW.glfwGetCursorPos(window, x, y);
				return new NativeSelectorInput.CursorRead(x.get(0), y.get(0), hovered, requiresMove);
			}
		}
		public NativeSelectorInput.@Nullable CursorRead afterTransition(boolean systemAcquisition) {
			clearLook();
			if (window() == 0L) return null;
			NativeSelectorInput.@NotNull CursorRead settled = systemAcquisition ? readCursor() : position(window(), false, false);
			input.after(settled.x(), settled.y());
			return settled;
		}
	}

	private final @NotNull PingInteractionLogger logger;
	private boolean releasedByWheel;
	private long ownedWindow;
	private int ownedMode = CURSOR_MODE_UNKNOWN;
	private @Nullable PendingSystemCursor pendingSystemCursor;
	private boolean acquisitionSuppressed;
	private int transitionDepth;
	private long ownershipVersion;
	/** Consumed by the HEAD hook of exactly the vanilla call we requested. */
	private @NotNull Action expectedCapture = Action.NONE;
	private @Nullable MouseAccess restoringGrab;

	/** Only client presentation sync settles this opening's release or one-shot centering request. */
	@NotNullByDefault
	private record PendingSystemCursor(@NotNull CompletableFuture<@Nullable Void> completion, boolean centering) {
		boolean holdsMode(@NotNull MouseAccess mouse) {
			// Earlier releases and grabs can both drain first. Snapshot our completion before reading the mode.
			boolean allowDisabled = !centering && !completion.isDone();
			int mode = mouse.cursorMode();
			return !completion.isCancelled() && (centering || !completion.isCompletedExceptionally())
				&& (mode == CURSOR_MODE_NORMAL || allowDisabled && mode == CURSOR_MODE_DISABLED);
		}
	}

	private static final @NotNull ThreadLocal<@Nullable SelectorRelease> SELECTOR_RELEASE = new ThreadLocal<>();
	private static final @NotNull ThreadLocal<@NotNull Integer> RELEASE_DEPTH = ThreadLocal.withInitial(() -> 0);
	/** Pin the pre-release mode for a system acquisition. The virtual path uses UNKNOWN. */
	private record SelectorRelease(@NotNull WheelMouseCapture owner, @NotNull MouseAccess mouse, long window,
		long version, int depth, int systemMode) {}
	private static final @NotNull ThreadLocal<@Nullable SelectorRestore> SELECTOR_RESTORE = new ThreadLocal<>();
	private record SelectorRestore(@NotNull WheelMouseCapture owner, @NotNull MouseAccess mouse, long window,
		long version, boolean skipWarp, @Nullable Options syncOptions) {
		boolean canSyncKeys() {
			return version == owner.ownershipVersion && owner.expectedCapture == Action.NONE
				&& mouse.window() == window && mouse.focused() && !mouse.screenOpen() && !mouse.grabbed();
		}
		@Nullable SelectorRestore keySync(long targetWindow) {
			if (targetWindow != window || syncOptions != null || !canSyncKeys()) return null;
			@Nullable Options options = mouse.options();
			return options == null ? null : new SelectorRestore(owner, mouse, window, version, skipWarp, options);
		}
	}

	public WheelMouseCapture(@NotNull PingInteractionLogger logger) { this.logger = Objects.requireNonNull(logger, "logger"); }
	public boolean isTransitioning() { return transitionDepth != 0; }

	/** Only the onPress auto-grab call is guarded; raw button edges and explicit grabs remain vanilla. */
	public static boolean preventVanillaGrab(@NotNull PingInteractionPhase phase, boolean screenOpen, boolean focused) {
		return phase == PingInteractionPhase.WHEEL_OPEN && !screenOpen && focused;
	}

	static @NotNull Action nextAction(boolean isOpen, boolean releasedByWheel, boolean screenOpen, boolean mouseGrabbed) {
		if (isOpen && !screenOpen && mouseGrabbed) return Action.RELEASE;
		if (!isOpen && releasedByWheel && !screenOpen) return Action.GRAB;
		return Action.NONE;
	}

	static boolean canWriteSystemCursor(int mode, boolean centering) {
		return mode == CURSOR_MODE_NORMAL || !centering && mode == CURSOR_MODE_DISABLED;
	}

	/** Redirects only the native call inside our scoped vanilla release. Ordinary releases stay NORMAL. */
	public static void releaseCursor(long window, int mode, double x, double y) {
		@Nullable SelectorRelease release = SELECTOR_RELEASE.get();
		if (release == null || mode != CURSOR_MODE_NORMAL || release.depth() != RELEASE_DEPTH.get()) {
			InputConstants.grabOrReleaseMouse(window, mode, x, y);
			return;
		}
		@NotNull WheelMouseCapture owner = release.owner();
		@NotNull MouseAccess mouse = release.mouse();
		// A reentrant screen/window/capture takeover fences the older release call.
		if (release.window() != window || mouse.window() != window || release.version() != owner.ownershipVersion
			|| !owner.releasedByWheel || mouse.grabbed() || mouse.screenOpen() || !mouse.focused()) return;
		int previousMode = mouse.cursorMode();
		boolean systemCursor = release.systemMode() != CURSOR_MODE_UNKNOWN;
		if (!canWriteSystemCursor(previousMode, false)
			|| release.systemMode() == CURSOR_MODE_NORMAL && previousMode != CURSOR_MODE_NORMAL) {
			owner.dropClaims(mouse);
			return;
		}
		owner.ownedWindow = window;
		if (systemCursor) {
			owner.ownedMode = CURSOR_MODE_NORMAL;
			// Ixeris masks cached NORMAL while grabbed. Queue our release behind the previous grab.
			if (release.systemMode() == CURSOR_MODE_DISABLED) {
				owner.trackSystemRequest(mouse.requestSystemCursor(), release.version(), false);
			}
			owner.settleSystemCursor(mouse, release.version());
			return;
		}
		owner.ownedMode = CURSOR_MODE_DISABLED;
		// Vanilla already cleared mouseGrabbed and centered xpos/ypos. Its position
		// request resets virtual coordinates, but staying DISABLED never frees the physical cursor.
		mouse.applyCursorMode(CURSOR_MODE_DISABLED, x, y);
	}

	private void trackSystemRequest(@Nullable CompletableFuture<@Nullable Void> completion, long version, boolean centering) {
		if (completion == null) return;
		if (version != ownershipVersion) {
			completion.cancel(false);
			return;
		}
		if (!completion.isDone()) pendingSystemCursor = new PendingSystemCursor(completion, centering);
		else if (completion.isCompletedExceptionally()) {
			if (!centering || completion.isCancelled()) clearClaims();
			reportCursorFailure(completion, centering);
		}
	}

	private static void reportCursorFailure(@NotNull CompletableFuture<@Nullable Void> completion, boolean centering) {
		if (completion.state() != Future.State.FAILED) return;
		@NotNull Throwable failure = completion.exceptionNow();
		if (failure instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
		Diagnostics.client().atNormal().rateLimited(CURSOR_FAILURES).report(Level.WARN, "wheel/cursor",
			centering ? "center-failed" : "release-failed",
			centering ? "The wheel could not center the cursor. It will use the actual position if it still owns the cursor."
				: "The wheel could not release the system cursor and gave up mouse ownership for this opening.",
			null, failure);
	}

	private void settleSystemCursor(@NotNull MouseAccess mouse, long version) {
		@Nullable PendingSystemCursor pending = pendingSystemCursor;
		if (version != ownershipVersion || pending != null && !pending.completion().isDone()) return;
		if (!holdsCursor(mouse) || !mouse.focused() || mouse.screenOpen()) {
			clearClaims();
			return;
		}
		pendingSystemCursor = null;
		if (pending != null && pending.centering()) {
			reportCursorFailure(pending.completion(), true);
			return;
		}
		if (mouse.requiresMove()) return;
		int width = mouse.windowWidth();
		int height = mouse.windowHeight();
		if (width > 0 && height > 0) trackSystemRequest(mouse.requestCenter(width / 2.0, height / 2.0), version, true);
	}

	/** Vanilla would warp the visible cursor before disabling it. Wayland cannot perform that warp. */
	public static boolean restoreWithoutWarp(long window, int mode) {
		@Nullable SelectorRestore restore = SELECTOR_RESTORE.get();
		if (restore == null || !restore.skipWarp() || mode != CURSOR_MODE_DISABLED || window != restore.window()
			|| restore.version() != restore.owner().ownershipVersion) return false;
		restore.mouse().setCursorMode(mode);
		return true;
	}

	private void restoreGrab(@NotNull MouseAccess mouse, long window, long version, boolean systemCursor) {
		@Nullable SelectorRestore previous = SELECTOR_RESTORE.get();
		SELECTOR_RESTORE.set(new SelectorRestore(this, mouse, window, version, systemCursor && mouse.requiresMove(), null));
		try { vanillaCapture(Action.GRAB, mouse::grab); }
		finally {
			if (previous == null) SELECTOR_RESTORE.remove(); else SELECTOR_RESTORE.set(previous);
		}
	}

	/** Only the expected grab's setAll call can resynchronize held keys on behalf of the selector. */
	public static void syncGrabKeys(long window, @NotNull Runnable sync) {
		@Nullable SelectorRestore restore = SELECTOR_RESTORE.get();
		if (restore == null) { sync.run(); return; }
		SELECTOR_RESTORE.set(restore.keySync(window));
		try { sync.run(); }
		finally { SELECTOR_RESTORE.set(restore); }
	}

	/** A held key poll is not another physical press for vanilla's toggle mappings. */
	public static void applyGrabKey(@NotNull KeyMapping mapping, boolean down) {
		@Nullable SelectorRestore restore = SELECTOR_RESTORE.get();
		if (restore == null || restore.syncOptions() == null) { mapping.setDown(down); return; }
		@NotNull Options options = restore.syncOptions();
		if (down && restore.canSyncKeys() && (mapping == options.keyShift && options.toggleCrouch().get()
			|| mapping == options.keySprint && options.toggleSprint().get())) return;
		// A mapping can call setAll itself. That nested sync must not inherit the selector's filter.
		SELECTOR_RESTORE.set(null);
		try { mapping.setDown(down); }
		finally { SELECTOR_RESTORE.set(restore); }
	}

	/** Nested ordinary vanilla releases must not inherit the outer selector's redirect scope. */
	public static void beforeVanillaRelease() { RELEASE_DEPTH.set(RELEASE_DEPTH.get() + 1); }
	public static void afterVanillaRelease() {
		int depth = RELEASE_DEPTH.get() - 1;
		if (depth <= 0) RELEASE_DEPTH.remove(); else RELEASE_DEPTH.set(depth);
	}

	private NativeSelectorInput.@Nullable CursorRead transition(@NotNull MouseAccess mouse, @NotNull Runnable change) {
		NativeSelectorInput.@Nullable CursorRead settled;
		long version = ownershipVersion;
		transitionDepth++;
		try { mouse.beforeTransition(); change.run(); }
		catch (@NotNull RuntimeException | Error failure) {
			if (version == ownershipVersion && ownedMode == CURSOR_MODE_NORMAL) clearClaims();
			throw failure;
		}
		finally {
			transitionDepth--;
			// Priming re-enters ownsInput. Never prime the system cursor from a pre-transition position.
			settled = pendingSystemCursor == null ? mouse.afterTransition(ownedMode == CURSOR_MODE_NORMAL) : null;
		}
		return settled;
	}

	private void vanillaCapture(@NotNull Action action, @NotNull Runnable change) {
		@NotNull Action previous = expectedCapture;
		expectedCapture = action;
		try { change.run(); }
		finally { expectedCapture = previous; }
	}

	public void sync(@NotNull PingInteractionPhase phase, @NotNull Minecraft game) { sync(phase, game, NO_INPUT); }
	public void sync(@NotNull PingInteractionPhase phase, @NotNull Minecraft game, @NotNull InputTransition input) {
		sync(phase, game, input, false);
	}
	public void sync(@NotNull PingInteractionPhase phase, @NotNull Minecraft game, @NotNull InputTransition input, boolean systemCursor) {
		sync(phase, new MinecraftMouseAccess(Objects.requireNonNull(game, "game"), Objects.requireNonNull(input, "input")), systemCursor);
	}
	void sync(@NotNull PingInteractionPhase phase, @NotNull MouseAccess mouse) { sync(phase, mouse, false); }
	void sync(@NotNull PingInteractionPhase phase, @NotNull MouseAccess mouse, boolean systemCursor) {
		Objects.requireNonNull(phase, "phase");
		if (isTransitioning()) return;
		boolean open = phase == PingInteractionPhase.WHEEL_OPEN;
		if (!open) {
			endOwnership(mouse, false);
			acquisitionSuppressed = false;
			return;
		}
		if (ownedMode != CURSOR_MODE_UNKNOWN && !holdsCursor(mouse)) {
			// Vanilla also uses DISABLED: a new grabbed owner must never be restored to NORMAL.
			dropClaims(mouse);
		}
		if (mouse.screenOpen() || !mouse.focused() || mouse.window() == 0L) {
			endOwnership(mouse, true);
			return;
		}
		if (pendingSystemCursor != null) {
			if (!pendingSystemCursor.completion().isDone()) return;
			long version = ownershipVersion;
			NativeSelectorInput.@Nullable CursorRead settled = transition(mouse, () -> settleSystemCursor(mouse, version));
			finishAcquisition(mouse, version, settled);
			return;
		}
		// Refuse a foreign mode before vanilla clears its grab. A later grab is not a new opening.
		if (systemCursor && (acquisitionSuppressed || ownedMode != CURSOR_MODE_UNKNOWN)) return;
		int systemMode = systemCursor ? mouse.cursorMode() : CURSOR_MODE_UNKNOWN;
		if (systemCursor && systemMode != CURSOR_MODE_NORMAL && (systemMode != CURSOR_MODE_DISABLED || !mouse.grabbed())) {
			acquisitionSuppressed = true;
			return;
		}
		if (nextAction(true, releasedByWheel, mouse.screenOpen(), mouse.grabbed()) == Action.RELEASE) {
			releasedByWheel = true;
			acquisitionSuppressed = false;
			long version = ++ownershipVersion;
			int releaseDepth = RELEASE_DEPTH.get();
			@Nullable SelectorRelease previous = SELECTOR_RELEASE.get();
			long window = mouse.window();
			SELECTOR_RELEASE.set(new SelectorRelease(this, mouse, window, version, releaseDepth + 1, systemMode));
			NativeSelectorInput.@Nullable CursorRead settled;
			try { settled = transition(mouse, () -> {
				if (version == ownershipVersion && mouse.window() == window && mouse.grabbed() && !mouse.screenOpen() && mouse.focused()
					&& (!systemCursor || mouse.cursorMode() == systemMode))
					vanillaCapture(Action.RELEASE, mouse::release);
			}); }
			finally {
				// Recover our nesting scope even if vanilla release throws before its TAIL hook.
				if (releaseDepth == 0) RELEASE_DEPTH.remove(); else RELEASE_DEPTH.set(releaseDepth);
				if (previous == null) SELECTOR_RELEASE.remove(); else SELECTOR_RELEASE.set(previous);
			}
			finishAcquisition(mouse, version, settled);
		} else if (ownedMode == CURSOR_MODE_UNKNOWN && !acquisitionSuppressed && (systemCursor || mouse.cursorMode() == CURSOR_MODE_NORMAL)) {
			ownedWindow = mouse.window();
			ownedMode = systemCursor ? CURSOR_MODE_NORMAL : CURSOR_MODE_DISABLED;
			long version = ++ownershipVersion;
			NativeSelectorInput.@Nullable CursorRead settled = transition(mouse, () -> {
				if (systemCursor) settleSystemCursor(mouse, version);
				else if (version == ownershipVersion && mouse.window() == ownedWindow && !mouse.grabbed()
					&& !mouse.screenOpen() && mouse.focused() && mouse.cursorMode() == CURSOR_MODE_NORMAL)
					mouse.setCursorMode(CURSOR_MODE_DISABLED);
			});
			finishAcquisition(mouse, version, settled);
		}
	}

	private void finishAcquisition(@NotNull MouseAccess mouse, long version, NativeSelectorInput.@Nullable CursorRead settled) {
		if (version != ownershipVersion) return;
		if (!holdsCursor(mouse)) {
			dropClaims(mouse);
			return;
		}
		if (mouse.screenOpen() || !mouse.focused()) {
			endOwnership(mouse, true);
			return;
		}
		if (pendingSystemCursor != null) return;
		if (ownedMode == CURSOR_MODE_NORMAL) syncActualPosition(mouse, settled);
		if (releasedByWheel) {
			logger.debug("The wheel capture released the mouse grab so the selector can use the free cursor.");
		} else if (ownedMode == CURSOR_MODE_NORMAL) {
			logger.debug("The wheel capture took ownership of the free system cursor for the open selector.");
		} else {
			logger.debug("The wheel capture disabled the native cursor for the open selector.");
		}
	}

	/** X11 may warp without onMove. Cache the actual position, never the requested center or synthetic motion. */
	private static void syncActualPosition(@NotNull MouseAccess mouse, NativeSelectorInput.@Nullable CursorRead settled) {
		if (settled != null && settled.hovered() && !settled.requiresMove()
			&& settled.x() >= 0 && settled.x() < mouse.windowWidth() && settled.y() >= 0 && settled.y() < mouse.windowHeight()) {
			mouse.syncAbsolutePosition(settled.x(), settled.y());
		}
	}

	private boolean holdsCursor(@NotNull MouseAccess mouse) {
		return ownedMode != CURSOR_MODE_UNKNOWN && mouse.window() == ownedWindow && !mouse.grabbed()
			&& (pendingSystemCursor == null ? mouse.cursorMode() == ownedMode : pendingSystemCursor.holdsMode(mouse));
	}
	public boolean ownsInput(@Nullable Minecraft game) { return game != null && ownsInput(new MinecraftMouseAccess(game, NO_INPUT)); }
	boolean ownsInput(@NotNull MouseAccess mouse) {
		if (isTransitioning()) return false;
		if (ownedMode == CURSOR_MODE_UNKNOWN) return false;
		if (!holdsCursor(mouse)) {
			dropClaims(mouse);
			return false;
		}
		if (ownedMode == CURSOR_MODE_NORMAL && (!mouse.focused() || mouse.screenOpen())) {
			endOwnership(mouse, true);
			return false;
		}
		return mouse.focused() && !mouse.screenOpen();
	}

	/** Hover and position validity affect hit testing, not capture or suppression of vanilla input. */
	public NativeSelectorInput.@Nullable CursorRead readSystemCursor(@Nullable Minecraft game) {
		return game == null ? null : readSystemCursor(new MinecraftMouseAccess(game, NO_INPUT));
	}
	NativeSelectorInput.@Nullable CursorRead readSystemCursor(@NotNull MouseAccess mouse) {
		if (ownedMode != CURSOR_MODE_NORMAL || !ownsInput(mouse) || pendingSystemCursor != null) return null;
		long version = ownershipVersion;
		NativeSelectorInput.@Nullable CursorRead read = mouse.readCursor();
		return version == ownershipVersion && ownsInput(mouse) ? read : null;
	}

	/** External vanilla capture events invalidate ownership even when the native mode stays the same. */
	public void vanillaCaptureChanged(boolean grabbing) {
		@NotNull Action action = grabbing ? Action.GRAB : Action.RELEASE;
		if (expectedCapture == action) { expectedCapture = Action.NONE; return; }
		// grabMouse calls setScreen(null), which re-enters grabMouse after the flag is set.
		// Only that already-grabbed no-op is harmless; a release or a fresh grab still fences us.
		if (grabbing && restoringGrab != null && restoringGrab.grabbed()) return;
		if (ownedMode == CURSOR_MODE_UNKNOWN && !releasedByWheel && !isTransitioning()) return;
		// A vanilla release on an already ungrabbed mouse will not submit its own NORMAL.
		clearClaims(!grabbing);
	}

	private void clearClaims() { clearClaims(false); }
	private long clearClaims(boolean keepRelease) {
		@Nullable PendingSystemCursor pending = pendingSystemCursor;
		pendingSystemCursor = null;
		ownedMode = CURSOR_MODE_UNKNOWN;
		ownedWindow = 0L;
		releasedByWheel = false;
		acquisitionSuppressed = true;
		long version = ++ownershipVersion;
		if (pending != null) {
			if (pending.centering() || !keepRelease) pending.completion().cancel(false);
			reportCursorFailure(pending.completion(), pending.centering());
		}
		return version;
	}
	private void dropClaims(@NotNull MouseAccess mouse) {
		clearClaims();
		transition(mouse, () -> {});
	}
	private boolean canHandOffPosition(@NotNull MouseAccess mouse, long window, long version) {
		return version == ownershipVersion && mouse.window() == window && mouse.focused() && !mouse.screenOpen()
			&& !mouse.grabbed() && mouse.cursorMode() == CURSOR_MODE_NORMAL;
	}

	private void endOwnership(@Nullable MouseAccess mouse, boolean handoff) {
		if (ownedMode == CURSOR_MODE_UNKNOWN && !releasedByWheel) {
			if (handoff) { acquisitionSuppressed = true; ownershipVersion++; }
			return;
		}
		long window = ownedWindow;
		int heldMode = ownedMode;
		boolean held = mouse != null && holdsCursor(mouse);
		@Nullable PendingSystemCursor pending = pendingSystemCursor;
		boolean systemCursor = heldMode == CURSOR_MODE_NORMAL;
		boolean restoreMode = held && !systemCursor;
		boolean reclaim = held && !handoff && mouse.focused()
			&& nextAction(false, releasedByWheel, mouse.screenOpen(), mouse.grabbed()) == Action.GRAB;
		// A native change can be visible before its future completes. Only an actual NORMAL read is usable.
		boolean handOffPosition = held && handoff && pending != null
			&& mouse.focused() && !mouse.screenOpen() && !mouse.requiresMove();
		@Nullable PendingSystemCursor release = pending != null && !pending.centering() ? pending : null;
		// Preserve a valid release for a screen, focus loss or FIFO re-grab, never for a foreign owner.
		long version = clearClaims(held);
		if (mouse == null) return;
		transition(mouse, () -> {
			// Re-check after beforeTransition: never reclaim over a newer owner, changed mode or state.
			if (held && release != null && (mouse.window() != window || mouse.grabbed() || !release.holdsMode(mouse))) {
				release.completion().cancel(false);
				return;
			}
			if (handOffPosition && canHandOffPosition(mouse, window, version)) {
				NativeSelectorInput.@Nullable CursorRead read = mouse.readCursor();
				if (canHandOffPosition(mouse, window, version)) syncActualPosition(mouse, read);
			}
			boolean reclaiming = reclaim && version == ownershipVersion && mouse.window() == window
				&& mouse.focused() && !mouse.screenOpen() && !mouse.grabbed()
				&& (release != null || mouse.cursorMode() == heldMode);
			try {
				if (reclaiming) {
					@Nullable MouseAccess previous = restoringGrab;
					restoringGrab = mouse;
					try { restoreGrab(mouse, window, version, systemCursor); }
					finally { restoringGrab = previous; }
					if (version == ownershipVersion && mouse.window() == window && mouse.grabbed())
						logger.debug("The wheel capture restored the vanilla mouse grab after selector ownership ended.");
				}
			} finally {
				// Keep DISABLED after a successful direct reclaim; otherwise release our virtual mode once.
				if (restoreMode && version == ownershipVersion && mouse.window() == window
					&& !mouse.grabbed() && mouse.cursorMode() == CURSOR_MODE_DISABLED)
					mouse.setCursorMode(CURSOR_MODE_NORMAL);
			}
		});
	}

	public void close(@Nullable Minecraft game) { close(game, false); }
	public void close(@Nullable Minecraft game, boolean screenTransition) { close(game, screenTransition, NO_INPUT); }
	public void close(@Nullable Minecraft game, boolean screenTransition, @NotNull InputTransition input) {
		close(game == null ? null : new MinecraftMouseAccess(game, Objects.requireNonNull(input, "input")), screenTransition);
	}
	/** setScreen HEAD still sees the old null screen; explicit handoff forbids reclaim there. */
	void close(@Nullable MouseAccess mouse, boolean screenTransition) { endOwnership(mouse, screenTransition); }
}
