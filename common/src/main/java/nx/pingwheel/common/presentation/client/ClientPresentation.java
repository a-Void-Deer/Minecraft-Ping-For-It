package nx.pingwheel.common.presentation.client;

import io.netty.buffer.Unpooled;
import nx.pingwheel.common.config.ClientConfigBounds;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.network.IPacket;
import nx.pingwheel.common.network.PresentationC2SPacket;
import nx.pingwheel.common.network.PresentationS2CPacket;
import nx.pingwheel.common.presentation.PresentationAdapter;
import nx.pingwheel.common.presentation.PresentationCodec;
import nx.pingwheel.common.presentation.PresentationField;
import nx.pingwheel.common.presentation.PresentationIds;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import nx.pingwheel.common.presentation.PresentationBasic;
import nx.pingwheel.common.presentation.PresentationReceiptContent;
import nx.pingwheel.common.presentation.PresentationPropertyPingTypes;
import nx.pingwheel.common.presentation.PresentationDefaults;
import nx.pingwheel.common.presentation.PresentationRegistry;
import nx.pingwheel.common.presentation.PresentationSection;
import nx.pingwheel.common.presentation.PresentationStore;
import nx.pingwheel.common.presentation.PresentationValue;
import nx.pingwheel.common.presentation.MarkerContentGrant;
import nx.pingwheel.common.presentation.PresentationGrant;
import nx.pingwheel.common.presentation.inventory.InventoryPresentation;
import nx.pingwheel.common.presentation.PresentationSettings;
import nx.pingwheel.common.presentation.inventory.InventoryCreationSnapshot;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.domain.Target;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import nx.pingwheel.common.presentation.preview.PresentationPreviewAccess;

/** One client connection's negotiated capabilities, server mask and retained presentation. */
public final class ClientPresentation {
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel REGISTRATION = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-client-registration", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel HUD_PROVIDER = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-hud-provider", java.time.Duration.ofSeconds(10));
	public static final String BASIC = "minecraft:basic";
	public static final String NAME = "minecraft:target.name";
	private static final int BASIC_SCHEMA = 1;
	private static final int MAX_HELLO_ATTEMPTS = 5;
	private static final long HELLO_RETRY_TICKS = 40;
	private static final String CREATE_FACTORY =
		"nx.pingwheel.neoforge.integration.create.presentation.CreatePresentationAdapters";

	private final PresentationRegistry registry = new PresentationRegistry();
	private final PresentationStore store = new PresentationStore();
	private final Consumer<IPacket> sender;
	private Map<String, Map<String, Set<String>>> mask = Map.of();
	private Map<String, List<PresentationPropertyRef>> childBlack = Map.of();
	private final Map<String, Map<String, PresentationField>> compatible = new LinkedHashMap<>();
	private final Map<String, Map<String, PresentationField>> acceptedServerCatalog = new LinkedHashMap<>();
	private final @NotNull Map<@NotNull String, @NotNull HudProvider> providers = new LinkedHashMap<>();
	private @NotNull String providerId = "default";
	private long epoch;
	private long view;
	private long ticks;
	private long catalogRevision;
	private int helloAttempts;
	private boolean offered;
	private boolean ready;

	public ClientPresentation(Consumer<IPacket> sender) {
		this(sender, List.of());
	}

	/** Explicit detached descriptors for a client integration; registration never invokes collectors. */
	public ClientPresentation(Consumer<IPacket> sender, List<PresentationAdapter> adapters) {
		this.sender = Objects.requireNonNull(sender, "sender");
		registry.register(new BasicDescriptor());
		registry.register(InventoryPresentation.INSTANCE);
		registerOptionalCreate();
		for (PresentationAdapter adapter : List.copyOf(adapters)) registry.register(adapter);
		providers.put(providerId, PresentationPropertyFormatter::hudProperties);
	}

	private void registerOptionalCreate() {
		PresentationAdapter present = createOptionalAdapter();
		if (present != null) registry.register(present);
	}

	/** Optional NeoForge adapter loading is lazy; Basic works when Create is absent. */
	private static PresentationAdapter createOptionalAdapter() {
		try {
			Object adapter = Class.forName(CREATE_FACTORY).getMethod("client").invoke(null);
			return adapter instanceof PresentationAdapter present ? present : null;
		} catch (ClassNotFoundException absent) {
			return null;
		} catch (ReflectiveOperationException | LinkageError | IllegalArgumentException ignored) {
			Diagnostics.client().atNormal().rateLimited(REGISTRATION).report(Level.WARN, "presentation/optional-registration", "basic-only",
				"The optional client presentation adapter failed to register, so the optional integration is unavailable and Basic presentation remains available.",
				() -> "client adapter registration", ignored);
			// Basic remains independently usable.
			return null;
		}
	}

	/** The local registered manifest, immutable; never a store or world value. */
	public List<PresentationAdapter> manifest() {
		return List.copyOf(registry.all());
	}

	/**
	 * The server-advertised fields accepted from the first valid offer, with the
	 * server's own default and label metadata after the local id/kind
	 * compatibility check. Empty before an offer and after {@link #close()};
	 * never exposes the retained value store.
	 */
	public PresentationFieldCatalog acceptedCatalog() {
		if (acceptedServerCatalog.isEmpty()) return PresentationFieldCatalog.empty();
		Map<String, List<PresentationField>> advertised = new LinkedHashMap<>();
		acceptedServerCatalog.forEach((adapter, fields) -> advertised.put(adapter, List.copyOf(fields.values())));
		return PresentationFieldCatalog.ofAccepted(advertised);
	}

	/** Monotonic stamp of accepted-catalog changes; cheap UI change detection. */
	public long catalogRevision() {
		return catalogRevision;
	}

	/**
	 * True after the first valid offer established this connection's catalog,
	 * even when that offer contained no compatible field. The UI must not show
	 * an accepted empty catalog as an authoritative empty list before an offer.
	 */
	public boolean catalogOffered() {
		return offered;
	}

	public void tick(boolean connected) {
		if (!connected) return;
		ticks++;
		if (!offered && helloAttempts < MAX_HELLO_ATTEMPTS
			&& (helloAttempts == 0 || ticks % HELLO_RETRY_TICKS == 0)) {
			Map<String, Integer> schemas = new LinkedHashMap<>();
			for (PresentationAdapter adapter : registry.all()) schemas.put(adapter.adapterId(), adapter.schema());
			sender.accept(PresentationC2SPacket.hello(schemas));
			helloAttempts++;
		}
	}

	public void close() {
		store.reset(0);
		compatible.clear();
		mask = Map.of();
		childBlack = Map.of();
		acceptedServerCatalog.clear();
		catalogRevision++;
		epoch = view = 0;
		ticks = 0;
		helloAttempts = 0;
		offered = ready = false;
	}

	public boolean ready() { return ready; }
	public long epoch() { return epoch; }
	public long sessionView() { return view; }
	/** Detached accepted SECTION descriptors intersected with the current RESET, never catalogue defaults. */
	public Optional<PresentationPreviewAccess> previewAccess(String targetTypeId) {
		if (!ready || !PresentationSettings.isKnownTargetType(targetTypeId)) return Optional.empty();
		Map<String, PresentationPreviewAccess.Adapter> adapters = new LinkedHashMap<>();
		for (PresentationAdapter adapter : registry.sectionAdapters()) {
			Map<String, PresentationField> accepted = compatible.get(adapter.adapterId());
			if (accepted == null) continue;
			Set<String> allowed = mask.getOrDefault(targetTypeId, Map.of()).getOrDefault(adapter.adapterId(), Set.of());
			Map<String, PresentationField> fields = new LinkedHashMap<>();
			accepted.forEach((id, field) -> { if (allowed.contains(id)) fields.put(id, field); });
			if (!fields.isEmpty()) adapters.put(adapter.adapterId(), new PresentationPreviewAccess.Adapter(adapter.schema(), fields));
		}
		return Optional.of(new PresentationPreviewAccess(epoch, view, targetTypeId, adapters,
			Set.copyOf(childBlack.get(targetTypeId))));
	}
	/** Current server authority for an exact property, also used immediately before dispatch. */
	public boolean propertyAllowed(String targetTypeId, PresentationPropertyRef ref) {
		var access = previewAccess(targetTypeId).orElse(null);
		if (access == null || !access.allows(ref)) return false;
		return ref.isRoot() || access.adapters().get(ref.adapterId()).fields().get(ref.fieldId()).kind() == PresentationField.Kind.RECORD;
	}
	/** The marker's immutable creation-frozen content grant, if retained. */
	public Optional<MarkerContentGrant> markerGrant(MarkerId id) {
		if (id == null || !store.isKnown(id.value())) return Optional.empty();
		MarkerContentGrant grant = store.grant(id.value());
		return grant == null ? Optional.empty() : Optional.of(grant);
	}

	/** Frozen marker fields intersected with this session's decodable accepted kinds. */
	public Map<String, java.util.Set<String>> markerAllowedFields(MarkerId id) {
		MarkerContentGrant content = markerGrant(id).orElse(null);
		if (content == null) return Map.of();
		Map<String, java.util.Set<String>> result = new LinkedHashMap<>();
		content.authorization().adapters().forEach((adapterId, adapter) -> {
			PresentationAdapter local = registry.get(adapterId);
			Map<String, PresentationField> accepted = compatible.get(adapterId);
			if (local == null || accepted == null || local.schema() != adapter.schema()) return;
			java.util.Set<String> fields = new LinkedHashSet<>();
			adapter.fields().forEach((fieldId, kind) -> {
				PresentationField field = accepted.get(fieldId);
				if (field != null && field.kind() == kind) fields.add(fieldId);
			});
			if (!fields.isEmpty()) result.put(adapterId, java.util.Set.copyOf(fields));
		});
		return Map.copyOf(result);
	}
	/** Package-private verification seam; UI callers only receive {@link #view}. */
	PresentationStore store() { return store; }

	/** Only the first valid offer for this connection opens negotiation. */
	public boolean offer(PresentationS2CPacket packet) {
		if (packet == null || packet.isCorrupt() || packet.kind() != PresentationS2CPacket.Kind.OFFER || offered
			|| helloAttempts == 0) return false;
		// A directly constructed packet bypasses the wire decoder's bounds; a
		// malformed manifest is rejected as a whole before any state changes.
		if (!validOfferStructure(packet)) return false;

		Map<String, Map<String, PresentationField>> nextCompatible = new LinkedHashMap<>();
		Map<String, Map<String, PresentationField>> nextAccepted = new LinkedHashMap<>();
		for (PresentationAdapter adapter : registry.all()) {
			if (!Objects.equals(packet.schemas().get(adapter.adapterId()), adapter.schema())) continue;
			List<PresentationField> advertised = packet.manifest().get(adapter.adapterId());
			if (advertised == null) continue;
			Map<String, PresentationField> local = new HashMap<>();
			for (PresentationField field : adapter.fields()) local.put(field.id(), field);
			Map<String, PresentationField> accepted = new LinkedHashMap<>();
			Map<String, PresentationField> serverAdvertised = new LinkedHashMap<>();
			for (PresentationField field : advertised) {
				PresentationField ours = local.get(field.id());
				if (ours != null && ours.kind() == field.kind()) {
					// The local descriptor enforces kind compatibility. The UI
					// catalogue keeps the server's advertised metadata.
					accepted.put(field.id(), ours);
					serverAdvertised.put(field.id(), field);
				}
			}
			nextCompatible.put(adapter.adapterId(), Map.copyOf(accepted));
			if (!serverAdvertised.isEmpty()) {
				nextAccepted.put(adapter.adapterId(), Map.copyOf(serverAdvertised));
			}
		}
		// Without compatible Basic an initial cannot be decoded or presented.
		if (!nextCompatible.containsKey(BASIC)) return false;

		// Publish the compatible descriptors and the server metadata atomically.
		compatible.clear();
		compatible.putAll(nextCompatible);
		acceptedServerCatalog.clear();
		acceptedServerCatalog.putAll(nextAccepted);
		epoch = packet.epoch();
		store.reset(epoch);
		offered = true;
		catalogRevision++;
		return true;
	}

	/**
	 * Mirrors the wire decoder's offer bounds so a directly constructed packet
	 * cannot publish a partial catalog. Duplicate adapter ids cannot exist in a
	 * map; a duplicate field id inside one adapter and a manifest/schema key
	 * mismatch are malformed and reject the whole offer. A structurally valid
	 * offer that merely lacks a compatible Basic adapter is ignored by the
	 * caller, not published.
	 */
	private static boolean validOfferStructure(PresentationS2CPacket packet) {
		Map<String, List<PresentationField>> manifest = packet.manifest();
		Map<String, Integer> schemas = packet.schemas();
		if (manifest.size() > PresentationC2SPacket.MAX_ADAPTERS) return false;
		if (!schemas.keySet().equals(manifest.keySet())) return false;
		int total = 0;
		for (var entry : manifest.entrySet()) {
			try {
				PresentationIds.validate(entry.getKey());
			} catch (RuntimeException invalid) {
				return false;
			}
			Integer schema = schemas.get(entry.getKey());
			if (schema == null || schema < 1 || schema > 255) return false;
			List<PresentationField> fields = entry.getValue();
			if (fields == null || fields.size() > PresentationCodec.MAX_FIELDS) return false;
			total += fields.size();
			if (total > PresentationC2SPacket.MAX_FIELDS) return false;
			Set<String> seen = new HashSet<>();
			for (PresentationField field : fields) {
				if (field == null || !seen.add(field.id())) return false;
			}
		}
		return true;
	}

	/** A reset is the only transition that enables intents and the new view. */
	public boolean reset(PresentationS2CPacket packet) {
		if (!offered || packet == null || packet.isCorrupt()
			|| packet.kind() != PresentationS2CPacket.Kind.RESET || packet.epoch() != epoch
			|| packet.view() < view || (ready && packet.view() == view)) return false;
		// A structurally valid but incomplete mask is deny-all for missing types.
		Map<String, Map<String, Set<String>>> nextMask = packet.mask();
		if (nextMask == null) nextMask = Map.of();
		Map<String, List<PresentationPropertyRef>> nextChildBlack = packet.childBlack();
		if (nextChildBlack == null || nextChildBlack.size() != PresentationSettings.TARGET_TYPE_IDS.size()
			|| !nextChildBlack.keySet().containsAll(PresentationSettings.TARGET_TYPE_IDS)) return false;
		Map<String, Map<String, Set<String>>> acceptedMask = compatibleMask(nextMask);
		// Both policies are validated before either becomes observable.
		mask = acceptedMask;
		childBlack = nextChildBlack;
		// A same-epoch reset updates future-create/preview inputs. Retained
		// sections and their frozen per-marker grants are not restricted.
		store.generation(epoch, packet.view());
		view = packet.view();
		ready = true;
		return true;
	}

	public boolean current(PresentationS2CPacket packet) {
		return ready && packet != null && !packet.isCorrupt()
			&& packet.epoch() == epoch
			&& packet.view() == view;
	}

	/** Initial Basic, marker metadata and the per-marker grant are validated before either is applied. */
	public boolean initial(PresentationS2CPacket packet) {
		if (!current(packet) || packet.kind() != PresentationS2CPacket.Kind.CREATED
			|| packet.snapshot() == null || packet.markerId() == null || packet.markerGrant() == null
			|| !packet.markerId().equals(packet.snapshot().id()) || packet.revision() < 1) return false;
		MarkerContentGrant grant = packet.markerGrant();
		PresentationSection basic = decode(packet.sectionBytes(), BASIC, packet.snapshot().targetTypeId(), grant);
		if (basic == null || !validReceipt(packet, basic, grant)) return false;
		long id = packet.markerId().value();
		if (!store.isKnown(id)) {
			if (!nx.pingwheel.common.presentation.PresentationSettings.isKnownTargetType(packet.snapshot().targetTypeId())
				|| packet.defaultRef() == null) return false;
			store.initial(epoch, view, id, packet.snapshot().targetTypeId(), packet.defaultRef(), grant,
				project(basic, packet.snapshot().targetTypeId(), grant), packet.revision());
			return store.isKnown(id);
		}
		MarkerContentGrant retained = store.grant(id);
		if (store.isFrozen(id) || retained == null || !retained.equals(grant)
			|| !packet.snapshot().targetTypeId().equals(store.targetTypeId(id))
			|| !packet.defaultRef().equals(store.defaultRef(id))) return false;
		// Only a newer atomic Basic initial may update this marker's payload.
		return store.replace(epoch, view, id, packet.revision(),
			project(basic, store.targetTypeId(id), grant));
	}

	/** Receipt hints are validated against the marker grant before the atomic initial mutates any store. */
	private boolean validReceipt(PresentationS2CPacket packet, PresentationSection basic, MarkerContentGrant grant) {
		if (packet.content() == null) return false;
		if (packet.content().kind() == PresentationReceiptContent.Kind.INVENTORY) {
			@Nullable InventoryCreationSnapshot creation = packet.content().inventorySnapshot();
			String type = packet.snapshot().targetTypeId();
			MarkerContentGrant markerGrant = Objects.requireNonNull(packet.markerGrant());
			@Nullable String lane = creation == null ? null
				: creation.resourceKind() == InventoryResourceKind.ITEM ? InventoryPresentation.ITEMS : InventoryPresentation.FLUIDS;
			if (creation == null || !PresentationSettings.isKnownTargetType(packet.snapshot().targetTypeId())
				|| !(packet.snapshot().target() instanceof Target.BlockTarget
					|| packet.snapshot().target() instanceof Target.ExternalBlockTarget)
				|| !(type.equals("entity_block") || type.equals("block"))
				|| (packet.snapshot().target() instanceof Target.ExternalBlockTarget external
					&& external.blockEntity() != type.equals("entity_block"))
				|| !PresentationPropertyPingTypes.isKnownPingTypeId(packet.snapshot().pingTypeId())
				|| PresentationDefaults.forTargetType(type).filter(ref -> ref.equals(packet.defaultRef())).isEmpty()
				|| !acceptedField(PresentationPropertyRef.root(InventoryPresentation.ADAPTER_ID, Objects.requireNonNull(lane)),
					markerGrant.authorization())
				|| markerGrant.trackingKind() != creation.resourceKind()
				|| !acceptedField(PresentationPropertyRef.root(BASIC, NAME), markerGrant.authorization())
				|| basic.stale() || !(basic.fields().get(NAME) instanceof PresentationValue.Text name) || name.value().isBlank()
				|| !PresentationPropertyPingTypes.isKnownPingTypeId(creation.annotationPingType())) return false;
		}
		if (packet.content().kind() != PresentationReceiptContent.Kind.PROPERTIES) return true;
		for (PresentationPropertyRef ref : packet.content().selectedRefs()) {
			if (!acceptedField(ref, grant.authorization())) return false;
			if (BASIC.equals(ref.adapterId()) && ref.resolve(basic) != null
				&& basic.annotations().get(ref) == null) return false;
		}
		return true;
	}

	private boolean acceptedField(PresentationPropertyRef ref, PresentationGrant grant) {
		if (ref == null || !grant.allowsRef(ref)) return false;
		PresentationAdapter local = registry.get(ref.adapterId());
		PresentationGrant.AdapterGrant frozen = grant.adapters().get(ref.adapterId());
		PresentationField accepted = compatible.getOrDefault(ref.adapterId(), Map.of()).get(ref.fieldId());
		return local != null && frozen != null && local.schema() == frozen.schema()
			&& accepted != null && frozen.fields().get(ref.fieldId()) == accepted.kind();
	}

	public boolean section(PresentationS2CPacket packet) {
		if (!current(packet) || packet.kind() != PresentationS2CPacket.Kind.SECTION || packet.markerId() == null
			|| store.targetTypeId(packet.markerId().value()) == null) return false;
		MarkerContentGrant grant = store.grant(packet.markerId().value());
		if (grant == null) return false;
		PresentationSection section = decode(packet.sectionBytes(), null,
			store.targetTypeId(packet.markerId().value()), grant);
		if (section == null) return false;
		return store.replace(epoch, view, packet.markerId().value(), packet.revision(),
			project(section, store.targetTypeId(packet.markerId().value()), grant));
	}

	public void removed(MarkerId id, long revision, boolean expired) {
		store.clear(epoch, id.value(), revision, expired);
	}

	public void evict(MarkerId id) { store.evict(id.value()); }

	private PresentationSection decode(byte[] bytes, String expectedAdapter, String targetTypeId,
		MarkerContentGrant grant) {
		if (bytes == null || bytes.length == 0 || bytes.length > PresentationCodec.MAX_SECTION_BYTES + 5) return null;
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
		try {
			int start = buf.readerIndex();
			int size = buf.readVarInt();
			if (size < 0 || size > PresentationCodec.MAX_SECTION_BYTES || size != buf.readableBytes()) return null;
			String adapter = buf.readUtf(193);
			int schema = buf.readVarInt();
			if (expectedAdapter != null && !expectedAdapter.equals(adapter)) return null;
			PresentationAdapter local = registry.get(adapter);
			Map<String, PresentationField> fields = compatible.get(adapter);
			if (local == null || fields == null || local.schema() != schema
				|| local.deliveryMode() != PresentationAdapter.DeliveryMode.SECTION) return null;
			PresentationGrant.AdapterGrant frozen = grant.authorization().adapters().get(adapter);
			// A deny-all grant has no adapter entry and therefore no authorized
			// fields. The marker identity and empty section still decode; only a
			// present frozen adapter adds an exact schema/kind gate.
			if (frozen != null && frozen.schema() != schema) return null;
			buf.readerIndex(start);
			PresentationSection decoded = PresentationCodec.read(buf,
				id -> {
					PresentationField accepted = fields.get(id);
					return frozen != null && accepted != null && frozen.fields().get(id) == accepted.kind();
				});
			if (buf.isReadable()) return null;
			Map<String, PresentationValue> checked = new LinkedHashMap<>();
			decoded.fields().forEach((id, value) -> {
				if (fields.get(id).accepts(value)) checked.put(id, value);
			});
			Map<PresentationPropertyRef, String> annotations = new LinkedHashMap<>();
			decoded.annotations().forEach((ref, ping) -> {
				if (checked.containsKey(ref.fieldId()) && grant.authorization().allowsRef(ref)) annotations.put(ref, ping);
			});
			return new PresentationSection(adapter, schema, checked, decoded.stale(), annotations);
		} catch (RuntimeException invalid) {
			return null;
		} finally {
			buf.release();
		}
	}

	private PresentationSection project(PresentationSection section, String targetTypeId, MarkerContentGrant grant) {
		PresentationGrant.AdapterGrant frozen = grant.authorization().adapters().get(section.adapterId());
		PresentationAdapter local = registry.get(section.adapterId());
		if (frozen == null || local == null || local.schema() != section.schema() || frozen.schema() != section.schema())
			return new PresentationSection(section.adapterId(), section.schema(), Map.of(), section.stale());
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		if (frozen != null) section.fields().forEach((id, value) -> {
			if (grant.authorization().allowsField(section.adapterId(), id)) fields.put(id, value);
		});
		Map<PresentationPropertyRef, String> annotations = new LinkedHashMap<>();
		section.annotations().forEach((ref, ping) -> {
			if (fields.containsKey(ref.fieldId()) && grant.authorization().allowsRef(ref)) annotations.put(ref, ping);
		});
		return new PresentationSection(section.adapterId(), section.schema(), fields, section.stale(), annotations);
	}

	/** Never promote a mask entry that the accepted offer could not decode. */
	private Map<String, Map<String, Set<String>>> compatibleMask(
		Map<String, Map<String, Set<String>>> received) {
		Map<String, Map<String, Set<String>>> result = new LinkedHashMap<>();
		received.forEach((type, adapters) -> {
			Map<String, Set<String>> allowed = new LinkedHashMap<>();
			adapters.forEach((adapter, fields) -> {
				PresentationAdapter local = registry.get(adapter);
				if (local == null || local.deliveryMode() != PresentationAdapter.DeliveryMode.SECTION) return;
				Map<String, PresentationField> descriptors = compatible.get(adapter);
				if (descriptors != null) {
					Set<String> accepted = new HashSet<>(fields);
					accepted.retainAll(descriptors.keySet());
					allowed.put(adapter, Set.copyOf(accepted));
				}
			});
			result.put(type, Map.copyOf(allowed));
		});
		return Map.copyOf(result);
	}

	/** Only values authorized by the marker's frozen grant may reach a UI provider. */
	public PresentationView view(MarkerId id) {
		if (id == null || !store.isKnown(id.value())) return PresentationView.empty();
		String targetTypeId = store.targetTypeId(id.value());
		MarkerContentGrant grant = store.grant(id.value());
		if (targetTypeId == null || grant == null) return PresentationView.empty();
		Map<String, PresentationSection> shown = new LinkedHashMap<>();
		store.sections(id.value()).forEach((adapter, entry) -> {
			PresentationSection authorized = project(entry.section(), targetTypeId, grant);
			if (!authorized.fields().isEmpty()) shown.put(adapter, authorized);
		});
		Map<String, Map<String, String>> labels = new LinkedHashMap<>();
		acceptedServerCatalog.forEach((adapter, descriptors) -> {
			Map<String, String> names = new LinkedHashMap<>();
			descriptors.forEach((fieldId, descriptor) -> names.put(fieldId, descriptor.label()));
			labels.put(adapter, names);
		});
		return new PresentationView(targetTypeId, store.defaultRef(id.value()), shown, labels,
			grant.authorization().childBlack());
	}

	@FunctionalInterface
	private interface HudProvider {
		@NotNull @Unmodifiable List<@NotNull HudProperty> rows(@NotNull PresentationView view);
	}

	/** Provider changes affect presentation only: no packets or source work. */
	public void registerProvider(@NotNull String id, @NotNull PresentationUiProvider provider) {
		Objects.requireNonNull(id, "id");
		if (id.isBlank() || providers.containsKey(id)) throw new IllegalArgumentException("duplicate UI provider");
		Objects.requireNonNull(provider, "provider");
		providers.put(id, projection -> textRows(provider.labels(projection)));
	}

	private static @NotNull @Unmodifiable List<@NotNull HudProperty> textRows(@Nullable List<@Nullable String> supplied) {
		if (supplied == null) return List.of();
		@NotNull List<@NotNull HudProperty> bounded = new ArrayList<>();
		for (@Nullable String line : supplied) {
			@Nullable String boundedLine = PresentationPropertyFormatter.shortHudLine(line);
			if (boundedLine == null) continue;
			bounded.add(new HudProperty(null, boundedLine, false, false));
			if (bounded.size() >= ClientConfigBounds.MAX_TARGET_INFO_LINES) break;
		}
		return List.copyOf(bounded);
	}

	public boolean selectProvider(String id) {
		if (!providers.containsKey(id)) return false;
		providerId = id;
		return true;
	}

	public @NotNull @Unmodifiable List<@NotNull String> labels(@NotNull PresentationView projection) {
		return PresentationPropertyFormatter.labelText(hudProperties(projection));
	}

	/** One authorized marker's candidates; a neutral default does not consume an explicit slot. */
	public @NotNull @Unmodifiable List<@NotNull HudProperty> hudProperties(@NotNull PresentationView projection) {
		try {
			return providers.get(providerId).rows(Objects.requireNonNull(projection));
		} catch (@NotNull RuntimeException ignored) {
			Diagnostics.client().atNormal().rateLimited(HUD_PROVIDER).report(Level.WARN, "presentation/hud-provider", "empty-labels",
				"The selected HUD label provider failed, so the marker HUD uses empty labels.",
				() -> "provider=" + providerId, ignored);
			return List.of();
		}
	}

	/** Package-private verification seam for the built-in label projection. */
	static @NotNull @Unmodifiable List<@NotNull String> defaultLabels(@NotNull PresentationView view) {
		return PresentationPropertyFormatter.labels(view);
	}

	/** Manifest-only Basic descriptor; no client world sampling is possible. */
	private static final class BasicDescriptor implements PresentationAdapter {
		private static final List<PresentationField> FIELDS = List.of(
			new PresentationField(NAME, PresentationField.Kind.TEXT, true, 0, "Target name"),
			new PresentationField(PresentationBasic.CUSTOM_NAME, PresentationField.Kind.TEXT, true, 0, "Custom name"),
			new PresentationField("minecraft:entity.type", PresentationField.Kind.TEXT, true, 0, "Entity type"),
			new PresentationField("minecraft:entity.health", PresentationField.Kind.NUMBER, true, 0, "Health"),
			new PresentationField("minecraft:entity.max_health", PresentationField.Kind.NUMBER, true, 0, "Maximum health"),
			new PresentationField("minecraft:item.id", PresentationField.Kind.TEXT, true, 0, "Item"),
			new PresentationField("minecraft:item.count", PresentationField.Kind.NUMBER, true, 0, "Count"),
			new PresentationField("minecraft:item.icon", PresentationField.Kind.FLAG, true, 0, "Item icon"),
			new PresentationField("minecraft:block.state", PresentationField.Kind.RECORD, true, 0, "Block state"));
		@Override public String adapterId() { return BASIC; }
		@Override public String modId() { return "minecraft"; }
		@Override public int schema() { return BASIC_SCHEMA; }
		@Override public int minUpdateIntervalTicks() { return 1; }
		@Override public List<PresentationField> fields() { return FIELDS; }
		@Override public PresentationSection collect(DetachedTarget target, Set<String> demand, CaptureBudget budget) {
			return null;
		}
	}
}
