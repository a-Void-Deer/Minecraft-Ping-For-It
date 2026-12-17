package nx.pingwheel.common.presentation.minecraft;

import nx.pingwheel.common.diagnostics.DiagnosticFaultReporter;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import nx.pingwheel.common.config.ServerConfig;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.integration.ExternalBlockServerProviders;
import nx.pingwheel.common.integration.externalblock.BlockReadSource;
import nx.pingwheel.common.integration.externalblock.ExternalBlockServerProvider;
import nx.pingwheel.common.marker.*;
import nx.pingwheel.common.name.MinecraftTargetNameResolver;
import nx.pingwheel.common.name.TargetNameComposer;
import nx.pingwheel.common.name.TargetNameJson;
import nx.pingwheel.common.name.TargetNameJsonCodec;
import nx.pingwheel.common.network.PresentationC2SPacket;
import nx.pingwheel.common.network.PresentationS2CPacket;
import nx.pingwheel.common.network.PresentationPreviewC2SPacket;
import nx.pingwheel.common.platform.IPlatformNetworkService;
import nx.pingwheel.common.presentation.*;
import nx.pingwheel.common.presentation.budget.BudgetDelaySink;
import nx.pingwheel.common.presentation.inventory.InventoryPresentation;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.presentation.inventory.minecraft.InventoryServer;
import nx.pingwheel.common.presentation.inventory.InventoryBackend.InitialDecision;
import nx.pingwheel.common.presentation.inventory.InventoryBackend.InitialPublication;
import nx.pingwheel.common.presentation.inventory.InventoryBackend.InitialEnvelope;
import nx.pingwheel.common.presentation.preview.PresentationPreviewAccess;
import nx.pingwheel.common.presentation.preview.PresentationPreviewServer;
import org.apache.logging.log4j.Level;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Server-thread, world-lifetime presentation leases. Cached values never hold world objects. */
public final class PresentationServer {
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel REGISTRATION = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-server-registration", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel CAPTURE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-capture", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel SANITIZE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-sanitize", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel INITIAL_PUBLICATION = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-initial-publication", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel SEND_SECTION = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-send-section", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel BLOCK_NAME = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-block-name", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel BLOCK_ENCODE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-block-name-encode", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel EXTERNAL_NAME = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-external-name", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel ENTITY_NAME = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-entity-name", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel ENTITY_ENCODE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-entity-name-encode", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel CUSTOM_NAME = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-custom-name", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel COMPOSE_NAME = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-compose-name", java.time.Duration.ofSeconds(10));
	private static final int MAX_LEASES = 1024;
	private static final int MAX_CAPTURE_WORK_PER_TICK = 4096;
	private static final int MAX_CAPTURES_PER_TICK = 32;
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	private static final Map<Long, Lease> LEASES = new LinkedHashMap<>();
	private static MinecraftServer activeServer;
	private static PresentationRegistry registry = new PresentationRegistry();
	private static PresentationFairSampler sampler = new PresentationFairSampler();
	private static UUID baselineRecipient;
	private static long observationSerial;
	private static BudgetDelaySink delaySink = BudgetDelaySink.NONE;
	private static String policyFingerprint = "";
	private static PresentationPreviewServer previews;
	/** Explicit demand/config/provider inputs for the cached Inventory POLICY hint. */
	private static long inventoryHintRevision;
	private static long inventoryHintProviderRevision;
	private static long inventoryHintSequence;

	private PresentationServer() {}

	/** Session identity and inventory-compatible kinds for a ready, online recipient. */
	public record PresentationSession(long epoch, long view,
		@org.jetbrains.annotations.Unmodifiable Set<nx.pingwheel.common.presentation.inventory.InventoryResourceKind> compatibleInventoryKinds) {
		public PresentationSession {
			compatibleInventoryKinds = Set.copyOf(compatibleInventoryKinds);
		}
	}

	static final class Session {
		@Nullable UUID recipient;
		final long epoch;
		final Map<String, Integer> schemas;
		final Map<String, List<PresentationField>> manifest;
		final Map<Long, SentMarker> sent = new HashMap<>();
		Map<String, Map<String, Set<String>>> mask = Map.of();
		Map<String, List<PresentationPropertyRef>> childBlack = Map.of();
		/** Cached future-input hint; never an existing marker or Preview grant. */
		Set<String> inventoryTypes = Set.of();
		Set<String> fluidTypes = Set.of();
		long inventoryHintRevision;
		long inventoryHintGeneration;
		long inventoryHintView;
		boolean inventoryHintComputing;
		long view;
		long revision;
		long authorizationCut = -1;
		long baselineAfter = -1, baselineHighWater = -1;
		boolean baselinePending;
		long blockedInitial = -1;
		/** Deferred arrivals or updates behind the frozen current pass, coalesced to one next range. */
		long nextInitial = -1, nextInitialHighWater = -1;
		boolean ready;
		Session(long epoch, Map<String, Integer> schemas, Map<String, List<PresentationField>> manifest) {
			this.epoch = epoch; this.schemas = Map.copyOf(schemas); this.manifest = Map.copyOf(manifest);
		}
	}
	/** Per-recipient, already-delivered state; no world objects or source-reading lease. */
	static final class SentMarker {
		final String ownerName;
		final Map<String, PresentationSection> sections = new HashMap<>();
		long deliveredView;
		/** A successful older handoff cannot clear a newer reentrant metadata update. */
		long metadataRevision, deliveredMetadataRevision;
		SentMarker(String ownerName) { this.ownerName = ownerName; }
	}
	static final class Source {
		enum Observation { NEVER, SUCCESS, FAILED, CLEARED }
		PresentationSection value;
		Set<String> demand = Set.of();
		long nextSample;
		long successfulSerial;
		Observation observation = Observation.NEVER;
		Source(String id, int schema) { value = PresentationSection.empty(id, schema); }
	}
	static final class Lease {
		ServerMarker marker;
		String ownerName;
		final Map<String, Source> sources = new LinkedHashMap<>();
		Lease(ServerMarker marker, String ownerName) { this.marker = marker; this.ownerName = ownerName; }
	}

	public static void activate(MinecraftServer server) {
		if (activeServer == server) return;
		SESSIONS.clear(); LEASES.clear(); sampler = new PresentationFairSampler(); baselineRecipient = null;
		observationSerial = 0;
		inventoryHintRevision = 0; inventoryHintSequence = 0;
		inventoryHintProviderRevision = PresentationAuthorization.providerRevision();
		if (previews != null) previews.reset();
		activeServer = server;
		delaySink = BudgetDelayMonitoring.sink(server);
		previews = new PresentationPreviewServer(new MinecraftPresentationPreview(server), delaySink);
		registry = new PresentationRegistry();
		registry.register(new BasicManifest());
		registry.register(InventoryPresentation.INSTANCE);
		try {
			Class<?> factory = Class.forName("nx.pingwheel.neoforge.integration.create.presentation.CreatePresentationAdapters");
			Object adapter = factory.getMethod("server", MinecraftServer.class).invoke(null, server);
			if (adapter instanceof PresentationAdapter present) registry.register(present);
		} catch (ClassNotFoundException absent) {
			// The NeoForge factory is normally absent on the other loaders.
		} catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
			Diagnostics.server().atNormal().rateLimited(REGISTRATION).report(Level.WARN, "presentation/optional-registration", "basic-only",
				"The optional server presentation adapter failed to register, so the optional integration is unavailable and Basic presentation remains available.",
				() -> "server adapter registration", ignored);
			// Optional integrations must not prevent Basic from negotiating.
		}
		policyFingerprint = settings().fingerprint();
	}

	public static void reset() {
		if (previews != null) previews.reset();
		previews = null;
		SESSIONS.clear(); LEASES.clear(); activeServer = null; registry = new PresentationRegistry();
		inventoryHintRevision = 0; inventoryHintSequence = 0;
		inventoryHintProviderRevision = PresentationAuthorization.providerRevision();
		sampler = new PresentationFairSampler(); baselineRecipient = null; observationSerial = 0;
		delaySink = BudgetDelaySink.NONE;
	}

	/** Authenticated server-thread ingress only queues; it performs no target/source observation. */
	public static void preview(MinecraftServer server, ServerPlayer player, PresentationPreviewC2SPacket packet) {
		if (server == null || player == null || packet == null || packet.isCorrupt() || !server.isSameThread()
			|| player.serverLevel().getServer() != server) return;
		activate(server);
		previews.handle(player.getUUID(), packet, server.getTickCount());
	}

	public static void stopped(MinecraftServer server) {
		if (activeServer == server) reset();
	}

	/** Validate a negotiated intent before entering the existing authority pipeline. */
	public static boolean accepts(ServerPlayer player, PresentationC2SPacket packet) {
		Session session = SESSIONS.get(player.getUUID());
		return !packet.isCorrupt() && session != null && session.ready && session.epoch == packet.epoch();
	}

	/**
	 * Ready/online/session and accepted Inventory schema-kind access only. It
	 * deliberately does not consult the current inventory lane policy or fresh
	 * per-field permission.
	 */
	public static Optional<PresentationSession> sessionAccess(UUID recipient) {
		Session session = recipient == null ? null : SESSIONS.get(recipient);
		ServerPlayer player = activeServer == null || recipient == null ? null : activeServer.getPlayerList().getPlayer(recipient);
		if (session == null || !session.ready || player == null) return Optional.empty();
		return Optional.of(new PresentationSession(session.epoch, session.view, compatibleInventoryKinds(session)));
	}

	private static Set<nx.pingwheel.common.presentation.inventory.InventoryResourceKind> compatibleInventoryKinds(Session session) {
		if (!Objects.equals(session.schemas.get(InventoryPresentation.ADAPTER_ID), InventoryPresentation.SCHEMA))
			return Set.of();
		Set<nx.pingwheel.common.presentation.inventory.InventoryResourceKind> kinds = new LinkedHashSet<>();
		for (nx.pingwheel.common.presentation.inventory.InventoryResourceKind kind
			: nx.pingwheel.common.presentation.inventory.InventoryResourceKind.values()) {
			boolean local = InventoryPresentation.INSTANCE.fields().stream()
				.anyMatch(field -> field.id().equals(kind.fieldId()) && field.kind() == PresentationField.Kind.RECORD);
			boolean accepted = session.manifest.getOrDefault(InventoryPresentation.ADAPTER_ID, List.of()).stream()
				.anyMatch(field -> field.id().equals(kind.fieldId()) && field.kind() == PresentationField.Kind.RECORD);
			if (local && accepted) kinds.add(kind);
		}
		return Set.copyOf(kinds);
	}

	/**
	 * One-shot OPEN freeze of the current preview lanes for an owner and target
	 * type. The result is the intersection of the fresh per-field authorization
	 * with the session's negotiated Inventory schema and both field kinds. It is
	 * not a cached policy and is never reused by later creates.
	 */
	public static Set<nx.pingwheel.common.presentation.inventory.InventoryResourceKind> freezeInventoryPreviewLanes(
		UUID owner, String targetTypeId) {
		Session session = owner == null ? null : SESSIONS.get(owner);
		ServerPlayer player = activeServer == null || owner == null ? null : activeServer.getPlayerList().getPlayer(owner);
		if (session == null || !session.ready || player == null
			|| !PresentationSettings.isKnownTargetType(targetTypeId)) return Set.of();
		Set<nx.pingwheel.common.presentation.inventory.InventoryResourceKind> compatible = compatibleInventoryKinds(session);
		if (compatible.isEmpty()) return Set.of();
		int level = permissionLevel(player);
		Set<nx.pingwheel.common.presentation.inventory.InventoryResourceKind> lanes = new LinkedHashSet<>();
		PresentationSettings current = settings();
		for (nx.pingwheel.common.presentation.inventory.InventoryResourceKind kind
			: nx.pingwheel.common.presentation.inventory.InventoryResourceKind.values()) {
			if (!compatible.contains(kind)) continue;
			PresentationField field = InventoryPresentation.INSTANCE.fields().stream()
				.filter(candidate -> candidate.id().equals(kind.fieldId())).findFirst().orElse(null);
			if (field != null && PresentationAuthorization.fieldAllowed(current, owner, level, field, targetTypeId))
				lanes.add(kind);
		}
		return Set.copyOf(lanes);
	}

	/** Immutable owner/session/hint identity for one Inventory hint decision. */
	public record InventoryHintToken(UUID owner, long sessionEpoch, long sessionView, long hintGeneration,
		long revision, long providerRevision) {}

	/** A fresh OPEN freeze plus the exact hint input identity it observed. */
	public record InventoryLaneGrant(Set<InventoryResourceKind> lanes, InventoryHintToken token) {
		public InventoryLaneGrant { lanes = Set.copyOf(lanes); }
	}

	/** Captures the current explicit hint inputs without evaluating any field. */
	public static InventoryHintToken inventoryHintToken(UUID owner) {
		syncInventoryHintInputs();
		Session session = owner == null ? null : SESSIONS.get(owner);
		long provider = PresentationAuthorization.providerRevision();
		if (session == null || !session.ready)
			return new InventoryHintToken(owner, 0L, 0L, 0L, inventoryHintRevision, provider);
		return new InventoryHintToken(owner, session.epoch, session.view, session.inventoryHintGeneration,
			inventoryHintRevision, provider);
	}

	/**
	 * One-shot OPEN freeze with its input token. A provider replacement during
	 * the callback changes the token, so the old lanes must not be merged into
	 * a hint refreshed from the new provider.
	 */
	public static InventoryLaneGrant freezeInventoryPreviewGrant(UUID owner, String targetTypeId) {
		InventoryHintToken token = inventoryHintToken(owner);
		return new InventoryLaneGrant(freezeInventoryPreviewLanes(owner, targetTypeId), token);
	}

	/**
	 * The production creation freeze: every audience member, every registered
	 * adapter, including SECTION and dedicated Inventory, resolved once from the
	 * then-current policy and permission result. No required session/HELLO state
	 * narrows the result; a missing definition, type, player or permission result
	 * is an explicit per-recipient denial.
	 */
	public static PingAuthorization freezeForCreate(MinecraftServer server, Target committedTarget,
		String targetTypeId, UUID owner, List<UUID> audience) {
		activate(server);
		PresentationSettings current = settings();
		Map<UUID, PresentationGrant> grants = new LinkedHashMap<>();
		for (UUID recipient : audience) {
			ServerPlayer player = recipient == null ? null : server.getPlayerList().getPlayer(recipient);
			if (recipient == null || !PresentationSettings.isKnownTargetType(targetTypeId)) {
				grants.put(recipient, PresentationGrant.denied());
				continue;
			}
			// An offline member is still part of the create audience. Its native
			// permission result is level zero rather than a missing denial, so a
			// later first delivery can use the same frozen create result.
			int level = player == null ? 0 : permissionLevel(player);
			// Creation freeze is server-owned: the fresh child policy is the only
			// child-deny source. An earlier advertised RESET map describes that
			// session's later-create UI/preview inputs, not this marker.
			Set<PresentationPropertyRef> childBlack = new LinkedHashSet<>(
				current.policyFor(targetTypeId).childBlack());
			Map<String, PresentationGrant.AdapterGrant> adapters = new LinkedHashMap<>();
			for (PresentationAdapter adapter : registry.all()) {
				Map<String, PresentationField.Kind> fields = new LinkedHashMap<>();
				for (PresentationField field : adapter.fields()) {
					if (PresentationAuthorization.fieldAllowed(current, recipient, level, field, targetTypeId))
						fields.put(field.id(), field.kind());
				}
				if (!fields.isEmpty())
					adapters.put(adapter.adapterId(), new PresentationGrant.AdapterGrant(adapter.schema(), fields));
			}
			grants.put(recipient, new PresentationGrant(adapters, childBlack));
		}
		return new PingAuthorization(grants);
	}

	private static int permissionLevel(ServerPlayer player) {
		int level = 0;
		for (int candidate = 1; candidate <= 4; candidate++) if (player.hasPermissions(candidate)) level = candidate;
		return level;
	}

	/** The session-projected wire grant: canonical grant ∩ accepted catalogue/schema/kind. */
	static MarkerContentGrant wireContentGrant(Session session, ServerMarker marker) {
		return wireContentGrant(session, marker, recipientGrant(session, marker));
	}

	static MarkerContentGrant wireContentGrant(Session session, ServerMarker marker, PresentationGrant canonical) {
		return wireContentGrant(session, InventoryServer.trackedKind(marker.id()).orElse(null), canonical);
	}

	/** The exact session-projected grant encoded size, computed without a wire copy. */
	static int projectedGrantSize(Session session, @Nullable InventoryResourceKind tracked,
		PresentationGrant canonical) {
		return nx.pingwheel.common.network.PresentationGrantCodec.projectedEncodedSize(canonical, tracked,
			adapterId -> wireAdapterIncluded(session, canonical, adapterId),
			(adapterId, fieldId, kind) -> wireFieldIncluded(session, canonical, adapterId, fieldId, kind),
			ref -> wireChildIncluded(session, canonical, ref));
	}

	private static boolean wireAdapterIncluded(Session session, PresentationGrant canonical, String adapterId) {
		if (session == null) return false;
		PresentationAdapter local = registry.get(adapterId);
		PresentationGrant.AdapterGrant frozen = canonical.adapters().get(adapterId);
		Integer acceptedSchema = session.schemas.get(adapterId);
		return local != null && frozen != null && acceptedSchema != null
			&& local.schema() == acceptedSchema && frozen.schema() == acceptedSchema;
	}

	private static boolean wireFieldIncluded(Session session, PresentationGrant canonical, String adapterId,
		String fieldId, PresentationField.Kind kind) {
		if (!wireAdapterIncluded(session, canonical, adapterId)) return false;
		for (PresentationField field : session.manifest.getOrDefault(adapterId, List.of()))
			if (field.id().equals(fieldId)) return field.kind() == kind;
		return false;
	}

	private static boolean wireChildIncluded(Session session, PresentationGrant canonical,
		PresentationPropertyRef ref) {
		PresentationGrant.AdapterGrant frozen = canonical.adapters().get(ref.adapterId());
		PresentationField.Kind kind = frozen == null ? null : frozen.fields().get(ref.fieldId());
		return kind != null && wireFieldIncluded(session, canonical, ref.adapterId(), ref.fieldId(), kind);
	}

	static MarkerContentGrant wireContentGrant(Session session, @Nullable InventoryResourceKind tracked,
		PresentationGrant canonical) {
		if (session == null) return MarkerContentGrant.denied(tracked);
		Map<String, PresentationGrant.AdapterGrant> adapters = new LinkedHashMap<>();
		for (var accepted : session.schemas.entrySet()) {
			String adapterId = accepted.getKey();
			if (!wireAdapterIncluded(session, canonical, adapterId)) continue;
			PresentationGrant.AdapterGrant frozen = canonical.adapters().get(adapterId);
			Map<String, PresentationField.Kind> fields = new LinkedHashMap<>();
			frozen.fields().forEach((id, kind) -> {
				if (wireFieldIncluded(session, canonical, adapterId, id, kind)) fields.put(id, kind);
			});
			if (!fields.isEmpty()) adapters.put(adapterId, new PresentationGrant.AdapterGrant(frozen.schema(), fields));
		}
		Set<PresentationPropertyRef> childBlack = new LinkedHashSet<>();
		for (PresentationPropertyRef ref : canonical.childBlack())
			if (wireChildIncluded(session, canonical, ref)) childBlack.add(ref);
		return new MarkerContentGrant(new PresentationGrant(adapters, childBlack), tracked);
	}

	private static PresentationGrant recipientGrant(Session session, ServerMarker marker) {
		return session == null || session.recipient == null
			? PresentationGrant.denied() : marker.authorization().forRecipient(session.recipient);
	}

	public static void negotiate(MinecraftServer server, ServerPlayer player, PresentationC2SPacket packet,
		ServerMarkerStore store) {
		activate(server);
		if (packet.isCorrupt()) return;
		if (packet.kind() == PresentationC2SPacket.Kind.HELLO) {
			Session existing = SESSIONS.get(player.getUUID());
			if (existing != null) {
				if (!existing.ready) {
					send(player, PresentationS2CPacket.offer(existing.epoch, existing.manifest, existing.schemas));
					prepare(player, existing, store);
				}
				return;
			}
			Map<String, Integer> schemas = new LinkedHashMap<>();
			Map<String, List<PresentationField>> manifest = new LinkedHashMap<>();
			for (PresentationAdapter adapter : registry.all()) {
				if (Objects.equals(packet.schemas().get(adapter.adapterId()), adapter.schema())) {
					schemas.put(adapter.adapterId(), adapter.schema()); manifest.put(adapter.adapterId(), adapter.fields());
				}
			}
			if (!schemas.containsKey(PresentationBasic.ID)) return;
			long epoch;
			do { epoch = UUID.randomUUID().getMostSignificantBits(); } while (epoch == 0);
			Session session = new Session(epoch, schemas, manifest);
			session.recipient = player.getUUID();
			SESSIONS.put(player.getUUID(), session);
			send(player, PresentationS2CPacket.offer(epoch, manifest, schemas));
			prepare(player, session, store);
			return;
		}
	}

	private static void prepare(ServerPlayer player, Session session, ServerMarkerStore store) {
		session.mask = mask(player, session);
		session.childBlack = childBlackFor(settings());
		session.view++;
		session.ready = true;
		refreshInventoryHint(player, session);
		send(player, PresentationS2CPacket.reset(session.epoch, session.view, session.mask, session.childBlack));
		long tick = activeServer.getTickCount();
		startBaseline(session, store);
		sendWinnerBaseline(session, player.getUUID(), tick, store, packet -> send(player, packet));
	}

	/** The negotiated baseline replays retained values; it never enters the source sampler. */
	// Compatibility seam for the existing focused cached-replay fixtures. Live
	// negotiation/reset uses bounded canonical baselineTick discovery instead.
	static void cachedBaseline(Collection<Lease> leases, long tick, UUID recipient,
		java.util.function.Consumer<Lease> delivery) {
		for (Lease lease : leases) {
			if (lease.marker.expiresAtTick() > tick && lease.marker.recipients().contains(recipient))
				delivery.accept(lease);
		}
	}

	static void startBaseline(Session session, ServerMarkerStore store) {
		session.baselineAfter = -1;
		session.baselineHighWater = store.highWaterId();
		session.baselinePending = true;
		session.blockedInitial = -1;
		session.nextInitial = session.nextInitialHighWater = -1;
		session.sent.values().forEach(sent -> sent.deliveredMetadataRevision = sent.metadataRevision);
	}

	/**
	 * One shared discovery allowance, rotating recipients after each canonical
	 * inspection. Delivery is projected from each marker's frozen grant.
	 */
	static @Nullable UUID baselineTick(ServerMarkerStore store, Map<UUID, Session> sessions, @Nullable UUID lastRecipient,
		long tick, int allowance, Predicate<UUID> online,
		java.util.function.BiConsumer<UUID, ServerMarker> deliver) {
		if (allowance < 0) throw new IllegalArgumentException("baseline allowance");
		NavigableMap<UUID, Session> pending = new TreeMap<>();
		sessions.forEach((recipient, session) -> {
			if (session.ready && session.baselinePending && online.test(recipient)) pending.put(recipient, session);
		});
		while (allowance > 0 && !pending.isEmpty()) {
			UUID recipient = lastRecipient == null ? pending.firstKey() : pending.higherKey(lastRecipient);
			if (recipient == null) recipient = pending.firstKey();
			Session session = pending.get(recipient);
			var page = store.pageAfter(session.baselineAfter, session.baselineHighWater, 1);
			if (session.blockedInitial >= 0 && session.baselineAfter < session.blockedInitial
				&& (page.markers().isEmpty() || page.markers().get(0).id().value() > session.blockedInitial))
				session.blockedInitial = -1; // the canonical record was removed before this retry pass reached it
			if (!page.markers().isEmpty()) {
				allowance--;
				ServerMarker marker = page.markers().get(0);
				if (session.blockedInitial == marker.id().value()) session.blockedInitial = -1;
				@Nullable SentMarker known = session.sent.get(marker.id().value());
				if (marker.expiresAtTick() > tick && marker.recipients().contains(recipient)
					&& (known == null || known.deliveredView != session.view || known.deliveredMetadataRevision != known.metadataRevision))
					deliver.accept(recipient, marker);
				else if (known != null && (marker.expiresAtTick() <= tick || !marker.recipients().contains(recipient)))
					known.deliveredMetadataRevision = known.metadataRevision;
			}
			session.baselineAfter = page.afterId();
			if (page.complete()) {
				long next = session.blockedInitial < 0 ? session.nextInitial : session.nextInitial < 0
					? session.blockedInitial : Math.min(session.blockedInitial, session.nextInitial);
				if (next >= 0) {
					session.baselineAfter = next - 1;
					session.baselineHighWater = Math.max(session.baselineHighWater, session.nextInitialHighWater);
				} else session.baselinePending = false;
				session.blockedInitial = session.nextInitial = session.nextInitialHighWater = -1;
				pending.remove(recipient); // a failed pass retries on the next tick, under the same discovery allowance
			}
			lastRecipient = recipient;
		}
		return lastRecipient;
	}

	static void pruneSession(Session session, ServerMarkerStore store, Function<String, PresentationAdapter> adapters) {
		var iterator = session.sent.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			ServerMarker marker = store.find(new MarkerId(entry.getKey())).orElse(null);
			if (marker == null) { iterator.remove(); continue; }
			pruneKnown(session, marker, adapters);
		}
	}

	/**
	 * Fixture seam retained for source compatibility. Existing markers always
	 * prune against the session recipient's canonical marker grant; the legacy
	 * fresh supplier is deliberately not evaluated and cannot replace it.
	 */
	static void pruneSession(Session session, ServerMarkerStore store, Function<String, PresentationAdapter> adapters,
		java.util.function.BiFunction<ServerMarker, PresentationAdapter, Set<String>> fresh) {
		pruneSession(session, store, adapters);
	}

	/** Winner-before-record converges as bounded canonical record pages arrive. */
	static void sendWinnerBaseline(Session session, UUID recipient, long tick, ServerMarkerStore store,
		java.util.function.Consumer<PresentationS2CPacket> delivery) {
		if (!session.ready) return;

		for (ServerMarker winner : store.winnersFor(recipient, tick)) {
			delivery.accept(PresentationS2CPacket.winner(session.epoch, session.view,
				winner.targetKey(), Optional.of(winner.id())));
		}
	}

	public static void created(MinecraftServer server, ServerMarker marker, TargetNameJson name, String ownerName) {
		created(server, marker, name, ownerName, Map.of());
	}

	public static void created(MinecraftServer server, ServerMarker marker, TargetNameJson name, String ownerName,
		Map<String, PresentationSection> sourceSeeds) {
		activate(server);
		boolean inventoryFanout = InventoryServer.tracksInventory(marker.id());
		Lease lease = LEASES.get(marker.id().value());
		boolean first = lease == null;
		if (first) {
			lease = new Lease(marker, ownerName);
		} else { lease.marker = marker; lease.ownerName = ownerName; }
		if (first) {
			long tick = server.getTickCount();
			for (var seed : sourceSeeds.entrySet()) {
				PresentationAdapter adapter = registry.get(seed.getKey());
				if (adapter == null || adapter.deliveryMode() != PresentationAdapter.DeliveryMode.SECTION
					|| seed.getValue() == null) continue;
				PresentationSection neutral = sanitize(adapter, seed.getValue(), seed.getValue().fields().keySet());
				if (neutral == null || neutral.stale()) continue;
				Source source = lease.sources.computeIfAbsent(adapter.adapterId(), id -> new Source(id, adapter.schema()));
				source.value = neutral;
				source.observation = Source.Observation.SUCCESS;
				source.successfulSerial = nextObservationSerial();
				source.demand = Set.copyOf(neutral.fields().keySet());
				source.nextSample = addTick(tick, settings().interval(adapter.adapterId(), adapter.minUpdateIntervalTicks()));
			}
			PresentationAdapter.CaptureBudget budget = new PresentationAdapter.CaptureBudget(settings().scanBudget());
			if (!lease.sources.containsKey(PresentationBasic.ID)) capture(server, lease, budget, 1, true);
			// Creation is independent paid initial work, not a second eviction owner.
			sampler.rememberInitial(LEASES, lease);
		}
		for (UUID recipient : marker.recipients()) {
			ServerPlayer player = server.getPlayerList().getPlayer(recipient); Session session = SESSIONS.get(recipient);
			if (player != null && session != null && session.ready) {
				// An earlier handoff may remove the canonical marker and its sidecar.
				// Sidecar disappearance cannot turn this stale fanout into an ordinary create.
				if (inventoryFanout && !InventoryServer.initialCanonicalAudienceActive(marker.id(), recipient, server.getTickCount())) continue;
				if (sourceSeeds.isEmpty()) sendInitial(player, session, lease);
				else sendBaseline(session, lease, registry, packet -> send(player, packet));
			}
		}
	}

	/** The sampling cache is bounded; initial delivery does not require admission to it. */
	static boolean rememberLease(Map<Long, Lease> leases, Lease lease) {
		if (leases.size() >= MAX_LEASES) return false;
		leases.put(lease.marker.id().value(), lease);
		return true;
	}

	public static void updated(MinecraftServer server, ServerMarker marker) {
		PresentationAdapter basic = registry.get(PresentationBasic.ID);
		long tick = server.getTickCount();
		Lease lease = LEASES.get(marker.id().value());
		java.util.function.Predicate<UUID> online = recipient -> server.getPlayerList().getPlayer(recipient) != null;
		java.util.function.BiConsumer<UUID, PresentationS2CPacket> delivery =
			(recipient, packet) -> send(server.getPlayerList().getPlayer(recipient), packet);
		if (lease != null) {
			updateLease(lease, marker, tick, SESSIONS, online, recipient -> {
				Session session = SESSIONS.get(recipient);
				ServerPlayer player = server.getPlayerList().getPlayer(recipient);
				if (session != null && player != null) sendInitial(player, session, lease);
			});
		} else {
			deliverKnownRefresh(marker, tick, SESSIONS, online, (recipient, sent) -> {
				Session session = SESSIONS.get(recipient);
				if (session != null) sendCachedInitial(session, marker, sent.ownerName, basic,
					sent.sections.get(PresentationBasic.ID), recipientGrant(session, marker),
					packet -> delivery.accept(recipient, packet));
			});
		}
	}

	/** Metadata-only refresh, including markers that exceeded the bounded sampling cache. */
	static void refreshMarker(ServerMarker marker, Map<Long, Lease> leases, PresentationAdapter basic, long tick,
		Map<UUID, Session> sessions, java.util.function.Predicate<UUID> online,
		Function<UUID, Set<String>> allowed,
		java.util.function.BiConsumer<UUID, PresentationS2CPacket> delivery) {
		refreshMarker(marker, leases, basic, tick, sessions, online, allowed, recipient -> adapter -> Set.of(), delivery);
	}

	/**
	 * Metadata-only refresh with the recipient's fresh per-adapter authorization
	 * port, so a replayed initial computes the same receipt descriptor as the
	 * first delivery. No fresh dedicated inventory gate is supplied here, so an
	 * inventory receipt stays conservatively suppressed.
	 */
	static void refreshMarker(ServerMarker marker, Map<Long, Lease> leases, PresentationAdapter basic, long tick,
		Map<UUID, Session> sessions, java.util.function.Predicate<UUID> online,
		Function<UUID, Set<String>> allowed,
		Function<UUID, Function<PresentationAdapter, Set<String>>> freshAuthorization,
		java.util.function.BiConsumer<UUID, PresentationS2CPacket> delivery) {
		refreshMarker(marker, leases, basic, tick, sessions, online, allowed, freshAuthorization,
			recipient -> Set.of(), delivery);
	}

	/**
	 * Metadata-only refresh with the recipient's fresh per-adapter authorization
	 * and fresh dedicated inventory gate, so a replayed initial computes the
	 * same receipt descriptor as the first delivery.
	 */
	static void refreshMarker(ServerMarker marker, Map<Long, Lease> leases, PresentationAdapter basic, long tick,
		Map<UUID, Session> sessions, java.util.function.Predicate<UUID> online,
		Function<UUID, Set<String>> allowed,
		Function<UUID, Function<PresentationAdapter, Set<String>>> freshAuthorization,
		Function<UUID, Set<String>> freshInventoryTypes,
		java.util.function.BiConsumer<UUID, PresentationS2CPacket> delivery) {
		Lease lease = leases.get(marker.id().value());
		boolean inventoryTracked = InventoryServer.tracksInventory(marker.id());
		if (lease != null) {
			updateLease(lease, marker, tick, sessions, online, recipient ->
				sendInitial(sessions.get(recipient), lease, basic, allowed.apply(recipient),
					packet -> delivery.accept(recipient, packet), adapter -> Set.of(),
					inventoryTracked, Set.of()));
		} else {
			deliverKnownRefresh(marker, tick, sessions, online, (recipient, sent) ->
				sendCachedInitial(sessions.get(recipient), marker, sent.ownerName, basic,
					sent.sections.get(PresentationBasic.ID), allowed.apply(recipient),
					packet -> delivery.accept(recipient, packet), adapter -> Set.of(),
					inventoryTracked, Set.of()));
		}
	}

	/** Refreshes only recipients that have this marker's initial snapshot in the current view. */
	static void updateLease(Lease lease, ServerMarker marker, long tick, Map<UUID, Session> sessions,
		java.util.function.Predicate<UUID> online, java.util.function.Consumer<UUID> delivery) {
		if (marker.expiresAtTick() <= tick) return;
		lease.marker = marker;
		deliverKnownRefresh(marker, tick, sessions, online, (recipient, sent) -> delivery.accept(recipient));
	}

	private static void deliverKnownRefresh(ServerMarker marker, long tick, Map<UUID, Session> sessions,
		java.util.function.Predicate<UUID> online, java.util.function.BiConsumer<UUID, SentMarker> delivery) {
		if (marker.expiresAtTick() <= tick) return;
		for (UUID recipient : marker.recipients()) {
			Session session = sessions.get(recipient);
			if (session != null && session.ready && online.test(recipient)) {
				SentMarker sent = session.sent.get(marker.id().value());
				if (sent != null && sent.deliveredView == session.view) {
					sent.metadataRevision++;
					delivery.accept(recipient, sent);
				}
			}
		}
	}

	public static void tick(MinecraftServer server, ServerMarkerStore store) {
		activate(server);
		long tick = server.getTickCount();
		String nextPolicy = settings().fingerprint();
		boolean policyChanged = !nextPolicy.equals(policyFingerprint);
		policyFingerprint = nextPolicy;
		syncInventoryHintInputs();
		if (policyChanged) inventoryHintRevision++;
		for (var entry : SESSIONS.entrySet()) {
			Session session = entry.getValue();
			if (!session.ready || session.view == Long.MAX_VALUE) continue;
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) continue;
			@org.jetbrains.annotations.Unmodifiable Map<String, Map<String, Set<String>>> effective = mask(player, session);
			@org.jetbrains.annotations.Unmodifiable Map<String, List<PresentationPropertyRef>> effectiveChildBlack = childBlackFor(settings());
			// Dedicated delivery owns its lane policy, baselines and revocation.
			// Its hint is refreshed lazily on explicit demand; updating SECTION or
			// an unrelated inventory sibling must not become a new view generation.
			if (!policyChanged && effective.equals(session.mask)
				&& effectiveChildBlack.equals(session.childBlack)) continue;
			session.mask = effective;
			session.childBlack = effectiveChildBlack;
			session.view++;
			// A same-epoch reset updates future-create/preview inputs only. It
			// never prunes or reauthorizes an existing marker's frozen grant.
			send(player, PresentationS2CPacket.reset(session.epoch, session.view, effective, effectiveChildBlack));
			startBaseline(session, store);
			sendWinnerBaseline(session, player.getUUID(), server.getTickCount(), store, packet -> send(player, packet));
		}
		baselineRecipient = baselineTick(store, SESSIONS, baselineRecipient, tick, 256,
			recipient -> server.getPlayerList().getPlayer(recipient) != null, (recipient, marker) -> {
				ServerPlayer player = server.getPlayerList().getPlayer(recipient);
				Session session = SESSIONS.get(recipient);
				Lease lease = LEASES.get(marker.id().value());
				if (lease == null) lease = new Lease(marker, ownerName(server, session, marker));
				else lease.marker = marker;
				sendBaseline(session, lease, registry, packet -> send(player, packet));
			});
		PresentationAdapter.CaptureBudget work = new PresentationAdapter.CaptureBudget(MAX_CAPTURE_WORK_PER_TICK);
		PresentationFairSampler.Result sampled = sampler.tick(store, LEASES, registry, settings(), tick, work,
			MAX_CAPTURES_PER_TICK, (marker, adapter) -> demanded(server, marker, adapter),
			(marker, demand) -> basic(server, marker, demand), marker -> ownerName(server, null, marker), lease -> {
			for (UUID recipient : lease.marker.recipients()) {
				Session session = SESSIONS.get(recipient); ServerPlayer player = server.getPlayerList().getPlayer(recipient);
				if (player != null && session != null && session.ready) publish(player, session, lease);
			}
		}, delaySink);
		if (previews != null) previews.drain(tick, work, MAX_CAPTURES_PER_TICK - sampled.captures());
		finishPresentationCycle(delaySink, tick, tick, sampled.state(), previews);
	}

	@FunctionalInterface interface LeaseCapture {
		int capture(Lease lease, PresentationAdapter.CaptureBudget work, int remainingCaptures);
	}
	/** Compatibility sequencing seam; the live tick uses the resumable canonical sampler. */
	static void sampleTick(List<Lease> leases, int cursor, long tick, PresentationAdapter.CaptureBudget work,
		int captures, LeaseCapture capture, java.util.function.Consumer<Lease> publish, PresentationPreviewServer previews) {
		for (int i = 0; i < leases.size(); i++) {
			Lease lease = leases.get((cursor + i) % leases.size());
			if (lease.marker.expiresAtTick() <= tick) continue;
			captures -= capture.capture(lease, work, captures);
			publish.accept(lease);
		}
		if (previews != null) previews.drain(tick, work, captures);
	}

	static BudgetDelaySink.DelayState combineState(BudgetDelaySink.DelayState first, BudgetDelaySink.DelayState second) {
		if (first == BudgetDelaySink.DelayState.DELAYED || second == BudgetDelaySink.DelayState.DELAYED)
			return BudgetDelaySink.DelayState.DELAYED;
		if (first == BudgetDelaySink.DelayState.NEUTRAL) return first;
		if (first == BudgetDelaySink.DelayState.HEALTHY || second == BudgetDelaySink.DelayState.HEALTHY)
			return BudgetDelaySink.DelayState.HEALTHY;
		return second;
	}
	static void finishPresentationCycle(@org.jetbrains.annotations.Nullable BudgetDelaySink sink, long cycle, long serverTick,
		BudgetDelaySink.DelayState sampled, @org.jetbrains.annotations.Nullable PresentationPreviewServer previews) {
		if (sink == null) sink = BudgetDelaySink.NONE;
		BudgetDelaySink.DelayState state = previews == null ? sampled : combineState(sampled, previews.delayState());
		try { sink.state(BudgetDelaySink.Module.PRESENTATION, cycle, serverTick, state); }
		catch (RuntimeException | LinkageError failure) { reportCycleFault(failure); }
		try { sink.endCycle(BudgetDelaySink.Module.PRESENTATION, cycle, serverTick); }
		catch (RuntimeException | LinkageError failure) { reportCycleFault(failure); }
	}
	private static void reportCycleFault(Throwable failure) {
		Diagnostics.faults().report(DiagnosticSide.SERVER, "presentation/cycle",
			DiagnosticFaultReporter.Stage.SINK, Diagnostics.profile(DiagnosticSide.SERVER), failure);
	}

	private static String ownerName(MinecraftServer server, Session session, ServerMarker marker) {
		SentMarker sent = session == null ? null : session.sent.get(marker.id().value());
		if (sent != null) return sent.ownerName;
		ServerPlayer owner = server.getPlayerList().getPlayer(marker.owner());
		return owner == null ? "" : owner.getGameProfile().getName();
	}

	private static Set<String> demanded(MinecraftServer server, ServerMarker marker, PresentationAdapter adapter) {
		Set<String> demand = new LinkedHashSet<>();
		for (UUID recipient : marker.recipients()) {
			Session session = SESSIONS.get(recipient);
			ServerPlayer player = server.getPlayerList().getPlayer(recipient);
			if (session != null && session.ready && session.recipient != null && player != null)
				demand.addAll(projectionAllowed(session, marker, adapter));
		}
		return Set.copyOf(demand);
	}

	private static int capture(MinecraftServer server, Lease lease, PresentationAdapter.CaptureBudget work,
		int remainingCaptures, boolean initial) {
		return captureSources(lease, registry, settings(), server.getTickCount(), work, remainingCaptures, initial,
			adapter -> demanded(server, lease.marker, adapter), demand -> basic(server, lease.marker, demand));
	}

	/** Production sampler with detached demand and Basic observation ports for headless regression checks. */
	static int captureSources(Lease lease, PresentationRegistry adapters, PresentationSettings policy, long tick,
		PresentationAdapter.CaptureBudget work, int remainingCaptures, boolean initial,
		Function<PresentationAdapter, Set<String>> demands,
		Function<Set<String>, PresentationSection> basicCapture) {
		int captures = 0;
		for (PresentationAdapter adapter : adapters.sectionAdapters()) {
			if (initial && !adapter.adapterId().equals(PresentationBasic.ID)) continue;
			Set<String> demand = demands.apply(adapter);
			Source source = sourceFor(lease, adapter, policy, false);
			if (demand.isEmpty()) { clearDemand(source, adapter); continue; }
			if (tick < source.nextSample || captureRefusal(adapter, policy, work, remainingCaptures - captures) != 0) continue;
			captureSource(lease, adapter, policy, tick, work, demand, basicCapture);
			captures++;
		}
		return captures;
	}

	static Source sourceFor(Lease lease, PresentationAdapter adapter, PresentationSettings policy, boolean seedFloor) {
		return lease.sources.computeIfAbsent(adapter.adapterId(), id -> {
			Source source = new Source(id, adapter.schema());
			if (seedFloor && (id.equals(PresentationBasic.ID) || lease.marker.properties().stream()
				.anyMatch(selection -> selection.ref().adapterId().equals(id))))
				source.nextSample = addTick(lease.marker.arrivalTick(), policy.interval(id, adapter.minUpdateIntervalTicks()));
			return source;
		});
	}

	static void clearDemand(Source source, PresentationAdapter adapter) {
		// An unobserved, undemanded adapter needs neither a replacement nor residency.
		if (source.observation == Source.Observation.NEVER && source.value.fields().isEmpty()) return;
		source.value = PresentationSection.empty(adapter.adapterId(), adapter.schema());
		source.demand = Set.of(); source.observation = Source.Observation.CLEARED;
	}

	static int captureRefusal(PresentationAdapter adapter, PresentationSettings policy,
		PresentationAdapter.CaptureBudget work, int remainingCaptures) {
		int reasons = 0;
		if (remainingCaptures <= 0) reasons |= BudgetDelaySink.Reason.CAPTURE_COUNT.bit();
		if (policy.scanBudget() == 0) reasons |= BudgetDelaySink.Reason.CAPTURE_DISABLED.bit();
		if (work.remaining() < (adapter.adapterId().equals(PresentationBasic.ID) ? 1 : 2))
			reasons |= BudgetDelaySink.Reason.SOURCE_WORK.bit();
		return reasons;
	}

	static void captureSource(Lease lease, PresentationAdapter adapter, PresentationSettings policy, long tick,
		PresentationAdapter.CaptureBudget work, Set<String> demand,
		Function<Set<String>, PresentationSection> basicCapture) {
		Source source = sourceFor(lease, adapter, policy, false);
		work.scan();
		source.nextSample = addTick(tick, policy.interval(adapter.adapterId(), adapter.minUpdateIntervalTicks()));
		@Nullable PresentationSection value = null;
		try {
			if (adapter.adapterId().equals(PresentationBasic.ID)) value = basicCapture.apply(demand);
			else {
				int allowance = Math.min(policy.scanBudget(), work.remaining());
				PresentationAdapter.CaptureBudget budget = new PresentationAdapter.CaptureBudget(allowance);
				try { value = adapter.collect(detached(lease.marker.target()), Set.copyOf(demand), budget); }
				finally { for (int used = allowance - budget.remaining(); used > 0; used--) work.scan(); }
			}
		} catch (RuntimeException | LinkageError failure) {
			Diagnostics.server().atNormal().rateLimited(CAPTURE).report(Level.WARN, "presentation/capture", "retain-stale",
				"The presentation source capture failed, so the previous section is retained as stale for the current demand.",
				() -> "adapter=" + adapter.adapterId() + " target=" + lease.marker.target() + " demand=" + demand, failure);
			value = null;
		}
		try { value = sanitize(adapter, value, demand); }
		catch (RuntimeException | LinkageError failure) {
			Diagnostics.server().atNormal().rateLimited(SANITIZE).report(Level.WARN, "presentation/sanitize", "retain-stale",
				"The captured presentation section could not be sanitized, so the previous section is retained as stale for the current demand.",
				() -> "adapter=" + adapter.adapterId() + " target=" + lease.marker.target() + " demand=" + demand, failure);
			value = null;
		}
		source.value = transition(adapter.adapterId(), adapter.schema(), source.value, demand, value);
		source.observation = value == null || value.stale() ? Source.Observation.FAILED : Source.Observation.SUCCESS;
		if (source.observation == Source.Observation.SUCCESS) source.successfulSerial = nextObservationSerial();
		source.demand = Set.copyOf(demand);
	}

	static long addTick(long tick, long delay) { return tick > Long.MAX_VALUE - delay ? Long.MAX_VALUE : tick + delay; }
	private static long nextObservationSerial() {
		if (observationSerial != Long.MAX_VALUE) observationSerial++;
		return observationSerial;
	}

	static PresentationSection retainStale(String adapterId, int schema,
		PresentationSection previous, Set<String> demand) {
		Map<String, PresentationValue> retained = new LinkedHashMap<>();
		previous.fields().forEach((id, value) -> { if (demand.contains(id)) retained.put(id, value); });
		return new PresentationSection(adapterId, schema, retained, true);
	}

	static PresentationSection transition(String adapterId, int schema,
		PresentationSection previous, Set<String> demand, PresentationSection captured) {
		if (captured != null && adapterId.equals(captured.adapterId()) && schema == captured.schema()) {
			return captured;
		}
		return retainStale(adapterId, schema, previous, demand);
	}

	private static Map<String, Map<String, Set<String>>> mask(ServerPlayer player, Session session) {
		int level = 0;
		for (int candidate = 1; candidate <= 4; candidate++) if (player.hasPermissions(candidate)) level = candidate;
		return maskFor(registry, settings(), player.getUUID(), level, session.schemas);
	}

	static Map<String, Map<String, Set<String>>> maskFor(PresentationRegistry adapters,
		PresentationSettings settings, UUID recipient, int level, Map<String, Integer> schemas) {
		Map<String, Map<String, Set<String>>> result = new LinkedHashMap<>();
		for (String type : PresentationSettings.TARGET_TYPE_IDS) {
			Map<String, Set<String>> perAdapter = new LinkedHashMap<>();
			for (PresentationAdapter adapter : adapters.sectionAdapters()) {
				if (!Objects.equals(schemas.get(adapter.adapterId()), adapter.schema())) continue;
				Set<String> fields = allowedFields(settings, recipient, level, adapter, type);
				if (!fields.isEmpty()) perAdapter.put(adapter.adapterId(), fields);
			}
			result.put(type, Map.copyOf(perAdapter));
		}
		return Map.copyOf(result);
	}

	/** The fresh, complete per-target-type child deny map of the current policy. */
	static Map<String, List<PresentationPropertyRef>> childBlackFor(PresentationSettings settings) {
		Map<String, List<PresentationPropertyRef>> result = new LinkedHashMap<>();
		for (String type : PresentationSettings.TARGET_TYPE_IDS)
			result.put(type, settings == null ? List.of() : settings.policyFor(type).childBlack());
		return Map.copyOf(result);
	}

	/**
	 * The target type's effective child deny set: the advertised session map
	 * (its RESET view fence) unioned with the fresh policy, so a newly denied
	 * reference is denied immediately and a newly allowed reference is not
	 * promoted before a RESET re-baselines the view.
	 */
	static Set<PresentationPropertyRef> effectiveChildBlack(Session session, PresentationSettings settings,
		String targetTypeId) {
		if (!PresentationSettings.isKnownTargetType(targetTypeId)) return Set.of();
		Set<PresentationPropertyRef> result = new LinkedHashSet<>();
		if (session != null && session.childBlack != null)
			result.addAll(session.childBlack.getOrDefault(targetTypeId, List.of()));
		if (settings != null) result.addAll(settings.policyFor(targetTypeId).childBlack());
		return Set.copyOf(result);
	}

	private static Set<String> allowed(ServerPlayer player, Session session, PresentationAdapter adapter,
		String targetTypeId) {
		if (!Objects.equals(session.schemas.get(adapter.adapterId()), adapter.schema())) return Set.of();
		int level = 0; for (int candidate = 1; candidate <= 4; candidate++) if (player.hasPermissions(candidate)) level = candidate;
		return allowedFields(settings(), player.getUUID(), level, adapter, targetTypeId);
	}

	static Set<String> allowedFields(PresentationSettings settings, UUID recipient, int level,
		PresentationAdapter adapter, String targetTypeId) {
		Set<String> result = new LinkedHashSet<>();
		for (PresentationField field : adapter.fields()) {
			if (PresentationAuthorization.fieldAllowed(settings, recipient, level, field, targetTypeId))
				result.add(field.id());
		}
		return Set.copyOf(result);
	}

	static PresentationSection sanitize(PresentationAdapter adapter, PresentationSection value, Set<String> demand) {
		if (value == null || !adapter.adapterId().equals(value.adapterId()) || adapter.schema() != value.schema()) return null;
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		for (PresentationField field : adapter.fields()) {
			PresentationValue observed = value.fields().get(field.id());
			if (demand.contains(field.id()) && observed != null && field.accepts(observed)) fields.put(field.id(), observed);
		}
		return new PresentationSection(adapter.adapterId(), adapter.schema(), fields, value.stale());
	}

	static PresentationSection project(PresentationAdapter adapter, PresentationSection source,
		Set<String> allowed, List<PresentationPropertySelection> selections) {
		return project(adapter, source, allowed, selections, ref -> true);
	}

	/**
	 * The exact child predicate suppresses a selection annotation while the root
	 * value stays complete: a denied nested reference is never annotated, and no
	 * allow selector or admitted selection can restore it.
	 */
	static PresentationSection project(PresentationAdapter adapter, PresentationSection source,
		Set<String> allowed, List<PresentationPropertySelection> selections,
		Predicate<PresentationPropertyRef> childAllowed) {
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		if (source != null) for (PresentationField descriptor : adapter.fields()) {
			PresentationValue value = source.fields().get(descriptor.id());
			if (allowed.contains(descriptor.id()) && value != null && descriptor.accepts(value)) fields.put(descriptor.id(), value);
		}
		Map<PresentationPropertyRef, String> annotations = new LinkedHashMap<>();
		PresentationSection neutral = new PresentationSection(adapter.adapterId(), adapter.schema(), fields,
			source != null && source.stale());
		for (PresentationPropertySelection selection : selections) {
			if (selection.pingTypeId() != null && selection.ref().adapterId().equals(adapter.adapterId())
				&& allowed.contains(selection.ref().fieldId()) && childAllowed.test(selection.ref())
				&& selection.ref().resolve(neutral) != null)
				annotations.put(selection.ref(), selection.pingTypeId());
		}
		return new PresentationSection(adapter.adapterId(), adapter.schema(), fields, neutral.stale(), annotations);
	}

	private static Predicate<PresentationPropertyRef> childAllowed(Session session, ServerMarker marker) {
		Set<PresentationPropertyRef> denied = recipientGrant(session, marker).childBlack();
		return ref -> !denied.contains(ref);
	}

	private static PresentationSection project(ServerPlayer player, Session session, PresentationAdapter adapter, Lease lease) {
		Source source = lease.sources.get(adapter.adapterId());
		return recipientProjection(session, lease.marker, adapter, source);
	}

	/** Frozen grant fields intersected with the accepted adapter schema and field kinds. */
	static Set<String> projectionAllowed(Session session, ServerMarker marker, PresentationAdapter adapter) {
		return projectionAllowed(session, marker, adapter, recipientGrant(session, marker));
	}

	static Set<String> projectionAllowed(Session session, ServerMarker marker, PresentationAdapter adapter,
		PresentationGrant grant) {
		if (!Objects.equals(session.schemas.get(adapter.adapterId()), adapter.schema())) return Set.of();
		PresentationGrant.AdapterGrant frozen = grant.adapters().get(adapter.adapterId());
		if (frozen == null || frozen.schema() != adapter.schema()) return Set.of();
		Set<String> result = new LinkedHashSet<>();
		for (PresentationField field : adapter.fields()) {
			if (frozen.fields().get(field.id()) == field.kind()
				&& session.manifest.getOrDefault(adapter.adapterId(), List.of()).stream()
					.anyMatch(accepted -> accepted.id().equals(field.id()) && accepted.kind() == field.kind())) result.add(field.id());
		}
		return Set.copyOf(result);
	}

	/** Removes fields/annotations outside the marker's frozen grant; never uses current policy. */
	static void pruneKnown(Session session, ServerMarker marker, Function<String, PresentationAdapter> adapters) {
		pruneKnown(session, marker, adapters, recipientGrant(session, marker));
	}

	private static void pruneKnown(Session session, ServerMarker marker,
		Function<String, PresentationAdapter> adapters, PresentationGrant grant) {
		SentMarker known = session.sent.get(marker.id().value());
		if (known == null) return;
		for (var entry : known.sections.entrySet()) {
			PresentationAdapter adapter = adapters.apply(entry.getKey());
			PresentationSection prior = entry.getValue();
			PresentationSection pruned = adapter == null ? PresentationSection.empty(prior.adapterId(), prior.schema())
				: pruneProjection(adapter, prior, projectionAllowed(session, marker, adapter, grant),
					ref -> !grant.childBlack().contains(ref));
			entry.setValue(pruned);
		}
	}

	private static PresentationSection pruneProjection(PresentationAdapter adapter, PresentationSection prior,
		Set<String> allowed, Predicate<PresentationPropertyRef> childAllowed) {
		PresentationSection fields = project(adapter, prior, allowed, List.of(), childAllowed);
		Map<PresentationPropertyRef, String> annotations = new LinkedHashMap<>();
		prior.annotations().forEach((ref, ping) -> {
			if (allowed.contains(ref.fieldId()) && childAllowed.test(ref) && ref.resolve(fields) != null) annotations.put(ref, ping);
		});
		return new PresentationSection(adapter.adapterId(), adapter.schema(), fields.fields(), prior.stale(), annotations);
	}

	static PresentationSection recipientProjection(Session session, ServerMarker marker, PresentationAdapter adapter,
		Source source) {
		return recipientProjection(session, marker, adapter, source, recipientGrant(session, marker));
	}

	/**
	 * Fixture seam retained for source compatibility. Existing markers always
	 * project through the session recipient's canonical marker grant; the
	 * legacy allowed set is not evaluated and cannot replace a deny.
	 */
	static PresentationSection recipientProjection(Session session, ServerMarker marker, PresentationAdapter adapter,
		Source source, Set<String> allowed) {
		return recipientProjection(session, marker, adapter, source, recipientGrant(session, marker));
	}

	static PresentationSection recipientProjection(Session session, ServerMarker marker, PresentationAdapter adapter,
		Source source, PresentationGrant grant) {
		Set<String> allowed = projectionAllowed(session, marker, adapter, grant);
		SentMarker known = session.sent.get(marker.id().value());
		PresentationSection prior = known == null ? null : known.sections.get(adapter.adapterId());
		Predicate<PresentationPropertyRef> child = ref -> !grant.childBlack().contains(ref);
		if (source == null || source.observation == Source.Observation.NEVER) {
			if (prior != null) return pruneProjection(adapter, prior, allowed, child);
			return new PresentationSection(adapter.adapterId(), adapter.schema(), Map.of(), true);
		}
		if (source.observation == Source.Observation.CLEARED) return PresentationSection.empty(adapter.adapterId(), adapter.schema());
		if (source.observation == Source.Observation.FAILED && prior != null) {
			PresentationSection retained = pruneProjection(adapter, prior, allowed, child);
			return new PresentationSection(adapter.adapterId(), adapter.schema(), retained.fields(), true, retained.annotations());
		}
		return project(adapter, source.value, allowed, marker.properties(), child);
	}

	private static void sendInitial(ServerPlayer player, Session session, Lease lease) {
		PresentationAdapter basic = registry.get(PresentationBasic.ID);
		sendProjectedInitial(session, lease.marker, lease.ownerName, basic,
			recipientProjection(session, lease.marker, basic, lease.sources.get(basic.adapterId())),
			packet -> send(player, packet));
	}

	/** Fixture seam; production never supplies a fresh-authorization fallback. */
	static void sendInitial(Session session, Lease lease, PresentationAdapter basic, Set<String> allowed,
		java.util.function.Consumer<PresentationS2CPacket> delivery) {
		sendInitial(session, lease, basic, allowed, delivery, adapter -> Set.of());
	}

	/** Fixture seam; production never supplies a fresh-authorization fallback. */
	static void sendInitial(Session session, Lease lease, PresentationAdapter basic, Set<String> allowed,
		java.util.function.Consumer<PresentationS2CPacket> delivery,
		Function<PresentationAdapter, Set<String>> freshAuthorization) {
		sendInitial(session, lease, basic, allowed, delivery, freshAuthorization, false, Set.of());
	}

	/**
	 * Fixture seam for focused cached-initial checks. The session recipient's
	 * canonical marker grant is the only authority; an empty grant is an
	 * explicit denial. The legacy allowed/fresh parameters are retained for
	 * source compatibility but are not evaluated.
	 */
	static void sendInitial(Session session, Lease lease, PresentationAdapter basic, Set<String> allowed,
		java.util.function.Consumer<PresentationS2CPacket> delivery,
		Function<PresentationAdapter, Set<String>> freshAuthorization,
		boolean inventoryTracked, Set<String> freshInventoryTypes) {
		PresentationGrant grant = fixtureGrant(session, lease.marker, allowed, freshAuthorization);
		sendProjectedInitial(session, lease.marker, lease.ownerName, basic,
			recipientProjection(session, lease.marker, basic, lease.sources.get(basic.adapterId()), grant),
			grant, inventoryTracked, delivery);
	}

	static void sendCachedInitial(Session session, ServerMarker marker, String ownerName,
		PresentationAdapter basic, PresentationSection cached, Set<String> allowed,
		java.util.function.Consumer<PresentationS2CPacket> delivery,
		Function<PresentationAdapter, Set<String>> freshAuthorization,
		boolean inventoryTracked, Set<String> freshInventoryTypes) {
		sendCachedInitial(session, marker, ownerName, basic, cached,
			fixtureGrant(session, marker, allowed, freshAuthorization), inventoryTracked, delivery);
	}

	private static void sendCachedInitial(Session session, ServerMarker marker, String ownerName,
		PresentationAdapter basic, PresentationSection cached, PresentationGrant grant,
		java.util.function.Consumer<PresentationS2CPacket> delivery) {
		sendCachedInitial(session, marker, ownerName, basic, cached, grant,
			InventoryServer.tracksInventory(marker.id()), delivery);
	}

	private static void sendCachedInitial(Session session, ServerMarker marker, String ownerName,
		PresentationAdapter basic, PresentationSection cached, PresentationGrant grant,
		boolean inventoryTracked, java.util.function.Consumer<PresentationS2CPacket> delivery) {
		// This path owns only the recipient's delivered projection, never a
		// successful neutral observation. Keep its retained annotations verbatim.
		SentMarker known = session.sent.get(marker.id().value());
		PresentationSection retained = known == null ? cached : known.sections.get(basic.adapterId());
		PresentationSection projected = retained == null
			? new PresentationSection(basic.adapterId(), basic.schema(), Map.of(), true)
			: pruneProjection(basic, retained, projectionAllowed(session, marker, basic, grant),
				ref -> !grant.childBlack().contains(ref));
		sendProjectedInitial(session, marker, ownerName, basic, projected, grant, inventoryTracked, delivery);
	}

	/**
	 * The fixture seams use only the session recipient's canonical marker
	 * grant. A missing recipient or an empty grant is an explicit denial; the
	 * legacy fixture set parameters never synthesize or widen authority.
	 */
	private static PresentationGrant fixtureGrant(Session session, ServerMarker marker, Set<String> basicAllowed,
		Function<PresentationAdapter, Set<String>> freshAuthorization) {
		return recipientGrant(session, marker);
	}

	/** Read-free, Basic-first replay from the marker's frozen grant. */
	static void sendBaseline(Session session, Lease lease, PresentationRegistry adapters,
		java.util.function.Consumer<PresentationS2CPacket> delivery) {
		sendBaseline(session, lease, adapters, recipientGrant(session, lease.marker), delivery);
	}

	/** Fixture seam; production uses the marker grant overload. */
	static void sendBaseline(Session session, Lease lease, PresentationRegistry adapters,
		Function<PresentationAdapter, Set<String>> fresh, java.util.function.Consumer<PresentationS2CPacket> delivery,
		boolean inventoryTracked, Set<String> freshInventoryTypes) {
		sendBaseline(session, lease, adapters, recipientGrant(session, lease.marker), delivery);
	}

	private static void sendBaseline(Session session, Lease lease, PresentationRegistry adapters,
		PresentationGrant grant, java.util.function.Consumer<PresentationS2CPacket> delivery) {
		pruneKnown(session, lease.marker, adapters::get);
		SentMarker prior = session.sent.get(lease.marker.id().value());
		Map<String, PresentationSection> optional = new LinkedHashMap<>();
		for (PresentationAdapter adapter : adapters.sectionAdapters()) {
			if (adapter.adapterId().equals(PresentationBasic.ID) || !session.schemas.containsKey(adapter.adapterId())) continue;
			Source source = lease.sources.get(adapter.adapterId());
			if ((source == null || source.observation == Source.Observation.NEVER)
				&& (prior == null || !prior.sections.containsKey(adapter.adapterId()))) continue;
			optional.put(adapter.adapterId(), recipientProjection(session, lease.marker, adapter, source, grant));
		}
		PresentationAdapter basic = adapters.get(PresentationBasic.ID);
		sendProjectedInitial(session, lease.marker, lease.ownerName, basic,
			recipientProjection(session, lease.marker, basic, lease.sources.get(basic.adapterId()), grant),
			grant, InventoryServer.tracksInventory(lease.marker.id()), delivery);
		SentMarker sent = session.sent.get(lease.marker.id().value());
		if (sent == null || sent.deliveredView != session.view) return;
		optional.forEach((id, projected) -> sendProjectedSection(session, lease.marker.id(), adapters.get(id), projected,
			sent.sections, delivery));
	}

	private static void sendProjectedInitial(Session session, ServerMarker marker, String ownerName,
		PresentationAdapter basic, PresentationSection cached,
		java.util.function.Consumer<PresentationS2CPacket> delivery) {
		sendProjectedInitial(session, marker, ownerName, basic, cached, recipientGrant(session, marker),
			InventoryServer.tracksInventory(marker.id()), delivery);
	}

	private static void sendProjectedInitial(Session session, ServerMarker marker, String ownerName,
		PresentationAdapter basic, PresentationSection cached, PresentationGrant grant,
		java.util.function.Consumer<PresentationS2CPacket> delivery) {
		sendProjectedInitial(session, marker, ownerName, basic, cached, grant,
			InventoryServer.tracksInventory(marker.id()), delivery);
	}

	/**
	 * {@code inventoryTracked} is the receipt discriminator for this delivery.
	 * The inventory creation envelope path additionally requires the live
	 * backend's tracked identity so a fixture discriminator alone cannot enter
	 * creation-snapshot publication.
	 */
	private static void sendProjectedInitial(Session session, ServerMarker marker, String ownerName,
		PresentationAdapter basic, PresentationSection cached, PresentationGrant grant,
		boolean inventoryTracked, java.util.function.Consumer<PresentationS2CPacket> delivery) {
		@Nullable PresentationPropertyRef defaultRef = PresentationDefaults.forTargetType(marker.targetType().id())
			.orElse(null);
		if (defaultRef == null) return;
		// Every live inventory initial pays publication admission, including an
		// identity-only receipt for a frozen-denied or late-ready recipient.
		// Audience lifecycle gates delivery; the content grant independently
		// selects a source-backed snapshot or a source-free suppressed envelope.
		if (inventoryTracked && activeServer != null && InventoryServer.tracksInventory(marker.id())) {
			sendInventoryInitial(session, marker, ownerName, basic, cached, grant, defaultRef);
			return;
		}
		// A semantically valid Basic capture may exceed the encoded field bounds;
		// degrade to the established empty stale section instead of throwing here.
		PresentationSection projected = PresentationCodec.bounded(cached, Diagnostics.server());
		PresentationReceiptContent content = receipt(session, marker, basic, grant, inventoryTracked);
		// Old-cache replay may retain a selected Basic value after its annotation
		// was pruned. Do not promise that selection in the atomic initial until a
		// fresh capture restores the annotation; genuinely absent values still wait.
		if (content.kind() == PresentationReceiptContent.Kind.PROPERTIES) {
			for (PresentationPropertyRef ref : content.selectedRefs()) {
				if (basic.adapterId().equals(ref.adapterId()) && ref.resolve(projected) != null
					&& projected.annotations().get(ref) == null) {
					content = PresentationReceiptContent.suppressed();
					break;
				}
			}
		}
		@Nullable SentMarker prior = session.sent.get(marker.id().value());
		String deliveredOwner = prior == null ? ownerName : prior.ownerName;
		long metadataRevision = prior == null ? 0 : prior.metadataRevision;
		PresentationS2CPacket packet = PresentationS2CPacket.created(session.epoch, session.view,
			++session.revision, MarkerSnapshot.from(marker), deliveredOwner, defaultRef,
			wireContentGrant(session, marker, grant), content, projected);
		delivery.accept(packet);
		SentMarker sent = session.sent.computeIfAbsent(marker.id().value(), id -> new SentMarker(deliveredOwner));
		sent.sections.put(PresentationBasic.ID, projected);
		sent.deliveredView = session.view;
		sent.deliveredMetadataRevision = metadataRevision;
		completeInitial(session, marker, sent);
	}
	private static void sendInventoryInitial(Session session, ServerMarker marker, String ownerName, PresentationAdapter basic,
		PresentationSection cached, PresentationGrant grant, PresentationPropertyRef defaultRef) {
		if (session.recipient == null) return;
		UUID recipient = session.recipient;
		@Nullable ServerPlayer player = activeServer.getPlayerList().getPlayer(recipient);
		if (player == null || !initialCurrent(session, marker, player, session.view)) return;
		if (!(IPlatformNetworkService.INSTANCE instanceof InventoryCreationReceiptTransport.EncodedTransport transport)) {
			deferInitial(session, marker); return;
		}
		@Nullable SentMarker prior = session.sent.get(marker.id().value());
		String owner = prior == null ? ownerName : prior.ownerName;
		long metadataRevision = prior == null ? 0 : prior.metadataRevision;
		PresentationSection projected = cached;
		PresentationReceiptContent content = receipt(session, marker, basic, grant, true);
		if (content.kind() == PresentationReceiptContent.Kind.SUPPRESSED) InventoryServer.suppressCreation(marker.id(), recipient);
		// The staging wire bound is the exact session projection, not the
		// canonical grant: absent adapters/fields/child refs are filtered before
		// they can consume the rolling queue. Construction workspace stays
		// independently conservative.
		@Nullable nx.pingwheel.common.presentation.inventory.InventoryResourceKind tracked =
			InventoryServer.trackedKind(marker.id()).orElse(null);
		int grantBytes = projectedGrantSize(session, tracked, grant);
		// Each rebuild pays a new envelope/source opportunity. At most two attempts;
		// unrelated Basic revocation need not suppress still-authorized creation content.
		for (int attempt = 0; attempt < 2; attempt++) {
			int basicBytes;
			try { basicBytes = InventoryInitialPayload.basicBytes(projected); }
			catch (IllegalArgumentException oversized) {
				projected = InventoryInitialPayload.EMPTY_BASIC; basicBytes = InventoryInitialPayload.basicBytes(projected);
			}
			int bodyUpper = InventoryInitialPayload.bodyUpper(marker, owner, defaultRef,
				grantBytes, content, basicBytes);
			// Reentrant revocation also prunes the previously delivered Basic, never
			// unrelated optional sections. Its existing bytes bound that paid work.
			@Nullable PresentationSection retained = prior == null ? null : prior.sections.get(PresentationBasic.ID);
			int retainedBytes = 0;
			if (retained != null) {
				try { retainedBytes = InventoryInitialPayload.basicBytes(retained); }
				catch (IllegalArgumentException oversized) { retainedBytes = PresentationCodec.MAX_SECTION_BYTES + 5; }
			}
			long construction = InventoryInitialPayload.constructionWorkspace(basicBytes)
				+ (retained == null ? 0 : InventoryInitialPayload.constructionWorkspace(retainedBytes));
			long workspace = construction + 4096L + 8L * bodyUpper;
			boolean inventory = content.kind() == PresentationReceiptContent.Kind.INVENTORY;
			var source = inventory ? InventoryServer.reserveInitial(marker.id(), recipient, session.epoch, session.view, bodyUpper, workspace) : Optional.<InitialPublication>empty();
			var envelope = inventory ? Optional.<InitialEnvelope>empty()
				: InventoryServer.reserveInitialEnvelope(bodyUpper, workspace);
			if (inventory ? source.isEmpty() : envelope.isEmpty()) { deferInitial(session, marker); return; }
			@Nullable var sourceOwner = source.orElse(null);
			@Nullable var envelopeOwner = envelope.orElse(null);
			InitialDecision decision;
			String[] stage = {"construction"};
			try (@Nullable var sourceGrant = sourceOwner; @Nullable var envelopeGrant = envelopeOwner) {
				PresentationSection encodedBasic = projected;
				MarkerContentGrant wireGrant = wireContentGrant(session, tracked, grant);
				PresentationS2CPacket packet = InventoryInitialPayload.create(session.epoch, session.view, ++session.revision,
					marker, owner, defaultRef, wireGrant, content, projected, basicBytes);
				stage[0] = "settle";
				if (sourceGrant != null) sourceGrant.settle(packet.encodedCreatedBodyBytes(), construction + packet.createdEncodingWorkspace());
				else if (envelopeGrant != null) envelopeGrant.settle(packet.encodedCreatedBodyBytes(), construction + packet.createdEncodingWorkspace());
				stage[0] = "send";
				decision = InventoryCreationReceiptTransport.send(transport, packet, player, () -> {
					if (!initialCurrent(session, marker, player, packet.view())) return InitialDecision.SUPPRESSED;
					if (sourceGrant != null) {
						if (!initialReceiptAuthorized(session, marker, basic, grant)) return InitialDecision.SUPPRESSED;
						var checked = sourceGrant.beforeHandoff();
						if (checked != InitialDecision.READY) return checked;
						if (!initialCurrent(session, marker, player, packet.view()) || !initialReceiptAuthorized(session, marker, basic, grant))
							return InitialDecision.SUPPRESSED;
					}
					return initialBasicAuthorized(session, marker, basic, grant, encodedBasic) ? InitialDecision.READY : InitialDecision.DEFERRED;
				});
				if (decision == InitialDecision.DEFERRED && initialBasicAuthorized(session, marker, basic, grant, encodedBasic)) {
					deferInitial(session, marker); return;
				}
				if (decision == InitialDecision.READY) {
					if (!initialCurrent(session, marker, player, packet.view())) return;
					SentMarker sent = session.sent.computeIfAbsent(marker.id().value(), id -> new SentMarker(owner));
					sent.sections.put(PresentationBasic.ID, projected); sent.deliveredView = session.view;
					sent.deliveredMetadataRevision = metadataRevision;
					completeInitial(session, marker, sent);
					return;
				}
				// Pruning/rebuild planning still belongs to this admitted construction
				// workspace; actual next encoding must acquire a separate full grant.
				if (!initialCurrent(session, marker, player, packet.view())) return;
				Set<String> currentAllowed = projectionAllowed(session, marker, basic, grant);
				Predicate<PresentationPropertyRef> currentChild = ref -> !grant.childBlack().contains(ref);
				if (prior != null && retained != null) {
					PresentationSection pruned = pruneProjection(basic, retained, currentAllowed, currentChild);
					prior.sections.put(PresentationBasic.ID, pruned);
				}
				projected = pruneProjection(basic, projected, currentAllowed, currentChild);
			} catch (RuntimeException | LinkageError failure) {
				String failedStage = stage[0];
				Diagnostics.server().atNormal().rateLimited(INITIAL_PUBLICATION).report(Level.WARN,
					"presentation/initial-publication-failed", "baseline-retry",
					"The initial presentation payload for a marker could not be published, so the recipient's initial delivery is deferred for retry.",
					() -> "marker=" + marker.id().value() + " recipient=" + session.recipient
						+ " epoch=" + session.epoch + " view=" + session.view + " revision=" + session.revision
						+ " stage=" + failedStage, failure);
				deferInitial(session, marker);
				return;
			}
			if (!initialCurrent(session, marker, player, session.view)) return;
			if (decision == InitialDecision.SUPPRESSED) {
				content = PresentationReceiptContent.suppressed();
				InventoryServer.suppressCreation(marker.id(), recipient);
			}
		}
		deferInitial(session, marker);
	}
	/** Checks every encoded field/annotation without encoding or widening the retained projection. */
	private static boolean initialBasicAuthorized(Session session, ServerMarker marker, PresentationAdapter basic,
		PresentationGrant grant, PresentationSection projected) {
		Set<String> allowed = projectionAllowed(session, marker, basic, grant);
		if (!allowed.containsAll(projected.fields().keySet())) return false;
		Predicate<PresentationPropertyRef> child = ref -> !grant.childBlack().contains(ref);
		return projected.annotations().keySet().stream().allMatch(ref -> allowed.contains(ref.fieldId()) && child.test(ref));
	}
	private static boolean initialCurrent(Session session, ServerMarker marker, ServerPlayer player, long view) {
		if (activeServer == null || activeServer.getPlayerList().getPlayer(player.getUUID()) != player
			|| !InventoryServer.initialAudienceActive(marker.id(), player.getUUID())) return false;
		return activeServer != null && SESSIONS.get(player.getUUID()) == session && session.ready && session.view == view
			&& marker.recipients().contains(player.getUUID()) && marker.expiresAtTick() > activeServer.getTickCount();
	}
	private static boolean initialReceiptAuthorized(Session session, ServerMarker marker, PresentationAdapter basic,
		PresentationGrant grant) {
		return receipt(session, marker, basic, grant, true).kind() == PresentationReceiptContent.Kind.INVENTORY;
	}
	private static void completeInitial(Session session, ServerMarker marker, SentMarker sent) {
		if (sent.deliveredMetadataRevision != sent.metadataRevision) deferInitial(session, marker);
		// Only canonical inspection clears the earliest failed cursor: a direct
		// success here must not forget another failure later in the running pass.
	}
	private static void deferInitial(Session session, ServerMarker marker) {
		long id = marker.id().value();
		if (!session.baselinePending) {
			session.baselineAfter = id - 1; session.baselineHighWater = id;
			session.blockedInitial = id; session.baselinePending = true;
		} else if (id > session.baselineAfter && id <= session.baselineHighWater) {
			session.blockedInitial = session.blockedInitial < 0 ? id : Math.min(session.blockedInitial, id);
		} else {
			// Freeze this pass's cursor and endpoint. Arrivals/behind-cursor refreshes
			// merge into one next-pass range instead of indefinitely postponing old work.
			session.nextInitial = session.nextInitial < 0 ? id : Math.min(session.nextInitial, id);
			session.nextInitialHighWater = Math.max(session.nextInitialHighWater, id);
		}
	}

	/**
	 * Per-recipient receipt projection from the marker's frozen grant: accepted
	 * schema/kind and the grant gate every explicit selection and the target
	 * name; the tracked inventory sidecar kind must itself be frozen-allowed.
	 * Current resource/handoff decisions still gate the inventory snapshot.
	 */
	private static PresentationReceiptContent receipt(Session session, ServerMarker marker,
		PresentationAdapter basic, PresentationGrant grant, boolean inventoryTracked) {
		String targetType = marker.targetType().id();
		boolean nameAuthorized = receiptFieldAuthorized(session, basic,
			PresentationPropertyRef.root(basic.adapterId(), PresentationBasic.NAME), grant);
		boolean inventoryAuthorized = inventoryTracked
			&& Objects.equals(session.schemas.get(InventoryPresentation.ADAPTER_ID), InventoryPresentation.SCHEMA)
			&& InventoryServer.trackedKind(marker.id()).map(kind -> grant.allowsField(InventoryPresentation.ADAPTER_ID, kind.fieldId())
				&& session.manifest.getOrDefault(InventoryPresentation.ADAPTER_ID, List.of()).stream()
					.anyMatch(field -> field.id().equals(kind.fieldId())
						&& InventoryPresentation.INSTANCE.fields().stream().anyMatch(local -> local.id().equals(field.id()) && local.kind() == field.kind())))
				.orElse(false)
			&& (session.recipient == null || InventoryServer.creationDecision(marker.id(), session.recipient, session.epoch, session.view)
				== InitialDecision.READY);
		return PresentationReceiptProjector.project(marker.properties(), inventoryTracked,
			InventoryServer.creationSnapshot(marker.id()).orElse(null), inventoryAuthorized,
			nameAuthorized,
			ref -> {
				PresentationAdapter adapter = registry.get(ref.adapterId());
				return adapter != null && receiptFieldAuthorized(session, adapter, ref, grant);
			});
	}

	/**
	 * Accepted schema/kind and the exact frozen grant must both admit the
	 * reference. A later current policy is not consulted.
	 */
	private static boolean receiptFieldAuthorized(Session session, PresentationAdapter adapter,
		PresentationPropertyRef ref, PresentationGrant grant) {
		if (ref == null || !Objects.equals(session.schemas.get(adapter.adapterId()), adapter.schema())) return false;
		PresentationGrant.AdapterGrant frozen = grant.adapters().get(adapter.adapterId());
		if (frozen == null || frozen.schema() != adapter.schema()) return false;
		List<PresentationField> advertised = session.manifest.get(adapter.adapterId());
		PresentationField local = null;
		for (PresentationField field : adapter.fields()) if (field.id().equals(ref.fieldId())) { local = field; break; }
		if (local == null || advertised == null) return false;
		PresentationField.Kind requiredKind = local.kind();
		boolean compatible = advertised.stream().anyMatch(field ->
			field.id().equals(ref.fieldId()) && field.kind() == requiredKind);
		if (!compatible || !grant.allowsRef(ref)) return false;
		return true;
	}

	private static void publish(ServerPlayer player, Session session, Lease lease) {
		SentMarker marker = session.sent.get(lease.marker.id().value());
		Map<String, PresentationSection> sent = marker == null ? null : marker.sections;
		if (sent == null || marker.deliveredView != session.view) return;
		Map<String, PresentationSection> beforePruning = new HashMap<>(sent);
		pruneKnown(session, lease.marker, registry::get);
		for (PresentationAdapter adapter : registry.sectionAdapters()) {
			if (!session.schemas.containsKey(adapter.adapterId())) continue;
			PresentationSection projected = project(player, session, adapter, lease);
			Source source = lease.sources.get(adapter.adapterId());
			if (!sent.containsKey(adapter.adapterId()) && (source == null || source.observation == Source.Observation.NEVER)) continue;
			if (projected.equals(beforePruning.get(adapter.adapterId()))) continue;
			sendProjectedSection(player, session, lease.marker.id(), adapter, projected, sent);
		}
	}

	private static void sendProjectedSection(ServerPlayer player, Session session, MarkerId markerId,
		PresentationAdapter adapter, PresentationSection projected, Map<String, PresentationSection> sent) {
		sendProjectedSection(session, markerId, adapter, projected, sent, packet -> send(player, packet));
	}
	static void sendProjectedSection(Session session, MarkerId markerId, PresentationAdapter adapter,
		PresentationSection projected, Map<String, PresentationSection> sent,
		java.util.function.Consumer<PresentationS2CPacket> delivery) {
		String stage = "section-construction";
		try {
			PresentationS2CPacket packet = PresentationS2CPacket.section(session.epoch, session.view,
				++session.revision, markerId, projected);
			stage = "transport";
			delivery.accept(packet);
			stage = "sent-state";
			sent.put(adapter.adapterId(), projected);
		} catch (RuntimeException oversized) {
			String failedStage = stage;
			Diagnostics.server().atNormal().rateLimited(SEND_SECTION).report(Level.WARN, "presentation/send-section", "empty-stale-fallback",
				"A presentation section could not be constructed, delivered, or recorded as sent, so an empty stale section was attempted instead.",
				() -> "adapter=" + adapter.adapterId() + " stage=" + failedStage + " marker=" + markerId + " epoch=" + session.epoch
					+ " view=" + session.view + " revision=" + session.revision, oversized);
			PresentationSection empty = new PresentationSection(adapter.adapterId(), adapter.schema(), Map.of(), true);
			delivery.accept(PresentationS2CPacket.section(session.epoch, session.view,
				++session.revision, markerId, empty));
			sent.put(adapter.adapterId(), empty);
		}
	}

	public static void removed(ServerPlayer player, MarkerId id, MarkerRemovalReason reason) {
		Session session = SESSIONS.get(player.getUUID());
		if (session == null || !session.ready) return;
		send(player, PresentationS2CPacket.removed(session.epoch, session.view, id, reason));
		session.sent.remove(id.value());
	}
	public static void forget(MarkerId id) { LEASES.remove(id.value()); }
	public static void disconnect(UUID player) {
		SESSIONS.remove(player);
		if (previews != null) previews.disconnect(player);
	}

	/**
	 * Fresh server permission/policy and the exact child deny fence intersected
	 * with the already-advertised SECTION view.
	 */
	public static Optional<PresentationPreviewAccess> previewAccess(UUID playerId, String targetTypeId) {
		Session session = SESSIONS.get(playerId);
		ServerPlayer player = activeServer == null ? null : activeServer.getPlayerList().getPlayer(playerId);
		if (player == null) return Optional.empty();
		return previewAccess(session, registry, targetTypeId,
			adapter -> allowed(player, session, adapter, targetTypeId),
			effectiveChildBlack(session, settings(), targetTypeId));
	}
	static Optional<PresentationPreviewAccess> previewAccess(Session session, PresentationRegistry adapters,
		String targetTypeId, Function<PresentationAdapter, Set<String>> freshAuthorization) {
		return previewAccess(session, adapters, targetTypeId, freshAuthorization,
			session == null ? Set.of() : Set.copyOf(session.childBlack.getOrDefault(targetTypeId, List.of())));
	}
	static Optional<PresentationPreviewAccess> previewAccess(Session session, PresentationRegistry adapters,
		String targetTypeId, Function<PresentationAdapter, Set<String>> freshAuthorization,
		Set<PresentationPropertyRef> childBlack) {
		if (session == null || !session.ready || !PresentationSettings.isKnownTargetType(targetTypeId)) return Optional.empty();
		Map<String, PresentationPreviewAccess.Adapter> result = new LinkedHashMap<>();
		for (PresentationAdapter adapter : adapters.sectionAdapters()) {
			if (!Objects.equals(session.schemas.get(adapter.adapterId()), adapter.schema())) continue;
			Set<String> advertised = session.mask.getOrDefault(targetTypeId, Map.of()).getOrDefault(adapter.adapterId(), Set.of());
			if (advertised.isEmpty()) continue;
			Map<String, PresentationField> fields = new LinkedHashMap<>();
			Set<String> fresh = freshAuthorization.apply(adapter);
			for (PresentationField field : session.manifest.getOrDefault(adapter.adapterId(), List.of())) {
				if (advertised.contains(field.id()) && fresh.contains(field.id()) && adapter.fields().stream().anyMatch(local ->
					local.id().equals(field.id()) && local.kind() == field.kind())) fields.put(field.id(), field);
			}
			if (!fields.isEmpty()) result.put(adapter.adapterId(), new PresentationPreviewAccess.Adapter(adapter.schema(), fields));
		}
		return Optional.of(new PresentationPreviewAccess(session.epoch, session.view, targetTypeId, result,
			childBlack == null ? Set.of() : childBlack));
	}
	static PresentationAdapter previewAdapter(String id) { return registry.get(id); }
	static PresentationSettings previewSettings() { return settings(); }

	/** Dedicated delivery shares the presentation fence, but never widens the SECTION mask. */
	public record InventoryPolicy(long epoch, long view, Set<String> types, Set<String> fluidTypes, long revision) {
		public InventoryPolicy(long epoch, long view, Set<String> types) { this(epoch, view, types, Set.of(), 0); }
		public InventoryPolicy(long epoch, long view, Set<String> types, Set<String> fluidTypes) {
			this(epoch, view, types, fluidTypes, 0);
		}
		public InventoryPolicy {
			types = Set.copyOf(types);
			fluidTypes = Set.copyOf(fluidTypes);
			if (revision < 0) throw new IllegalArgumentException("inventory hint revision");
		}
		public Set<String> types(nx.pingwheel.common.presentation.inventory.InventoryResourceKind kind) {
			return kind == nx.pingwheel.common.presentation.inventory.InventoryResourceKind.ITEM ? types : fluidTypes;
		}
	}
	/**
	 * Cached future-input hint. Only an explicit demand, configuration change or
	 * provider replacement input invalidates it; a normal tick reuses it.
	 */
	public static Optional<InventoryPolicy> inventoryPolicy(UUID playerId) {
		Session session = SESSIONS.get(playerId);
		ServerPlayer player = activeServer == null ? null : activeServer.getPlayerList().getPlayer(playerId);
		if (session == null || !session.ready || player == null) return Optional.empty();
		syncInventoryHintInputs();
		if (inventoryHintStale(session)) refreshInventoryHint(player, session);
		return Optional.of(new InventoryPolicy(session.epoch, session.view,
			session.inventoryTypes, session.fluidTypes, session.inventoryHintGeneration));
	}

	/** Explicit HELLO/demand refresh; this is one full type pass, never an authority grant. */
	public static Optional<InventoryPolicy> refreshInventoryPolicy(UUID playerId) {
		Session session = SESSIONS.get(playerId);
		ServerPlayer player = activeServer == null ? null : activeServer.getPlayerList().getPlayer(playerId);
		if (session == null || !session.ready || player == null) return Optional.empty();
		refreshInventoryHint(player, session);
		return Optional.of(new InventoryPolicy(session.epoch, session.view,
			session.inventoryTypes, session.fluidTypes, session.inventoryHintGeneration));
	}

	/**
	 * Folds one fresh OPEN freeze's already-authorized actual-type lane bits
	 * into the cached hint. It performs no permission callback and never grants
	 * a Preview lane; an unchanged set keeps the existing generations.
	 */
	public static void adoptInventoryPolicyLanes(UUID playerId, String targetTypeId, Set<InventoryResourceKind> lanes) {
		adoptInventoryPolicyLanes(playerId, targetTypeId, lanes, inventoryHintToken(playerId));
	}

	/**
	 * Folds a fresh OPEN freeze only when no explicit hint input changed after
	 * that freeze. A callback-time provider replacement therefore discards the
	 * old lanes instead of overwriting the newly refreshed hint.
	 */
	public static void adoptInventoryPolicyLanes(UUID playerId, String targetTypeId, Set<InventoryResourceKind> lanes,
		@Nullable InventoryHintToken token) {
		Session session = SESSIONS.get(playerId);
		ServerPlayer player = activeServer == null ? null : activeServer.getPlayerList().getPlayer(playerId);
		if (session == null || !session.ready || player == null || !PresentationSettings.isKnownTargetType(targetTypeId)) return;
		syncInventoryHintInputs();
		if (!currentHintToken(playerId, session, token)) return;
		Set<String> items = new LinkedHashSet<>(session.inventoryTypes);
		Set<String> fluids = new LinkedHashSet<>(session.fluidTypes);
		boolean item = lanes.contains(InventoryResourceKind.ITEM);
		boolean fluid = lanes.contains(InventoryResourceKind.FLUID);
		boolean changed = item ? items.add(targetTypeId) : items.remove(targetTypeId);
		changed |= fluid ? fluids.add(targetTypeId) : fluids.remove(targetTypeId);
		if (!changed) return;
		session.inventoryTypes = Set.copyOf(items);
		session.fluidTypes = Set.copyOf(fluids);
		session.inventoryHintView = session.view;
		session.inventoryHintGeneration = ++inventoryHintSequence;
	}

	/**
	 * Folds one already-frozen successful create's actual lane into the hint.
	 * This is a result of fresh create authority, never a permission recheck.
	 */
	public static void adoptInventoryPolicyLane(UUID playerId, String targetTypeId, InventoryResourceKind kind, boolean allowed) {
		adoptInventoryPolicyLane(playerId, targetTypeId, kind, allowed, inventoryHintToken(playerId));
	}

	public static void adoptInventoryPolicyLane(UUID playerId, String targetTypeId, InventoryResourceKind kind,
		boolean allowed, @Nullable InventoryHintToken token) {
		Session session = SESSIONS.get(playerId);
		ServerPlayer player = activeServer == null ? null : activeServer.getPlayerList().getPlayer(playerId);
		if (session == null || !session.ready || player == null || !PresentationSettings.isKnownTargetType(targetTypeId)) return;
		syncInventoryHintInputs();
		if (!currentHintToken(playerId, session, token)) return;
		Set<String> next = new LinkedHashSet<>(kind == InventoryResourceKind.ITEM ? session.inventoryTypes : session.fluidTypes);
		boolean changed = allowed ? next.add(targetTypeId) : next.remove(targetTypeId);
		if (!changed) return;
		if (kind == InventoryResourceKind.ITEM) session.inventoryTypes = Set.copyOf(next);
		else session.fluidTypes = Set.copyOf(next);
		session.inventoryHintView = session.view;
		session.inventoryHintGeneration = ++inventoryHintSequence;
	}

	private static boolean currentHintToken(UUID playerId, Session session, @Nullable InventoryHintToken token) {
		return token != null && playerId != null && playerId.equals(token.owner()) && token.sessionEpoch() != 0
			&& token.sessionEpoch() == session.epoch && token.sessionView() == session.view
			&& token.hintGeneration() == session.inventoryHintGeneration
			&& token.revision() == inventoryHintRevision
			&& token.providerRevision() == PresentationAuthorization.providerRevision()
			&& !inventoryHintStale(session);
	}

	private static boolean inventoryHintStale(Session session) {
		return session.inventoryHintRevision != inventoryHintRevision
			|| session.inventoryHintGeneration != 0 && session.inventoryHintView != session.view;
	}

	private static void syncInventoryHintInputs() {
		long provider = PresentationAuthorization.providerRevision();
		if (provider != inventoryHintProviderRevision) {
			inventoryHintProviderRevision = provider;
			inventoryHintRevision++;
		}
	}

	/**
	 * One pass over five target types evaluates both Inventory fields together.
	 * The snapshot is installed only after the pass completes; a reentrant call
	 * or a changed explicit input never observes a partial set.
	 */
	private static void refreshInventoryHint(ServerPlayer player, Session session) {
		if (session.inventoryHintComputing) return;
		session.inventoryHintComputing = true;
		try {
			syncInventoryHintInputs();
			long expectedRevision = inventoryHintRevision;
			PresentationSettings currentSettings = settings();
			Set<String> items = new LinkedHashSet<>();
			Set<String> fluids = new LinkedHashSet<>();
			if (Objects.equals(session.schemas.get(InventoryPresentation.ADAPTER_ID), InventoryPresentation.SCHEMA)) {
				int level = permissionLevel(player);
				UUID recipient = player.getUUID();
				for (String type : PresentationSettings.TARGET_TYPE_IDS) {
					Set<String> fields = InventoryPresentation.allowed(currentSettings, recipient, level, type);
					if (fields.contains(InventoryPresentation.ITEMS)) items.add(type);
					if (fields.contains(InventoryPresentation.FLUIDS)) fluids.add(type);
				}
			}
			syncInventoryHintInputs();
			if (currentSettings != settings() || expectedRevision != inventoryHintRevision) return;
			session.inventoryTypes = Set.copyOf(items);
			session.fluidTypes = Set.copyOf(fluids);
			session.inventoryHintRevision = inventoryHintRevision;
			session.inventoryHintView = session.view;
			session.inventoryHintGeneration = ++inventoryHintSequence;
		} finally {
			session.inventoryHintComputing = false;
		}
	}

	public static boolean inventoryKnows(UUID player, MarkerId marker) {
		Session session = SESSIONS.get(player);
		return inventoryKnows(session, marker);
	}
	static boolean inventoryKnows(Session session, MarkerId marker) {
		SentMarker sent = session == null ? null : session.sent.get(marker.value());
		return session != null && session.ready && sent != null && sent.deliveredView == session.view;
	}
	public static void winner(ServerPlayer player, TargetKey key, Optional<MarkerId> winner) {
		Session session = SESSIONS.get(player.getUUID());
		if (session != null && session.ready) send(player, PresentationS2CPacket.winner(session.epoch, session.view, key, winner));
	}
	public static void rejected(ServerPlayer player, long request, MarkerRequestKind kind, MarkerRejectReason reason) {
		Session session = SESSIONS.get(player.getUUID());
		if (session != null && session.ready) send(player, PresentationS2CPacket.rejected(session.epoch, session.view, request, kind, reason));
	}
	private static void send(ServerPlayer player, PresentationS2CPacket packet) { IPlatformNetworkService.INSTANCE.sendToClient(packet, player); }
	private static PresentationSettings settings() { return ServerConfig.HANDLER.getConfig().getPresentation(); }

	public static MarkerCreationService.AdmissionResult admit(MinecraftServer server, ServerPlayer owner,
		Target committed, String targetTypeId, List<UUID> audience, List<PresentationPropertyIntent> intents) {
		activate(server);
		Session session = SESSIONS.get(owner.getUUID());
		if (session == null || !session.ready || settings().scanBudget() == 0)
			return MarkerCreationService.AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST);
		Map<String, Set<String>> allowed = mask(owner, session).getOrDefault(targetTypeId, Map.of());
		// Create authorization uses the latest server-owned policy and permission
		// set. The advertised RESET mask and child map are preview inputs only and
		// cannot defer an otherwise authorized successful create.
		Set<PresentationPropertyRef> deniedChildren = Set.copyOf(settings().policyFor(targetTypeId).childBlack());
		// Reject forged/revoked references before world lookup or external source observation.
		if (intents == null || intents.stream().anyMatch(intent -> intent == null
			|| deniedChildren.contains(intent.ref())
			|| !allowed.getOrDefault(intent.ref().adapterId(), Set.of()).contains(intent.ref().fieldId())))
			return MarkerCreationService.AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST);
		Set<String> initialBasic = new LinkedHashSet<>();
		PresentationAdapter basicAdapter = registry.get(PresentationBasic.ID);
		for (UUID id : audience) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			Session viewer = SESSIONS.get(id);
			if (player != null && viewer != null && viewer.ready)
				initialBasic.addAll(allowed(player, viewer, basicAdapter, targetTypeId));
		}
		ServerLevel level = level(server, committed);
		if (level == null) return MarkerCreationService.AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST);
		ServerPropertyAdmission.Context context;
		BlockState state = null;
		Entity entity = null;
		boolean externalNameOnly = false;
		if (committed instanceof Target.EntityTarget target) {
			var lookup = MinecraftServerEntityLookup.find(level, target.locator());
			if (!lookup.accepted()) return MarkerCreationService.AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST);
			entity = lookup.entity();
			if (entity instanceof ItemEntity item) {
				ItemStack stack = item.getItem();
				context = new ServerPropertyAdmission.Context(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
					BuiltInRegistries.ITEM.wrapAsHolder(stack.getItem()).tags().map(tag -> tag.location().toString())
						.collect(java.util.stream.Collectors.toSet()));
			} else context = new ServerPropertyAdmission.Context(
				BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(),
				BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(entity.getType()).tags()
					.map(tag -> tag.location().toString()).collect(java.util.stream.Collectors.toSet()));
		} else if (committed instanceof Target.BlockTarget block) {
			BlockPos pos = new BlockPos(block.x(), block.y(), block.z());
			if (!level.hasChunkAt(pos)) return MarkerCreationService.AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST);
			state = level.getBlockState(pos);
			if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(block.blockRegistryId()))
				return MarkerCreationService.AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST);
			context = blockContext(state);
		} else if (committed instanceof Target.ExternalBlockTarget external) {
			ExternalAdmissionObservation observation = observeExternalAdmission(intents,
				() -> ExternalBlockServerProviders.registry().observeBlock(server, level, external));
			if (observation == null)
				return MarkerCreationService.AdmissionResult.rejected(MarkerRejectReason.INVALID_REQUEST);
			state = observation.state();
			externalNameOnly = observation.nameOnly();
			context = state == null ? null : blockContext(state);
		} else context = new ServerPropertyAdmission.Context("", Set.of());
		BlockState observedState = state;
		Entity observedEntity = entity;
		Set<String> basicDemand = admissionBasicDemand(initialBasic, externalNameOnly);
		return ServerPropertyAdmission.admit(intents, registry, allowed,
			Map.of(PresentationBasic.ID, basicDemand), settings().scanBudget(), context,
			committed instanceof Target.LocationTarget || externalNameOnly ? null : PresentationBasic.ID,
			committed instanceof Target.LocationTarget || externalNameOnly ? 0 : 1,
			(adapter, demand, budget) -> {
				if (adapter.adapterId().equals(PresentationBasic.ID)) {
					if (observedEntity != null) return basicEntity(demand, observedEntity,
						component -> TargetNameJsonCodec.encode(component, server.registryAccess()).value());
					if (committed instanceof Target.ExternalBlockTarget external) {
						ExternalNameObservation names = null;
						if (demand.contains(PresentationBasic.NAME) || demand.contains(PresentationBasic.CUSTOM_NAME))
							names = externalName(ExternalBlockServerProviders.registry().resolveName(level, external),
								server.registryAccess(), null, demand);
						return assembleExternalBasic(demand, observedState, names);
					}
					if (committed instanceof Target.BlockTarget block && observedState != null)
						return basicBlock(server, level, block, observedState, demand);
					return committed instanceof Target.LocationTarget && demand.contains(PresentationBasic.NAME)
						? new PresentationSection(PresentationBasic.ID, adapter.schema(), Map.of(PresentationBasic.NAME,
							new PresentationValue.Text(TargetNameJsonCodec.encode(TargetNameComposer.here(), server.registryAccess()).value())), false)
						: null;
				}
				int allowance = budget.remaining();
				PresentationAdapter.CaptureBudget limited = new PresentationAdapter.CaptureBudget(allowance);
				PresentationSection section = adapter.collect(detached(committed), demand, limited);
				for (int i = allowance - limited.remaining(); i > 0; i--) budget.scan();
				return section;
			},
			ref -> !deniedChildren.contains(ref));
	}

	record ExternalAdmissionObservation(BlockState state, boolean nameOnly) {}

	/**
	 * Name-only external admission skips every non-name Basic field. A custom
	 * name is a name observation too: it is admitted without forcing the
	 * composed {@code minecraft:target.name} into the same demand.
	 */
	static Set<String> admissionBasicDemand(Set<String> allowed, boolean externalNameOnly) {
		if (!externalNameOnly) return Set.copyOf(allowed);
		Set<String> names = new LinkedHashSet<>();
		if (allowed.contains(PresentationBasic.NAME)) names.add(PresentationBasic.NAME);
		if (allowed.contains(PresentationBasic.CUSTOM_NAME)) names.add(PresentationBasic.CUSTOM_NAME);
		return Set.copyOf(names);
	}

	private static boolean externalNameOnly(List<PresentationPropertyIntent> intents) {
		return intents != null && !intents.isEmpty() && intents.stream().allMatch(intent ->
			intent != null && intent.pingTypeId() == null && intent.ref().isRoot()
				&& intent.ref().adapterId().equals(PresentationBasic.ID)
				&& (intent.ref().fieldId().equals(PresentationBasic.NAME)
					|| intent.ref().fieldId().equals(PresentationBasic.CUSTOM_NAME)));
	}

	static ExternalAdmissionObservation observeExternalAdmission(List<PresentationPropertyIntent> intents,
		Supplier<ExternalBlockServerProvider.ObservationResult> observe) {
		if (externalNameOnly(intents)) return new ExternalAdmissionObservation(null, true);
		ExternalBlockServerProvider.ObservationResult result = observe.get();
		return result instanceof ExternalBlockServerProvider.ObservationResult.Available available
			? new ExternalAdmissionObservation(available.observation().state(), false) : null;
	}

	/**
	 * One provider name observation: the composed display name and the plain
	 * custom-name text, both derived from the same provider resolution so a
	 * custom-name demand never triggers a second provider read. Either part may
	 * be absent.
	 */
	record ExternalNameObservation(TargetNameJson composedName, String customName) {}

	/**
	 * Derives both Basic name fields from one provider resolution.
	 * {@code nameFallback} is used only when the provider has no name: the
	 * committed sampling route keeps its established UNKNOWN fallback, while
	 * admission and candidate preview stay absent. A missing or empty custom
	 * name stays absent and is never replaced by the vanilla or base name.
	 */
	static ExternalNameObservation externalName(
		Optional<ExternalBlockServerProvider.ExternalBlockName> observed,
		HolderLookup.Provider registries, TargetNameJson nameFallback, Set<String> demand) {
		TargetNameJson composed = demand.contains(PresentationBasic.NAME) ? nameFallback : null;
		if (observed.isEmpty()) return new ExternalNameObservation(composed, null);
		ExternalBlockServerProvider.ExternalBlockName name = observed.orElseThrow();
		String custom = demand.contains(PresentationBasic.CUSTOM_NAME) ? name.customName()
			.map(component -> TargetNameComposer.plainText(component, PresentationLimits.MAX_TEXT_BYTES))
			.filter(text -> !text.isEmpty())
			.orElse(null) : null;
		if (demand.contains(PresentationBasic.NAME)) composed = availableExternalName(observed, registries);
		return new ExternalNameObservation(composed, custom);
	}

	public static TargetNameJson availableExternalName(
		Optional<ExternalBlockServerProvider.ExternalBlockName> name, HolderLookup.Provider registries) {
		return MinecraftTargetNameResolver.availableExternalComponent(name)
			.map(component -> TargetNameJsonCodec.encode(component, registries))
			.orElse(null);
	}

	private static ServerLevel level(MinecraftServer server, Target target) {
		ResourceLocation dimension = ResourceLocation.tryParse(target.dimensionId());
		return dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
	}

	private static ServerPropertyAdmission.Context blockContext(BlockState state) {
		return new ServerPropertyAdmission.Context(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
			BuiltInRegistries.BLOCK.wrapAsHolder(state.getBlock()).tags().map(tag -> tag.location().toString())
				.collect(java.util.stream.Collectors.toSet()));
	}

	private static PresentationSection basicBlock(MinecraftServer server, ServerLevel level,
		Target.BlockTarget block, BlockState state, Set<String> demand) {
		return basicBlock(demand, state,
			() -> level.getBlockEntity(new BlockPos(block.x(), block.y(), block.z())),
			component -> TargetNameJsonCodec.encode(component, server.registryAccess()).value());
	}

	/** World-free block assembly; the block-entity getter is reached only for demanded names. */
	static PresentationSection basicBlock(Set<String> demand, BlockState state, Supplier<?> blockEntity,
		Function<Component, String> encodeName) {
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		if (demand.contains(PresentationBasic.BLOCK_STATE))
			put(fields, demand, PresentationBasic.BLOCK_STATE, blockState(state));
		if (demand.contains(PresentationBasic.NAME) || demand.contains(PresentationBasic.CUSTOM_NAME)) {
			// The block entity's custom name is read once and feeds both the composed
			// name and the separate plain custom-name field. A recoverable read failure
			// omits only the dependent name fields.
			@Nullable Component custom = null;
			boolean customNameReadable = true;
			try {
				Object observed = blockEntity.get();
				custom = observed instanceof Nameable named && named.hasCustomName() ? named.getCustomName() : null;
			} catch (RuntimeException | LinkageError unavailable) {
				Diagnostics.server().atDetailed().rateLimited(BLOCK_NAME).warn("presentation/basic-block-name-read", "name-unavailable", unavailable,
					() -> "Reading the block entity custom name failed, so the dependent name fields are omitted; demand=" + demand);
				customNameReadable = false;
			}
			if (customNameReadable) {
				if (demand.contains(PresentationBasic.NAME)) {
					@Nullable Component name = composeName(custom, state.getBlock().getName());
					if (name != null) {
						try {
							put(fields, demand, PresentationBasic.NAME,
								new PresentationValue.Text(encodeName.apply(name)));
						} catch (RuntimeException | LinkageError unavailable) {
							Diagnostics.server().atDetailed().rateLimited(BLOCK_ENCODE).warn("presentation/basic-name-encode", "block-name-unavailable", unavailable,
								() -> "Encoding the composed block name failed, so only the name field is omitted while an independent custom name stays fresh; demand=" + demand);
							// NAME only; an independently captured plain custom name stays fresh.
						}
					}
				}
				if (demand.contains(PresentationBasic.CUSTOM_NAME)) putCustomName(fields, demand, custom);
			}
		}
		return new PresentationSection(PresentationBasic.ID, 1, fields, false);
	}

	private static PresentationSection basic(MinecraftServer server, ServerMarker marker, Set<String> demand) {
		return basic(server, marker.owner(), marker.target(), demand);
	}
	/** Shared one-shot Basic reader; preview never needs or allocates a marker/lease. */
	static PresentationSection basic(MinecraftServer server, UUID owner, Target target, Set<String> demand) {
		ResourceLocation dimension = ResourceLocation.tryParse(target.dimensionId());
		if (dimension == null) return null;
		ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
		if (level == null) return null;
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		Component name = null;
		if (target instanceof Target.EntityTarget entityTarget) {
			var lookup = MinecraftServerEntityLookup.find(level, entityTarget.locator());
			if (!lookup.accepted()) return null;
			return basicEntity(demand, lookup.entity(),
				component -> TargetNameJsonCodec.encode(component, server.registryAccess()).value());
		} else if (target instanceof Target.BlockTarget block) {
			BlockPos pos = new BlockPos(block.x(), block.y(), block.z());
			if (!level.hasChunkAt(pos)) return null;
			var state = level.getBlockState(pos);
			if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(block.blockRegistryId())) return null;
			return basicBlock(server, level, block, state, demand);
		} else if (target instanceof Target.ExternalBlockTarget external) {
			// One provider resolution feeds both name fields; the committed sampling
			// route keeps the established UNKNOWN fallback for an unavailable name.
			return basicExternal(demand,
				() -> ExternalBlockServerProviders.registry().observeBlock(server, level, external),
				() -> committedExternalName(server, owner, external, demand));
		} else if (target instanceof Target.LocationTarget) {
			if (demand.contains(PresentationBasic.NAME)) name = TargetNameComposer.here();
		} else if (demand.contains(PresentationBasic.NAME)) {
			TargetNameJson resolved = new MinecraftTargetNameResolver(server).resolveName(owner, target);
			put(fields, demand, PresentationBasic.NAME, new PresentationValue.Text(resolved.value()));
		}
		if (name != null) {
			TargetNameJson json = TargetNameJsonCodec.encode(name, server.registryAccess());
			put(fields, demand, PresentationBasic.NAME, new PresentationValue.Text(json.value()));
		}
		return new PresentationSection(PresentationBasic.ID, 1, fields, false);
	}

	/** Preserve the existing composed-name requester/dimension authority and fail-safe fallback. */
	private static ExternalNameObservation committedExternalName(MinecraftServer server, UUID owner,
		Target.ExternalBlockTarget target, Set<String> demand) {
		try {
			ServerPlayer player = server.getPlayerList().getPlayer(owner);
			if (player != null && target.dimensionId().equals(player.serverLevel().dimension().location().toString()))
				return externalName(ExternalBlockServerProviders.registry().resolveName(player.serverLevel(), target),
					server.registryAccess(), TargetNameJsonCodec.UNKNOWN, demand);
		} catch (RuntimeException unavailable) {
			Diagnostics.server().atDetailed().rateLimited(EXTERNAL_NAME).warn("presentation/basic-external-name", "unknown-name", unavailable,
				() -> "Resolving the external block name failed, so the existing unknown-name fallback is kept; target=" + target);
			// A failed source must not synthesize custom text or change the existing NAME fallback.
		}
		return new ExternalNameObservation(demand.contains(PresentationBasic.NAME) ? TargetNameJsonCodec.UNKNOWN : null, null);
	}

	static PresentationSection basicExternal(Set<String> demand,
		java.util.function.Supplier<ExternalBlockServerProvider.ObservationResult> observe,
		java.util.function.Supplier<ExternalNameObservation> resolveName) {
		BlockState state = null;
		if (demand.contains(PresentationBasic.BLOCK_STATE)) {
			ExternalBlockServerProvider.ObservationResult result = observe.get();
			if (!(result instanceof ExternalBlockServerProvider.ObservationResult.Available available)) return null;
			state = available.observation().state();
		}
		ExternalNameObservation names = (demand.contains(PresentationBasic.NAME)
			|| demand.contains(PresentationBasic.CUSTOM_NAME)) && resolveName != null ? resolveName.get() : null;
		return assembleExternalBasic(demand, state, names);
	}

	/**
	 * Preview-only Basic assembly for an uncommitted external candidate observed
	 * through its resolved safe read source. The committed observe route above is
	 * deliberately not reused because it requires an active provider reference.
	 * The caller supplies the already-admitted physical state and the lazy
	 * provider name resolution; both remain detached from marker state. Both name
	 * fields use the same observation, independently gated by authorized demand.
	 */
	static PresentationSection basicPreview(BlockReadSource source, Target target, BlockState state,
		Set<String> demand, Supplier<ExternalNameObservation> resolveName) {
		if (source == null || !(target instanceof Target.ExternalBlockTarget external) || !external.isCandidate()
			|| !(source.target() instanceof Target.ExternalBlockTarget bound)
			|| !MinecraftBlockReadSources.sameReadBinding(bound, external)) return null;
		if (demand.contains(PresentationBasic.BLOCK_STATE) && state == null) return null;
		ExternalNameObservation names = (demand.contains(PresentationBasic.NAME)
			|| demand.contains(PresentationBasic.CUSTOM_NAME)) && resolveName != null ? resolveName.get() : null;
		return assembleExternalBasic(demand, state, names);
	}

	static PresentationSection assembleExternalBasic(Set<String> demand, BlockState state,
		ExternalNameObservation names) {
		if (demand.contains(PresentationBasic.BLOCK_STATE) && state == null) return null;
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		if (state != null && demand.contains(PresentationBasic.BLOCK_STATE))
			put(fields, demand, PresentationBasic.BLOCK_STATE, blockState(state));
		if (names != null) {
			if (demand.contains(PresentationBasic.NAME) && names.composedName() != null)
				put(fields, demand, PresentationBasic.NAME, new PresentationValue.Text(names.composedName().value()));
			if (demand.contains(PresentationBasic.CUSTOM_NAME) && names.customName() != null && !names.customName().isEmpty())
				put(fields, demand, PresentationBasic.CUSTOM_NAME, new PresentationValue.Text(names.customName()));
		}
		return new PresentationSection(PresentationBasic.ID, 1, fields, false);
	}

	private static PresentationValue.RecordValue blockState(net.minecraft.world.level.block.state.BlockState state) {
		Map<String, PresentationValue> properties = new LinkedHashMap<>();
		state.getValues().forEach((property, value) -> properties.put(property.getName(), new PresentationValue.Text(value.toString())));
		return new PresentationValue.RecordValue(properties);
	}

	/**
	 * World-free assembly of the Basic fields for one live entity target. The
	 * caller resolves the level, looks the entity up, and supplies the
	 * registry-bound name encoder; keeping this routine detached makes the
	 * name and value rules regression-tested without a running server. A
	 * recoverable name-acquisition, composition, reduction or encoding failure
	 * stays local to the name field it feeds; independently captured values
	 * (health, type, item data) stay fresh.
	 */
	static PresentationSection basicEntity(Set<String> demand, Entity entity, Function<Component, String> encodeName) {
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		if (demand.contains(PresentationBasic.ENTITY_TYPE))
			put(fields, demand, PresentationBasic.ENTITY_TYPE, new PresentationValue.Text(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()));
		if (entity instanceof LivingEntity living) {
			if (demand.contains(PresentationBasic.HEALTH)) put(fields, demand, PresentationBasic.HEALTH, new PresentationValue.NumberValue(living.getHealth()));
			if (demand.contains(PresentationBasic.MAX_HEALTH)) put(fields, demand, PresentationBasic.MAX_HEALTH, new PresentationValue.NumberValue(living.getMaxHealth()));
		}
		Component name = null;
		if (entity instanceof ItemEntity item) {
			if (demand.contains(PresentationBasic.ITEM_ICON)) put(fields, demand, PresentationBasic.ITEM_ICON, new PresentationValue.Flag(true));
			if (demand.contains(PresentationBasic.ITEM_ID) || demand.contains(PresentationBasic.ITEM_COUNT)
				|| demand.contains(PresentationBasic.NAME) || demand.contains(PresentationBasic.CUSTOM_NAME)) {
				var stack = item.getItem();
				if (demand.contains(PresentationBasic.ITEM_ID)) put(fields, demand, PresentationBasic.ITEM_ID, new PresentationValue.Text(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
				if (demand.contains(PresentationBasic.ITEM_COUNT)) put(fields, demand, PresentationBasic.ITEM_COUNT, new PresentationValue.NumberValue(stack.getCount()));
				if (demand.contains(PresentationBasic.NAME) || demand.contains(PresentationBasic.CUSTOM_NAME)) {
					// A dropped item's custom name comes from the stack only; the entity's
					// own custom name is never a fallback for this separate field.
					Component stackCustom = stack.get(DataComponents.CUSTOM_NAME);
					if (demand.contains(PresentationBasic.NAME))
						name = composeName(stackCustom, Component.translatable(stack.getDescriptionId()));
					if (demand.contains(PresentationBasic.CUSTOM_NAME)) putCustomName(fields, demand, stackCustom);
				}
			}
		} else if (demand.contains(PresentationBasic.NAME) || demand.contains(PresentationBasic.CUSTOM_NAME)) {
			if (entity instanceof ServerPlayer player) {
				if (demand.contains(PresentationBasic.NAME)) name = Component.literal(player.getGameProfile().getName());
				// A player target has no custom-name field; the profile name is never reused here.
			} else {
				@Nullable Component custom = null;
				boolean customNameReadable = true;
				try {
					custom = entity.getCustomName();
				} catch (RuntimeException | LinkageError unavailable) {
					Diagnostics.server().atDetailed().rateLimited(ENTITY_NAME).warn("presentation/basic-entity-name-read", "name-unavailable", unavailable,
						() -> "Reading the entity custom name failed, so the dependent name fields are omitted; entityClass=" + entity.getClass().getName());
					customNameReadable = false;
				}
				if (customNameReadable) {
					if (demand.contains(PresentationBasic.NAME)) name = composeName(custom, entity.getType().getDescription());
					if (demand.contains(PresentationBasic.CUSTOM_NAME)) putCustomName(fields, demand, custom);
				}
			}
		}
		if (name != null) {
			try {
				put(fields, demand, PresentationBasic.NAME, new PresentationValue.Text(encodeName.apply(name)));
			} catch (RuntimeException | LinkageError unavailable) {
				Diagnostics.server().atDetailed().rateLimited(ENTITY_ENCODE).warn("presentation/basic-name-encode", "entity-name-unavailable", unavailable,
					() -> "Encoding the composed entity name failed, so only the name field is omitted; entityClass=" + entity.getClass().getName());
				// NAME only; every independently captured value stays fresh.
			}
		}
		return new PresentationSection(PresentationBasic.ID, 1, fields, false);
	}

	/**
	 * The separate plain custom-name field: absent for a missing or empty custom
	 * name, never replaced by a base, type, or profile name. The bounded plain
	 * reduction strips styles and events while preserving literal text. A
	 * recoverable reduction failure leaves only this field absent.
	 */
	private static void putCustomName(Map<String, PresentationValue> fields, Set<String> demand, @Nullable Component custom) {
		if (!demand.contains(PresentationBasic.CUSTOM_NAME) || custom == null) return;
		try {
			String text = TargetNameComposer.plainText(custom, PresentationLimits.MAX_TEXT_BYTES);
			if (!text.isEmpty()) put(fields, demand, PresentationBasic.CUSTOM_NAME, new PresentationValue.Text(text));
		} catch (RuntimeException | LinkageError unavailable) {
			Diagnostics.server().atDetailed().rateLimited(CUSTOM_NAME).warn("presentation/basic-custom-name", "custom-name-unavailable", unavailable,
				() -> "Reducing the custom name to plain text failed, so only the custom-name field is omitted while the composed name and unrelated Basic fields remain fresh.");
			// An unreducible custom component stays absent; the composed name and every
			// unrelated Basic field remain independently fresh.
		}
	}

	/**
	 * The optional-custom-name rule shared by every Basic name source: an
	 * absent custom name means the target is unnamed and keeps the trusted
	 * localized base component; only a present custom name is composed as
	 * {@code Custom (Base)}. Mirrors {@link MinecraftTargetNameResolver} and
	 * must never apply the strict composition to a possibly-absent name.
	 */
	static Component optionalName(@Nullable Component customName, Component baseName) {
		return customName != null ? TargetNameComposer.compose(customName, baseName) : baseName;
	}

	/** Composed-name build: a malformed custom component yields no composed name instead of failing the section. */
	private static @Nullable Component composeName(@Nullable Component customName, Component baseName) {
		try {
			return optionalName(customName, baseName);
		} catch (RuntimeException | LinkageError unavailable) {
			Diagnostics.server().atDetailed().rateLimited(COMPOSE_NAME).warn("presentation/basic-name-compose", "name-unavailable", unavailable,
				() -> "Composing the optional custom and base names failed, so only the composed name is omitted.");
			return null;
		}
	}

	private static void put(Map<String, PresentationValue> fields, Set<String> demand, String id, PresentationValue value) {
		if (!demand.contains(id)) return;
		try { PresentationLimits.validate(value); fields.put(id, value); } catch (IllegalArgumentException ignored) { }
	}
	static PresentationAdapter.DetachedTarget detached(Target target) {
		if (target instanceof Target.BlockTarget block) return new PresentationAdapter.DetachedTarget(block.dimensionId(), "block", block.blockRegistryId(), block.x(), block.y(), block.z(), "");
		if (target instanceof Target.ExternalBlockTarget external) return new PresentationAdapter.DetachedTarget(
			external.dimensionId(), "block", external.expectedBlockRegistryId(), 0, 0, 0, "", external);
		return new PresentationAdapter.DetachedTarget(target.dimensionId(), target.kind().name().toLowerCase(Locale.ROOT), "", 0, 0, 0, "");
	}
	private static final class BasicManifest implements PresentationAdapter {
		public String adapterId() { return PresentationBasic.ID; }
		public String modId() { return "minecraft"; }
		public int schema() { return 1; }
		public int minUpdateIntervalTicks() { return 5; }
		public List<PresentationField> fields() { return PresentationBasic.fields(); }
		public PresentationSection collect(DetachedTarget target, Set<String> demand, CaptureBudget budget) { return null; }
	}
}
