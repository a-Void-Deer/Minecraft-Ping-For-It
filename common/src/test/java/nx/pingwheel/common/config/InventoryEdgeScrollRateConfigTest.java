package nx.pingwheel.common.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class InventoryEdgeScrollRateConfigTest {

	private static final String VERSION = "1.0.0-pfi-beta1";
	private static final BigDecimal DEFAULT_RATE = BigDecimal.ONE;
	private static final BigDecimal POINTER_SENSITIVITY = new BigDecimal("0.63");
	private static final BigDecimal CUSTOM_RATE = new BigDecimal("1.75");

	@Test
	void defaultsMissingNullAndEditsStayIndependentOfPointerSensitivity() {
		var fresh = new SpatialSelectorSettings();
		fresh.setVirtualPointerSensitivity(POINTER_SENSITIVITY);
		assertEquals(DEFAULT_RATE, fresh.snapshot().inventoryEdgeScrollRate());

		for (String json : List.of("{}", "{\"inventoryEdgeScrollRate\":null}")) {
			var settings = new Gson().fromJson(json, SpatialSelectorSettings.class);
			settings.validate();
			assertEquals(DEFAULT_RATE, settings.snapshot().inventoryEdgeScrollRate(), json);
		}

		fresh.setInventoryEdgeScrollRate(CUSTOM_RATE);
		fresh.setInventoryEdgeScrollRate(null);
		assertEquals(DEFAULT_RATE, fresh.snapshot().inventoryEdgeScrollRate());
		assertEquals(POINTER_SENSITIVITY, fresh.getVirtualPointerSensitivity());
	}

	@Test
	void clampsToTheSharedRangeAndKeepsOffStopValuesExact() {
		var settings = new SpatialSelectorSettings();
		settings.setInventoryEdgeScrollRate(new BigDecimal("0.049999"));
		assertEquals(new BigDecimal("0.05"), settings.getInventoryEdgeScrollRate());
		settings.setInventoryEdgeScrollRate(new BigDecimal("20.0001"));
		assertEquals(new BigDecimal("20"), settings.getInventoryEdgeScrollRate());

		for (String interior : List.of("0.0637", "1.2345")) {
			var expected = new BigDecimal(interior);
			settings.setInventoryEdgeScrollRate(expected);
			assertEquals(expected, settings.getInventoryEdgeScrollRate(), interior);
			assertEquals(expected, settings.snapshot().inventoryEdgeScrollRate(), interior);
		}
	}

	@Test
	void snapshotsFreezeTheRateAndOldFullConstructorDefaultsToOne() {
		var settings = new SpatialSelectorSettings();
		settings.setInventoryEdgeScrollRate(CUSTOM_RATE);
		var frozen = settings.snapshot();
		settings.setInventoryEdgeScrollRate(new BigDecimal("0.35"));
		assertEquals(CUSTOM_RATE, frozen.inventoryEdgeScrollRate());
		assertEquals(new BigDecimal("0.35"), settings.snapshot().inventoryEdgeScrollRate());

		var previous = new SpatialSelectorSettings.Snapshot(18, 50, 180, 55,
			false, 500, true, false, 25, new BigDecimal("2"), 64, 25, true, true, 100,
			new BigDecimal("0.475"), new BigDecimal("0.825"), true, POINTER_SENSITIVITY,
			true, true, InventoryInteractionMode.FULL_MAPPING);
		assertEquals(DEFAULT_RATE, previous.inventoryEdgeScrollRate());
		assertEquals(POINTER_SENSITIVITY, previous.virtualPointerSensitivity());

		var canonical = new SpatialSelectorSettings.Snapshot(18, 50, 180, 55,
			false, 500, true, false, 25, new BigDecimal("2"), 64, 25, true, true, 100,
			new BigDecimal("0.475"), new BigDecimal("0.825"), true, POINTER_SENSITIVITY,
			true, true, InventoryInteractionMode.FULL_MAPPING, CUSTOM_RATE);
		assertEquals(CUSTOM_RATE, canonical.inventoryEdgeScrollRate());
	}

	@Test
	void missingOrNullMembersLoadOneWithoutRewritingTheFile(@TempDir Path directory)
		throws IOException {
		int index = 0;
		for (String selector : List.of("", ",\"spatialSelector\":{}",
			",\"spatialSelector\":{\"inventoryEdgeScrollRate\":null}")) {
			Path path = directory.resolve("case-" + index++ + ".json");
			byte @Unmodifiable [] original = ("{\"pingforit-version\":\"" + VERSION
				+ "\",\"pingVolume\":37" + selector + "}\n").getBytes(StandardCharsets.UTF_8);
			Files.write(path, original);
			var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);

			handler.load();

			assertEquals(DEFAULT_RATE,
				handler.getConfig().getSpatialSelector().getInventoryEdgeScrollRate(), selector);
			assertArrayEquals(original, Files.readAllBytes(path),
				"missing or null member is not a load rewrite");
			assertTrue(handler.saveSafely());
			assertArrayEquals(original, Files.readAllBytes(path),
				"an untouched same-version save is a no-op");
		}
	}

	@Test
	void distinctOffStopValuesPersistIndependentlyAndResetRestoresOne(@TempDir Path directory)
		throws IOException {
		Path path = directory.resolve("pingforit.json");
		Files.writeString(path, "{\"pingforit-version\":\"" + VERSION + "\",\"pingVolume\":37}\n",
			StandardCharsets.UTF_8);
		var handler = new ConfigHandler<>(ClientConfig.class, path, VERSION);
		handler.load();
		var selector = handler.getConfig().getSpatialSelector();
		var expectedPointer = new BigDecimal("0.0637");
		var expectedRate = new BigDecimal("1.2345");

		selector.setVirtualPointerSensitivity(expectedPointer);
		selector.setInventoryEdgeScrollRate(expectedRate);
		assertTrue(handler.saveSafely());

		JsonObject persisted = JsonParser.parseString(Files.readString(path))
			.getAsJsonObject().getAsJsonObject("spatialSelector");
		assertEquals(expectedPointer, persisted.get("virtualPointerSensitivity").getAsBigDecimal());
		assertEquals(expectedRate, persisted.get("inventoryEdgeScrollRate").getAsBigDecimal());
		byte @Unmodifiable [] savedBytes = Files.readAllBytes(path);

		var reloaded = new ConfigHandler<>(ClientConfig.class, path, VERSION);
		reloaded.load();
		assertEquals(expectedPointer,
			reloaded.getConfig().getSpatialSelector().getVirtualPointerSensitivity());
		assertEquals(expectedRate,
			reloaded.getConfig().getSpatialSelector().getInventoryEdgeScrollRate());
		assertArrayEquals(savedBytes, Files.readAllBytes(path),
			"a same-version reload does not rewrite");

		handler.resetToDefaults();
		assertEquals(DEFAULT_RATE,
			handler.getConfig().getSpatialSelector().getInventoryEdgeScrollRate());
	}
}
