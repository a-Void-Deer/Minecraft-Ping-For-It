package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import nx.pingwheel.common.CommonClient;
import nx.pingwheel.common.client.marker.HudSource;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.render.InventoryTrackingRenderer.Line;
import nx.pingwheel.common.render.InventoryTrackingRenderer.MarkerLines;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class InventoryTrackingRendererDiagnosticsTest {
	private static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath("pingforit", "tracking_diagnostics_font");

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test
	void trackingOnlyPaintUsesOneAllocationAcrossChannelsAndGreyOverridesTheSupplyingTint() throws Exception {
		@NotNull RecordingWheelGraphics graphics = new RecordingWheelGraphics();
		@NotNull ClientConfig config = new ClientConfig();
		config.setMaxTargetInfoLines(3);
		config.setMarkerContentColorEnabled(true);
		int first = 0xFF123456, second = 0xFF654321;
		@NotNull Line stone = new Line("Stone", null, null, null, null, false);
		@NotNull MarkerLines marker = new MarkerLines(new MarkerId(1), new Target.LocationTarget("minecraft:overworld", 0, 0, 0),
			10, 120, 1f, false, List.of(new HudSource<>(new MarkerId(3), first, List.of(stone)),
				new HudSource<>(new MarkerId(2), second, List.of(stone, new Line("History", null, null, null, null, true))),
				new HudSource<>(new MarkerId(1), 0xFF112233, List.of(new Line("Overflow", null, null, null, null, false)))));
		@NotNull MarkerHudFrame hud = new MarkerHudFrame(List.of(), List.of(marker), config);
		@NotNull TestFont font = new TestFont();
		InventoryTrackingRenderer.draw(graphics, hud, new MarkerHudLayout(config, font), 1.0, (type, mesh, tint) -> {}, new Depth());
		assertEquals(List.of("Stone", "Stone", "History"), font.measured);
		assertEquals(List.of(first, second, 0xFF7A7A7A), font.colors);
		assertEquals(List.of(new MarkerId(3), new MarkerId(2), new MarkerId(2)),
			hud.trackingRows(marker).stream().map(MarkerHudFrame.TrackingRow::sourceId).toList());
	}

	@Test
	void failedWidthLeavesTheRowBlankWithoutRemeasuringOrMovingFollowingRows() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var font = new TestFont();
		var layout = new MarkerHudLayout(new ClientConfig(), font);
		var hud = hud(
			new InventoryTrackingRenderer.Line("First", null, null, null, null, false),
			new InventoryTrackingRenderer.Line("Middle", null, null, null, null, false),
			new InventoryTrackingRenderer.Line("Last", null, null, null, null, false),
			new InventoryTrackingRenderer.Line("Overflow", null, null, null, null, false));
		InventoryTrackingRenderer.draw(graphics, hud, layout, 1.0, (type, mesh, tint) -> {}, new Depth());
		assertEquals(3, font.rowPositions.size());
		float first = font.rowPositions.getFirst(), last = font.rowPositions.getLast();
		font.failMiddle = true;
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			for (int frame = 0; frame < 2; frame++) {
				font.measured.clear();
				font.rowPositions.clear();
				var backgroundVertices = new AtomicInteger();
				InventoryTrackingRenderer.draw(graphics, hud, layout, 1.0, (type, mesh, tint) -> {
					if (type == RenderType.gui()) backgroundVertices.addAndGet(mesh.drawState().vertexCount());
				}, new Depth());
				assertEquals(List.of("First", "Middle", "Last"), font.measured);
				assertEquals(List.of(first, last), font.rowPositions);
				assertEquals(2 * 4, backgroundVertices.get(), "only the two surviving rows have backings");
				assertTrue(graphics.pose().clear());
			}
			assertEquals(1, logs.events().size(), "the repeated measurement failure is rate-limited");
			var event = logs.operation("handling=row-omitted").getFirst();
			assertEquals(Level.WARN, event.getLevel());
			var text = event.getMessage().getFormattedMessage();
			assertTrue(text.contains("stage=measure") && text.contains("private-width"), text);
		}
	}

	@Test
	void emptyHudClearsPendingLayoutFailureWithoutReportingRecovery() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var hud = stoneHud();
		@Nullable var previousGame = CommonClient.Game;
		CommonClient.Game = null;
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			InventoryTrackingRenderer.draw(graphics, hud);
			assertEquals(1, logs.events().size());
			assertEquals(Level.WARN, logs.operation("handling=layout-skipped").getFirst().getLevel());

			InventoryTrackingRenderer.draw(graphics, hud());
			assertEquals(1, logs.events().size(), "an empty HUD clears a pending layout failure without a report");

			InventoryTrackingRenderer.draw(graphics, hud, layout(), 1.0, (type, mesh, tint) -> {}, new Depth());
			assertEquals(1, logs.events().size(), "a cleared failure is not reported recovered later");
		} finally {
			CommonClient.Game = previousGame;
			InventoryTrackingDiagnostics.unavailable();
		}
	}

	@Test
	void failedMeasurementsAreNotALayoutRecoveryUntilALabelIsActuallyDrawn() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var font = new TestFont();
		var layout = new MarkerHudLayout(new ClientConfig(), font);
		var hud = stoneHud();
		@Nullable var previousGame = CommonClient.Game;
		CommonClient.Game = null;
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			InventoryTrackingRenderer.draw(graphics, hud);
			assertEquals(1, logs.events().size());
			assertEquals(Level.WARN, logs.operation("handling=layout-skipped").getFirst().getLevel());

			font.failAll = true;
			var backgroundVertices = new AtomicInteger();
			InventoryTrackingRenderer.draw(graphics, hud, layout, 1.0, (type, mesh, tint) -> {
				if (type == RenderType.gui()) backgroundVertices.addAndGet(mesh.drawState().vertexCount());
			}, new Depth());
			assertTrue(font.rowPositions.isEmpty(), "every measurement failure leaves no label");
			assertEquals(0, backgroundVertices.get(), "no label leaves no backing");
			assertEquals(1, logs.operation("handling=row-omitted").size());
			assertTrue(logs.operation("handling=recovered").isEmpty(), "an empty HUD is not a layout recovery");
			assertTrue(graphics.pose().clear());

			font.failAll = false;
			InventoryTrackingRenderer.draw(graphics, hud, layout, 1.0, (type, mesh, tint) -> {
				if (type == RenderType.gui()) backgroundVertices.addAndGet(mesh.drawState().vertexCount());
			}, new Depth());
			assertEquals(1, font.rowPositions.size());
			assertEquals(4, backgroundVertices.get());
			var recovered = logs.operation("handling=recovered").getFirst().getMessage().getFormattedMessage();
			assertTrue(recovered.contains("previousStage=font"), recovered);
			assertEquals(3, logs.events().size(), "layout warning, label warning and the actual recovery");
		} finally {
			CommonClient.Game = previousGame;
			InventoryTrackingDiagnostics.unavailable();
		}
	}

	@Test
	void missingDrawInputsSkipTheBatchAndOnlyACompletedDrawReportsRecovery() throws Exception {
		var graphics = new RecordingWheelGraphics();
		var depth = new Depth();
		var hud = stoneHud();
		@Nullable var previousGame = CommonClient.Game;
		CommonClient.Game = null;
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			InventoryTrackingRenderer.draw(graphics, hud);
			assertEquals(0, graphics.flushCalls());
			assertTrue(graphics.pose().clear());
			assertEquals(1, logs.events().size());
			assertEquals(Level.WARN, logs.operation("handling=layout-skipped").getFirst().getLevel());
			InventoryTrackingDiagnostics.framePrepared();
			assertEquals(1, logs.events().size(), "world-frame preparation is not a HUD layout retry");
			for (int i = 0; i < 2; i++) {
				InventoryTrackingRenderer.draw(graphics, hud, layout(), 1.0, (type, mesh, tint) -> {}, depth);
			}
			assertEquals(2, depth.restores);
			assertEquals(1, logs.operation("handling=recovered").size());
			assertEquals(2, logs.events().size());
		} finally {
			CommonClient.Game = previousGame;
			InventoryTrackingDiagnostics.unavailable();
		}
	}

	@Test
	void batchSubmitFailureIsReportedOnceAndPropagatesTheOriginalFailure() throws Exception {
		var hud = stoneHud();
		for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
			var graphics = new RecordingWheelGraphics();
			var depth = new Depth();
			var submissions = new AtomicInteger();
			var failure = new IllegalStateException("private-batch-message");
			try (var logs = new DiagnosticLogCapture(profile)) {
				var thrown = assertThrows(IllegalStateException.class, () -> InventoryTrackingRenderer.draw(
					graphics, hud, layout(), 1.0, (type, mesh, tint) -> {
						submissions.incrementAndGet();
						throw failure;
					}, depth));
				assertSame(failure, thrown);
				assertEquals(1, submissions.get(), "a failed batch is not submitted again during cleanup");
				assertEquals(1, logs.events().size());
				var event = logs.operation("site=inventory-tracking/draw").getFirst();
				assertEquals(Level.ERROR, event.getLevel());
				var text = event.getMessage().getFormattedMessage();
				assertTrue(text.contains("handling=batch-submit"), text);
				assertEquals(profile != LoggingProfile.NORMAL, text.contains("private-batch-message"), text);
				assertEquals(profile != LoggingProfile.NORMAL, text.contains("stage=batch-submit"), text);
				assertFalse(text.contains("Stone"), "the diagnostic never lists ordinary items");
				if (profile == LoggingProfile.NORMAL) assertTrue(text.contains("failure=invalid-state"), text);
				assertNull(event.getThrown());
				assertTrue(graphics.pose().clear());
				assertEquals(1, depth.restores);
			}
		}
	}

	@Test
	void cleanupFailureIsReportedOnceWithCleanupStageAndPropagatesUnwrapped() throws Exception {
		var hud = stoneHud();
		var graphics = new RecordingWheelGraphics();
		var failure = new IllegalStateException("private-cleanup-message");
		var depth = new Depth();
		depth.restoreFailure = failure;
		var submissions = new AtomicInteger();
		depth.observeSubmissions = submissions;
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			var thrown = assertThrows(IllegalStateException.class, () -> InventoryTrackingRenderer.draw(
				graphics, hud, layout(), 1.0,
				(type, mesh, tint) -> submissions.incrementAndGet(), depth));
			assertSame(failure, thrown);
			assertEquals(depth.submissionsAtRestore, submissions.get(), "cleanup never replays queued geometry");
			assertTrue(submissions.get() > 0, "geometry was submitted before cleanup failed");
			assertEquals(1, depth.restores);
			assertEquals(1, logs.events().size());
			var event = logs.operation("site=inventory-tracking/draw").getFirst();
			assertEquals(Level.ERROR, event.getLevel());
			var text = event.getMessage().getFormattedMessage();
			assertTrue(text.contains("handling=cleanup"), text);
			assertTrue(text.contains("stage=cleanup"), text);
			assertTrue(text.contains("private-cleanup-message"), text);
			assertTrue(graphics.pose().clear());
		}
	}

	@Test
	void emptyHudDoesNotTouchGameOrLog() throws Exception {
		@Nullable var previousGame = CommonClient.Game;
		CommonClient.Game = null;
		try (var logs = new DiagnosticLogCapture()) {
			assertDoesNotThrow(() -> InventoryTrackingRenderer.draw(new RecordingWheelGraphics(), hud()));
			assertTrue(logs.events().isEmpty());
		} finally {
			CommonClient.Game = previousGame;
		}
	}

	private static MarkerHudFrame stoneHud() {
		return hud(new InventoryTrackingRenderer.Line("Stone", 8L, null, null, null, false));
	}

	private static @NotNull MarkerHudFrame hud(@NotNull Line @NotNull @Unmodifiable ... lines) {
		@NotNull ClientConfig config = new ClientConfig();
		config.setMaxTargetInfoLines(3);
		@NotNull Target target = new Target.LocationTarget("minecraft:overworld", 0, 0, 0);
		@NotNull MarkerId id = new MarkerId(1);
		return new MarkerHudFrame(List.of(), lines.length == 0 ? List.of() : List.of(new MarkerLines(
			id, target, 10, 120, 1f, false, List.of(new HudSource<>(id, 0xFFFF5555, List.of(lines))))), config);
	}

	private static MarkerHudLayout layout() { return new MarkerHudLayout(new ClientConfig(), new TestFont()); }

	@NotNullByDefault
	private static final class TestFont extends Font {
		private final StringSplitter splitter = new StringSplitter((codePoint, style) -> 6);
		private final List<String> measured = new ArrayList<>();
		private final List<Float> rowPositions = new ArrayList<>();
		private final @NotNull List<@NotNull Integer> colors = new ArrayList<>();
		private boolean failMiddle;
		private boolean failAll;

		private TestFont() { super(id -> { throw new AssertionError("no glyph rasterization"); }, false); }

		@Override public StringSplitter getSplitter() { return splitter; }
		@Override public int width(FormattedText text) { return measure(text.getString()); }
		@Override public int width(FormattedCharSequence text) {
			var value = new StringBuilder();
			text.accept((index, style, code) -> { value.appendCodePoint(code); return true; });
			return measure(value.toString());
		}
		private int measure(String value) {
			measured.add(value);
			if (failAll || (failMiddle && value.equals("Middle"))) throw new IllegalStateException("private-width");
			return 10;
		}

		@Override
		public int drawInBatch(FormattedCharSequence text, float x, float y, int color, boolean shadow,
			org.joml.Matrix4f pose, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
			rowPositions.add(pose.m31());
			colors.add(color);
			var vertices = buffers.getBuffer(RenderType.text(PAGE));
			float right = x + 10f, bottom = y + 9f;
			vertices.addVertex(pose, x, y, 0f).setColor(color).setUv(0f, 0f).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, x, bottom, 0f).setColor(color).setUv(0f, 1f).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, right, bottom, 0f).setColor(color).setUv(1f, 1f).setUv2(light & 0xFFFF, light >>> 16);
			vertices.addVertex(pose, right, y, 0f).setColor(color).setUv(1f, 0f).setUv2(light & 0xFFFF, light >>> 16);
			return (int)right;
		}
	}

	@NotNullByDefault
	private static final class Depth implements CrosshairIndicatorBatch.DepthAccess {
		boolean enabled;
		boolean write = true;
		int function = GL11.GL_LEQUAL;
		int restores;
		int submissionsAtRestore = -1;
		@Nullable AtomicInteger observeSubmissions;
		@Nullable IllegalStateException restoreFailure;

		@Override public boolean enabled() { return enabled; }
		@Override public int function() { return function; }
		@Override public boolean writeEnabled() { return write; }
		@Override public void write(boolean value) { write = value; }
		@Override public void restore(boolean previousEnabled, int previousFunction) {
			restores++;
			if (observeSubmissions != null) submissionsAtRestore = observeSubmissions.get();
			if (restoreFailure != null) throw restoreFailure;
			enabled = previousEnabled;
			function = previousFunction;
		}
	}
}
