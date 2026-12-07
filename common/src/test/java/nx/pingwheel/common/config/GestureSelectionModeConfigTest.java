package nx.pingwheel.common.config;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class GestureSelectionModeConfigTest {
	private static final String VERSION = "0.5.0-pfi-beta1";

	@Test void freshMissingAndNullValuesDefaultDisabled() {
		assertFalse(new SpatialSelectorSettings().isGestureSelectionModeEnabled());

		for (String json : List.of("{}", "{\"gestureSelectionModeEnabled\":null}")) {
			var settings = new Gson().fromJson(json, SpatialSelectorSettings.class);
			settings.validate();
			assertFalse(settings.isGestureSelectionModeEnabled(), json);
		}
	}

	@Test void previousFullSnapshotConstructorDefaultsTheModeOff() {
		var previous = new SpatialSelectorSettings.Snapshot(24, 50, 180, 55, false, 500, true, false, 1,
			new BigDecimal("1.5"), 130, 50, true, true, 75,
			new BigDecimal("0.3"), new BigDecimal("0.7"), false, BigDecimal.ONE, true);
		assertTrue(previous.highContrastEnabled());
		assertFalse(previous.gestureSelectionModeEnabled());
	}

	@Test void missingMemberLoadsWithoutRewriteAndExplicitValuesPersist(@TempDir Path directory) throws IOException {
		Path path = directory.resolve("client.json");
		String source = "{\"pingforit-version\":\"" + VERSION
			+ "\",\"pingVolume\":37,\"spatialSelector\":{\"deadzone\":30}}";
		Files.writeString(path, source, StandardCharsets.UTF_8);
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);
		handler.load();
		assertFalse(handler.getConfig().getSpatialSelector().isGestureSelectionModeEnabled());
		assertEquals(source, Files.readString(path));
		assertTrue(handler.saveSafely());
		assertEquals(source, Files.readString(path),
			"a missing optional boolean does not schedule a migration rewrite");

		for (boolean value : List.of(true, false)) {
			handler.getConfig().getSpatialSelector().setGestureSelectionModeEnabled(value);
			assertTrue(handler.saveSafely());
			var saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject()
				.getAsJsonObject("spatialSelector");
			assertEquals(value, saved.get("gestureSelectionModeEnabled").getAsBoolean());
			handler.load();
			assertEquals(value, handler.getConfig().getSpatialSelector().isGestureSelectionModeEnabled());
		}
	}

	@Test void longPressCompatibilityDoesNotTouchTheIndependentMode() {
		var config = new ClientConfig();
		config.getSpatialSelector().setGestureSelectionModeEnabled(true);
		config.getSpatialSelector().setGestureSkipHoldEnabled(true);
		config.setLongPressCompatibilityMode(true);
		assertFalse(config.isGestureSkipHoldEnabled());
		assertFalse(config.getSpatialSelector().isGestureSkipHoldEnabled());
		assertTrue(config.getSpatialSelector().isGestureSelectionModeEnabled());

		config.setLongPressCompatibilityMode(false);
		assertFalse(config.isGestureSkipHoldEnabled());
		assertTrue(config.getSpatialSelector().isGestureSelectionModeEnabled());
	}

	@Test void gestureShortcutNormalizationOnlyClearsTheShortcut(@TempDir Path directory) throws IOException {
		Path path = directory.resolve("client.json");
		String source = "{\"pingforit-version\":\"" + VERSION + "\",\"longPressCompatibilityMode\":true,"
			+ "\"spatialSelector\":{\"gestureSkipHoldEnabled\":true,\"gestureSelectionModeEnabled\":true}}";
		Files.writeString(path, source, StandardCharsets.UTF_8);
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);
		handler.load();
		assertFalse(handler.getConfig().isGestureSkipHoldEnabled());
		assertTrue(handler.getConfig().getSpatialSelector().isGestureSelectionModeEnabled());

		var saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject()
			.getAsJsonObject("spatialSelector");
		assertFalse(saved.get("gestureSkipHoldEnabled").getAsBoolean());
		assertTrue(saved.get("gestureSelectionModeEnabled").getAsBoolean());
	}
}
