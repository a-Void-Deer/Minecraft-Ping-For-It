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

import static nx.pingwheel.common.resource.ResourceConstants.PING_TEXTURE_ID;

/** One native clip and one submission per nonempty flat material/tint, not per pointer. */
@NotNullByDefault
final class CrosshairIndicatorBatch implements MarkerPrimitives, AutoCloseable {

	static final RenderType ARROWS = new ArrowType();
	static final RenderType ICONS = new TexturedType("pingforit_crosshair_icons", PING_TEXTURE_ID);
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

	@Override
	public void fill(Matrix4f pose, float left, float top, float right, float bottom, int color) {
		if (solid == null) solid = new Lane(RenderType.gui(), 0);
		fillQuad(solid.vertices, pose, left, top, right, bottom, color);
	}

	static void fillQuad(VertexConsumer vertices, Matrix4f pose, float left, float top, float right, float bottom, int color) {
		vertices.addVertex(pose, left, top, 0).setColor(color);
		vertices.addVertex(pose, left, bottom, 0).setColor(color);
		vertices.addVertex(pose, right, bottom, 0).setColor(color);
		vertices.addVertex(pose, right, top, 0).setColor(color);
	}

	@Override
	public void texture(Matrix4f pose, int size, int color) {
		if (icons == null) icons = new Int2ObjectLinkedOpenHashMap<>(4);
		iconQuad(tintedLane(icons, ICONS, color).vertices, pose, size);
	}

	static void iconQuad(VertexConsumer vertices, Matrix4f pose, int size) {
		final int min = size / -2, max = min + size;
		texturedQuad(vertices, pose, min, max, 0f, 1f);
	}

	@Override
	public void arrow(Matrix4f pose, int color, float halfSide) {
		if (arrows == null) arrows = new Int2ObjectLinkedOpenHashMap<>(4);
		DirectionArrowTexture.addQuad(tintedLane(arrows, ARROWS, color).vertices, pose, halfSide);
	}

	private static Lane tintedLane(Int2ObjectLinkedOpenHashMap<Lane> palette, RenderType type, int color) {
		@Nullable Lane lane = palette.get(color);
		if (lane == null) {
			lane = new Lane(type, color);
			palette.put(color, lane);
		}
		return lane;
	}

	static void texturedQuad(VertexConsumer vertices, Matrix4f pose, float min, float max, float uvMin, float uvMax) {
		texturedQuad(vertices, pose, min, max, uvMin, uvMax, uvMin, uvMax);
	}

	static void texturedQuad(VertexConsumer vertices, Matrix4f pose, float min, float max,
		float minU, float maxU, float minV, float maxV) {
		vertices.addVertex(pose, min, min, 0).setUv(minU, minV);
		vertices.addVertex(pose, min, max, 0).setUv(minU, maxV);
		vertices.addVertex(pose, max, max, 0).setUv(maxU, maxV);
		vertices.addVertex(pose, max, min, 0).setUv(maxU, minV);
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
		if (type == ARROWS) {
			try {
				type.setupRenderState();
				DirectionArrowTexture.submit(mesh, tint);
			} finally {
				type.clearRenderState();
			}
			return;
		}
		final var textured = type == ICONS;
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
	private static final class ArrowType extends RenderType {
		ArrowType() {
			super("pingforit_crosshair_arrows", DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 512,
				false, false, LEQUAL_DEPTH_TEST::setupRenderState, LEQUAL_DEPTH_TEST::clearRenderState);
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
	static final class TexturedType extends RenderType {
		TexturedType(String name, ResourceLocation texture) {
			// Use the blit shader, not position_tex_color: low-alpha resource-pack
			// texels survive the original shader's exact transparent-texel discard.
			super(name, DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 512, false, false, () -> {
				RenderSystem.setShaderTexture(0, texture);
				RenderSystem.setShader(GameRenderer::getPositionTexShader);
				// Like the native blit, inherit HUD blend factors (default destination alpha ZERO),
				// not the GUI/text translucent shard's ONE_MINUS_SRC_ALPHA.
				RenderSystem.enableBlend();
				LEQUAL_DEPTH_TEST.setupRenderState();
			}, () -> {
				RenderSystem.disableBlend();
				LEQUAL_DEPTH_TEST.clearRenderState();
			});
		}
	}
}
