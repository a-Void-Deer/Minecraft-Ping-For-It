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
 * Tests the Back Dwell sentinel boundary through the real client handler, so
 * tree-based int narrowing cannot turn an out-of-range number into -1.
 */
@NotNullByDefault
class SpatialSelectorHoverMillisBoundaryTest {
	private static final String CURRENT = "0.5.2-pfi-beta1";
	private static final String PREVIOUS = "0.5.1-pfi-beta2";
	private static final String SELECTOR_KEY = "spatialSelector";
	private static final String HOVER_KEY = "hoverMillis";

	@Test
	void sameVersionLoadClampsBeforeSentinelNarrowingWithoutRewritingTheSource(@TempDir Path directory)
		throws IOException {
		@Unmodifiable List<HoverCase> cases = List.of(
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":-1}", -1, 651),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":-1.0}", -1, 651),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":4294967295}", 4000, 4000),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":-1.25}", 50, 50),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":653}", 653, 653),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":50}", 50, 50),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":4000}", 4000, 4000),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":49}", 50, 50),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":4001}", 4000, 4000),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":1e400}", 4000, 4000),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":-1e400}", 50, 50),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":1e2147483647}", 4000, 4000),
			new HoverCase("{\"dwellMillis\":651}", -1, 651),
			new HoverCase("{\"dwellMillis\":651,\"hoverMillis\":null}", -1, 651)
		);

		int index = 0;
		for (HoverCase hoverCase : cases) {
			Path path = directory.resolve("client-" + index++ + ".json");
			String source = root(CURRENT, hoverCase.selectorJson());
			Files.writeString(path, source, StandardCharsets.UTF_8);

			var handler = new ConfigHandler<>(ClientConfig.class, path, CURRENT);
			handler.load();

			var selector = Objects.requireNonNull(handler.getConfig().getSpatialSelector());
			assertEquals(hoverCase.stored(), selector.getHoverMillis(), hoverCase.selectorJson());
			assertEquals(hoverCase.effective(), selector.snapshot().effectiveBackDwellMillis(),
				hoverCase.selectorJson());
			assertEquals(source, Files.readString(path, StandardCharsets.UTF_8),
				"a same-version load must not rewrite the source: " + hoverCase.selectorJson());
			assertNoBackup(directory);
		}
	}

	@Test
	void ordinarySaveAfterSameVersionLoadPersistsTheClampedBackDwell(@TempDir Path directory)
		throws IOException {
		@Unmodifiable List<HoverCase> cases = List.of(
			new HoverCase("4294967295", 4000, 4000),
			new HoverCase("-1.25", 50, 50)
		);

		int index = 0;
		for (HoverCase hoverCase : cases) {
			Path path = directory.resolve("saved-" + index++ + ".json");
			Files.writeString(path, root(CURRENT, "{\"dwellMillis\":651,\"hoverMillis\":"
				+ hoverCase.selectorJson() + "}"), StandardCharsets.UTF_8);

			var handler = new ConfigHandler<>(ClientConfig.class, path, CURRENT);
			handler.load();
			handler.getConfig().setPingVolume(38);
			assertTrue(handler.saveSafely());

			assertEquals(hoverCase.stored(),
				element(selector(read(path)), HOVER_KEY).getAsInt(), hoverCase.selectorJson());
			assertNoBackup(directory);
		}
	}

	@Test
	void olderLoadClampsBeforeGuardedWritebackAndRetainsUnknownMembers(@TempDir Path directory)
		throws IOException {
		@Unmodifiable List<HoverCase> cases = List.of(
			new HoverCase("4294967295", 4000, 4000),
			new HoverCase("-1.25", 50, 50),
			new HoverCase("-1", -1, 900),
			new HoverCase("653", 653, 653),
			new HoverCase("1e400", 4000, 4000),
			new HoverCase("1e2147483647", 4000, 4000),
			new HoverCase("500", -1, 900)
		);

		int index = 0;
		for (HoverCase hoverCase : cases) {
			Path path = directory.resolve("migrated-" + index++ + ".json");
			Files.writeString(path, "{\"pingforit-version\":\"" + PREVIOUS + "\","
				+ "\"unknownRoot\":{\"enabled\":true},"
				+ "\"spatialSelector\":{\"dwellMillis\":900,\"hoverMillis\":"
				+ hoverCase.selectorJson() + ",\"unknownPreference\":{\"enabled\":true}}}",
				StandardCharsets.UTF_8);

			var handler = new ConfigHandler<>(ClientConfig.class, path, CURRENT);
			handler.load();

			var selector = Objects.requireNonNull(handler.getConfig().getSpatialSelector());
			assertEquals(hoverCase.stored(), selector.getHoverMillis(), hoverCase.selectorJson());
			assertEquals(hoverCase.effective(), selector.snapshot().effectiveBackDwellMillis(),
				hoverCase.selectorJson());

			JsonObject persisted = read(path);
			assertEquals(CURRENT, element(persisted, ConfigVersionUpdater.VERSION_KEY).getAsString(),
				hoverCase.selectorJson());
			JsonObject persistedSelector = selector(persisted);
			assertEquals(hoverCase.stored(), element(persistedSelector, HOVER_KEY).getAsInt(),
				hoverCase.selectorJson());
			assertEquals(json("{\"enabled\":true}"), element(persistedSelector, "unknownPreference"),
				hoverCase.selectorJson());
			assertEquals(json("{\"enabled\":true}"), element(persisted, "unknownRoot"),
				hoverCase.selectorJson());
			assertNoBackup(directory);

			var reloaded = new ConfigHandler<>(ClientConfig.class, path, CURRENT);
			reloaded.load();
			assertEquals(hoverCase.stored(),
				Objects.requireNonNull(reloaded.getConfig().getSpatialSelector()).getHoverMillis(),
				"the guarded writeback must persist the clamped value: " + hoverCase.selectorJson());
		}
	}

	@NotNullByDefault
	private record HoverCase(String selectorJson, int stored, int effective) {}

	private static String root(String version, String selectorJson) {
		return "{\"pingforit-version\":\"" + version + "\",\"spatialSelector\":" + selectorJson + "}";
	}

	private static JsonObject read(Path path) throws IOException {
		return json(Files.readString(path, StandardCharsets.UTF_8));
	}

	private static JsonObject json(String value) {
		return JsonParser.parseString(value).getAsJsonObject();
	}

	private static JsonObject selector(JsonObject root) {
		return element(root, SELECTOR_KEY).getAsJsonObject();
	}

	private static JsonElement element(JsonObject root, String key) {
		@Nullable JsonElement value = root.get(key);
		assertNotNull(value, "missing JSON member " + key);
		return Objects.requireNonNull(value);
	}

	private static void assertNoBackup(Path directory) throws IOException {
		try (var paths = Files.list(directory)) {
			assertFalse(paths.anyMatch(path -> path.getFileName().toString().contains(".broken-")));
		}
	}
}
