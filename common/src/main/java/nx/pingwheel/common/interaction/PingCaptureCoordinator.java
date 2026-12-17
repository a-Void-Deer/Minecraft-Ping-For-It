package nx.pingwheel.common.interaction;

import java.util.Objects;
import java.util.Optional;

import nx.pingwheel.common.domain.ResolvedTarget;
import nx.pingwheel.common.domain.TargetResolver;

/**
 * Orchestrates key-down capture into a frozen {@link CapturedPingContext}.
 *
 * <p>{@link #begin()} mints a fresh token (superseding any prior interaction).
 * {@link #complete(InteractionToken, TargetSnapshot)} is the single entry point
 * used both synchronously at key-down and as the asynchronous callback guard:
 * it checks staleness <em>before</em> resolution, resolves exactly once,
 * atomically completes only if the token is still current, and checks again via
 * {@link ActiveInteraction} so a race or a newer press is rejected. A stale
 * asynchronous result A can therefore never overwrite a newer press B, and the
 * first accepted result for a token stays frozen.
 *
 * <p>This class never cancels futures and never touches client state; timing,
 * wheel, and cancellation behavior are reserved for the phase-5 state machine.
 */
public final class PingCaptureCoordinator {

	private final TargetResolver targetResolver;
	private final ActiveInteraction activeInteraction;
	private final PingCaptureLogger logger;

	public PingCaptureCoordinator(
		TargetResolver targetResolver,
		ActiveInteraction activeInteraction,
		PingCaptureLogger logger
	) {
		this.targetResolver = Objects.requireNonNull(targetResolver, "targetResolver");
		this.activeInteraction = Objects.requireNonNull(activeInteraction, "activeInteraction");
		this.logger = Objects.requireNonNull(logger, "logger");
	}

	/**
	 * Starts a new interaction, superseding any prior token, and returns the
	 * fresh token.
	 */
	public InteractionToken begin() {
		InteractionToken token = activeInteraction.begin();
		logger.debug("Target capture started for a new interaction. token={}",
			token.sequence());
		return token;
	}

	/**
	 * Resolves {@code snapshot} and completes {@code token}, if it is still the
	 * current interaction.
	 *
	 * <p>Returns the frozen capture when the token is current and has not
	 * already completed; returns {@link Optional#empty()} when the token is
	 * stale (superseded by a newer press) or already completed, leaving the
	 * frozen capture (if any) untouched.
	 *
	 * <p>A {@link RuntimeException} thrown by the resolver is contained here:
	 * a profile-controlled warning retains the original cause and restricted
	 * capture context, and {@link Optional#empty()} is
	 * returned, leaving the token current and uncompleted so a caller may retry.
	 */
	public Optional<CapturedPingContext> complete(InteractionToken token, TargetSnapshot snapshot) {
		return complete(token, snapshot, CapturedRay.defaultRay());
	}

	/**
	 * Resolves {@code snapshot} and completes {@code token}, preserving the ray
	 * captured at the press edge in the resulting context.
	 */
	public Optional<CapturedPingContext> complete(
		InteractionToken token,
		TargetSnapshot snapshot,
		CapturedRay ray
	) {
		return complete(token, snapshot, ray, Optional.empty());
	}

	/**
	 * Completes ordinary capture with evidence collected at the same capture start.
	 * Supplemental failure can disable the selector attachment, never ordinary readiness.
	 * The DH callback may call this overload with its final ordinary snapshot; no scan occurs here.
	 */
	public Optional<CapturedPingContext> complete(
		InteractionToken token,
		TargetSnapshot snapshot,
		CapturedRay ray,
		Optional<nx.pingwheel.common.interaction.candidate.FrozenCandidateAcquisition> candidates
	) {
		Objects.requireNonNull(token, "token");
		Objects.requireNonNull(snapshot, "snapshot");
		Objects.requireNonNull(ray, "ray");
		Objects.requireNonNull(candidates, "candidates");
		if (candidates.isPresent() && !candidates.orElseThrow().belongsTo(token, ray)) {
			throw new IllegalArgumentException("candidate evidence belongs to a different press");
		}

		if (!activeInteraction.isCurrent(token)) {
			logger.debug("The client ignored a stale capture result because its token was no longer current. token={} kind={} dimension={}",
				token.sequence(), snapshot.target().kind(), snapshot.target().dimensionId());
			return Optional.empty();
		}

		logger.debug("The client started resolving the captured target. token={} kind={} dimension={}",
			token.sequence(), snapshot.target().kind(), snapshot.target().dimensionId());

		ResolvedTarget resolved;

		try {
			resolved = targetResolver.resolve(snapshot.target(), snapshot.matchContext());
		} catch (RuntimeException failure) {
			// Keep the token retryable. The logger owns profile-based disclosure of
			// the original cause; the supplied context excludes raw target identity.
			logger.reportFailure("capture/resolve", "resolver-failure", failure,
				"Target resolution failed. Capture can be retried while the token is current.",
				"token={} kind={} dimension={}",
				token.sequence(), snapshot.target().kind(), snapshot.target().dimensionId());
			return Optional.empty();
		}

		java.util.Optional<nx.pingwheel.common.domain.EntityLocalGeometryMetadata> localGeometryMetadata =
			snapshot.entityLocalGeometryMetadata().filter(ignored -> isSameEntityTargetIdentity(
				snapshot.target(), resolved.target()));
		java.util.Optional<nx.pingwheel.common.domain.BlockFace> blockHitFace = snapshot.blockHitFace()
			.filter(ignored -> isSameBlockReadBinding(snapshot.target(), resolved.target()));
		Optional<nx.pingwheel.common.interaction.candidate.FrozenCandidateSet> selectorCandidates = Optional.empty();
		if (candidates.isPresent()) {
			try {
				selectorCandidates = Optional.of(candidates.orElseThrow().finish(snapshot, resolved, targetResolver));
			} catch (RuntimeException failure) {
				logger.reportFailure("capture/finalize-candidates", "finalization-failure", failure,
					"The client could not finalize selector candidates. Ordinary capture will continue without them.",
					"token={}", token.sequence());
			}
		}
		CapturedPingContext context =
			new CapturedPingContext(token, resolved, ray, localGeometryMetadata, blockHitFace, selectorCandidates);

		if (!activeInteraction.tryComplete(token, context)) {
			logger.debug("The client ignored a late or duplicate capture result. token={} kind={} dimension={}",
				token.sequence(), snapshot.target().kind(), snapshot.target().dimensionId());
			return Optional.empty();
		}

		snapshot.entityCaptureMetadata()
			.filter(metadata -> metadata.isSpecialIdentity())
			.ifPresent(metadata -> logger.debug(
				"Special entity identity recorded for the accepted capture. locatorStrategy={} canonicalizedMultipart={}",
				metadata.locatorStrategy(), metadata.canonicalizedMultipart()));

		logger.debug("The client accepted the capture and locked the resolved target. token={} kind={} dimension={} targetType={}",
			token.sequence(), resolved.target().kind(), resolved.target().dimensionId(),
			resolved.targetType().id());

		return Optional.of(context);
	}

	private static boolean isSameEntityTargetIdentity(
		nx.pingwheel.common.domain.Target captured,
		nx.pingwheel.common.domain.Target resolved
	) {
		return captured instanceof nx.pingwheel.common.domain.Target.EntityTarget capturedEntity
			&& resolved instanceof nx.pingwheel.common.domain.Target.EntityTarget resolvedEntity
			&& capturedEntity.equals(resolvedEntity);
	}

	private static boolean isSameBlockReadBinding(
		nx.pingwheel.common.domain.Target captured,
		nx.pingwheel.common.domain.Target resolved
	) {
		return (captured instanceof nx.pingwheel.common.domain.Target.BlockTarget
			|| captured instanceof nx.pingwheel.common.domain.Target.ExternalBlockTarget)
			&& nx.pingwheel.common.integration.externalblock.BlockReadSource.sameTargetBinding(captured, resolved);
	}
}
