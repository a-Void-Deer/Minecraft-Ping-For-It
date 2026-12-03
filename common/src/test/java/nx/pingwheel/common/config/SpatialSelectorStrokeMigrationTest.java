package nx.pingwheel.common.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 0.5.2-pfi-beta1 step revises only an exact nested
 * {@code spatialSelector.stroke} JSON number 50 to the revised default 32. The
 * ordered step condition scopes the rewrite to a stored version older than the
 * step target while the running version includes that target. The step never
 * injects a selector or member, coerces strings, or truncates another number;
 * model initialization, typed deserialization and invalid-file recovery remain
 * the existing owners of missing, null and malformed input.
 */
@NotNullByDefault
class SpatialSelectorStrokeMigrationTest {
	private static final String SELECTOR_KEY = "spatialSelector";
	private static final String STROKE_KEY = "stroke";
	private static final int LEGACY_STROKE = 50;
	private static final int REVISED_STROKE = 32;
	private static final String PREVIOUS = "0.5.1-pfi-beta2";
	private static final String TARGET = "0.5.2-pfi-beta1";
	private static final String AFTER_TARGET = "0.5.2-pfi-beta2";

	@Test
	void anExactFiftyMigratesAcrossASkippedUpgradeAndPreservesOtherMembers() {
		@Unmodifiable List<String> sourceVersions = List.of(
			"0.4.2-pfi-beta1",
			"0.5.0-pfi-beta1",
			"0.5.1-pfi-beta1",
			PREVIOUS,
			"0.5.2-pfi-beta0");

		for (String sourceVersion : sourceVersions) {
			JsonObject source = root(sourceVersion, """
				{"deadzone":18,"stroke":50,"dwellMillis":230,
				 "unknownPreference":{"enabled":true}}
				""");
			source.add("unknownRoot", json("{\"list\":[1,null,\"x\"]}"));

			JsonObject migrated = migrate(source, ClientConfig.class, sourceVersion, TARGET);

			assertEquals(REVISED_STROKE, element(selector(migrated), STROKE_KEY).getAsInt(), sourceVersion);
			assertEquals(TARGET, element(migrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
			assertEquals(18, element(selector(migrated), "deadzone").getAsInt());
			assertEquals(230, element(selector(migrated), "dwellMillis").getAsInt());
			assertEquals(json("{\"enabled\":true}"), element(selector(migrated), "unknownPreference"));
			assertEquals(json("{\"list\":[1,null,\"x\"]}"), element(migrated, "unknownRoot"));
			assertEquals(LEGACY_STROKE, element(selector(source), STROKE_KEY).getAsInt(),
				"the raw update must not mutate its source: " + sourceVersion);
			assertEquals(sourceVersion, element(source, ConfigVersionUpdater.VERSION_KEY).getAsString());
		}

		JsonObject laterRunning = migrate(
			root(PREVIOUS, "{\"stroke\":50}"),
			ClientConfig.class,
			PREVIOUS,
			AFTER_TARGET);
		assertEquals(REVISED_STROKE, element(selector(laterRunning), STROKE_KEY).getAsInt());
		assertEquals(AFTER_TARGET, element(laterRunning, ConfigVersionUpdater.VERSION_KEY).getAsString());
	}

	@Test
	void exactFiftySpellingsMigrateWhileOtherNumbersKeepTheirSourceForm() {
		@Unmodifiable List<String> fiftyForms = List.of(
			"50",
			"50.0",
			"5e1",
			"50e0",
			"5.0E1",
			"0.5e2",
			"50.000");
		for (String form : fiftyForms) {
			JsonObject source = root(PREVIOUS, "{\"stroke\":" + form + "}");
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);

			assertEquals(REVISED_STROKE, element(selector(migrated), STROKE_KEY).getAsInt(), form);
			assertEquals(form, element(selector(source), STROKE_KEY).toString(),
				"the raw source keeps its original spelling");
		}

		@Unmodifiable List<String> otherNumbers = List.of(
			"32",
			"49",
			"49.999999999999999999",
			"50.000000000000000001",
			"50.0001",
			"50.5",
			"51",
			"85");
		for (String form : otherNumbers) {
			JsonObject source = root(PREVIOUS, "{\"stroke\":" + form + "}");
			JsonObject migrated = migrate(source, ClientConfig.class, PREVIOUS, TARGET);
			JsonElement stroke = element(selector(migrated), STROKE_KEY);

			assertTrue(stroke.isJsonPrimitive() && stroke.getAsJsonPrimitive().isNumber(), form);
			assertEquals(0, new BigDecimal(form).compareTo(stroke.getAsBigDecimal()), form);
			assertEquals(form, stroke.toString(),
				"a non-50 value is not truncated, rescaled or reserialized: " + form);
		}
	}

	@Test
	void targetAndLaterSourcesKeepAnIntentionalFifty() {
		@Unmodifiable List<String> sourceVersions = List.of(TARGET, "0.5.2-pfi-beta1a", AFTER_TARGET);
		for (String sourceVersion : sourceVersions) {
			JsonObject source = root(sourceVersion, "{\"stroke\":50}");
			JsonObject migrated = migrate(source, ClientConfig.class, sourceVersion, AFTER_TARGET);

			assertEquals(LEGACY_STROKE, element(selector(migrated), STROKE_KEY).getAsInt(),
				"a source at or after the target keeps an intentional 50: " + sourceVersion);
			assertEquals(AFTER_TARGET, element(migrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
		}

		JsonObject sameVersion = migrate(
			root("0.6.0-pfi-beta1", "{\"stroke\":50}"),
			ClientConfig.class,
			"0.6.0-pfi-beta1",
			"0.6.0-pfi-beta1");
		assertEquals(LEGACY_STROKE, element(selector(sameVersion), STROKE_KEY).getAsInt());
		assertEquals("0.6.0-pfi-beta1", element(sameVersion, ConfigVersionUpdater.VERSION_KEY).getAsString());
	}

	@Test
	void runningBeforeTheTargetAndServerConfigLeaveTheStrokeUnchanged() {
		@Unmodifiable List<String> runningVersions = List.of("0.5.0-pfi-beta1", "0.5.1-pfi-beta1", PREVIOUS);
		for (String runningVersion : runningVersions) {
			JsonObject source = root("0.4.2-pfi-beta1", "{\"stroke\":50}");
			JsonObject migrated = migrate(source, ClientConfig.class, "0.4.2-pfi-beta1", runningVersion);

			assertEquals(LEGACY_STROKE, element(selector(migrated), STROKE_KEY).getAsInt(), runningVersion);
			assertEquals(runningVersion, element(migrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
		}

		JsonObject serverSource = root("0.4.2-pfi-beta1", "{\"stroke\":50}");
		JsonObject serverMigrated = migrate(serverSource, ServerConfig.class, "0.4.2-pfi-beta1", TARGET);

		assertEquals(LEGACY_STROKE, element(selector(serverMigrated), STROKE_KEY).getAsInt());
		assertEquals(TARGET, element(serverMigrated, ConfigVersionUpdater.VERSION_KEY).getAsString());
	}

	@Test
	void missingNullAndNonNumberInputIsLeftForTheTypedLoadOrRecoveryPath() {
		@Unmodifiable List<String> selectorForms = List.of(
			"{}",
			"null",
			"[]",
			"{\"stroke\":null}",
			"{\"stroke\":\"50\"}",
			"{\"stroke\":true}",
			"{\"stroke\":[50]}",
			"{\"stroke\":{\"value\":50}}");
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

		assertFalse(noSelectorMigrated.has(SELECTOR_KEY),
			"the raw step must not inject a selector object");
	}

	@Test
	void handlerPersistsTheRevisionOnceAndKeepsALaterIntentionalFifty(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("client.json");
		Files.writeString(path, """
			{"pingforit-version":"0.5.1-pfi-beta2",
			 "pingVolume":37,
			 "stroke":50,
			 "unknownRoot":{"enabled":true},
			 "spatialSelector":{"deadzone":18,"stroke":50,
			  "unknownPreference":{"enabled":true}}}
			""", StandardCharsets.UTF_8);

		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		handler.load();

		assertEquals(REVISED_STROKE, handler.getConfig().getSpatialSelector().getStroke());
		assertEquals(37, handler.getConfig().getPingVolume());

		JsonObject persisted = read(path);
		assertEquals(TARGET, element(persisted, ConfigVersionUpdater.VERSION_KEY).getAsString());
		assertEquals(REVISED_STROKE, element(selector(persisted), STROKE_KEY).getAsInt());
		assertEquals(LEGACY_STROKE, element(persisted, STROKE_KEY).getAsInt(),
			"a root-level member with the same name is not the nested preference");
		assertEquals(18, element(selector(persisted), "deadzone").getAsInt());
		assertEquals(json("{\"enabled\":true}"), element(selector(persisted), "unknownPreference"));
		assertTrue(element(element(persisted, "unknownRoot").getAsJsonObject(), "enabled").getAsBoolean());
		assertNoBackup(directory);

		byte @Unmodifiable [] migratedBytes = Files.readAllBytes(path);
		ConfigHandler<ClientConfig> reloaded = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		reloaded.load();
		assertEquals(REVISED_STROKE, reloaded.getConfig().getSpatialSelector().getStroke());
		assertTrue(reloaded.saveSafely());
		assertArrayEquals(migratedBytes, Files.readAllBytes(path),
			"a same-version load does not rerun the revision");

		reloaded.getConfig().getSpatialSelector().setStroke(LEGACY_STROKE);
		assertTrue(reloaded.saveSafely());
		assertEquals(LEGACY_STROKE, element(selector(read(path)), STROKE_KEY).getAsInt(),
			"the value selected at the target version is intentional and is not revised again");

		ConfigHandler<ClientConfig> reselected = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		reselected.load();
		assertEquals(LEGACY_STROKE, reselected.getConfig().getSpatialSelector().getStroke());
		assertEquals(TARGET, element(read(path), ConfigVersionUpdater.VERSION_KEY).getAsString());
	}

	@Test
	void handlerKeepsANonFiftyStrokeThroughTheVersionUpgrade(@TempDir Path directory) throws IOException {
		Path path = directory.resolve("client-custom-stroke.json");
		Files.writeString(path, "{\"pingforit-version\":\"" + PREVIOUS + "\","
			+ "\"spatialSelector\":{\"stroke\":49},\"unknown\":true}", StandardCharsets.UTF_8);

		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		handler.load();

		assertEquals(49, handler.getConfig().getSpatialSelector().getStroke());
		JsonObject persisted = read(path);
		assertEquals(49, element(selector(persisted), STROKE_KEY).getAsInt());
		assertEquals(TARGET, element(persisted, ConfigVersionUpdater.VERSION_KEY).getAsString());
		assertTrue(element(persisted, "unknown").getAsBoolean());

		ConfigHandler<ClientConfig> reloaded = new ConfigHandler<>(ClientConfig.class, path, TARGET);
		reloaded.load();
		assertEquals(49, reloaded.getConfig().getSpatialSelector().getStroke());
	}

	@Test
	void handlerRunningBeforeTheTargetKeepsTheBytesAndTheFifty(@TempDir Path directory) throws IOException {
		Path path = directory.resolve("client-before-target.json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + PREVIOUS + "\","
			+ "\"spatialSelector\":{\"stroke\":50}}\n").getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);

		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, PREVIOUS);
		handler.load();

		assertEquals(LEGACY_STROKE, handler.getConfig().getSpatialSelector().getStroke());
		assertArrayEquals(original, Files.readAllBytes(path),
			"the running version does not include the migration target");
		assertEquals(PREVIOUS, element(read(path), ConfigVersionUpdater.VERSION_KEY).getAsString());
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
