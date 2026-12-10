package nx.pingwheel.common.screen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Localization boundaries for the gesture and content-intent settings and the
 * root marker-removal label: every bundled locale carries the setting labels
 * and tooltips, numeric labels keep exactly one value slot, and the stable
 * root cancel key keeps its identity while its value states marker removal
 * instead of a generic cancellation. Gesture Awareness and its Back exception
 * share the new terminology without fixing the translated help prose.
 */
class SpatialSelectorSettingsLocalizationTest {
	private static final List<String> LOCALES = List.of(
		"de_de", "en_us", "es_ar", "fr_fr", "pl_pl", "tr_tr", "zh_cn", "zh_tw");
	private static final String LABEL_KEY = "settings.pingforit.spatial_selector.content_intent_enabled";
	private static final String TOOLTIP_KEY = LABEL_KEY + ".tooltip";
	private static final String HIGH_CONTRAST_LABEL_KEY =
		"settings.pingforit.spatial_selector.high_contrast_enabled";
	private static final String HIGH_CONTRAST_TOOLTIP_KEY = HIGH_CONTRAST_LABEL_KEY + ".tooltip";
	private static final String GESTURE_AWARENESS_LABEL_KEY =
		"settings.pingforit.spatial_selector.gesture_awareness_enabled";
	private static final String BACK_GESTURE_EXCEPTION_LABEL_KEY =
		"settings.pingforit.spatial_selector.back_gesture_awareness_disabled";
	private static final String CANCEL_KEY = "pingforit.spatial.cancel";

	/** Each locale's marker-removal wording for the root cancel label. */
	private static final Map<String, String> REMOVAL_MARKERS = Map.of(
		"de_de", "entfern",
		"en_us", "unping",
		"es_ar", "quitar",
		"fr_fr", "retirer",
		"pl_pl", "usu",
		"tr_tr", "kaldır",
		"zh_cn", "移除",
		"zh_tw", "移除");

	@Test
	void everyBundledLocaleCarriesTheContentIntentLabelAndTooltip() throws IOException {
		for (String locale : LOCALES) {
			JsonObject json = read(locale);
			String label = nonBlank(json, locale, LABEL_KEY);
			String tooltip = nonBlank(json, locale, TOOLTIP_KEY);
			assertFalse(label.contains("%"), () -> "boolean label must not be formatted: " + locale);
			assertFalse(tooltip.contains("%"), () -> "tooltip must not be formatted: " + locale);
			assertFalse(label.equals(tooltip), () -> "label and tooltip must differ: " + locale);
		}
		assertEquals("为内容启用意图目标指示",
			nonBlank(read("zh_cn"), "zh_cn", LABEL_KEY),
			"the confirmed Chinese content-intent label is exact");
	}

	@Test
	void everyBundledLocaleCarriesTheHighContrastChoiceAndThreeLineTooltip() throws IOException {
		for (String locale : LOCALES) {
			JsonObject json = read(locale);
			String label = nonBlank(json, locale, HIGH_CONTRAST_LABEL_KEY);
			String tooltip = nonBlank(json, locale, HIGH_CONTRAST_TOOLTIP_KEY);
			assertFalse(label.contains("%"), () -> "boolean label must not be formatted: " + locale);
			assertFalse(tooltip.contains("%"), () -> "tooltip must not be formatted: " + locale);
			assertEquals(3, tooltip.split("\\n", -1).length,
				() -> "tooltip must state the setting and both states: " + locale);
		}
		assertEquals("高对比度模式", nonBlank(read("zh_cn"), "zh_cn", HIGH_CONTRAST_LABEL_KEY),
			"the confirmed Chinese high-contrast label is exact");
	}

	@Test
	void gestureAwarenessRenameIsVisibleInTheGlobalAndBackExceptionLabels() throws IOException {
		var english = read("en_us");
		String englishName = nonBlank(english, "en_us", GESTURE_AWARENESS_LABEL_KEY);
		assertEquals("Gesture Awareness", englishName);
		String englishException = nonBlank(english, "en_us", BACK_GESTURE_EXCEPTION_LABEL_KEY);
		assertFalse(englishName.equals(englishException), "the Back exception must not look like another global toggle");
		assertTrue(lowered(englishException).contains(lowered(englishName)));

		var chinese = read("zh_cn");
		String chineseName = nonBlank(chinese, "zh_cn", GESTURE_AWARENESS_LABEL_KEY);
		assertTrue(chineseName.contains("手势感知"));
		assertFalse(chineseName.contains("手势选择模式"), "renaming only the key leaves the retired label visible");
		String chineseException = nonBlank(chinese, "zh_cn", BACK_GESTURE_EXCEPTION_LABEL_KEY);
		assertFalse(chineseName.equals(chineseException));
		assertTrue(chineseException.contains("手势感知"));
	}

	@Test void gestureShortcutAndMinimumTimeAreLocalizedInEveryBundledLocale() throws IOException {
		for (String locale : LOCALES) {
			JsonObject json = read(locale);
			String prefix = "settings.pingforit.spatial_selector.gesture_skip_hold_";
			String label = nonBlank(json, locale, prefix + "enabled");
			String tooltip = nonBlank(json, locale, prefix + "enabled.tooltip");
			String timing = nonBlank(json, locale, prefix + "millis");
			String timingTooltip = nonBlank(json, locale, prefix + "millis.tooltip");
			assertFalse(label.contains("%")); assertFalse(tooltip.contains("%"));
			assertEquals(1, timing.split("%s", -1).length - 1, "numeric label has exactly one value slot: " + locale);
			assertFalse(timingTooltip.contains("%"));
		}
		assertEquals("手势跳过长按", nonBlank(read("zh_cn"), "zh_cn", "settings.pingforit.spatial_selector.gesture_skip_hold_enabled"));
	}

	@Test
	void contentIntentKeysExistInEveryBundledLocaleWithoutStaleVariants() throws IOException {
		Set<String> expected = Set.of(LABEL_KEY, TOOLTIP_KEY);
		for (String locale : LOCALES) {
			JsonObject json = read(locale);
			Set<String> actual = new TreeSet<>();
			for (String key : json.keySet()) {
				if (key.startsWith(LABEL_KEY)) actual.add(key);
			}
			assertEquals(expected, actual, locale);
		}
	}

	@Test
	void rootCancelKeyKeepsItsIdentityAndStatesMarkerRemovalInEveryBundledLocale() throws IOException {
		for (String locale : LOCALES) {
			JsonObject json = read(locale);
			String value = nonBlank(json, locale, CANCEL_KEY);
			assertFalse(value.contains("%"), () -> "root cancel label must not be formatted: " + locale);
			assertTrue(lowered(value).contains(REMOVAL_MARKERS.get(locale)),
				() -> "root cancel label must state marker removal: " + locale + ":" + value);
		}
		assertEquals("Unping", nonBlank(read("en_us"), "en_us", CANCEL_KEY),
			"the confirmed English removal word is exact");
	}

	private static String lowered(String value) {
		return value.toLowerCase(Locale.ROOT);
	}

	private static String nonBlank(JsonObject json, String locale, String key) {
		assertTrue(json.has(key), () -> "missing translation: " + locale + ":" + key);
		String value = json.get(key).getAsString();
		assertFalse(value.isBlank(), () -> "blank translation: " + locale + ":" + key);
		return value;
	}

	private static JsonObject read(String locale) throws IOException {
		try (InputStream stream = SpatialSelectorSettingsLocalizationTest.class.getClassLoader().getResourceAsStream(
			"assets/pingforit/lang/" + locale + ".json")) {
			assertNotNull(stream);
			return JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}
}
