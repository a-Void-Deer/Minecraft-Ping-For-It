package nx.pingwheel.common.client.marker;

import java.util.List;
import java.util.Objects;

import nx.pingwheel.common.domain.MarkerId;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

/** One marker's own candidates, before the GUI combines same-target sources. */
@NotNullByDefault
public record HudSource<T>(@NotNull MarkerId sourceId, int markerArgb, @NotNull @Unmodifiable List<@NotNull T> rows) {
	public HudSource {
		Objects.requireNonNull(sourceId, "sourceId");
		rows = List.copyOf(rows);
	}
}
