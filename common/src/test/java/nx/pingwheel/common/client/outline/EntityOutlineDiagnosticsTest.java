package nx.pingwheel.common.client.outline;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.world.entity.Entity;
import nx.pingwheel.common.client.marker.ClientMarkerFixtures;
import nx.pingwheel.common.client.marker.ClientMarkerStore;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.domain.EntityLocator;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.integration.IntegrationDiagnosticCapture;
import nx.pingwheel.common.marker.MarkerAnchor;
import nx.pingwheel.common.marker.MarkerSnapshot;
import nx.pingwheel.common.marker.TargetKey;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static nx.pingwheel.common.client.outline.EntityBlockGeometryOutcome.EMPTY;
import static nx.pingwheel.common.client.outline.EntityBlockGeometryOutcome.FAILED;
import static nx.pingwheel.common.client.outline.EntityBlockGeometryOutcome.RENDERED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class EntityOutlineDiagnosticsTest {
	private final EntityOutlineDiagnostics diagnostics = EntityOutlineDiagnostics.INSTANCE;
	private final EntityOutlineSourceRegistry registry = new EntityOutlineSourceRegistry();
	private final EntityOutlineRunner runner = new EntityOutlineRunner(registry);
	private final Entity entity = TestEntitySupport.newEntity();
	private final EntityOutlineSpec spec = new EntityOutlineSpec(new MarkerId(7), entity.getUUID(), "attention", 0xFF112233);
	private final EntityOutlineContext context = EntityOutlineContext.empty(entity, spec);

	@BeforeAll
	static void bootstrap() { TestEntitySupport.bootStrap(); }

	@AfterEach
	void clear() { EntityOutlineState.INSTANCE.clear(); }

	@Test
	void disabledDetailDoesNotTrackTargetsOrPreventSourceAttempts() {
		CountingSource source = new CountingSource("mod:render", RENDERED);
		registry.register(source);
		for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
			Level level = profile == LoggingProfile.NORMAL ? Level.ALL : Level.OFF;
			try (var capture = new IntegrationDiagnosticCapture(level, profile)) {
				diagnostics.ordinaryGate(spec.locator(), true, true, false);
				diagnostics.ordinaryColor(spec.locator(), spec.argbColor());
				diagnostics.optionalUnresolved(spec);
				assertEquals(RENDERED, runner.run(context));
				assertTrue(capture.events().isEmpty());
				assertEquals(0, diagnostics.trackedTargetCount());
			}
		}
		assertEquals(2, source.attempts);
	}

	@Test
	void deniedDeliveryDoesNotConsumeTheFirstObservation() {
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			AtomicInteger attempts = new AtomicInteger();
			registry.register(EntityOutlineSource.of("mod:changing", e -> true, ctx -> {
				if (attempts.incrementAndGet() == 1) capture.level(Level.OFF);
				return EMPTY;
			}));
			assertEquals(EMPTY, runner.run(context));
			assertTrue(capture.events().isEmpty());
			capture.level(Level.ALL);
			assertEquals(EMPTY, runner.run(context));
			assertEquals(1, capture.events().size());
			assertTrue(message(capture, 0).contains("transition=FIRST"));
		}
	}

	@Test
	void fullHistoryKeepsTheSameTargetsUntilDeselectionFreesASlot() {
		int limit = EntityOutlineDiagnostics.MAX_TRACKED_TARGETS;
		UUID[] ids = new UUID[limit + 1];
		Arrays.setAll(ids, i -> new UUID(0, i));
		select(1, ids);
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (int frame = 0; frame < 3; frame++) {
				for (UUID id : ids) {
					diagnostics.ordinaryColor(EntityLocator.uuid(id), spec.argbColor());
				}
				assertEquals(limit, capture.events().size());
				assertEquals(limit, diagnostics.trackedTargetCount());
			}
			select(2, Arrays.copyOfRange(ids, 1, ids.length));
			assertEquals(limit - 1, diagnostics.trackedTargetCount());
			EntityLocator admitted = EntityLocator.uuid(ids[limit]);
			diagnostics.ordinaryColor(admitted, spec.argbColor());
			assertEquals(limit + 1, capture.events().size());
			assertTrue(message(capture, limit).contains(ids[limit].toString()));
			diagnostics.ordinaryColor(admitted, 0xFF445566);
			assertTrue(message(capture, limit + 1).contains("transition=CHANGE"));
		}
	}

	@Test
	void optionalRunnerReportsActualSourceOrderShortCircuitsAndRecovers() {
		CountingSource render = new CountingSource("mod:render", RENDERED);
		CountingSource later = new CountingSource("mod:later", EMPTY);
		registry.register(EntityOutlineSource.of("mod:skip", e -> false, ctx -> RENDERED));
		registry.register(new CountingSource("mod:empty", EMPTY));
		registry.register(new CountingSource("mod:failed", FAILED));
		registry.register(render);
		registry.register(later);
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			assertEquals(RENDERED, runner.run(context));
			assertEquals(RENDERED, runner.run(context));
			assertEquals(1, capture.events().size());
			assertTrue(message(capture, 0).contains(
				"sources=[mod:skip=SKIPPED, mod:empty=EMPTY, mod:failed=FAILED, mod:render=RENDERED]"));
			assertEquals(0, later.probes);
			assertEquals(0, later.attempts);

			render.result = EMPTY;
			assertEquals(FAILED, runner.run(context));
			assertTrue(message(capture, 1).contains("outcome=FAILED"));
			assertTrue(message(capture, 1).contains("mod:render=EMPTY, mod:later=EMPTY"));
			render.result = RENDERED;
			assertEquals(RENDERED, runner.run(context));
			assertEquals(3, capture.events().size());
			assertTrue(message(capture, 2).contains("transition=RECOVERY"));
			assertEquals(4, render.probes);
			assertEquals(4, render.attempts);
			assertEquals(1, later.probes);
			assertEquals(1, later.attempts);
			assertEquals(1, render.idReads);
			assertEquals(1, later.idReads);
		}
	}

	@Test
	void truncationLimitsOnlyTheTraceAndNotTheSourceChain() {
		for (int i = 0; i < EntityOutlineDiagnostics.MAX_SOURCES; i++) {
			registry.register(new CountingSource("mod:source_" + i, EMPTY));
		}
		CountingSource last = new CountingSource("mod:last", RENDERED);
		registry.register(last);
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			assertEquals(RENDERED, runner.run(context));
			assertEquals(RENDERED, runner.run(context));
			assertEquals(2, last.attempts);
			assertEquals(1, capture.events().size());
			assertTrue(message(capture, 0).contains("[truncated]"));
			assertTrue(message(capture, 0).contains("outcome=RENDERED"));
		}
	}

	@Test
	void unclaimedAndFailedDifferAndTheOriginalAttemptExceptionIsReportedOnce() {
		registry.register(EntityOutlineSource.of("mod:skip", e -> false, ctx -> EMPTY));
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			assertEquals(EMPTY, runner.run(context));
			assertTrue(message(capture, 0).contains("outcome=UNCLAIMED"));
			AtomicInteger attempts = new AtomicInteger();
			registry.register(EntityOutlineSource.of("mod:throws", e -> true, ctx -> {
				attempts.incrementAndGet();
				throw new IllegalStateException("private-original-message");
			}));
			assertEquals(FAILED, runner.run(context));
			assertEquals(FAILED, runner.run(context));
			assertEquals(2, attempts.get());
			assertEquals(3, capture.events().size());
			assertEquals(Level.ERROR, capture.events().get(1).getLevel());
			assertTrue(message(capture, 1).contains("private-original-message"));
			assertEquals(Level.DEBUG, capture.events().get(2).getLevel());
			assertTrue(message(capture, 2).contains("mod:throws=FAILED"));
			assertFalse(message(capture, 2).contains("private-original-message"));
		}
	}

	@Test
	void unconsumedSourceErrorHasOneNormalReportAndPropagatesUnchanged() {
		Error error = new Error("private-message");
		registry.register(EntityOutlineSource.of("mod:private", e -> true, ctx -> { throw error; }));
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL, LoggingProfile.NORMAL)) {
			assertSame(error, assertThrows(Error.class, () -> runner.run(context)));
			assertEquals(1, capture.events().size());
			assertEquals(Level.ERROR, capture.events().getFirst().getLevel());
			assertTrue(message(capture, 0).contains("handling=attempt"));
			assertFalse(message(capture, 0).contains("private"));
			assertEquals(0, diagnostics.trackedTargetCount());
		}
	}

	@Test
	@SuppressWarnings("removal")
	void vmAndThreadFailuresEscapeTheProbeAndRunnerWithoutAReport() {
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (Error fatal : List.of(new OutOfMemoryError(), new StackOverflowError(), new ThreadDeath())) {
				try (var registration = registry.register(EntityOutlineSource.of("mod:fatal", e -> {
					throw fatal;
				}, ctx -> EMPTY))) {
					assertSame(fatal, assertThrows(Error.class, () -> registry.handlesAny(entity)));
					assertSame(fatal, assertThrows(Error.class, () -> runner.run(context)));
				}
			}
			assertTrue(capture.events().isEmpty());
		}
	}

	static String message(IntegrationDiagnosticCapture capture, int index) {
		return capture.events().get(index).getMessage().getFormattedMessage();
	}

	static void select(long firstMarker, UUID @Unmodifiable ... entities) {
		String dimension = "minecraft:overworld";
		ClientMarkerStore store = ClientMarkerFixtures.localSnapshotSpanStore(10);
		for (UUID entity : entities) {
			MarkerId marker = new MarkerId(firstMarker++);
			Target target = new Target.EntityTarget(dimension, entity);
			store.onCreated(new MarkerSnapshot(marker, new UUID(0, 100), target, "entity", "attention",
				new MarkerAnchor(0, 0, 0), 1, 100), 0);
			store.onWinnerChanged(TargetKey.from(target), Optional.of(marker));
		}
		EntityOutlineState.INSTANCE.prepare(store, dimension);
	}

	@NotNullByDefault
	static final class CountingSource implements EntityOutlineSource {
		private final String id;
		EntityBlockGeometryOutcome result;
		int idReads, probes, attempts;

		CountingSource(String id, EntityBlockGeometryOutcome result) {
			this.id = id;
			this.result = result;
		}

		@Override public String id() { idReads++; return id; }
		@Override public boolean handles(Entity candidate) { probes++; return true; }
		@Override public EntityBlockGeometryOutcome attempt(EntityOutlineContext context) { attempts++; return result; }
	}
}
