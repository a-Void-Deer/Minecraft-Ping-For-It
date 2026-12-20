package nx.pingwheel.common.presentation.minecraft;

import nx.pingwheel.common.diagnostics.Diagnostics;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import nx.pingwheel.common.config.ServerConfig;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.integration.ExternalBlockServerProviders;
import nx.pingwheel.common.integration.externalblock.BlockReadSource;
import nx.pingwheel.common.integration.externalblock.ResolvedBlockReadSource;
import nx.pingwheel.common.marker.AuthoritativeTargetValidation;
import nx.pingwheel.common.marker.MinecraftAuthoritativeTargetValidator;
import nx.pingwheel.common.name.TargetNameJsonCodec;
import nx.pingwheel.common.network.PresentationPreviewC2SPacket;
import nx.pingwheel.common.network.PresentationPreviewS2CPacket;
import nx.pingwheel.common.platform.IPlatformNetworkService;
import nx.pingwheel.common.presentation.PresentationAdapter;
import nx.pingwheel.common.presentation.PresentationBasic;
import nx.pingwheel.common.presentation.PresentationSection;
import nx.pingwheel.common.presentation.preview.PresentationPreviewAccess;
import nx.pingwheel.common.presentation.preview.PresentationPreviewServer;
import nx.pingwheel.common.resolve.DefaultTargetResolver;
import nx.pingwheel.common.resolve.TargetResolutionLogger;

/** Active-server thread bridge; no marker, materialization, inventory runtime or second sampler. */
final class MinecraftPresentationPreview implements PresentationPreviewServer.Host {
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel MEMBER_FAILURE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-server-preview-member", java.time.Duration.ofSeconds(10));
	private final MinecraftServer server;
	MinecraftPresentationPreview(MinecraftServer server) { this.server = server; }
	@Override public Optional<PresentationPreviewAccess> access(UUID player, String type) {
		return server.isSameThread() ? PresentationServer.previewAccess(player, type) : Optional.empty();
	}
	@Override public int intervalTicks(UUID player, String id) {
		PresentationAdapter adapter = PresentationServer.previewAdapter(id);
		return adapter == null ? Integer.MAX_VALUE : PresentationServer.previewSettings().interval(id, adapter.minUpdateIntervalTicks());
	}
	@Override public int scanBudget() { return PresentationServer.previewSettings().scanBudget(); }
	@Override public PresentationPreviewServer.Capture capture(UUID player, PresentationPreviewC2SPacket request,
		PresentationPreviewAccess authorized, PresentationAdapter.CaptureBudget budget) {
		return capture(request, authorized, PresentationServer.previewAdapter(request.adapterId()), budget,
			() -> {
				ServerConfig config = ServerConfig.HANDLER.getConfig();
				// Validation needs a name component but must never read a name that was not demanded.
				// This placeholder is used only in the verdict, never captured or published.
				return new MinecraftAuthoritativeTargetValidator(server, config.getPingDistance(), config.isPlayerTrackingEnabled(),
					(owner, target) -> TargetNameJsonCodec.UNKNOWN, ExternalBlockServerProviders.registry()).validate(player, request.target());
			},
			(target, demand) -> PresentationServer.basic(server, player, target, demand),
			(target, demand) -> candidateBasic(target, demand));
	}
	/** Candidate-only safe source read; never materializes, acquires or mutates provider state. */
	private PresentationSection candidateBasic(Target target, Set<String> demand) {
		if (!(target instanceof Target.ExternalBlockTarget external)) return null;
		Optional<ResolvedBlockReadSource> resolved = previewReadSource(external);
		if (resolved.isEmpty()) return null;
		ResolvedBlockReadSource source = resolved.orElseThrow();
		return candidateBasic(source.descriptor(), external, demand, source::containsMember,
			() -> {
				Target.BlockTarget physical = source.descriptor().blockTarget();
				BlockPos position = new BlockPos(physical.x(), physical.y(), physical.z());
				return source.level().isOutsideBuildHeight(position) || !source.level().isLoaded(position)
					? null : source.level().getBlockState(position);
			},
			() -> source.level() instanceof ServerLevel level
				? PresentationServer.externalName(
					ExternalBlockServerProviders.registry().resolveName(level, external), server.registryAccess(), null, demand)
				: null);
	}
	/** Safe candidate read seam: binding and positive membership precede every demanded getter. */
	static PresentationSection candidateBasic(BlockReadSource source, Target target, Set<String> demand,
		Predicate<BlockPos> memberGate, Supplier<BlockState> readState,
		Supplier<PresentationServer.ExternalNameObservation> resolveName) {
		if (source == null || !(target instanceof Target.ExternalBlockTarget external) || !external.isCandidate()
			|| !MinecraftBlockReadSources.sameReadBinding(source.target(), external) || memberGate == null) return null;
		Target.BlockTarget physical = source.blockTarget();
		BlockPos position = new BlockPos(physical.x(), physical.y(), physical.z());
		// The root must still be inside the resolved member scope before any state
		// read or provider name resolution; membership is provider state, not a
		// second world read.
		try { if (!memberGate.test(position)) return null; }
		catch (RuntimeException | LinkageError unavailable) {
			Diagnostics.server().atDetailed().rateLimited(MEMBER_FAILURE).warn("presentation/preview-member-gate", "deny-member", unavailable,
				() -> "The preview member gate failed for an external block candidate, so the candidate preview is unavailable; target=" + target + " member=" + position);
			return null;
		}
		BlockState state = null;
		if (demand.contains(PresentationBasic.BLOCK_STATE)) {
			state = readState.get();
			var id = state == null ? null : BuiltInRegistries.BLOCK.getKey(state.getBlock());
			if (state == null || state.isAir() || id == null || !physical.blockRegistryId().equals(id.toString())) return null;
		}
		return PresentationServer.basicPreview(source, external, state, demand, resolveName);
	}
	private Optional<ResolvedBlockReadSource> previewReadSource(Target.ExternalBlockTarget external) {
		ResourceLocation dimension = ResourceLocation.tryParse(external.dimensionId());
		if (dimension == null) return Optional.empty();
		ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
		if (level == null) return Optional.empty();
		return MinecraftBlockReadSources.resolvePreviewReadSource(level, external);
	}
	/** Production admission/capture seam: ports expose reads, not marker mutation or cached values. */
	static PresentationPreviewServer.Capture capture(PresentationPreviewC2SPacket request, PresentationPreviewAccess access,
		PresentationAdapter adapter, PresentationAdapter.CaptureBudget budget, Supplier<AuthoritativeTargetValidation> validate,
		BiFunction<Target, Set<String>, PresentationSection> basic) {
		return capture(request, access, adapter, budget, validate, basic, (target, demand) -> null);
	}
	static PresentationPreviewServer.Capture capture(PresentationPreviewC2SPacket request, PresentationPreviewAccess access,
		PresentationAdapter adapter, PresentationAdapter.CaptureBudget budget, Supplier<AuthoritativeTargetValidation> validate,
		BiFunction<Target, Set<String>, PresentationSection> basic,
		BiFunction<Target, Set<String>, PresentationSection> candidateBasic) {
		if (request == null || request.isCorrupt() || request.kind() != PresentationPreviewC2SPacket.Kind.READ
			|| access == null || adapter == null || adapter.deliveryMode() != PresentationAdapter.DeliveryMode.SECTION
			|| !adapter.adapterId().equals(request.adapterId()) || access.epoch() != request.epoch() || access.view() != request.view()
			|| !access.targetTypeId().equals(request.targetTypeId()) || !access.fields(request.adapterId()).containsAll(request.fields())
			|| access.adapters().get(request.adapterId()).schema() != adapter.schema()) return outcome(PresentationPreviewS2CPacket.Status.REJECTED);
		if (!budget.scan()) return outcome(PresentationPreviewS2CPacket.Status.DEFERRED);
		var verdict = validate.get();
		if (verdict == null || !verdict.isAccepted()) return outcome(PresentationPreviewS2CPacket.Status.REJECTED);
		var validated = verdict.validatedTarget().orElseThrow();
		boolean candidate = request.target() instanceof Target.ExternalBlockTarget external && external.isCandidate();
		// The validator already performed the nonallocating provider validation and
		// the anchor range check; a candidate must still match its normalized
		// identity including the opaque locator before any provider content read.
		if (candidate) {
			if (!MinecraftBlockReadSources.sameReadBinding(request.target(), validated.normalizedTarget()))
				return outcome(PresentationPreviewS2CPacket.Status.REJECTED);
		} else if (!request.target().equals(validated.normalizedTarget())) {
			return outcome(PresentationPreviewS2CPacket.Status.REJECTED);
		}
		var resolved = DefaultTargetResolver.builtIn(TargetResolutionLogger.global(Diagnostics.server()))
			.resolve(validated.normalizedTarget(), validated.matchContext());
		if (!request.targetTypeId().equals(resolved.targetType().id())) return outcome(PresentationPreviewS2CPacket.Status.REJECTED);
		Set<String> demand = Set.copyOf(request.fields()); // Queue already intersected fresh and advertised access.
		PresentationSection section;
		if (adapter.adapterId().equals(PresentationBasic.ID)) {
			if (!budget.scan()) return outcome(PresentationPreviewS2CPacket.Status.DEFERRED);
			section = candidate ? candidateBasic.apply(validated.normalizedTarget(), demand)
				: basic.apply(validated.normalizedTarget(), demand);
		} else {
			if (budget.remaining() == 0) return outcome(PresentationPreviewS2CPacket.Status.DEFERRED);
			// The preview source resolves candidates itself; the default keeps collect.
			section = adapter.collectPreview(PresentationServer.detached(validated.normalizedTarget()), demand, budget);
		}
		section = PresentationServer.sanitize(adapter, section, demand);
		return section == null || section.stale() ? outcome(PresentationPreviewS2CPacket.Status.UNAVAILABLE)
			: new PresentationPreviewServer.Capture(section, PresentationPreviewS2CPacket.Status.RESULT);
	}
	private static PresentationPreviewServer.Capture outcome(PresentationPreviewS2CPacket.Status status) {
		return new PresentationPreviewServer.Capture(null, status);
	}
	@Override public boolean send(UUID playerId, PresentationPreviewS2CPacket packet) {
		if (!server.isSameThread()) return false;
		var player = server.getPlayerList().getPlayer(playerId);
		if (player == null) return false;
		IPlatformNetworkService.INSTANCE.sendToClient(packet, player);
		return true;
	}
}
