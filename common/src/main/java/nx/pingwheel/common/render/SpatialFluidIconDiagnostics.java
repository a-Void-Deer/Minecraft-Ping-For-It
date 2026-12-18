package nx.pingwheel.common.render;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Render-thread history contains only validated row IDs and route codes, never sprites or failures. */
@NotNullByDefault
final class SpatialFluidIconDiagnostics {
	static final int MAX_TRACKED_FLUIDS = 256;
	private final Map<String, History> degraded = new HashMap<>();
	private final DiagnosticChannel drawFailures =
		DiagnosticChannel.interval("selector-fluid-icon", Duration.ofSeconds(10));
	private final DiagnosticChannel resolutionFailures =
		DiagnosticChannel.interval("selector-fluid-icon-resolution", Duration.ofSeconds(10));
	private final DiagnosticChannel legacyReplacements =
		DiagnosticChannel.interval("selector-fluid-icon-legacy", Duration.ofSeconds(10));

	/** Native lookup and drawing can recover independently, even on different frames. */
	@NotNullByDefault
	private static final class History {
		@Nullable Route fallback;
		@Nullable String drawStage;
	}

	private void remember(@Nullable String fluidId, @Nullable Route fallback, @Nullable String drawStage) {
		if (fluidId == null || (degraded.size() >= MAX_TRACKED_FLUIDS && !degraded.containsKey(fluidId))) return;
		var history = degraded.computeIfAbsent(fluidId, ignored -> new History());
		if (fallback != null) history.fallback = fallback;
		if (drawStage != null) history.drawStage = drawStage;
	}

	@NotNullByDefault
	record Route(String nativeReason, String legacyReason, String selection) {
		static final Route NATIVE = new Route("usable", "not-attempted-native", "native-sprite");

		String detail(@Nullable String fluidId) {
			return "lane=FLUID; fluid=" + fluidId + "; native=" + nativeReason + "; legacy=" + legacyReason
				+ "; resolution=" + selection;
		}
	}

	void observed(@Nullable String fluidId, Route route) {
		boolean recovered = route == Route.NATIVE;
		if (fluidId == null || (recovered && degraded.isEmpty())) return;
		if (!recovered && !Diagnostics.profile(DiagnosticSide.CLIENT).includes(LoggingProfile.DEEP)) return;
		@Nullable History history = degraded.get(fluidId);
		@Nullable Route previous = history == null ? null : history.fallback;
		if (route.equals(previous)) return;
		// Pin admitted fluids until recovery: a repeating list larger than the cap must not churn every frame.
		if (recovered) {
			if (history == null || previous == null) return;
			history.fallback = null;
			if (history.drawStage == null) degraded.remove(fluidId);
		} else if (history == null && degraded.size() >= MAX_TRACKED_FLUIDS) return;
		String sentence = recovered
			? "The wheel selected the native still sprite after a previous fluid icon fallback."
			: route.selection.equals("legacy-sprite")
				? "No usable native still sprite was available, so the wheel selected the legacy block sprite."
				: "Neither fluid sprite route supplied a usable sprite, so the selector will show only the row text.";
		String change = recovered ? "recovered" : previous == null ? "first" : "changed";
		boolean reported = Diagnostics.client().atDetailed().report(Level.DEBUG, "selector/fluid-icon/degraded", route.selection,
			sentence, () -> route.detail(fluidId) + "; change=" + change + (previous == null ? ""
				: "; previous=" + previous.nativeReason + "/" + previous.legacyReason + "/" + previous.selection), null);
		if (reported && !recovered) remember(fluidId, route, null);
	}

	void resolutionFailed(@Nullable String fluidId, Route route, Throwable failure) {
		boolean replaced = route.selection.equals("legacy-sprite");
		boolean reported = Diagnostics.client().atNormal().rateLimited(replaced ? legacyReplacements : resolutionFailures).report(Level.WARN,
			"selector/fluid-icon/resolution-failed", route.selection, replaced
				? "The native fluid sprite lookup failed, so the wheel selected the legacy block sprite."
				: "The fluid sprite lookup failed without a usable replacement, so the wheel will show only the row text.",
			() -> route.detail(fluidId), failure);
		if (reported) remember(fluidId, route, null);
	}

	void drawFailed(@Nullable String fluidId, Route route, String stage, int x, int y, float tint, float alpha, Throwable failure) {
		boolean reported = Diagnostics.client().atNormal().rateLimited(drawFailures).report(Level.ERROR,
			"selector/fluid-icon/draw-failed", "text-only",
			"Drawing the selected fluid sprite failed, so the selector will show only the row text.",
			() -> route.detail(fluidId) + "; stage=" + stage + "; x=" + x + "; y=" + y + "; tint=" + tint + "; alpha=" + alpha,
			failure);
		if (reported) remember(fluidId, null, stage);
	}

	void drawn(@Nullable String fluidId, Route route) {
		if (fluidId == null || degraded.isEmpty()) return;
		@Nullable History history = degraded.get(fluidId);
		if (history == null || history.drawStage == null) return;
		String previousStage = history.drawStage;
		history.drawStage = null;
		if (history.fallback == null) degraded.remove(fluidId);
		Diagnostics.client().atDetailed().report(Level.DEBUG, "selector/fluid-icon/draw-recovered", "drawn",
			"The wheel drew the fluid icon successfully after a previous drawing failure.",
			() -> route.detail(fluidId) + "; change=recovered; previousStage=" + previousStage, null);
	}
}
