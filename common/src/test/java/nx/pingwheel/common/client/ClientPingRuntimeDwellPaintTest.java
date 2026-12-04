package nx.pingwheel.common.client;

import java.util.Optional;

import nx.pingwheel.common.client.rate.ClientRateLimitPolicy;
import nx.pingwheel.common.client.spatial.NativeSelectorInput;
import nx.pingwheel.common.client.spatial.SelectorIntent;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.domain.BlockFace;
import nx.pingwheel.common.interaction.CapturedRay;
import nx.pingwheel.common.interaction.InteractionToken;
import nx.pingwheel.common.interaction.TargetSnapshotFactory;
import nx.pingwheel.common.interaction.cancel.CancellationContext;
import nx.pingwheel.common.interaction.state.PingInteractionLogger;
import nx.pingwheel.common.interaction.state.PingInteractionPhase;
import nx.pingwheel.common.interaction.state.TargetValidation;
import nx.pingwheel.common.presentation.client.ClientPresentation;
import nx.pingwheel.common.render.RecordingDwellHud;
import nx.pingwheel.common.render.SpatialOverlayRenderer;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static nx.pingwheel.common.client.marker.ClientMarkerFixtures.localStore;
import static org.junit.jupiter.api.Assertions.*;

/** Production runtime, native selector input adapter and stock HUD fills with an isolated world and clock. */
@NotNullByDefault
class ClientPingRuntimeDwellPaintTest {

	private static final String DIMENSION = "minecraft:overworld";
	private static final int WIDTH = 1000, HEIGHT = 700;
	private int oldHold, oldDwell;
	private boolean oldCompatibility, oldGesture, oldReduceMotion;

	@BeforeAll static void bootstrap() { RecordingDwellHud.bootstrap(); }

	@BeforeEach void configure() {
		var config = ClientConfig.HANDLER.getConfig();
		var spatial = config.getSpatialSelector();
		oldHold = config.getWheelHoldMillis();
		oldCompatibility = config.isLongPressCompatibilityMode();
		oldGesture = spatial.isGestureSkipHoldEnabled();
		oldDwell = spatial.getDwellMillis();
		oldReduceMotion = spatial.isReduceMotion();
		config.setWheelHoldMillis(250);
		config.setLongPressCompatibilityMode(false);
		config.setGestureSkipHoldEnabled(false);
		spatial.setDwellMillis(360);
		spatial.setReduceMotion(false);
	}

	@AfterEach void restore() {
		var config = ClientConfig.HANDLER.getConfig();
		var spatial = config.getSpatialSelector();
		config.setWheelHoldMillis(oldHold);
		config.setLongPressCompatibilityMode(oldCompatibility);
		config.setGestureSkipHoldEnabled(oldGesture);
		spatial.setDwellMillis(oldDwell);
		spatial.setReduceMotion(oldReduceMotion);
	}

	@Test void snapshotsAndUnavailablePainterDoNotTakeTheReceiptAndReleaseKeepsOnlyTheOrdinaryTail() throws ReflectiveOperationException {
		var f = new Fixture();
		f.open(0);
		f.draw(250, true);
		f.admitSettings(260);
		f.draw(260, true); // Start the ordinary follower transition before sampling its settled title edge.
		assertTrue(f.draw(430, true).arrowAtCenter());
		f.withdrawToDanger(440);
		assertEquals("danger", f.snapshot().radial().focusId());
		assertEquals("danger", f.snapshot().radial().focusId());
		assertFalse(f.draw(470, false).arrowAtCenter(), "unavailable font cannot paint");
		assertTrue(f.draw(500, true).arrowAtCenter(), "receipt survives nonpainting observations");
		f.admitSettings(505);
		f.draw(505, true);
		assertTrue(f.draw(665, true).arrowAtCenter());
		f.now = 675;
		f.runtime.onRelease();
		assertTrue(f.runtime.selectorSnapshot().isEmpty());
		var tail = f.draw(690, true);
		assertTrue(tail.titles(), "ordinary selector exit still paints its departing titles");
		assertFalse(tail.arrowAtCenter(), "normal release drops the active arrow and every withdrawal at once");

		f.open(720); // new hold, with a distinct controller and renderer history
		assertFalse(f.draw(990, true).arrowAtCenter());
	}

	@Test void unpaintedDriveCannotLeaveAGhostAndHardAbortDropsVisibleArrows() throws ReflectiveOperationException {
		var f = new Fixture();
		f.open(0);
		f.draw(250, true);
		f.admitSettings(260);
		f.withdrawToDanger(300);
		assertFalse(f.draw(450, true).arrowAtCenter(), "an unpainted eligible run has no visual history");
		f.admitSettings(460);
		f.draw(460, true);
		assertTrue(f.draw(650, true).arrowAtCenter());
		f.runtime.abort();
		var afterAbort = f.draw(660, true);
		assertFalse(afterAbort.arrowAtCenter());
		assertFalse(afterAbort.titles(), "hard abort drops even the normal exit tail");
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void successfulDwellOrTurnEntersWithoutRequiringAFullArrowFrame(boolean turn) throws ReflectiveOperationException {
		var f = new Fixture();
		f.open(0);
		f.draw(250, true);
		f.moveTo(-175, 0, 260);
		assertEquals("intent", f.snapshot().radial().focusId());
		f.draw(260, true);
		assertTrue(f.draw(430, true).arrowAtCenter());
		if (turn) f.moveTo(0, 0, 440);
		else {
			f.now = 260 + f.snapshot().settings().dwellMillis();
			f.runtime.onRenderFrame(true);
		}
		assertEquals(2, f.snapshot().radial().menus().size());
		assertFalse(f.draw(f.now, true).arrowAtCenter(), "entered input must not produce a withdrawal afterimage");
	}

	@NotNullByDefault private static final class Fixture {
		private final Access access = new Access();
		private final ClientPingRuntime runtime = ClientPingRuntime.createForInteraction((key, color) -> {}, packet -> {},
			ClientRateLimitPolicy.DEFAULT, this::clock, ignored -> TargetValidation.valid(), access,
			new ClientPresentation(packet -> {}), null, null, localStore(40, 200L), PingInteractionLogger.noop());
		private long now;
		private double mouseX = WIDTH / 2.0, mouseY = HEIGHT / 2.0;

		private long clock() { return now; }
		private void open(long at) {
			now = at;
			runtime.onPress(at);
			now = at + ClientConfig.HANDLER.getConfig().getWheelHoldMillis();
			runtime.onRenderFrame(true);
			assertEquals(PingInteractionPhase.WHEEL_OPEN, runtime.phase());
			runtime.onMouseMove(1, mouseX, mouseY);
		}
		private void moveTo(double x, double y, long at) {
			now = at;
			var snapshot = snapshot();
			var pointer = java.util.Objects.requireNonNull(snapshot.radial().pointer());
			double sensitivity = snapshot.settings().virtualPointerSensitivity().doubleValue();
			mouseX += (x - pointer.x()) / sensitivity;
			mouseY += (y - pointer.y()) / sensitivity;
			runtime.onMouseMove(1, mouseX, mouseY);
		}
		private void admitSettings(long at) {
			moveTo(-87.5, -151.55, at);
			assertEquals("settings", snapshot().radial().focusId());
		}
		private void withdrawToDanger(long at) {
			// A shallow, still-outward turn crosses the sector boundary without entering Settings.
			moveTo(-101.4, -217.5, at);
			assertEquals("danger", snapshot().radial().focusId());
		}
		private SpatialSelectorSession.Snapshot snapshot() { return runtime.selectorSnapshot().orElseThrow(); }
		private RecordingDwellHud.Frame draw(long at, boolean fontReady) throws ReflectiveOperationException {
			now = at;
			return RecordingDwellHud.draw(WIDTH / 2, HEIGHT / 2, fontReady, runtime::drawSelector);
		}
	}

	@NotNullByDefault private static final class Access implements ClientPingRuntime.InteractionAccess {
		private final Object world = new Object();
		private boolean grabbed = true;
		@Override public Lifecycle lifecycle() { return new Lifecycle(world, DIMENSION, null, true, true, false); }
		@Override public Optional<CapturedRay> capturePressRay() { return Optional.of(CapturedRay.defaultRay()); }
		@Override public void capture(InteractionToken token, CapturedRay ray, ClientPingRuntime.CaptureCompletion completion) {
			completion.complete(TargetSnapshotFactory.block(DIMENSION, 1, 2, 3, "minecraft:stone", false, BlockFace.WEST), Optional.empty());
		}
		@Override public @Nullable CancellationContext cancellation(CapturedRay ray) { return null; }
		@Override public void syncMouse(PingInteractionPhase phase) { grabbed = phase != PingInteractionPhase.WHEEL_OPEN; }
		@Override public void disposeMouse(boolean screenTransition) { grabbed = !screenTransition; }
		@Override public Optional<NativeSelectorInput.Frame> inputFrame() {
			return Optional.of(new NativeSelectorInput.Frame(1, WIDTH, HEIGHT, WIDTH, HEIGHT, true, grabbed));
		}
		@Override public SpatialSelectorSession.ListGeometry listGeometry(SpatialOverlayRenderer.Style style) {
			return new SpatialSelectorSession.ListGeometry(5, 220, 18, 24, 20, 40);
		}
		@Override public void resetInput() {}
		@Override public void applyToggle(SelectorIntent.CaptureToggle toggle, long timeMillis) {}
	}
}
