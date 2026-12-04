package nx.pingwheel.common.render;

import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Runs the native runtime HUD against the shared GUI recording, with or without a ready client font. */
@NotNullByDefault
public final class RecordingDwellHud {

	private RecordingDwellHud() {}

	@NotNullByDefault public record Frame(boolean arrowAtCenter, boolean titles) {}

	public static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	public static Frame draw(int centerX, int centerY, boolean fontReady, Consumer<GuiGraphics> paint)
		throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var graphicsClient = GuiGraphics.class.getDeclaredField("minecraft");
		graphicsClient.setAccessible(true);
		var client = Minecraft.class.cast(graphicsClient.get(graphics));
		var font = Minecraft.class.getDeclaredField("font");
		font.setAccessible(true);
		if (fontReady) font.set(client, new RecordingWheelGraphics.MarkerFont());
		var singleton = Minecraft.class.getDeclaredField("instance");
		singleton.setAccessible(true);
		@Nullable Object previous = singleton.get(null);
		try {
			singleton.set(null, client);
			paint.accept(graphics);
		} finally {
			singleton.set(null, previous);
		}
		var arrow = graphics.batches().stream().flatMap(batch -> batch.vertices().stream()).anyMatch(v ->
			(v.argb() & 0x00FFFFFF) == (SpatialOverlayRenderer.DIVIDER_EDGE_COLOR & 0x00FFFFFF)
				&& (v.argb() >>> 24) != 0 && Math.abs(v.x() - centerX) < 6 && Math.abs(v.y() - centerY) < 6);
		var titles = graphics.batches().stream().anyMatch(batch -> batch.type() == RecordingWheelGraphics.foreignType());
		return new Frame(arrow, titles);
	}
}
