package nx.pingwheel.common.render;

import java.nio.FloatBuffer;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.util.FastColor;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

/** Reusable native item coverage and a color-only shader; no item model or atlas is cached. */
@NotNullByDefault
final class MarkerItemStrokeMask implements AutoCloseable {

	// Alpha in the native draw is coverage, not a team/ping tint. In particular,
	// occupied translucent pixels must not have ping color blended under them.
	private static final String VERTEX = """
		#version 150
		uniform vec3 DepthPlane;
		uniform vec2 DrawSize;
		void main() {
		    vec2 unit = gl_VertexID == 0 ? vec2(0, 0) : gl_VertexID == 1 ? vec2(2, 0) : vec2(0, 2);
		    gl_Position = vec4(unit * 2 - 1, DepthPlane.x + dot(unit * DrawSize, DepthPlane.yz), 1);
		}
		""";
	private static final String FRAGMENT = """
		#version 150
		uniform sampler2D Coverage;
		uniform ivec2 ViewportOrigin;
		uniform ivec4 CoverageRect;
		uniform ivec2 SearchExtent;
		uniform vec4 InverseBasis;
		uniform vec4 PingColor;
		out vec4 fragColor;
		float alphaAt(ivec2 p) {
		    if (any(lessThan(p, CoverageRect.xy)) || any(greaterThanEqual(p, CoverageRect.zw))) return 0;
		    return texelFetch(Coverage, p, 0).a;
		}
		void main() {
		    ivec2 p = ivec2(floor(gl_FragCoord.xy)) - ViewportOrigin;
		    if (alphaAt(p) > 0) discard;
		    ivec2 first = max(-SearchExtent, CoverageRect.xy - p);
		    ivec2 last = min(SearchExtent, CoverageRect.zw - p - 1);
		    float alpha = 0;
		    for (int y = first.y; y <= last.y && alpha < 1; ++y) {
		        for (int x = first.x; x <= last.x && alpha < 1; ++x) {
		            vec2 d = vec2(x, y);
		            vec2 local = vec2(dot(InverseBasis.xy, d), dot(InverseBasis.zw, d));
		            if (dot(local, local) <= 1.00001) alpha = max(alpha, texelFetch(Coverage, p + ivec2(x, y), 0).a);
		        }
		    }
		    if (alpha <= 0) discard;
		    fragColor = vec4(PingColor.rgb, PingColor.a * alpha);
		}
		""";

	private int framebuffer, colorTexture, depthBuffer, width, height;
	private int program, vao;
	private int viewportOrigin, coverageRect, searchExtent, inverseBasis, pingColor, depthPlane, drawSize;

	/** Space is viewport-relative OpenGL pixels (bottom-left origin), not GUI coordinates. */
	@NotNullByDefault
	record Rect(int left, int bottom, int right, int top) {
		static final Rect EMPTY = new Rect(0, 0, 0, 0);

		int width() { return right - left; }
		int height() { return top - bottom; }
		boolean empty() { return left >= right || bottom >= top; }
		Rect intersect(Rect other) {
			return new Rect(Math.max(left, other.left), Math.max(bottom, other.bottom),
				Math.min(right, other.right), Math.min(top, other.top));
		}
		Rect union(Rect other) {
			if (empty()) return other;
			if (other.empty()) return this;
			return new Rect(Math.min(left, other.left), Math.min(bottom, other.bottom),
				Math.max(right, other.right), Math.max(top, other.top));
		}
		Rect expand(int x, int y) { return new Rect(left - x, bottom - y, right + x, top + y); }
	}

	/** Image/dilation transform for one marker-local stroke width and the original marker plane. */
	@NotNullByDefault
	record Plane(int radiusX, int radiusY, float a, float b, float c, float d,
		float opacity, float originZ, float xSlope, float ySlope) {
		static @Nullable Plane project(Matrix4f transform, int width, int height, float strokeWidth) {
			var origin = transform.transformProject(new Vector4f(0, 0, 0, 1));
			var x = transform.transformProject(new Vector4f(strokeWidth, 0, 0, 1)).sub(origin);
			var y = transform.transformProject(new Vector4f(0, strokeWidth, 0, 1)).sub(origin);
			float ax = x.x * width * .5f, ay = x.y * height * .5f;
			float bx = y.x * width * .5f, by = y.y * height * .5f;
			float det = ax * by - ay * bx;
			if (!origin.isFinite() || !Float.isFinite(det) || det == 0) return null;
			float xSlope = (x.z * by - y.z * ay) / det;
			float ySlope = (y.z * ax - x.z * bx) / det;
			float z = origin.z - (origin.x + 1) * width * .5f * xSlope - (origin.y + 1) * height * .5f * ySlope;
			if (!Float.isFinite(z) || !Float.isFinite(xSlope) || !Float.isFinite(ySlope)) return null;
			float rx = (float)Math.hypot(ax, bx), ry = (float)Math.hypot(ay, by);
			// Pixel-center sampling would lose a stroke narrower than one physical
			// pixel. Represent it in the first neighboring pixel at fractional alpha.
			float expandX = Math.max(1, rx) / rx, expandY = Math.max(1, ry) / ry;
			return new Plane((int)Math.ceil(Math.min(width, Math.max(1, rx))),
				(int)Math.ceil(Math.min(height, Math.max(1, ry))), by / det / expandX, -bx / det / expandY,
				-ay / det / expandX, ax / det / expandY, Math.min(1, Math.min(rx, ry)), z, xSlope, ySlope);
		}
	}

	void bind(int viewportWidth, int viewportHeight) {
		if (framebuffer == 0 || width != viewportWidth || height != viewportHeight) {
			allocate(viewportWidth, viewportHeight);
		} else {
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
		}
		RenderSystem.viewport(0, 0, viewportWidth, viewportHeight);
	}

	/** Clear only newly admitted pixels; previous materials in the item share their private depth. */
	static void clearNew(Rect previous, Rect expanded) {
		if (previous.equals(expanded)) return;
		try (var stack = MemoryStack.stackPush()) {
			var zero = stack.floats(0, 0, 0, 0);
			var far = stack.floats(1);
			// glClearBuffer obeys the real scissor and write masks, but does not change
			// the caller's clear values. Only the caller of this method owns the masks.
			if (previous.empty()) {
				clear(expanded.left, expanded.bottom, expanded.right, expanded.top, zero, far);
			} else {
				clear(expanded.left, expanded.bottom, previous.left, expanded.top, zero, far);
				clear(previous.right, expanded.bottom, expanded.right, expanded.top, zero, far);
				clear(previous.left, expanded.bottom, previous.right, previous.bottom, zero, far);
				clear(previous.left, previous.top, previous.right, expanded.top, zero, far);
			}
		}
	}

	private static void clear(int left, int bottom, int right, int top, FloatBuffer zero, FloatBuffer far) {
		if (left >= right || bottom >= top) return;
		RenderSystem.enableScissor(left, bottom, right - left, top - bottom);
		GL30.glClearBufferfv(GL11.GL_COLOR, 0, zero);
		GL30.glClearBufferfv(GL11.GL_DEPTH, 0, far);
	}

	void composite(Rect coverage, Rect output, Plane plane, int x, int y, int argb) {
		if (program == 0) initProgram();
		RenderSystem.viewport(x + output.left, y + output.bottom, output.width(), output.height());
		RenderSystem.disableCull();
		RenderSystem.enableDepthTest();
		RenderSystem.depthFunc(GL11.GL_LEQUAL);
		RenderSystem.enableBlend();
		GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
		RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
			GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
		RenderSystem.activeTexture(GL13.GL_TEXTURE0);
		RenderSystem.bindTexture(colorTexture);
		GlStateManager._glUseProgram(program);
		GL20.glUniform2i(viewportOrigin, x, y);
		GL20.glUniform4i(coverageRect, coverage.left, coverage.bottom, coverage.right, coverage.top);
		GL20.glUniform2i(searchExtent, plane.radiusX, plane.radiusY);
		GL20.glUniform4f(inverseBasis, plane.a, plane.b, plane.c, plane.d);
		GL20.glUniform4f(pingColor, FastColor.ARGB32.red(argb) / 255f, FastColor.ARGB32.green(argb) / 255f,
			FastColor.ARGB32.blue(argb) / 255f, FastColor.ARGB32.alpha(argb) / 255f * plane.opacity);
		GL20.glUniform3f(depthPlane, plane.originZ + plane.xSlope * output.left + plane.ySlope * output.bottom,
			plane.xSlope, plane.ySlope);
		GL20.glUniform2f(drawSize, output.width(), output.height());
		BufferUploader.invalidate();
		GlStateManager._glBindVertexArray(vao);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
	}

	private void allocate(int nextWidth, int nextHeight) {
		dropAttachments();
		int renderbuffer = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
		int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
		try {
			framebuffer = GL30.glGenFramebuffers();
			colorTexture = GlStateManager._genTexture();
			depthBuffer = GL30.glGenRenderbuffers();
			RenderSystem.activeTexture(GL13.GL_TEXTURE0);
			RenderSystem.bindTexture(colorTexture);
			GlStateManager._glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, nextWidth, nextHeight, 0,
				GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthBuffer);
			GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL14.GL_DEPTH_COMPONENT24, nextWidth, nextHeight);
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
				GL11.GL_TEXTURE_2D, colorTexture, 0);
			GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
				GL30.GL_RENDERBUFFER, depthBuffer);
			if (GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
				throw new IllegalStateException("Cannot create the marker item coverage framebuffer");
			}
			width = nextWidth;
			height = nextHeight;
		} catch (RuntimeException | Error failure) {
			dropAttachments();
			throw failure;
		} finally {
			GlStateManager._glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
			GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, renderbuffer);
		}
	}

	private void initProgram() {
		int vertex = 0, fragment = 0, linked = 0;
		try {
			vertex = compile(GL20.GL_VERTEX_SHADER, VERTEX);
			fragment = compile(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
			linked = GL20.glCreateProgram();
			GL20.glAttachShader(linked, vertex);
			GL20.glAttachShader(linked, fragment);
			GL30.glBindFragDataLocation(linked, 0, "fragColor");
			GL20.glLinkProgram(linked);
			if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
				throw new IllegalStateException("Cannot link marker item coverage shader: " + GL20.glGetProgramInfoLog(linked));
			}
			viewportOrigin = GL20.glGetUniformLocation(linked, "ViewportOrigin");
			coverageRect = GL20.glGetUniformLocation(linked, "CoverageRect");
			searchExtent = GL20.glGetUniformLocation(linked, "SearchExtent");
			inverseBasis = GL20.glGetUniformLocation(linked, "InverseBasis");
			pingColor = GL20.glGetUniformLocation(linked, "PingColor");
			depthPlane = GL20.glGetUniformLocation(linked, "DepthPlane");
			drawSize = GL20.glGetUniformLocation(linked, "DrawSize");
			vao = GL30.glGenVertexArrays();
			program = linked;
		} finally {
			if (vertex != 0) GL20.glDeleteShader(vertex);
			if (fragment != 0) GL20.glDeleteShader(fragment);
			if (program == 0 && linked != 0) GL20.glDeleteProgram(linked);
		}
	}

	private static int compile(int kind, String source) {
		int shader = GL20.glCreateShader(kind);
		try {
			GL20.glShaderSource(shader, source);
			GL20.glCompileShader(shader);
			if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
				throw new IllegalStateException("Cannot compile marker item coverage shader: " + GL20.glGetShaderInfoLog(shader));
			}
			return shader;
		} catch (RuntimeException | Error failure) {
			GL20.glDeleteShader(shader);
			throw failure;
		}
	}

	private void dropAttachments() {
		if (framebuffer != 0) GL30.glDeleteFramebuffers(framebuffer);
		if (colorTexture != 0) GlStateManager._deleteTexture(colorTexture);
		if (depthBuffer != 0) GL30.glDeleteRenderbuffers(depthBuffer);
		framebuffer = colorTexture = depthBuffer = 0;
	}

	@Override public void close() {
		dropAttachments();
		if (vao != 0) GL30.glDeleteVertexArrays(vao);
		if (program != 0) GL20.glDeleteProgram(program);
		vao = program = 0;
	}
}
