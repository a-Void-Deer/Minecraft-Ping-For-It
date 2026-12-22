package nx.pingwheel.common.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import nx.pingwheel.common.client.outline.BlockDisplayPolicy;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientConfigValidationTest {
	@Test
	void pingDurationIsNotAClientSetting() {
		assertThrows(NoSuchFieldException.class, () -> ClientConfig.class.getDeclaredField("pingDuration"));
	}

	@Test
	void correctionPeriodIsNotExposedOrPersisted() {
		assertThrows(NoSuchFieldException.class, () -> ClientConfig.class.getDeclaredField("correctionPeriod"));
		assertThrows(NoSuchFieldException.class, () -> ClientConfig.class.getDeclaredField("MAX_CORRECTION_PERIOD"));
		assertThrows(NoSuchMethodException.class, () -> ClientConfig.class.getMethod("getCorrectionPeriod"));
		assertThrows(
			NoSuchMethodException.class,
			() -> ClientConfig.class.getMethod("setCorrectionPeriod", float.class));

		ClientConfig config = new Gson().fromJson("{\"correctionPeriod\":4.5}", ClientConfig.class);

		assertFalse(new Gson().toJson(config).contains("\"correctionPeriod\""));
	}

	@Test
	void entityBlockRenderModeDefaultsToAllAndIsSerializedLocally() {
		ClientConfig config = new ClientConfig();

		assertEquals(EntityBlockRenderMode.ALL, config.getEntityBlockRenderMode());
		assertEquals(EntityBlockRenderMode.ALL, EntityBlockRenderMode.get("all"));
		assertEquals("voxel_shape_only", EntityBlockRenderMode.VOXEL_SHAPE_ONLY.toString());
		assertTrue(new Gson().toJson(config).contains("\"entityBlockRenderMode\":\"ALL\""));

		config.setEntityBlockRenderMode(EntityBlockRenderMode.ALL);
		assertEquals(EntityBlockRenderMode.ALL, config.getEntityBlockRenderMode());
		config.setEntityBlockRenderMode(null);
		assertEquals(EntityBlockRenderMode.COMPATIBLE, config.getEntityBlockRenderMode());
		config.setEntityBlockRenderMode(EntityBlockRenderMode.ALL);
		assertTrue(new Gson().toJson(config).contains("\"entityBlockRenderMode\":\"ALL\""));
	}

	@Test
	void entityBlockRenderModeLowercaseIsLocaleIndependent() {
		Locale previous = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("tr-TR"));
			assertEquals("all", EntityBlockRenderMode.ALL.toString());
			assertEquals("voxel_shape_only", EntityBlockRenderMode.VOXEL_SHAPE_ONLY.toString());
		} finally {
			Locale.setDefault(previous);
		}
	}

	@Test
	void nullAndUnknownEntityBlockRenderModesRecoverToCompatibleDuringValidation() {
		for (String json : List.of(
			"{\"entityBlockRenderMode\":null}",
			"{\"entityBlockRenderMode\":\"unknown\"}")) {
			ClientConfig config = new Gson().fromJson(json, ClientConfig.class);
			config.validate((key, supplied, effective) -> {});
			assertEquals(EntityBlockRenderMode.COMPATIBLE, config.getEntityBlockRenderMode(), json);
		}
	}

	@Test
	void cooldownFeedbackDefaultsToActionBarAndPersistsItsUppercaseName() {
		ClientConfig config = new ClientConfig();

		assertEquals(CooldownFeedbackMode.ACTIONBAR, config.getCooldownFeedback());
		assertTrue(new Gson().toJson(config).contains("\"cooldownFeedback\":\"ACTIONBAR\""));
		assertEquals(CooldownFeedbackMode.CHAT, CooldownFeedbackMode.get("chat"));
		assertEquals("actionbar", CooldownFeedbackMode.ACTIONBAR.toString());

		config.setCooldownFeedback(CooldownFeedbackMode.CHAT);
		ClientConfig restored = new Gson().fromJson(new Gson().toJson(config), ClientConfig.class);
		restored.validate((key, supplied, effective) -> {});

		assertEquals(CooldownFeedbackMode.CHAT, restored.getCooldownFeedback());
		assertTrue(new Gson().toJson(restored).contains("\"cooldownFeedback\":\"CHAT\""));
	}

	@Test
	void nullAndUnknownCooldownFeedbackModesRecoverToActionBar() {
		for (String json : List.of(
			"{\"cooldownFeedback\":null}",
			"{\"cooldownFeedback\":\"unknown\"}")) {
			ClientConfig config = new Gson().fromJson(json, ClientConfig.class);

			assertEquals(CooldownFeedbackMode.ACTIONBAR, config.getCooldownFeedback(),
				"the runtime getter must be safe before validation: " + json);
			config.validate((key, supplied, effective) -> {});
			assertEquals(CooldownFeedbackMode.ACTIONBAR, config.getCooldownFeedback(), json);
		}

		ClientConfig config = new ClientConfig();
		config.setCooldownFeedback(null);
		assertEquals(CooldownFeedbackMode.ACTIONBAR, config.getCooldownFeedback());
	}

	@Test
	void malformedEnumInputsRecoverToDefaultsWithoutChangingTheOtherValidField() {
		final @NotNull Gson gson = new Gson();
		final @NotNull ClientConfig defaults = new ClientConfig();
		for (@NotNull String invalidValue : List.of("null", "\"unknown\"")) {
			final @NotNull ClientConfig playerInvalid = gson.fromJson(
				"{\"playerInfoMode\":" + invalidValue + ",\"teamColorMode\":\"LABELS_ONLY\"}", ClientConfig.class);
			assertEquals(defaults.getPlayerInfoMode(), playerInvalid.getPlayerInfoMode(),
				"runtime getter must be safe before validation");
			playerInvalid.validate((key, supplied, effective) -> {});
			final @NotNull JsonObject playerSerialized = gson.toJsonTree(playerInvalid).getAsJsonObject();
			assertEquals(defaults.getPlayerInfoMode().name(), playerSerialized.get("playerInfoMode").getAsString());
			assertEquals(TeamColorMode.LABELS_ONLY.name(), playerSerialized.get("teamColorMode").getAsString());

			final @NotNull ClientConfig teamInvalid = gson.fromJson(
				"{\"playerInfoMode\":\"ALWAYS\",\"teamColorMode\":" + invalidValue + "}", ClientConfig.class);
			assertEquals(defaults.getTeamColorMode(), teamInvalid.getTeamColorMode(),
				"runtime getter must be safe before validation");
			teamInvalid.validate((key, supplied, effective) -> {});
			final @NotNull JsonObject teamSerialized = gson.toJsonTree(teamInvalid).getAsJsonObject();
			assertEquals(PlayerInfoMode.ALWAYS.name(), teamSerialized.get("playerInfoMode").getAsString());
			assertEquals(defaults.getTeamColorMode().name(), teamSerialized.get("teamColorMode").getAsString());
		}
	}

	@Test
	void enumSettersRestoreNullToDefaultsAndSerializeValidNamesWithoutChangingTheOtherField() {
		final @NotNull Gson gson = new Gson();
		final @NotNull ClientConfig defaults = new ClientConfig();
		final @NotNull ClientConfig config = new ClientConfig();
		config.setPlayerInfoMode(PlayerInfoMode.ALWAYS);
		config.setTeamColorMode(TeamColorMode.LABELS_ONLY);

		config.setPlayerInfoMode(null);
		assertEquals(defaults.getPlayerInfoMode(), config.getPlayerInfoMode());
		assertEquals(TeamColorMode.LABELS_ONLY, config.getTeamColorMode());
		final @NotNull JsonObject clearedPlayer = gson.toJsonTree(config).getAsJsonObject();
		assertEquals(defaults.getPlayerInfoMode().name(), clearedPlayer.get("playerInfoMode").getAsString());
		assertEquals(TeamColorMode.LABELS_ONLY.name(), clearedPlayer.get("teamColorMode").getAsString());

		config.setPlayerInfoMode(PlayerInfoMode.ALWAYS);
		config.setTeamColorMode(null);
		assertEquals(PlayerInfoMode.ALWAYS, config.getPlayerInfoMode(), "one null setter must not reset the other field");
		assertEquals(defaults.getTeamColorMode(), config.getTeamColorMode());
		final @NotNull JsonObject clearedTeam = gson.toJsonTree(config).getAsJsonObject();
		assertEquals(PlayerInfoMode.ALWAYS.name(), clearedTeam.get("playerInfoMode").getAsString());
		assertEquals(defaults.getTeamColorMode().name(), clearedTeam.get("teamColorMode").getAsString());
	}

	@Test
	void oldJsonWithoutTheNewListsKeepsTheirDefaults() {
		ClientConfig config = new Gson().fromJson("{\"pingVolume\":42}", ClientConfig.class);

		config.validate((key, suppliedValue, effectiveValue) -> {});

		assertEquals(List.of("*:*"), config.getBlockDisplayWhitelist());
		assertEquals(List.of(), config.getBlockShapeBlacklist());
		assertTrue(new Gson().toJson(config).contains("\"blockDisplayWhitelist\""));
		assertTrue(new Gson().toJson(config).contains("\"blockShapeBlacklist\""));
	}

	@Test
	void oldJsonWithoutMarkerDisplayDurationUsesFollowServerDefault() {
		ClientConfig config = new Gson().fromJson("{\"pingVolume\":42}", ClientConfig.class);

		config.validate((key, suppliedValue, effectiveValue) -> {});

		assertEquals(ClientConfigBounds.FOLLOW_SERVER_MARKER_DISPLAY_DURATION, config.getEffectiveMarkerDisplayDuration());
		assertTrue(new Gson().toJson(config).contains("\"markerDisplayDuration\":0"));
	}

	@Test
	void markerDisplayDurationSetterAndValidationKeepSentinelAndCustomBoundsSafe() {
		ClientConfig config = new ClientConfig();

		config.setMarkerDisplayDuration(-1);
		assertEquals(0, config.getEffectiveMarkerDisplayDuration());
		config.setMarkerDisplayDuration(ClientConfigBounds.MAX_MARKER_DISPLAY_DURATION + 1);
		assertEquals(ClientConfigBounds.MAX_MARKER_DISPLAY_DURATION, config.getEffectiveMarkerDisplayDuration());

		config.markerDisplayDuration = Integer.MIN_VALUE;
		List<ClampWarning> warnings = new ArrayList<>();
		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(0, config.getEffectiveMarkerDisplayDuration());
		assertEquals(List.of(new ClampWarning("markerDisplayDuration", Integer.MIN_VALUE, 0)), warnings);
	}

	@Test
	void unvalidatedMarkerDurationUsesTheEffectiveValueInConfigComparisons() {
		ClientConfig unvalidated = new Gson().fromJson("{\"markerDisplayDuration\":-1}", ClientConfig.class);
		ClientConfig following = new ClientConfig();
		following.setMarkerDisplayDuration(0);

		assertEquals(following.getEffectiveMarkerDisplayDuration(), unvalidated.getEffectiveMarkerDisplayDuration());
		assertEquals(following, unvalidated);
		assertEquals(following.hashCode(), unvalidated.hashCode());
	}

	@Test
	void markerDisplayDurationRoundTripsThroughJsonPersistence() {
		ClientConfig original = new ClientConfig();
		original.setMarkerDisplayDuration(23);

		ClientConfig restored = new Gson().fromJson(new Gson().toJson(original), ClientConfig.class);
		restored.validate((key, suppliedValue, effectiveValue) -> {});

		assertEquals(23, restored.getEffectiveMarkerDisplayDuration());
	}

	@Test
	void maxTargetInfoLinesSetterAndValidationClampToSupportedRange() {
		ClientConfig config = new ClientConfig();
		config.setMaxTargetInfoLines(-1);
		assertEquals(ClientConfigBounds.MIN_TARGET_INFO_LINES, config.getMaxTargetInfoLines());
		config.setMaxTargetInfoLines(7);
		assertEquals(7, config.getMaxTargetInfoLines());
		config.setMaxTargetInfoLines(ClientConfigBounds.MAX_TARGET_INFO_LINES + 1);
		assertEquals(ClientConfigBounds.MAX_TARGET_INFO_LINES, config.getMaxTargetInfoLines());

		ClientConfig configFromJson = new Gson().fromJson(
			"{\"maxTargetInfoLines\":" + Integer.MAX_VALUE + "}", ClientConfig.class);
		List<ClampWarning> warnings = new ArrayList<>();
		configFromJson.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(ClientConfigBounds.MAX_TARGET_INFO_LINES, configFromJson.getMaxTargetInfoLines());
		assertEquals(List.of(new ClampWarning("maxTargetInfoLines", Integer.MAX_VALUE,
			ClientConfigBounds.MAX_TARGET_INFO_LINES)), warnings);

		configFromJson.maxTargetInfoLines = Integer.MIN_VALUE;
		warnings.clear();
		configFromJson.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(ClientConfigBounds.MIN_TARGET_INFO_LINES, configFromJson.getMaxTargetInfoLines());
		assertEquals(List.of(new ClampWarning("maxTargetInfoLines", Integer.MIN_VALUE,
			ClientConfigBounds.MIN_TARGET_INFO_LINES)), warnings);
	}

	@Test
	void nullBlankAndMalformedConfiguredListsAreInvalid() {
		for (String json : List.of(
			"{\"blockDisplayWhitelist\":null}",
			"{\"blockShapeBlacklist\":null}",
			"{\"blockDisplayWhitelist\":[\" \"]}",
			"{\"blockShapeBlacklist\":[\"minecraft:stone:*\"]}")) {
			ClientConfig config = new Gson().fromJson(json, ClientConfig.class);
			assertThrows(IllegalArgumentException.class, () -> config.validate((key, supplied, effective) -> {}), json);
		}
	}

	@Test
	void matcherIsCompiledAtValidationAndSetTimeInsteadOfPerFrame() {
		ClientConfig config = new ClientConfig();
		BlockDisplayPolicy initial = config.getBlockDisplayPolicy();

		config.validate((key, suppliedValue, effectiveValue) -> {});
		assertTrue(initial != config.getBlockDisplayPolicy());

		BlockDisplayPolicy afterValidation = config.getBlockDisplayPolicy();
		config.setBlockShapeBlacklist(List.of("minecraft:stone"));
		assertTrue(afterValidation != config.getBlockDisplayPolicy());
		assertEquals(List.of("minecraft:stone"), config.getBlockShapeBlacklist());
	}

	@Test
	void clampWarningMessageUsesConcreteValuesWithoutPlaceholders() {
		String message = ClientConfig.formatClampWarning("wheelHoldMillis", -1, 100);

		assertEquals(
			"Client config value clamped: key=wheelHoldMillis, supplied=-1, effective=100",
			message);
		assertFalse(message.contains("{}"));
	}

	@Test
	void directJsonValuesAreValidatedBeforeUse() {
		ClientConfig config = new Gson().fromJson(
			"{\"wheelHoldMillis\":" + Integer.MIN_VALUE
				+ ",\"longPressCompatibilityMode\":true,\"longPressCompatibilitySliceMillis\":"
				+ ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS
				+ ",\"cancelHalfConeAngleDegrees\":" + Integer.MIN_VALUE
				+ ",\"wheelOpacity\":0"
				+ ",\"wheelTargetOpacity\":" + Integer.MAX_VALUE
				+ ",\"wheelFontSize\":1000"
				+ ",\"wheelTargetFontSize\":" + Integer.MIN_VALUE + "}",
			ClientConfig.class);
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS, config.getWheelHoldMillis());
		assertTrue(config.isLongPressCompatibilityMode());
		assertEquals(ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS,
			config.getLongPressCompatibilitySliceMillis());
		assertEquals(ClientConfigBounds.MIN_CANCEL_HALF_CONE_ANGLE_DEGREES, config.getCancelHalfConeAngleDegrees());
		assertEquals(ClientConfigBounds.MIN_WHEEL_OPACITY, config.getWheelOpacity());
		assertEquals(ClientConfigBounds.MAX_WHEEL_TARGET_OPACITY, config.getWheelTargetOpacity());
		assertEquals(ClientConfigBounds.MAX_WHEEL_FONT_SIZE, config.getWheelFontSize());
		assertEquals(ClientConfigBounds.MIN_WHEEL_TARGET_FONT_SIZE, config.getWheelTargetFontSize());
		assertEquals(
			List.of(
				new ClampWarning("wheelHoldMillis", Integer.MIN_VALUE, ClientConfigBounds.MIN_WHEEL_HOLD_MILLIS),
				new ClampWarning("cancelHalfConeAngleDegrees", Integer.MIN_VALUE,
					ClientConfigBounds.MIN_CANCEL_HALF_CONE_ANGLE_DEGREES),
				new ClampWarning("wheelOpacity", 0, ClientConfigBounds.MIN_WHEEL_OPACITY),
				new ClampWarning("wheelTargetOpacity", Integer.MAX_VALUE, ClientConfigBounds.MAX_WHEEL_TARGET_OPACITY),
				new ClampWarning("wheelFontSize", 1000, ClientConfigBounds.MAX_WHEEL_FONT_SIZE),
				new ClampWarning("wheelTargetFontSize", Integer.MIN_VALUE,
					ClientConfigBounds.MIN_WHEEL_TARGET_FONT_SIZE)),
			warnings);
	}

	@Test
	void directJsonCompatibilitySliceIsCappedByAnExplicitValidHold() {
		int holdMillis = 210;
		ClientConfig config = new Gson().fromJson(
			"{\"wheelHoldMillis\":" + holdMillis
				+ ",\"longPressCompatibilitySliceMillis\":" + Integer.MAX_VALUE + "}",
			ClientConfig.class);
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(holdMillis, config.getWheelHoldMillis());
		assertEquals(holdMillis / 2, config.getLongPressCompatibilitySliceMillis());
		assertEquals(List.of(new ClampWarning("longPressCompatibilitySliceMillis", Integer.MAX_VALUE,
			holdMillis / 2)), warnings);
	}

	@Test
	void extendedOpacityRangesValidateAndRoundTripWithoutClampingLegalValues() {
		ClientConfig config = new Gson().fromJson("""
			{"wheelOpacity":127,"wheelTargetOpacity":150,
			 "spatialSelector":{"stroke":30,"deadzone":30,"trailOpacity":149}}
			""", ClientConfig.class);
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(List.of(), warnings);
		assertEquals(127, config.getWheelOpacity());
		assertEquals(150, config.getWheelTargetOpacity());
		assertEquals(30, config.getSpatialSelector().getDeadzone());
		assertEquals(149, config.getSpatialSelector().getTrailOpacity());

		ClientConfig restored = new Gson().fromJson(new Gson().toJson(config), ClientConfig.class);
		restored.validate((key, suppliedValue, effectiveValue) -> {});

		assertEquals(127, restored.getWheelOpacity());
		assertEquals(150, restored.getWheelTargetOpacity());
		assertEquals(30, restored.getSpatialSelector().getDeadzone());
		assertEquals(149, restored.getSpatialSelector().getTrailOpacity());
	}

	@Test
	void validDefaultConfigProducesNoClampWarnings() {
		ClientConfig config = new ClientConfig();
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(List.of(), warnings);
	}

	@Test
	void markerScalesClampRawJsonToSupportedRangeWithoutQuantizing() {
		ClientConfig config = new Gson().fromJson("""
			{"pingIconScale":0.0999,"pingTargetTextScale":0.1,
			 "pingDistanceTextScale":1.37,"pingExtraTextScale":20,
			 "pingAuthorLabelScale":20.0001}
			""", ClientConfig.class);

		config.validate((key, suppliedValue, effectiveValue) -> {});

		assertEquals(0, new BigDecimal("0.1").compareTo(config.getPingIconScale()));
		assertEquals(0, new BigDecimal("0.1").compareTo(config.getPingTargetTextScale()));
		assertEquals(0, new BigDecimal("1.37").compareTo(config.getPingDistanceTextScale()));
		assertEquals(0, new BigDecimal("20").compareTo(config.getPingExtraTextScale()));
		assertEquals(0, new BigDecimal("20").compareTo(config.getPingAuthorLabelScale()));
	}

	@Test
	void markerScaleAccessorsClampIndependentlyAndNullFallsBackToOwnFieldDefault() {
		ClientConfig defaults = new ClientConfig();
		ClientConfig config = new ClientConfig();
		config.setPingIconScale(new BigDecimal("0.35"));
		config.setPingTargetTextScale(new BigDecimal("1.37"));
		config.setPingDistanceTextScale(new BigDecimal("2.50000000000000001"));
		config.setPingExtraTextScale(new BigDecimal("7"));
		config.setPingAuthorLabelScale(new BigDecimal("20"));
		assertEquals(new BigDecimal("0.35"), config.getPingIconScale());
		assertEquals(new BigDecimal("1.37"), config.getPingTargetTextScale());
		assertEquals(new BigDecimal("2.50000000000000001"), config.getPingDistanceTextScale());
		assertEquals(new BigDecimal("7"), config.getPingExtraTextScale());
		assertEquals(new BigDecimal("20"), config.getPingAuthorLabelScale());

		config.setPingIconScale(new BigDecimal("0.099999"));
		config.setPingTargetTextScale(new BigDecimal("21"));
		config.setPingDistanceTextScale(null);
		assertEquals(ClientConfigBounds.MIN_MARKER_SCALE, config.getPingIconScale());
		assertEquals(ClientConfigBounds.MAX_MARKER_SCALE, config.getPingTargetTextScale());
		assertEquals(defaults.getPingDistanceTextScale(), config.getPingDistanceTextScale());
		assertEquals(new BigDecimal("7"), config.getPingExtraTextScale());
		assertEquals(new BigDecimal("20"), config.getPingAuthorLabelScale());

		config.setPingIconScale(null);
		config.setPingTargetTextScale(null);
		config.setPingExtraTextScale(null);
		config.setPingAuthorLabelScale(null);
		assertMarkerScalesMatch(defaults, config);

		ClientConfig nullFields = new Gson().fromJson("""
			{"pingIconScale":null,"pingTargetTextScale":null,"pingDistanceTextScale":null,
			 "pingExtraTextScale":null,"pingAuthorLabelScale":null}
			""", ClientConfig.class);
		assertMarkerScalesMatch(defaults, nullFields);
		nullFields.validate((key, suppliedValue, effectiveValue) -> {});
		assertMarkerScalesMatch(defaults, nullFields);
	}

	private static void assertMarkerScalesMatch(ClientConfig expected, ClientConfig actual) {
		assertEquals(expected.getPingIconScale(), actual.getPingIconScale());
		assertEquals(expected.getPingTargetTextScale(), actual.getPingTargetTextScale());
		assertEquals(expected.getPingDistanceTextScale(), actual.getPingDistanceTextScale());
		assertEquals(expected.getPingExtraTextScale(), actual.getPingExtraTextScale());
		assertEquals(expected.getPingAuthorLabelScale(), actual.getPingAuthorLabelScale());
	}

	@Test
	void legacyWheelFontSizeRemainsTheOptionFontAndTargetFontDefaultsSeparately() {
		ClientConfig baseline = new ClientConfig();
		ClientConfig config = new Gson().fromJson("{\"wheelFontSize\":250}", ClientConfig.class);
		ClientConfig explicitTarget = new Gson().fromJson(
			"{\"wheelFontSize\":250,\"wheelTargetFontSize\":80}", ClientConfig.class);

		config.validate((key, suppliedValue, effectiveValue) -> {});
		explicitTarget.validate((key, suppliedValue, effectiveValue) -> {});

		assertEquals(250, config.getWheelFontSize());
		assertEquals(baseline.getWheelTargetFontSize(), config.getWheelTargetFontSize());
		assertEquals(250, explicitTarget.getWheelFontSize());
		assertEquals(80, explicitTarget.getWheelTargetFontSize());
	}

	@Test
	void legacyRadiusValuesAreNotReadOrPersistedAndNeverSeedSpatialPreferences() {
		ClientConfig config = new Gson().fromJson(
			"{\"wheelInnerRadius\":63,\"wheelOuterRadius\":231}", ClientConfig.class);
		config.validate((key, suppliedValue, effectiveValue) -> {});

		var serialized = new Gson().toJsonTree(config).getAsJsonObject();
		assertFalse(serialized.has("wheelInnerRadius"));
		assertFalse(serialized.has("wheelOuterRadius"));
		assertEquals(new SpatialSelectorSettings(), config.getSpatialSelector());
	}

	@Test
	void channelTruncationDoesNotProduceClampWarnings() {
		String channel = "channel-value-that-must-not-be-logged-".repeat(5);
		ClientConfig config = new Gson().fromJson(
			new Gson().toJson(java.util.Map.of("channel", channel)),
			ClientConfig.class);
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(ClientConfig.MAX_CHANNEL_LENGTH, config.channel.length());
		assertEquals(List.of(), warnings);
	}

	@Test
	void compatibilitySettersClampEachOtherWhenHoldChanges() {
		ClientConfig config = new ClientConfig();
		int initialHold = 210;
		config.setWheelHoldMillis(initialHold);

		config.setLongPressCompatibilitySliceMillis(Integer.MAX_VALUE);
		assertEquals(initialHold / 2, config.getLongPressCompatibilitySliceMillis());

		config.setWheelHoldMillis(100);
		assertEquals(100, config.getWheelHoldMillis());
		assertEquals(100 / 2, config.getLongPressCompatibilitySliceMillis());

		config.setLongPressCompatibilitySliceMillis(ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS);
		config.setWheelHoldMillis(ClientConfigBounds.MAX_WHEEL_HOLD_MILLIS);
		assertEquals(ClientConfigBounds.MIN_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS,
			config.getLongPressCompatibilitySliceMillis());

		config.longPressCompatibilitySliceMillis = Integer.MAX_VALUE;
		assertEquals(ClientConfigBounds.MAX_LONG_PRESS_COMPATIBILITY_SLICE_MILLIS,
			config.getEffectiveLongPressCompatibilitySliceMillis());
	}

	@Test
	void negativeRangeDistancesRecoverToTheirOwnDefaultsDuringValidation() {
		ClientConfig defaults = new ClientConfig();
		ClientConfig config = new Gson().fromJson(
			"{\"pingDistance\":-1,\"raycastDistance\":-2,\"pingVolume\":42,\"wheelHoldMillis\":210}",
			ClientConfig.class);
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(defaults.getPingDistance(), config.getPingDistance());
		assertEquals(defaults.getRaycastDistance(), config.getRaycastDistance());
		assertEquals(42, config.getPingVolume());
		assertEquals(210, config.getWheelHoldMillis());
		assertEquals(
			List.of(
				new ClampWarning("pingDistance", -1, defaults.getPingDistance()),
				new ClampWarning("raycastDistance", -2, defaults.getRaycastDistance())),
			warnings);
	}

	@Test
	void zeroAndUncappedRangeDistancesRemainValidDuringValidation() {
		ClientConfig config = new Gson().fromJson(
			"{\"pingDistance\":" + Integer.MAX_VALUE + ",\"raycastDistance\":0}",
			ClientConfig.class);
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(Integer.MAX_VALUE, config.getPingDistance());
		assertEquals(0, config.getRaycastDistance());
		assertEquals(List.of(), warnings);
	}

	@Test
	void rangeDistanceSettersRestoreOnlyTheInvalidFieldToItsDefault() {
		ClientConfig defaults = new ClientConfig();
		ClientConfig config = new ClientConfig();

		config.setPingDistance(-1);
		assertEquals(defaults.getPingDistance(), config.getPingDistance());
		config.setRaycastDistance(-2);
		assertEquals(defaults.getRaycastDistance(), config.getRaycastDistance());

		config.setPingDistance(0);
		config.setRaycastDistance(Integer.MAX_VALUE);
		assertEquals(0, config.getPingDistance());
		assertEquals(Integer.MAX_VALUE, config.getRaycastDistance());

		config.setPingDistance(-3);
		assertEquals(defaults.getPingDistance(), config.getPingDistance());
		assertEquals(Integer.MAX_VALUE, config.getRaycastDistance(),
			"one invalid field must not reset the other");
	}

	private record ClampWarning(String key, int suppliedValue, int effectiveValue) {}
}
