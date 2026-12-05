package nx.pingwheel.common.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import static nx.pingwheel.common.resource.ResourceConstants.ARROW_TEXTURE_ID;
import static nx.pingwheel.common.resource.ResourceConstants.PING_TEXTURE_ID;

/** One native clip and one submission per nonempty flat material/tint, not per pointer. */
@NotNullByDefault
final class CrosshairIndicatorBatch implements AutoCloseable {

	private static final RenderType ARROWS = new TexturedType("pingforit_crosshair_arrows", ARROW_TEXTURE_ID);
	private static final RenderType ICONS = new TexturedType("pingforit_crosshair_icons", PING_TEXTURE_ID);
	static final DepthAccess NATIVE_DEPTH = new DepthAccess() {
		@Override public boolean enabled() { return GL11.glIsEnabled(GL11.GL_DEPTH_TEST); }
		@Override public int function() { return GL11.glGetInteger(GL11.GL_DEPTH_FUNC); }
		@Override public void restore(boolean enabled, int function) {
			try { RenderSystem.depthFunc(function); }
			finally {
				if (enabled) RenderSystem.enableDepthTest();
				else RenderSystem.disableDepthTest();
			}
		}
	};

	private final GuiGraphics graphics;
	private final DirectionIndicatorGeometry.CrosshairClip clip;
	private final MeshSubmitter submit;
	private final DepthAccess depth;
	private @Nullable Lane solid;
	private @Nullable Int2ObjectLinkedOpenHashMap<Lane> icons;
	private @Nullable Int2ObjectLinkedOpenHashMap<Lane> arrows;
	private boolean depthCaptured;
	private boolean previousDepthEnabled;
	private int previousDepthFunction;
	private boolean active;

	CrosshairIndicatorBatch(GuiGraphics graphics, DirectionIndicatorGeometry.CrosshairClip clip,
		MeshSubmitter submit, DepthAccess depth) {
		this.graphics = graphics;
		this.clip = clip;
		this.submit = submit;
		this.depth = depth;
	}

	void begin() {
		if (active) return;
		// Even an empty GuiGraphics.flush() can turn depth testing on. The
		// flat render types can also change the depth function.
		previousDepthEnabled = depth.enabled();
		previousDepthFunction = depth.function();
		depthCaptured = true;
		// Managed GuiGraphics flushes before a native scissor change, unmanaged does not.
		// Drain once here for both callers rather than changing vanilla's managed flag.
		graphics.flush();
		active = true; // Native enableScissor pushes before it applies the new rectangle.
		graphics.enableScissor(clip.left(), clip.top(), clip.right(), clip.bottom());
	}

	void fill(Matrix4f pose, int size, int color) {
		if (solid == null) solid = new Lane(RenderType.gui(), 0);
		var vertices = solid.vertices;
		vertices.addVertex(pose, size, size, 0).setColor(color);
		vertices.addVertex(pose, size, 0, 0).setColor(color);
		vertices.addVertex(pose, 0, 0, 0).setColor(color);
		vertices.addVertex(pose, 0, size, 0).setColor(color);
	}

	void texture(Matrix4f pose, boolean arrow, int size, int color) {
		final Int2ObjectLinkedOpenHashMap<Lane> palette;
		if (arrow) {
			if (arrows == null) arrows = new Int2ObjectLinkedOpenHashMap<>(4);
			palette = arrows;
		} else {
			if (icons == null) icons = new Int2ObjectLinkedOpenHashMap<>(4);
			palette = icons;
		}
		@Nullable Lane lane = palette.get(color);
		if (lane == null) {
			lane = new Lane(arrow ? ARROWS : ICONS, color);
			palette.put(color, lane);
		}

		final int min = size / -2, max = min + size;
		textureVertex(lane.vertices, pose, min, min, 0, 0);
		textureVertex(lane.vertices, pose, min, max, 0, 1);
		textureVertex(lane.vertices, pose, max, max, 1, 1);
		textureVertex(lane.vertices, pose, max, min, 1, 0);
	}

	private static void textureVertex(VertexConsumer vertices, Matrix4f pose, int x, int y, int u, int v) {
		vertices.addVertex(pose, x, y, 0).setUv(u, v);
	}

	void submit() {
		// Separate short-lived CPU lanes keep vanilla item flushes from draining the
		// flat quads mid-frame. LEQUAL and original Z slots preserve opaque overlap;
		// at the same Z the arrow is still drawn after its icon.
		if (solid != null) solid.submit(submit);
		if (icons != null) for (var lane : icons.values()) lane.submit(submit);
		if (arrows != null) for (var lane : arrows.values()) lane.submit(submit);
	}

	@Override
	public void close() {
		try {
			if (solid != null) solid.storage.close();
			if (icons != null) for (var lane : icons.values()) lane.storage.close();
			if (arrows != null) for (var lane : arrows.values()) lane.storage.close();
		} finally {
			try {
				if (active) {
					// Any native buffered work must finish with the crosshair clip intact.
					try { graphics.flush(); }
					finally { graphics.disableScissor(); }
				}
			} finally {
				// A managed scissor can flush on pop, so restore after the pop even on error.
				if (depthCaptured) depth.restore(previousDepthEnabled, previousDepthFunction);
			}
		}
	}

	static void submitMesh(RenderType type, MeshData mesh, int tint) {
		final var textured = type == ARROWS || type == ICONS;
		final var color = RenderSystem.getShaderColor();
		final float red = color[0], green = color[1], blue = color[2], alpha = color[3];
		try {
			type.setupRenderState();
			if (textured) RenderSystem.setShaderColor(FastColor.ARGB32.red(tint) / 255f,
				FastColor.ARGB32.green(tint) / 255f, FastColor.ARGB32.blue(tint) / 255f, FastColor.ARGB32.alpha(tint) / 255f);
			BufferUploader.drawWithShader(mesh);
		} finally {
			try {
				type.clearRenderState();
			} finally {
				if (textured) RenderSystem.setShaderColor(red, green, blue, alpha);
			}
		}
	}

	@NotNullByDefault
	@FunctionalInterface
	interface MeshSubmitter {
		void submit(RenderType type, MeshData mesh, int tint);
	}

	@NotNullByDefault
	interface DepthAccess {
		boolean enabled();
		int function();
		void restore(boolean enabled, int function);
	}

	@NotNullByDefault
	private static final class Lane {
		private final RenderType type;
		private final int tint;
		private final ByteBufferBuilder storage = new ByteBufferBuilder(512);
		private final BufferBuilder vertices;

		Lane(RenderType type, int tint) {
			this.type = type;
			this.tint = tint;
			this.vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, type.format());
		}

		void submit(MeshSubmitter submit) {
			try (var mesh = vertices.buildOrThrow()) {
				submit.submit(type, mesh, tint);
			}
		}
	}

	@NotNullByDefault
	private static final class TexturedType extends RenderType {
		TexturedType(String name, ResourceLocation texture) {
			// Use the blit shader, not position_tex_color: low-alpha resource-pack
			// texels survive the original shader's exact transparent-texel discard.
			super(name, DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 512, false, false, () -> {
				RenderSystem.setShaderTexture(0, texture);
				RenderSystem.setShader(GameRenderer::getPositionTexShader);
				RenderSystem.enableBlend();
				LEQUAL_DEPTH_TEST.setupRenderState();
			}, () -> {
				RenderSystem.disableBlend();
				LEQUAL_DEPTH_TEST.clearRenderState();
			});
		}
	}
}
