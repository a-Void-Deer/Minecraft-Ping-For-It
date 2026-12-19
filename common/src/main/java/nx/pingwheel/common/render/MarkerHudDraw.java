package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.function.Supplier;

/** One draw invocation, including private drains triggered indirectly by labels and item backplates. */
@NotNullByDefault
final class MarkerHudDraw implements CrosshairIndicatorBatch.MeshSubmitter, DrawContext.MarkerItemPainter {
	@NotNullByDefault
	enum Stage {
		HUD("hud"), POINTER("pointer"), MARKER("marker"), ITEM("native-item"), SUBMIT("batch-submit"), CLEANUP("cleanup");
		private final String code;
		Stage(String code) { this.code = code; }
	}

	@NotNullByDefault
	enum Preparation {
		HUD("layout", "The marker HUD layout could not be prepared. The client will skip this HUD frame."),
		POINTERS("pointers", "Direction indicators could not be prepared. The client will still draw ordinary markers."),
		POINTER("pointer", "One indicator could not be positioned. The HUD will skip that pointer this frame."),
		LABEL("label", "A marker label could not be prepared. The HUD will omit that row this frame."),
		PORTRAIT("portrait", "The marker portrait texture could not be resolved. The HUD will keep the text without the portrait.");

		private final String code;
		private final String sentence;
		private final DiagnosticChannel failures;
		Preparation(String code, String sentence) {
			this.code = code;
			this.sentence = sentence;
			failures = DiagnosticChannel.interval("marker-hud/" + code, Duration.ofSeconds(10));
		}

		void failed(Throwable failure, Supplier<String> detail) {
			Diagnostics.client().atNormal().rateLimited(failures).report(Level.WARN, "marker-hud/layout", code,
				sentence, detail, failure);
		}
	}

	private final CrosshairIndicatorBatch.MeshSubmitter meshes;
	private final DrawContext.MarkerItemPainter items;
	Stage stage = Stage.HUD;
	@Nullable MarkerView view;
	private @Nullable RenderType material;
	private int tint;

	MarkerHudDraw(CrosshairIndicatorBatch.MeshSubmitter meshes, DrawContext.MarkerItemPainter items) {
		this.meshes = meshes;
		this.items = items;
	}

	/** Attribute a shared batch boundary failure to submission, not to the triggering marker. */
	static void attributeSubmissionFailure(CrosshairIndicatorBatch.MeshSubmitter submit) {
		if (submit instanceof MarkerHudDraw draw) draw.stage = Stage.SUBMIT;
	}

	// Restore on success only. The single outer catch reports the failing stage after resource cleanup.
	@Override public void submit(RenderType type, MeshData mesh, int tint) {
		Stage previous = stage;
		stage = Stage.SUBMIT;
		material = type;
		this.tint = tint;
		meshes.submit(type, mesh, tint);
		material = null;
		stage = previous;
	}

	@Override public void draw(DrawContext context, ItemStack stack) {
		Stage previous = stage;
		stage = Stage.ITEM;
		items.draw(context, stack);
		stage = previous;
	}

	void aborted(Throwable failure, String dimension, int count, @Nullable DirectionIndicatorRenderer.Frame frame) {
		Diagnostics.client().atNormal().report(Level.ERROR, "marker-hud/draw", stage.code,
			"The marker HUD could not finish drawing safely. The original failure is propagating without replaying the batch.",
			() -> "dimension=" + dimension + " views=" + count + " indicators=" + (frame == null ? "none" : frame.position())
				+ stageDetail(), failure);
	}

	private String stageDetail() {
		// A merged lane can contain many markers. Its triggering marker is not evidence of the cause.
		if (stage == Stage.SUBMIT) return material == null ? "" : " material=" + material + " tint=" + tint;
		return view == null ? "" : " " + view.diagnosticContext();
	}
}
