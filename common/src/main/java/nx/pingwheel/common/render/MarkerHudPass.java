package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Host boundary and immediate item backplates shared by the ordered and clipped batches. */
@NotNullByDefault
final class MarkerHudPass implements AutoCloseable {
	private final CrosshairIndicatorBatch.DepthAccess depth;
	private @Nullable ByteBufferBuilder plateStorage;
	private boolean captured;
	private boolean previousEnabled;
	private int previousFunction;
	private boolean previousWrite;

	MarkerHudPass(CrosshairIndicatorBatch.DepthAccess depth) {
		this.depth = depth;
	}

	void begin(GuiGraphics graphics) {
		if (captured) return;
		// Even an empty host flush can change depth state, including on failure.
		previousEnabled = depth.enabled();
		previousFunction = depth.function();
		previousWrite = depth.writeEnabled();
		captured = true;
		graphics.flush();
	}

	void beforeItem(Matrix4f pose, int argb, CrosshairIndicatorBatch.MeshSubmitter submit) {
		if (argb >>> 24 == 0) {
			// A bare model still needs writable depth if the host entered read-only.
			if (!previousWrite) depth.write(true);
			return;
		}
		var type = RenderType.gui();
		if (plateStorage == null) plateStorage = new ByteBufferBuilder(4 * type.format().getVertexSize());
		var vertices = new BufferBuilder(plateStorage, type.mode(), type.format());
		float half = DrawContext.PingIcon.ITEM_WITH_BACKPLATE.bodyHalfSide();
		CrosshairIndicatorBatch.fillQuad(vertices, pose, -half, -half, half, half, argb);
		try (var mesh = vertices.buildOrThrow()) {
			// Test against earlier HUD geometry, but never clip the model's back faces or glint.
			try {
				depth.write(false);
				submit.submit(type, mesh, 0xFFFFFFFF);
			} finally {
				depth.write(true);
			}
		}
	}

	@Override
	public void close() {
		try {
			if (plateStorage != null) plateStorage.close();
		} finally {
			if (captured) {
				try { depth.write(previousWrite); }
				finally { depth.restore(previousEnabled, previousFunction); }
			}
		}
	}
}
