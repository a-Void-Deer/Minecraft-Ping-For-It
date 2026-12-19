package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceConfigurationError;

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
			for (var failure : List.<Throwable>of(new IllegalStateException("private-notice-message"),
				new ServiceConfigurationError("private-service-message"))) {
				for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
					var graphics = new RecordingWheelGraphics();
					var state = shownState();
					var host = new Host();
					host.failTextCall = 1;
					host.failure = failure;
					try (var logs = new DiagnosticLogCapture(profile)) {
						var thrown = assertThrows(Throwable.class,
							() -> SelectionToggleNoticeRenderer.draw(graphics, state, 100, 0L, host));
						assertSame(failure, thrown);
						assertEquals(0, thrown.getSuppressed().length);
						assertEquals(List.of("blend", "color", "text", "color"), host.calls);
						assertTrue(graphics.pose().clear());
						assertEquals(1, logs.events().size());
						var event = logs.operation("site=selection-toggle-notice/draw").getFirst();
						assertEquals(Level.ERROR, event.getLevel());
						var text = event.getMessage().getFormattedMessage();
						assertTrue(text.contains("handling=text"), text);
						assertEquals(profile != LoggingProfile.NORMAL, text.contains(failure.getMessage()), text);
						assertEquals(profile != LoggingProfile.NORMAL, text.contains("kind=MARK_TRANSPARENT_BLOCKS"), text);
						assertEquals(profile != LoggingProfile.NORMAL, text.contains("stage=text"), text);
						if (profile == LoggingProfile.NORMAL) {
							assertTrue(text.contains(failure instanceof RuntimeException
								? "failure=invalid-state" : "failure=type-"), text);
							assertFalse(text.contains("MARK_TRANSPARENT_BLOCKS"), text);
						}
						assertNull(event.getThrown());
					}
				}
			}
		}
	}

	@Test
	void cleanupFailureKeepsTheFirstTextFailureAndSuppressesADistinctCleanup() throws Exception {
		try (var fixture = new Fixture()) {
			for (var failures : List.of(
				new FailurePair(new IllegalStateException("private-notice-message"),
					new IllegalArgumentException("private-cleanup-message")),
				new FailurePair(new ServiceConfigurationError("private-service-message"),
					new ServiceConfigurationError("private-cleanup-message")))) {
				var graphics = new RecordingWheelGraphics();
				var host = new Host();
				host.failTextCall = 1;
				host.failColorCall = 2;
				host.failure = failures.primary();
				host.cleanupFailure = failures.cleanup();
				try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
					var thrown = assertThrows(Throwable.class,
						() -> SelectionToggleNoticeRenderer.draw(graphics, shownState(), 100, 0L, host));
					assertSame(failures.primary(), thrown);
					assertEquals(1, thrown.getSuppressed().length);
					assertSame(failures.cleanup(), thrown.getSuppressed()[0]);
					assertEquals(List.of("blend", "color", "text", "color"), host.calls);
					assertTrue(graphics.pose().clear());
					assertEquals(1, logs.events().size());
					var text = logs.operation("site=selection-toggle-notice/draw").getFirst().getMessage().getFormattedMessage();
					assertTrue(text.contains("handling=text"), text);
					assertTrue(text.contains("stage=text"), text);
					assertTrue(text.contains(failures.primary().getMessage()), text);
					assertTrue(text.contains(failures.cleanup().getMessage()), text);
				}
			}
		}
	}

	@Test
	void cleanupOnlyFailureIsReportedWithCleanupStageAndStillPopsThePose() throws Exception {
		try (var fixture = new Fixture()) {
			for (var failure : List.<Throwable>of(new IllegalArgumentException("private-cleanup-message"),
				new ServiceConfigurationError("private-cleanup-message"))) {
				var graphics = new RecordingWheelGraphics();
				var host = new Host();
				host.failColorCall = 2;
				host.failure = failure;
				try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
					var thrown = assertThrows(Throwable.class,
						() -> SelectionToggleNoticeRenderer.draw(graphics, shownState(), 100, 0L, host));
					assertSame(failure, thrown);
					assertEquals(List.of("blend", "color", "text", "text", "color"), host.calls);
					assertTrue(graphics.pose().clear());
					assertEquals(1, logs.events().size());
					var event = logs.operation("site=selection-toggle-notice/draw").getFirst();
					assertEquals(Level.ERROR, event.getLevel());
					var text = event.getMessage().getFormattedMessage();
					assertTrue(text.contains("handling=cleanup"), text);
					assertTrue(text.contains("stage=cleanup"), text);
				}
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
			for (var failure : List.<Throwable>of(new IllegalStateException("private-notice-message"),
				new ServiceConfigurationError("private-notice-message"))) {
				var graphics = new RecordingWheelGraphics();
				var host = new Host();
				host.failTextCall = 1;
				host.failColorCall = 2;
				host.failure = failure;
				host.cleanupFailure = failure;
				try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
					var thrown = assertThrows(Throwable.class,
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
	}

	@SuppressWarnings("removal") // ThreadDeath must bypass reporting just like VM failures.
	@Test
	void fatalFailureStillCleansUpWithoutReportingAndIsNotReplacedByCleanupFailure() throws Exception {
		try (var fixture = new Fixture()) {
			for (boolean fatalDuringCleanup : List.of(false, true)) {
				for (Error fatal : List.of(new OutOfMemoryError("private-fatal"), new ThreadDeath())) {
					var graphics = new RecordingWheelGraphics();
					var host = new Host();
					var cleanup = new IllegalStateException("private-cleanup-message");
					host.failTextCall = fatalDuringCleanup ? 0 : 1;
					host.failColorCall = 2;
					host.failure = fatal;
					host.cleanupFailure = fatalDuringCleanup ? null : cleanup;
					try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
						var thrown = assertThrows(Throwable.class,
							() -> SelectionToggleNoticeRenderer.draw(graphics, shownState(), 100, 0L, host));
						assertSame(fatal, thrown);
						assertEquals(fatalDuringCleanup ? List.of("blend", "color", "text", "text", "color")
							: List.of("blend", "color", "text", "color"), host.calls);
						assertTrue(graphics.pose().clear());
						assertTrue(logs.events().isEmpty(), "fatal errors must not initiate diagnostics");
						assertEquals(fatalDuringCleanup ? 0 : 1, thrown.getSuppressed().length);
						if (!fatalDuringCleanup) assertSame(cleanup, thrown.getSuppressed()[0]);
					}
				}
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
	private record FailurePair(Throwable primary, Throwable cleanup) {}

	@NotNullByDefault
	private static final class Host implements SelectionToggleNoticeRenderer.DrawHost {
		final List<String> calls = new ArrayList<>();
		boolean failBlend;
		int failColorCall;
		int failTextCall;
		int colorCalls, textCalls;
		@Nullable Throwable failure;
		@Nullable Throwable cleanupFailure;

		@Override public void enableBlend() {
			calls.add("blend");
			if (failBlend) throwUnchecked(failure());
		}
		@Override public void setShaderColor(float red, float green, float blue, float alpha) {
			colorCalls++;
			calls.add("color");
			if (colorCalls == failColorCall) throwUnchecked(cleanupFailure != null ? cleanupFailure : failure());
		}
		@Override public void drawString(GuiGraphics graphics, Font font, Component text, int x, int y, int color, boolean shadow) {
			textCalls++;
			calls.add("text");
			if (textCalls == failTextCall) throwUnchecked(failure());
		}
		private Throwable failure() {
			return java.util.Objects.requireNonNull(failure, "failure");
		}
		private static void throwUnchecked(Throwable thrown) {
			if (thrown instanceof RuntimeException runtime) throw runtime;
			if (thrown instanceof Error error) throw error;
			throw new AssertionError(thrown);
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
