package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import nx.pingwheel.common.client.SelectionToggleNoticeState;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class SelectionToggleNoticeRendererDiagnosticsTest {
	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }
	@BeforeEach void resetDiagnostics() {
		SelectionToggleNoticeDiagnostics.resetForTesting();
	}

	@Test
	void textFailureIsReportedOnceAndPropagatesTheOriginalFailure() throws Exception {
		try (var fixture = new Fixture()) {
			for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
				var graphics = new RecordingWheelGraphics();
				var state = shownState();
				var host = new Host();
				var failure = new IllegalStateException("private-notice-message");
				host.failTextCall = 1;
				host.failure = failure;
				try (var logs = new DiagnosticLogCapture(profile)) {
					var thrown = assertThrows(IllegalStateException.class,
						() -> SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host));
					assertSame(failure, thrown);
					assertEquals(List.of("blend", "color", "text", "color"), host.calls);
					assertTrue(graphics.pose().clear());
					assertEquals(1, logs.events().size());
					var event = logs.operation("site=selection-toggle-notice/draw").getFirst();
					assertEquals(Level.ERROR, event.getLevel());
					var text = event.getMessage().getFormattedMessage();
					assertTrue(text.contains("handling=text"), text);
					assertEquals(profile != LoggingProfile.NORMAL, text.contains("private-notice-message"), text);
					assertEquals(profile != LoggingProfile.NORMAL, text.contains("kind=MARK_TRANSPARENT_BLOCKS"), text);
					assertEquals(profile != LoggingProfile.NORMAL, text.contains("stage=text"), text);
					if (profile == LoggingProfile.NORMAL) {
						assertTrue(text.contains("failure=invalid-state"), text);
						assertFalse(text.contains("MARK_TRANSPARENT_BLOCKS"), text);
					}
					assertNull(event.getThrown());
				}
			}
		}
	}

	@Test
	void cleanupFailureKeepsTheFirstTextFailureAndPropagatesItUnwrapped() throws Exception {
		try (var fixture = new Fixture()) {
			var graphics = new RecordingWheelGraphics();
			var host = new Host();
			var primary = new IllegalStateException("private-notice-message");
			var cleanup = new IllegalArgumentException("private-cleanup-message");
			host.failTextCall = 1;
			host.failColorCall = 2;
			host.failure = primary;
			host.cleanupFailure = cleanup;
			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				var thrown = assertThrows(IllegalStateException.class,
					() -> SelectionToggleNoticeRenderer.draw(graphics, shownState(), 100, 0L, host));
				assertSame(primary, thrown);
				assertEquals(1, thrown.getSuppressed().length);
				assertSame(cleanup, thrown.getSuppressed()[0]);
				assertTrue(graphics.pose().clear());
				assertEquals(1, logs.events().size());
				var text = logs.operation("site=selection-toggle-notice/draw").getFirst().getMessage().getFormattedMessage();
				assertTrue(text.contains("handling=text"), text);
				assertTrue(text.contains("stage=text"), text);
				assertTrue(text.contains("private-notice-message"), text);
			}
		}
	}

	@Test
	void cleanupOnlyFailureIsReportedWithCleanupStageAndStillPopsThePose() throws Exception {
		try (var fixture = new Fixture()) {
			var graphics = new RecordingWheelGraphics();
			var host = new Host();
			var failure = new IllegalArgumentException("private-cleanup-message");
			host.failColorCall = 2;
			host.failure = failure;
			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				var thrown = assertThrows(IllegalArgumentException.class,
					() -> SelectionToggleNoticeRenderer.draw(graphics, shownState(), 100, 0L, host));
				assertSame(failure, thrown);
				assertEquals(List.of("blend", "color", "text", "text", "color"), host.calls);
				assertTrue(graphics.pose().clear());
				assertEquals(1, logs.events().size());
				var text = logs.operation("site=selection-toggle-notice/draw").getFirst().getMessage().getFormattedMessage();
				assertTrue(text.contains("handling=cleanup"), text);
				assertTrue(text.contains("stage=cleanup"), text);
			}
		}
	}

	@Test
	void blendFailureRunsCleanupOnceAndPropagatesTheOriginalFailure() throws Exception {
		try (var fixture = new Fixture()) {
			var graphics = new RecordingWheelGraphics();
			var host = new Host();
			var failure = new IllegalStateException("private-blend-message");
			host.failBlend = true;
			host.failure = failure;
			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				var thrown = assertThrows(IllegalStateException.class,
					() -> SelectionToggleNoticeRenderer.draw(graphics, shownState(), 100, 0L, host));
				assertSame(failure, thrown);
				assertEquals(List.of("blend", "color"), host.calls);
				assertTrue(graphics.pose().clear());
				assertEquals(1, logs.events().size());
				var text = logs.operation("site=selection-toggle-notice/draw").getFirst().getMessage().getFormattedMessage();
				assertTrue(text.contains("handling=blend"), text);
				assertTrue(text.contains("stage=blend"), text);
			}
		}
	}

	@Test
	void cleanupFailureReusingThePrimaryThrowableDoesNotSelfSuppress() throws Exception {
		try (var fixture = new Fixture()) {
			var graphics = new RecordingWheelGraphics();
			var host = new Host();
			var failure = new IllegalStateException("private-notice-message");
			host.failTextCall = 1;
			host.failColorCall = 2;
			host.failure = failure;
			host.cleanupFailure = failure;
			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				var thrown = assertThrows(IllegalStateException.class,
					() -> SelectionToggleNoticeRenderer.draw(graphics, shownState(), 100, 0L, host));
				assertSame(failure, thrown);
				assertEquals(0, thrown.getSuppressed().length);
				assertEquals(List.of("blend", "color", "text", "color"), host.calls);
				assertTrue(graphics.pose().clear());
				assertEquals(1, logs.events().size());
				var text = logs.operation("site=selection-toggle-notice/draw").getFirst().getMessage().getFormattedMessage();
				assertTrue(text.contains("handling=text"), text);
				assertTrue(text.contains("stage=text"), text);
			}
		}
	}

	@Test
	void preparationFailureWarnsAtNormalAndSkipsOnlyThatDraw() throws Exception {
		try (var fixture = new Fixture()) {
			var graphics = new RecordingWheelGraphics();
			var host = new Host();
			var state = shownState();
			var empty = new SelectionToggleNoticeState(() -> 0L);
			var failure = new IllegalStateException("private-width-message");
			fixture.font.widthFailure = failure;
			for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
				SelectionToggleNoticeDiagnostics.resetForTesting();
				try (var logs = new DiagnosticLogCapture(profile)) {
					SelectionToggleNoticeRenderer.draw(graphics, empty, 100, 0L, host);
					SelectionToggleNoticeRenderer.draw(graphics, state, 0, 0L, host);
					assertTrue(host.calls.isEmpty());
					assertTrue(logs.events().isEmpty());

					assertDoesNotThrow(() -> SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host));
					assertTrue(host.calls.isEmpty(), "preparation fails before pose or host state changes");
					assertTrue(graphics.pose().clear());
					assertEquals(1, logs.events().size());
					var event = logs.events().getFirst();
					assertEquals(Level.WARN, event.getLevel());
					var text = event.getMessage().getFormattedMessage();
					assertTrue(text.contains("site=selection-toggle-notice/prepare"), text);
					assertTrue(text.contains("handling=measure"), text);
					assertTrue(text.contains("skip drawing it for this frame"), text);
					assertEquals(profile != LoggingProfile.NORMAL, text.contains("private-width-message"), text);
					assertEquals(profile != LoggingProfile.NORMAL, text.contains("kind=MARK_TRANSPARENT_BLOCKS"), text);
					assertEquals(profile != LoggingProfile.NORMAL, text.contains("stage=measure"), text);
					if (profile == LoggingProfile.NORMAL) {
						assertTrue(text.contains("failure=invalid-state"), text);
						assertFalse(text.contains("MARK_TRANSPARENT_BLOCKS"), text);
					}
					assertNull(event.getThrown());
				}
			}
		}
	}

	@Test
	void repeatedPreparationFailureIsRateLimitedAndVisibleRecoveryIsReportedOnce() throws Exception {
		try (var fixture = new Fixture()) {
			var graphics = new RecordingWheelGraphics();
			var host = new Host();
			var state = shownState();
			var empty = new SelectionToggleNoticeState(() -> 0L);
			var failure = new IllegalStateException("private-width-message");
			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				fixture.font.widthFailure = failure;
				SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host);
				SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host);
				assertEquals(1, logs.events().size(), "the repeated fault adds no second WARN or summary");
				assertEquals(Level.WARN, logs.events().getFirst().getLevel());
				assertTrue(host.calls.isEmpty());

				fixture.font.widthFailure = null;
				SelectionToggleNoticeRenderer.draw(graphics, empty, 100, 0L, host);
				SelectionToggleNoticeRenderer.draw(graphics, state, 0, 0L, host);
				assertEquals(1, logs.events().size(), "absence or hidden size must not report recovery");
				assertTrue(host.calls.isEmpty());

				SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host);
				assertEquals(2, logs.events().size());
				var recovery = logs.events().getLast();
				assertEquals(Level.DEBUG, recovery.getLevel());
				var text = recovery.getMessage().getFormattedMessage();
				assertTrue(text.contains("site=selection-toggle-notice/prepare-state"), text);
				assertTrue(text.contains("handling=recovered"), text);
				assertEquals(List.of("blend", "color", "text", "text", "color"), host.calls);
				assertTrue(graphics.pose().clear());

				host.calls.clear();
				SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host);
				assertEquals(2, logs.events().size(), "recovery is reported once");
				assertEquals(List.of("blend", "color", "text", "text", "color"), host.calls);

				host.calls.clear();
				fixture.font.widthFailure = failure;
				SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host);
				assertEquals(2, logs.events().size(), "a suppressed WARN adds no event");
				assertTrue(host.calls.isEmpty());
				fixture.font.widthFailure = null;
				SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host);
				assertEquals(2, logs.events().size(), "an unreported failure records no recovery");
				assertEquals(List.of("blend", "color", "text", "text", "color"), host.calls);
			}
		}
	}

	private static SelectionToggleNoticeState shownState() {
		var state = new SelectionToggleNoticeState(() -> 0L);
		state.show(SelectionToggleNoticeState.Kind.MARK_TRANSPARENT_BLOCKS, true, 0L);
		return state;
	}

	@NotNullByDefault
	private static final class Host implements SelectionToggleNoticeRenderer.DrawHost {
		final List<String> calls = new ArrayList<>();
		boolean failBlend;
		int failColorCall;
		int failTextCall;
		int colorCalls, textCalls;
		@Nullable RuntimeException failure;
		@Nullable RuntimeException cleanupFailure;

		@Override public void enableBlend() {
			calls.add("blend");
			if (failBlend) throw failure();
		}
		@Override public void setShaderColor(float red, float green, float blue, float alpha) {
			colorCalls++;
			calls.add("color");
			if (colorCalls == failColorCall) throw cleanupFailure != null ? cleanupFailure : failure();
		}
		@Override public void drawString(GuiGraphics graphics, Font font, Component text, int x, int y, int color, boolean shadow) {
			textCalls++;
			calls.add("text");
			if (textCalls == failTextCall) throw failure();
		}
		private RuntimeException failure() {
			return java.util.Objects.requireNonNull(failure, "failure");
		}
	}

	@NotNullByDefault
	private static final class TestFont extends Font {
		@Nullable RuntimeException widthFailure;
		private TestFont() { super(id -> { throw new AssertionError("no glyph rasterization"); }, false); }
		@Override public int width(FormattedText text) {
			if (widthFailure != null) throw widthFailure;
			return 10;
		}
		@Override public int width(FormattedCharSequence text) {
			if (widthFailure != null) throw widthFailure;
			return 10;
		}
	}

	@NotNullByDefault
	private static final class Fixture implements AutoCloseable {
		private final @Nullable Minecraft previousInstance;
		final TestFont font = new TestFont();

		private Fixture() throws ReflectiveOperationException {
			var instanceField = Minecraft.class.getDeclaredField("instance");
			instanceField.setAccessible(true);
			previousInstance = (Minecraft)instanceField.get(null);
			var game = allocate(Minecraft.class);
			var fontField = Minecraft.class.getDeclaredField("font");
			fontField.setAccessible(true);
			fontField.set(game, font);
			instanceField.set(null, game);
		}

		@Override public void close() throws ReflectiveOperationException {
			var instanceField = Minecraft.class.getDeclaredField("instance");
			instanceField.setAccessible(true);
			instanceField.set(null, previousInstance);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		var unsafe = Class.forName("sun.misc.Unsafe");
		var field = unsafe.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return (T)unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
	}
}
