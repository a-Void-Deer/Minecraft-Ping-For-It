package nx.pingwheel.common.integration.externalblock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import org.jetbrains.annotations.NotNullByDefault;
import java.time.Duration;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Deterministic registry and dispatch boundary for external block providers.
 * Providers are selected by their exact stable id; registration order is
 * retained and the first registration for an id wins.
 */
public final class ExternalBlockServerProviderRegistry {

	private final Map<String, ExternalBlockServerProvider> providers = new LinkedHashMap<>();
	/** Empty registry positively has no external storage; unsupported registered providers remain UNKNOWN. */
	public synchronized nx.pingwheel.common.presentation.inventory.minecraft.InventoryValidationBudget.Cost membershipCost() {
		var cost = nx.pingwheel.common.presentation.inventory.minecraft.InventoryValidationBudget.NONE;
		for (var provider : providers.values()) cost = cost.plus(provider.membershipCost()); return cost;
	}
	public ExternalBlockServerProvider.Membership membership(ServerLevel level, BlockPos position,
		nx.pingwheel.common.presentation.inventory.minecraft.InventoryValidationBudget.Allowance allowance) {
		boolean unknown = false; boolean conflict = false;
		ExternalBlockServerProvider.Membership found = ExternalBlockServerProvider.Membership.OUTSIDE;
		@Nullable ArrayList<MembershipFailure> failures = null;
		synchronized (this) {
			for (var provider : providers.values()) {
				ExternalBlockServerProvider.Membership value;
				try { value = provider.membership(level, position, allowance); }
				catch (nx.pingwheel.common.presentation.inventory.minecraft.InventoryItemBudget.CaptureLimitException deferred) { throw deferred; }
				catch (RuntimeException | LinkageError failure) {
					value = ExternalBlockServerProvider.Membership.UNKNOWN;
					if (failures == null) failures = new ArrayList<>(1);
					failures.add(new MembershipFailure(provider, position, failure));
				}
				if (value == null || value.state() == ExternalBlockServerProvider.MembershipState.UNKNOWN) unknown = true;
				else if (value.state() == ExternalBlockServerProvider.MembershipState.INSIDE) {
					if (found.state() == ExternalBlockServerProvider.MembershipState.INSIDE && !found.equals(value)) {
						conflict = true;
						break;
					}
					found = value;
				}
			}
		}
		if (failures != null) {
			for (var failure : failures) membershipFailure(failure.provider(), failure.position(), failure.failure());
		}
		if (conflict) return ExternalBlockServerProvider.Membership.UNKNOWN;
		return found.state() == ExternalBlockServerProvider.MembershipState.INSIDE ? found : unknown ? ExternalBlockServerProvider.Membership.UNKNOWN : found;
	}

	/**
	 * Registers a provider. A duplicate id is ignored, which makes optional
	 * bootstrap registration idempotent without making provider ordering depend
	 * on unordered discovery.
	 */
	public synchronized void register(ExternalBlockServerProvider provider) {
		Objects.requireNonNull(provider, "provider");
		String id = Objects.requireNonNull(provider.providerId(), "provider.providerId");

		if (id.isBlank() || id.length() > Target.ExternalBlockTarget.MAX_IDENTIFIER_LENGTH) {
			throw new IllegalArgumentException("provider id must be non-blank and bounded");
		}

		providers.putIfAbsent(id, provider);
	}

	public synchronized boolean isEmpty() {
		return providers.isEmpty();
	}

	public synchronized @Unmodifiable List<ExternalBlockServerProvider> providers() {
		return List.copyOf(new ArrayList<>(providers.values()));
	}

	public synchronized @Nullable ExternalBlockServerProvider find(@Nullable String providerId) {
		return providerId == null ? null : providers.get(providerId);
	}

	public ExternalBlockServerProvider.ValidationResult validate(
		ServerLevel level, Target.ExternalBlockTarget candidate
	) {
		if (level == null || candidate == null || !candidate.isCandidate()) {
			return new ExternalBlockServerProvider.ValidationResult.Invalid();
		}

		ExternalBlockServerProvider provider = find(candidate.providerId());

		if (provider == null) {
			return new ExternalBlockServerProvider.ValidationResult.Invalid();
		}

		try {
			ExternalBlockServerProvider.@Nullable ValidationResult result = provider.validate(level, candidate);
			if (result == null) nullResult("validate", provider);
			return result == null
				? new ExternalBlockServerProvider.ValidationResult.Invalid()
				: result;
		} catch (RuntimeException | LinkageError failure) {
			failure("validate", provider, failure);
			return new ExternalBlockServerProvider.ValidationResult.Invalid();
		}
	}

	public ExternalBlockServerProvider.MaterializationResult materialize(
		ServerLevel level, Target.ExternalBlockTarget candidate
	) {
		if (level == null || candidate == null || !candidate.isCandidate()) {
			return new ExternalBlockServerProvider.MaterializationResult.Invalid();
		}

		ExternalBlockServerProvider provider = find(candidate.providerId());

		if (provider == null) {
			return new ExternalBlockServerProvider.MaterializationResult.Invalid();
		}

		try {
			ExternalBlockServerProvider.@Nullable MaterializationResult result = provider.materialize(level, candidate);
			if (result == null) nullResult("materialize", provider);
			return result == null
				? new ExternalBlockServerProvider.MaterializationResult.Invalid()
				: result;
		} catch (RuntimeException | LinkageError failure) {
			failure("materialize", provider, failure);
			return new ExternalBlockServerProvider.MaterializationResult.Invalid();
		}
	}

	public ExternalBlockServerProvider.RefreshResult refresh(
		ServerLevel level, Target.ExternalBlockTarget committed
	) {
		if (level == null || committed == null || !committed.isCommitted()) {
			return new ExternalBlockServerProvider.RefreshResult.Invalid();
		}

		ExternalBlockServerProvider provider = find(committed.providerId());

		if (provider == null) {
			return new ExternalBlockServerProvider.RefreshResult.Invalid();
		}

		try {
			ExternalBlockServerProvider.@Nullable RefreshResult result = provider.refresh(level, committed);
			if (result == null) nullResult("refresh", provider);
			return result == null
				? new ExternalBlockServerProvider.RefreshResult.Invalid()
				: result;
		} catch (RuntimeException | LinkageError failure) {
			failure("refresh", provider, failure);
			return new ExternalBlockServerProvider.RefreshResult.Invalid();
		}
	}

	/** Candidate Content access is additive and never falls back to materialization/observation. */
	public java.util.Optional<ResolvedBlockReadSource> resolvePreviewReadSource(
		ServerLevel level, Target.ExternalBlockTarget candidate
	) {
		return resolveReadSource(level, candidate, true);
	}

	public java.util.Optional<ResolvedBlockReadSource> resolveCommittedReadSource(
		ServerLevel level, Target.ExternalBlockTarget committed
	) {
		return resolveReadSource(level, committed, false);
	}

	private java.util.Optional<ResolvedBlockReadSource> resolveReadSource(
		ServerLevel level, Target.ExternalBlockTarget target, boolean preview
	) {
		if (level == null || target == null || target.isCandidate() != preview
			|| level.getServer() == null || !level.getServer().isSameThread()
			|| !target.dimensionId().equals(level.dimension().location().toString())) {
			return java.util.Optional.empty();
		}
		ExternalBlockServerProvider provider = find(target.providerId());
		try {
			var result = invokeReadSource(provider, level, target, preview);
			if (result == null || result.isEmpty()) return java.util.Optional.empty();
			var source = result.orElseThrow();
			var descriptor = source.descriptor();
			var physical = descriptor.blockTarget();
			if (source.level() != level || !BlockReadSource.sameTargetBinding(target, descriptor.target())
				|| !target.providerId().equals(descriptor.providerId())
				|| !source.containsMember(new BlockPos(physical.x(), physical.y(), physical.z()))) {
				return java.util.Optional.empty();
			}
			return result;
		} catch (RuntimeException | LinkageError unavailable) {
			failure(preview ? "preview-source-binding" : "committed-source-binding", provider, unavailable);
			return java.util.Optional.empty();
		}
	}

	static java.util.Optional<ResolvedBlockReadSource> invokeReadSource(@Nullable ExternalBlockServerProvider provider,
		@Nullable ServerLevel level, Target.@Nullable ExternalBlockTarget target, boolean preview) {
		if (provider == null || target == null || target.isCandidate() != preview) return java.util.Optional.empty();
		try {
			if (!target.providerId().equals(provider.providerId())) return java.util.Optional.empty();
			@Nullable var result = preview ? provider.resolvePreviewReadSource(level, target)
				: provider.resolveCommittedReadSource(level, target);
			if (result == null) nullResult(preview ? "preview-read-source" : "committed-read-source", provider);
			return result == null ? java.util.Optional.empty() : result;
		} catch (RuntimeException | LinkageError unavailable) {
			failure(preview ? "preview-read-source" : "committed-read-source", provider, unavailable);
			return java.util.Optional.empty();
		}
	}

	/** Resolves and validates one current committed external block observation. */
	public ExternalBlockServerProvider.ObservationResult observeBlock(
		MinecraftServer server, ServerLevel level, Target.ExternalBlockTarget committed
	) {
		ExternalBlockServerProvider provider = committed == null ? null : find(committed.providerId());
		return observeBlockWithAccess(server, level, committed, provider,
			(ignored, target) -> provider.observeBlock(level, target), LIVE_ACCESS);
	}

	static ExternalBlockServerProvider.ObservationResult observeBlockWithAccess(
		Object serverToken, Object levelToken, Target.ExternalBlockTarget committed,
		ExternalBlockServerProvider provider, ObservationInvoker invoker, ObservationWorldAccess access
	) {
		if (committed == null || !committed.isCommitted()) {
			return new ExternalBlockServerProvider.ObservationResult.Invalid();
		}
		if (access == null || !access.isServerThread(serverToken)
			|| !access.sameServer(serverToken, levelToken)
			|| !access.sameDimension(levelToken, committed.dimensionId())) {
			return new ExternalBlockServerProvider.ObservationResult.Invalid();
		}
		if (provider == null || invoker == null) {
			return new ExternalBlockServerProvider.ObservationResult.TemporarilyUnavailable();
		}
		ExternalBlockServerProvider.ObservationResult result = invokeObservation(invoker, levelToken, committed, provider);
		return validateObservation(serverToken, levelToken, committed, result, access);
	}

	static ExternalBlockServerProvider.ObservationResult validateObservation(
		MinecraftServer server, ServerLevel level, Target.ExternalBlockTarget committed,
		ExternalBlockServerProvider.ObservationResult result
	) {
		return validateObservation(server, level, committed, result, LIVE_ACCESS);
	}

	static ExternalBlockServerProvider.ObservationResult validateObservation(
		Object serverToken, Object levelToken, Target.ExternalBlockTarget committed,
		ExternalBlockServerProvider.ObservationResult result, ObservationWorldAccess access
	) {
		if (committed == null || !committed.isCommitted()) {
			return new ExternalBlockServerProvider.ObservationResult.Invalid();
		}
		if (!(result instanceof ExternalBlockServerProvider.ObservationResult.Available available)) {
			return result == null
				? new ExternalBlockServerProvider.ObservationResult.TemporarilyUnavailable() : result;
		}
		ExternalBlockServerProvider.BlockObservation observation = available.observation();
		if (observation == null || observation.level() != levelToken
			|| !access.sameServer(serverToken, levelToken)
			|| !access.sameDimension(levelToken, committed.dimensionId())
			|| !access.isServerThread(serverToken)
			|| !access.isLoaded(levelToken, observation.position())) {
			return new ExternalBlockServerProvider.ObservationResult.Invalid();
		}
		BlockState localState = access.state(levelToken, observation.position());
		var actualId = localState == null ? null : BuiltInRegistries.BLOCK.getKey(localState.getBlock());
		if (localState == null || localState.isAir() || actualId == null
			|| !committed.expectedBlockRegistryId().equals(actualId.toString())
			|| !localState.equals(observation.state())) {
			return new ExternalBlockServerProvider.ObservationResult.Invalid();
		}
		return available;
	}

	@FunctionalInterface
	interface ObservationInvoker {
		ExternalBlockServerProvider.ObservationResult observe(Object levelToken,
			Target.ExternalBlockTarget committed);
	}

	interface ObservationWorldAccess {
		boolean sameServer(Object serverToken, Object levelToken);
		boolean sameDimension(Object levelToken, String expectedDimension);
		boolean isServerThread(Object serverToken);
		boolean isLoaded(Object levelToken, BlockPos position);
		BlockState state(Object levelToken, BlockPos position);
	}

	private static final ObservationWorldAccess LIVE_ACCESS = new ObservationWorldAccess() {
		@Override
		public boolean sameServer(Object serverToken, Object levelToken) {
			return levelToken instanceof ServerLevel level
				&& serverToken instanceof MinecraftServer server && level.getServer() == server;
		}

		@Override
		public boolean sameDimension(Object levelToken, String expectedDimension) {
			return levelToken instanceof ServerLevel level
				&& expectedDimension.equals(level.dimension().location().toString());
		}

		@Override
		public boolean isServerThread(Object serverToken) {
			return serverToken instanceof MinecraftServer server && server.isSameThread();
		}

		@Override
		public boolean isLoaded(Object levelToken, BlockPos position) {
			return levelToken instanceof ServerLevel level && level.isLoaded(position);
		}

		@Override
		public BlockState state(Object levelToken, BlockPos position) {
			return levelToken instanceof ServerLevel level ? level.getBlockState(position) : null;
		}
	};

	static ExternalBlockServerProvider.ObservationResult invokeObservation(
		ExternalBlockServerProvider provider, ServerLevel level, Target.ExternalBlockTarget committed
	) {
		return invokeObservation((ignored, target) -> provider.observeBlock(level, target), level, committed, provider);
	}

	static ExternalBlockServerProvider.ObservationResult invokeObservation(
		ObservationInvoker invoker, Object level, Target.ExternalBlockTarget committed
	) {
		return invokeObservation(invoker, level, committed, null);
	}

	private static ExternalBlockServerProvider.ObservationResult invokeObservation(
		ObservationInvoker invoker, Object level, Target.ExternalBlockTarget committed,
		@Nullable ExternalBlockServerProvider provider
	) {
		try {
			ExternalBlockServerProvider.@Nullable ObservationResult result = invoker.observe(level, committed);
			if (result == null) nullResult("observe-block", provider);
			return result == null
				? new ExternalBlockServerProvider.ObservationResult.TemporarilyUnavailable()
				: result;
		} catch (RuntimeException | LinkageError failure) {
			failure("observe-block", provider, failure);
			return new ExternalBlockServerProvider.ObservationResult.TemporarilyUnavailable();
		}
	}

	public java.util.Optional<ExternalBlockServerProvider.ExternalBlockName> resolveName(
		ServerLevel level, Target.ExternalBlockTarget committed
	) {
		if (level == null || committed == null) {
			return java.util.Optional.empty();
		}

		ExternalBlockServerProvider provider = find(committed.providerId());

		if (provider == null) {
			return java.util.Optional.empty();
		}

		try {
			java.util.@Nullable Optional<ExternalBlockServerProvider.ExternalBlockName> result =
				provider.resolveName(level, committed);
			if (result == null) nullResult("resolve-name", provider);
			return result == null ? java.util.Optional.empty() : result;
		} catch (RuntimeException | LinkageError failure) {
			failure("resolve-name", provider, failure);
			return java.util.Optional.empty();
		}
	}

	/** Forwards the authoritative range observation without exposing provider APIs to core code. */
	public void observeValidationDistance(
		ServerLevel level,
		Target.ExternalBlockTarget target,
		nx.pingwheel.common.marker.MarkerAnchor anchor,
		double distance,
		boolean withinRange
	) {
		if (level == null || target == null || anchor == null) {
			return;
		}

		ExternalBlockServerProvider provider = find(target.providerId());

		if (provider == null) {
			return;
		}

		try {
			provider.observeValidationDistance(level, target, anchor, distance, withinRange);
		} catch (RuntimeException | LinkageError failure) {
			failure("observe-validation-distance", provider, failure);
			// Diagnostics must never change authoritative validation behavior.
		}
	}

	/** Releases one committed marker reference, if its provider is registered. */
	public void release(MinecraftServer server, Target.ExternalBlockTarget committed) {
		if (server == null || committed == null || !committed.isCommitted()) {
			return;
		}

		ExternalBlockServerProvider provider = find(committed.providerId());

		if (provider == null) {
			return;
		}

		try {
			provider.release(server, committed);
		} catch (RuntimeException | LinkageError failure) {
			failure("release", provider, failure);
			// Provider cleanup is deliberately fail-soft. A later server close can
			// still give the provider one final opportunity to release its index.
		}
	}

	/** Releases one committed marker reference and carries its marker id when available. */
	public void release(
		MinecraftServer server, Target.ExternalBlockTarget committed, String markerId
	) {
		if (server == null || committed == null || !committed.isCommitted()) {
			return;
		}

		ExternalBlockServerProvider provider = find(committed.providerId());

		if (provider == null) {
			return;
		}

		try {
			provider.release(server, committed, markerId);
		} catch (RuntimeException | LinkageError failure) {
			failure("release", provider, failure);
			// Provider cleanup is deliberately fail-soft, as in the legacy overload.
		}
	}

	/** Closes provider state for one server in deterministic registration order. */
	public void close(MinecraftServer server) {
		if (server == null) {
			return;
		}

		for (ExternalBlockServerProvider provider : providers()) {
			try {
				provider.close(server);
			} catch (RuntimeException | LinkageError failure) {
				failure("close", provider, failure);
				// Optional provider teardown must not destabilize server shutdown.
			}
		}
	}

	/** Removes all registrations. Intended for optional-integration bootstrap. */
	public synchronized void clear() {
		providers.clear();
	}

	private static String providerScope(@Nullable ExternalBlockServerProvider provider) {
		return provider == null ? "external-provider" : provider.getClass().getName();
	}

	private static void failure(String operation, @Nullable ExternalBlockServerProvider provider, Throwable failure) {
		Diagnostics.server().atNormal().rateLimited(Operation.channel(operation)).report(Level.WARN,
			"external-block/" + operation, "provider-operation-failed", failureSentence(operation),
			() -> "provider=" + providerScope(provider) + "; operation=" + operation, failure);
	}

	private static void nullResult(String operation, @Nullable ExternalBlockServerProvider provider) {
		Diagnostics.server().atNormal().rateLimited(Operation.channel(operation)).report(Level.WARN,
			"external-block/" + operation, "provider-null-result", nullResultSentence(operation),
			() -> "provider=" + providerScope(provider) + "; External block provider returned null", null);
	}

	private static void membershipFailure(ExternalBlockServerProvider provider, BlockPos position, Throwable failure) {
		Diagnostics.server().atNormal().rateLimited(Operation.channel("membership")).report(Level.WARN,
			"external-block/membership", "membership-unavailable",
			"An external block provider failed while checking whether a position belongs to the target, so the membership result remains unknown.",
			() -> "provider=" + providerScope(provider) + "; position=" + position, failure);
	}

	private static String failureSentence(String operation) {
		return switch (operation) {
			case "validate" -> "The external block provider failed while validating the target, so the target was rejected as invalid.";
			case "materialize" -> "The external block provider failed while materializing the target, so the target was rejected as invalid.";
			case "refresh" -> "The external block provider failed while refreshing the marker target, so the target was treated as invalid.";
			case "preview-source-binding" -> "The external block provider failed while binding the preview content source, so the preview content source is unavailable.";
			case "committed-source-binding" -> "The external block provider failed while binding the tracked content source, so the tracked content source is unavailable.";
			case "preview-read-source" -> "The external block provider failed while resolving the preview content source, so the preview content source is unavailable.";
			case "committed-read-source" -> "The external block provider failed while resolving the tracked content source, so the tracked content source is unavailable.";
			case "observe-block" -> "The external block provider failed while observing the committed target, so the observation is temporarily unavailable.";
			case "resolve-name" -> "The external block provider failed while resolving the target name, so the name is unavailable.";
			case "observe-validation-distance" -> "The external block provider failed while recording the validation distance, so validation continued unchanged.";
			case "release" -> "The external block provider failed while releasing a target reference, so cleanup continued without failing the operation.";
			case "close" -> "The external block provider failed while closing its server state, so the remaining providers were still closed.";
			default -> "The external block provider failed during this operation, so PingForIt kept its fail-soft result.";
		};
	}

	private static String nullResultSentence(String operation) {
		return switch (operation) {
			case "validate" -> "The external block provider returned no validation result, so the target was rejected as invalid.";
			case "materialize" -> "The external block provider returned no materialization result, so the target was rejected as invalid.";
			case "refresh" -> "The external block provider returned no refresh result, so the target was treated as invalid.";
			case "observe-block" -> "The external block provider returned no observation, so the observation is temporarily unavailable.";
			case "resolve-name" -> "The external block provider returned no name, so the name is unavailable.";
			case "preview-read-source" -> "The external block provider returned no preview content source, so the preview content source is unavailable.";
			case "committed-read-source" -> "The external block provider returned no tracked content source, so the tracked content source is unavailable.";
			default -> "The external block provider returned no result, so PingForIt kept its fail-soft result.";
		};
	}

	@NotNullByDefault
	private record MembershipFailure(ExternalBlockServerProvider provider, BlockPos position, Throwable failure) {}

	@NotNullByDefault
	private enum Operation {
		VALIDATE("validate"), MATERIALIZE("materialize"), REFRESH("refresh"),
		PREVIEW_BINDING("preview-source-binding"), COMMITTED_BINDING("committed-source-binding"),
		PREVIEW_READ("preview-read-source"), COMMITTED_READ("committed-read-source"),
		OBSERVE("observe-block"), NAME("resolve-name"), DISTANCE("observe-validation-distance"),
		RELEASE("release"), CLOSE("close"), MEMBERSHIP("membership");

		private final String id;
		private final DiagnosticChannel channel;
		Operation(String id) {
			this.id = id;
			channel = DiagnosticChannel.interval("external-block/" + id, Duration.ofSeconds(10));
		}
		static DiagnosticChannel channel(String id) {
			for (Operation operation : values()) if (operation.id.equals(id)) return operation.channel;
			throw new IllegalArgumentException("Unknown external block operation");
		}
	}
}
