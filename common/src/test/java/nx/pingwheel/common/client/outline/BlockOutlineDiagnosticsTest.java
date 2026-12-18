package nx.pingwheel.common.client.outline;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.minecraft.SharedConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import nx.pingwheel.common.config.EntityBlockRenderMode;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.integration.IntegrationDiagnosticCapture;
import nx.pingwheel.common.marker.TargetKey;
import nx.pingwheel.common.topology.DoubleChestFixture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4d;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The production frame, source, live-shape and batch seams, without a GL context. */
@NotNullByDefault
class BlockOutlineDiagnosticsTest {
	private final BlockModelOutlineState frame = BlockModelOutlineState.INSTANCE;
	private final BlockOutlineDiagnostics diagnostics = frame.diagnostics();
	private final World level = DoubleChestFixture.allocate(World.class);
	private final Lines lines = new Lines();
	private final AtomicInteger submissions = new AtomicInteger();

	@BeforeAll static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@AfterEach void clear() { frame.clear(); }

	@Test void ordinaryShapeFailuresSkipOnlyThatSubjectAndChangesAndRecoveryAreReportedOnce() {
		ProbeState state = new ProbeState();
		BlockPresentation first = presentation(41, state);
		BlockPresentation second = presentation(42, Blocks.STONE.defaultBlockState());
		Degenerate degenerate = new Degenerate();
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL, LoggingProfile.DEEP)) {
			state.shape = () -> { throw new IllegalStateException("shape-original"); };
			fallback(first, second);
			state.shape = () -> { throw new LinkageError("another incompatible shape"); };
			fallback(first, second);
			assertEquals(48, lines.vertices, "both frames still draw the unaffected cube");
			assertEquals(1, messages(capture, Level.WARN).size());
			assertTrue(messages(capture, Level.WARN).getFirst().contains("shape-original"));
			state.shape = Shapes::empty;
			fallback(first, second);
			state.shape = () -> degenerate;
			fallback(first, second);
			state.shape = Shapes::block;
			fallback(first, second);
			fallback(first, second);
			assertEquals(6, state.calls);
			assertEquals(12, level.reads);
			assertEquals(1, degenerate.traversals);
			assertEquals(6, submissions.get());
			assertEquals(8 * 24, lines.vertices);
			var reports = messages(capture, Level.DEBUG);
			assertEquals(5, reports.size(), "one unaffected target; four distinct results for its sibling");
			assertContains(reports.get(0), "marker=41", "route=ordinary", "models=PIPELINE_UNAVAILABLE",
				"shape=shape-read-failed", "submitted=false");
			assertContains(reports.get(1), "marker=42", "shape=edges-emitted", "submitted=true");
			assertContains(reports.get(2), "marker=41", "shape=empty-shape", "submitted=false");
			assertContains(reports.get(3), "marker=41", "shape=no-valid-edges", "submitted=false");
			assertContains(reports.get(4), "marker=41", "handling=recovered", "shape=edges-emitted", "submitted=true");
			assertTrue(reports.stream().noneMatch(text -> text.contains("shape-original")));
		}
	}

	@Test void disabledDetailDoesNotTrackOrConsumeTheFirstObservationAndWorldClearRearmsIt() {
		ProbeState state = new ProbeState();
		BlockPresentation block = presentation(47, state);
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL, LoggingProfile.NORMAL)) {
			for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEBUG)) {
				Diagnostics.setProfile(DiagnosticSide.CLIENT, profile);
				capture.level(profile == LoggingProfile.NORMAL ? Level.ALL : Level.OFF);
				prepare(block);
				assertNull(diagnostics.target(block.sourceSpec().blockKey()));
				draw(submissions::incrementAndGet);
			}
			assertTrue(capture.events().isEmpty());
			capture.level(Level.ALL);
			fallback(block);
			fallback(block);
			assertEquals(1, capture.events().size());
			frame.clear();
			fallback(block);
			assertEquals(2, capture.events().size());
			assertEquals(5, state.calls);
			assertEquals(5, submissions.get());
		}
	}

	@Test void aThrowingBatchIsNotAConfirmedSubmissionAndRethrowsTheSameFailureOnce() {
		var block = presentation(73, Blocks.STONE.defaultBlockState());
		var failure = new IllegalStateException("private-batch-message");
		for (LoggingProfile profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
			try (var capture = new IntegrationDiagnosticCapture(Level.ALL, profile)) {
				prepare(block);
				assertSame(failure, assertThrows(IllegalStateException.class, () -> draw(() -> { throw failure; })));
				var errors = messages(capture, Level.ERROR);
				assertEquals(1, errors.size());
				assertContains(errors.getFirst(), "end-batch");
				if (profile == LoggingProfile.NORMAL) {
					assertEquals(1, capture.events().size());
					assertFalse(errors.getFirst().contains("private-batch-message"));
					assertFalse(errors.getFirst().contains("minecraft:stone"));
				} else {
					assertContains(errors.getFirst(), "private-batch-message");
					assertContains(messages(capture, Level.DEBUG).getFirst(), "shape=edges-emitted", "submitted=false", "late=ABORTED");
					fallback(block);
					assertEquals(2, messages(capture, Level.DEBUG).size());
					assertContains(messages(capture, Level.DEBUG).getLast(), "submitted=true");
				}
			}
		}
	}

	@Test void aPartialSharedWriteIsNotIsolatedAsAShapeReadOrFlushed() {
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			prepare(presentation(18, Blocks.STONE.defaultBlockState()));
			var failure = new LinkageError("second endpoint");
			lines.failure = failure;
			assertSame(failure, assertThrows(LinkageError.class, () -> draw(submissions::incrementAndGet)));
			assertEquals(0, submissions.get());
			assertEquals(1, messages(capture, Level.ERROR).size());
			assertTrue(messages(capture, Level.WARN).isEmpty());
			assertContains(messages(capture, Level.ERROR).getFirst(), "late-draw", "second endpoint");
			assertContains(messages(capture, Level.DEBUG).getFirst(), "submitted=false", "late=ABORTED");
		}
	}

	@Test void sourceOrderAndEmptyReasonsComeFromTheAttemptWithoutExtraProbesOrContexts() {
		BlockState state = Blocks.CHEST.defaultBlockState();
		var block = presentation(51, state);
		var dispatcher = new BlockEntityRenderDispatcher(null, null, null, null, null);
		var renderer = new VirtualBlockDisplayRenderer();
		var registry = new EntityBlockGeometrySourceRegistry();
		var ids = new AtomicInteger();
		var contexts = new AtomicInteger();
		registry.register(new CountingSource(ids));
		registry.register(EntityBlockGeometrySource.of("test:recovery", ignored -> EntityBlockGeometryOutcome.RENDERED));
		var runner = new EntityBlockGeometryRunner(registry,
			new EntityBlockGeometryRunner.BuiltIn("test:ber", renderer::renderBlockEntity),
			new EntityBlockGeometryRunner.BuiltIn("test:baked", renderer::renderBakedModel));
		int registrationReads = ids.get();
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (int attempt = 0; attempt < 4; attempt++) {
				prepare(block);
				var target = Objects.requireNonNull(diagnostics.target(block.sourceSpec().blockKey()));
				@Nullable var entity = attempt < 2 ? null : new ChestBlockEntity(BlockPos.ZERO, state);
				var mode = attempt == 3 ? EntityBlockRenderMode.VOXEL_SHAPE_ONLY : EntityBlockRenderMode.ALL;
				BlockPresentationSubjectDispatcher.dispatch(block, ignored -> true,
					subject -> frame.addSuccess(subject.successKey(block.sourceSpec())), (subject, observer) -> {
						var trace = Objects.requireNonNull(target.subject(subject));
						assertEquals(BlockModelOutlineRoute.ENTITY_BLOCK, VirtualBlockDisplayRenderer.route(
							BlockDisplayPolicy.compile(List.of("*:*"), List.of()), subject, false, trace));
						return runner.run(mode, () -> {
							contexts.incrementAndGet();
							return new EntityBlockGeometryContext(null, BlockPos.ZERO, state, entity, -1, Vec3.ZERO,
								0, 0, 0, null, dispatcher, null, block.sourceSpec().blockKey(), "entity_block", 0, null);
						}, observer, trace);
					}, target);
				assertEquals(attempt != 3, frame.allCoveredByModels());
				diagnostics.finish(BlockOutlineDiagnostics.Late.COMPLETE);
			}
			assertEquals(registrationReads + 3, ids.get());
			assertEquals(12, contexts.get());
			assertEquals(1, messages(capture, Level.ERROR).size(), "the source owns its exception just once");
			var reports = messages(capture, Level.DEBUG);
			assertEquals(3, reports.size());
			assertContains(reports.get(0), "test:ber:EMPTY(no-block-entity), test:baked:EMPTY(not-model), "
				+ "test:broken:FAILED(source-threw), test:recovery:RENDERED", "success=true", "shape=not-attempted");
			assertContains(reports.get(1), "test:ber:EMPTY(no-renderer)");
			assertContains(reports.get(2), "mode=voxel_shape_only", "sources=[]", "success=false");
		}
	}

	@Test void policyAndAdapterOutcomesRecordWhatWasActuallyChecked() {
		var block = presentation(64, Blocks.STONE.defaultBlockState());
		var subject = block.renderSubjects().getFirst();
		var probes = new AtomicInteger();
		var adapter = WorldAwareBlockModelOutlineAdapter.of("test:probe", context -> probes.incrementAndGet() > 1,
			(context, buffer) -> fail("the test injects the claimed attempt"));
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (int i = 0; i < 5; i++) {
				prepare(block);
				var target = Objects.requireNonNull(diagnostics.target(block.sourceSpec().blockKey()));
				var trace = Objects.requireNonNull(target.subject(subject));
				if (i < 2) {
					var policy = BlockDisplayPolicy.compile(i == 0 ? List.of() : List.of("*:*"), List.of("minecraft:stone"));
					assertEquals(BlockModelOutlineRoute.VOXEL, VirtualBlockDisplayRenderer.route(policy, subject, false, trace));
				} else {
					var outcome = VirtualBlockDisplayRenderer.attemptWorldAwareBakedModel(i == 2 ? List.of() : List.of(adapter),
						EntityBlockGeometryContext.empty(), claimed -> WorldAwareBlockModelOutlineOutcome.EMPTY, trace);
					trace.source("test:baked", VirtualBlockDisplayRenderer.applyWorldAwareBakedModelOutcome(outcome));
				}
				draw(submissions::incrementAndGet);
			}
			assertEquals(2, probes.get());
			var events = messages(capture, Level.DEBUG);
			assertEquals(5, events.size());
			assertContains(events.get(0), "WHITELIST_MISS", "sources=[]");
			assertContains(events.get(1), "BLACKLIST_MATCH", "sources=[]");
			assertContains(events.get(2), "EMPTY(no-adapters)");
			assertContains(events.get(3), "EMPTY(no-claim)");
			assertContains(events.get(4), "EMPTY(zero-vertices)");
		}
	}

	@Test void externalFrameAbsenceAndResetCoverageUseTheSelectedKeyAndOnlyReadUncoveredSubjects() {
		var target = Target.ExternalBlockTarget.committed("minecraft:overworld", "sable", "plot-7",
			"minecraft:stone", "private-locator", false);
		var spec = new ExternalBlockOutlineSpec(new MarkerId(92), (TargetKey.ExternalBlockKey) TargetKey.from(target),
			target, "block", "attention", -1);
		var reads = new AtomicInteger();
		var view = new ExternalBlockReadView(level, pos -> { reads.incrementAndGet(); return Blocks.STONE.defaultBlockState(); },
			pos -> fail("no entity read"));
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (int i = 0; i < 3; i++) {
				frame.beginFrame();
				diagnostics.models(BlockOutlineDiagnostics.Models.ENTERED);
				boolean unavailable = i == 0;
				frame.preparePresentations(List.of(), List.of(spec), ignored -> fail(),
					ignored -> unavailable ? Optional.empty() : ExternalBlockFramePresentation.resolve(spec, BlockPos.ZERO, view, new Matrix4d()));
				reads.set(0);
				if (!unavailable) frame.externalPresentations().getFirst().dispatchModels(frame, (subject, observer) -> true);
				if (i == 2) frame.clearSuccesses();
				if (frame.allCoveredByModels()) diagnostics.finish(BlockOutlineDiagnostics.Late.COMPLETE);
				else draw(submissions::incrementAndGet);
				assertEquals(i, reads.get());
			}
			assertEquals(1, submissions.get());
			var reports = messages(capture, Level.DEBUG);
			assertEquals(3, reports.size());
			assertTrue(reports.stream().noneMatch(text -> text.contains("private-locator")));
			assertContains(reports.get(0), "route=external", "plot-7", "no-external-frame", "shape=not-attempted");
			assertContains(reports.get(1), "success=true", "shape=not-attempted");
			assertContains(reports.get(2), "plot-7", "reset=missing-post-chain", "shape=edges-emitted", "submitted=true");
		}
	}

	@Test void missingModelAndLateHooksDoNotTurnEmptyPresentationsIntoSuccesses() {
		var first = presentation(11, Blocks.STONE.defaultBlockState());
		var second = presentation(12, Blocks.DIRT.defaultBlockState());
		var registry = new BlockPresentationResolverRegistry(false);
		registry.register(BlockPresentationResolver.of("test:empty", ignored -> BlockPresentationResolution.handled(List.of())));
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			frame.beginFrame();
			frame.preparePresentations(List.of(first.sourceSpec(), second.sourceSpec()), List.of(), spec ->
				registry.resolve(new BlockPresentationContext(level, spec), diagnostics.target(spec.blockKey())), unused -> fail());
			assertEquals(2, level.reads);
			assertTrue(frame.allCoveredByModels());
			frame.beginFrame(); // abandoned before the late hook
			var events = messages(capture, Level.DEBUG);
			assertEquals(2, events.size());
			assertContains(events.get(0), "marker=11", "resolver-handled-empty", "models=NOT_OBSERVED", "late=NOT_OBSERVED");
			assertContains(events.get(1), "marker=12", "source-registry-mismatch", "shape=not-attempted");
			assertFalse(frame.emitted());
		}
	}

	@Test void aBrokenOrdinaryPreparationDoesNotPublishStaleSubjectsOrStopTheNextTarget() {
		var first = presentation(31, Blocks.STONE.defaultBlockState());
		var second = presentation(32, Blocks.STONE.defaultBlockState());
		var calls = new AtomicInteger();
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (boolean failFirst : List.of(false, true, false)) {
				frame.beginFrame();
				frame.preparePresentations(List.of(first.sourceSpec(), second.sourceSpec()), List.of(), spec -> {
					calls.incrementAndGet();
					if (spec == second.sourceSpec()) return second;
					if (failFirst) throw new LinkageError("unavailable state");
					return first;
				}, unused -> fail());
				assertEquals(failFirst, frame.presentations().getFirst().isEmpty());
				draw(submissions::incrementAndGet);
			}
			assertEquals(6, calls.get());
			assertEquals(5, level.reads);
			assertEquals(1, messages(capture, Level.WARN).size());
			var events = messages(capture, Level.DEBUG);
			assertEquals(4, events.size());
			assertContains(events.get(2), "marker=31", "source-resolution-failed", "shape=not-attempted");
			assertContains(events.get(3), "marker=31", "handling=recovered", "submitted=true");
		}
	}

	@Test void ownerCoverageIsDistinctFromAnAttemptAndPostResetRestoresBothFallbacks() {
		var source = presentation(21, Blocks.STONE.defaultBlockState());
		var lower = source.renderSubjects().getFirst();
		var upper = new BlockRenderSubject("upper", lower.blockPos().above(), lower.blockState(), "minecraft:stone",
			"block", BlockPresentationRelation.COMPOSITE);
		var pair = new BlockPresentation(source.sourceSpec(), List.of(lower, upper),
			List.of(new BlockPresentationCoverageRelation("direct", "test:owner", "upper")));
		var attempts = new AtomicInteger();
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (boolean reset : List.of(false, true, false)) {
				prepare(pair);
				BlockPresentationSubjectDispatcher.dispatch(pair, ignored -> true,
					subject -> frame.addSuccess(subject.successKey(source.sourceSpec())), (subject, observer) -> {
						assertSame(lower, subject);
						attempts.incrementAndGet();
						Objects.requireNonNull(observer).accept("test:owner", EntityBlockGeometryOutcome.RENDERED);
						return true;
					}, diagnostics.target(source.sourceSpec().blockKey()));
				assertTrue(frame.allCoveredByModels());
				if (reset) {
					frame.clearSuccesses();
					draw(submissions::incrementAndGet);
				} else {
					diagnostics.runPostProcess(() -> {}, () -> {});
					diagnostics.finish(BlockOutlineDiagnostics.Late.COMPLETE);
				}
			}
			assertEquals(3, attempts.get());
			assertEquals(2, level.reads);
			assertEquals(1, submissions.get());
			var events = messages(capture, Level.DEBUG);
			assertEquals(6, events.size());
			assertContains(events.get(1), "subject=upper", "covered-by-owner-source", "shape=not-attempted", "sources=[]");
			assertContains(events.get(3), "subject=upper", "reset=missing-post-chain", "shape=edges-emitted", "submitted=true");
			assertContains(events.get(5), "subject=upper", "handling=recovered", "post=processed", "submitted=false");
		}
	}

	@Test void anotherSubjectsFailedShapeBatchDoesNotChangeOrRecoverAProcessedModel() {
		var model = presentation(71, Blocks.STONE.defaultBlockState());
		var shape = presentation(72, Blocks.STONE.defaultBlockState());
		var empty = new ProbeState();
		empty.shape = Shapes::empty;
		var skipped = presentation(73, empty);
		var failure = new IllegalStateException("shape batch");
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			for (boolean broken : List.of(false, true, false)) {
				prepare(model, shape, skipped);
				modelSuccess(model);
				diagnostics.runPostProcess(() -> {}, () -> {});
				if (broken) {
					assertSame(failure, assertThrows(IllegalStateException.class, () -> draw(() -> { throw failure; })));
				} else {
					draw(submissions::incrementAndGet);
				}
			}
			var events = messages(capture, Level.DEBUG);
			assertEquals(5, events.size(), "only the subject contributing edges changes on batch failure and recovery");
			assertContains(events.get(0), "marker=71", "post=processed", "shape=not-attempted");
			assertContains(events.get(1), "marker=72", "submitted=true");
			assertContains(events.get(2), "marker=73", "shape=empty-shape", "submitted=false");
			assertContains(events.get(3), "marker=72", "late=ABORTED", "submitted=false");
			assertContains(events.get(4), "marker=72", "handling=recovered", "submitted=true");
			assertEquals(1, messages(capture, Level.ERROR).size());
			assertEquals(3 * 24, lines.vertices);
		}
	}

	@Test void sourceSuccessWithoutACompletedPostChainCanRecoverThroughShapeSubmission() {
		var block = presentation(74, Blocks.STONE.defaultBlockState());
		var failure = new LinkageError("post chain failed");
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			prepare(block);
			modelSuccess(block);
			assertSame(failure, assertThrows(LinkageError.class, () -> diagnostics.runPostProcess(
				() -> { throw failure; }, () -> fail("a failed chain must not advance to bindWrite"))));
			fallback(block);
			prepare(block);
			modelSuccess(block);
			// No AFTER hook: the next frame closes the previous observation without claiming post success.
			fallback(block);
			var events = messages(capture, Level.DEBUG);
			assertEquals(4, events.size());
			assertContains(events.get(0), "success=true", "post=failed", "shape=not-attempted");
			assertContains(events.get(1), "handling=recovered", "submitted=true");
			assertContains(events.get(2), "success=true", "post=not-observed", "handling=changed");
			assertContains(events.get(3), "handling=recovered", "submitted=true");
			var errors = messages(capture, Level.ERROR);
			assertEquals(1, errors.size());
			assertContains(errors.getFirst(), "handling=post-process", "post chain failed");
		}
	}

	@Test void bindFailurePreservesTheCompletedProcessAndPropagatesOnce() {
		var block = presentation(75, Blocks.STONE.defaultBlockState());
		var failure = new IllegalStateException("private rebind failure");
		var processes = new AtomicInteger();
		for (var profile : List.of(LoggingProfile.NORMAL, LoggingProfile.DEEP)) {
			try (var capture = new IntegrationDiagnosticCapture(Level.ALL, profile)) {
				prepare(block);
				modelSuccess(block);
				processes.set(0);
				assertSame(failure, assertThrows(IllegalStateException.class, () -> diagnostics.runPostProcess(
					processes::incrementAndGet, () -> { throw failure; })));
				assertEquals(1, processes.get());
				var errors = messages(capture, Level.ERROR);
				assertEquals(1, errors.size());
				assertContains(errors.getFirst(), "handling=bind-write");
				if (profile == LoggingProfile.NORMAL) {
					assertEquals(1, capture.events().size());
					assertFalse(errors.getFirst().contains("private rebind failure"));
				} else {
					assertContains(errors.getFirst(), "private rebind failure");
					fallback(block);
					var events = messages(capture, Level.DEBUG);
					assertContains(events.getFirst(), "post=processed", "bind=failed", "shape=not-attempted");
					assertContains(events.getLast(), "handling=changed", "submitted=true");
				}
			}
		}
	}

	@Test void aLargeStableSelectionDoesNotChurnHistoryOrCapRendering() {
		int count = BlockOutlineDiagnostics.MAX_TARGETS + 2;
		BlockPresentation @Unmodifiable [] blocks = java.util.stream.IntStream.range(0, count)
			.mapToObj(id -> presentation(id, Blocks.STONE.defaultBlockState())).toArray(BlockPresentation[]::new);
		try (var capture = new IntegrationDiagnosticCapture(Level.ALL)) {
			fallback(blocks);
			var events = messages(capture, Level.DEBUG);
			assertEquals(BlockOutlineDiagnostics.MAX_TARGETS + 1, events.size());
			assertContains(events.getFirst(), "omittedTargets=2");
			fallback(blocks);
			assertEquals(events.size(), capture.events().size());
			assertEquals(2 * count, level.reads);
			assertEquals(2 * count * 24, lines.vertices);
		}
	}

	private void fallback(BlockPresentation... blocks) {
		prepare(blocks);
		diagnostics.models(BlockOutlineDiagnostics.Models.PIPELINE_UNAVAILABLE);
		draw(submissions::incrementAndGet);
	}

	private void modelSuccess(BlockPresentation block) {
		BlockPresentationSubjectDispatcher.dispatch(block, ignored -> true,
			subject -> frame.addSuccess(subject.successKey(block.sourceSpec())), (subject, observer) -> true,
			diagnostics.target(block.sourceSpec().blockKey()));
	}

	private void prepare(BlockPresentation... blocks) {
		frame.beginFrame();
		BlockModelOutlineTestSupport.prepare(frame, blocks);
		diagnostics.models(BlockOutlineDiagnostics.Models.ENTERED);
	}

	private void draw(Runnable submit) {
		diagnostics.runLate(() -> {
			BlockOutlineRenderer.render(level, new Camera(), Vec3.ZERO, lines, frame);
			diagnostics.submit(submit);
		});
	}

	private static BlockPresentation presentation(int id, BlockState state) {
		String registry = BlockPresentationContext.blockRegistryId(state);
		String type = state.hasBlockEntity() ? "entity_block" : "block";
		var spec = new BlockOutlineSpec(new MarkerId(id), new TargetKey.BlockKey("minecraft:overworld", id, 64, 0, registry),
			type, "attention", -1);
		return new BlockPresentation(spec, List.of(new BlockRenderSubject("direct", new BlockPos(id, 64, 0), state,
			registry, type, BlockPresentationRelation.DIRECT)));
	}

	private static @Unmodifiable List<String> messages(IntegrationDiagnosticCapture capture, Level severity) {
		return capture.events().stream().filter(event -> event.getLevel() == severity)
			.map(event -> event.getMessage().getFormattedMessage()).toList();
	}

	private static void assertContains(String report, String... facts) {
		for (String fact : facts) assertTrue(report.contains(fact), () -> "Missing " + fact + " in " + report);
	}

	@NotNullByDefault
	private record CountingSource(AtomicInteger reads) implements EntityBlockGeometrySource {
		@Override public String id() { reads.incrementAndGet(); return "test:broken"; }
		@Override public EntityBlockGeometryOutcome attempt(EntityBlockGeometryContext context) {
			throw new IllegalStateException("unavailable");
		}
	}

	@NotNullByDefault
	private static final class World extends ClientLevel {
		int reads;
		private World() { super(null, null, null, null, 0, 0, null, null, false, 0); }
		@Override public ResourceKey<net.minecraft.world.level.Level> dimension() { return net.minecraft.world.level.Level.OVERWORLD; }
		@Override public boolean hasChunkAt(BlockPos pos) { return true; }
		@Override public BlockState getBlockState(BlockPos pos) { reads++; return Blocks.STONE.defaultBlockState(); }
		@Override public int getHeight() { return 384; }
		@Override public int getMinBuildHeight() { return -64; }
	}

	@NotNullByDefault
	private static final class ProbeState extends BlockState {
		int calls;
		Supplier<VoxelShape> shape = Shapes::block;
		ProbeState() { super(Blocks.STONE, new Reference2ObjectArrayMap<>(), MapCodec.unit(Blocks.STONE.defaultBlockState())); }
		@Override public VoxelShape getShape(BlockGetter level, BlockPos pos, CollisionContext context) {
			calls++;
			return shape.get();
		}
	}

	@NotNullByDefault
	private static final class Degenerate extends VoxelShape {
		int traversals;
		Degenerate() { super(new BitSetDiscreteVoxelShape(1, 1, 1)); }
		@Override public boolean isEmpty() { return false; }
		@Override public DoubleList getCoords(Direction.Axis axis) { return fail("no separate coordinate pass"); }
		@Override public void forAllEdges(Shapes.DoubleLineConsumer action) {
			traversals++;
			action.consume(0, 0, 0, 0, 0, 0);
		}
	}

	@NotNullByDefault
	private static final class Lines implements VertexConsumer {
		int vertices;
		@Nullable LinkageError failure;
		@Override public VertexConsumer addVertex(float x, float y, float z) {
			if (++vertices == 2 && failure != null) throw failure;
			return this;
		}
		@Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
		@Override public VertexConsumer setUv(float u, float v) { return this; }
		@Override public VertexConsumer setUv1(int u, int v) { return this; }
		@Override public VertexConsumer setUv2(int u, int v) { return this; }
		@Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
	}
}
