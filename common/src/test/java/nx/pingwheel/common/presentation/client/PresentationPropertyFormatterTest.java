package nx.pingwheel.common.presentation.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import nx.pingwheel.common.config.ClientConfigBounds;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.PingType;
import nx.pingwheel.common.domain.PingTypeCatalog;
import nx.pingwheel.common.network.PresentationS2CPacket;
import nx.pingwheel.common.presentation.PresentationBasic;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import nx.pingwheel.common.presentation.PresentationSection;
import nx.pingwheel.common.presentation.PresentationValue;
import nx.pingwheel.common.presentation.TestContentGrants;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PresentationPropertyFormatterTest {
	@BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

	private static final String BASIC = "minecraft:basic";
	private static final String CREATE = "create:presentation";
	private static final PresentationPropertyRef HEALTH = PresentationPropertyRef.root(BASIC, "minecraft:entity.health");
	private static final @NotNull PresentationPropertyRef MAX_HEALTH = PresentationPropertyRef.root(BASIC, "minecraft:entity.max_health");
	private static final @NotNull PresentationPropertyRef ITEM = PresentationPropertyRef.root(BASIC, "minecraft:item.id");
	private static final @NotNull PresentationPropertyRef STACK_COUNT = PresentationPropertyRef.root(BASIC, "minecraft:item.count");
	private static final PresentationPropertyRef COUNT = new PresentationPropertyRef(CREATE,
		"create:inventory.summary", List.of("counts", "minecraft:cobblestone"));
	private static final PresentationPropertyRef RPM = new PresentationPropertyRef(CREATE,
		"create:kinetic.speed", List.of("effective_rpm"));
	private static final String LATE = "zz:presentation";

	@Test void distinctNestedAnnotationsFollowTheDefaultWithoutInheritingOuterPingType() {
		var basic = new PresentationSection(BASIC, 1,
			Map.of("minecraft:entity.health", new PresentationValue.NumberValue(5),
				"minecraft:entity.max_health", new PresentationValue.NumberValue(20),
				"minecraft:target.name", new PresentationValue.Text("{\"text\":\"Named\"}")), false);
		var create = new PresentationSection(CREATE, 1, Map.of(
			"create:inventory.summary", new PresentationValue.RecordValue(Map.of("counts",
				new PresentationValue.RecordValue(Map.of("minecraft:cobblestone", new PresentationValue.NumberValue(64))))),
			"create:kinetic.speed", new PresentationValue.RecordValue(Map.of("effective_rpm",
				new PresentationValue.NumberValue(128)))), false,
			Map.of(COUNT, "request", RPM, "danger"));
		var view = new PresentationView("entity", HEALTH, Map.of(BASIC, basic, CREATE, create));
		assertEquals(List.of(
			new PresentationPropertyFormatter.LabelProperty(HEALTH, null, true),
			new PresentationPropertyFormatter.LabelProperty(COUNT, "request", false),
			new PresentationPropertyFormatter.LabelProperty(RPM, "danger", false)),
			PresentationPropertyFormatter.plan(view));
		assertNotNull(view.field(BASIC, "minecraft:target.name"),
			"the name remains available independently of the health default");
	}

	@Test void annotatingTheDefaultDoesNotDuplicateItAndAbsentNestedEntriesAreSkipped() {
		var basic = new PresentationSection(BASIC, 1,
			Map.of("minecraft:entity.health", new PresentationValue.NumberValue(5),
				"minecraft:entity.max_health", new PresentationValue.NumberValue(20)), false,
			Map.of(HEALTH, "attention"));
		assertEquals(List.of(new PresentationPropertyFormatter.LabelProperty(HEALTH, "attention", true)),
			PresentationPropertyFormatter.plan(new PresentationView("entity", HEALTH, Map.of(BASIC, basic))));
		var missingDefault = new PresentationView("entity", COUNT, Map.of(BASIC, basic));
		assertNull(missingDefault.property(COUNT));
		assertEquals(List.of(new PresentationPropertyFormatter.LabelProperty(HEALTH, "attention", false)),
			PresentationPropertyFormatter.plan(missingDefault),
			"the absent default is not fabricated, but an unrelated explicit health ping remains visible");
		var unannotated = new PresentationSection(BASIC, 1, basic.fields(), false);
		assertTrue(PresentationPropertyFormatter.plan(
			new PresentationView("entity", COUNT, Map.of(BASIC, unannotated))).isEmpty(),
			"without a present default or explicit annotation, no property line is shown");
	}

	@Test void scalarFallbacksAreBoundedAndNeverDumpRecordObjects() {
		var one = new PresentationPropertyRef(CREATE, "create:kinetic.speed", List.of("effective_rpm"));
		var two = PresentationPropertyRef.root(CREATE, "create:kinetic.overstressed");
		var three = PresentationPropertyRef.root(CREATE, "create:fluid.summary");
		var section = new PresentationSection(CREATE, 1, Map.of(
			"create:kinetic.speed", new PresentationValue.RecordValue(Map.of("effective_rpm", new PresentationValue.NumberValue(128))),
			"create:kinetic.overstressed", new PresentationValue.Flag(true),
			"create:fluid.summary", new PresentationValue.RecordValue(Map.of("counts",
				new PresentationValue.RecordValue(Map.of("minecraft:water", new PresentationValue.NumberValue(1000)))))),
			false, Map.of(one, "danger", two, "attention", three, "request"));
		var view = new PresentationView("block", one, Map.of(CREATE, section));
		assertEquals(3, PresentationPropertyFormatter.plan(view).size());
		List<String> labels = ClientPresentation.defaultLabels(view);
		assertEquals(3, labels.size());
		assertTrue(labels.stream().noneMatch(line -> line.contains("RecordValue") || line.contains("NumberValue")
			|| line.contains("{counts") || line.contains("{effective_rpm")));
	}

	@Test void defaultLabelsKeepOrderedQualifiedCandidatesAndSkipInvalidEntriesAtSharedLimit() throws IOException {
		withEnglishTranslations(Map.of("presentation.pingforit.type.danger.phrase", " ".repeat(64) + "%s"), () -> {
			@NotNull PresentationView view = overLimitView(true);
			@Unmodifiable List<String> expected = List.of("default_value",
				"value_01", "value_02", "value_03", "value_04", "value_05",
				"value_06", "value_07", "value_08", "value_09");
			assertOrderedValues(PresentationPropertyFormatter.labels(view), expected);
			assertOrderedValues(PresentationPropertyFormatter.hudProperties(view).stream().map(HudProperty::text).toList(), expected);
			assertOrderedValues(new ClientPresentation(packet -> fail("HUD labels must not send packets")).labels(view), expected);
		});
	}

	@Test void neutralDefaultDoesNotDisplaceTheLastExplicitCandidateButTextRemainsCapped() throws IOException {
		withEnglishTranslations(Map.of("presentation.pingforit.type.danger.phrase", " ".repeat(64) + "%s"), () -> {
			@NotNull ClientPresentation client = new ClientPresentation(packet -> fail("HUD must not send"));
			@NotNull PresentationView view = overLimitView(false);
			@NotNull @Unmodifiable List<@NotNull HudProperty> rows = client.hudProperties(view);
			int limit = ClientConfigBounds.MAX_TARGET_INFO_LINES;
			assertEquals(limit + 1, rows.size());
			assertEquals(new HudProperty(view.defaultRef(), "a default: default_value", false, true), rows.getFirst());
			assertEquals(limit, rows.stream().filter(HudProperty::explicit).count());
			assertEquals(PresentationPropertyRef.root(LATE, "zz:b_field_%02d".formatted(limit)), rows.getLast().ref());
			assertTrue(rows.getLast().text().endsWith("value_%02d".formatted(limit)));
			@NotNull @Unmodifiable List<@NotNull String> visible = rows.subList(0, limit).stream().map(HudProperty::text).toList();
			assertEquals(visible, client.labels(view));
			assertEquals(visible, ClientPresentation.defaultLabels(view));
		});
	}

	private static @NotNull PresentationView overLimitView(boolean annotateDefault) {
		var basic = new PresentationSection(BASIC, 1,
			Map.of("minecraft:target.name", new PresentationValue.Text("Named"),
				"minecraft:entity.health", new PresentationValue.NumberValue(5),
				"minecraft:item.id", new PresentationValue.Text("not a valid id")), false,
			Map.of(PresentationPropertyRef.root(BASIC, "minecraft:target.name"), "attention",
				PresentationPropertyRef.root(BASIC, "minecraft:entity.health"), "attention",
				PresentationPropertyRef.root(BASIC, "minecraft:item.id"), "attention"));
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		Map<PresentationPropertyRef, String> annotations = new LinkedHashMap<>();
		fields.put("zz:a_blank", new PresentationValue.Text("hidden_marker"));
		annotations.put(PresentationPropertyRef.root(LATE, "zz:a_blank"), "danger");
		var defaultRef = PresentationPropertyRef.root(LATE, "zz:a_default");
		fields.put("zz:a_default", new PresentationValue.Text("default_value"));
		if (annotateDefault) annotations.put(defaultRef, "attention");
		fields.put("zz:a_denied", new PresentationValue.Text("denied_marker"));
		annotations.put(PresentationPropertyRef.root(LATE, "zz:a_denied"), "attention");
		for (int i = 1; i <= ClientConfigBounds.MAX_TARGET_INFO_LINES + 1; i++) {
			String field = "zz:b_field_%02d".formatted(i);
			fields.put(field, new PresentationValue.Text("value_%02d".formatted(i)));
			annotations.put(PresentationPropertyRef.root(LATE, field), "attention");
		}
		var late = new PresentationSection(LATE, 1, fields, false, annotations);
		return new PresentationView("entity", defaultRef, Map.of(BASIC, basic, LATE, late),
			Map.of(), Set.of(PresentationPropertyRef.root(LATE, "zz:a_denied")));
	}

	private static void assertOrderedValues(@Unmodifiable List<String> labels, @Unmodifiable List<String> values) {
		assertEquals(values.size(), labels.size());
		for (int i = 0; i < values.size(); i++)
			assertTrue(labels.get(i).contains(values.get(i)),
				"line " + i + " should contain " + values.get(i) + " but was " + labels.get(i));
	}

	@Test void healthRequiresAnAuthorizedMaximumButDoesNotHideAnIndependentName() {
		var name = PresentationPropertyRef.root(BASIC, "minecraft:target.name");
		var withoutMax = new PresentationSection(BASIC, 1, Map.of(
			"minecraft:entity.health", new PresentationValue.NumberValue(5),
			"minecraft:target.name", new PresentationValue.Text("{\"text\":\"Named\"}")), false);
		var view = new PresentationView("entity", HEALTH, Map.of(BASIC, withoutMax));
		assertTrue(PresentationPropertyFormatter.plan(view).isEmpty(),
			"a health default alone cannot produce a partial health label");
		assertTrue(ClientPresentation.defaultLabels(view).isEmpty());
		assertNotNull(view.property(name), "the name remains available to the separate chat/HUD name path");
		var annotatedWithoutMax = new PresentationSection(BASIC, 1, withoutMax.fields(), false,
			Map.of(HEALTH, "attention"));
		assertTrue(PresentationPropertyFormatter.plan(
			new PresentationView("entity", HEALTH, Map.of(BASIC, annotatedWithoutMax))).isEmpty(),
			"a property annotation cannot bypass the authorized health-pair requirement");

		var withMax = new PresentationSection(BASIC, 1, Map.of(
			"minecraft:entity.health", new PresentationValue.NumberValue(5),
			"minecraft:entity.max_health", new PresentationValue.NumberValue(20),
			"minecraft:target.name", new PresentationValue.Text("{\"text\":\"Named\"}")), false);
		var paired = new PresentationView("entity", HEALTH, Map.of(BASIC, withMax));
		assertEquals(1, ClientPresentation.defaultLabels(paired).size());
		assertNotNull(paired.property(name));
	}

	@Test void unannotatedNondefaultValueIsRetainedButNotAnExplicitPing() {
		var other = PresentationPropertyRef.root(BASIC, "minecraft:entity.type");
		var section = new PresentationSection(BASIC, 1, Map.of(
			"minecraft:entity.health", new PresentationValue.NumberValue(5),
			"minecraft:entity.max_health", new PresentationValue.NumberValue(20),
			"minecraft:entity.type", new PresentationValue.Text("minecraft:zombie")), false);
		var view = new PresentationView("entity", HEALTH, Map.of(BASIC, section));
		assertNotNull(view.property(other), "a received context field remains available to consumers");
		assertEquals(List.of(new PresentationPropertyFormatter.LabelProperty(HEALTH, null, true)),
			PresentationPropertyFormatter.plan(view), "only the default and explicitly annotated refs produce lines");
	}

	@Test void targetNameDefaultIsExcludedFromThePropertyPlan() {
		var name = PresentationPropertyRef.root(BASIC, "minecraft:target.name");
		var section = new PresentationSection(BASIC, 1,
			Map.of("minecraft:target.name", new PresentationValue.Text("{\"text\":\"Named\"}")), false);
		for (String targetType : List.of("block", "entity_block", "location")) {
			var view = new PresentationView(targetType, name, Map.of(BASIC, section));
			assertTrue(PresentationPropertyFormatter.plan(view).isEmpty(),
				targetType + ": the name default must not add a second line beside the authoritative name");
			assertTrue(ClientPresentation.defaultLabels(view).isEmpty());
			assertNotNull(view.property(name), "the name value stays available to the separate name path");
		}
	}

	@Test void explicitTargetNameAnnotationCannotDuplicateTheAuthoritativeName() {
		var name = PresentationPropertyRef.root(BASIC, "minecraft:target.name");
		var section = new PresentationSection(BASIC, 1, Map.of(
			"minecraft:entity.health", new PresentationValue.NumberValue(5),
			"minecraft:entity.max_health", new PresentationValue.NumberValue(20),
			"minecraft:target.name", new PresentationValue.Text("{\"text\":\"Named\"}")), false,
			Map.of(name, "attention"));
		var view = new PresentationView("entity", HEALTH, Map.of(BASIC, section));
		assertEquals(List.of(new PresentationPropertyFormatter.LabelProperty(HEALTH, null, true)),
			PresentationPropertyFormatter.plan(view),
			"the annotated name is excluded while the non-name default still produces its line");
		List<String> labels = ClientPresentation.defaultLabels(view);
		assertEquals(1, labels.size());
		assertTrue(labels.stream().noneMatch(line -> line.contains("Named")),
			"no property line repeats the authoritative target name");
	}

	@Test void healthSelectionReusesOnlyThePairedDefaultAndMaximumStaysIndependent() throws IOException {
		withEnglishTranslations(() -> {
			@NotNull ClientPresentation client = new ClientPresentation(packet -> fail("HUD must not send"));
			@NotNull @Unmodifiable Map<@NotNull String, @NotNull PresentationValue> fields = Map.of(
				HEALTH.fieldId(), new PresentationValue.NumberValue(5),
				MAX_HEALTH.fieldId(), new PresentationValue.NumberValue(20),
				"minecraft:entity.type", new PresentationValue.Text("minecraft:zombie"));
			@NotNull PresentationView ordinary = new PresentationView("entity", HEALTH, Map.of(BASIC,
				new PresentationSection(BASIC, 1, fields, false)));
			assertEquals(List.of(new HudProperty(HEALTH, "Health: 5 / 20", false, true)), client.hudProperties(ordinary));
			@NotNull PresentationView selected = new PresentationView("entity", HEALTH, Map.of(BASIC,
				new PresentationSection(BASIC, 1, fields, false, Map.of(HEALTH, "attention", MAX_HEALTH, "danger"))));
			assertEquals(List.of(new HudProperty(HEALTH, "Attention: Health: 5 / 20", true, true),
				new HudProperty(MAX_HEALTH, "Danger: Maximum health: 20", true, false)), client.hudProperties(selected));

			@NotNull PresentationView hpOnly = new PresentationView("entity", HEALTH, Map.of(BASIC,
				new PresentationSection(BASIC, 1, Map.of(HEALTH.fieldId(), new PresentationValue.NumberValue(5)),
					false, Map.of(HEALTH, "attention"))));
			assertTrue(client.hudProperties(hpOnly).isEmpty(), "the other view's maximum is not context for this marker");
		});
	}

	@Test void droppedItemSelectionsAreIndependentAndLeaveTheChatValuesIntact() throws IOException {
		withEnglishTranslations(Map.of("block.minecraft.cobblestone", "Cobblestone"), () -> {
			@NotNull ClientPresentation client = new ClientPresentation(packet -> fail("HUD must not send"));
			@NotNull HudProperty neutral = new HudProperty(STACK_COUNT, " x 64", false, HudProperty.Placement.ITEM_COUNT);
			@NotNull HudProperty count = new HudProperty(STACK_COUNT, " x 64", true, HudProperty.Placement.ITEM_COUNT);
			@NotNull HudProperty name = new HudProperty(ITEM, "minecraft:cobblestone", true, HudProperty.Placement.ITEM_NAME);
			assertEquals(List.of(neutral), client.hudProperties(droppedItem(Map.of())));
			assertEquals(List.of(name, neutral), client.hudProperties(droppedItem(Map.of(ITEM, "danger"))));
			assertEquals(List.of(count), client.hudProperties(droppedItem(Map.of(STACK_COUNT, "attention"))));
			@NotNull PresentationView both = droppedItem(Map.of(ITEM, "danger", STACK_COUNT, "attention"));
			assertEquals(List.of(name, count), client.hudProperties(both));
			assertTrue(client.labels(both).isEmpty());
			assertTrue(ClientPresentation.defaultLabels(both).isEmpty());
			assertEquals("Cobblestone × 64", PresentationPropertyFormatter.valueComponent(both, ITEM).getString());
			assertEquals("Item count: 64", PresentationPropertyFormatter.valueComponent(both, STACK_COUNT).getString());
		});
	}

	private static @NotNull PresentationView droppedItem(
		@NotNull @Unmodifiable Map<@NotNull PresentationPropertyRef, @NotNull String> annotations) {
		@NotNull PresentationSection section = new PresentationSection(BASIC, 1, Map.of(
			ITEM.fieldId(), new PresentationValue.Text("minecraft:cobblestone"),
			STACK_COUNT.fieldId(), new PresentationValue.NumberValue(64)), false, annotations);
		return new PresentationView("dropped_item", ITEM, Map.of(BASIC, section));
	}

	@Test void splitMarkerGrantsCannotSupplyEachOthersItemOrCount() {
		@NotNull ClientPresentation client = new ClientPresentation(packet -> {});
		client.tick(true);
		assertTrue(client.offer(PresentationS2CPacket.offer(81, Map.of(BASIC, PresentationBasic.fields()), Map.of(BASIC, 1))));
		assertTrue(client.reset(PresentationS2CPacket.reset(81, 1, Map.of())));
		@NotNull PresentationSection source = Objects.requireNonNull(droppedItem(Map.of(ITEM, "danger", STACK_COUNT, "attention"))
			.sections().get(BASIC));
		client.store().initial(81, 1, 1, "dropped_item", ITEM,
			TestContentGrants.content(TestContentGrants.basic(Set.of(ITEM.fieldId()))), source, 1);
		client.store().initial(81, 1, 2, "dropped_item", ITEM,
			TestContentGrants.content(TestContentGrants.basic(Set.of(STACK_COUNT.fieldId()))), source, 1);
		assertEquals(List.of(HudProperty.itemName("minecraft:cobblestone")), client.hudProperties(client.view(new MarkerId(1))));
		assertEquals(List.of(HudProperty.itemCount("64", true)), client.hudProperties(client.view(new MarkerId(2))));
	}

	@Test void countWithoutAnIdUsesTheAuthorizedNumberRatherThanAnIconDefaultOrClamp() {
		@NotNull PresentationSection noCount = new PresentationSection(BASIC, 1, Map.of(
			PresentationBasic.NAME, new PresentationValue.Text("Cobblestone x 3"),
			PresentationBasic.ITEM_ICON, new PresentationValue.Flag(true),
			ITEM.fieldId(), new PresentationValue.Text("minecraft:cobblestone")), false);
		assertTrue(PresentationPropertyFormatter.hudProperties(new PresentationView("dropped_item", ITEM,
			Map.of(BASIC, noCount))).isEmpty());
		Map.of(1.0, " x 1", 128.0, " x 128", 72.125, " x 72.13").forEach((@NotNull Double value, @NotNull String suffix) -> {
			@NotNull PresentationSection count = new PresentationSection(BASIC, 1, Map.of(
				STACK_COUNT.fieldId(), new PresentationValue.NumberValue(value)), false);
			@NotNull PresentationView view = new PresentationView("dropped_item", null, Map.of(BASIC, count));
			assertEquals(List.of(new HudProperty(STACK_COUNT, suffix, false, HudProperty.Placement.ITEM_COUNT)),
				PresentationPropertyFormatter.hudProperties(view));
			assertTrue(ClientPresentation.defaultLabels(view).isEmpty());
		});
	}

	@Test void unusableItemIdDoesNotSuppressTheCountOrAnOrdinaryProperty() throws IOException {
		withEnglishTranslations(() -> {
			@NotNull PresentationPropertyRef type = PresentationPropertyRef.root(BASIC, "minecraft:entity.type");
			for (@NotNull String id : List.of("", " ", "minecraft:", "not a valid id")) {
				@NotNull PresentationSection section = new PresentationSection(BASIC, 1, Map.of(
					ITEM.fieldId(), new PresentationValue.Text(id),
					STACK_COUNT.fieldId(), new PresentationValue.NumberValue(8),
					type.fieldId(), new PresentationValue.Text("minecraft:item")), false,
					Map.of(type, "danger", ITEM, "danger", STACK_COUNT, "attention"));
				@NotNull PresentationView view = new PresentationView("dropped_item", ITEM, Map.of(BASIC, section));
				assertEquals(List.of(HudProperty.itemCount("8", true),
					new HudProperty(type, "Danger: Entity type: minecraft:item", true, false)),
					PresentationPropertyFormatter.hudProperties(view));
				assertEquals(List.of("Danger: Entity type: minecraft:item"), ClientPresentation.defaultLabels(view));
			}
		});
	}

	@Test void onlyDroppedItemBasicRootsLeaveTheOrdinaryPropertyRows() throws IOException {
		withEnglishTranslations(Map.of("block.minecraft.cobblestone", "Cobblestone"), () -> {
			@NotNull PresentationView item = droppedItem(Map.of(ITEM, "danger", STACK_COUNT, "attention"));
			assertEquals(List.of("Attention: Item count: 64", "Danger: Cobblestone × 64"),
				ClientPresentation.defaultLabels(new PresentationView("entity", HEALTH, item.sections())));
			@NotNull PresentationPropertyRef other = PresentationPropertyRef.root(CREATE, STACK_COUNT.fieldId());
			@NotNull PresentationSection create = new PresentationSection(CREATE, 1, Map.of(
				other.fieldId(), new PresentationValue.NumberValue(7),
				COUNT.fieldId(), new PresentationValue.RecordValue(Map.of("counts",
					new PresentationValue.RecordValue(Map.of("minecraft:cobblestone", new PresentationValue.NumberValue(9)))))),
				false, Map.of(other, "attention", COUNT, "danger"));
			@NotNull PresentationView mixed = new PresentationView("dropped_item", ITEM,
				Map.of(BASIC, Objects.requireNonNull(item.sections().get(BASIC)), CREATE, create));
			assertEquals(List.of("Danger: Cobblestone × 9", "Attention: Item count: 7"), ClientPresentation.defaultLabels(mixed));
		});
	}

	@Test void markedItemAndCountLeaveTheEntireOrdinaryCandidateBudgetAvailable() throws IOException {
		withEnglishTranslations(Map.of("presentation.pingforit.type.danger.phrase", " ".repeat(64) + "%s"), () -> {
			@NotNull ClientPresentation client = new ClientPresentation(packet -> fail("HUD must not send"));
			@NotNull PresentationView item = droppedItem(Map.of(ITEM, "danger", STACK_COUNT, "attention"));
			@NotNull PresentationView extra = overLimitView(false);
			@NotNull PresentationView view = new PresentationView("dropped_item", ITEM, Map.of(
				BASIC, Objects.requireNonNull(item.sections().get(BASIC)), LATE, Objects.requireNonNull(extra.sections().get(LATE))),
				Map.of(), extra.childBlack());
			int limit = ClientConfigBounds.MAX_TARGET_INFO_LINES;
			@NotNull @Unmodifiable List<@NotNull HudProperty> candidates = client.hudProperties(view);
			assertEquals(limit + 2, candidates.size());
			assertTrue(candidates.contains(HudProperty.itemName("minecraft:cobblestone")));
			assertTrue(candidates.contains(HudProperty.itemCount("64", true)));
			@NotNull @Unmodifiable List<@NotNull String> expected = IntStream.rangeClosed(1, limit)
				.mapToObj(i -> "value_%02d".formatted(i)).toList();
			assertOrderedValues(client.labels(view), expected);
			assertOrderedValues(ClientPresentation.defaultLabels(view), expected);
		});
	}

	@Test void distinctReferencesKeepSeparateRowsEvenWhenTruncatedTextIsIdentical() throws IOException {
		@NotNull String prefix = "x".repeat(64);
		withEnglishTranslations(Map.of("presentation.pingforit.type.attention.phrase", prefix + "%s"), () -> {
			@NotNull PresentationPropertyRef type = PresentationPropertyRef.root(BASIC, "minecraft:entity.type");
			@NotNull PresentationView view = new PresentationView("entity", HEALTH, Map.of(BASIC,
				new PresentationSection(BASIC, 1, Map.of(HEALTH.fieldId(), new PresentationValue.NumberValue(5),
					MAX_HEALTH.fieldId(), new PresentationValue.NumberValue(20), type.fieldId(), new PresentationValue.Text("zombie")),
					false, Map.of(HEALTH, "attention", MAX_HEALTH, "attention", type, "danger"))));
			assertEquals(List.of(new HudProperty(HEALTH, prefix, true, true),
				new HudProperty(MAX_HEALTH, prefix, true, false),
				new HudProperty(type, "Danger: Entity type: zombie", true, false)), PresentationPropertyFormatter.hudProperties(view));
			assertEquals(List.of(prefix, prefix, "Danger: Entity type: zombie"), ClientPresentation.defaultLabels(view));
		});
	}

	@Test void kineticStressCapacityAndAvailableFormatAsSuFromTheSameProjection() throws IOException {
		withEnglishTranslations(() -> {
			var stress = PresentationPropertyRef.root(CREATE, "create:kinetic.stress");
			var capacity = PresentationPropertyRef.root(CREATE, "create:kinetic.capacity");
			var available = PresentationPropertyRef.root(CREATE, "create:kinetic.available_capacity");
			var section = new PresentationSection(CREATE, 1, Map.of(
				"create:kinetic.stress", new PresentationValue.NumberValue(12),
				"create:kinetic.capacity", new PresentationValue.NumberValue(10),
				"create:kinetic.available_capacity", new PresentationValue.NumberValue(-2)), false,
				Map.of(available, "attention"));
			assertEquals(List.of(
				"Used stress: 12 SU (120%)",
				"Attention: Available stress: -2 SU"),
				ClientPresentation.defaultLabels(new PresentationView("block", stress, Map.of(CREATE, section))));
			assertEquals(List.of(
				"Total stress capacity: 10 SU",
				"Attention: Available stress: -2 SU"),
				ClientPresentation.defaultLabels(new PresentationView("block", capacity, Map.of(CREATE, section))));
		});
	}

	@Test void kineticStressOmitsThePercentageWithoutAnAuthorizedPositiveCapacity() throws IOException {
		withEnglishTranslations(() -> {
			var stress = PresentationPropertyRef.root(CREATE, "create:kinetic.stress");
			var section = new PresentationSection(CREATE, 1,
				Map.of("create:kinetic.stress", new PresentationValue.NumberValue(12)), false);
			assertEquals(List.of("Used stress: 12 SU"),
				ClientPresentation.defaultLabels(new PresentationView("block", stress, Map.of(CREATE, section))));
			var zero = new PresentationSection(CREATE, 1, Map.of(
				"create:kinetic.stress", new PresentationValue.NumberValue(12),
				"create:kinetic.capacity", new PresentationValue.NumberValue(0)), false);
			assertEquals(List.of("Used stress: 12 SU"),
				ClientPresentation.defaultLabels(new PresentationView("block", stress, Map.of(CREATE, zero))));
		});
	}

	@Test void unrelatedPropertyFormatsStayUnchanged() throws IOException {
		withEnglishTranslations(() -> {
			var health = PresentationPropertyRef.root(BASIC, "minecraft:entity.health");
			var type = PresentationPropertyRef.root(BASIC, "minecraft:entity.type");
			var section = new PresentationSection(BASIC, 1, Map.of(
				"minecraft:entity.health", new PresentationValue.NumberValue(5),
				"minecraft:entity.max_health", new PresentationValue.NumberValue(20),
				"minecraft:entity.type", new PresentationValue.Text("minecraft:zombie")), false,
				Map.of(type, "attention"));
			assertEquals(List.of("Health: 5 / 20", "Attention: Entity type: minecraft:zombie"),
				ClientPresentation.defaultLabels(new PresentationView("entity", health, Map.of(BASIC, section))));
		});
	}

	@Test void componentValueExitKeepsTheHudTextAndTrustedComponents() throws IOException {
		withEnglishTranslations(() -> {
			var type = PresentationPropertyRef.root(BASIC, "minecraft:entity.type");
			var section = new PresentationSection(BASIC, 1,
				Map.of("minecraft:entity.type", new PresentationValue.Text("minecraft:zombie")), false,
				Map.of(type, "attention"));
			var view = new PresentationView("entity", type, Map.of(BASIC, section));

			Component value = PresentationPropertyFormatter.valueComponent(view, type);
			assertEquals("Entity type: minecraft:zombie", value.getString(),
				"the Component exit keeps the established HUD text");
			TranslatableContents format = (TranslatableContents) value.getContents();
			assertEquals("presentation.pingforit.format.text", format.getKey());
			assertEquals("Entity type", ((Component) format.getArgs()[0]).getString(),
				"the label stays a translatable component");
			assertEquals("minecraft:zombie", ((Component) format.getArgs()[1]).getString(),
				"a text value stays a bounded literal component");
		});
	}

	@Test void componentValueExitIsNullForMissingOrUnpairedValues() throws IOException {
		withEnglishTranslations(() -> {
			var health = PresentationPropertyRef.root(BASIC, "minecraft:entity.health");
			var missing = new PresentationView("entity", health, Map.of(BASIC, new PresentationSection(BASIC, 1,
				Map.of("minecraft:entity.health", new PresentationValue.NumberValue(5)), false)));
			assertNull(PresentationPropertyFormatter.valueComponent(missing, health),
				"a health value without its authorized maximum stays unavailable");
			assertNull(PresentationPropertyFormatter.valueComponent(missing,
				PresentationPropertyRef.root(BASIC, "minecraft:entity.max_health")),
				"a missing property stays unavailable");
		});
	}

	@Test void hudTextStillUsesIts48CharacterPunctuationReducer() throws IOException {
		withEnglishTranslations(() -> {
			String raw = "example:{literal}[%s]" + "long_registry_id_".repeat(6);
			var ref = PresentationPropertyRef.root(BASIC, "minecraft:entity.type");
			var view = new PresentationView("entity", ref, Map.of(BASIC, new PresentationSection(BASIC, 1,
				Map.of(ref.fieldId(), new PresentationValue.Text(raw)), false)));
			String reduced = raw.replaceAll("[\\p{Cntrl}{}\\[\\]]", " ").strip().substring(0, 48);
			assertEquals(reduced, PresentationPropertyFormatter.boundedText(raw).getString());
			assertEquals("Entity type: " + reduced, PresentationPropertyFormatter.valueComponent(view, ref).getString());
			assertEquals(List.of("Entity type: " + reduced), ClientPresentation.defaultLabels(view));
			assertFalse(reduced.contains("{"));
			assertFalse(reduced.contains("["));
			assertTrue(reduced.contains("%s"));
		});
	}

	@Test void fieldLabelFollowsLocalKeyThenAdvertisedThenHumanized() throws IOException {
		withEnglishTranslations(() -> {
			var local = PresentationPropertyRef.root(BASIC, "minecraft:entity.type");
			var advertised = PresentationPropertyRef.root("example:adapter", "example:custom_field");
			var humanized = PresentationPropertyRef.root("example:adapter", "example:mystery_field");
			var view = new PresentationView("entity", null,
				Map.of(BASIC, new PresentationSection(BASIC, 1,
					Map.of("minecraft:entity.type", new PresentationValue.Text("minecraft:zombie")), false),
					"example:adapter", new PresentationSection("example:adapter", 1,
						Map.of("example:custom_field", new PresentationValue.Text("x"),
							"example:mystery_field", new PresentationValue.Text("y")), false)),
				Map.of("example:adapter", Map.of("example:custom_field", "Advertised label")));

			assertEquals("Entity type", PresentationPropertyFormatter.fieldLabel(view, local).getString(),
				"a known local key wins");
			assertEquals("Advertised label", PresentationPropertyFormatter.fieldLabel(view, advertised).getString(),
				"an accepted advertised label is used as a bounded literal");
			assertEquals("mystery field", PresentationPropertyFormatter.fieldLabel(view, humanized).getString(),
				"an unknown field id falls back to its humanized tail");
		});
	}

	@Test void pingTypeDisplayIsTheAtomicPresentationWordColoredByTheType() {
		PingType take = PingTypeCatalog.builtIn().findById("take").orElseThrow();
		Component display = PresentationPropertyFormatter.pingTypeDisplay(take);
		TranslatableContents contents = (TranslatableContents) display.getContents();
		assertEquals("presentation.pingforit.type.take.display", contents.getKey());
		assertEquals(take.textColor(), display.getStyle().getColor().getValue(),
			"only the atomic display word carries the annotation text color");
	}

	@FunctionalInterface private interface ThrowingRunnable { void run(); }

	private static void withEnglishTranslations(ThrowingRunnable body) throws IOException {
		withEnglishTranslations(Map.of(), body);
	}

	private static void withEnglishTranslations(@Unmodifiable Map<String, String> overrides, ThrowingRunnable body) throws IOException {
		Map<String, String> english = new LinkedHashMap<>();
		try (InputStream stream = PresentationPropertyFormatterTest.class.getClassLoader()
			.getResourceAsStream("assets/pingforit/lang/en_us.json")) {
			assertNotNull(stream);
			Language.loadFromJson(stream, english::put);
		}
		english.putAll(overrides);
		Language previous = Language.getInstance();
		Language.inject(new MapLanguage(english));
		try {
			body.run();
		} finally {
			Language.inject(previous);
		}
	}

	private static final class MapLanguage extends Language {
		private final Map<String, String> translations;
		private MapLanguage(Map<String, String> translations) { this.translations = translations; }
		@Override public String getOrDefault(String key, String fallback) { return translations.getOrDefault(key, fallback); }
		@Override public boolean has(String key) { return translations.containsKey(key); }
		@Override public boolean isDefaultRightToLeft() { return false; }
		@Override public FormattedCharSequence getVisualOrder(FormattedText text) { return FormattedCharSequence.EMPTY; }
	}
}
