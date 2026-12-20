package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.FormattedCharSequence;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.monitor.MonitorHudLabels;
import nx.pingwheel.common.monitor.MonitorSchema.Metric;
import nx.pingwheel.common.monitor.client.ClientMonitorState;
import nx.pingwheel.common.monitor.client.MonitorDisplayModel;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class InventoryMonitorHudDiagnosticsTest {
	@Test
	void onlyCompletePaintReachesFlushAndEveryFailureEscapesOnceWithItsOriginalStage() {
		var prepared = prepared();
		for (String stage : List.of("background", "background-submit", "text", "flush", "scissor-cleanup", "restore")) {
			var failure = new IllegalStateException("private-" + stage);
			var boundary = new Boundary(Map.of(stage, failure));
			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				assertSame(failure, assertThrows(IllegalStateException.class, () -> boundary.draw(prepared)));
				boolean complete = List.of("flush", "scissor-cleanup", "restore").contains(stage);
				assertEquals(complete ? 1 : 0, boundary.events.stream().filter("flush"::equals).count(), stage);
				assertEquals(List.of("scissor-cleanup", "restore"), boundary.events.subList(boundary.events.size() - 2, boundary.events.size()));
				assertEquals(1, logs.events().size());
				var event = logs.operation("site=inventory-monitor/draw").getFirst();
				assertEquals(Level.ERROR, event.getLevel());
				var text = event.getMessage().getFormattedMessage();
				assertTrue(text.contains("handling=" + stage) && text.contains("private-" + stage), text);
				assertNull(event.getThrown());
			}
		}
	}

	@Test
	void textFailureKeepsBothCleanupFailuresInOrderWithoutReplayingTheQueue() {
		var prepared = prepared();
		for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
			var primary = new IllegalStateException("private-text");
			var disable = new IllegalArgumentException("private-disable");
			var restore = new IllegalStateException("private-restore");
			var boundary = new Boundary(Map.of("text", primary, "scissor-cleanup", disable, "restore", restore));
			try (var logs = new DiagnosticLogCapture(profile)) {
				assertSame(primary, assertThrows(IllegalStateException.class, () -> boundary.draw(prepared)));
				assertEquals(List.of(disable, restore), List.of(primary.getSuppressed()));
				assertFalse(boundary.events.contains("flush"));
				assertEquals(1, logs.events().size());
				var event = logs.operation("handling=text").getFirst();
				assertEquals(Level.ERROR, event.getLevel());
				var text = event.getMessage().getFormattedMessage();
				if (profile == LoggingProfile.NORMAL) {
					assertTrue(text.contains("failure=invalid-state"), text);
					assertFalse(text.contains("private-") || text.contains("stage="), text);
				} else {
					assertTrue(text.contains("private-text") && text.contains("private-disable") && text.contains("private-restore"), text);
				}
			}
		}
	}

	@Test
	void successfulPaintFlushesOnceUnderTheClipAndEmptyPaintDoesNothing() {
		var boundary = new Boundary(Map.of());
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			boundary.draw(InventoryMonitorHud.Prepared.EMPTY);
			assertTrue(boundary.events.isEmpty());
			boundary.draw(prepared());
			var events = boundary.events;
			assertEquals("scissor", events.getFirst());
			assertTrue(events.lastIndexOf("background") > 0);
			assertEquals(events.lastIndexOf("background") + 1, events.indexOf("background-submit"));
			assertEquals(events.indexOf("background-submit") + 1, events.indexOf("text"));
			assertEquals(List.of("flush", "scissor-cleanup", "restore"), events.subList(events.lastIndexOf("text") + 1, events.size()));
			assertTrue(logs.events().isEmpty());
		}
	}

	private static InventoryMonitorHud.Prepared prepared() {
		var model = MonitorDisplayModel.prepare(new ClientMonitorState.View(true, Metric.defaults(),
			ClientMonitorState.Status.OFF, ClientMonitorState.Status.OFF,
			ClientMonitorState.Status.DEPENDENCY_OFF, null, null), MonitorHudLabels.DEFAULT);
		return InventoryMonitorHud.prepare(model, new Font(ignored -> { throw new AssertionError("no glyphs"); }, false) {
			@Override public int width(FormattedCharSequence text) { return 20; }
		});
	}

	@NotNullByDefault
	private static final class Boundary implements InventoryMonitorHud.DrawAccess, InventoryMonitorHud.StateAccess {
		final List<String> events = new ArrayList<>();
		final @Unmodifiable Map<String, RuntimeException> failures;

		Boundary(@Unmodifiable Map<String, RuntimeException> failures) { this.failures = failures; }

		void draw(InventoryMonitorHud.Prepared prepared) {
			InventoryMonitorHud.draw(prepared, new InventoryMonitorHud.Viewport(200, 100), 9, new InventoryMonitorHud.TextState(), this, this);
		}

		private void called(String event) {
			events.add(event);
			@Nullable RuntimeException failure = failures.get(event);
			if (failure != null) throw failure;
		}

		@Override public void enableScissor(int left, int right, int height) { called("scissor"); }
		@Override public void background(int left, int top, int right, int bottom, int color) { called("background"); }
		@Override public void backgroundsComplete() { called("background-submit"); }
		@Override public void row(MonitorDisplayModel.Row row, int x, int y, int maximumWidth) { called("text"); }
		@Override public void flush() { called("flush"); }
		@Override public void disableScissor() { called("scissor-cleanup"); }
		@Override public boolean depthTest() { return false; }
		@Override public boolean depthMask() { return true; }
		@Override public boolean blend() { return false; }
		@Override public int sourceRgb() { return 1; }
		@Override public int destinationRgb() { return 0; }
		@Override public int sourceAlpha() { return 1; }
		@Override public int destinationAlpha() { return 0; }
		@Override public boolean scissor() { return false; }
		@Override public void captureScissor() {}
		@Override public int scissorBox(int index) { return 0; }
		@Override public float color(int channel) { return 1f; }
		@Override public @Nullable ShaderInstance shader() { return null; }
		@Override public int shaderTexture(int slot) { return 0; }
		@Override public void depthTest(boolean value) {}
		@Override public void depthMask(boolean value) {}
		@Override public void blend(boolean value) {}
		@Override public void blendFunction(int sourceRgb, int destinationRgb, int sourceAlpha, int destinationAlpha) {}
		@Override public void color(float red, float green, float blue, float alpha) {}
		@Override public void shader(@Nullable ShaderInstance value) {}
		@Override public void shaderTexture(int slot, int value) {}
		@Override public void scissor(boolean enabled, int left, int bottom, int width, int height) { called("restore"); }
	}
}
