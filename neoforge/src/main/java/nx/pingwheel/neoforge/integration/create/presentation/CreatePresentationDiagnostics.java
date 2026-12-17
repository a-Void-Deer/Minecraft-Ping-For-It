package nx.pingwheel.neoforge.integration.create.presentation;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.DiagnosticLogger;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.time.Duration;
import java.util.Map;
import java.util.function.Supplier;

/** Create-free explicit retry channels; no source, world or deferred detail is retained. */
@NotNullByDefault
public final class CreatePresentationDiagnostics {
	private static final @Unmodifiable Map<String, DiagnosticChannel> CHANNELS = Map.ofEntries(
		entry("create/presentation-capture"), entry("create/presentation-cached-stress"),
		entry("create/presentation-cached-capacity"), entry("create/presentation-cached-bridge"),
		entry("create/presentation-kinetic"), entry("create/presentation-vault-slot"),
		entry("create/presentation-vault"), entry("create/presentation-tank-entry"),
		entry("create/presentation-tank"), entry("create/presentation-member-gate"),
		entry("create/presentation-source"), entry("create/preview-network"),
		entry("create/preview-cached-access"), entry("create/preview-cached-stress"),
		entry("create/preview-cached-capacity"), entry("create/preview-field"),
		entry("inventory-vault-stacks-read"), entry("inventory-vault-find"),
		entry("inventory-vault-valid"), entry("inventory-vault-revalidate"));

	private CreatePresentationDiagnostics() {}

	private static Map.Entry<String, DiagnosticChannel> entry(String site) {
		return Map.entry(site, DiagnosticChannel.interval(site, Duration.ofSeconds(10)));
	}

	public static void failure(DiagnosticLogger diagnostics, String site, String handling,
		@Nullable Supplier<@Nullable String> detail, Throwable failure) {
		failure(diagnostics, CHANNELS.get(site), site, handling, detail, failure);
	}

	static void failure(DiagnosticLogger diagnostics, @Nullable DiagnosticChannel channel, String site, String handling,
		@Nullable Supplier<@Nullable String> detail, Throwable failure) {
		DiagnosticLogger selected = diagnostics.atNormal();
		if (channel != null) selected = selected.rateLimited(channel);
		selected.report(Level.WARN, site, handling, sentence(site), detail, failure);
	}

	private static String sentence(String site) {
		return switch (site) {
			case "create/presentation-source" -> "The Create adapter could not supply a new section. Existing markers retain any previous values as stale.";
			case "create/presentation-capture" -> "The Create collector failed while sampling the block and returned no presentation values.";
			case "create/presentation-member-gate" -> "The Create collector could not verify that the block was within the read scope, so it declined the read.";
			case "create/presentation-kinetic" -> "The Create collector could not complete the kinetic read and discarded the kinetic values for this sample.";
			case "create/presentation-cached-stress" -> "The cached Create stress getter failed. The collector can still sample capacity but cannot derive available capacity.";
			case "create/presentation-cached-capacity" -> "The cached Create capacity getter failed. The collector cannot derive available capacity, but the stress reading is independent.";
			case "create/presentation-cached-bridge" -> "The Create collector could not access cached network totals. Public kinetic getters remain eligible.";
			case "create/presentation-vault-slot" -> "A slot read failed during the Create vault scan, so the collector discarded the item summary.";
			case "create/presentation-vault" -> "The Create collector could not sample the vault, so no item summary is available.";
			case "create/presentation-tank-entry" -> "A fluid entry read failed during the Create tank scan, so the collector discarded the fluid summary.";
			case "create/presentation-tank" -> "The Create collector could not sample the tank, so no fluid summary is available.";
			case "create/preview-network" -> "The client could not confirm a Create kinetic network, so it skipped the cached totals for this preview.";
			case "create/preview-cached-access" -> "The client could not verify access to cached Create network totals and omitted them from the local preview.";
			case "create/preview-cached-stress" -> "The cached Create stress read failed, so the client cannot preview stress or derive available capacity locally.";
			case "create/preview-cached-capacity" -> "The cached Create capacity read failed, so the client cannot preview total or available capacity locally.";
			case "create/preview-field" -> "The client could not read a Create kinetic field and marked it unavailable for local preview.";
			case "inventory-vault-stacks-field" -> "The Create vault reader could not resolve the native stack field needed to verify direct inventory access.";
			case "inventory-vault-stacks-read" -> "The Create vault reader could not inspect the handler's backing stacks to verify direct inventory access.";
			case "inventory-vault-find" -> "The Create vault reader could not open the segmented inventory and returned no source.";
			case "inventory-vault-valid" -> "The Create vault reader could not verify the saved inventory layout and rejected the source.";
			case "inventory-vault-revalidate" -> "The Create vault reader could not revalidate the current route and layout, so it rejected the existing source.";
			default -> "The Create presentation adapter could not complete the requested read.";
		};
	}
}
