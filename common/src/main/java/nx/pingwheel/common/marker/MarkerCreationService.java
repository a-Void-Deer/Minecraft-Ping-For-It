package nx.pingwheel.common.marker;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;

import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.PingType;
import nx.pingwheel.common.domain.PingTypeCatalog;
import nx.pingwheel.common.domain.ResolvedTarget;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.domain.TargetMatchContext;
import nx.pingwheel.common.domain.TargetResolver;
import nx.pingwheel.common.domain.TargetType;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.integration.externalblock.ExternalBlockServerProvider;
import nx.pingwheel.common.integration.externalblock.ExternalBlockServerProviderRegistry;
import nx.pingwheel.common.name.AuthoritativeTargetNameResolver;
import nx.pingwheel.common.name.TargetNameJson;
import nx.pingwheel.common.presentation.PresentationPropertyIntent;
import nx.pingwheel.common.presentation.PresentationPropertySelection;
import nx.pingwheel.common.presentation.PresentationGrant;
import nx.pingwheel.common.presentation.PresentationSection;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Server-side orchestration for marker creation and removal.
 *
 * <p>Creation runs a strictly ordered, authoritative pipeline against the
 * injected {@link ServerMarkerStore}:
 * <ol>
 *   <li><b>Argument check:</b> a null owner/target/ping type id/recipient list
 *       or an invalid lifetime (negative arrival tick, expiry not after
 *       arrival) is rejected as {@link MarkerRejectReason#INVALID_REQUEST}
 *       without touching the validator, resolver, or store.</li>
 *   <li><b>Authoritative validation:</b> the injected
 *       {@link AuthoritativeTargetValidator} re-derives the target against live
 *       world state. A rejection (for example {@code TARGET_GONE} or
 *       {@code OUT_OF_RANGE}) is propagated unchanged. A thrown contract
 *       failure becomes {@code INVALID_REQUEST}.</li>
 *   <li><b>Server re-resolution:</b> the resolver classifies the validator's
 *       <em>normalized</em> target (never the client-supplied one) together
 *       with the validator's match context. A thrown contract failure becomes
 *       {@code INVALID_REQUEST}.</li>
 *   <li><b>Ping type lookup:</b> the requested id must exist in the catalog
 *       and be a member of the resolved target type's ping type set; otherwise
 *       {@code INVALID_PING_TYPE}.</li>
 *   <li><b>Property admission:</b> when observations were supplied, an injected
 *       authority callback checks the final committed target before storage.
 *       Failure leaves the store untouched and releases acquired provider state.</li>
 *   <li><b>Store:</b> the marker is created with the resolved target and target
 *       type, the catalog ping type, the validator's anchor, and the
 *       caller-supplied owner, arrival/expiry ticks, and recipients. A store
 *       contract failure (for example a kind mismatch between the resolved
 *       target type and the target) becomes {@code INVALID_REQUEST}.</li>
 * </ol>
 *
 * <p>An accepted outcome carries the validator's {@code authoritativeName}
 * unchanged: the service never derives, rewrites, or validates the name itself
 * beyond the validator's own guarantees. Rejected outcomes carry no name and
 * are produced without mutating the store. The service never trusts
 * client-supplied target classification, display names, colors, or ownership:
 * the API exposes no target type, name, or color input, and the resolved
 * target type comes exclusively from the server-side resolver.
 *
 * <p>Removal delegates to the store: {@link #removeOwned(UUID, MarkerId)} maps
 * the store's {@code NOT_FOUND}/{@code NOT_OWNER} statuses to
 * {@link MarkerRejectReason} for the runtime adapter, and
 * {@link #expire(long)} passes through the store's batch expiry result.
 *
 * <p>Routine decisions use the injected debug logger. Unexpected contract
 * failures retain bounded exception and target detail in rate-limited WARN
 * reports without changing the pipeline's rejection or rollback behavior.
 */
public final class MarkerCreationService {
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel PROPERTY = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("marker-property-admission", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel GROUPING = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("marker-create-grouping", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel DEDICATED = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("marker-dedicated-admission", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel STORE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("marker-create-store", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel NAME = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("marker-create-name", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel VALIDATE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("marker-create-validate", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel RESOLVE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("marker-create-resolve", java.time.Duration.ofSeconds(10));
	@FunctionalInterface
	public interface PropertyAdmission {
		AdmissionResult admit(Target committedTarget, String targetTypeId, UUID owner,
			List<UUID> recipients, List<PresentationPropertyIntent> intents);
	}
	@FunctionalInterface
	public interface ContentAuthorization {
		PingAuthorization freeze(Target committedTarget, String targetTypeId, UUID owner,
			@Unmodifiable List<UUID> audience);
	}
	@FunctionalInterface
	public interface DedicatedAdmission {
		AdmissionResult admit(Target committedTarget, TargetKey targetKey, String targetTypeId, UUID owner,
			@Unmodifiable List<UUID> recipients);

		/**
		 * Final authorization hook of a dedicated create. It runs after the
		 * creation authorization is frozen and before the atomic store commit,
		 * so a prepared resource/registration can consume the exact grant that
		 * will be stored. A rejection releases the candidate.
		 */
		default @Nullable MarkerRejectReason finishAuthorization(PingAuthorization authorization) {
			return null;
		}
	}

	public record AdmissionResult(@Nullable MarkerRejectReason rejection, @Unmodifiable List<PresentationPropertySelection> selections,
		@Unmodifiable Map<String, PresentationSection> sourceSeeds) {
		public AdmissionResult {
			selections = List.copyOf(selections);
			sourceSeeds = Map.copyOf(sourceSeeds);
			if (rejection != null && (!selections.isEmpty() || !sourceSeeds.isEmpty()))
				throw new IllegalArgumentException("rejected admission cannot contain accepted state");
		}
		public static AdmissionResult accepted(List<PresentationPropertySelection> selections,
			Map<String, PresentationSection> sourceSeeds) {
			return new AdmissionResult(null, selections, sourceSeeds);
		}
		public static AdmissionResult rejected(MarkerRejectReason reason) {
			return new AdmissionResult(Objects.requireNonNull(reason), List.of(), Map.of());
		}
	}

	private final ServerMarkerStore store;
	private final TargetResolver resolver;
	private final PingTypeCatalog catalog;
	private final AuthoritativeTargetValidator validator;
	private final MarkerCreationLogger logger;
	private final ExternalBlockServerProviderRegistry externalProviders;
	private final @Nullable AuthoritativeTargetNameResolver nameResolver;
	private final TargetGroupingResolver groupingResolver;
	private final ContentAuthorization contentAuthorization;

	public MarkerCreationService(
		ServerMarkerStore store,
		TargetResolver resolver,
		PingTypeCatalog catalog,
		AuthoritativeTargetValidator validator
	) {
		this(
			store,
			resolver,
			catalog,
			validator,
			MarkerCreationLogger.noop(),
			new ExternalBlockServerProviderRegistry(),
			null);
	}

	public MarkerCreationService(
		ServerMarkerStore store,
		TargetResolver resolver,
		PingTypeCatalog catalog,
		AuthoritativeTargetValidator validator,
		MarkerCreationLogger logger
	) {
		this(
			store,
			resolver,
			catalog,
			validator,
			logger,
			new ExternalBlockServerProviderRegistry(),
			null);
	}

	public MarkerCreationService(
		ServerMarkerStore store,
		TargetResolver resolver,
		PingTypeCatalog catalog,
		AuthoritativeTargetValidator validator,
		MarkerCreationLogger logger,
		ExternalBlockServerProviderRegistry externalProviders,
		@Nullable AuthoritativeTargetNameResolver nameResolver
	) {
		this(store, resolver, catalog, validator, logger, externalProviders, nameResolver, TargetGroupingResolver.exact());
	}

	public MarkerCreationService(ServerMarkerStore store, TargetResolver resolver, PingTypeCatalog catalog,
		AuthoritativeTargetValidator validator, MarkerCreationLogger logger,
		ExternalBlockServerProviderRegistry externalProviders, @Nullable AuthoritativeTargetNameResolver nameResolver,
		TargetGroupingResolver groupingResolver) {
		this(store, resolver, catalog, validator, logger, externalProviders, nameResolver, groupingResolver,
			(target, targetTypeId, owner, audience) -> PingAuthorization.denied(audience));
	}

	/**
	 * Production construction supplies the presentation freeze callback. A
	 * fixture may explicitly keep the deny-all default constructor; there is no
	 * allow-all or dynamic fallback.
	 */
	public MarkerCreationService(ServerMarkerStore store, TargetResolver resolver, PingTypeCatalog catalog,
		AuthoritativeTargetValidator validator, MarkerCreationLogger logger,
		ExternalBlockServerProviderRegistry externalProviders, @Nullable AuthoritativeTargetNameResolver nameResolver,
		TargetGroupingResolver groupingResolver, ContentAuthorization contentAuthorization) {
		this.store = Objects.requireNonNull(store, "store");
		this.resolver = Objects.requireNonNull(resolver, "resolver");
		this.catalog = Objects.requireNonNull(catalog, "catalog");
		this.validator = Objects.requireNonNull(validator, "validator");
		this.logger = Objects.requireNonNull(logger, "logger");
		this.externalProviders = Objects.requireNonNull(externalProviders, "externalProviders");
		this.nameResolver = nameResolver;
		this.groupingResolver = Objects.requireNonNull(groupingResolver, "groupingResolver");
		this.contentAuthorization = Objects.requireNonNull(contentAuthorization, "contentAuthorization");
	}

	/**
	 * Runs the authoritative creation pipeline for one requested marker.
	 *
	 * @return an accepted outcome carrying the stored marker, or a rejected
	 *         outcome whose reason explains the failure; a rejected outcome
	 *         guarantees the store was not modified.
	 */
	public MarkerCreateOutcome create(
		UUID owner,
		Target requestedTarget,
		String pingTypeId,
		long arrivalTick,
		long expiresAtTick,
		List<UUID> recipients
	) {
		return create(null, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick, recipients,
			List.of(), null, null);
	}

	/**
	 * Minecraft-bound creation entry point.  The level is needed only for the
	 * final external-block materialization transaction; ordinary targets follow
	 * exactly the same pipeline as the compatibility overload above.
	 */
	public MarkerCreateOutcome create(
		@Nullable ServerLevel level,
		UUID owner,
		Target requestedTarget,
		String pingTypeId,
		long arrivalTick,
		long expiresAtTick,
		List<UUID> recipients
	) {
		return create(level, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick, recipients,
			List.of(), null, null);
	}

	public MarkerCreateOutcome create(@Nullable ServerLevel level, UUID owner, Target requestedTarget,
		String pingTypeId, long arrivalTick, long expiresAtTick, List<UUID> recipients,
		List<PresentationPropertyIntent> intents, @Nullable PropertyAdmission admission) {
		return create(level, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick,
			recipients, intents, admission, null);
	}

	/** Dedicated admission executes even when no SECTION property observation was supplied. */
	public MarkerCreateOutcome createDedicated(@Nullable ServerLevel level, UUID owner, Target requestedTarget,
		String pingTypeId, long arrivalTick, long expiresAtTick, List<UUID> recipients, DedicatedAdmission dedicated) {
		return create(level, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick,
			recipients, List.of(), null, null, Objects.requireNonNull(dedicated));
	}

	/**
	 * Test seam for the external materialization transaction. It keeps the
	 * creation pipeline independent of a live Minecraft server while preserving
	 * the production ordering and release rules.
	 */
	MarkerCreateOutcome createWithExternalTransaction(
		ExternalBlockTransaction transaction,
		UUID owner,
		Target requestedTarget,
		String pingTypeId,
		long arrivalTick,
		long expiresAtTick,
		List<UUID> recipients
	) {
		return create(null, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick, recipients,
			List.of(), null, transaction);
	}

	MarkerCreateOutcome createWithExternalTransaction(ExternalBlockTransaction transaction,
		UUID owner, Target requestedTarget, String pingTypeId, long arrivalTick, long expiresAtTick,
		List<UUID> recipients, List<PresentationPropertyIntent> intents, PropertyAdmission admission) {
		return create(null, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick,
			recipients, intents, admission, transaction);
	}

	/**
	 * Dedicated-admission variant of the external transaction seam: it keeps the
	 * production materialize/admission/store ordering and the single release on
	 * any post-materialization failure, without requiring a live server level.
	 */
	MarkerCreateOutcome createDedicatedWithExternalTransaction(ExternalBlockTransaction transaction,
		UUID owner, Target requestedTarget, String pingTypeId, long arrivalTick, long expiresAtTick,
		List<UUID> recipients, DedicatedAdmission dedicated) {
		return create(null, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick,
			recipients, List.of(), null, transaction, Objects.requireNonNull(dedicated));
	}

	private MarkerCreateOutcome create(
		@Nullable ServerLevel level,
		UUID owner,
		Target requestedTarget,
		String pingTypeId,
		long arrivalTick,
		long expiresAtTick,
		List<UUID> recipients,
		List<PresentationPropertyIntent> intents,
		@Nullable PropertyAdmission admission,
		@Nullable ExternalBlockTransaction transaction
	) {
		return create(level, owner, requestedTarget, pingTypeId, arrivalTick, expiresAtTick, recipients,
			intents, admission, transaction, null);
	}

	private MarkerCreateOutcome create(@Nullable ServerLevel level, @Nullable UUID owner, @Nullable Target requestedTarget, @Nullable String pingTypeId,
		long arrivalTick, long expiresAtTick, @Nullable List<UUID> recipients, @Nullable List<PresentationPropertyIntent> intents,
		@Nullable PropertyAdmission admission, @Nullable ExternalBlockTransaction transaction, @Nullable DedicatedAdmission dedicated) {
		if (owner == null || requestedTarget == null || pingTypeId == null || recipients == null || intents == null) {
			logger.debug("Marker creation was rejected because one of owner, target, ping type id, recipients, or property intents was null.");
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
		}

		// A malformed audience is an invalid request before any validation,
		// materialization, admission or freeze work. The freeze map requires
		// exactly one non-null key per audience member and must never throw here.
		if (recipients.isEmpty() || recipients.stream().anyMatch(java.util.Objects::isNull)) {
			logger.debug("Marker creation was rejected because the recipient audience was empty or contained a null entry.");
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
		}

		if (arrivalTick < 0L || expiresAtTick <= arrivalTick) {
			logger.debug(
				"Marker creation was rejected because the lifetime was invalid: arrival must not be negative and expiry must be after arrival. arrivalTick={} expiresAtTick={}",
				arrivalTick, expiresAtTick);
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
		}

		logger.debug("Marker creation started. kind={} dimension={} pingTypeId={}",
			requestedTarget.kind(), requestedTarget.dimensionId(), pingTypeId);

		AuthoritativeTargetValidation validation = validate(owner, requestedTarget);

		if (!validation.isAccepted()) {
			MarkerRejectReason reason = validation.rejectReason().orElseThrow();

			logger.debug("Marker creation was rejected by authoritative validation. reason={}", reason);
			return MarkerCreateOutcome.rejected(reason);
		}

		ValidatedMarkerTarget validated = validation.validatedTarget().orElseThrow();

		Optional<ResolvedTarget> resolved = resolve(validated);

		if (resolved.isEmpty()) {
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
		}

		ResolvedTarget resolvedTarget = resolved.get();

		Optional<PingType> found = catalog.findById(pingTypeId);

		if (found.isEmpty()) {
			logger.debug("Marker creation was rejected because the ping type is not in the catalog. pingTypeId={}", pingTypeId);
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_PING_TYPE);
		}

		PingType pingType = found.get();

		if (!resolvedTarget.targetType().pingTypes().contains(pingType)) {
			logger.debug("Marker creation was rejected because the resolved target type does not allow the ping type. pingType={} targetType={}",
				pingType.id(), resolvedTarget.targetType().id());
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_PING_TYPE);
		}

		Target markerTarget = resolvedTarget.target();
		TargetType markerTargetType = resolvedTarget.targetType();
		MarkerAnchor markerAnchor = validated.anchor();
		TargetNameJson markerName = validated.authoritativeName();
		Target.@Nullable ExternalBlockTarget materializedTarget = null;

		if (requestedTarget instanceof Target.ExternalBlockTarget
			|| resolvedTarget.target() instanceof Target.ExternalBlockTarget) {
			if (!(resolvedTarget.target() instanceof Target.ExternalBlockTarget external)
				|| (level == null && transaction == null)) {
				return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
			}

			ExternalBlockServerProvider.MaterializationResult materialization =
				transaction == null
					? externalProviders.materialize(level, external)
					: transaction.materialize(external);

			if (materialization instanceof ExternalBlockServerProvider.MaterializationResult.TemporarilyUnavailable) {
				return MarkerCreateOutcome.rejected(MarkerRejectReason.TARGET_GONE);
			}

			if (!(materialization instanceof ExternalBlockServerProvider.MaterializationResult.Materialized committed)) {
				return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
			}

			ExternalBlockServerProvider.MaterializedTarget materialized = committed.target();
			materializedTarget = materialized.target();
			markerTarget = materialized.target();
			markerAnchor = materialized.anchor();

			Optional<ResolvedTarget> reclassified = resolve(
				materialized.target(), materialized.matchContext());

			if (reclassified.isEmpty()) {
				releaseMaterialized(level, materializedTarget, transaction);
				return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
			}

			markerTargetType = reclassified.get().targetType();

			if (!markerTargetType.pingTypes().contains(pingType)) {
				releaseMaterialized(level, materializedTarget, transaction);
				return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_PING_TYPE);
			}

			markerName = resolveName(owner, markerTarget, markerName);
		}

		AdmissionResult admitted;
		try {
			admitted = intents.isEmpty() ? AdmissionResult.accepted(List.of(), Map.of())
				: admission == null ? AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST)
				: admission.admit(markerTarget, markerTargetType.id(), owner, List.copyOf(recipients), List.copyOf(intents));
			if (admitted == null) throw new IllegalArgumentException("property admission returned null");
		} catch (RuntimeException | LinkageError failure) {
			if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
			Target failedTarget = markerTarget;
			String failedType = markerTargetType.id();
			Diagnostics.server().atNormal().rateLimited(PROPERTY).report(Level.WARN, "marker-property-admission", "reject-create",
				"Marker creation was rejected because property admission failed; cleanup was requested for any materialized external target.",
				() -> "owner=" + owner + " target=" + failedTarget
					+ " targetType=" + failedType + " pingType=" + pingTypeId + " recipients=" + recipients
					+ " intents=" + intents, failure);
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
		}
		if (admitted.rejection() != null) {
			if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
			return MarkerCreateOutcome.rejected(admitted.rejection());
		}

		// Resolve once, after final classification/Ping Type and property acceptance.
		// Preview validation never groups, and admission/storage share this exact frozen value.
		TargetKey targetKey;
		try {
			targetKey = TargetKey.requireCompatible(markerTarget, groupingResolver.resolve(owner, markerTarget));
		} catch (RuntimeException | LinkageError failure) {
			if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
			Target failedTarget = markerTarget;
			Diagnostics.server().atNormal().rateLimited(GROUPING).report(Level.WARN, "marker-create-grouping", "reject-create",
				"Marker creation was rejected because target grouping failed; cleanup was requested for any materialized external target.",
				() -> "owner=" + owner + " target=" + failedTarget, failure);
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
		}
		if (dedicated != null) {
			try {
				@Nullable AdmissionResult result = dedicated.admit(markerTarget, targetKey, markerTargetType.id(), owner, List.copyOf(recipients));
				if (result == null || result.rejection() != null || !result.selections().isEmpty() || !result.sourceSeeds().isEmpty()) {
					if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
					return MarkerCreateOutcome.rejected(result == null || result.rejection() == null ? MarkerRejectReason.INVALID_REQUEST : result.rejection());
				}
			} catch (RuntimeException | LinkageError failure) {
				if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
				Target failedTarget = markerTarget;
				Diagnostics.server().atNormal().rateLimited(DEDICATED).report(Level.WARN, "marker-dedicated-admission", "reject-create",
					"Marker creation was rejected because dedicated admission threw an error; cleanup was requested for any materialized external target.",
					() -> "owner=" + owner + " target=" + failedTarget, failure);
				return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
			}
		}

		// The final creation cross-section freezes exactly once, after every
		// classification, property capture and dedicated prepare, and before the
		// atomic store commit.
		@Nullable PingAuthorization frozenAuthorization = freezeAuthorization(
			markerTarget, markerTargetType.id(), owner, recipients);
		PingAuthorization authorization = frozenAuthorization == null
			? PingAuthorization.denied(recipients) : frozenAuthorization;
		PresentationGrant ownerGrant = authorization.forRecipient(owner);
		for (PresentationPropertySelection selection : admitted.selections()) {
			if (!ownerGrant.allowsRef(selection.ref())) {
				if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
				return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
			}
		}
		if (dedicated != null) {
			try {
				@Nullable MarkerRejectReason rejection = dedicated.finishAuthorization(authorization);
				if (rejection != null) {
					if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
					return MarkerCreateOutcome.rejected(rejection);
				}
			} catch (RuntimeException | LinkageError failure) {
				if (materializedTarget != null) releaseMaterialized(level, materializedTarget, transaction);
				Target failedTarget = markerTarget;
				Diagnostics.server().atNormal().rateLimited(DEDICATED).report(Level.WARN,
					"marker-dedicated-finalize", "reject-create",
					"Marker creation was rejected because dedicated authorization finalization threw an error; cleanup was requested for any materialized external target.",
					() -> "owner=" + owner + " target=" + failedTarget, failure);
				return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
			}
		}

		MarkerCreation creation;
		try {
			creation = store.create(
				owner,
				markerTarget,
				targetKey,
				markerTargetType,
				pingType,
				markerAnchor,
				arrivalTick,
				expiresAtTick,
				recipients, admitted.selections(), authorization);
		} catch (RuntimeException | LinkageError e) {
			if (materializedTarget != null) {
				releaseMaterialized(level, materializedTarget, transaction);
			}

			Target failedTarget = markerTarget;
			String failedType = markerTargetType.id();
			Diagnostics.server().atNormal().rateLimited(STORE).report(Level.WARN, "marker-create-store", "reject-create",
				"Marker creation was rejected because the marker store threw an error; cleanup was requested for any materialized external target.",
				() -> "owner=" + owner + " target=" + failedTarget
					+ " targetType=" + failedType + " pingType=" + pingTypeId + " recipients=" + recipients
					+ " arrivalTick=" + arrivalTick + " expiresAtTick=" + expiresAtTick, e);
			return MarkerCreateOutcome.rejected(MarkerRejectReason.INVALID_REQUEST);
		}
		logger.debug("Marker creation succeeded. id={} targetType={} pingType={}",
			creation.marker().id(), markerTargetType.id(), pingType.id());
		return MarkerCreateOutcome.accepted(creation, markerName, admitted.sourceSeeds());
	}

	/**
	 * Freezes the complete creation authorization once. A provider failure,
	 * null result or malformed audience key set resolves to explicit per-recipient
	 * denial; it never widens access and never rejects the marker identity.
	 */
	private @Nullable PingAuthorization freezeAuthorization(Target target, String targetTypeId, UUID owner,
		List<UUID> audience) {
		try {
			PingAuthorization frozen = contentAuthorization.freeze(target, targetTypeId, owner, List.copyOf(audience));
			if (frozen == null || !frozen.recipients().keySet().equals(java.util.Set.copyOf(audience))) {
				Diagnostics.server().atNormal().rateLimited(DEDICATED).report(Level.WARN,
					"marker-content-authorization", "deny-all",
					"Marker content was denied to every recipient because the authorization provider returned a null or malformed grant set.",
					() -> "owner=" + owner + " targetType=" + targetTypeId, null);
				return PingAuthorization.denied(audience);
			}
			return frozen;
		} catch (RuntimeException | LinkageError failure) {
			Diagnostics.server().atNormal().rateLimited(DEDICATED).report(Level.WARN,
				"marker-content-authorization", "deny-all",
				"Marker content was denied to every recipient because the authorization provider threw an error.",
				() -> "owner=" + owner + " targetType=" + targetTypeId, failure);
			return PingAuthorization.denied(audience);
		}
	}

	private TargetNameJson resolveName(UUID owner, Target target, TargetNameJson fallback) {
		if (nameResolver == null) {
			return fallback;
		}

		try {
			@Nullable TargetNameJson resolved = nameResolver.resolveName(owner, target);
			return resolved == null ? fallback : resolved;
		} catch (RuntimeException | LinkageError failure) {
			Diagnostics.server().atDetailed().rateLimited(NAME).report(Level.WARN, "marker-create-name-resolve", "unknown-name",
				"The external target display name could not be resolved; the validated fallback name was kept.",
				() -> "targetKind=" + target.kind() + " target=" + target, failure);
			return fallback;
		}
	}

	private void releaseMaterialized(
		@Nullable ServerLevel level, Target.ExternalBlockTarget target, @Nullable ExternalBlockTransaction transaction
	) {
		if (transaction != null) {
			transaction.release(target);
		} else if (level != null) {
			externalProviders.release(level.getServer(), target);
		}
	}

	/**
	 * Removes the marker with {@code id} if {@code requester} owns it, delegating
	 * the ownership check and winner recomputation to the store.
	 *
	 * @return empty when the marker was removed (no rejection); otherwise the
	 *         mapped {@link MarkerRejectReason}: {@code NOT_FOUND} when no such
	 *         marker exists and {@code NOT_OWNER} when another player owns it.
	 *         Either rejection leaves the store unmodified.
	 */
	public Optional<MarkerRejectReason> removeOwned(UUID requester, MarkerId id) {
		Objects.requireNonNull(requester, "requester");
		Objects.requireNonNull(id, "id");

		MarkerRemovalResult result = store.removeOwned(requester, id);

		return switch (result.status()) {
			case REMOVED -> Optional.empty();
			case NOT_FOUND -> Optional.of(MarkerRejectReason.NOT_FOUND);
			case NOT_OWNER -> Optional.of(MarkerRejectReason.NOT_OWNER);
		};
	}

	/**
	 * Expires every marker whose lifetime has elapsed at {@code currentTick},
	 * delegating the removal and winner recomputation to the store.
	 */
	public MarkerBatchRemoval expire(long currentTick) {
		return store.expire(currentTick);
	}

	/**
	 * Runs the authoritative validator, converting a thrown contract failure
	 * into a rejected verdict so the pipeline keeps its single error path.
	 */
	private AuthoritativeTargetValidation validate(UUID owner, Target requestedTarget) {
		try {
			AuthoritativeTargetValidation result = validator.validate(owner, requestedTarget);

			if (result == null) {
				logger.debug("Marker creation was rejected because the authoritative validator returned no verdict.");
				return AuthoritativeTargetValidation.rejected(MarkerRejectReason.INVALID_REQUEST);
			}

			return result;
		} catch (RuntimeException | LinkageError e) {
			Diagnostics.server().atNormal().rateLimited(VALIDATE).report(Level.WARN, "marker-create-validate", "reject-create",
				"Marker creation was rejected because the authoritative validator threw an error.",
				() -> "owner=" + owner + " target=" + requestedTarget, e);
			return AuthoritativeTargetValidation.rejected(MarkerRejectReason.INVALID_REQUEST);
		}
	}

	/**
	 * Re-resolves the validator's normalized target, converting a thrown
	 * contract failure (or a null result) into an empty optional so the
	 * pipeline keeps its single error path.
	 */
	private Optional<ResolvedTarget> resolve(ValidatedMarkerTarget validated) {
		return resolve(validated.normalizedTarget(), validated.matchContext());
	}

	private Optional<ResolvedTarget> resolve(Target target, TargetMatchContext context) {
		try {
			ResolvedTarget resolved = resolver.resolve(target, context);

			if (resolved == null) {
				logger.debug("Marker creation was rejected because the target resolver returned no resolved target.");
				return Optional.empty();
			}

			logger.debug("Marker creation resolved the target. targetType={} priority={}",
				resolved.targetType().id(), resolved.targetType().priority());

			return Optional.of(resolved);
		} catch (RuntimeException e) {
			Diagnostics.server().atNormal().rateLimited(RESOLVE).report(Level.WARN, "marker-create-resolve", "reject-create",
				"Marker creation was rejected because the target resolver threw an error.",
				() -> "target=" + target + " matchContext=" + context, e);
			return Optional.empty();
		}
	}
}

/** Package-private transaction seam used by the external-provider tests. */
interface ExternalBlockTransaction {

	ExternalBlockServerProvider.MaterializationResult materialize(Target.ExternalBlockTarget candidate);

	void release(Target.ExternalBlockTarget committed);
}
