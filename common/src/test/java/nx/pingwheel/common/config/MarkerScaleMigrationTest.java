package nx.pingwheel.common.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The retired integer ping percentage becomes five independent exact
 * multipliers through shared shape normalization and guarded writeback.
 */
@NotNullByDefault
class MarkerScaleMigrationTest {
	private static final String CURRENT = "1.0.0-pfi-beta1";
	private static final String OLDER = "0.5.1-pfi-beta1";
	private static final String LEGACY_KEY = "pingSize";
	private static final @Unmodifiable List<String> SCALE_KEYS = List.of(
		"pingIconScale",
		"pingTargetTextScale",
		"pingDistanceTextScale",
		"pingExtraTextScale",
		"pingAuthorLabelScale");

	static Stream<Arguments> legacyMigrations() {
		return Stream.of(
			Arguments.of(CURRENT, "500", "5"),
			Arguments.of(CURRENT, "400", "4"),
			Arguments.of(CURRENT, "137", "1.37"),
			Arguments.of(CURRENT, "\"137\"", "1.37"),
			Arguments.of(CURRENT, "137.5", "1.375"),
			Arguments.of(CURRENT, "150", "1.5"),
			Arguments.of(CURRENT, "\"1.5e2\"", "1.5"),
			Arguments.of(CURRENT, "0", "0.1"),
			Arguments.of(CURRENT, "-25", "0.1"),
			Arguments.of(CURRENT, "2001", "20"),
			Arguments.of(CURRENT, "1e2147483647", "20"),
			Arguments.of(CURRENT, "1e-2147483647", "0.1"),
			Arguments.of(OLDER, "150", "1.5"));
	}

	@ParameterizedTest(name = "{0} pingSize {1} -> {2}")
	@MethodSource("legacyMigrations")
	void legacyPercentageMigratesAcrossSameAndOlderVersions(
		String version, String legacyJson, String expected, @TempDir Path directory) throws IOException {
		Path path = directory.resolve("legacy.json");
		Files.writeString(path, "{\"pingforit-version\":\"" + version + "\",\"pingVolume\":37,"
			+ "\"unknown\":{\"same\":true},\"pingSize\":" + legacyJson + "}\n", StandardCharsets.UTF_8);
		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, CURRENT);

		handler.load();

		assertAllScales(handler.getConfig(), expected);
		JsonObject persisted = read(path);
		assertEquals(CURRENT, element(persisted, ConfigVersionUpdater.VERSION_KEY).getAsString());
		assertFalse(persisted.has(LEGACY_KEY));
		assertTrue(element(element(persisted, "unknown").getAsJsonObject(), "same").getAsBoolean());
		for (String key : SCALE_KEYS) assertNumberEquals(expected, element(persisted, key), key);
		assertNoBackup(directory);

		ConfigHandler<ClientConfig> reloaded = new ConfigHandler<>(ClientConfig.class, path, CURRENT);
		reloaded.load();
		assertAllScales(reloaded.getConfig(), expected);
	}

	@Test
	void existingNewKeysWinWhileMissingKeysFillAndAllPresentOldValuesNeedNoConversion(@TempDir Path directory)
		throws IOException {
		Path partial = directory.resolve("partial.json");
		Files.writeString(partial, """
			{"pingforit-version":"%s","pingVolume":37,"pingSize":137,
			 "pingTargetTextScale":7.25,"pingAuthorLabelScale":0.35,"unknown":{"keep":true}}
			""".formatted(CURRENT), StandardCharsets.UTF_8);
		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, partial, CURRENT);
		handler.load();
		ClientConfig loaded = handler.getConfig();
		assertDecimalEquals(new BigDecimal("1.37"), loaded.getPingIconScale(), "filled icon");
		assertDecimalEquals(new BigDecimal("1.37"), loaded.getPingDistanceTextScale(), "filled distance");
		assertDecimalEquals(new BigDecimal("1.37"), loaded.getPingExtraTextScale(), "filled extra");
		assertDecimalEquals(new BigDecimal("7.25"), loaded.getPingTargetTextScale(), "existing target");
		assertDecimalEquals(new BigDecimal("0.35"), loaded.getPingAuthorLabelScale(), "existing author");
		JsonObject persisted = read(partial);
		assertFalse(persisted.has(LEGACY_KEY));
		assertTrue(element(element(persisted, "unknown").getAsJsonObject(), "keep").getAsBoolean());

		int index = 0;
		for (String legacy : List.of("137", "{}", "null", "\"not-a-number\"")) {
			Path path = directory.resolve("all-present-" + index++ + ".json");
			Files.writeString(path, """
				{"pingforit-version":"%s","pingSize":%s,
				 "pingIconScale":0.1,"pingTargetTextScale":0.35,"pingDistanceTextScale":1.37,
				 "pingExtraTextScale":7.25,"pingAuthorLabelScale":20,"unknown":true}
				""".formatted(CURRENT, legacy), StandardCharsets.UTF_8);
			var allPresent = new ConfigHandler<>(ClientConfig.class, path, CURRENT);
			allPresent.load();
			ClientConfig allPresentConfig = allPresent.getConfig();
			assertDecimalEquals(new BigDecimal("0.1"), allPresentConfig.getPingIconScale(), legacy);
			assertDecimalEquals(new BigDecimal("0.35"), allPresentConfig.getPingTargetTextScale(), legacy);
			assertDecimalEquals(new BigDecimal("1.37"), allPresentConfig.getPingDistanceTextScale(), legacy);
			assertDecimalEquals(new BigDecimal("7.25"), allPresentConfig.getPingExtraTextScale(), legacy);
			assertDecimalEquals(new BigDecimal("20"), allPresentConfig.getPingAuthorLabelScale(), legacy);
			assertFalse(read(path).has(LEGACY_KEY));
			assertNoBackup(directory);
		}
	}

	@Test
	void sameVersionWithoutLegacyKeyDoesNotRewriteOrInjectDefaults(@TempDir Path directory) throws IOException {
		Path path = directory.resolve("no-legacy.json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + CURRENT
			+ "\",\"pingVolume\":37,\"pingTargetTextScale\":7.25,\"unknown\":true}\n")
			.getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);
		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, CURRENT);

		handler.load();

		assertEquals(new ClientConfig().getPingIconScale(), handler.getConfig().getPingIconScale());
		assertDecimalEquals(new BigDecimal("7.25"), handler.getConfig().getPingTargetTextScale(), "existing scale");
		assertArrayEquals(original, Files.readAllBytes(path));
		assertTrue(handler.saveSafely());
		assertArrayEquals(original, Files.readAllBytes(path));
		assertNoBackup(directory);
	}

	@Test
	void futureVersionWithLegacyKeyKeepsItsBytesAndProtection(@TempDir Path directory) throws IOException {
		Path path = directory.resolve("future.json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"9.9.9-pfi-beta1\","
			+ "\"pingSize\":137,\"unknown\":true}\n").getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);
		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, CURRENT);

		handler.load();

		assertEquals(new ClientConfig(), handler.getConfig());
		assertArrayEquals(original, Files.readAllBytes(path));
		assertFalse(handler.saveSafely());
		handler.resetToDefaults();
		assertArrayEquals(original, Files.readAllBytes(path));
		assertNoBackup(directory);
	}

	@Test
	void invalidNewOrLegacyShapesStillUseClientBackupAndResetRecovery(@TempDir Path directory) throws IOException {
		@Unmodifiable List<String> invalidDocuments = List.of(
			"{\"pingforit-version\":\"" + CURRENT + "\",\"pingSize\":137,\"pingIconScale\":{}}",
			"{\"pingforit-version\":\"" + CURRENT + "\",\"pingSize\":{}}",
			"{\"pingforit-version\":\"" + CURRENT + "\",\"pingSize\":\"not-a-number\"}");
		int index = 0;
		for (String document : invalidDocuments) {
			Path path = directory.resolve("invalid-" + index++ + ".json");
			byte @Unmodifiable [] original = document.getBytes(StandardCharsets.UTF_8);
			Files.write(path, original);
			ConfigHandler<ClientConfig> handler = new ConfigHandler<>(ClientConfig.class, path, CURRENT);

			handler.load();

			assertEquals(new ClientConfig(), handler.getConfig());
			String recovered = Files.readString(path, StandardCharsets.UTF_8);
			assertTrue(recovered.startsWith("// Previous config had an error."));
			assertTrue(recovered.contains("// Error reason: parser failure"), recovered);
			JsonObject resetRoot = JsonParser.parseString(recovered.split("\\R", 4)[3]).getAsJsonObject();
			assertFalse(resetRoot.has(LEGACY_KEY));
			Path backup = findBackup(directory, path);
			assertArrayEquals(original, Files.readAllBytes(backup));
		}
	}

	@Test
	void failedWritebackRetainsMigrationAndRetryHonorsTheChangedSourceGuard(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("writeback.json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + CURRENT
			+ "\",\"pingVolume\":37,\"pingSize\":137,\"unknown\":true}\n").getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);
		AtomicBoolean failWrite = new AtomicBoolean(true);
		ConfigHandler<ClientConfig> handler = new ConfigHandler<>(
			ClientConfig.class,
			path,
			(source, backup, bytes) -> fail("a valid migration must not enter invalid-file recovery"),
			CURRENT,
			(destination, serialized) -> {
				if (failWrite.get()) throw new IOException("injected migration write failure");
				Files.writeString(destination, serialized, StandardCharsets.UTF_8);
			});

		handler.load();

		assertAllScales(handler.getConfig(), "1.37");
		assertArrayEquals(original, Files.readAllBytes(path));
		failWrite.set(false);
		assertTrue(handler.saveSafely());
		assertFalse(read(path).has(LEGACY_KEY));
		assertTrue(element(read(path), "unknown").getAsBoolean());

		Files.write(path, original);
		failWrite.set(true);
		handler.load();
		byte @Unmodifiable [] external = ("{\"pingforit-version\":\"" + CURRENT
			+ "\",\"pingVolume\":99,\"pingIconScale\":7,\"external\":true}\n").getBytes(StandardCharsets.UTF_8);
		Files.write(path, external);
		failWrite.set(false);

		assertFalse(handler.saveSafely());
		assertArrayEquals(external, Files.readAllBytes(path));
		assertEquals(99, handler.getConfig().getPingVolume());
		assertDecimalEquals(new BigDecimal("7"), handler.getConfig().getPingIconScale(), "external icon");
		assertDecimalEquals(new ClientConfig().getPingTargetTextScale(),
			handler.getConfig().getPingTargetTextScale(), "external default");
		assertTrue(handler.saveSafely());
		assertArrayEquals(external, Files.readAllBytes(path));
		assertNoBackup(directory);
	}

	private static void assertAllScales(ClientConfig config, String expected) {
		BigDecimal expectedValue = new BigDecimal(expected);
		assertDecimalEquals(expectedValue, config.getPingIconScale(), "pingIconScale");
		assertDecimalEquals(expectedValue, config.getPingTargetTextScale(), "pingTargetTextScale");
		assertDecimalEquals(expectedValue, config.getPingDistanceTextScale(), "pingDistanceTextScale");
		assertDecimalEquals(expectedValue, config.getPingExtraTextScale(), "pingExtraTextScale");
		assertDecimalEquals(expectedValue, config.getPingAuthorLabelScale(), "pingAuthorLabelScale");
	}

	private static void assertNumberEquals(String expected, JsonElement value, String message) {
		assertTrue(value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), message);
		assertDecimalEquals(new BigDecimal(expected), value.getAsBigDecimal(), message);
	}

	private static void assertDecimalEquals(BigDecimal expected, BigDecimal actual, String message) {
		assertEquals(0, expected.compareTo(actual), message + ": expected " + expected + " but was " + actual);
	}

	private static JsonObject read(Path path) throws IOException {
		return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
	}

	private static JsonElement element(JsonObject root, String key) {
		@Nullable JsonElement value = root.get(key);
		assertNotNull(value, "missing JSON member " + key);
		return Objects.requireNonNull(value);
	}

	private static Path findBackup(Path directory, Path configPath) throws IOException {
		String prefix = configPath.getFileName().toString() + ".broken-";
		try (var paths = Files.list(directory)) {
			@Unmodifiable List<Path> matches = paths
				.filter(path -> path.getFileName().toString().startsWith(prefix))
				.toList();
			assertEquals(1, matches.size(), "expected one backup for " + configPath);
			return matches.getFirst();
		}
	}

	private static void assertNoBackup(Path directory) throws IOException {
		try (var paths = Files.list(directory)) {
			assertFalse(paths.anyMatch(path -> path.getFileName().toString().contains(".broken-")));
		}
	}
}
