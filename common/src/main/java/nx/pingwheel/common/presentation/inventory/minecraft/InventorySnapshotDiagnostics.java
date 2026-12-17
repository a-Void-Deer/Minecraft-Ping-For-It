package nx.pingwheel.common.presentation.inventory.minecraft;

import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.Supplier;

import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.presentation.inventory.InventorySourceInput;
import nx.pingwheel.common.diagnostics.DiagnosticLogger;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.presentation.inventory.InventoryDiagnosticDetail;
import nx.pingwheel.common.presentation.inventory.InventoryDiagnosticSite;
import nx.pingwheel.common.presentation.inventory.InventoryDiagnostics;
import nx.pingwheel.common.presentation.inventory.InventoryFailureReason;
import nx.pingwheel.common.presentation.inventory.InventoryImpact;
import nx.pingwheel.common.presentation.inventory.InventoryOperation;
import nx.pingwheel.common.presentation.inventory.InventoryOutcome;

/** Low-frequency snapshot discovery/failure diagnostics; never captures or serializes snapshot data for logging. */
@NotNullByDefault
final class InventorySnapshotDiagnostics {
	@NotNullByDefault
	private enum FailureSite {
		SOURCE_RESOLVE, EXTERNAL_RESOLVE, RESIDENT_VALID, PROVIDER_LAYOUT, SOURCE_VALID, AUTHORITY, EXTERNAL_VALID, CERTIFIED_CREATE;
		final nx.pingwheel.common.diagnostics.DiagnosticChannel channel = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("inventory-snapshot-" + name(), java.time.Duration.ofSeconds(10));

		private static @Nullable FailureSite forOperation(String operation) {
			return switch (operation) {
				case "inventory-source-resolve" -> SOURCE_RESOLVE;
				case "inventory-external-resolve" -> EXTERNAL_RESOLVE;
				case "inventory-resident-scope-valid" -> RESIDENT_VALID;
				case "inventory-provider-snapshot-layout" -> PROVIDER_LAYOUT;
				case "inventory-source-valid" -> SOURCE_VALID;
				case "inventory-snapshot-authority" -> AUTHORITY;
				case "inventory-external-valid" -> EXTERNAL_VALID;
				case "inventory-certified-create" -> CERTIFIED_CREATE;
				default -> null;
			};
		}

		private String sentence() {
			return switch (this) {
				case SOURCE_RESOLVE -> "Resolving the inventory source failed unexpectedly; the source cannot be used.";
				case EXTERNAL_RESOLVE -> "Resolving the external inventory source failed unexpectedly; the source cannot be used.";
				case RESIDENT_VALID -> "Validating the resident inventory scope failed unexpectedly; the snapshot read is denied.";
				case PROVIDER_LAYOUT -> "Reading the provider snapshot layout failed unexpectedly; the source keeps its live read path.";
				case SOURCE_VALID -> "Revalidating the inventory source failed unexpectedly; the current read is invalidated.";
				case AUTHORITY -> "Rechecking the snapshot read authority failed unexpectedly; the snapshot read is denied.";
				case EXTERNAL_VALID -> "Revalidating the external inventory source failed unexpectedly; the current read is invalidated.";
				case CERTIFIED_CREATE -> "Creating the certified read route failed unexpectedly; the source falls back to its non-certified exact read path.";
			};
		}
	}
	private static DiagnosticLogger failureLogger(@Nullable FailureSite site) {
		var logger = Diagnostics.server().atNormal();
		return site == null ? logger : logger.rateLimited(site.channel);
	}
	private enum Reason { UNSUPPORTED }
	private static final AtomicLongArray LAST_LOGGED = new AtomicLongArray(Reason.values().length);
	private static final long MIN_INTERVAL_NANOS = 10_000_000_000L;

	private InventorySnapshotDiagnostics() {}

	/** Only the boundary converting an exception into unavailable/fallback reports it. */
	static void failure(String operation, InventorySourceInput input, @Nullable Object provider, Supplier<String> detail, Throwable failure) {
		if (failure instanceof InventorySourceUnavailableException) return;
		if (failure instanceof nx.pingwheel.common.presentation.inventory.InventorySharedRead.ReadFailure typed && typed.failure() == null) return;
		String handling = switch (operation) {
			case "inventory-provider-snapshot-layout" -> "live-read-fallback";
			case "inventory-certified-create" -> "exact-read-fallback";
			case "inventory-snapshot-authority", "inventory-resident-scope-valid" -> "deny-read";
			default -> "invalidate-read";
		};
		InventoryFailureReason reason = failure instanceof InventoryItemBudget.CaptureLimitException capture ? capture.reason()
			: failure instanceof InventoryItemCodec.CapacityExceededException itemCapacity ? itemCapacity.reason()
			: failure instanceof nx.pingwheel.common.presentation.inventory.InventoryFluidCodec.CapacityException fluidCapacity ? fluidCapacity.reason()
			: InventoryFailureReason.PROVIDER_FAILURE;
		boolean limit = failure instanceof InventoryItemBudget.CaptureLimitException
			|| failure instanceof InventoryItemCodec.CapacityExceededException
			|| failure instanceof nx.pingwheel.common.presentation.inventory.InventoryFluidCodec.CapacityException;
		boolean fallback = handling.equals("live-read-fallback") || handling.equals("exact-read-fallback");
		if (!limit) {
			@Nullable FailureSite site = FailureSite.forOperation(operation);
			failureLogger(site).report(Level.WARN, operation, handling,
				site == null ? fallbackFailureSentence(handling) : site.sentence(),
				() -> "owner=" + input.readOwner() + " face=" + input.face() + " providerClass=" + (provider == null ? "minecraft" : provider.getClass().getName())
					+ " " + detail.get() + " target=" + input.target(), failure);
			return;
		}
		InventoryDiagnostics.report(DiagnosticSide.SERVER, InventoryDiagnosticSite.SNAPSHOT, InventoryOperation.READ,
			reason, fallback ? InventoryImpact.DEGRADED : InventoryImpact.PING_UNAVAILABLE,
			fallback ? InventoryOutcome.DEGRADED : InventoryOutcome.FAILED, limit,
			() -> new InventoryDiagnosticDetail(handling, -1, -1, null, -1, -1, -1), failure);
	}

	static void unsupported(InventorySourceInput input, String detail) {
		Diagnostics.server().atDebug().domainBeforeBackend(Level.DEBUG, "inventory/snapshot-discovery",
			"Snapshot discovery found an unregistered snapshot schema; the source keeps its live read path.", () -> {
				int index = Reason.UNSUPPORTED.ordinal();
				long now = System.nanoTime();
				long previous = LAST_LOGGED.get(index);
				if (previous != 0L && now - previous < MIN_INTERVAL_NANOS) return null;
				if (!LAST_LOGGED.compareAndSet(index, previous, now)) return null;
				return new DiagnosticLogger.DomainReport("unsupported", null, () -> {
					var target = input.target();
					String context = target instanceof Target.ExternalBlockTarget external
						? "dimension=" + external.dimensionId() + " provider=" + external.providerId() + " registry=" + external.expectedBlockRegistryId()
						: "target=" + target;
					return context + " face=" + input.face() + " detail=" + detail;
				});
			});
	}
	private static String fallbackFailureSentence(String handling) {
		return switch (handling) {
			case "live-read-fallback" -> "The provider snapshot route failed; the source keeps its live read path.";
			case "exact-read-fallback" -> "The exact read route failed; the source keeps its non-certified read path.";
			case "deny-read" -> "The inventory source authority check failed unexpectedly; the read is denied.";
			default -> "The inventory source validation failed unexpectedly; the current read is invalidated.";
		};
	}
}
