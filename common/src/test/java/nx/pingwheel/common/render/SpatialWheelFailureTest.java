package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.client.spatial.SpatialMenu;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.render.SpatialOverlayRenderer.FramePainter;
import nx.pingwheel.common.render.SpatialOverlayRenderer.NodeLayout;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise the production frame boundary and native row painter without a GL context. */
@NotNullByDefault
class SpatialWheelFailureTest {
	private static final SpatialOverlayRenderer.Style STYLE = new SpatialOverlayRenderer.Style(100, 100, 1, 1, 55, 1, false, true);
	private static final StringSplitter FONT = new StringSplitter((code, style) -> 6);

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	private static SpatialController.Snapshot radial() {
		var controller = new SpatialController(SpatialMenu.of("root", SpatialMenu.Choice.leaf("private-choice", "OK", "ok").withSector(0, 360)),
			new SpatialController.Tuning(8, 20, 1000, false, 500));
		controller.start(0);
		return controller.snapshot();
	}

	private static SpatialInventoryView inventory(boolean icon) {
		var name = Component.literal("Private name");
		var display = icon ? new SpatialInventoryView.RowDisplay(name, new ItemStack(Items.STONE)) : new SpatialInventoryView.RowDisplay(name);
		return inventory(display);
	}

	private static SpatialInventoryView inventory(SpatialInventoryView.RowDisplay display) {
		var row = new SpatialInventoryView.Row("private-row", "name", 3L, "private:stone", null, SpatialInventoryView.Status.READY, null, display);
		return new SpatialInventoryView("list", true, List.of(row), 0, 0, 1, true, SpatialInventoryView.Status.READY, 0, 0);
	}

	@NotNullByDefault
	private static final class Painter implements FramePainter {
		final List<String> calls = new ArrayList<>();
		final IllegalStateException failure = new IllegalStateException("private-paint");
		String failAt = "";
		private void call(String operation) {
			calls.add(operation);
			if (failAt.equals(operation)) throw failure;
		}
		@Override public int lineHeight() { return 9; }
		@Override public StringSplitter splitter() { return FONT; }
		@Override public int width(FormattedText text) {
			call(calls.contains("sector") ? "late-width" : "width");
			return (int) FONT.stringWidth(text);
		}
		@Override public void flush() { call("flush"); }
		@Override public void finish() { call("finish"); }
		@Override public void connector(SpatialOverlayRenderer.GuideLine line, double alpha) { call("connector"); }
		@Override public boolean paint(SpatialOverlayTransitions.State<VisualKey, Paint> state, @Nullable NodeLayout layout,
			SpatialOverlayRenderer.Style style) {
			call(state.key().kind());
			return true;
		}
	}

	private static void draw(SpatialOverlayRenderer.Session session, FramePainter painter) {
		session.drawFrame(radial(), null, choice -> Component.literal("test"), null, STYLE, 0, null, 320, 240, painter);
	}

	@Test void measurementBeforeTheFirstPaintCanBeDiscardedAndNeverSubmitsOrAcknowledges() {
		var session = new SpatialOverlayRenderer.Session();
		draw(session, new Painter());
		assertTrue(session.paintedChoiceIds().contains("private-choice"));
		var painter = new Painter();
		painter.failAt = "width";
		var signal = assertThrows(WheelLayoutFailure.class, () -> draw(session, painter));
		assertSame(painter.failure, signal.getCause());
		assertEquals(WheelLayoutFailure.Stage.NODE, signal.stage());
		assertEquals(List.of("width"), painter.calls);
		assertTrue(session.paintedChoiceIds().isEmpty());
		session.reset();
		assertFalse(session.isAnimating());
		draw(session, new Painter());
		assertTrue(session.paintedChoiceIds().contains("private-choice"));
	}

	@ParameterizedTest @ValueSource(strings = {"sector", "late-width", "node", "flush", "finish"})
	void onceDrawingStartsTheFirstFailureEscapesUnchangedWithNoFurtherSubmission(String operation) {
		var painter = new Painter();
		painter.failAt = operation;
		var session = new SpatialOverlayRenderer.Session();
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertSame(painter.failure, assertThrows(IllegalStateException.class, () -> draw(session, painter)));
			assertEquals(operation, painter.calls.getLast());
			assertTrue(session.paintedChoiceIds().isEmpty());
			assertEquals(1, logs.operation("private-paint").size());
			var event = logs.operation("site=selector/draw").getFirst();
			assertEquals(Level.ERROR, event.getLevel());
			String stage = switch (operation) {
				case "node" -> "text-node";
				case "sector" -> "sector";
				case "late-width" -> "node-layout";
				default -> "batch-submit";
			};
			String text = event.getMessage().getFormattedMessage();
			assertTrue(text.contains("stage=" + stage), text);
			assertEquals(operation.equals("node") || operation.equals("sector"), text.contains("private-choice"));
		}
	}

	@Test void normalEscapingFailureHasTheSafeStageButNoOriginalDetail() {
		var painter = new Painter(); painter.failAt = "node";
		try (var logs = new DiagnosticLogCapture()) {
			assertSame(painter.failure, assertThrows(IllegalStateException.class, () -> draw(new SpatialOverlayRenderer.Session(), painter)));
			var report = logs.operation("site=selector/draw").getFirst();
			assertEquals(Level.ERROR, report.getLevel());
			String text = report.getMessage().getFormattedMessage();
			assertTrue(text.contains("handling=text-node"));
			assertFalse(text.contains("private-") || text.contains("IllegalStateException"));
			assertNull(report.getThrown());
		}
	}

	@Test void rowMeasurementPreservesOnlyTheOffendingRowAndTheOriginalCause() {
		var failure = new IllegalStateException("font-broken");
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			var signal = assertThrows(WheelLayoutFailure.class, () -> SpatialInventoryLayout.measureForInput(
				inventory(false), 320, 240, 9, 1, .6, .5, text -> {
					if (text.getString().equals("Private name")) throw failure;
					return 8;
				}));
			assertSame(failure, signal.getCause());
			signal.report(true, false);
			String text = logs.operation("site=selector/row-measurement").getFirst().getMessage().getFormattedMessage();
			assertTrue(text.contains("rowId=private-row") && text.contains("itemId=private:stone") && text.contains("font-broken"));
			assertFalse(text.contains("Private name"));
		}
	}

	@NotNullByDefault
	private static final class RowFont extends Font {
		private final RecordingWheelGraphics graphics;
		private final Runnable afterGlyph;
		private int flushesAtRow = -1, restoresAtRow = -1;

		RowFont(RecordingWheelGraphics graphics, Runnable afterGlyph) {
			super(id -> { throw new AssertionError("no glyph rasterization"); }, false);
			this.graphics = graphics;
			this.afterGlyph = afterGlyph;
		}

		@Override public int width(FormattedText text) { return (int) FONT.stringWidth(text); }
		@Override public StringSplitter getSplitter() { return FONT; }
		@Override public int drawInBatch(FormattedCharSequence label, float x, float y, int color, boolean shadow,
			Matrix4f matrix, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
			StringBuilder text = new StringBuilder();
			label.accept((index, style, code) -> { text.appendCodePoint(code); return true; });
			if (text.toString().startsWith("Private")) {
				flushesAtRow = graphics.flushCalls();
				restoresAtRow = graphics.scissorRestores();
				buffers.getBuffer(RecordingWheelGraphics.foreignType()).addVertex(matrix, x, y, 0).setColor(color);
				afterGlyph.run();
			}
			return 0;
		}
	}

	private static void assertRowError(DiagnosticLogCapture logs, String stage) {
		@Unmodifiable List<LogEvent> reports = logs.operation("site=selector/draw");
		assertEquals(1, reports.size());
		assertEquals(Level.ERROR, reports.getFirst().getLevel());
		String text = reports.getFirst().getMessage().getFormattedMessage();
		assertTrue(text.contains("stage=" + stage) && text.contains("rowId=private-row") && text.contains("itemId=private:stone"), text);
	}

	@ParameterizedTest @ValueSource(strings = {"hud-head", "unknown", "managed"})
	@SuppressWarnings("deprecation") // Exercise the stock drawManaged lifecycle, including its exceptional exit.
	void failedRowTextOnlyRestoresAKnownUnmanagedClipAndNeverDrainsPartialGlyphs(String entry) throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var failure = new IllegalStateException("font-draw");
		var font = new RowFont(graphics, () -> { throw failure; });
		var session = new SpatialOverlayRenderer.Session(() -> font);
		Runnable ordinary = () -> session.drawFrame(graphics, null, inventory(false), null, null, STYLE, 0, null);
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertSame(failure, assertThrows(IllegalStateException.class, () -> {
				switch (entry) {
					case "hud-head" -> session.drawFrame(graphics, null, inventory(false), null, null, STYLE, 0, null,
						SpatialOverlayRenderer.FrameEntry.UNMANAGED_HUD_HEAD);
					case "unknown" -> ordinary.run();
					case "managed" -> graphics.drawManaged(ordinary);
				}
			}));
			boolean restored = entry.equals("hud-head");
			assertEquals(font.restoresAtRow + (restored ? 1 : 0), graphics.scissorRestores());
			assertEquals(restored, assertInstanceOf(RecordingWheelGraphics.ClipChange.class, graphics.events().getLast()).clip() == null);
			assertEquals(font.flushesAtRow, graphics.flushCalls());
			assertEquals(1, graphics.pendingGlyphs(), "leave the failed draw's partial glyph in the host queue");
			assertTrue(graphics.pose().clear());
			assertRowError(logs, "row-text");
		}
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void unmanagedCleanupSuppressesOnlyADistinctFailure(boolean sameFailure) throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var failure = new IllegalStateException("font-draw");
		var cleanup = sameFailure ? failure : new IllegalStateException("clip-restore");
		var font = new RowFont(graphics, () -> {
			graphics.failWhenRestoringScissor(cleanup);
			throw failure;
		});
		var session = new SpatialOverlayRenderer.Session(() -> font);
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertSame(failure, assertThrows(IllegalStateException.class, () -> session.drawFrame(graphics, null,
				inventory(false), null, null, STYLE, 0, null, SpatialOverlayRenderer.FrameEntry.UNMANAGED_HUD_HEAD)));
			assertEquals(sameFailure ? 0 : 1, failure.getSuppressed().length);
			if (!sameFailure) assertSame(cleanup, failure.getSuppressed()[0]);
			assertEquals(font.restoresAtRow + 1, graphics.scissorRestores());
			assertEquals(font.flushesAtRow, graphics.flushCalls());
			assertTrue(graphics.pose().clear());
			assertRowError(logs, "row-text");
		}
	}

	@Test void normalClipCloseFailureIsNotRetriedAsTextCleanup() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var failure = new IllegalStateException("clip-close");
		var font = new RowFont(graphics, () -> graphics.failWhenRestoringScissor(failure));
		var session = new SpatialOverlayRenderer.Session(() -> font);
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertSame(failure, assertThrows(IllegalStateException.class, () -> session.drawFrame(graphics, null,
				inventory(false), null, null, STYLE, 0, null, SpatialOverlayRenderer.FrameEntry.UNMANAGED_HUD_HEAD)));
			assertEquals(font.restoresAtRow + 1, graphics.scissorRestores());
			assertEquals(0, graphics.pendingGlyphs(), "successful unmanaged drawString submits before closing the clip");
			assertTrue(graphics.pose().clear());
			assertRowError(logs, "text-clip");
		}
	}

	@Test void throwingRowIconCopyIsIsolatedAndReportedOnceWithoutEscapingDrawing() throws ReflectiveOperationException {
		var observations = new SpatialItemIconRenderer.Observations();
		var row = inventory(true).rows().getFirst();
		var failure = new IllegalStateException("icon-copy-sentinel");
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertSame(ItemStack.EMPTY, observations.icon(row, () -> { throw failure; }));
			assertEquals(1, logs.operation("site=selector/item-model").size());
			var event = logs.operation("site=selector/item-model").getFirst();
			assertEquals(Level.WARN, event.getLevel());
			String report = event.getMessage().getFormattedMessage();
			assertTrue(report.contains("stage=item-copy") && report.contains("rowId=private-row")
				&& report.contains("itemId=private:stone") && report.contains("icon-copy-sentinel"), report);
			assertTrue(logs.operation("site=selector/item-icon").isEmpty(),
				"one WARN carries the exception without an immediate duplicate DEBUG summary");
			assertEquals(3L, row.count(), "quantity retained");
			assertEquals("Private name", row.display().name().getString(), "row text retained");
			assertTrue(logs.operation("site=selector/draw").isEmpty());
			observations.rendered(row);
			assertEquals(1, logs.operation("handling=recovered").size(), "recovery history follows the reported warning");
		}
	}

	@Test void noMinecraftItemModelLeavesTheNativeRowNameAndQuantityClippedAndPainted() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var session = new SpatialOverlayRenderer.Session();
		var inventory = inventory(true);
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			for (int i = 0; i < 2; i++) session.drawFrame(null, inventory, null, null, STYLE, i, null, 640, 360,
				SpatialOverlayRenderer.nativePainter(graphics, new RecordingWheelGraphics.MarkerFont()));
			assertTrue(logs.operation("site=selector/item-model").isEmpty());
			String report = logs.operation("site=selector/item-icon").getFirst().getMessage().getFormattedMessage();
			assertTrue(report.contains("rowId=private-row") && report.contains("itemId=private:stone"));
			assertEquals(1, logs.operation("site=selector/item-icon").size());
			assertTrue(logs.operation("site=selector/draw").isEmpty());
			assertTrue(graphics.batches().stream().filter(batch -> batch.clip() != null).count() >= 4);
			assertTrue(graphics.pose().clear());
		}
	}

	@Test void throwingModelLookupIsRateLimitedWithoutSuppressingAnIndependentChangeToMissing() {
		var observations = new SpatialItemIconRenderer.Observations();
		var row = inventory(false).rows().getFirst();
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			for (int i = 0; i < 2; i++) assertNull(observations.lookup(row, () -> { throw new LinkageError("model-sentinel"); }));
			assertEquals(1, logs.operation("model-sentinel").size());
			var event = logs.operation("site=selector/item-model").getFirst();
			assertEquals(Level.WARN, event.getLevel());
			String report = event.getMessage().getFormattedMessage();
			assertTrue(report.contains("rowId=private-row") && report.contains("itemId=private:stone"));
			assertNull(observations.lookup(row, () -> null));
			assertTrue(logs.operation("handling=lookup-failed").isEmpty(),
				"the exception has one WARN report and no immediate duplicate DEBUG summary");
			assertEquals(1, logs.operation("handling=model-missing").size());
		}
	}

	@Test void queuedDecorationFailureAtTheIconBoundaryIsNotBlamedOnThatRow() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.failWhenSubmitting(SpatialOverlayRenderer.BORDER_SELECTED_FALLBACK);
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			var session = new SpatialOverlayRenderer.Session();
			assertThrows(IllegalStateException.class, () -> session.drawFrame(null, inventory(true), null, null,
				STYLE, 0, null, 640, 360, SpatialOverlayRenderer.nativePainter(graphics, new RecordingWheelGraphics.MarkerFont())));
			assertEquals(1, logs.operation("site=selector/draw").size());
			String text = logs.operation("site=selector/draw").getFirst().getMessage().getFormattedMessage();
			assertTrue(text.contains("stage=batch-submit"), text);
			assertFalse(text.contains("rowId=") || text.contains("itemId="));
			assertTrue(logs.operation("site=selector/item-model").isEmpty());
			assertTrue(graphics.pose().clear());
		}
	}

	@Test void missingIconRecoversOnlyAfterThatSameRowActuallyRendered() {
		var observations = new SpatialItemIconRenderer.Observations();
		var row = inventory(false).rows().getFirst();
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			assertNull(observations.lookup(row, () -> null));
			assertNull(observations.lookup(row, () -> null));
			assertTrue(logs.operation("site=selector/item-model").isEmpty());
			assertEquals(1, logs.operation("handling=model-missing").size());
			assertEquals("available", observations.lookup(row, () -> "available"));
			assertTrue(logs.operation("handling=recovered").isEmpty());
			observations.rendered(row); observations.rendered(row);
			assertEquals(1, logs.operation("handling=recovered").size());
		}
	}
}
