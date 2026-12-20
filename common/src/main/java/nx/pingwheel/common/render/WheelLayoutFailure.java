package nx.pingwheel.common.render;

import java.time.Duration;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Only detached preparation can raise this signal. Input and dispatch exceptions are not layout failures. */
@NotNullByDefault
public final class WheelLayoutFailure extends RuntimeException {
	@NotNullByDefault
	public enum Stage {
		OPEN("open"), WINDOW("input-frame"), VIEWPORT("viewport"), INVENTORY("inventory-layout"), ROW("row-measurement"),
		SNAPSHOT("snapshot"), FRAME("frame-layout"), NODE("node-layout");

		private final String code;
		private final String site;
		private final DiagnosticChannel active;
		private final DiagnosticChannel detached;

		Stage(String code) {
			this.code = code;
			site = "selector/" + code;
			active = DiagnosticChannel.interval(site, Duration.ofSeconds(10));
			detached = DiagnosticChannel.interval(site + "/detached", Duration.ofSeconds(10));
		}

		public void recovered() {
			Diagnostics.client().atDetailed().report(Level.DEBUG, site, "recovered",
				"The wheel completed the preparation step that previously interrupted it.", () -> "stage=" + code, null);
		}
	}

	private final Stage stage;
	private final SpatialInventoryView.@Nullable Row row;

	WheelLayoutFailure(Stage stage, SpatialInventoryView.@Nullable Row row, Throwable failure) {
		super(null, failure, false, false);
		this.stage = stage;
		this.row = row;
	}

	public static WheelLayoutFailure at(Stage stage, Throwable failure) {
		return failure instanceof WheelLayoutFailure layout ? layout : new WheelLayoutFailure(stage, null, failure);
	}

	public Stage stage() { return stage; }

	public boolean report(boolean aborted, boolean tail) {
		return Diagnostics.client().atNormal().rateLimited(aborted ? stage.active : stage.detached).report(Level.WARN,
			stage.site, aborted ? "interaction-aborted" : tail ? "exit-discarded" : "stale-layout",
			aborted ? "The wheel could not prepare its display, so the client aborted this interaction without a selection."
				: tail ? "The wheel could not prepare its exit animation, so the client discarded the animation."
				: "The previous wheel failed to prepare its display after it lost ownership. The current interaction was left alone.",
			() -> "stage=" + stage.code + rowDetail(row), getCause());
	}

	static String rowDetail(SpatialInventoryView.@Nullable Row row) {
		return row == null ? "" : " lane=" + row.resourceKind() + " rowId=" + row.key() + " itemId=" + row.itemId();
	}
}
