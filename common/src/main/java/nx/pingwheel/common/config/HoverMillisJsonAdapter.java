package nx.pingwheel.common.config;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Type;
import java.math.BigDecimal;

/**
 * Decodes the persisted Back Dwell preference before Gson narrows its JSON
 * number to an {@code int}. Only the exact mathematical value -1 is the
 * follow-Entry-Dwell sentinel; a value outside the supported interval clamps
 * to an endpoint, and an in-range number keeps the ordinary narrowing result.
 * Missing and null members keep the model-initialized default instead.
 */
@NotNullByDefault
final class HoverMillisJsonAdapter implements JsonDeserializer<Integer>, JsonSerializer<Integer> {

	private static final BigDecimal FOLLOW_ENTRY_DWELL =
		BigDecimal.valueOf(SpatialSelectorSettings.FOLLOW_ENTRY_DWELL_MILLIS);
	private static final BigDecimal MIN_HOVER =
		BigDecimal.valueOf(SpatialSelectorSettings.MIN_HOVER_MILLIS);
	private static final BigDecimal MAX_HOVER =
		BigDecimal.valueOf(SpatialSelectorSettings.MAX_HOVER_MILLIS);

	@Override
	public @Nullable Integer deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) {
		if (json.isJsonNull()) return null;
		if (!json.isJsonPrimitive() || !json.getAsJsonPrimitive().isNumber()) {
			// Preserve the ordinary integer adapter's accepted input and failures.
			return context.deserialize(json, Integer.class);
		}

		BigDecimal value;
		try {
			value = json.getAsBigDecimal();
		} catch (RuntimeException malformedNumber) {
			return context.deserialize(json, Integer.class);
		}

		// Compare exact mathematical values before narrowing, so an overflowing
		// or fractional number cannot become the sentinel through a truncating
		// int conversion. Out-of-range values also avoid that conversion.
		if (value.compareTo(FOLLOW_ENTRY_DWELL) == 0) {
			return SpatialSelectorSettings.FOLLOW_ENTRY_DWELL_MILLIS;
		}
		if (value.compareTo(MIN_HOVER) < 0) return SpatialSelectorSettings.MIN_HOVER_MILLIS;
		if (value.compareTo(MAX_HOVER) > 0) return SpatialSelectorSettings.MAX_HOVER_MILLIS;
		return value.intValue();
	}

	@Override
	public JsonElement serialize(Integer src, Type typeOfSrc, JsonSerializationContext context) {
		return new JsonPrimitive(src);
	}
}
