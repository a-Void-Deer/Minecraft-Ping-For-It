package nx.pingwheel.common.chat;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.domain.PingType;
import nx.pingwheel.common.domain.PingTypeCatalog;
import nx.pingwheel.common.name.TargetNameJson;
import nx.pingwheel.common.name.TargetNameJsonCodec;
import nx.pingwheel.common.network.InventoryS2CPacket;
import nx.pingwheel.common.presentation.PresentationBasic;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import nx.pingwheel.common.presentation.PresentationSection;
import nx.pingwheel.common.presentation.PresentationValue;
import nx.pingwheel.common.presentation.client.PresentationPropertyFormatter;
import nx.pingwheel.common.presentation.client.PresentationView;
import nx.pingwheel.common.presentation.inventory.client.ClientInventory;
import nx.pingwheel.common.presentation.inventory.client.ClientItemDisplay;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Component-level content-message composer for the first-receipt content
 * family. It only reads the caller-supplied authorized projection and the
 * accepted creation entry; it never samples a world, a preview observation or
 * an uploaded value, and it never renders a partial message.
 *
 * <p>A property message keeps the retained author and composed target, derives
 * the selected annotation phrase from the explicit refs' authorized
 * annotations, and lists the complete selection set in the given order. A
 * missing or incompatible value, an absent annotation, an undecodable
 * authoritative name JSON, or a missing dependency makes the whole message
 * unavailable ({@link Optional#empty()}) instead of a partial line.
 *
 * <p>An inventory message uses the accepted creation entry's exact long count,
 * the localized item display decoded from the server-bounded display JSON or
 * the registry localized name fallback, and the entry's annotation Ping Type.
 * A negative (unknown) count or a terminal quality is unavailable; an explicit
 * zero is an authoritative count. The component-fallback and uncertain quality
 * stay visible through the existing localized quality keys.
 *
 * <p>Template selection reuses the selected-locale-only override policy: the
 * override key applies only when the selected locale's own resource stack
 * supplies it, and no per-type override is mandatory. A malformed selected
 * template falls back to the safe default content template.
 */
public final class ContentChatComposer {

	/** The localized template source for one derived annotation Ping Type. */
	@FunctionalInterface
	public interface TemplateSource {
		@Nullable String template(PingType annotationType);

		/** Compatible defaults keep existing lambda/constructor ports functional. */
		default @Nullable String multipleTemplate() { return ContentChatTemplate.DEFAULT_MULTIPLE_TEMPLATE; }
		default @Nullable String entryTemplate(PingType annotationType) { return ContentChatTemplate.DEFAULT_ENTRY_TEMPLATE; }
	}

	private static final String INVENTORY_STATUS_PREFIX = "pingforit.spatial.inventory.";
	private static final DiagnosticChannel LOCALE_LOOKUP_FAILURE =
		DiagnosticChannel.interval("chat-content-locale-lookup", Duration.ofSeconds(10));
	private static final DiagnosticChannel NAME_DECODE_FAILURE =
		DiagnosticChannel.interval("chat-content-name-decode", Duration.ofSeconds(10));
	private static final DiagnosticChannel PROPERTY_FORMAT_FAILURE =
		DiagnosticChannel.interval("chat-content-property-format", Duration.ofSeconds(10));
	private static final DiagnosticChannel NAME_FORMAT_FAILURE =
		DiagnosticChannel.interval("chat-content-name-format", Duration.ofSeconds(10));
	private static final DiagnosticChannel ITEM_FORMAT_FAILURE =
		DiagnosticChannel.interval("chat-content-item-format", Duration.ofSeconds(10));

	private ContentChatComposer() {}

	/**
	 * Builds the selected-locale-only template source. {@code
	 * hasSelectedLocaleKey} is the selected locale's own presence predicate,
	 * never the merged language; {@code templateValue} resolves one key's
	 * localized value.
	 */
	public static TemplateSource localized(
		Predicate<String> hasSelectedLocaleKey,
		Function<String, @Nullable String> templateValue
	) {
		Objects.requireNonNull(hasSelectedLocaleKey, "hasSelectedLocaleKey");
		Objects.requireNonNull(templateValue, "templateValue");
		return new TemplateSource() {
			@Override public @Nullable String template(PingType annotationType) {
				return lookup(() -> ContentChatTemplate.selectTemplateKey(annotationType, hasSelectedLocaleKey));
			}
			@Override public @Nullable String multipleTemplate() {
				return lookup(() -> ContentChatTemplate.MULTIPLE_TEMPLATE_KEY);
			}
			@Override public @Nullable String entryTemplate(PingType annotationType) {
				return lookup(() -> ContentChatTemplate.selectEntryKey(annotationType, hasSelectedLocaleKey));
			}
			private @Nullable String lookup(java.util.function.Supplier<String> key) {
				try {
					return templateValue.apply(key.get());
				} catch (RuntimeException unavailable) {
					Diagnostics.client().atNormal().rateLimited(LOCALE_LOOKUP_FAILURE).report(Level.WARN,
						"chat/content-locale-lookup", "templates",
						"The client could not resolve a localized chat template, so the message will use the safe default template.",
						null, unavailable);
					return null;
				}
			}
		};
	}

	/**
	 * Compatibility summary for callers needing the first annotation: every ref
	 * must have a known annotation. This is not a type for the whole selection;
	 * composition resolves each ref's annotation independently.
	 */
	public static Optional<PingType> annotation(PresentationView view, List<PresentationPropertyRef> selectedRefs) {
		Objects.requireNonNull(view, "view");
		Objects.requireNonNull(selectedRefs, "selectedRefs");
		PingType first = null;
		for (PresentationPropertyRef ref : selectedRefs) {
			PingType known = annotationFor(view, ref).orElse(null);
			if (known == null) return Optional.empty();
			if (first == null) first = known;
		}
		return Optional.ofNullable(first);
	}

	/** Resolves only this reference's authorized annotation; never inherits another entry's type. */
	private static Optional<PingType> annotationFor(PresentationView view, PresentationPropertyRef ref) {
		Objects.requireNonNull(view, "view");
		if (ref == null) return Optional.empty();
		PresentationSection section = view.sections().get(ref.adapterId());
		String id = section == null ? null : section.annotations().get(ref);
		return id == null ? Optional.empty() : PingTypeCatalog.builtIn().findById(id);
	}

	/**
	 * Production name decoder: the existing authoritative name codec over the
	 * client registry access. Malformed JSON is unavailable, never raw text.
	 */
	public static Function<String, Optional<Component>> nameJsonDecoder(HolderLookup.Provider registryAccess) {
		Objects.requireNonNull(registryAccess, "registryAccess");
		return json -> {
			if (json == null) return Optional.empty();
			try {
				return Optional.of(TargetNameJsonCodec.decode(new TargetNameJson(json), registryAccess));
			} catch (RuntimeException malformed) {
				Diagnostics.client().atDebug().rateLimited(NAME_DECODE_FAILURE).report(Level.DEBUG,
					"chat/content-name-decode", "name-json",
					"The client could not decode the authoritative target name JSON, so the name is treated as unavailable.",
					null, malformed);
				return Optional.empty();
			}
		};
	}

	/**
	 * Production item decoder: the server-bounded single-item display JSON,
	 * decoded to the exact variant's display name through the shared client
	 * display projection. Custom component data is flattened before localized
	 * quoting beside the trusted base translation; incoming descendant styles
	 * and events never enter chat. Empty means the caller uses the entry's
	 * registry localized name fallback instead.
	 */
	public static Function<String, Optional<Component>> itemDisplayDecoder(HolderLookup.Provider registryAccess) {
		Objects.requireNonNull(registryAccess, "registryAccess");
		return json -> ClientItemDisplay.decodeName(registryAccess, json);
	}

	/**
	 * One property content message from the explicit selection set.
	 *
	 * @param author        the retained plain author component
	 * @param target        the composed authoritative target name component
	 * @param view          the current authorized presentation projection
	 * @param selectedRefs  the explicit selection refs in deterministic order
	 * @param nameJsonDecoder decodes an authoritative name JSON value, or empty
	 * @param templates     the localized template source
	 */
	public static Optional<Component> propertyMessage(
		Component author,
		Component target,
		PresentationView view,
		List<PresentationPropertyRef> selectedRefs,
		Function<String, Optional<Component>> nameJsonDecoder,
		TemplateSource templates
	) {
		Objects.requireNonNull(author, "author");
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(view, "view");
		Objects.requireNonNull(selectedRefs, "selectedRefs");
		Objects.requireNonNull(nameJsonDecoder, "nameJsonDecoder");
		Objects.requireNonNull(templates, "templates");

		if (selectedRefs.isEmpty()) return Optional.empty();
		MutableComponent content = Component.empty();
		boolean first = true;

		for (PresentationPropertyRef ref : selectedRefs) {
			PingType annotationType = annotationFor(view, ref).orElse(null);
			if (annotationType == null) return Optional.empty();
			Component value = propertyValue(view, ref, nameJsonDecoder);
			if (value == null || value.getString().isBlank()) return Optional.empty();
			if (selectedRefs.size() == 1) return Optional.of(ContentChatTemplate.build(
				templates.template(annotationType), author, annotationType, target, value));
			if (!first) content.append(Component.translatable(ContentChatTemplate.SEPARATOR_KEY));
			content.append(ContentChatTemplate.buildEntry(templates.entryTemplate(annotationType), annotationType, value));
			first = false;
		}

		return Optional.of(ContentChatTemplate.buildMultiple(templates.multipleTemplate(), author, target, content));
	}

	/**
	 * One inventory content message from an accepted immutable entry projection.
	 *
	 * @param author          the retained plain author component
	 * @param target          the composed authoritative target name component
	 * @param entry           the accepted creation entry projection
	 * @param displayDecoder  decodes the server-bounded item display JSON, or empty
	 * @param templates       the localized template source
	 */
	public static Optional<Component> inventoryMessage(
		Component author,
		Component target,
		ClientInventory.EntryView entry,
		Function<String, Optional<Component>> displayDecoder,
		TemplateSource templates
	) {
		return inventoryMessage(author, target, entry, false, displayDecoder, templates);
	}

	/** Quantity uncertainty is independent of identity fallback and fluid unit approximation. */
	public static Optional<Component> inventoryMessage(
		Component author,
		Component target,
		ClientInventory.EntryView entry,
		boolean quantityUncertain,
		Function<String, Optional<Component>> displayDecoder,
		TemplateSource templates
	) {
		Objects.requireNonNull(author, "author");
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(entry, "entry");
		Objects.requireNonNull(displayDecoder, "displayDecoder");
		Objects.requireNonNull(templates, "templates");

		// A negative count is unknown; an explicit zero is an authoritative count.
		if (entry.count() < 0) return Optional.empty();

		PingType annotationType = entry.itemPingType() == null ? null
			: PingTypeCatalog.builtIn().findById(entry.itemPingType()).orElse(null);
		if (annotationType == null) return Optional.empty();

		Component name = displayName(entry, displayDecoder);
		if (name == null) return Optional.empty();

		Component content = entry.resourceKind() == nx.pingwheel.common.presentation.inventory.InventoryResourceKind.FLUID
			? Component.translatable("presentation.pingforit.format.fluid_amount", name,
				nx.pingwheel.common.presentation.inventory.client.InventoryQuantityFormat.quantity(entry.resourceKind(), entry.count()))
			: Component.translatable(ContentChatTemplate.ITEM_COUNT_KEY, name, Long.toString(entry.count()));

		InventoryS2CPacket.Status quality = entry.fallback()
			? InventoryS2CPacket.Status.COMPONENT_TOO_LONG : entry.quality();
		if (quality != null && quality != InventoryS2CPacket.Status.READY) {
			String suffix = qualitySuffix(quality);
			if (suffix == null) return Optional.empty();
			content = Component.translatable(ContentChatTemplate.QUALITY_KEY, content,
				Component.translatable(INVENTORY_STATUS_PREFIX + suffix));
		}
		if (quantityUncertain && quality != InventoryS2CPacket.Status.UNCERTAIN) {
			content = Component.translatable(ContentChatTemplate.QUALITY_KEY, content,
				Component.translatable(INVENTORY_STATUS_PREFIX + "uncertain"));
		}

		return Optional.of(ContentChatTemplate.build(
			templates.template(annotationType), author, annotationType, target, content));
	}

	private static @Nullable Component propertyValue(
		PresentationView view,
		PresentationPropertyRef ref,
		Function<String, Optional<Component>> nameJsonDecoder
	) {
		@Nullable PresentationValue value = view.property(ref);
		if (value == null) return null;
		if (value instanceof PresentationValue.Text text) {
			@Nullable Component rendered = textValue(ref, text.value(), nameJsonDecoder);
			return rendered == null ? null
				: Component.translatable(ContentChatTemplate.FIELD_KEY,
					PresentationPropertyFormatter.fieldLabel(view, ref), rendered);
		}
		try {
			return PresentationPropertyFormatter.valueComponent(view, ref);
		} catch (RuntimeException unavailable) {
			Diagnostics.client().atNormal().rateLimited(PROPERTY_FORMAT_FAILURE).report(Level.WARN,
				"chat/content-property-format", "field-format",
				"The client could not format the selected presentation property for chat, so it will omit the property content.",
				() -> "adapter=" + ref.adapterId() + " field=" + ref.fieldId(), unavailable);
			return null;
		}
	}

	private static @Nullable Component textValue(
		PresentationPropertyRef ref,
		String text,
		Function<String, Optional<Component>> nameJsonDecoder
	) {
		if (ref.isRoot() && PresentationBasic.NAME.equals(ref.fieldId())) {
			try {
				return nameJsonDecoder.apply(text).orElse(null);
			} catch (RuntimeException malformed) {
				Diagnostics.client().atNormal().rateLimited(NAME_FORMAT_FAILURE).report(Level.WARN,
					"chat/content-name-formatter", "name-format",
					"The client could not format the target name for chat, so it will omit the property content.",
					() -> "adapter=" + ref.adapterId() + " field=" + ref.fieldId(), malformed);
				return null;
			}
		}
		if (ref.isRoot() && PresentationBasic.CUSTOM_NAME.equals(ref.fieldId()))
			return Component.translatable(ContentChatTemplate.QUOTE_KEY, Component.literal(text));
		// PresentationSection already enforces the wire text bound. Chat preserves
		// its literal payload; the HUD's 48-character/punctuation reducer is not a
		// content-message bound, including for individually selected record entries.
		return Component.literal(text);
	}

	private static @Nullable Component displayName(
		ClientInventory.EntryView entry,
		Function<String, Optional<Component>> displayDecoder
	) {
		if (entry.resourceKind() == nx.pingwheel.common.presentation.inventory.InventoryResourceKind.FLUID)
			return nx.pingwheel.common.presentation.inventory.client.ClientFluidDisplay.resolve(entry.itemId(), entry.label(), entry.displayJson()).name();
		if (entry.displayJson() != null && !entry.displayJson().isBlank()) {
			try {
				@Nullable Component decoded = displayDecoder.apply(entry.displayJson()).orElse(null);
				if (decoded != null) return decoded;
			} catch (RuntimeException malformed) {
				// A malformed server display never becomes raw text or an exception.
				Diagnostics.client().atNormal().rateLimited(ITEM_FORMAT_FAILURE).report(Level.WARN,
					"chat/content-item-formatter", "item-display",
					"The client could not decode the item display name, so it will fall back to the localized label when available.",
					() -> "itemId=" + entry.itemId(), malformed);
			}
		}
		return entry.label() == null || entry.label().isBlank()
			? null : Component.translatable(entry.label());
	}

	private static String qualitySuffix(InventoryS2CPacket.Status quality) {
		return switch (quality) {
			case UNCERTAIN -> "uncertain";
			case COMPONENT_TOO_LONG -> "all_variants";
			default -> null;
		};
	}
}
