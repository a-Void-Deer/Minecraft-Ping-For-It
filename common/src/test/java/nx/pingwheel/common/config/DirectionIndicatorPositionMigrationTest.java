package nx.pingwheel.common.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The retired direction-indicator visibility boolean maps to the position enum
 * through the shared shape normalization and guarded writeback paths.
 */
@NotNullByDefault
class DirectionIndicatorPositionMigrationTest {
	private static final String CURRENT_VERSION = "0.5.1-pfi-beta2";
	private static final String OLDER_VERSION = "0.5.1-pfi-beta1";
	private static final String LEGACY_KEY = "directionIndicatorVisible";
	private static final String POSITION_KEY = "directionIndicatorPosition";
	private static final String UNKNOWN_JSON = "{\"list\":[1,true,\"x\"]}";

	@Test
	void legacyVisibilityMapsAcrossSameAndOlderVersions(@TempDir Path directory) throws IOException {
		int index = 0;
		for (LegacyCase probe : List.of(
			new LegacyCase(CURRENT_VERSION, "false", DirectionIndicatorPosition.OFF),
			new LegacyCase(CURRENT_VERSION, "true", DirectionIndicatorPosition.CROSSHAIR),
			new LegacyCase(CURRENT_VERSION, "null", DirectionIndicatorPosition.CROSSHAIR),
			new LegacyCase(CURRENT_VERSION, "\"TrUe\"", DirectionIndicatorPosition.CROSSHAIR),
			new LegacyCase(OLDER_VERSION, "false", DirectionIndicatorPosition.OFF),
			new LegacyCase(OLDER_VERSION, "true", DirectionIndicatorPosition.CROSSHAIR))) {
			Path path = directory.resolve("legacy-" + index++ + ".json");
			Files.writeString(path,
				root(probe.version(), legacy(probe.literal())).toString(),
				StandardCharsets.UTF_8);

			ConfigHandler<ClientConfig> handler = client(path);
			handler.load();

			assertEquals(probe.position(), handler.getConfig().getDirectionIndicatorPosition());
			assertNormalizedWriteback(read(path), probe.position());
		}
	}

	@Test
	void presentPositionKeyWinsOverLegacyValues(@TempDir Path directory) throws IOException {
		int index = 0;
		for (BothKeysCase probe : List.of(
			new BothKeysCase("\"OFF\"", "true", DirectionIndicatorPosition.OFF),
			new BothKeysCase("\"CROSSHAIR\"", "{}", DirectionIndicatorPosition.CROSSHAIR),
			new BothKeysCase("\"SCREEN_EDGE\"", "false", DirectionIndicatorPosition.SCREEN_EDGE),
			new BothKeysCase("null", "false", DirectionIndicatorPosition.CROSSHAIR),
			new BothKeysCase("\"SIDEWAYS\"", "{}", DirectionIndicatorPosition.CROSSHAIR))) {
			Path path = directory.resolve("both-" + index++ + ".json");
			Files.writeString(path,
				root(CURRENT_VERSION, bothKeyFields(probe)).toString(),
				StandardCharsets.UTF_8);

			ConfigHandler<ClientConfig> handler = client(path);
			handler.load();

			assertEquals(probe.position(), handler.getConfig().getDirectionIndicatorPosition());
			assertNormalizedWriteback(read(path), probe.position());
		}
	}

	@Test
	void sameVersionWithoutLegacyKeyDoesNotRewrite(@TempDir Path directory) throws IOException {
		int index = 0;
		for (NoLegacyCase probe : List.of(
			new NoLegacyCase("", DirectionIndicatorPosition.CROSSHAIR),
			new NoLegacyCase(position("\"OFF\""), DirectionIndicatorPosition.OFF),
			new NoLegacyCase(position("\"SCREEN_EDGE\""), DirectionIndicatorPosition.SCREEN_EDGE))) {
			Path path = directory.resolve("no-legacy-" + index++ + ".json");
			byte[] original = clampedSafeZoneSource(probe.fields());
			Files.write(path, original);

			ConfigHandler<ClientConfig> handler = client(path);
			handler.load();

			assertEquals(probe.position(), handler.getConfig().getDirectionIndicatorPosition());
			assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, handler.getConfig().getSafeZoneBottom());
			assertArrayEquals(original, Files.readAllBytes(path));
			assertTrue(handler.saveSafely());
			assertArrayEquals(original, Files.readAllBytes(path));
		}
	}

	private static void assertNormalizedWriteback(JsonObject persisted, DirectionIndicatorPosition expected) {
		assertEquals(CURRENT_VERSION, persisted.get(ConfigVersionUpdater.VERSION_KEY).getAsString());
		assertEquals(expected.name(), persisted.get(POSITION_KEY).getAsString());
		assertFalse(persisted.has(LEGACY_KEY));
		assertEquals(60, persisted.get("safeZoneBottom").getAsInt());
		assertEquals(JsonParser.parseString(UNKNOWN_JSON), persisted.get("unknown"));
	}

	private static ConfigHandler<ClientConfig> client(Path path) {
		return new ConfigHandler<>(ClientConfig.class, path, CURRENT_VERSION);
	}

	private static JsonObject root(String version, String fields) {
		return JsonParser.parseString("{\"pingforit-version\":\"" + version
			+ "\",\"pingVolume\":37,\"safeZoneBottom\":60,\"unknown\":" + UNKNOWN_JSON + fields + "}")
			.getAsJsonObject();
	}

	private static byte[] clampedSafeZoneSource(String fields) {
		return ("{\"pingforit-version\":\"" + CURRENT_VERSION
			+ "\",\"pingVolume\":37,\"safeZoneBottom\":500,\"unknown\":" + UNKNOWN_JSON + fields + "}\n")
			.getBytes(StandardCharsets.UTF_8);
	}

	private static String legacy(String literal) {
		return ",\"" + LEGACY_KEY + "\":" + literal;
	}

	private static String position(String literal) {
		return ",\"" + POSITION_KEY + "\":" + literal;
	}

	private static String bothKeyFields(BothKeysCase probe) {
		return position(probe.positionLiteral()) + legacy(probe.legacyLiteral());
	}

	private static JsonObject read(Path path) throws IOException {
		return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
	}

	@NotNullByDefault
	private record LegacyCase(String version, String literal, DirectionIndicatorPosition position) {}

	@NotNullByDefault
	private record BothKeysCase(String positionLiteral, String legacyLiteral, DirectionIndicatorPosition position) {}

	@NotNullByDefault
	private record NoLegacyCase(String fields, DirectionIndicatorPosition position) {}
}
