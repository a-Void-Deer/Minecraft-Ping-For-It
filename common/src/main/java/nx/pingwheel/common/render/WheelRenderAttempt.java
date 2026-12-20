package nx.pingwheel.common.render;

import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Frame-local evidence. Once a painter or queue has been entered, even later layout is not isolated. */
@NotNullByDefault
final class WheelRenderAttempt {
	@NotNullByDefault
	enum Stage {
		FRAME("frame-layout"), NODE_LAYOUT("node-layout"), INVENTORY_LAYOUT("inventory-layout"),
		SECTOR("sector"), NODE("text-node"), CHROME("chrome"), INVENTORY("inventory"), ROW("row"),
		ROW_TEXT("row-text"), CLIP("text-clip"), ICON("icon"), FLUID_PASS("fluid-icon-pass"), MODEL("item-render"),
		ICON_FLUSH("item-flush"), DISPOSE("item-dispose"), RESTORE("item-restore"), BATCH("batch-submit"),
		COMMIT("paint-commit");

		final String code;
		Stage(String code) { this.code = code; }
	}

	/** try-with-resources preserves the original failure if restoration also fails. */
	@NotNullByDefault
	@FunctionalInterface
	interface Cleanup extends AutoCloseable {
		@Override void close();
	}

	Stage stage = Stage.FRAME;
	SpatialInventoryView.@Nullable Row row;
	SpatialItemIconRenderer.@Nullable Observations itemIcons;
	private boolean drawing;
	private @Nullable String choice;

	void begin() {
		drawing = false;
		plan(Stage.FRAME);
	}

	void plan(Stage stage) {
		this.stage = stage;
		row = null;
		choice = null;
	}

	void paint(SpatialOverlayRenderer.Paint paint) {
		drawing = true;
		row = paint instanceof SpatialOverlayRenderer.RowPaint item ? item.row() : null;
		choice = paint instanceof SpatialOverlayRenderer.NodePaint node ? node.choice().id()
			: paint instanceof SpatialOverlayRenderer.SectorPaint sector ? sector.choice().id() : null;
		stage = switch (paint) {
			case SpatialOverlayRenderer.SectorPaint ignored -> Stage.SECTOR;
			case SpatialOverlayRenderer.InventoryBackSectorPaint ignored -> Stage.SECTOR;
			case SpatialOverlayRenderer.NodePaint ignored -> Stage.NODE;
			case SpatialOverlayRenderer.RowPaint ignored -> Stage.ROW;
			case SpatialOverlayRenderer.PanelPaint ignored -> Stage.INVENTORY;
			case SpatialOverlayRenderer.HeaderPaint ignored -> Stage.INVENTORY;
			case SpatialOverlayRenderer.FooterPaint ignored -> Stage.INVENTORY;
			case SpatialOverlayRenderer.InventoryBackPaint ignored -> Stage.INVENTORY;
			default -> Stage.CHROME;
		};
	}

	void submitting() {
		drawing = true;
		plan(Stage.BATCH); // This queue can include earlier nodes, other rows and host-owned work.
	}

	void failed(Throwable failure) {
		if (!drawing) {
			var layout = switch (stage) {
				case NODE_LAYOUT -> WheelLayoutFailure.Stage.NODE;
				case INVENTORY_LAYOUT -> row == null ? WheelLayoutFailure.Stage.INVENTORY : WheelLayoutFailure.Stage.ROW;
				default -> WheelLayoutFailure.Stage.FRAME;
			};
			throw new WheelLayoutFailure(layout, row, failure);
		}
		Diagnostics.client().atNormal().report(Level.ERROR, "selector/draw", stage.code,
			"The wheel could not finish drawing safely. The original failure is propagating to Minecraft.",
			() -> "stage=" + stage.code + (choice == null ? "" : " choice=" + choice) + WheelLayoutFailure.rowDetail(row), failure);
	}
}
