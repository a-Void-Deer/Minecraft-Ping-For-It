package nx.pingwheel.common.client.outline;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import nx.pingwheel.common.marker.TargetKey;
import nx.pingwheel.common.mixin.DisplayBlockDisplayAccessor;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.config.EntityBlockRenderMode;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;


/**
 * Main-thread model-outline pass: renders the vanilla model glow for winning
 * block markers, once per world render frame, immediately before the vanilla
 * entity-outline {@code endOutlineBatch()} call.
 *
 * <p>Two routes are supported, selected deterministically per spec by
 * {@link BlockModelOutlineRoute}:
 * <ul>
 *   <li>{@code entity_block} — the actual {@link BlockEntity} at the block
 *       position is rendered through its real {@link BlockEntityRenderer}
 *       (dynamic geometry: chest lids, sign text, furnace flames), after
 *       validating the renderer exists and
 *       {@code BlockEntityType#isValid(currentState)} holds. When the current
 *       state has {@link RenderShape#MODEL}, its live baked model is
 *       independently attempted only through the loader-owned world-aware
 *       adapter. There is no virtual-display substitute for this source;
 *       either native geometry route may provide the glow. The renderer is
 *       invoked directly inside a try/catch (never through the dispatcher's
 *       crash-report path), with an identity {@link PoseStack} translated by
 *       {@code blockPos - cameraPos}.</li>
 *   <li>{@code block} (whitelisted ordinary block) — a single cached, virtual
 *       {@code Display.BlockDisplay} that is <em>never added to or spawned
 *       into the level</em> is repositioned at the block MIN corner, its
 *       private {@code setBlockState} is invoked through the registered
 *       {@link DisplayBlockDisplayAccessor} invoker, {@code tick()} is called
 *       once so the render state exists, and the vanilla
 *       {@code BlockDisplayRenderer} runs through the prepared
 *       {@link EntityRenderDispatcher} with explicit camera-relative x/y/z and
 *       an identity {@link PoseStack} — no +0.5 offset, no extra translation.
 *       The camera-relative position adds the live {@code BlockState}'s
 *       vanilla model offset ({@code getOffset}, computed once per frame after
 *       the current-state validation), so short-grass/flower/bamboo-style
 *       shifted models glow exactly where they appear in the world.</li>
 *   <li>provider-owned Sable {@code block} targets use the same cached virtual
 *       display and baked-model outline route when the live local state is a
 *       compatible {@link RenderShape#MODEL}; provider-owned
 *       {@code entity_block} targets use the shared entity-block geometry
 *       runner, which attempts fresh local BER and baked-model geometry (and
 *       optional sources in {@code ALL}) before retaining the native
 *       VoxelShape fallback.</li>
 * </ul>
 *
	 * <p>Built-in BER/baked attempts write exclusively through an
	 * {@link OutlineOnlyBufferSource} backed by a fresh transient
	 * {@link ByteBufferBuilder}, so a recoverable failure discards the complete
	 * attempt-local buffer. Optional sources may use a different strategy: the
	 * Flywheel mask stages fixed per-texture batches first and only then commits
	 * them to vanilla's shared {@code OutlineBufferSource}. That shared source
	 * cannot roll back a recoverable failure after one or more vertices have been
	 * written; such a source is recorded as rendered for this frame so the
	 * VoxelShape fallback cannot overlay the partial mask, and it is retried on
	 * the next frame. A fatal JVM/resource error still propagates.
	 * The adapter applies the winning ping type's opaque marker color to every
	 * vertex itself. All local-buffer work and the shared commit run
	 * synchronously on the render thread.
 *
	 * <p>Built-in attempts that throw or emit zero vertices are fail-soft: the
	 * key is not recorded and the late VoxelShape fallback covers it. An
	 * optional shared-buffer attempt that has already written a vertex is
	 * recorded for this frame even when its recoverable commit exception leaves
	 * an incomplete mask; the fallback is suppressed for that frame and the
	 * attempt is retried normally on the next frame. Only
 * {@link Exception}s, {@link LinkageError}s, and {@link AssertionError}s are
 * caught — application, linkage, and assertion failures are quarantined —
 * while resource and JVM errors ({@code OutOfMemoryError},
 * {@code StackOverflowError}, {@code InternalError}/{@code VirtualMachineError},
 * {@code ThreadDeath}) propagate. Source failure reports remain gated by block
 * registry id; detailed route reports follow subject transitions. Diagnostics may
 * include complete target/component and exception details. No world, team,
 * scoreboard, or global glowing state is ever
 * mutated; optional-mod block entity classes are never referenced directly.
 */
public final class VirtualBlockDisplayRenderer {
	private static final DiagnosticChannel MODEL_CLAIM_FAILURES = DiagnosticChannel.interval(
		"block-outline/model-claim", java.time.Duration.ofSeconds(10));
	private static final DiagnosticChannel POLICY_FAILURES = DiagnosticChannel.interval(
		"block-outline/ordinary-policy", java.time.Duration.ofSeconds(10));
	enum FailureRoute {
		POLICY("native glow policy"),
		BLOCK_ENTITY("block entity"),
		ENTITY_BLOCK("entity-block"),
		BLOCK_DISPLAY("block display");

		private final String label;

		FailureRoute(String label) {
			this.label = label;
		}
	}

	enum FailureStage {
		RENDER("render"),
		GEOMETRY_RUNNER("geometry-runner"),
		FLUSH("flush");

		private final String label;

		FailureStage(String label) {
			this.label = label;
		}
	}

	public static final VirtualBlockDisplayRenderer INSTANCE = new VirtualBlockDisplayRenderer();

	/** Registry ids already warned about this session; bounded by distinct failing blocks. */
	private final Set<String> warnOnceRegistryIds = new HashSet<>();

	private boolean displayCreationWarned;
	private @Nullable Display.BlockDisplay cachedDisplay;
	private final EntityBlockGeometryRunner entityBlockGeometryRunner;

	VirtualBlockDisplayRenderer() {
		// These built-ins are owned by the runner and intentionally never enter
		// the optional/modded registry.
		this.entityBlockGeometryRunner = new EntityBlockGeometryRunner(
			EntityBlockGeometrySourceRegistry.INSTANCE,
			new EntityBlockGeometryRunner.BuiltIn(
				EntityBlockGeometryRunner.BLOCK_ENTITY_RENDERER_SOURCE_ID,
				this::renderBlockEntity),
			new EntityBlockGeometryRunner.BuiltIn(
				EntityBlockGeometryRunner.BAKED_MODEL_SOURCE_ID,
				this::renderBakedModel));
	}

	/**
	 * Runs the model-outline pass for the prepared presentation and external
	 * snapshots.
	 *
	 * <p>Presentations whose source dimension differs, whose subject chunk is
	 * unloaded, or whose saved subject registry id no longer matches its
	 * expected identity are skipped silently (they keep their VoxelShape
	 * fallback). Successful source/subject keys are recorded into
	 * {@code frameState} so the late VoxelShape pass skips only those exact
	 * subjects. Main thread only.
	 */
	public void render(
		ClientLevel level,
		Camera camera,
		float builtInPartialTick,
		float flywheelPartialTick,
		BlockModelOutlineState frameState
	) {
		Objects.requireNonNull(level, "level");
		Objects.requireNonNull(camera, "camera");
		Objects.requireNonNull(frameState, "frameState");

		String dimensionId = level.dimension().location().toString();
		Vec3 cameraPosition = camera.getPosition();
		Minecraft minecraft = Minecraft.getInstance();
		EntityRenderDispatcher entityDispatcher = minecraft.getEntityRenderDispatcher();
		BlockEntityRenderDispatcher blockEntityDispatcher = minecraft.getBlockEntityRenderDispatcher();

		for (BlockPresentation presentation : frameState.presentations()) {
			BlockOutlineSpec spec = presentation.sourceSpec();
			TargetKey.BlockKey blockKey = spec.blockKey();

			if (!blockKey.dimensionId().equals(dimensionId)) {
				@Nullable var target = frameState.diagnostics().target(blockKey);
				if (target != null) target.skip("dimension-mismatch", true);
				continue;
			}

			renderPresentationSubjects(
				presentation,
				level,
				spec,
				blockEntityDispatcher,
				entityDispatcher,
				cameraPosition,
				builtInPartialTick,
				flywheelPartialTick,
				blockKey,
				frameState);
		}

		for (ExternalBlockFramePresentation presentation : frameState.externalPresentations()) {
			@Nullable var target = frameState.diagnostics().target(presentation.spec().blockKey());
			if (!presentation.isFor(level, dimensionId)) {
				if (target != null) target.skip("external-frame-mismatch", true);
				continue;
			}
			presentation.dispatchModels(frameState, (subject, outcomeObserver) -> renderExternalSubject(
				presentation, subject, level, cameraPosition, builtInPartialTick, flywheelPartialTick,
				entityDispatcher, blockEntityDispatcher, frameState.frameId(), outcomeObserver,
				target == null ? null : target.subject(subject)));
		}
	}

	private void renderPresentationSubjects(
		BlockPresentation presentation,
		ClientLevel level,
		BlockOutlineSpec spec,
		BlockEntityRenderDispatcher blockEntityDispatcher,
		EntityRenderDispatcher entityDispatcher,
		Vec3 cameraPosition,
		float builtInPartialTick,
		float flywheelPartialTick,
		TargetKey.BlockKey blockKey,
		BlockModelOutlineState frameState
	) {
		@Nullable var target = frameState.diagnostics().target(blockKey);
		BlockPresentationSubjectDispatcher.dispatch(
				presentation,
				subject -> BlockPresentationSubjectValidation.isLoadedAndCurrent(level, subject,
					target == null ? null : target.subject(subject), true),
				subject -> frameState.addSuccess(subject.successKey(spec)),
				(subject, outcomeObserver) -> renderOrdinarySubject(
					level,
					subject,
					spec,
					blockEntityDispatcher,
					entityDispatcher,
					cameraPosition,
					builtInPartialTick,
					flywheelPartialTick,
					blockKey,
					outcomeObserver,
					target == null ? null : target.subject(subject)), target);
	}

	/**
	 * Attempts both native-glow routes for an {@code entity_block}. A block
	 * entity may have dynamic renderer geometry and a static baked model, so a
	 * successful BER attempt must not suppress the model attempt. The model
	 * route is restricted to {@link RenderShape#MODEL}; animated/no-model
	 * states must not produce a missing-model display.
	 */
	private boolean renderEntityBlock(
		ClientLevel level,
		BlockPos pos,
		BlockState blockState,
		BlockOutlineSpec spec,
		BlockEntityRenderDispatcher blockEntityDispatcher,
		EntityRenderDispatcher entityDispatcher,
		Vec3 cameraPosition,
		float builtInPartialTick,
		float flywheelPartialTick,
		String renderTargetTypeId,
		TargetKey.BlockKey targetKey,
		@Nullable BiConsumer<String, EntityBlockGeometryOutcome> outcomeObserver,
		@Nullable BlockOutlineDiagnostics.Subject trace
	) {
		// Read the live local mode for every entity-block render attempt. It is
		// intentionally absent from the ordinary `block` route above and is not
		// cached by this renderer or by the per-frame outline state.
		EntityBlockRenderMode mode = ClientConfig.HANDLER.getConfig().getEntityBlockRenderMode();
		java.util.function.Supplier<EntityBlockGeometryContext> contextFactory =
			() -> new EntityBlockGeometryContext(
				level,
				pos,
				blockState,
				level.getBlockEntity(pos),
				spec.argbColor(),
				cameraPosition,
				builtInPartialTick,
				FlywheelRenderClock.maskPartialTick(builtInPartialTick, flywheelPartialTick),
				LevelRenderer.getLightColor(level, pos),
				entityDispatcher,
				blockEntityDispatcher,
				Minecraft.getInstance().levelRenderer,
				targetKey,
				renderTargetTypeId,
				BlockModelOutlineState.INSTANCE.frameId(),
				null);
		return entityBlockGeometryRunner.run(mode, contextFactory, outcomeObserver, trace);
	}

	private boolean renderOrdinarySubject(
		ClientLevel level,
		BlockRenderSubject subject,
		BlockOutlineSpec spec,
		BlockEntityRenderDispatcher blockEntityDispatcher,
		EntityRenderDispatcher entityDispatcher,
		Vec3 cameraPosition,
		float builtInPartialTick,
		float flywheelPartialTick,
		TargetKey.BlockKey blockKey,
		@Nullable BiConsumer<String, EntityBlockGeometryOutcome> outcomeObserver,
		@Nullable BlockOutlineDiagnostics.Subject trace
	) {
		BlockPos pos = subject.blockPos();
		BlockState blockState = subject.blockState();

		// The immutable policy is compiled by ClientConfig validation/load/set
		// paths. This frame only evaluates the current subject state against it;
		// no configured string is reparsed here. The subject target type, rather
		// than the source type, controls the route.
		BlockModelOutlineRoute route;
		try {
			route = route(ClientConfig.HANDLER.getConfig().getBlockDisplayPolicy(), subject, false, trace);
		} catch (RuntimeException | LinkageError failure) {
			if (trace != null) trace.model = "policy-failed";
			Diagnostics.client().atNormal().rateLimited(POLICY_FAILURES).report(Level.WARN,
				"block-outline/ordinary-policy", "fallback-eligible",
				"The renderer could not evaluate the native glow policy. This subject remains eligible for shape fallback.",
				() -> "target=" + blockKey + "; subject=" + subject.subjectId(), failure);
			return false;
		}

		return switch (route) {
			case ENTITY_BLOCK -> renderEntityBlock(
				level, pos, blockState, spec, blockEntityDispatcher, entityDispatcher,
				cameraPosition, builtInPartialTick, flywheelPartialTick,
				subject.renderTargetTypeId(), blockKey, outcomeObserver, trace);
			case BLOCK_DISPLAY -> renderBlockDisplay(
				level, pos, blockState, entityDispatcher,
				cameraPosition, builtInPartialTick,
				spec.argbColor(), subject.expectedBlockRegistryId(), blockKey, trace)
				== EntityBlockGeometryOutcome.RENDERED;
			case VOXEL -> false;
		};
	}

	static BlockModelOutlineRoute route(BlockDisplayPolicy policy, BlockRenderSubject subject, boolean external,
		@Nullable BlockOutlineDiagnostics.Subject trace) {
		String type = subject.renderTargetTypeId();
		BlockDisplayPolicy.Decision decision = policy.decision(type, subject.blockState());
		boolean eligible = decision == BlockDisplayPolicy.Decision.ELIGIBLE;
		BlockModelOutlineRoute route = external
			? BlockModelOutlineRoute.routeExternal(type, eligible, subject.blockState().getRenderShape() == RenderShape.MODEL)
			: BlockModelOutlineRoute.route(type, eligible);
		if (trace != null) trace.model = !eligible ? decision.name()
			: route == BlockModelOutlineRoute.VOXEL ? "NOT_MODEL" : route.name();
		return route;
	}

	/**
	 * Attempts the configured geometry route for one already-resolved external subject.
	 * The external marker key remains the geometry source identity even for a proxy owner.
	 */
	private boolean renderExternalSubject(
		ExternalBlockFramePresentation presentation,
		BlockRenderSubject subject,
		ClientLevel level,
		Vec3 cameraPosition,
		float builtInPartialTick,
		float flywheelPartialTick,
		EntityRenderDispatcher entityDispatcher,
		BlockEntityRenderDispatcher blockEntityDispatcher,
		long frameId,
		@Nullable BiConsumer<String, EntityBlockGeometryOutcome> outcomeObserver,
		@Nullable BlockOutlineDiagnostics.Subject trace
	) {
		ExternalBlockOutlineSpec spec = presentation.spec();
		BlockPos pos = subject.blockPos();
		BlockState blockState = subject.blockState();
		String renderType = subject.renderTargetTypeId();
		FailureRoute failureRoute = FailureRoute.POLICY;
		FailureStage failureStage = FailureStage.RENDER;
		try {
			BlockModelOutlineRoute route = route(ClientConfig.HANDLER.getConfig().getBlockDisplayPolicy(), subject, true, trace);

			if (route == BlockModelOutlineRoute.ENTITY_BLOCK) {
				failureRoute = FailureRoute.ENTITY_BLOCK;
				failureStage = FailureStage.GEOMETRY_RUNNER;
				EntityBlockRenderMode mode =
					ClientConfig.HANDLER.getConfig().getEntityBlockRenderMode();
				// The runner never evaluates this factory in shape-only mode. A
				// missing resident BE affects BER, not an eligible baked model.
				Supplier<EntityBlockGeometryContext> contextFactory = () -> {
					ExternalBlockReadView view = presentation.view();
					return new EntityBlockGeometryContext(
						level,
						pos,
						blockState,
						view.getBlockEntity(pos),
						spec.argbColor(),
						cameraPosition,
						builtInPartialTick,
						flywheelPartialTick,
						LevelRenderer.getLightColor(new ExternalBlockRenderView(view, level), blockState, pos),
						entityDispatcher,
						blockEntityDispatcher,
						Minecraft.getInstance().levelRenderer,
						spec.blockKey(),
						renderType,
						frameId,
						presentation.transform(),
						view);
				};
				return entityBlockGeometryRunner.run(mode, contextFactory, outcomeObserver, trace);
			}

			if (route != BlockModelOutlineRoute.BLOCK_DISPLAY) {
				return false;
			}

			// Ordinary provider-owned blocks retain the existing virtual display
			// route. The entity_block runner's baked source owns its own display
			// attempt, so entity_block never reaches this branch.
			failureRoute = FailureRoute.BLOCK_DISPLAY;
			return renderBlockDisplay(
				level,
				pos,
				blockState,
				entityDispatcher,
				builtInPartialTick,
				() -> LevelRenderer.getLightColor(level, pos),
				spec.argbColor(),
				subject.expectedBlockRegistryId(),
				spec.blockKey(),
				trace,
				() -> {
					Vec3 modelOffset = blockState.getOffset(presentation.view(), pos);
					PoseStack poseStack = presentation.transform().createPoseStack(pos, cameraPosition, modelOffset);
					return new BlockDisplayRenderArguments(
						poseStack, 0.0D, 0.0D, 0.0D, blockState.getSeed(pos));
				}) == EntityBlockGeometryOutcome.RENDERED;
		} catch (Exception | LinkageError | AssertionError failure) {
			if (trace != null) trace.model = failureStage == FailureStage.GEOMETRY_RUNNER ? "runner-failed" : "route-failed";
			recordFailure(
				subject.expectedBlockRegistryId(),
				pos,
				blockState,
				spec.blockKey(),
				Display.BlockDisplay.class,
				failureRoute,
				failureStage,
				failure);
			return false;
		}
	}

	/**
	 * Renders the actual {@link BlockEntity} at {@code pos} through its real
	 * renderer into an attempt-local transient buffer that is flushed exactly
	 * once on success. Returns the honest source outcome so the runner can
	 * distinguish empty geometry from a failed attempt.
	 */
	EntityBlockGeometryOutcome renderBlockEntity(EntityBlockGeometryContext context,
		@Nullable BlockOutlineDiagnostics.Subject trace) {
		FailureStage stage = FailureStage.RENDER;
		@Nullable PoseStack poseStack = null;
		boolean posePushed = false;

		// The whole attempt lives on its own transient buffer: a failure at
		// any point — even after an incomplete vertex — is discarded together
		// with the builder instead of corrupting a shared vanilla buffer that
		// some other code path will later flush.
		try {
			@Nullable BlockEntity blockEntity = context.blockEntity();
			@Nullable BlockPos pos = context.blockPos();
			@Nullable BlockState blockState = context.blockState();
			@Nullable BlockEntityRenderDispatcher dispatcher = context.blockEntityRenderDispatcher();

			if (blockEntity == null) return empty(trace, "no-block-entity");
			if (pos == null || blockState == null) return empty(trace, "no-block-state-or-position");
			if (dispatcher == null) return empty(trace, "no-dispatcher");
			if (!blockEntity.getType().isValid(blockState)) return empty(trace, "invalid-block-entity-type");

			@Nullable BlockEntityRenderer<BlockEntity> renderer = dispatcher.getRenderer(blockEntity);

			if (renderer == null) {
				return empty(trace, "no-renderer");
			}

			if (context.transform() == null) {
				poseStack = new PoseStack();
				poseStack.pushPose();
				posePushed = true;
				poseStack.translate(
					pos.getX() - context.cameraPosition().x,
					pos.getY() - context.cameraPosition().y,
					pos.getZ() - context.cameraPosition().z);
			} else {
				// External geometry owns the local-to-world transform. The BER
				// route deliberately receives no block-state model offset.
				poseStack = context.transform().createPoseStack(pos, context.cameraPosition(), null);
			}

			try (ByteBufferBuilder builder = new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE)) {
				MultiBufferSource.BufferSource localSource = MultiBufferSource.immediate(builder);
				OutlineOnlyBufferSource buffer = new OutlineOnlyBufferSource(localSource, context.argbColor());

				renderer.render(
					blockEntity, context.partialTick(), poseStack, buffer,
					context.packedLight(), OverlayTexture.NO_OVERLAY);

				EntityBlockGeometryOutcome outcome =
					EntityBlockGeometryOutcome.fromEmittedVertices(buffer.vertexCount());
				if (outcome != EntityBlockGeometryOutcome.RENDERED) {
					return empty(trace, "zero-vertices");
				}

				stage = FailureStage.FLUSH;
				localSource.endBatch();
				return outcome;
			}
		} catch (Exception | LinkageError | AssertionError throwable) {
			if (trace != null) trace.sourceReason = stage.label;
			recordFailure(
				failureRegistryId(context), context.blockPos(), context.blockState(),
				context.targetKey(), context.blockEntity(), FailureRoute.BLOCK_ENTITY, stage, throwable);
			return EntityBlockGeometryOutcome.FAILED;
		} finally {
			if (posePushed) {
				poseStack.popPose();
			}
		}
	}

	private static EntityBlockGeometryOutcome empty(@Nullable BlockOutlineDiagnostics.Subject trace, String reason) {
		if (trace != null) trace.sourceReason = reason;
		return EntityBlockGeometryOutcome.EMPTY;
	}

	EntityBlockGeometryOutcome renderBakedModel(EntityBlockGeometryContext context,
		@Nullable BlockOutlineDiagnostics.Subject trace) {
		if (context.blockState() == null) return empty(trace, "no-block-state");
		if (context.blockState().getRenderShape() != RenderShape.MODEL) return empty(trace, "not-model");

		return applyWorldAwareBakedModelOutcome(renderWorldAwareBakedModel(context, trace));
	}

	/**
	 * Attempts the loader-owned world-aware route in deterministic registration
	 * order. The first claiming adapter owns the outcome; no claim leaves the
	 * entity-block baked source empty because a virtual BlockDisplay is not a
	 * world-aware model equivalent.
	 */
	private WorldAwareBlockModelOutlineOutcome renderWorldAwareBakedModel(
		EntityBlockGeometryContext context, @Nullable BlockOutlineDiagnostics.Subject trace
	) {
		return attemptWorldAwareBakedModel(
			WorldAwareBlockModelOutlineAdapterRegistry.INSTANCE.snapshot(),
			context,
			adapter -> renderClaimedWorldAwareBakedModel(adapter, context, trace), trace);
	}

	/**
	 * Selects the first claiming adapter in registration order. A failure while
	 * checking an adapter's claim is fail-soft and is treated exactly like an
	 * unhandled adapter, so another adapter can still claim the target.
	 */
	static WorldAwareBlockModelOutlineOutcome attemptWorldAwareBakedModel(
		List<WorldAwareBlockModelOutlineAdapter> adapters,
		EntityBlockGeometryContext context,
		Function<WorldAwareBlockModelOutlineAdapter, WorldAwareBlockModelOutlineOutcome> claimedAttempt
	) {
		return attemptWorldAwareBakedModel(adapters, context, claimedAttempt, null);
	}

	static WorldAwareBlockModelOutlineOutcome attemptWorldAwareBakedModel(
		List<WorldAwareBlockModelOutlineAdapter> adapters,
		EntityBlockGeometryContext context,
		Function<WorldAwareBlockModelOutlineAdapter, WorldAwareBlockModelOutlineOutcome> claimedAttempt,
		@Nullable BlockOutlineDiagnostics.Subject trace
	) {
		Objects.requireNonNull(adapters, "adapters");
		Objects.requireNonNull(context, "context");
		Objects.requireNonNull(claimedAttempt, "claimedAttempt");

		for (WorldAwareBlockModelOutlineAdapter adapter : adapters) {
			final boolean claims;
			try {
				claims = adapter.handles(context);
			} catch (Exception | LinkageError | AssertionError failure) {
				if (trace != null) trace.adapterProbeFailures++;
				Diagnostics.client().atNormal().rateLimited(MODEL_CLAIM_FAILURES).report(Level.WARN, "world-aware-model-handles",
					"adapter-probe-failed",
					"The world-aware block model adapter failed while checking whether it handles the target, so the renderer skipped this adapter and continues with later adapters.",
					() -> "adapter=" + adapterId(adapter) + "; context=" + context, failure);
				continue;
			}

			if (!claims) {
				continue;
			}

			WorldAwareBlockModelOutlineOutcome outcome = Objects.requireNonNull(
				claimedAttempt.apply(adapter), "claimedAttempt result");
			if (trace != null && outcome == WorldAwareBlockModelOutlineOutcome.EMPTY) trace.sourceReason = "zero-vertices";
			return outcome;
		}

		if (trace != null) trace.sourceReason = adapters.isEmpty() ? "no-adapters" : "no-claim";
		return WorldAwareBlockModelOutlineOutcome.UNHANDLED;
	}

	/**
	 * Keeps buffer ownership and commit semantics in the common renderer. A
	 * claimed adapter never reaches a virtual display route, regardless of
	 * whether it emits no vertices or fails during dispatch/commit.
	 */
	private WorldAwareBlockModelOutlineOutcome renderClaimedWorldAwareBakedModel(
		WorldAwareBlockModelOutlineAdapter adapter,
		EntityBlockGeometryContext context, @Nullable BlockOutlineDiagnostics.Subject trace
	) {
		FailureStage stage = FailureStage.RENDER;
		try (ByteBufferBuilder builder = new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE)) {
			MultiBufferSource.BufferSource localSource = MultiBufferSource.immediate(builder);
			OutlineOnlyBufferSource buffer = new OutlineOnlyBufferSource(localSource, context.argbColor());

			adapter.render(context, buffer);
			WorldAwareBlockModelOutlineOutcome outcome = buffer.vertexCount() > 0
				? WorldAwareBlockModelOutlineOutcome.RENDERED
				: WorldAwareBlockModelOutlineOutcome.EMPTY;
			if (outcome == WorldAwareBlockModelOutlineOutcome.EMPTY) {
				return outcome;
			}

			stage = FailureStage.FLUSH;
			localSource.endBatch();
			return outcome;
		} catch (Exception | LinkageError | AssertionError failure) {
			if (trace != null) trace.sourceReason = stage.label;
			recordWorldAwareFailure(adapter, context, stage, failure);
			return WorldAwareBlockModelOutlineOutcome.FAILED;
		}
	}

	void recordWorldAwareFailure(WorldAwareBlockModelOutlineAdapter adapter, EntityBlockGeometryContext context,
		FailureStage stage, Throwable failure) {
		recordFailure(failureRegistryId(context), context.blockPos(), context.blockState(), context.targetKey(),
			adapter, FailureRoute.ENTITY_BLOCK, stage, failure, () -> adapterId(adapter));
	}

	/**
	 * Converts the world-aware adapter result to the built-in baked-source
	 * result. An entity-block baked model has no virtual-display equivalent:
	 * only a claimed adapter that actually emits geometry can render this
	 * source. An unhandled target therefore remains empty so the runner can
	 * continue with independent sources and, if none render, the late
	 * VoxelShape route can take over.
	 */
	static EntityBlockGeometryOutcome applyWorldAwareBakedModelOutcome(
		WorldAwareBlockModelOutlineOutcome outcome
	) {
		Objects.requireNonNull(outcome, "outcome");

		return switch (outcome) {
			case UNHANDLED, EMPTY -> EntityBlockGeometryOutcome.EMPTY;
			case RENDERED -> EntityBlockGeometryOutcome.RENDERED;
			case FAILED -> EntityBlockGeometryOutcome.FAILED;
		};
	}

	/**
	 * Renders the cached virtual {@code BlockDisplay} at the block MIN corner
	 * through the vanilla {@code BlockDisplayRenderer} into an attempt-local
	 * transient buffer that is flushed exactly once on success. Returns
	 * the honest source outcome so empty/failed attempts retain the VoxelShape
	 * fallback.
	 */
	private EntityBlockGeometryOutcome renderBlockDisplay(
		ClientLevel level,
		BlockPos pos,
		BlockState blockState,
		EntityRenderDispatcher dispatcher,
		Vec3 cameraPosition,
		float partialTick,
		int argbColor,
		String failureRegistryId,
		TargetKey.BlockKey targetKey,
		@Nullable BlockOutlineDiagnostics.Subject trace
	) {
		return renderBlockDisplay(
			level,
			pos,
			blockState,
			dispatcher,
			partialTick,
			() -> LevelRenderer.getLightColor(level, pos),
			argbColor,
			failureRegistryId,
			targetKey,
			trace,
			() -> {
				Vec3 renderPosition = BlockDisplayPlacement.cameraRelative(
					pos, cameraPosition, blockState.getOffset(level, pos));
				return new BlockDisplayRenderArguments(
					new PoseStack(),
					renderPosition.x,
					renderPosition.y,
					renderPosition.z,
					blockState.getSeed(pos));
			});
	}

	private EntityBlockGeometryOutcome renderBlockDisplay(
		ClientLevel level,
		BlockPos pos,
		BlockState blockState,
		EntityRenderDispatcher dispatcher,
		float partialTick,
		IntSupplier packedLightSupplier,
		int argbColor,
		String failureRegistryId,
		TargetKey targetKey,
		@Nullable BlockOutlineDiagnostics.Subject trace,
		Supplier<BlockDisplayRenderArguments> argumentsSupplier
	) {
		if (dispatcher == null) {
			return displayOutcome(trace, EntityBlockGeometryOutcome.EMPTY, "no-dispatcher");
		}

		Objects.requireNonNull(packedLightSupplier, "packedLightSupplier");
		Objects.requireNonNull(argumentsSupplier, "argumentsSupplier");

		@Nullable Display.BlockDisplay display = displayFor(level);

		if (display == null) {
			return displayOutcome(trace, EntityBlockGeometryOutcome.EMPTY, "display-creation-failed");
		}

		FailureStage stage = FailureStage.RENDER;
		EntityBlockGeometryOutcome outcome;

		// The whole attempt lives on its own transient buffer: a failure at
		// any point — even after an incomplete vertex — is discarded together
		// with the builder instead of corrupting a shared vanilla buffer that
		// some other code path will later flush.
		try (ByteBufferBuilder builder = new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE)) {
			MultiBufferSource.BufferSource localSource = MultiBufferSource.immediate(builder);
			OutlineOnlyBufferSource buffer = new OutlineOnlyBufferSource(localSource, argbColor);

			display.setPos(pos.getX(), pos.getY(), pos.getZ());
			((DisplayBlockDisplayAccessor) display).pingForItSetBlockState(blockState);

			// One tick so the display's render state and block render state
			// exist; the vanilla BlockDisplayRenderer returns early without
			// them.
			display.tick();

			// The vanilla BlockDisplayRenderer places the model from the
			// translated block min corner/origin passed here, so the glow is
			// placed at the block MIN corner minus the camera, plus the live
			// state's vanilla model offset (BlockState#getOffset: short grass,
			// flowers, bamboo, ...) exactly as the block appears in the world.
			// The offset is computed exactly once per frame, after the chunk/
			// registry/whitelist validation above; `setPos` stays at the
			// integer MIN corner and no PoseStack translation applies the
			// offset.

			// The model render seed follows the live state and actual block
			// position (BlockState#getSeed), exactly as the vanilla chunk
			// renderer derives it, so weighted/rotated models (turtle eggs,
			// sea pickles, ...) resolve the same variant the world shows.
			// The seed is scoped only around the vanilla render dispatch:
			// the ModelBlockRenderer mixin substitutes it for the vanilla
			// seed inside the scope, and resolves to the vanilla seed outside
			// it. The scope is restored before any failure reaches the
			// fail-soft catch below.
			BlockDisplayRenderArguments arguments = argumentsSupplier.get();

			// This display is synthetic and must not participate in F3+B. The
			// dispatcher would otherwise append RenderType.lines() hitbox
			// vertices to this model-outline buffer. Save the exact vanilla flag,
			// disable it only for this dispatch, and restore it in finally so the
			// scoped guard cannot mutate persistent dispatcher state after an
			// ordinary return or any caught throwable.
			boolean shouldRenderHitBoxes = dispatcher.shouldRenderHitBoxes();
			if (shouldRenderHitBoxes) {
				dispatcher.setRenderHitBoxes(false);
			}

			try {
				// For external BlockDisplays, x/y/z MUST remain zero: the
				// precision-safe PoseStack already carries camera-relative
				// translation, orientation, and scale; vanilla applies coordinates
				// verbatim, so nonzero values would double-transform the display.
				BlockModelRenderSeed.runWithSeed(arguments.modelSeed(), () -> dispatcher.render(
					display,
					arguments.x(),
					arguments.y(),
					arguments.z(),
					0.0F,
					partialTick,
					arguments.poseStack(),
					buffer,
					packedLightSupplier.getAsInt()));
			} finally {
				if (shouldRenderHitBoxes) {
					dispatcher.setRenderHitBoxes(true);
				}
			}

			outcome = EntityBlockGeometryOutcome.fromEmittedVertices(buffer.vertexCount());
			if (outcome == EntityBlockGeometryOutcome.RENDERED) {
				stage = FailureStage.FLUSH;
				localSource.endBatch();
			}
		} catch (Exception | LinkageError | AssertionError throwable) {
			// Setup and render share one fail-soft path. A partially mutated
			// virtual display must never be reused: drop the cache so the next
			// attempt rebuilds it from scratch.
			cachedDisplay = null;
			recordFailure(
				failureRegistryId, pos, blockState, targetKey, Display.BlockDisplay.class,
				FailureRoute.BLOCK_DISPLAY, stage, throwable);
			return displayOutcome(trace, EntityBlockGeometryOutcome.FAILED, stage.label);
		}
		return displayOutcome(trace, outcome, outcome == EntityBlockGeometryOutcome.EMPTY ? "zero-vertices" : null);
	}

	private static EntityBlockGeometryOutcome displayOutcome(@Nullable BlockOutlineDiagnostics.Subject trace,
		EntityBlockGeometryOutcome outcome, @Nullable String reason) {
		if (trace != null) {
			trace.sourceReason = reason;
			trace.source("block-display", outcome);
		}
		return outcome;
	}

	private record BlockDisplayRenderArguments(
		PoseStack poseStack, double x, double y, double z, long modelSeed
	) {
		private BlockDisplayRenderArguments {
			Objects.requireNonNull(poseStack, "poseStack");
		}
	}

	/**
	 * Returns the single cached virtual block display for {@code level},
	 * recreating it when the display no longer belongs to the same level object
	 * or after {@link #clear()}. The display is never added to the level.
	 */
	private @Nullable Display.BlockDisplay displayFor(ClientLevel level) {
		if (cachedDisplay != null && cachedDisplay.level() == level) {
			return cachedDisplay;
		}

		try {
			cachedDisplay = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
			return cachedDisplay;
		} catch (Exception | LinkageError | AssertionError throwable) {
			if (!displayCreationWarned && Diagnostics.client().atNormal().isEnabled(Level.ERROR)) {
				displayCreationWarned = true;
				Diagnostics.client().atNormal().report(Level.ERROR, "virtual-display-create", "display-creation-fallback",
					"Creating the virtual block display failed, so this block-display attempt produced no geometry and the VoxelShape fallback remains eligible.",
					() -> "unable to create virtual block display; stage=display-creation; class="
						+ Display.BlockDisplay.class.getName(),
					throwable);
			}

			cachedDisplay = null;
			return null;
		}
	}

	/**
	 * Drops the cached virtual display; called at the shared client-world
	 * replacement/unload boundary so the previous level cannot stay reachable,
	 * and when leaving a server so a stale level identity can never be reused.
	 */
	public void clear() {
		cachedDisplay = null;
	}

	/**
	 * Records a fail-soft model-outline attempt failure once per block
	 * registry id (the id keys the warn-once bookkeeping only). The lazily
	 * preformatted message includes the complete target, registry, position,
	 * source/block class, failure stage ({@code render}, {@code geometry-runner},
	 * or {@code flush}), and
	 * exception class; bounded exception formatting preserves the original
	 * causal/suppressed stack. The session-level warning still
	 * prevents per-frame warning spam.
	 */
	void recordFailure(
		String registryId,
		@Nullable BlockPos position,
		@Nullable BlockState blockState,
		@Nullable TargetKey targetKey,
		@Nullable Object sourceTarget,
		FailureRoute route,
		FailureStage stage,
		Throwable throwable
	) {
		recordFailure(registryId, position, blockState, targetKey, sourceTarget, route, stage, throwable, null);
	}

	private void recordFailure(
		String registryId,
		@Nullable BlockPos position,
		@Nullable BlockState blockState,
		@Nullable TargetKey targetKey,
		@Nullable Object sourceTarget,
		FailureRoute route,
		FailureStage stage,
		Throwable throwable,
		@Nullable Supplier<String> adapterId
	) {
		if (Diagnostics.client().atNormal().isEnabled(Level.ERROR) && warnOnceRegistryIds.add(registryId)) {
			Diagnostics.client().atNormal().report(Level.ERROR, "block-outline-model/source-render-failed", "fallback-eligible",
				"The block outline model source failed while rendering the target subject, so this source did not count as rendered and the VoxelShape fallback remains eligible.",
				() -> failureMessage(
					registryId, position, blockState, targetKey, sourceTarget,
					route, stage, throwable, adapterId == null ? null : adapterId.get()),
				throwable);
		}
	}

	private static String failureMessage(
		String registryId,
		@Nullable BlockPos position,
		@Nullable BlockState blockState,
		@Nullable TargetKey targetKey,
		@Nullable Object sourceTarget,
		FailureRoute route,
		FailureStage stage,
		@Nullable Throwable throwable,
		@Nullable String adapterId
	) {
		String blockClass = blockState == null || blockState.getBlock() == null
			? "<null>" : blockState.getBlock().getClass().getName();
		String sourceClass = sourceTarget == null ? "<null>"
			: sourceTarget instanceof Class<?> type ? type.getName() : sourceTarget.getClass().getName();
		String target = targetDescription(targetKey);
		String positionText = position == null
			? "<null>"
			: position.getX() + "," + position.getY() + "," + position.getZ();
		String exceptionClass = throwable == null ? "<null>" : throwable.getClass().getName();
		return "block outline model pass failed; route=" + route.label
			+ "; stage=" + stage.label
			+ "; target=" + target
			+ "; registry=" + registryId
			+ "; adapterId=" + (adapterId == null ? "<not-applicable>" : adapterId)
			+ "; position=" + positionText
			+ "; class=" + sourceClass
			+ "; blockClass=" + blockClass
			+ "; exceptionClass=" + exceptionClass
			+ "; voxelFallback=eligible";
	}

	private static String targetDescription(@Nullable TargetKey targetKey) {
		if (targetKey == null) {
			return "<unknown>";
		}

		return switch (targetKey) {
			case TargetKey.BlockKey block ->
				"dimension=" + block.dimensionId()
					+ "; position=" + block.x() + "," + block.y() + "," + block.z()
					+ "; blockRegistryId=" + block.blockRegistryId();
			case TargetKey.ExternalBlockKey external ->
				"dimension=" + external.dimensionId()
					+ "; provider=" + external.providerId()
					+ "; stableTargetId=" + external.stableTargetId()
					+ "; expectedBlockRegistryId=" + external.expectedBlockRegistryId();
			case TargetKey.DoubleChestKey chest -> chest.toString();
			case TargetKey.VaultKey vault -> vault.toString();
			case TargetKey.CreateTankKey tank -> tank.toString();
			case TargetKey.EntityKey entity ->
				"dimension=" + entity.dimensionId() + "; entity=" + entity.locator();
			case TargetKey.LocationKey location ->
				"dimension=" + location.dimensionId()
					+ "; position=" + location.x() + "," + location.y() + "," + location.z();
		};
	}

	private static String failureRegistryId(EntityBlockGeometryContext context) {
		if (context.blockState() == null) {
			return "<unknown>";
		}

		var registryKey = BuiltInRegistries.BLOCK.getKey(context.blockState().getBlock());
		return registryKey == null ? "<unknown>" : registryKey.toString();
	}

	private static String adapterId(WorldAwareBlockModelOutlineAdapter adapter) {
		return Objects.requireNonNullElse(WorldAwareBlockModelOutlineAdapterRegistry.INSTANCE.registeredId(adapter),
			EntityBlockGeometrySourceIds.UNAVAILABLE);
	}
}
