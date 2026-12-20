package nx.pingwheel.common.presentation;

import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Replaceable recipient permission check, independent of field policy and subscription. */
@FunctionalInterface
public interface PresentationAuthorization {
	boolean allows(UUID recipient, PresentationField field, int actualLevel, int requiredLevel);

	final class Holder {
		private static final nx.pingwheel.common.diagnostics.DiagnosticChannel PERMISSION = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-permission", java.time.Duration.ofSeconds(10));
		private static final nx.pingwheel.common.diagnostics.DiagnosticChannel POLICY = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-authorization-policy", java.time.Duration.ofSeconds(10));
		private static final PresentationAuthorization VANILLA =
			(recipient, field, actualLevel, requiredLevel) -> actualLevel >= requiredLevel;
		private static volatile PresentationAuthorization provider = VANILLA;
		private static volatile long providerRevision;
		private Holder() {}
	}

	static boolean canSee(@Nullable UUID recipient, @Nullable PresentationField field, int actualLevel, int requiredLevel) {
		if (recipient == null || field == null || actualLevel < 0 || actualLevel > 4
			|| requiredLevel < 0 || requiredLevel > 4) return false;
		try {
			return Holder.provider.allows(recipient, field, actualLevel, requiredLevel);
		} catch (RuntimeException | LinkageError ex) {
			Diagnostics.server().atNormal().rateLimited(Holder.PERMISSION).report(Level.WARN,
				"presentation/permission", "deny-field",
				"The recipient permission provider failed while checking a presentation field, so the field was denied.",
				() -> "recipient=" + recipient + " field=" + field.id() + " actual=" + actualLevel + " required=" + requiredLevel,
				ex);
			return false;
		}
	}

	/**
	 * The shared per-field authorization rule of every delivery path, SECTION and
	 * dedicated alike: the target type's selector policy decides the manifest
	 * default, then the recipient permission callback decides the effective
	 * required level. A missing setting, field or target type denies.
	 */
	static boolean fieldAllowed(@Nullable PresentationSettings settings, @Nullable UUID recipient, int actualLevel,
		@Nullable PresentationField field, @Nullable String targetTypeId) {
		if (settings == null || field == null || targetTypeId == null) return false;
		try {
			return settings.policyFor(targetTypeId).allows(field.id(), field.enabledByDefault())
				&& canSee(recipient, field, actualLevel,
					settings.permission(field.id(), field.permissionLevel()));
		} catch (RuntimeException | LinkageError ex) {
			Diagnostics.server().atDetailed().rateLimited(Holder.POLICY).warn("presentation/policy", "deny-field", ex,
				() -> "The presentation policy check failed while authorizing a field, so the field was denied; targetType=" + targetTypeId + " field=" + field.id());
			return false;
		}
	}

	/**
	 * Monotonic explicit replacement event. A provider object changing its own
	 * internal state without another replacement is deliberately invisible here.
	 */
	public static long providerRevision() {
		return Holder.providerRevision;
	}

	/** Replace the permission provider; null restores vanilla permission-level comparison. */
	static void setProvider(@Nullable PresentationAuthorization provider) {
		Holder.provider = provider == null ? Holder.VANILLA : provider;
		Holder.providerRevision++;
	}
}
