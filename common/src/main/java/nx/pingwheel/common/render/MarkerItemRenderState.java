package nx.pingwheel.common.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import nx.pingwheel.common.render.MarkerItemStrokeMask.Rect;

/** A marker submission can flush GUI geometry and change targets. Restore the actual host, not defaults. */
@NotNullByDefault
final class MarkerItemRenderState implements AutoCloseable {

	private final int drawFramebuffer = gl(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
	private final int readFramebuffer = gl(GL30.GL_READ_FRAMEBUFFER_BINDING);
	private final Rect viewport = rectangle(GL11.GL_VIEWPORT);
	private final Rect scissor = rectangle(GL11.GL_SCISSOR_BOX);
	private final boolean scissorEnabled = enabled(GL11.GL_SCISSOR_TEST);
	private final boolean depthTest = enabled(GL11.GL_DEPTH_TEST);
	private final int depthFunc = gl(GL11.GL_DEPTH_FUNC);
	private final boolean blend = enabled(GL11.GL_BLEND), cull = enabled(GL11.GL_CULL_FACE);
	private final boolean colorLogic = enabled(GL11.GL_COLOR_LOGIC_OP);
	private final int logicOp = gl(GL11.GL_LOGIC_OP_MODE);
	private final boolean polygonOffset = enabled(GL11.GL_POLYGON_OFFSET_FILL);
	private final float offsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
	private final float offsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
	private final WriteMask writeMask = WriteMask.capture();
	private final int sourceRgb = gl(GL14.GL_BLEND_SRC_RGB), destinationRgb = gl(GL14.GL_BLEND_DST_RGB);
	private final int sourceAlpha = gl(GL14.GL_BLEND_SRC_ALPHA), destinationAlpha = gl(GL14.GL_BLEND_DST_ALPHA);
	private final int blendRgb = gl(GL20.GL_BLEND_EQUATION_RGB), blendAlpha = gl(GL20.GL_BLEND_EQUATION_ALPHA);
	private final int activeTexture = gl(GL13.GL_ACTIVE_TEXTURE);
	private final int program = gl(GL20.GL_CURRENT_PROGRAM);
	private final int vao = gl(GL30.GL_VERTEX_ARRAY_BINDING), vertexBuffer = gl(GL15.GL_ARRAY_BUFFER_BINDING);
	private final @Nullable ShaderInstance shader = RenderSystem.getShader();
	private final float @Unmodifiable [] shaderColor = RenderSystem.getShaderColor().clone();
	private final Matrix4f textureMatrix = new Matrix4f(RenderSystem.getTextureMatrix());
	private final float lineWidth = RenderSystem.getShaderLineWidth();
	private final int @Unmodifiable [] textures;
	private final int @Unmodifiable [] shaderTextures;

	MarkerItemRenderState() {
		// Stock item, glint and regular pending GUI materials use units 0-2.
		// Capture the other RenderSystem sampler slots as well for loader item materials.
		textures = new int[12];
		shaderTextures = new int[textures.length];
		try {
			for (int i = 0; i < textures.length; i++) {
				RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
				textures[i] = gl(GL11.GL_TEXTURE_BINDING_2D);
				shaderTextures[i] = RenderSystem.getShaderTexture(i);
			}
		} finally {
			RenderSystem.activeTexture(activeTexture);
		}
	}

	int x() { return viewport.left(); }
	int y() { return viewport.bottom(); }
	int width() { return viewport.width(); }
	int height() { return viewport.height(); }

	Rect viewport() { return new Rect(0, 0, width(), height()); }

	Rect clip() {
		var bounds = viewport();
		return scissorEnabled ? bounds.intersect(new Rect(scissor.left() - x(), scissor.bottom() - y(),
			scissor.right() - x(), scissor.top() - y())) : bounds;
	}

	void bindDestination() {
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
		RenderSystem.viewport(x(), y(), width(), height());
		if (scissorEnabled) RenderSystem.enableScissor(scissor.left(), scissor.bottom(), scissor.width(), scissor.height());
		else {
			RenderSystem.disableScissor();
			GlStateManager._scissorBox(scissor.left(), scissor.bottom(), scissor.width(), scissor.height());
		}
	}

	void prepareComposite() {
		bindDestination();
		writeMask.apply();
		// The stroke's depth follows the marker plane, without polygon offset
		// left over by a preceding native material.
		RenderSystem.disablePolygonOffset();
		RenderSystem.disableColorLogicOp();
	}

	@Override public void close() {
		bindDestination();
		BufferUploader.invalidate();
		GlStateManager._glBindVertexArray(vao);
		GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vertexBuffer);
		try {
			for (int i = 0; i < textures.length; i++) {
				RenderSystem.setShaderTexture(i, shaderTextures[i]);
				RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
				RenderSystem.bindTexture(textures[i]);
			}
		} finally {
			RenderSystem.activeTexture(activeTexture);
			GlStateManager._glUseProgram(program);
			RenderSystem.setShader(() -> shader);
			RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
			RenderSystem.setTextureMatrix(textureMatrix);
			RenderSystem.lineWidth(lineWidth);
			RenderSystem.depthFunc(depthFunc);
			if (depthTest) RenderSystem.enableDepthTest();
			else RenderSystem.disableDepthTest();
			writeMask.apply();
			GL20.glBlendEquationSeparate(blendRgb, blendAlpha);
			RenderSystem.blendFuncSeparate(sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
			if (blend) RenderSystem.enableBlend();
			else RenderSystem.disableBlend();
			if (cull) RenderSystem.enableCull();
			else RenderSystem.disableCull();
			GlStateManager._logicOp(logicOp);
			if (colorLogic) RenderSystem.enableColorLogicOp();
			else RenderSystem.disableColorLogicOp();
			RenderSystem.polygonOffset(offsetFactor, offsetUnits);
			if (polygonOffset) RenderSystem.enablePolygonOffset();
			else RenderSystem.disablePolygonOffset();
		}
	}

	private static boolean enabled(int name) { return GL11.glIsEnabled(name); }
	private static int gl(int name) { return GL11.glGetInteger(name); }

	private static Rect rectangle(int name) {
		try (var memory = MemoryStack.stackPush()) {
			var values = memory.mallocInt(4);
			GL11.glGetIntegerv(name, values);
			int x = values.get(0), y = values.get(1);
			return new Rect(x, y, x + values.get(2), y + values.get(3));
		}
	}

	@NotNullByDefault
	record WriteMask(boolean red, boolean green, boolean blue, boolean alpha, boolean depth) {
		static WriteMask capture() {
			try (var memory = MemoryStack.stackPush()) {
				var color = memory.malloc(4);
				GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, color);
				return new WriteMask(color.get(0) != 0, color.get(1) != 0, color.get(2) != 0, color.get(3) != 0,
					GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK));
			}
		}

		void apply() {
			RenderSystem.colorMask(red, green, blue, alpha);
			RenderSystem.depthMask(depth);
		}
	}
}
