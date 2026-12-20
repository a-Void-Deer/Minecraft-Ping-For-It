package nx.pingwheel.common.interaction;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import nx.pingwheel.common.domain.ResolvedTarget;
import nx.pingwheel.common.domain.BlockFace;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.domain.TargetResolver;
import nx.pingwheel.common.domain.TargetTypeCatalog;
import nx.pingwheel.common.domain.EntityLocalGeometryMetadata;
import nx.pingwheel.common.interaction.cancel.WorldVector;
import nx.pingwheel.common.math.LocalGeometryKind;
import nx.pingwheel.common.resolve.DefaultTargetResolver;
import nx.pingwheel.common.resolve.TargetResolutionLogger;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.util.SafeExceptionReport;
import nx.pingwheel.common.testing.DiagnosticLogCapture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;

class PingCaptureCoordinatorTest {

	private static final String OVERWORLD = "minecraft:overworld";

	@Test
	void beginReturnsFreshCurrentTokenAndLogs() {
		ActiveInteraction interaction = new ActiveInteraction();
		RecordingCaptureLogger logger = new RecordingCaptureLogger();
		PingCaptureCoordinator coordinator = coordinator(interaction, logger);

		InteractionToken token = coordinator.begin();

		assertTrue(interaction.isCurrent(token));
		assertTrue(logger.messages().stream().anyMatch(m -> m.contains("capture started") && m.contains("token=0")));
	}

	@Test
	void completeResolvesAndFreezesTargetType() {
		ActiveInteraction interaction = new ActiveInteraction();
		PingCaptureCoordinator coordinator = coordinator(interaction, new RecordingCaptureLogger());
		InteractionToken token = coordinator.begin();

		TargetSnapshot snapshot = TargetSnapshotFactory.entity(OVERWORLD, UUID.randomUUID(), "minecraft:item");

		Optional<CapturedPingContext> result = coordinator.complete(token, snapshot);

		assertTrue(result.isPresent());
		assertEquals("dropped_item", result.get().resolvedTarget().targetType().id());

		// the frozen capture is immutable: reading it again yields the same target type
		assertEquals("dropped_item", interaction.currentContext().orElseThrow().resolvedTarget().targetType().id());
	}

	@Test
	void completeResolvesExactlyOnce() {
		ActiveInteraction interaction = new ActiveInteraction();
		AtomicInteger resolveCount = new AtomicInteger();
		TargetResolver countingResolver = (target, context) -> {
			resolveCount.incrementAndGet();
			return new ResolvedTarget(target, TargetTypeCatalog.builtIn().findById("location").orElseThrow());
		};
		PingCaptureCoordinator coordinator = new PingCaptureCoordinator(countingResolver, interaction, PingCaptureLogger.noop());
		InteractionToken token = coordinator.begin();

		coordinator.complete(token, TargetSnapshotFactory.location(OVERWORLD, 0, 0, 0));

		assertEquals(1, resolveCount.get());
	}

	@Test
	void staleAsyncResultACannotOverwriteNewerPressB() {
		ActiveInteraction interaction = new ActiveInteraction();
		PingCaptureCoordinator coordinator = coordinator(interaction, new RecordingCaptureLogger());

		InteractionToken a = coordinator.begin();
		InteractionToken b = coordinator.begin();

		// stale result A arrives after B began: rejected, no state mutation
		Optional<CapturedPingContext> staleA = coordinator.complete(
			a, TargetSnapshotFactory.block(OVERWORLD, 0, 0, 0, "minecraft:stone"));

		assertTrue(staleA.isEmpty());
		assertTrue(interaction.currentContext().isEmpty());

		// fresh result B is accepted
		Optional<CapturedPingContext> freshB = coordinator.complete(
			b, TargetSnapshotFactory.location(OVERWORLD, 10, 20, 30));

		assertTrue(freshB.isPresent());
		assertEquals("location", freshB.get().resolvedTarget().targetType().id());
		assertTrue(freshB.get().resolvedTarget().target() instanceof Target.LocationTarget);
	}

	@Test
	void callbackRaceWhereNewBeginOccursDuringResolverCallIsRejectedAtomically() {
		ActiveInteraction interaction = new ActiveInteraction();
		AtomicBoolean resolverStarted = new AtomicBoolean();
		TargetResolver slowResolver = (target, context) -> {
			resolverStarted.set(true);
			// simulate a new press arriving while the resolver runs
			interaction.begin();
			return new ResolvedTarget(target, TargetTypeCatalog.builtIn().findById("location").orElseThrow());
		};
		PingCaptureCoordinator coordinator = new PingCaptureCoordinator(slowResolver, interaction, PingCaptureLogger.noop());
		InteractionToken original = coordinator.begin();

		Optional<CapturedPingContext> result = coordinator.complete(
			original, TargetSnapshotFactory.location(OVERWORLD, 0, 0, 0));

		assertTrue(resolverStarted.get());
		assertTrue(result.isEmpty());
		assertTrue(interaction.currentContext().isEmpty());
	}

	@Test
	void resolverRuntimeExceptionIsContainedAndLeavesTokenCurrentUncompleted() {
		ActiveInteraction interaction = new ActiveInteraction();
		RecordingCaptureLogger logger = new RecordingCaptureLogger();
		TargetResolver failingResolver = (target, context) -> {
			throw new IllegalStateException("boom-sentinel");
		};
		PingCaptureCoordinator coordinator = new PingCaptureCoordinator(failingResolver, interaction, logger);
		InteractionToken token = coordinator.begin();

		Optional<CapturedPingContext> result = coordinator.complete(
			token, TargetSnapshotFactory.entity(OVERWORLD, UUID.randomUUID(), "minecraft:item"));

		assertTrue(result.isEmpty(), "resolver failure must be contained as empty");
		assertTrue(interaction.isCurrent(token), "token must remain current after a contained failure");
		assertTrue(interaction.currentContext().isEmpty(), "no capture may be frozen after a contained failure");

		// A caller can retry on the still-current, still-uncompleted token.
		PingCaptureCoordinator retry = new PingCaptureCoordinator(
			DefaultTargetResolver.builtIn(TargetResolutionLogger.noop()), interaction, logger);
		Optional<CapturedPingContext> retried = retry.complete(
			token, TargetSnapshotFactory.location(OVERWORLD, 0, 0, 0));

		assertTrue(retried.isPresent());
		assertEquals("location", retried.get().resolvedTarget().targetType().id());
	}

	@Test
	void resolverFailureLogIsUsefulAndPrivate() {
		ActiveInteraction interaction = new ActiveInteraction();
		RecordingCaptureLogger logger = new RecordingCaptureLogger();
		TargetResolver failingResolver = (target, context) -> {
			throw new IllegalStateException("secret-detail-do-not-log");
		};
		PingCaptureCoordinator coordinator = new PingCaptureCoordinator(failingResolver, interaction, logger);
		UUID entityUuid = UUID.randomUUID();
		InteractionToken token = coordinator.begin();

		coordinator.complete(token, TargetSnapshotFactory.entity(OVERWORLD, entityUuid, "minecraft:item"));

		List<String> messages = logger.messages();

		// useful: the failure report identifies its stage, token, kind, dimension, and failure class
		assertTrue(messages.stream().anyMatch(m -> m.contains("resolution failed")
			&& m.contains("token=0") && m.contains("kind=ENTITY")
			&& m.contains("dimension=minecraft:overworld")
			&& m.contains("cause=IllegalStateException")));

		String joined = String.join("|", messages);

		// private: never the exception message or target identity
		assertFalse(joined.contains("secret-detail-do-not-log"), "exception message must not be logged");
		assertFalse(joined.contains("boom"), "exception message must not be logged");
		assertFalse(joined.contains(entityUuid.toString()), "UUID must not be logged");
		assertFalse(joined.contains("minecraft:item"), "entity type id must not be logged");
	}

	@Test
	void productionCaptureFailureKeepsOriginalThrowableAndAppliesProfileDisclosure() {
		LoggingProfile previous = Diagnostics.profile(DiagnosticSide.CLIENT);
		try (DiagnosticLogCapture capture = new DiagnosticLogCapture(LoggingProfile.NORMAL)) {
			AtomicInteger accessorReads = new AtomicInteger();
			RuntimeException failure = new RuntimeException() {
				@Override public String getMessage() { accessorReads.incrementAndGet(); return "deep-original-secret"; }
				@Override public StackTraceElement @Unmodifiable [] getStackTrace() {
					accessorReads.incrementAndGet();
					return new StackTraceElement @Unmodifiable [] {new StackTraceElement("secret.Frame", "run", "Secret.java", 1)};
				}
				@Override public synchronized @Nullable Throwable getCause() { accessorReads.incrementAndGet(); return null; }
				@Override public String toString() { throw new AssertionError("Throwable string conversion is forbidden"); }
			};
			PingCaptureCoordinator coordinator = new PingCaptureCoordinator((target, context) -> { throw failure; },
				new ActiveInteraction(), PingCaptureLogger.global());
			InteractionToken token = coordinator.begin();
			TargetSnapshot snapshot = TargetSnapshotFactory.entity(OVERWORLD, UUID.randomUUID(), "minecraft:item");
			assertTrue(coordinator.complete(token, snapshot).isEmpty());
			assertEquals(0, accessorReads.get());
			String normal = capture.events().getLast().getMessage().getFormattedMessage();
			assertTrue(normal.contains("failure=type-"));
			assertFalse(normal.contains("deep-original-secret"));
			assertFalse(normal.contains("Secret.java"));

			Diagnostics.setProfile(DiagnosticSide.CLIENT, LoggingProfile.DEEP);
			assertTrue(coordinator.complete(token, snapshot).isEmpty());
			String deep = capture.events().getLast().getMessage().getFormattedMessage();
			assertTrue(deep.contains("deep-original-secret"));
			assertTrue(deep.contains("Secret.java"));
			assertTrue(accessorReads.get() > 0);
			assertTrue(deep.length() <= SafeExceptionReport.MAX_CHARACTERS + Diagnostics.PREFIX.length());
		} finally {
			Diagnostics.setProfile(DiagnosticSide.CLIENT, previous);
		}
	}

	@Test
	void coordinatorForwardsTheOriginalResolverFailureExactlyOnce() {
		RuntimeException original = new IllegalStateException("original resolver cause");
		List<Throwable> failures = new ArrayList<>();
		PingCaptureLogger logger = new PingCaptureLogger() {
			@Override public void debug(String message, @Nullable Object @Unmodifiable ... args) {}
			@Override public void failure(String operation, String reason, Throwable originalFailure,
				String message, @Nullable Object @Unmodifiable ... args) {
				failures.add(originalFailure);
			}
		};
		PingCaptureCoordinator coordinator = new PingCaptureCoordinator((target, context) -> { throw original; },
			new ActiveInteraction(), logger);
		assertTrue(coordinator.complete(coordinator.begin(), TargetSnapshotFactory.location(OVERWORLD, 1, 2, 3)).isEmpty());
		assertEquals(1, failures.size());
		assertSame(original, failures.getFirst());
	}

	@Test
	void multiThreadedStaleResolutionCannotOverwriteNewerPress() throws Exception {
		ActiveInteraction interaction = new ActiveInteraction();
		RecordingCaptureLogger logger = new RecordingCaptureLogger();

		CountDownLatch resolverEntered = new CountDownLatch(1);
		CountDownLatch releaseResolver = new CountDownLatch(1);

		TargetResolver blockingResolver = (target, context) -> {
			resolverEntered.countDown();
			awaitLatch(releaseResolver);
			return new ResolvedTarget(target, TargetTypeCatalog.builtIn().findById("location").orElseThrow());
		};

		PingCaptureCoordinator coordinator = new PingCaptureCoordinator(blockingResolver, interaction, logger);
		InteractionToken a = coordinator.begin();

		ExecutorService executor = Executors.newSingleThreadExecutor();

		try {
			Future<Optional<CapturedPingContext>> resultA = executor.submit(() -> coordinator.complete(
				a, TargetSnapshotFactory.location(OVERWORLD, 1, 2, 3)));

			// the worker is now blocked inside the resolver
			awaitLatch(resolverEntered);

			// the game thread starts a newer interaction while A's resolver still runs
			InteractionToken b = coordinator.begin();

			releaseResolver.countDown();

			Optional<CapturedPingContext> staleA = resultA.get(5, TimeUnit.SECONDS);

			assertTrue(staleA.isEmpty(), "stale A resolution must be rejected");
			assertTrue(interaction.isCurrent(b), "B must remain the current token");
			assertTrue(interaction.currentContext().isEmpty(), "stale A must not mutate state");

			Optional<CapturedPingContext> freshB = coordinator.complete(
				b, TargetSnapshotFactory.location(OVERWORLD, 4, 5, 6));

			assertTrue(freshB.isPresent(), "B completion must succeed");
			assertEquals("location", freshB.get().resolvedTarget().targetType().id());
		} finally {
			releaseResolver.countDown(); // never leave the worker blocked
			executor.shutdownNow();
		}
	}

	@Test
	void firstCompletionWinsForSameToken() {
		ActiveInteraction interaction = new ActiveInteraction();
		PingCaptureCoordinator coordinator = coordinator(interaction, new RecordingCaptureLogger());
		InteractionToken token = coordinator.begin();

		Optional<CapturedPingContext> first = coordinator.complete(
			token, TargetSnapshotFactory.block(OVERWORLD, 1, 2, 3, "minecraft:stone"));
		Optional<CapturedPingContext> second = coordinator.complete(
			token, TargetSnapshotFactory.block(OVERWORLD, 4, 5, 6, "minecraft:dirt"));

		assertTrue(first.isPresent());
		assertTrue(second.isEmpty());

		CapturedPingContext frozen = interaction.currentContext().orElseThrow();
		assertTrue(frozen.resolvedTarget().target() instanceof Target.BlockTarget);
		assertEquals("minecraft:stone", ((Target.BlockTarget) frozen.resolvedTarget().target()).blockRegistryId());
	}

	@Test
	void retainsLocalGeometryOnlyWhenResolverPreservesTheCapturedEntityIdentity() {
		ActiveInteraction interaction = new ActiveInteraction();
		TargetResolver identityResolver = (target, context) -> new ResolvedTarget(
			target, TargetTypeCatalog.builtIn().findById("entity").orElseThrow());
		PingCaptureCoordinator coordinator = new PingCaptureCoordinator(identityResolver, interaction, PingCaptureLogger.noop());
		EntityLocalGeometryMetadata metadata = localGeometryMetadata();
		Target entity = new Target.EntityTarget(OVERWORLD, UUID.randomUUID());
		InteractionToken token = coordinator.begin();

		CapturedPingContext retained = coordinator.complete(token,
			new TargetSnapshot(entity, nx.pingwheel.common.domain.TargetMatchContext.none(), Optional.empty(), Optional.of(metadata)))
			.orElseThrow();

		assertEquals(Optional.of(metadata), retained.entityLocalGeometryMetadata());

		ActiveInteraction replacementInteraction = new ActiveInteraction();
		TargetResolver replacementResolver = (target, context) -> new ResolvedTarget(
			new Target.EntityTarget(OVERWORLD, UUID.randomUUID()),
			TargetTypeCatalog.builtIn().findById("entity").orElseThrow());
		PingCaptureCoordinator replacementCoordinator = new PingCaptureCoordinator(
			replacementResolver, replacementInteraction, PingCaptureLogger.noop());
		InteractionToken replacementToken = replacementCoordinator.begin();

		CapturedPingContext dropped = replacementCoordinator.complete(replacementToken,
			new TargetSnapshot(entity, nx.pingwheel.common.domain.TargetMatchContext.none(), Optional.empty(), Optional.of(metadata)))
			.orElseThrow();

		assertTrue(dropped.entityLocalGeometryMetadata().isEmpty());
	}

	@Test
	void retainsBlockFaceOnlyWhenResolutionPreservesTheCapturedOrdinaryBlockIdentity() {
		TargetSnapshot snapshot = TargetSnapshotFactory.block(
			OVERWORLD, 1, 2, 3, "minecraft:stone", false, BlockFace.NORTH);

		CapturedPingContext retained = resolveWith(snapshot, (target, context) -> new ResolvedTarget(
			target, TargetTypeCatalog.builtIn().findById("block").orElseThrow()));

		assertEquals(Optional.of(BlockFace.NORTH), retained.blockHitFace());

		// an equal, separately constructed block target still preserves identity
		CapturedPingContext equalRetained = resolveWith(snapshot, (target, context) -> new ResolvedTarget(
			new Target.BlockTarget(OVERWORLD, 1, 2, 3, "minecraft:stone"),
			TargetTypeCatalog.builtIn().findById("block").orElseThrow()));

		assertEquals(Optional.of(BlockFace.NORTH), equalRetained.blockHitFace());

		// a resolver that changes the block type or the position discards the face
		for (Target changed : List.of(
			new Target.BlockTarget(OVERWORLD, 1, 2, 3, "minecraft:dirt"),
			new Target.BlockTarget(OVERWORLD, 4, 5, 6, "minecraft:stone"))) {
			CapturedPingContext dropped = resolveWith(snapshot, (target, context) -> new ResolvedTarget(
				changed, TargetTypeCatalog.builtIn().findById("block").orElseThrow()));

			assertTrue(dropped.blockHitFace().isEmpty());
		}
	}

	@Test
	void duplicateCompletionCannotReplaceTheAcceptedBlockFace() {
		ActiveInteraction interaction = new ActiveInteraction();
		PingCaptureCoordinator coordinator = coordinator(interaction, PingCaptureLogger.noop());
		InteractionToken token = coordinator.begin();

		Optional<CapturedPingContext> first = coordinator.complete(
			token, TargetSnapshotFactory.block(OVERWORLD, 1, 2, 3, "minecraft:stone", false, BlockFace.NORTH));
		Optional<CapturedPingContext> duplicate = coordinator.complete(
			token, TargetSnapshotFactory.block(OVERWORLD, 1, 2, 3, "minecraft:stone", true, BlockFace.SOUTH));

		assertTrue(first.isPresent());
		assertTrue(duplicate.isEmpty());
		assertEquals(Optional.of(BlockFace.NORTH),
			interaction.currentContext().orElseThrow().blockHitFace());
	}

	@Test
	void lateStaleBlockFaceCannotReplaceTheNewerAcceptedFace() {
		ActiveInteraction interaction = new ActiveInteraction();
		PingCaptureCoordinator coordinator = coordinator(interaction, PingCaptureLogger.noop());

		InteractionToken stale = coordinator.begin();
		InteractionToken current = coordinator.begin();

		Optional<CapturedPingContext> accepted = coordinator.complete(
			current, TargetSnapshotFactory.block(OVERWORLD, 1, 2, 3, "minecraft:stone", false, BlockFace.EAST));
		Optional<CapturedPingContext> lateStale = coordinator.complete(
			stale, TargetSnapshotFactory.block(OVERWORLD, 1, 2, 3, "minecraft:stone", false, BlockFace.WEST));

		assertTrue(accepted.isPresent());
		assertTrue(lateStale.isEmpty());
		assertEquals(Optional.of(BlockFace.EAST),
			interaction.currentContext().orElseThrow().blockHitFace());
	}

	@Test
	void externalFaceRequiresExactIdentityAndLocatorNotCandidateEquality() {
		TargetSnapshot snapshot = TargetSnapshotFactory.externalBlockCandidate(
			OVERWORLD, "sable", "minecraft:chest", "first-locator", true, Optional.of(BlockFace.NORTH));
		var type = TargetTypeCatalog.builtIn().findById("entity_block").orElseThrow();
		CapturedPingContext retained = resolveWith(snapshot, (target, context) -> new ResolvedTarget(target, type));
		assertEquals(Optional.of(BlockFace.NORTH), retained.blockHitFace());
		Target.ExternalBlockTarget otherLocator = Target.ExternalBlockTarget.candidate(
			OVERWORLD, "sable", "minecraft:chest", "different-locator", true);
		assertEquals(snapshot.target(), otherLocator, "global candidate equality intentionally stays unchanged");
		assertTrue(resolveWith(snapshot, (target, context) -> new ResolvedTarget(otherLocator, type)).blockHitFace().isEmpty());
		for (Target.ExternalBlockTarget changed : List.of(
			Target.ExternalBlockTarget.candidate(OVERWORLD, "other", "minecraft:chest", "first-locator", true),
			Target.ExternalBlockTarget.candidate(OVERWORLD, "sable", "minecraft:stone", "first-locator", false),
			Target.ExternalBlockTarget.committed(OVERWORLD, "sable", "stable", "minecraft:chest", "first-locator", true))) {
			assertTrue(resolveWith(snapshot, (target, context) -> new ResolvedTarget(changed, type)).blockHitFace().isEmpty());
		}
	}

	@Test
	void completeRejectsNullArguments() {
		ActiveInteraction interaction = new ActiveInteraction();
		PingCaptureCoordinator coordinator = coordinator(interaction, new RecordingCaptureLogger());
		InteractionToken token = coordinator.begin();
		TargetSnapshot snapshot = TargetSnapshotFactory.location(OVERWORLD, 0, 0, 0);

		assertThrows(NullPointerException.class, () -> coordinator.complete(null, snapshot));
		assertThrows(NullPointerException.class, () -> coordinator.complete(token, null));
	}

	@Test
	void debugLogsCoverBeginResolveAcceptAndRejectWithoutSensitiveValues() {
		ActiveInteraction interaction = new ActiveInteraction();
		RecordingCaptureLogger logger = new RecordingCaptureLogger();
		PingCaptureCoordinator coordinator = coordinator(interaction, logger);

		UUID entityUuid = UUID.randomUUID();

		InteractionToken token = coordinator.begin();
		coordinator.complete(token, TargetSnapshotFactory.entity(OVERWORLD, entityUuid, "minecraft:item"));

		// begin a second interaction so the first token goes stale, exercising reject
		coordinator.begin();
		coordinator.complete(token, TargetSnapshotFactory.block(OVERWORLD, 987654, -42, 123456, "minecraft:stone"));

		List<String> messages = logger.messages();

		assertTrue(messages.stream().anyMatch(m -> m.contains("capture started") && m.contains("token=0")));
		assertTrue(messages.stream().anyMatch(m -> m.contains("started resolving") && m.contains("token=0")));
		assertTrue(messages.stream().anyMatch(m -> m.contains("accepted the capture") && m.contains("token=0")));
		assertTrue(messages.stream().anyMatch(m -> m.contains("stale capture") && m.contains("token=0")));

		String joined = String.join("|", messages);

		// sensitive values must never appear in logs
		assertFalse(joined.contains("minecraft:item"), "entity type id must not be logged");
		assertFalse(joined.contains("minecraft:stone"), "block registry id must not be logged");
		assertFalse(joined.contains("minecraft:dirt"), "block registry id must not be logged");
		assertFalse(joined.contains(entityUuid.toString()), "UUID must not be logged");
		assertFalse(joined.contains("987654"), "coordinates must not be logged");
		assertFalse(joined.contains("123456"), "coordinates must not be logged");
		assertFalse(joined.contains("-42"), "coordinates must not be logged");
	}

	private static PingCaptureCoordinator coordinator(ActiveInteraction interaction, PingCaptureLogger logger) {
		return new PingCaptureCoordinator(
			DefaultTargetResolver.builtIn(TargetResolutionLogger.noop()), interaction, logger);
	}

	private static CapturedPingContext resolveWith(TargetSnapshot snapshot, TargetResolver resolver) {
		ActiveInteraction interaction = new ActiveInteraction();
		PingCaptureCoordinator coordinator =
			new PingCaptureCoordinator(resolver, interaction, PingCaptureLogger.noop());
		InteractionToken token = coordinator.begin();

		return coordinator.complete(token, snapshot).orElseThrow();
	}

	private static EntityLocalGeometryMetadata localGeometryMetadata() {
		return new EntityLocalGeometryMetadata(
			"test:entity", LocalGeometryKind.BLOCK, 1, 2, 3, "minecraft:stone", Optional.empty(),
			new WorldVector(1, 2, 3), new WorldVector(4, 5, 6));
	}

	private static void awaitLatch(CountDownLatch latch) {
		try {
			assertTrue(latch.await(5, TimeUnit.SECONDS), "timed out waiting for latch");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError("interrupted while waiting for latch", e);
		}
	}

	private static final class RecordingCaptureLogger implements PingCaptureLogger {

		private final List<String> messages = new ArrayList<>();

		@Override
		public void debug(String message, Object... args) {
			messages.add(format(message, args));
		}

		List<String> messages() {
			return List.copyOf(messages);
		}

		private static String format(String message, Object... args) {
			StringBuilder sb = new StringBuilder();
			int from = 0;
			int argIndex = 0;
			int open;

			while ((open = message.indexOf("{}", from)) >= 0) {
				sb.append(message, from, open);
				sb.append(argIndex < args.length ? String.valueOf(args[argIndex++]) : "{}");
				from = open + 2;
			}

			sb.append(message.substring(from));
			return sb.toString();
		}
	}
}
