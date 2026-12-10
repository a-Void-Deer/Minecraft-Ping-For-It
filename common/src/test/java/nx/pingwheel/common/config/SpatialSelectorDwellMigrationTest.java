package nx.pingwheel.common.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the 0.5.2-pfi-beta1 dwell revisions, which share one ordered target
 * with the stroke revision, in raw JSON and persisted client configuration.
 */
@NotNullByDefault
class SpatialSelectorDwellMigrationTest {
	private static final String SELECTOR_KEY = "spatialSelector";
	private static final String STROKE_KEY = "stroke";
	private static final String DWELL_KEY = "dwellMillis";
	private static final String BACK_DWELL_KEY = "hoverMillis";
	private static final int LEGACY_STROKE = 50;
	private static final int REVISED_STROKE = 42;
	private static final int LEGACY_DWELL_MILLIS = 180;
	private static final int REVISED_DWELL_MILLIS = 450;
	private static final String PREVIOUS = "0.5.1-pfi-beta2";
	private static final String TARGET = "0.5.2-pfi-beta1";
	private static final String AFTER_TARGET = "0.5.2-pfi-beta2";

	@Test
	void selectorDefaultsMigrateInOneStepAcrossEveryOlderSource() {
		@Unmodifiable List<String> sourceVersions = List.of(
			"0.4.2-pfi-beta1",
			"0.5.0-pfi-beta1",
			"0.5.1-pfi-beta1",
			PREVIOUS,
			"0.5.2-pfi-beta0");

		for (String sourceVersion : sourceVersions) {
			JsonObject source = root(sourceVersion, """
				{"deadzone":18,"stroke":50,"dwellMillis":180,"hoverMillis":500,"hoverEnabled":true,
				 "unknownPreference":{"enabled":true}}
				""");
			source.add("unknownRoot", json("{\"list\":[1,null,\"x\"]}"));

			JsonObject migrated = migrate(source, ClientConfig.class, sourceVersion, TARGET);

			assertEquals(REVISED_STROKE, element(selector(migrated), STROKE_KEY).getAsInt(), sourceVersion);
			assertEquals(REVISED_DWELL_MILLIS, element(selector(migrated), DWELL_KEY).getAsInt(), sourceVersion);
			assertEquals(-1, element(selector(migrated), BACK_DWELL_KEY).getAsInt(), sourceVersion);
			assertTrue(element(selector(migrated), "hoverEnabled").getAsBoolean());
			assertEquals(TARGET, element(migrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
			assertEquals(18, element(selector(migrated), "deadzone").getAsInt());
			assertEquals(json("{\"enabled\":true}"), element(selector(migrated), "unknownPreference"));
			assertEquals(json("{\"list\":[1,null,\"x\"]}"), element(migrated, "unknownRoot"));
			assertEquals(LEGACY_STROKE, element(selector(source), STROKE_KEY).getAsInt(),
				"the raw update must not mutate its source: " + sourceVersion);
			assertEquals(LEGACY_DWELL_MILLIS, element(selector(source), DWELL_KEY).getAsInt());
			assertEquals(500, element(selector(source), BACK_DWELL_KEY).getAsInt());
			assertEquals(sourceVersion, element(source, ConfigVersionUpdater.VERSION_KEY).getAsString());
		}
	}

	@Test
	void onlyExactNestedLegacyBackDwellNumbersBecomeFollow() {
		for (String form : List.of("500", "500.0", "5e2")) {
			JsonObject source = root(PREVIOUS, "{\"hoverMillis\":" + form + ",\"dwellMillis\":\"180\"}");
			source.addProperty(BACK_DWELL_KEY, 500);
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);

			assertEquals(-1, element(selector(migrated), BACK_DWELL_KEY).getAsInt(), form);
			assertEquals(form, element(selector(source), BACK_DWELL_KEY).toString());
			assertEquals(500, element(migrated, BACK_DWELL_KEY).getAsInt(), "root-level key is not the preference");
			assertEquals(string("180"), element(selector(migrated), DWELL_KEY),
				"a non-number Entry Dwell does not suppress the Back Dwell revision");
		}

		for (String form : List.of("-1", "100", "499.99999999999999999", "500.00000000000000001",
			"650", "2000", "\"500\"", "null", "false", "[500]", "{\"value\":500}")) {
			JsonObject source = root(PREVIOUS, "{\"hoverMillis\":" + form + ",\"dwellMillis\":180}");
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);

			assertEquals(form, element(selector(migrated), BACK_DWELL_KEY).toString(), form);
			assertEquals(REVISED_DWELL_MILLIS, element(selector(migrated), DWELL_KEY).getAsInt());
		}

		JsonObject noBackDwell = migrate(root(PREVIOUS, "{\"dwellMillis\":180}"), ClientConfig.class, PREVIOUS, TARGET);
		assertFalse(selector(noBackDwell).has(BACK_DWELL_KEY), "the raw step does not inject a missing value");
	}

	@Test
	void eitherRevisionAppliesWhenTheOtherPreferenceIsAbsentOrRetained() {
		JsonObject dwellOnly = migrate(
			root(PREVIOUS, "{\"dwellMillis\":180}"), ClientConfig.class, PREVIOUS, TARGET);
		assertEquals(REVISED_DWELL_MILLIS, element(selector(dwellOnly), DWELL_KEY).getAsInt(),
			"a missing stroke must not return before the dwell revision");
		assertFalse(selector(dwellOnly).has(STROKE_KEY), "the dwell revision does not inject a stroke");

		JsonObject strokeOnly = migrate(
			root(PREVIOUS, "{\"stroke\":50}"), ClientConfig.class, PREVIOUS, TARGET);
		assertEquals(REVISED_STROKE, element(selector(strokeOnly), STROKE_KEY).getAsInt());
		assertFalse(selector(strokeOnly).has(DWELL_KEY), "the stroke revision does not inject a dwell");

		JsonObject retainedStroke = migrate(
			root(PREVIOUS, "{\"stroke\":70,\"dwellMillis\":180}"), ClientConfig.class, PREVIOUS, TARGET);
		assertEquals(70, element(selector(retainedStroke), STROKE_KEY).getAsInt(),
			"a retained stroke must not return before the dwell revision");
		assertEquals(REVISED_DWELL_MILLIS, element(selector(retainedStroke), DWELL_KEY).getAsInt());

		JsonObject retainedDwell = migrate(
			root(PREVIOUS, "{\"stroke\":50,\"dwellMillis\":230}"), ClientConfig.class, PREVIOUS, TARGET);
		assertEquals(REVISED_STROKE, element(selector(retainedDwell), STROKE_KEY).getAsInt());
		assertEquals(230, element(selector(retainedDwell), DWELL_KEY).getAsInt(),
			"a retained dwell must not suppress the stroke revision");
	}

	@Test
	void exactLegacyDwellSpellingsMigrateWhileOtherNumbersKeepTheirSourceForm() {
		@Unmodifiable List<String> legacyForms = List.of(
			"180",
			"180.0",
			"1.8e2",
			"180e0",
			"1.80E2",
			"18e1",
			"180.000");
		for (String form : legacyForms) {
			JsonObject source = root(PREVIOUS, "{\"dwellMillis\":" + form + "}");
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);

			assertEquals(REVISED_DWELL_MILLIS, element(selector(migrated), DWELL_KEY).getAsInt(), form);
			assertEquals(form, element(selector(source), DWELL_KEY).toString(),
				"the raw source keeps its original spelling");
		}

		@Unmodifiable List<String> otherNumbers = List.of(
			"80",
			"179",
			"179.999999999999999999",
			"180.000000000000000001",
			"180.0001",
			"180.5",
			"181",
			"360",
			"450");
		for (String form : otherNumbers) {
			JsonObject source = root(PREVIOUS, "{\"dwellMillis\":" + form + "}");
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);
			JsonElement dwell = element(selector(migrated), DWELL_KEY);

			assertTrue(dwell.isJsonPrimitive() && dwell.getAsJsonPrimitive().isNumber(), form);
			assertEquals(0, new BigDecimal(form).compareTo(dwell.getAsBigDecimal()), form);
			assertEquals(form, dwell.toString(),
				"a non-180 value is not truncated, rescaled or reserialized: " + form);
		}

		@Unmodifiable List<String> quotedForms = List.of("180", "1.8e2", "450");
		for (String form : quotedForms) {
			JsonObject source = root(PREVIOUS, "{\"dwellMillis\":\"" + form + "\"}");
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);

			assertEquals(string(form), element(selector(migrated), DWELL_KEY),
				"a quoted number is not a JSON number and stays untouched");
		}
	}

	@Test
	void targetAndLaterSourcesKeepIntentionalLegacyDwellValues() {
		@Unmodifiable List<String> sourceVersions = List.of(TARGET, "0.5.2-pfi-beta1a", AFTER_TARGET);
		for (String sourceVersion : sourceVersions) {
			JsonObject source = root(sourceVersion, "{\"stroke\":50,\"dwellMillis\":180,\"hoverMillis\":500}");
			JsonObject migrated = migrate(source, ClientConfig.class, sourceVersion, AFTER_TARGET);

			assertEquals(LEGACY_STROKE, element(selector(migrated), STROKE_KEY).getAsInt(), sourceVersion);
			assertEquals(LEGACY_DWELL_MILLIS, element(selector(migrated), DWELL_KEY).getAsInt(),
				"a source at or after the target keeps an intentional 180: " + sourceVersion);
			assertEquals(500, element(selector(migrated), BACK_DWELL_KEY).getAsInt(), sourceVersion);
			assertEquals(AFTER_TARGET, element(migrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
		}

		JsonObject sameVersion = migrate(
			root("0.6.0-pfi-beta1", "{\"stroke\":50,\"dwellMillis\":180}"),
			ClientConfig.class,
			"0.6.0-pfi-beta1",
			"0.6.0-pfi-beta1");
		assertEquals(LEGACY_STROKE, element(selector(sameVersion), STROKE_KEY).getAsInt());
		assertEquals(LEGACY_DWELL_MILLIS, element(selector(sameVersion), DWELL_KEY).getAsInt());
		assertEquals("0.6.0-pfi-beta1", element(sameVersion, ConfigVersionUpdater.VERSION_KEY).getAsString());
	}

	@Test
	void runningBeforeTheTargetAndServerConfigLeaveSelectorDefaultsUnchanged() {
		@Unmodifiable List<String> runningVersions = List.of("0.5.0-pfi-beta1", "0.5.1-pfi-beta1", PREVIOUS);
		for (String runningVersion : runningVersions) {
			JsonObject source = root("0.4.2-pfi-beta1", "{\"stroke\":50,\"dwellMillis\":180,\"hoverMillis\":500}");
			JsonObject migrated = migrate(source, ClientConfig.class, "0.4.2-pfi-beta1", runningVersion);

			assertEquals(LEGACY_STROKE, element(selector(migrated), STROKE_KEY).getAsInt(), runningVersion);
			assertEquals(LEGACY_DWELL_MILLIS, element(selector(migrated), DWELL_KEY).getAsInt(), runningVersion);
			assertEquals(500, element(selector(migrated), BACK_DWELL_KEY).getAsInt(), runningVersion);
			assertEquals(runningVersion, element(migrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
		}

		JsonObject serverSource = root("0.4.2-pfi-beta1", "{\"stroke\":50,\"dwellMillis\":180,\"hoverMillis\":500}");
		JsonObject serverMigrated = migrate(serverSource, ServerConfig.class, "0.4.2-pfi-beta1", TARGET);

		assertEquals(LEGACY_STROKE, element(selector(serverMigrated), STROKE_KEY).getAsInt());
		assertEquals(LEGACY_DWELL_MILLIS, element(selector(serverMigrated), DWELL_KEY).getAsInt());
		assertEquals(500, element(selector(serverMigrated), BACK_DWELL_KEY).getAsInt());
		assertEquals(TARGET, element(serverMigrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
	}

	@Test
	void missingNullNonNumberAndWrongShapesAreLeftForTheTypedLoadOrRecoveryPath() {
		@Unmodifiable List<String> selectorForms = List.of(
			"{}",
			"null",
			"[]",
			"\"180\"",
			"{\"dwellMillis\":null}",
			"{\"dwellMillis\":\"180\"}",
			"{\"dwellMillis\":true}",
			"{\"dwellMillis\":[180]}",
			"{\"dwellMillis\":{\"value\":180}}");
		for (String selectorForm : selectorForms) {
			JsonObject source = json("{\"pingforit-version\":\"" + PREVIOUS
				+ "\",\"spatialSelector\":" + selectorForm + "}");
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);

			assertEquals(element(source, SELECTOR_KEY), element(migrated, SELECTOR_KEY),
				"the raw step must not coerce or repair " + selectorForm);
			assertEquals(TARGET, element(migrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
		}

		JsonObject noSelector = json("{\"pingforit-version\":\"" + PREVIOUS + "\"}");
		JsonObject noSelectorMigrated = migrate(noSelector, ClientConfig.class, PREVIOUS, TARGET);
		assertFalse(noSelectorMigrated.has(SELECTOR_KEY), "the raw step must not inject a selector object");

		JsonObject malformedStroke = migrate(
			root(PREVIOUS, "{\"stroke\":\"50\",\"dwellMillis\":180}"), ClientConfig.class, PREVIOUS, TARGET);
		assertEquals(string("50"), element(selector(malformedStroke), STROKE_KEY),
			"an undecodable stroke stays available to typed recovery");
		assertEquals(REVISED_DWELL_MILLIS, element(selector(malformedStroke), DWELL_KEY).getAsInt(),
			"a malformed stroke must not block the dwell revision");

		JsonObject malformedDwell = migrate(
			root(PREVIOUS, "{\"stroke\":50,\"dwellMillis\":\"180\"}"), ClientConfig.class, PREVIOUS, TARGET);
		assertEquals(REVISED_STROKE, element(selector(malformedDwell), STROKE_KEY).getAsInt());
		assertEquals(string("180"), element(selector(malformedDwell), DWELL_KEY),
			"a quoted dwell stays available to typed recovery");

		JsonObject rootLevelNames = json("{\"pingforit-version\":\"" + PREVIOUS + "\","
			+ "\"dwellMillis\":180,\"stroke\":50,"
			+ "\"spatialSelector\":{\"dwellMillis\":180}}");
		JsonObject rootLevelMigrated = migrate(rootLevelNames, ClientConfig.class, PREVIOUS, TARGET);

		assertEquals(LEGACY_DWELL_MILLIS, element(rootLevelMigrated, DWELL_KEY).getAsInt(),
			"a root-level member with the same name is not the nested preference");
		assertEquals(LEGACY_STROKE, element(rootLevelMigrated, STROKE_KEY).getAsInt());
		assertEquals(REVISED_DWELL_MILLIS, element(selector(rootLevelMigrated), DWELL_KEY).getAsInt());
	}

	@Test
	void handlerMigratesSelectorDefaultsInOneGuardedWriteback(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("client.json");
		Files.writeString(path, """
			{"pingforit-version":"0.5.1-pfi-beta2",
			 "pingVolume":37,
			 "stroke":50,
			 "dwellMillis":230,
			 "unknownRoot":{"enabled":true},
			 "spatialSelector":{"deadzone":18,"stroke":50,"dwellMillis":180,"hoverMillis":5e2,"hoverEnabled":true,
			  "unknownPreference":{"enabled":true}}}
			""", StandardCharsets.UTF_8);

		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		handler.load();

		var migrated = handler.getConfig().getSpatialSelector().snapshot();
		assertEquals(REVISED_STROKE, migrated.stroke());
		assertEquals(REVISED_DWELL_MILLIS, migrated.dwellMillis());
		assertEquals(-1, migrated.hoverMillis());
		assertEquals(REVISED_DWELL_MILLIS, migrated.effectiveBackDwellMillis());
		assertFalse(migrated.gestureAwarenessEnabled());
		assertTrue(migrated.backGestureAwarenessDisabled());
		assertEquals(37, handler.getConfig().getPingVolume());

		JsonObject persisted = read(path);
		assertEquals(TARGET, element(persisted, ConfigVersionUpdater.VERSION_KEY).getAsString());
		assertEquals(REVISED_STROKE, element(selector(persisted), STROKE_KEY).getAsInt());
		assertEquals(REVISED_DWELL_MILLIS, element(selector(persisted), DWELL_KEY).getAsInt());
		assertEquals(-1, element(selector(persisted), BACK_DWELL_KEY).getAsInt());
		assertTrue(element(selector(persisted), "hoverEnabled").getAsBoolean());
		assertEquals(LEGACY_STROKE, element(persisted, STROKE_KEY).getAsInt(),
			"a root-level member with the same name is not the nested preference");
		assertEquals(230, element(persisted, DWELL_KEY).getAsInt());
		assertEquals(18, element(selector(persisted), "deadzone").getAsInt());
		assertEquals(json("{\"enabled\":true}"), element(selector(persisted), "unknownPreference"));
		assertTrue(element(element(persisted, "unknownRoot").getAsJsonObject(), "enabled").getAsBoolean());
		assertNoBackup(directory);

		ConfigHandler<ClientConfig> reloaded = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		reloaded.load();
		assertEquals(migrated, reloaded.getConfig().getSpatialSelector().snapshot());
	}

	@Test
	void handlerRetainsExplicitNonLegacyDwellsAndMigratesTheStroke(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("client-custom-dwell.json");
		Files.writeString(path, "{\"pingforit-version\":\"" + PREVIOUS + "\","
			+ "\"spatialSelector\":{\"stroke\":50,\"dwellMillis\":450,\"hoverMillis\":650,"
			+ "\"unknownPreference\":{\"enabled\":true}},\"unknown\":true}", StandardCharsets.UTF_8);

		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		handler.load();

		assertEquals(REVISED_STROKE, handler.getConfig().getSpatialSelector().getStroke());
		assertEquals(REVISED_DWELL_MILLIS, handler.getConfig().getSpatialSelector().getDwellMillis(),
			"a non-legacy dwell is retained in memory");
		assertEquals(650, handler.getConfig().getSpatialSelector().snapshot().effectiveBackDwellMillis());

		JsonObject persisted = read(path);
		assertEquals(TARGET, element(persisted, ConfigVersionUpdater.VERSION_KEY).getAsString());
		assertEquals(REVISED_STROKE, element(selector(persisted), STROKE_KEY).getAsInt());
		assertEquals(REVISED_DWELL_MILLIS, element(selector(persisted), DWELL_KEY).getAsInt(),
			"a non-legacy dwell is retained on disk");
		assertEquals(650, element(selector(persisted), BACK_DWELL_KEY).getAsInt());
		assertEquals(json("{\"enabled\":true}"), element(selector(persisted), "unknownPreference"));
		assertTrue(element(persisted, "unknown").getAsBoolean());
		assertNoBackup(directory);

		ConfigHandler<ClientConfig> reloaded = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		reloaded.load();
		assertEquals(REVISED_DWELL_MILLIS, reloaded.getConfig().getSpatialSelector().getDwellMillis());
		assertEquals(REVISED_STROKE, reloaded.getConfig().getSpatialSelector().getStroke());
		assertEquals(650, reloaded.getConfig().getSpatialSelector().getHoverMillis());
	}

	@Test
	void sameVersionExplicitFiveHundredSurvivesLoadAnOrdinarySaveAndReload(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("client-explicit-500.json");
		String source = root(TARGET, "{\"dwellMillis\":651,\"hoverMillis\":500}").toString();
		Files.writeString(path, source, StandardCharsets.UTF_8);
		var handler = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		handler.load();
		assertEquals(500, handler.getConfig().getSpatialSelector().snapshot().effectiveBackDwellMillis());
		assertEquals(source, Files.readString(path));

		handler.getConfig().getSpatialSelector().setDwellMillis(190);
		assertTrue(handler.saveSafely());
		assertEquals(500, element(selector(read(path)), BACK_DWELL_KEY).getAsInt());
		handler.load();
		assertEquals(190, handler.getConfig().getSpatialSelector().getDwellMillis());
		assertEquals(500, handler.getConfig().getSpatialSelector().snapshot().effectiveBackDwellMillis());
		assertNoBackup(directory);
	}

	@Test
	void freshInstallPersistsFollowAndKeepsFollowingAfterEntryDwellIsEdited(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("client-fresh.json");
		var handler = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		handler.load();
		var defaults = handler.getConfig().getSpatialSelector().snapshot();
		JsonObject saved = read(path);
		assertFalse(defaults.gestureAwarenessEnabled());
		assertFalse(defaults.backGestureAwarenessDisabled());
		assertEquals(defaults.dwellMillis(), defaults.effectiveBackDwellMillis());
		assertEquals(TARGET, element(saved, ConfigVersionUpdater.VERSION_KEY).getAsString());
		assertEquals(-1, element(selector(saved), BACK_DWELL_KEY).getAsInt());

		handler.getConfig().getSpatialSelector().setDwellMillis(651);
		assertTrue(handler.saveSafely());
		assertEquals(-1, element(selector(read(path)), BACK_DWELL_KEY).getAsInt());
		handler.load();
		var reloaded = handler.getConfig().getSpatialSelector().snapshot();
		assertEquals(-1, reloaded.hoverMillis());
		assertEquals(651, reloaded.effectiveBackDwellMillis());
		assertNoBackup(directory);
	}

	private static JsonObject migrate(
		JsonObject source,
		Class<? extends IConfig> configType,
		String sourceVersion,
		String runningVersion) {
		return ConfigVersionUpdater.update(
			source,
			configType,
			PingForItVersion.parse(sourceVersion),
			PingForItVersion.parse(runningVersion)).root();
	}

	private static JsonObject root(String version, String selectorJson) {
		return json("{\"pingforit-version\":\"" + version + "\",\"pingVolume\":37,"
			+ "\"spatialSelector\":" + selectorJson + "}");
	}

	private static JsonObject selector(JsonObject root) {
		return element(root, SELECTOR_KEY).getAsJsonObject();
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static JsonElement string(String value) {
		return new JsonPrimitive(value);
	}

	private static JsonElement element(JsonObject root, String key) {
		@Nullable JsonElement value = root.get(key);
		assertNotNull(value, "missing JSON member " + key);
		return Objects.requireNonNull(value);
	}

	private static JsonObject read(Path path) throws IOException {
		return json(Files.readString(path, StandardCharsets.UTF_8));
	}

	private static void assertNoBackup(Path directory) throws IOException {
		try (var paths = Files.list(directory)) {
			assertFalse(paths.anyMatch(path -> path.getFileName().toString().contains(".broken-")));
		}
	}
}
