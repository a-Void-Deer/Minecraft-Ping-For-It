package nx.pingwheel.common.config;

import com.google.gson.Gson;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class ClientConfigDirectionIndicatorTest {
	private static final @Unmodifiable List<DirectionIndicatorPosition> POSITIONS = List.of(
		DirectionIndicatorPosition.OFF,
		DirectionIndicatorPosition.CROSSHAIR,
		DirectionIndicatorPosition.SCREEN_EDGE);

	private final Gson gson = new Gson();

	@Test
	void positionDefaultsToScreenEdgeAndRoundTripsByItsPersistedName() {
		ClientConfig config = new ClientConfig();

		assertEquals(DirectionIndicatorPosition.SCREEN_EDGE, config.getDirectionIndicatorPosition());

		for (DirectionIndicatorPosition position : POSITIONS) {
			config.setDirectionIndicatorPosition(position);
			assertEquals(position, config.getDirectionIndicatorPosition());

			String serialized = gson.toJson(config);
			assertTrue(serialized.contains(
				"\"directionIndicatorPosition\":\"" + position.name() + "\""), position.name());

			ClientConfig restored = gson.fromJson(serialized, ClientConfig.class);
			restored.validate((key, suppliedValue, effectiveValue) -> {});
			assertEquals(position, restored.getDirectionIndicatorPosition(), position.name());
		}
	}

	@Test
	void missingNullOrUnknownPositionsRecoverToTheDefault() {
		ClientConfig missing = gson.fromJson("{\"pingVolume\":42}", ClientConfig.class);
		missing.validate((key, suppliedValue, effectiveValue) -> {});
		assertEquals(DirectionIndicatorPosition.SCREEN_EDGE, missing.getDirectionIndicatorPosition());

		for (String json : List.of(
			"{\"directionIndicatorPosition\":null}",
			"{\"directionIndicatorPosition\":\"not_a_position\"}")) {
			ClientConfig config = gson.fromJson(json, ClientConfig.class);

			assertEquals(DirectionIndicatorPosition.SCREEN_EDGE, config.getDirectionIndicatorPosition(),
				"the runtime getter must be safe before validation: " + json);
			config.validate((key, suppliedValue, effectiveValue) -> {});
			assertEquals(DirectionIndicatorPosition.SCREEN_EDGE, config.getDirectionIndicatorPosition(), json);
			assertTrue(gson.toJson(config).contains("\"directionIndicatorPosition\":\"SCREEN_EDGE\""), json);
		}
	}

	@Test
	void positionSetterUsesTheEffectiveDefaultForNull() {
		ClientConfig config = new ClientConfig();

		config.setDirectionIndicatorPosition(DirectionIndicatorPosition.OFF);
		config.setDirectionIndicatorPosition(null);

		assertEquals(DirectionIndicatorPosition.SCREEN_EDGE, config.getDirectionIndicatorPosition());
	}

	@ResourceLock(Resources.LOCALE)
	@Test
	void labelsAreLowercaseAndLocaleIndependent() {
		Locale previous = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("tr-TR"));

			assertEquals("off", DirectionIndicatorPosition.OFF.toString());
			assertEquals("crosshair", DirectionIndicatorPosition.CROSSHAIR.toString());
			assertEquals("screen_edge", DirectionIndicatorPosition.SCREEN_EDGE.toString());
		} finally {
			Locale.setDefault(previous);
		}
	}

	@Test
	void freshAndMissingConfigsUseTheConfirmedDirectionIndicatorDefaults() {
		assertConfirmedDirectionIndicatorDefaults(new ClientConfig());

		ClientConfig missing = gson.fromJson("{\"pingVolume\":42}", ClientConfig.class);
		assertConfirmedDirectionIndicatorDefaults(missing);
		missing.validate((key, suppliedValue, effectiveValue) -> {});
		assertConfirmedDirectionIndicatorDefaults(missing);
	}

	@Test
	void radiusSetterClampsAndRetainsInteriorValues() {
		ClientConfig config = new ClientConfig();

		config.setDirectionIndicatorRadius(ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS - 1);
		assertEquals(ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS, config.getDirectionIndicatorRadius());

		config.setDirectionIndicatorRadius(ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS + 1);
		assertEquals(ClientConfigBounds.MIN_DIRECTION_INDICATOR_RADIUS + 1, config.getDirectionIndicatorRadius());

		config.setDirectionIndicatorRadius(ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS + 1);
		assertEquals(ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS, config.getDirectionIndicatorRadius());
	}

	@Test
	void eachSafeZoneSetterClampsIndependently() {
		ClientConfig config = new ClientConfig();

		config.setSafeZoneLeft(ClientConfigBounds.MIN_SAFE_ZONE - 1);
		assertEquals(ClientConfigBounds.MIN_SAFE_ZONE, config.getSafeZoneLeft());

		config.setSafeZoneRight(ClientConfigBounds.MAX_SAFE_ZONE + 1);
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, config.getSafeZoneRight());

		config.setSafeZoneTop(42);
		config.setSafeZoneBottom(ClientConfigBounds.MIN_SAFE_ZONE - 1);

		assertEquals(42, config.getSafeZoneTop(), "one inset must not affect another");
		assertEquals(ClientConfigBounds.MIN_SAFE_ZONE, config.getSafeZoneBottom());
	}

	@Test
	void loadingClampsDirectionIndicatorNumbersWithWarnings() {
		ClientConfig config = new ClientConfig();
		config.directionIndicatorRadius = ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS + 1;
		config.safeZoneLeft = ClientConfigBounds.MIN_SAFE_ZONE - 1;
		config.safeZoneRight = ClientConfigBounds.MAX_SAFE_ZONE + 1;
		config.safeZoneTop = Integer.MIN_VALUE;
		config.safeZoneBottom = Integer.MAX_VALUE;
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS, config.getDirectionIndicatorRadius());
		assertEquals(ClientConfigBounds.MIN_SAFE_ZONE, config.getSafeZoneLeft());
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, config.getSafeZoneRight());
		assertEquals(ClientConfigBounds.MIN_SAFE_ZONE, config.getSafeZoneTop());
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, config.getSafeZoneBottom());
		assertEquals(
			List.of(
				new ClampWarning(
					"directionIndicatorRadius",
					ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS + 1,
					ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS),
				new ClampWarning(
					"safeZoneLeft",
					ClientConfigBounds.MIN_SAFE_ZONE - 1,
					ClientConfigBounds.MIN_SAFE_ZONE),
				new ClampWarning(
					"safeZoneRight",
					ClientConfigBounds.MAX_SAFE_ZONE + 1,
					ClientConfigBounds.MAX_SAFE_ZONE),
				new ClampWarning("safeZoneTop", Integer.MIN_VALUE, ClientConfigBounds.MIN_SAFE_ZONE),
				new ClampWarning("safeZoneBottom", Integer.MAX_VALUE, ClientConfigBounds.MAX_SAFE_ZONE)),
			warnings);
	}

	@Test
	void maximumLegalValuesSurviveValidationUnchanged() {
		ClientConfig config = new ClientConfig();
		config.setDirectionIndicatorRadius(ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS);
		config.setSafeZoneLeft(ClientConfigBounds.MAX_SAFE_ZONE);
		config.setSafeZoneRight(ClientConfigBounds.MAX_SAFE_ZONE);
		config.setSafeZoneTop(ClientConfigBounds.MAX_SAFE_ZONE);
		config.setSafeZoneBottom(ClientConfigBounds.MAX_SAFE_ZONE);
		List<ClampWarning> warnings = new ArrayList<>();

		config.validate((key, suppliedValue, effectiveValue) ->
			warnings.add(new ClampWarning(key, suppliedValue, effectiveValue)));

		assertEquals(List.of(), warnings);
		assertEquals(ClientConfigBounds.MAX_DIRECTION_INDICATOR_RADIUS, config.getDirectionIndicatorRadius());
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, config.getSafeZoneLeft());
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, config.getSafeZoneRight());
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, config.getSafeZoneTop());
		assertEquals(ClientConfigBounds.MAX_SAFE_ZONE, config.getSafeZoneBottom());
	}

	@Test
	void directionIndicatorNumbersRoundTripThroughJsonPersistence() {
		ClientConfig original = new ClientConfig();
		original.setDirectionIndicatorRadius(37);
		original.setSafeZoneLeft(11);
		original.setSafeZoneRight(22);
		original.setSafeZoneTop(33);
		original.setSafeZoneBottom(44);

		ClientConfig restored = gson.fromJson(gson.toJson(original), ClientConfig.class);
		restored.validate((key, suppliedValue, effectiveValue) -> {});

		assertEquals(37, restored.getDirectionIndicatorRadius());
		assertEquals(11, restored.getSafeZoneLeft());
		assertEquals(22, restored.getSafeZoneRight());
		assertEquals(33, restored.getSafeZoneTop());
		assertEquals(44, restored.getSafeZoneBottom());
	}

	private static void assertConfirmedDirectionIndicatorDefaults(ClientConfig config) {
		assertEquals(50, config.getDirectionIndicatorRadius());
		assertEquals(5, config.getSafeZoneTop());
		assertEquals(5, config.getSafeZoneLeft());
		assertEquals(5, config.getSafeZoneRight());
		assertEquals(60, config.getSafeZoneBottom());
	}

	private record ClampWarning(String key, int suppliedValue, int effectiveValue) {}
}
