package nx.pingwheel.common.client;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.SharedConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import nx.pingwheel.common.CommonClient;
import nx.pingwheel.common.client.marker.ClientMarkerFixtures;
import nx.pingwheel.common.client.marker.ClientMarkerStore;
import nx.pingwheel.common.client.marker.ClientMarkerStore.HudGroup;
import nx.pingwheel.common.client.marker.HudSource;
import nx.pingwheel.common.client.marker.MarkerOverlayState;
import nx.pingwheel.common.client.rate.ClientRateLimitPolicy;
import nx.pingwheel.common.client.spatial.NativeSelectorInput;
import nx.pingwheel.common.client.spatial.SelectorIntent;
import nx.pingwheel.common.client.spatial.SpatialSelectorSession;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.PingTypeCatalog;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.interaction.CapturedRay;
import nx.pingwheel.common.interaction.InteractionToken;
import nx.pingwheel.common.interaction.cancel.CancellationContext;
import nx.pingwheel.common.interaction.state.PingInteractionLogger;
import nx.pingwheel.common.interaction.state.PingInteractionPhase;
import nx.pingwheel.common.interaction.state.TargetValidation;
import nx.pingwheel.common.marker.MarkerAnchor;
import nx.pingwheel.common.marker.MarkerRemovalReason;
import nx.pingwheel.common.marker.MarkerSnapshot;
import nx.pingwheel.common.marker.TargetKey;
import nx.pingwheel.common.monitor.MonitorSchema.Metric;
import nx.pingwheel.common.monitor.MonitorSchema.Phase;
import nx.pingwheel.common.monitor.MonitorTuning;
import nx.pingwheel.common.monitor.client.ClientMonitorCollector;
import nx.pingwheel.common.monitor.client.ClientMonitorState;
import nx.pingwheel.common.name.TargetNameJson;
import nx.pingwheel.common.presentation.TestContentGrants;
import nx.pingwheel.common.presentation.inventory.InventoryCreationSnapshot;
import nx.pingwheel.common.presentation.inventory.InventoryPresentation;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.presentation.inventory.client.ClientInventory;
import nx.pingwheel.common.presentation.client.ClientPresentation;
import nx.pingwheel.common.render.InventoryTrackingDiagnostics;
import nx.pingwheel.common.render.InventoryTrackingRenderer.Line;
import nx.pingwheel.common.render.InventoryTrackingRenderer.MarkerLines;
import nx.pingwheel.common.render.MarkerHudFrame;
import nx.pingwheel.common.render.RecordingWheelGraphics;
import nx.pingwheel.common.render.SpatialOverlayRenderer;
import nx.pingwheel.common.render.WorldRenderContext;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class InventoryTrackingPreparationDiagnosticsTest {
	private static final String DIMENSION = "minecraft:overworld";

	@BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

	@Test
	void hiddenTrackingStillPreparesTheWinnerAndLosesOnlyRetiredPaint() throws Exception {
		var config = ClientConfig.HANDLER.getConfig();
		int previous = config.getMaxTargetInfoLines();
		try (var fixture = new Fixture()) {
			config.setMaxTargetInfoLines(0);
			fixture.marker(401, 4, "Stone");
			fixture.marker(402, 8, "Dirt");
			var frame = fixture.frame();
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Stone", "Dirt"), fixture.labels());
			@NotNull MarkerLines fallback = fixture.runtime.inventoryTracking().getFirst();
			assertEquals(outline("attention"), fallback.sources().getFirst().markerArgb());
			try (var logs = new DiagnosticLogCapture()) {
				fixture.draw(new RecordingWheelGraphics());
				assertTrue(logs.events().isEmpty(), "a hidden projection never asks for the missing font");
			}
			config.setMaxTargetInfoLines(1);
			@NotNull MarkerHudFrame beforeRemoval = MarkerHudFrame.capture(fixture.runtime.inventoryTracking());
			assertEquals(0, beforeRemoval.firstTrackingRow(fallback), "an absent ordinary view reserves no slots");
			assertEquals(1, beforeRemoval.trackingRows(fallback).size());
			fixture.runtime.applyRemoved(new MarkerId(401), MarkerRemovalReason.CANCELLED);
			assertEquals(List.of("Dirt"), fixture.labels(), "a removal before GUI dispatch retires only that annotation");
			try (var logs = new DiagnosticLogCapture()) {
				fixture.runtime.drawInventoryTracking(new RecordingWheelGraphics(), beforeRemoval);
				assertTrue(logs.events().isEmpty(), "an obsolete frame cannot reach font lookup after a reentrant removal");
			}
			fixture.runtime.refreshPresentationDisplay();
			assertTrue(fixture.labels().isEmpty(), "no previous tracking paint during the ordinary refresh");
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Dirt"), fixture.labels(), "showing rows again needs no new tracking packet");
		} finally {
			config.setMaxTargetInfoLines(previous);
		}
	}

	@Test
	void sharedSelectionKeepsThePrimaryPointButReadsEachAuthorizedChannelInServerOrder() throws Exception {
		try (@NotNull Fixture fixture = new Fixture()) {
			@NotNull MarkerSnapshot primary = chest(410, 1, 0, 1, "loot");
			@NotNull MarkerSnapshot older = chest(419, 1, 1, 2, "request");
			@NotNull MarkerSnapshot newer = chest(411, 2, 1, 3, "danger");
			@NotNull MarkerSnapshot tie = chest(412, 2, 1, 3, "attention");
			fixture.store.onCreated(primary, 1);
			fixture.inventory.markerCreated(primary); // The body has no tracking grant of its own.
			fixture.seed(newer, 9);
			fixture.seed(older, 4);
			fixture.runtime.applyWinnerChanged(primary.targetKey(), Optional.of(primary.id()));
			@NotNull WorldRenderContext frame = fixture.frame();
			@NotNull @Unmodifiable List<@NotNull HudGroup> groups = MarkerOverlayState.INSTANCE.prepare(frame,
				fixture.store, fixture.runtime.nameStore(), fixture.runtime.presentation(), fixture.runtime::refreshPresentationDisplay);
			fixture.seed(tie, 2);
			fixture.runtime.prepareInventoryTracking(frame, groups);
			assertEquals(1, fixture.runtime.inventoryTracking().size());
			@NotNull MarkerLines body = fixture.runtime.inventoryTracking().getFirst();
			assertEquals(primary.id(), body.id());
			assertEquals(primary.target(), body.target());
			assertEquals(160.0, body.x(), "the selected left half is centered, not the right half supplying the rows");
			assertEquals(List.of(newer.id(), older.id()), body.sources().stream().map(HudSource::sourceId).toList(),
				"the late same-key marker was not in the ordinary pass's selection");
			assertEquals(List.of(outline("danger"), outline("request")), body.sources().stream().map(HudSource::markerArgb).toList());
			assertEquals(List.of("Stone", "Stone"), fixture.labels());
			assertEquals(List.of(9L, 4L), fixture.counts(), "matching labels and request-local opaque keys are not combined");

			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of(2L, 9L, 4L), fixture.counts(), "same-author ties use the larger ID first on a fresh frame");
			@NotNull MarkerLines captured = fixture.runtime.inventoryTracking().getFirst();
			@NotNull MarkerHudFrame oldHud = MarkerHudFrame.capture(fixture.runtime.inventoryTracking());
			fixture.runtime.applyRemoved(newer.id(), MarkerRemovalReason.CANCELLED);
			assertFalse(oldHud.usesTracking(fixture.runtime.inventoryTracking()));
			assertEquals(List.of(2L, 4L), fixture.counts());
			assertEquals(3, captured.sources().size(), "a captured frame is never edited in place");
			assertTrue(fixture.inventory.tracking(newer.id()).entries().isEmpty());
			assertEquals(4L, fixture.inventory.tracking(older.id()).entries().getFirst().count());
			fixture.runtime.applyRemoved(primary.id(), MarkerRemovalReason.CANCELLED);
			assertTrue(fixture.runtime.inventoryTracking().isEmpty(), "no surviving row may keep the retired point");
			fixture.runtime.prepareInventoryTracking(frame, groups);
			assertTrue(fixture.runtime.inventoryTracking().isEmpty(), "the supplied selection cannot revive a removed primary");
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(tie.id(), fixture.runtime.inventoryTracking().getFirst().id());
			assertEquals(320.0, fixture.runtime.inventoryTracking().getFirst().x());
			assertEquals(List.of(2L, 4L), fixture.counts());
			fixture.inventory.revokeCreationSnapshot(older.id());
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of(2L), fixture.counts(), "a hidden seed affects only the contributing channel");
		}
	}

	@Test
	void sourceFailureDoesNotHideSiblingRowsOrReportRecoveryForTheWrongChannel() throws Exception {
		try (@NotNull Fixture fixture = new Fixture(); @NotNull DiagnosticLogCapture logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			@NotNull Map<@NotNull String, ClientInventory.@Nullable EntryView> broken = fixture.marker(420, 4, "Stone");
			fixture.marker(421, 4, "Dirt");
			@NotNull WorldRenderContext frame = fixture.frame();
			broken.put("broken", null);
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Dirt"), fixture.labels());
			assertTrue(logs.operation("handling=marker-omitted").getFirst().getMessage().getFormattedMessage().contains("marker=420"));
			fixture.runtime.applyWinnerChanged(fixture.store.marker(new MarkerId(420)).orElseThrow().targetKey(), Optional.of(new MarkerId(420)));
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(new MarkerId(420), fixture.runtime.inventoryTracking().getFirst().id());
			assertEquals(List.of("Dirt"), fixture.labels(), "even a failed primary channel does not displace the marker body");
			assertTrue(logs.operation("handling=recovered").isEmpty());
			broken.remove("broken");
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Dirt", "Stone"), fixture.labels());
			assertTrue(logs.operation("handling=recovered").getFirst().getMessage().getFormattedMessage().contains("marker=420"));
		}
	}

	@Test
	void expiryRetainsTheStaleBodyAndNameButImmediatelyRetiresItsTracking() throws Exception {
		try (@NotNull Fixture fixture = new Fixture()) {
			fixture.marker(430, 4, "Stone");
			fixture.marker(431, 8, "Dirt");
			@NotNull MarkerId id = new MarkerId(430);
			@NotNull TargetNameJson name = new TargetNameJson("{\"text\":\"Chest\"}");
			fixture.runtime.nameStore().onCreated(id, name);
			@NotNull WorldRenderContext frame = fixture.frame();
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Stone", "Dirt"), fixture.labels());
			@NotNull MarkerHudFrame oldHud = MarkerHudFrame.capture(fixture.runtime.inventoryTracking());
			fixture.runtime.applyRemoved(id, MarkerRemovalReason.EXPIRED);
			assertTrue(fixture.store.marker(id).orElseThrow().isStale());
			assertEquals(Optional.of(name), fixture.runtime.nameStore().find(id));
			assertFalse(oldHud.usesTracking(fixture.runtime.inventoryTracking()));
			assertEquals(List.of("Dirt"), fixture.labels());
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Dirt"), fixture.labels(), "a stale visual is not permission to reopen tracking");
		}
	}

	@Test
	void fallbackBatchDropsRetiredSourcesAndWholeRetiredPrimariesButNotTheirSiblingsChannels() throws Exception {
		try (@NotNull Fixture fixture = new Fixture()) {
			fixture.marker(440, 4, "First");
			fixture.marker(441, 8, "Second");
			fixture.marker(442, 12, "Third");
			fixture.marker(443, 4, "Short", 2);
			fixture.marker(444, 8, "ShortPrimary", 2);
			@NotNull MarkerId first = new MarkerId(440);
			fixture.runtime.applyWinnerChanged(fixture.store.marker(first).orElseThrow().targetKey(), Optional.of(first));
			@NotNull WorldRenderContext frame = fixture.frame();
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Short", "First", "Third", "ShortPrimary", "Second"), fixture.labels());
			@NotNull MarkerHudFrame oldHud = MarkerHudFrame.capture(fixture.runtime.inventoryTracking());
			long due = fixture.store.marker(new MarkerId(443)).orElseThrow().fallbackExpiresAtLocalTick();
			for (long tick = 0; tick < due; tick++) fixture.runtime.onTick();
			assertFalse(oldHud.usesTracking(fixture.runtime.inventoryTracking()));
			assertEquals(List.of("First", "Third"), fixture.labels());
			assertTrue(fixture.inventory.tracking(new MarkerId(443)).entries().isEmpty());
			assertTrue(fixture.inventory.tracking(new MarkerId(444)).entries().isEmpty());
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("First", "Second", "Third"), fixture.labels());
		}
	}

	@Test
	void onePrimaryProjectionCannotRepublishASourceRemovedDuringDistanceSampling() throws Exception {
		try (@NotNull Fixture fixture = new Fixture()) {
			fixture.marker(450, 4, "Stone");
			fixture.marker(451, 4, "Dirt");
			@NotNull AtomicLong samples = new AtomicLong();
			@NotNull Camera camera = new Camera() {
				@Override public @NotNull Vec3 getPosition() {
					samples.incrementAndGet();
					fixture.runtime.applyRemoved(new MarkerId(450), MarkerRemovalReason.CANCELLED);
					return Vec3.ZERO;
				}
			};
			fixture.runtime.prepareInventoryTracking(WorldRenderContext.of(new Matrix4f(), new Matrix4f(), 0f, camera));
			assertEquals(1, samples.get());
			assertEquals(List.of("Dirt"), fixture.labels());
			fixture.level.duringLookup = () -> fixture.runtime.inventory(null);
			fixture.runtime.prepareInventoryTracking(fixture.frame());
			assertTrue(fixture.runtime.inventoryTracking().isEmpty(), "a detached session cannot publish its in-flight rows");
		}
	}

	private static int outline(@NotNull String type) {
		return 0xFF000000 | PingTypeCatalog.builtIn().findById(type).orElseThrow().outlineColor();
	}

	private static @NotNull MarkerSnapshot chest(long id, long author, int x, long arrival, @NotNull String type) {
		@NotNull Target target = new Target.BlockTarget(DIMENSION, x, 0, 4, "minecraft:chest");
		@NotNull TargetKey key = new TargetKey.DoubleChestKey(DIMENSION, 0, 0, 4, 1, 0, 4, "minecraft:chest");
		return new MarkerSnapshot(new MarkerId(id), new UUID(0, author), target, key, "entity_block", type,
			new MarkerAnchor(x, 0, 4), arrival, 500);
	}

	private static @NotNull WorldRenderContext failingDistanceFrame() {
		return WorldRenderContext.of(new Matrix4f(), new Matrix4f(), 0f, new Camera() {
			@Override public @NotNull Vec3 getPosition() { throw new IllegalStateException("private-distance"); }
		});
	}

	@Test
	void primaryWithoutRowsReportsItsOwnDistanceFailureRecoveryOnceAtDeep() throws Exception {
		try (@NotNull Fixture fixture = new Fixture();
			@NotNull DiagnosticLogCapture logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			fixture.marker(901, 4, "Dirt");
			fixture.marker(902, 4, "Stone");
			fixture.inventory.markerRemoved(new MarkerId(902)); // The primary supplies only the position.
			@NotNull WorldRenderContext failingFrame = failingDistanceFrame();
			@NotNull WorldRenderContext healthyFrame = fixture.frame();
			fixture.runtime.prepareInventoryTracking(failingFrame);
			fixture.runtime.prepareInventoryTracking(failingFrame);
			assertTrue(fixture.labels().isEmpty());
			assertEquals(1, logs.events().size(), "only the first warning is admitted");
			@NotNull String warningText = logs.operation("handling=marker-omitted").getFirst().getMessage().getFormattedMessage();
			assertTrue(warningText.contains("marker=902"), warningText);
			assertTrue(warningText.contains("stage=distance"), warningText);
			fixture.runtime.prepareInventoryTracking(healthyFrame);
			assertEquals(List.of("Dirt"), fixture.labels());
			@NotNull @Unmodifiable List<@NotNull LogEvent> recovered = logs.operation("handling=recovered");
			assertEquals(1, recovered.size());
			assertEquals(Level.DEBUG, recovered.getFirst().getLevel());
			@NotNull String recoveryText = recovered.getFirst().getMessage().getFormattedMessage();
			assertTrue(recoveryText.contains("marker=902"), recoveryText);
			assertTrue(recoveryText.contains("previousStage=distance"), recoveryText);
			assertFalse(recoveryText.contains("marker=901"), recoveryText);
			fixture.runtime.prepareInventoryTracking(healthyFrame);
			assertEquals(1, logs.operation("handling=recovered").size());
		}
	}

	@Test
	void positionFailureRetiresWithoutSiblingRowRecovery() throws Exception {
		try (@NotNull Fixture fixture = new Fixture();
			@NotNull DiagnosticLogCapture logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			fixture.marker(921, 4, "Dirt");
			fixture.marker(922, 4, "Stone");
			@NotNull TargetKey key = fixture.store.marker(new MarkerId(922)).orElseThrow().targetKey();
			fixture.runtime.prepareInventoryTracking(failingDistanceFrame());
			assertTrue(logs.operation("handling=marker-omitted").getFirst().getMessage().getFormattedMessage().contains("marker=922"));
			fixture.runtime.applyWinnerChanged(key, Optional.of(new MarkerId(921)));
			fixture.runtime.prepareInventoryTracking(fixture.frame());
			assertEquals(List.of("Stone", "Dirt"), fixture.labels(), "the former primary still supplies its row");
			assertTrue(logs.operation("handling=recovered").isEmpty());
			fixture.runtime.applyWinnerChanged(key, Optional.of(new MarkerId(922)));
			fixture.runtime.prepareInventoryTracking(fixture.frame());
			assertTrue(logs.operation("handling=recovered").isEmpty(), "the retired position failure does not revive");
		}
	}

	@Test
	void absentSiblingRowsRetirePrimaryPositionFailureWithoutRevival() throws Exception {
		try (@NotNull Fixture fixture = new Fixture();
			@NotNull DiagnosticLogCapture logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			fixture.marker(931, 4, "Dirt");
			fixture.marker(932, 4, "Stone");
			fixture.inventory.markerRemoved(new MarkerId(932));
			fixture.runtime.prepareInventoryTracking(failingDistanceFrame());
			assertTrue(logs.operation("handling=marker-omitted").getFirst().getMessage().getFormattedMessage().contains("marker=932"));
			fixture.marker(933, 8, "Stone");
			fixture.inventory.markerRemoved(new MarkerId(931));
			fixture.runtime.prepareInventoryTracking(fixture.frame());
			assertEquals(List.of("Stone"), fixture.labels(), "the other group keeps the frame prepared");
			assertTrue(logs.operation("handling=recovered").isEmpty());
			fixture.addTracking(931, "Dirt");
			fixture.runtime.prepareInventoryTracking(fixture.frame());
			assertEquals(List.of("Dirt", "Stone"), fixture.labels());
			assertTrue(logs.operation("handling=recovered").isEmpty(), "re-adding the sibling rows does not report a false recovery");
		}
	}

	@Test
	void markerFailureIsIsolatedPerMarkerNeverPublishesStaleDataAndRecoversAtDeepOnly() throws Exception {
		try (var fixture = new Fixture()) {
			var stone = fixture.marker(501, 4, "Stone");
			var dirt = fixture.marker(502, 8, "Dirt");
			var frame = fixture.frame();
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Stone", "Dirt"), fixture.labels());

			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				stone.put("broken", null);
				fixture.runtime.prepareInventoryTracking(frame);
				assertEquals(List.of("Dirt"), fixture.labels(),
					"only the failed marker is omitted; no old line or partially built line is published");
				assertEquals(1, logs.events().size());
				var warning = logs.operation("handling=marker-omitted").getFirst();
				assertEquals(Level.WARN, warning.getLevel());
				var text = warning.getMessage().getFormattedMessage();
				assertTrue(text.contains("marker=501"), text);
				assertTrue(text.contains("stage=lines"), text);
				assertTrue(text.contains("NullPointerException") || text.contains("null-reference"), text);
				assertFalse(text.contains("Stone") || text.contains("Dirt"), "the detail never lists normal items");

				dirt.put("broken", null);
				fixture.runtime.prepareInventoryTracking(frame);
				assertTrue(fixture.labels().isEmpty());
				assertEquals(1, logs.events().size(), "repeated and neighboring failures are rate-limited");

				stone.remove("broken");
				dirt.remove("broken");
				fixture.runtime.prepareInventoryTracking(frame);
				assertEquals(List.of("Stone", "Dirt"), fixture.labels());
				var recovered = logs.operation("handling=recovered").getFirst();
				var recoveryText = recovered.getMessage().getFormattedMessage();
				assertTrue(recoveryText.contains("marker=501"), recoveryText);
				assertTrue(recoveryText.contains("previousStage=lines"), recoveryText);
				assertEquals(2, logs.events().size(), "only the admitted marker warning has a recovery");
			}
		}
	}

	@Test
	void normalProfileKeepsOnlySafeSummaryAndDoesNotEmitRecovery() throws Exception {
		try (var fixture = new Fixture()) {
			var stone = fixture.marker(601, 4, "Stone");
			fixture.marker(602, 8, "Dirt");
			stone.put("broken", null);
			var frame = fixture.frame();
			try (var logs = new DiagnosticLogCapture()) {
				fixture.runtime.prepareInventoryTracking(frame);
				assertEquals(List.of("Dirt"), fixture.labels());
				assertEquals(1, logs.events().size());
				var event = logs.operation("handling=marker-omitted").getFirst();
				assertEquals(Level.WARN, event.getLevel());
				var text = event.getMessage().getFormattedMessage();
				assertTrue(text.contains("failure=null-reference"), text);
				assertFalse(text.contains("marker=601") || text.contains("stage=") || text.contains("NullPointerException"), text);
				assertFalse(text.contains("Stone") || text.contains("Dirt"), text);
				assertNull(event.getThrown());

				stone.remove("broken");
				fixture.runtime.prepareInventoryTracking(frame);
				assertEquals(List.of("Stone", "Dirt"), fixture.labels());
				assertEquals(1, logs.events().size(), "recovery detail/summary starts at DEEP");
			}
		}
	}

	@Test
	void framePreparationFailureClearsPreviousPaintAndRecoversNextFrame() throws Exception {
		try (var fixture = new Fixture()) {
			fixture.marker(701, 4, "Stone");
			var frame = fixture.frame();
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Stone"), fixture.labels());
			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				var graphics = new RecordingWheelGraphics();
				fixture.level.duringLookup = () -> fixture.draw(graphics);
				fixture.level.dimensionFailure = new IllegalStateException("private-dimension");
				fixture.runtime.prepareInventoryTracking(frame);
				assertTrue(fixture.labels().isEmpty(), "a failed frame never publishes the previous frame's annotations");
				var warning = logs.operation("handling=frame-skipped").getFirst();
				assertEquals(Level.WARN, warning.getLevel());
				var text = warning.getMessage().getFormattedMessage();
				assertTrue(text.contains("stage=setup"), text);
				assertTrue(text.contains("private-dimension"), text);
				assertFalse(text.contains("Stone"), text);
				assertEquals(1, logs.events().size(), "a reentrant draw must see an empty frame, not attempt a layout");

				fixture.level.dimensionFailure = null;
				fixture.runtime.prepareInventoryTracking(frame);
				assertEquals(List.of("Stone"), fixture.labels());
				var recovered = logs.operation("handling=recovered").getFirst().getMessage().getFormattedMessage();
				assertTrue(recovered.contains("scope=frame"), recovered);
				assertTrue(recovered.contains("previousStage=setup"), recovered);
				assertEquals(2, logs.events().size());
			}
		}
	}

	@Test
	void losingTrackingDataIsNotARecoveryForEitherTheFrameOrTheMarker() throws Exception {
		try (var fixture = new Fixture(); var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			var stone = fixture.marker(801, 4, "Stone");
			var frame = fixture.frame();
			stone.put("broken", null);
			fixture.runtime.prepareInventoryTracking(frame);
			fixture.level.dimensionFailure = new IllegalStateException("private-dimension");
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(2, logs.events().size());
			fixture.level.dimensionFailure = null;
			fixture.inventory.markerRemoved(new MarkerId(801));
			fixture.runtime.prepareInventoryTracking(frame);
			assertTrue(fixture.labels().isEmpty());
			fixture.addTracking(801, "Stone");
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Stone"), fixture.labels());
			assertEquals(2, logs.events().size(), "absence silently retires pending recoveries");
		}
	}

	@Test
	void timingSurvivesSkippedLayoutAndAFailedDrawIsNotARecovery() throws Exception {
		try (var fixture = new Fixture(); var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			var stone = fixture.marker(801, 4, "Stone");
			var frame = fixture.frame();
			stone.put("broken", null);
			fixture.runtime.prepareInventoryTracking(frame);
			assertTrue(fixture.labels().isEmpty());
			stone.remove("broken");
			fixture.runtime.prepareInventoryTracking(frame);
			assertEquals(List.of("Stone"), fixture.labels());

			var failure = new IllegalStateException("private-glyph-draw");
			var font = new TestFont(failure);
			setField(Minecraft.class, fixture.game, "font", font);
			setField(Minecraft.class, fixture.game, "window", null);
			var graphics = new RecordingWheelGraphics();
			fixture.draw(graphics);
			assertTrue(graphics.pose().clear());
			var event = logs.operation("handling=layout-skipped").getFirst();
			assertEquals(Level.WARN, event.getLevel());
			var text = event.getMessage().getFormattedMessage();
			assertTrue(text.contains("stage=window"), text);
			assertFalse(text.contains("Stone"), text);

			setField(Minecraft.class, fixture.game, "window", fixture.window);
			assertSame(failure, assertThrows(IllegalStateException.class, () -> fixture.draw(graphics)));
			assertEquals(1, font.drawCalls, "the restored window reaches the injected font draw");
			assertTrue(graphics.pose().clear());
			assertEquals(1, logs.operation("site=inventory-tracking/layout").size());
			assertEquals(1, logs.operation("site=inventory-tracking/draw").size());
			assertEquals(Level.ERROR, logs.operation("handling=label-draw").getFirst().getLevel());
			fixture.measurementClock.addAndGet(10);
			fixture.monitor.tick(1);
			@Nullable var local = fixture.monitor.view().local();
			assertNotNull(local);
			assertEquals(2, local.tracking().timing(Phase.PREPARE).count());
			assertEquals(2, local.tracking().timing(Phase.DRAW).count());
		}
	}

	@BeforeEach @AfterEach
	void resetDiagnostics() {
		InventoryTrackingDiagnostics.unavailable();
	}

	@NotNullByDefault
	private static final class Fixture implements AutoCloseable {
		final ClientMarkerStore store = ClientMarkerFixtures.localStore(20, 10_000);
		final ClientInventory inventory = new ClientInventory(ignored -> {});
		final TestLevel level = allocateInstance(TestLevel.class);
		final Minecraft game = allocateInstance(Minecraft.class);
		final Window window = allocateInstance(Window.class);
		final GameRenderer renderer = allocateInstance(GameRenderer.class);
		final Camera camera = new Camera();
		final AtomicLong measurementClock = new AtomicLong();
		final ClientMonitorCollector collector = new ClientMonitorCollector(new MonitorTuning(1, 1), () -> measurementClock.getAndAdd(10));
		final ClientMonitorState monitor = new ClientMonitorState(collector, measurementClock::get);
		final ClientPingRuntime runtime;
		private final @Nullable Minecraft previousGame;
		private final @Nullable Minecraft previousInstance;

		private Fixture() throws Exception {
			// First config-handler access publishes its default client profile; prime it before capture.
			ClientConfig.HANDLER.getConfig();
			previousGame = CommonClient.Game;
			var instanceField = Minecraft.class.getDeclaredField("instance");
			instanceField.setAccessible(true);
			previousInstance = (Minecraft)instanceField.get(null);
			instanceField.set(null, null);
			setField(Window.class, window, "guiScaledWidth", 320);
			setField(Window.class, window, "guiScaledHeight", 240);
			setField(Minecraft.class, game, "window", window);
			setField(GameRenderer.class, renderer, "mainCamera", camera);
			setField(Minecraft.class, game, "gameRenderer", renderer);
			setField(Minecraft.class, game, "level", level);
			CommonClient.Game = game;
			MarkerOverlayState.INSTANCE.clear();
			monitor.configure(true, Metric.defaults());
			runtime = ClientPingRuntime.createForInteraction((key, color) -> {}, ignored -> {}, ClientRateLimitPolicy.DEFAULT, () -> 0,
				target -> TargetValidation.valid(), new Access(), new ClientPresentation(ignored -> {}), inventory, null, store, PingInteractionLogger.noop());
			runtime.monitor(monitor);
		}

		void seed(@NotNull MarkerSnapshot marker, long count) {
			store.onCreated(marker, 1);
			inventory.presentationReset(1, 1);
			@NotNull InventoryResourceKind kind = InventoryResourceKind.ITEM;
			inventory.markerCreated(marker, TestContentGrants.content(TestContentGrants.adapters(InventoryPresentation.ADAPTER_ID,
				InventoryPresentation.SCHEMA, Set.of(kind.fieldId())), kind));
			assertTrue(inventory.creationSnapshot(marker.id(), new InventoryCreationSnapshot(kind, "same-key", "minecraft:stone",
				"Stone", null, count, false, "take", true, false)));
		}

		@NotNull Map<@NotNull String, ClientInventory.@Nullable EntryView> marker(long id, int x, @NotNull String label) throws Exception {
			return marker(id, x, label, 500);
		}

		@NotNull Map<@NotNull String, ClientInventory.@Nullable EntryView> marker(long id, int x, @NotNull String label, long expiry) throws Exception {
			@NotNull Target target = new Target.BlockTarget(DIMENSION, x, 0, x, "minecraft:chest");
			store.onCreated(new MarkerSnapshot(new MarkerId(id), new UUID(0, id), target, "entity_block", "attention",
				new MarkerAnchor(x, 0, x), 1, expiry), 1L);
			return addTracking(id, label);
		}

		Map<String, ClientInventory.@Nullable EntryView> addTracking(long id, String label) throws Exception {
			var markerId = new MarkerId(id);
			var method = ClientInventory.class.getDeclaredMethod("trackingState", InventoryResourceKind.class, MarkerId.class);
			method.setAccessible(true);
			@Nullable var state = method.invoke(inventory, InventoryResourceKind.ITEM, markerId);
			assertNotNull(state);
			var metadataField = state.getClass().getDeclaredField("metadata");
			metadataField.setAccessible(true);
			@SuppressWarnings("unchecked")
			var metadata = (Map<String, ClientInventory.@Nullable EntryView>)metadataField.get(state);
			metadata.put("opaque:" + label, new ClientInventory.EntryView(InventoryResourceKind.ITEM, "opaque:" + label,
				label.equals("Stone") ? "minecraft:stone" : "minecraft:dirt", label, null, 7L, false, null, "attention"));
			return metadata;
		}

		WorldRenderContext frame() {
			return WorldRenderContext.of(new Matrix4f(), new Matrix4f(), 0f, camera);
		}

		void draw(RecordingWheelGraphics graphics) {
			runtime.drawInventoryTracking(graphics, MarkerHudFrame.capture(runtime.inventoryTracking()));
		}

		@NotNull @Unmodifiable List<@NotNull String> labels() {
			return runtime.inventoryTracking().stream().flatMap(marker -> marker.sources().stream())
				.flatMap(source -> source.rows().stream()).map(Line::label).toList();
		}

		@NotNull @Unmodifiable List<@Nullable Long> counts() {
			return runtime.inventoryTracking().getFirst().sources().stream().map(source -> source.rows().getFirst().count()).toList();
		}

		@Override public void close() throws Exception {
			runtime.close();
			CommonClient.Game = previousGame;
			var instanceField = Minecraft.class.getDeclaredField("instance");
			instanceField.setAccessible(true);
			instanceField.set(null, previousInstance);
			MarkerOverlayState.INSTANCE.clear();
		}
	}

	@NotNullByDefault
	private static final class Access implements ClientPingRuntime.InteractionAccess {
		@Override public Lifecycle lifecycle() { return new Lifecycle(new Object(), DIMENSION, null, true, true, false); }
		@Override public Optional<CapturedRay> capturePressRay() { return Optional.empty(); }
		@Override public void capture(InteractionToken token, CapturedRay ray, ClientPingRuntime.CaptureCompletion completion) {}
		@Override public @Nullable CancellationContext cancellation(CapturedRay ray) { return null; }
		@Override public void syncMouse(PingInteractionPhase phase) {}
		@Override public void disposeMouse(boolean screenTransition) {}
		@Override public Optional<NativeSelectorInput.Frame> inputFrame() { return Optional.empty(); }
		@Override public SpatialSelectorSession.ListGeometry listGeometry(SpatialOverlayRenderer.Style style) {
			throw new AssertionError("no selector geometry");
		}
		@Override public void resetInput() {}
		@Override public void applyToggle(SelectorIntent.CaptureToggle toggle, long timeMillis) {}
	}

	@NotNullByDefault
	private static final class TestLevel extends ClientLevel {
		@Nullable RuntimeException dimensionFailure;
		@Nullable Runnable duringLookup;

		private TestLevel() { super(null, null, null, null, 0, 0, null, null, false, 0); }

		@Override public @NotNull RegistryAccess registryAccess() { return RegistryAccess.EMPTY; }

		@Override public ResourceKey<net.minecraft.world.level.Level> dimension() {
			if (duringLookup != null) duringLookup.run();
			@Nullable var failure = dimensionFailure;
			if (failure != null) throw failure;
			return net.minecraft.world.level.Level.OVERWORLD;
		}
	}

	@NotNullByDefault
	private static final class TestFont extends Font {
		private final RuntimeException drawFailure;
		int drawCalls;

		private TestFont(RuntimeException drawFailure) {
			super(id -> { throw new AssertionError("no glyph rasterization"); }, false);
			this.drawFailure = drawFailure;
		}

		@Override public int width(String text) { return 10; }
		@Override public int width(FormattedText text) { return 10; }
		@Override public int width(FormattedCharSequence text) { return 10; }

		@Override public int drawInBatch(FormattedCharSequence text, float x, float y, int color, boolean shadow,
			Matrix4f pose, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
			drawCalls++;
			throw drawFailure;
		}
	}

	private static void setField(Class<?> owner, Object target, String name, @Nullable Object value) throws Exception {
		var field = owner.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocateInstance(Class<T> type) {
		try {
			var unsafe = Class.forName("sun.misc.Unsafe");
			var field = unsafe.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			return (T)unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError(failure);
		}
	}
}
