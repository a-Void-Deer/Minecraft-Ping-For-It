package nx.pingwheel.common.config;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class ClientConfigRangePersistenceTest {
	private static final String VERSION = "1.0.0-pfi-beta1";

	@Test
	void negativeRangeLoadsAsDefaultWithoutSameVersionRewriteUntilARealChange(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("pingforit.json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + VERSION
			+ "\",\"pingDistance\":-1,\"raycastDistance\":0,\"pingVolume\":42,"
			+ "\"wheelHoldMillis\":210}\n").getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);

		handler.load();

		ClientConfig defaults = new ClientConfig();
		ClientConfig loaded = handler.getConfig();
		assertEquals(defaults.getPingDistance(), loaded.getPingDistance());
		assertEquals(0, loaded.getRaycastDistance());
		assertEquals(42, loaded.getPingVolume());
		assertEquals(210, loaded.getWheelHoldMillis());
		assertArrayEquals(original, Files.readAllBytes(path),
			"a same-version load must not rewrite the source");

		assertTrue(handler.saveSafely());
		assertArrayEquals(original, Files.readAllBytes(path),
			"an untouched sanitized model must not rewrite the source");

		loaded.setPingVolume(43);
		assertTrue(handler.saveSafely());

		var persisted = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		assertEquals(defaults.getPingDistance(), persisted.get("pingDistance").getAsInt());
		assertEquals(0, persisted.get("raycastDistance").getAsInt());
		assertEquals(43, persisted.get("pingVolume").getAsInt());

		var reloaded = new ConfigHandler<>(ClientConfig.class, path, VERSION);
		reloaded.load();
		assertEquals(defaults.getPingDistance(), reloaded.getConfig().getPingDistance());
		assertEquals(0, reloaded.getConfig().getRaycastDistance());
		assertEquals(43, reloaded.getConfig().getPingVolume());
	}

	@ParameterizedTest(name = "{0} {1} loads as {2} without a same-version rewrite")
	@CsvSource({
		"pingIconScale, 21, 20",
		"pingTargetTextScale, 0.0999, 0.1",
		"pingDistanceTextScale, 1.37, 1.37",
		"pingExtraTextScale, 20, 20",
		"pingAuthorLabelScale, 2.50000000000000001, 2.50000000000000001"
	})
	void markerScaleLoadClampsToSupportedRangeWithoutRewrite(
		String key, String supplied, String expected, @TempDir Path directory) throws IOException {
		Path path = directory.resolve("pingforit-" + key + ".json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + VERSION
			+ "\",\"" + key + "\":" + supplied + ",\"pingVolume\":42}\n")
			.getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);

		handler.load();

		BigDecimal expectedValue = new BigDecimal(expected);
		assertDecimalEquals(expectedValue, markerScale(handler.getConfig(), key), key);
		assertArrayEquals(original, Files.readAllBytes(path),
			"a same-version load must not rewrite the source");
		assertTrue(handler.saveSafely());
		assertArrayEquals(original, Files.readAllBytes(path),
			"an untouched sanitized model must not rewrite the source");

		handler.getConfig().setPingVolume(43);
		assertTrue(handler.saveSafely());
		var persisted = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		var scale = assertInstanceOf(JsonPrimitive.class, persisted.get(key));
		assertTrue(scale.isNumber());
		assertDecimalEquals(expectedValue, scale.getAsBigDecimal(), "persisted " + key);
		assertEquals(43, persisted.get("pingVolume").getAsInt());

		var reloaded = new ConfigHandler<>(ClientConfig.class, path, VERSION);
		reloaded.load();
		assertDecimalEquals(expectedValue, markerScale(reloaded.getConfig(), key), "reloaded " + key);
	}

	private static BigDecimal markerScale(ClientConfig config, String key) {
		return switch (key) {
			case "pingIconScale" -> config.getPingIconScale();
			case "pingTargetTextScale" -> config.getPingTargetTextScale();
			case "pingDistanceTextScale" -> config.getPingDistanceTextScale();
			case "pingExtraTextScale" -> config.getPingExtraTextScale();
			case "pingAuthorLabelScale" -> config.getPingAuthorLabelScale();
			default -> throw new IllegalArgumentException("unknown marker scale key: " + key);
		};
	}

	private static void assertDecimalEquals(BigDecimal expected, BigDecimal actual, String message) {
		assertEquals(0, expected.compareTo(actual), message + ": expected " + expected + " but was " + actual);
	}

	@ParameterizedTest(name = "directionIndicatorRadius {0} loads as {1} without a same-version rewrite")
	@CsvSource({"19, 20", "31, 31", "50, 50", "481, 481", "500, 500", "501, 500"})
	void directionIndicatorRadiusClampsWithoutQuantizationOrSameVersionRewrite(int supplied, int expected,
		@TempDir Path directory) throws IOException {
		Path path = directory.resolve("pingforit.json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + VERSION
			+ "\",\"directionIndicatorRadius\":" + supplied + ",\"pingVolume\":42}\n")
			.getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);

		handler.load();
		assertEquals(expected, handler.getConfig().getDirectionIndicatorRadius());
		assertArrayEquals(original, Files.readAllBytes(path));
		assertTrue(handler.saveSafely());
		assertArrayEquals(original, Files.readAllBytes(path));

		handler.getConfig().setPingVolume(43);
		assertTrue(handler.saveSafely());
		var persisted = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		var radius = assertInstanceOf(JsonPrimitive.class, persisted.get("directionIndicatorRadius"));
		assertTrue(radius.isNumber());
		assertEquals(expected, radius.getAsInt());
		assertEquals(43, persisted.get("pingVolume").getAsInt());

		handler.load();
		assertEquals(expected, handler.getConfig().getDirectionIndicatorRadius());
	}

	@Test
	void explicitOldDirectionIndicatorRadiusSurvivesVersionWriteback(@TempDir Path directory) throws IOException {
		Path path = directory.resolve("pingforit.json");
		Files.writeString(path, """
			{"pingforit-version":"0.5.1-pfi-beta1","directionIndicatorRadius":50}
			""");
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);

		handler.load();

		assertEquals(50, handler.getConfig().getDirectionIndicatorRadius());
		var persisted = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		assertEquals(VERSION, persisted.get("pingforit-version").getAsString());
		assertEquals(50, persisted.get("directionIndicatorRadius").getAsInt());
	}

	@Test
	void zeroAndUncappedNonNegativeRangeValuesRemainValidThroughFileSave(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("pingforit.json");
		byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + VERSION
			+ "\",\"pingDistance\":0,\"raycastDistance\":" + Integer.MAX_VALUE
			+ ",\"pingVolume\":42}\n").getBytes(StandardCharsets.UTF_8);
		Files.write(path, original);
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);

		handler.load();

		assertEquals(0, handler.getConfig().getPingDistance());
		assertEquals(Integer.MAX_VALUE, handler.getConfig().getRaycastDistance());
		assertArrayEquals(original, Files.readAllBytes(path));

		handler.getConfig().setPingVolume(43);
		assertTrue(handler.saveSafely());

		var persisted = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		assertEquals(0, persisted.get("pingDistance").getAsInt());
		assertEquals(Integer.MAX_VALUE, persisted.get("raycastDistance").getAsInt());
		assertEquals(43, persisted.get("pingVolume").getAsInt());
	}
}
