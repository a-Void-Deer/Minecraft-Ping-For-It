package nx.pingwheel.common.client.marker;

import java.time.Duration;
import java.util.function.Supplier;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;

/** Independent admission for recoverable CPU failures; never used for a drawing or cleanup failure. */
@NotNullByDefault
enum MarkerDisplayFailure {
	FRAME("frame", "Marker HUD preparation failed. The client will skip this frame and try again next frame."),
	VIEW("view", "The client could not prepare one marker and will omit it from this frame."),
	OWNER("owner", "The client could not look up the marker owner and will omit the author and portrait."),
	ITEM("item", "The client could not build the authorized item icon and will use the ordinary marker icon."),
	LOOKUP("entity-lookup", "The entity lookup failed. The marker will use its last live point or its anchor."),
	PARENT("entity-frame", "The entity render frame could not be resolved, so no live marker point is available."),
	POINT("entity-point", "The entity could not be projected to a world point, so no live marker point is available.");

	private final String code;
	private final String sentence;
	private final DiagnosticChannel failures;

	MarkerDisplayFailure(String code, String sentence) {
		this.code = code;
		this.sentence = sentence;
		failures = DiagnosticChannel.interval("marker-hud/" + code, Duration.ofSeconds(10));
	}

	void report(Throwable failure, Supplier<String> detail) {
		Diagnostics.client().atNormal().rateLimited(failures).report(Level.WARN, "marker-hud/prepare", code,
			sentence, detail, failure);
	}
}
