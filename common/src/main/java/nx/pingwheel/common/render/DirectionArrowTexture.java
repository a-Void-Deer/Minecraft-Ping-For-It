package nx.pingwheel.common.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.FastColor;
import nx.pingwheel.common.diagnostics.DiagnosticSide;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;

import static nx.pingwheel.common.Global.MOD_ID;
import static nx.pingwheel.common.render.DrawContext.ARROW_BODY_HALF_SIDE;
import static nx.pingwheel.common.render.DrawContext.ARROW_ICON_SIZE;
import static nx.pingwheel.common.render.DrawContext.ARROW_PAINT_HALF_SIDE;
import static nx.pingwheel.common.render.DrawContext.MARKER_STROKE_WIDTH;
import static nx.pingwheel.common.resource.ResourceConstants.ARROW_TEXTURE_ID;

/** The original arrow and its reload-owned, padded alpha-dilation mask. */
@NotNullByDefault
public final class DirectionArrowTexture {

	private static final String SHADER_NAME = "pingforit_direction_arrow";
	private static final String SHADER_PATH = "shaders/core/" + SHADER_NAME;
	private static final ResourceLocation MASK_ID = ResourceLocation.fromNamespaceAndPath(MOD_ID, "dynamic/direction_arrow_stroke");
	private static final float UV_PAD = MARKER_STROKE_WIDTH / (float)ARROW_ICON_SIZE;
	// At 3.45 physical pixels the stock opaque core already covers the nearest
	// pixel center. With a one-pixel rim the UV padding is 1 / body side.
	private static final float GRID_HALF_SIDE = ARROW_BODY_HALF_SIDE + ARROW_ICON_SIZE / 3.45f;
	// A power of two round-trips HUD coordinates exactly, even across zero.
	// Any signed int-sized viewport maps to |UV| <= 1/32, clear of native UVs.
	static final float GRID_CORNER_UNIT = 0x1p36f;
	private static final int MIN_MASK_BODY_SIDE = 64;
	private static @Nullable Pass pass;
	private static boolean reportedMissingPass;

	private DirectionArrowTexture() {}

	/** Decodes the active resource on the preparation executor; returns its render-thread publication. */
	public static Runnable prepareReload(ResourceManager resources) {
		final var mask = loadMask(resources);
		return () -> {
			try {
				applyReload(resources, mask);
			} catch (RuntimeException | LinkageError | AssertionError failure) {
				Diagnostics.client().atNormal().report(Level.ERROR, "marker-arrow/reload", "publish-failed",
					"The direction-arrow shader pass could not be published. The reload failure is propagating for host rollback.",
					() -> "shader=" + SHADER_NAME + " mask=" + MASK_ID + " size=" + mask.width() + "x" + mask.height(), failure);
				throw failure;
			}
			if (reportedMissingPass) {
				reportedMissingPass = false;
				Diagnostics.client().atDetailed().report(Level.DEBUG, "marker-arrow/pass", "recovered",
					"The direction-arrow shader pass is available again.", () -> "shader=" + SHADER_NAME, null);
			}
		};
	}

	private static Mask loadMask(ResourceManager resources) {
		try (var file = resources.open(ARROW_TEXTURE_ID); var source = NativeImage.read(file)) {
			final var sourceWidth = source.getWidth();
			final var sourceHeight = source.getHeight();
			final var bodyWidth = Math.max(MIN_MASK_BODY_SIDE, sourceWidth);
			final var bodyHeight = Math.max(MIN_MASK_BODY_SIDE, sourceHeight);
			final var reachX = Math.ceilDiv(Math.multiplyExact(bodyWidth, MARKER_STROKE_WIDTH), ARROW_ICON_SIZE);
			final var reachY = Math.ceilDiv(Math.multiplyExact(bodyHeight, MARKER_STROKE_WIDTH), ARROW_ICON_SIZE);
			// Leave a transparent texel beyond the maximum dilation on each boundary.
			final var padX = reachX + 1;
			final var padY = reachY + 1;
			final var width = bodyWidth + 2 * padX;
			final var height = bodyHeight + 2 * padY;
			final var alpha = new byte[Math.multiplyExact(width, height)];
			for (int y = 0; y < bodyHeight; y++) {
				final var sy = nearestTexel(y, bodyHeight, sourceHeight);
				for (int x = 0; x < bodyWidth; x++) {
					final var pixel = source.getPixelRGBA(nearestTexel(x, bodyWidth, sourceWidth), sy);
					alpha[(y + padY) * width + x + padX] = (byte)(pixel >>> 24);
				}
			}
			dilate(alpha, width, height, reachX, reachY);
			return new Mask(alpha, width, height, padX / (float)width, padY / (float)height);
		} catch (IOException | RuntimeException | LinkageError | AssertionError failure) {
			Diagnostics.client().atNormal().report(Level.WARN, "marker-arrow/mask", "transparent-mask",
				"The arrow outline mask could not be prepared. The client will use a transparent mask and leave the original texture to Minecraft.",
				() -> "texture=" + ARROW_TEXTURE_ID + " mask=" + MASK_ID, failure);
			return new Mask(new byte[1], 1, 1, 0, 0);
		}
	}

	private static int nearestTexel(int index, int resolution, int sourceSize) {
		return (int)((2L * index + 1) * sourceSize / (2L * resolution));
	}

	/** Fixed local width, independent of replacement resolution; linear work on reload, not per marker. */
	static void dilate(byte[] alpha, int width, int height, int reachX, int reachY) {
		final var line = new byte[Math.max(width, height)];
		final var indices = new int[line.length];
		for (int y = 0; y < height; y++) {
			dilateLine(alpha, y * width, 1, width, reachX, line, indices);
		}
		for (int x = 0; x < width; x++) {
			dilateLine(alpha, x, width, height, reachY, line, indices);
		}
	}

	private static void dilateLine(byte[] alpha, int start, int stride, int length, int reach, byte[] line, int[] indices) {
		for (int i = 0; i < length; i++) line[i] = alpha[start + i * stride];
		int head = 0, tail = 0, next = 0;
		for (int i = 0; i < length; i++) {
			while (head < tail && indices[head] < i - reach) head++;
			while (next < length && next <= i + reach) {
				while (head < tail && Byte.compareUnsigned(line[indices[tail - 1]], line[next]) <= 0) tail--;
				indices[tail++] = next++;
			}
			alpha[start + i * stride] = line[indices[head]];
		}
	}

	private static void applyReload(ResourceManager resources, Mask mask) {
		final @Nullable Pass retired = pass;
		if (retired != null) {
			// Unpublish before closing: a cleanup failure must not leave a disposed
			// pass visible to the HUD.
			pass = null;
			retired.shader().close();
		}
		// 1.21.1 vanilla (including Fabric) prefixes unqualified shader names with
		// minecraft. Keep our actual assets namespaced on every loader.
		final ResourceProvider provider = id -> resources.getResource(id.getPath().startsWith(SHADER_PATH + ".")
			? ResourceLocation.fromNamespaceAndPath(MOD_ID, id.getPath()) : id);
		try {
			final var shader = new ShaderInstance(provider, SHADER_NAME, DefaultVertexFormat.POSITION_TEX);
			try {
				Objects.requireNonNull(shader.getUniform("MaskPadding")).set(mask.padU(), mask.padV());
				Objects.requireNonNull(shader.getUniform("LocalStrokeUv")).set(UV_PAD);
				Objects.requireNonNull(shader.getUniform("GridCornerUnit")).set(GRID_CORNER_UNIT);
				final var rimColor = Objects.requireNonNull(shader.getUniform("RimColor"));
				mask.upload();
				pass = new Pass(shader, rimColor);
			} catch (RuntimeException | Error failure) {
				try { shader.close(); }
				catch (RuntimeException | LinkageError | AssertionError cleanup) { failure.addSuppressed(cleanup); }
				throw failure;
			}
		} catch (IOException failure) {
			throw new UncheckedIOException("Could not load the HUD direction-arrow shader", failure);
		}
	}

	static void addQuad(VertexConsumer vertices, Matrix4f pose) {
		addQuad(vertices, pose, ARROW_PAINT_HALF_SIDE);
	}

	static void addQuad(VertexConsumer vertices, Matrix4f pose, float halfSide) {
		if (halfSide <= GRID_HALF_SIDE) {
			final var uvPad = (halfSide - ARROW_BODY_HALF_SIDE) / ARROW_ICON_SIZE;
			CrosshairIndicatorBatch.texturedQuad(vertices, pose, -halfSide, halfSide, -uvPad, 1f + uvPad);
			return;
		}

		// Preserve the submitted corners. The arrow shader uses UV0 for the opposite
		// corner so both triangles can sample on the very same framebuffer grid.
		final var a = pose.transformPosition(-halfSide, -halfSide, 0f, new Vector3f());
		final var b = pose.transformPosition(-halfSide, halfSide, 0f, new Vector3f());
		final var c = pose.transformPosition(halfSide, halfSide, 0f, new Vector3f());
		final var d = pose.transformPosition(halfSide, -halfSide, 0f, new Vector3f());
		vertices.addVertex(a).setUv(c.x / GRID_CORNER_UNIT, c.y / GRID_CORNER_UNIT);
		vertices.addVertex(b).setUv(d.x / GRID_CORNER_UNIT, d.y / GRID_CORNER_UNIT);
		vertices.addVertex(c).setUv(a.x / GRID_CORNER_UNIT, a.y / GRID_CORNER_UNIT);
		vertices.addVertex(d).setUv(b.x / GRID_CORNER_UNIT, b.y / GRID_CORNER_UNIT);
	}

	static void draw(Matrix4f pose, int tint, float halfSide) {
		final var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
		addQuad(vertices, pose, halfSide);
		try (var mesh = vertices.buildOrThrow()) {
			submit(mesh, tint);
		}
	}

	static void submit(MeshData mesh, int tint) {
		final @Nullable Pass active = pass;
		if (active == null) {
			// The HUD can draw before vanilla rolls back a failed shader reload that
			// this listener reported. Drop the mesh without GPU access; callers own
			// the mesh lifetime.
			if (!reportedMissingPass && Diagnostics.profile(DiagnosticSide.CLIENT) != LoggingProfile.NORMAL) {
				reportedMissingPass = Diagnostics.client().atDetailed().report(Level.DEBUG, "marker-arrow/pass", "no-shader",
					"The direction-arrow shader is unavailable. The HUD will skip the arrow mesh.",
					() -> "shader=" + SHADER_NAME + " tint=" + tint, null);
			}
			return;
		}
		final @Nullable ShaderInstance previousShader = RenderSystem.getShader();
		final var previousTexture = RenderSystem.getShaderTexture(0);
		final var previousMask = RenderSystem.getShaderTexture(1);
		final var previousBlend = GL11.glIsEnabled(GL11.GL_BLEND);
		final var color = RenderSystem.getShaderColor();
		final float red = color[0], green = color[1], blue = color[2], alpha = color[3];
		try {
			RenderSystem.enableBlend();
			RenderSystem.setShader(active::shader);
			RenderSystem.setShaderTexture(0, ARROW_TEXTURE_ID);
			RenderSystem.setShaderTexture(1, MASK_ID);
			RenderSystem.setShaderColor(red(tint), green(tint), blue(tint), FastColor.ARGB32.alpha(tint) / 255f);
			final var rim = RenderColorPolicy.inverseMarkerColor(tint);
			active.rimColor().set(red(rim), green(rim), blue(rim));
			BufferUploader.drawWithShader(mesh);
		} finally {
			RenderSystem.setShader(() -> previousShader);
			RenderSystem.setShaderTexture(0, previousTexture);
			RenderSystem.setShaderTexture(1, previousMask);
			RenderSystem.setShaderColor(red, green, blue, alpha);
			if (!previousBlend) RenderSystem.disableBlend();
		}
	}

	private static float red(int color) { return FastColor.ARGB32.red(color) / 255f; }
	private static float green(int color) { return FastColor.ARGB32.green(color) / 255f; }
	private static float blue(int color) { return FastColor.ARGB32.blue(color) / 255f; }

	@NotNullByDefault
	private record Pass(ShaderInstance shader, Uniform rimColor) {}

	@NotNullByDefault
	private record Mask(byte @Unmodifiable [] alpha, int width, int height, float padU, float padV) {
		void upload() {
			final var image = new NativeImage(width, height, false);
			try {
				for (int y = 0; y < height; y++) {
					for (int x = 0; x < width; x++) {
						image.setPixelRGBA(x, y, alpha[y * width + x] << 24);
					}
				}
				final var texture = new DynamicTexture(image);
				Minecraft.getInstance().getTextureManager().register(MASK_ID, texture);
			} catch (RuntimeException | Error failure) {
				try { image.close(); }
				catch (RuntimeException | LinkageError | AssertionError cleanup) { failure.addSuppressed(cleanup); }
				throw failure;
			}
		}
	}
}
