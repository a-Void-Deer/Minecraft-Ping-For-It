package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedCollection;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import nx.pingwheel.common.mixin.MarkerItemFixedBuffersAccessor;
import nx.pingwheel.common.mixin.MarkerItemLightsAccessor;
import nx.pingwheel.common.render.MarkerItemStrokeMask.Plane;
import nx.pingwheel.common.render.MarkerItemStrokeMask.Rect;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static java.util.Objects.requireNonNull;

/** Marker-only native GUI item pass. The material-colored body is never composited from coverage. */
@NotNullByDefault
public final class MarkerItemStrokeRenderer {

	private static final float GUI_ITEM_Z = 150f;
	private static final float GUI_ITEM_SCALE = 16f;
	private static final MarkerItemStrokeMask MASK = new MarkerItemStrokeMask();

	private MarkerItemStrokeRenderer() {}

	static void draw(GuiGraphics graphics, ItemStack stack, int pingArgb) {
		if (stack.isEmpty()) return;
		try (var host = new MarkerItemRenderState()) {
			// The caller's pending GUI batches must not travel through the private target.
			graphics.flush();
			host.bindDestination();
			var game = Minecraft.getInstance();
			var renderer = game.getItemRenderer();
			var model = renderer.getModel(stack, game.level, game.player, 0);
			var fixedOrder = ((MarkerItemFixedBuffersAccessor)graphics.bufferSource()).pingforit$getFixedBuffers().sequencedKeySet();
			try (var capture = new Capture(fixedOrder)) {
				var lights = MarkerItemLightsAccessor.pingforit$getLights();
				@Nullable Vector3f first = lights[0], second = lights[1];
				try {
					if (!model.usesBlockLight()) Lighting.setupForFlatItems();
					drawModel(graphics.pose(), pingArgb, host, game, capture,
						() -> renderer.render(stack, ItemDisplayContext.GUI, false, graphics.pose(), capture,
							15728880, OverlayTexture.NO_OVERLAY, model));
				} finally {
					lights[0] = first;
					lights[1] = second;
				}
			}
		}
	}

	private static void drawModel(PoseStack pose, int pingArgb,
		MarkerItemRenderState host, Minecraft game, Capture capture, Runnable nativeModel) {
		var anchor = projectedTransform().mul(pose.last().pose());
		withNativePose(pose, nativeModel);
		capture.endBatch();
		// GuiGraphics flush starts with depth testing off. Native material depth
		// states then select (and clear) their own comparison, including EQUAL glint.
		RenderSystem.disableDepthTest();
		@Nullable Plane plane = FastColor.ARGB32.alpha(pingArgb) == 0 ? null
			: Plane.project(anchor, host.width(), host.height(), DrawContext.MARKER_STROKE_WIDTH);
		Rect clip = host.clip();
		Rect sample = plane == null || clip.empty() ? Rect.EMPTY
			: clip.expand(plane.radiusX(), plane.radiusY()).intersect(host.viewport());
		Rect coverage = Rect.EMPTY;
		for (var batch : capture.batches) coverage = submit(host, game, batch, sample, coverage);
		if (plane != null && !coverage.empty()) {
			Rect output = coverage.expand(plane.radiusX(), plane.radiusY()).intersect(clip);
			if (!output.empty()) {
				host.prepareComposite();
				MASK.composite(coverage, output, plane, host.x(), host.y(), pingArgb);
			}
		}
	}

	/** Same transforms as centered seed-0 GuiGraphics.renderItem, with its positive GUI lift canceled. */
	static void withNativePose(PoseStack pose, Runnable render) {
		var caller = pose.last();
		pose.pushPose();
		try {
			pose.translate(0f, 0f, -GUI_ITEM_Z);
			pose.translate(0f, 0f, GUI_ITEM_Z);
			pose.scale(GUI_ITEM_SCALE, -GUI_ITEM_SCALE, GUI_ITEM_SCALE);
			render.run();
		} finally {
			while (pose.last() != caller && !pose.clear()) pose.popPose();
		}
	}

	private static Rect submit(MarkerItemRenderState host, Minecraft game, Batch batch, Rect sample, Rect coverage) {
		var type = batch.type;
		var previousModelView = RenderSystem.getModelViewMatrix();
		boolean setup = false;
		try {
			type.setupRenderState();
			setup = true;
			var mesh = batch.mesh;
			var format = mesh.drawState().format();
			var mode = mesh.drawState().mode();
			// Native foil does not contribute alpha or depth of its own. It still
			// draws on the destination with the original blend and depth states.
			boolean mask = !sample.empty() && !isGlint(type);
			Rect bounds = mask ? projectedBounds(mesh, projectedTransform(), host.width(), host.height(), sample) : Rect.EMPTY;
			var buffer = format.getImmediateDrawVertexBuffer();
			buffer.bind();
			buffer.upload(mesh);
			@Nullable MarkerItemRenderState.WriteMask nativeMask = null;
			if (!bounds.empty()) {
				MASK.bind(host.width(), host.height());
				nativeMask = MarkerItemRenderState.WriteMask.capture();
				Rect expanded = coverage.union(bounds);
				if (!expanded.equals(coverage)) {
					RenderSystem.colorMask(true, true, true, true);
					RenderSystem.depthMask(true);
					MarkerItemStrokeMask.clearNew(coverage, expanded);
					coverage = expanded;
				}
				nativeMask.apply();
				// A host that protects destination alpha may still draw native RGB.
				// Record that material's alpha in scratch; depth-only routes stay depth-only.
				RenderSystem.colorMask(false, false, false, nativeMask.alpha() || nativeMask.red() || nativeMask.green() || nativeMask.blue());
				RenderSystem.enableScissor(bounds.left(), bounds.bottom(), bounds.width(), bounds.height());
			} else {
				host.bindDestination();
			}
			var shader = requireNonNull(RenderSystem.getShader(), () -> "No native GUI item shader for " + type);
			try {
				shader.setDefaultUniforms(mode, RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), game.getWindow());
				shader.apply();
				if (nativeMask != null) {
					buffer.draw();
					host.bindDestination();
					nativeMask.apply();
				}
				buffer.draw();
			} finally {
				shader.clear();
			}
			return coverage;
		} finally {
			try {
				// Failure before the native layering shard must not pop a caller
				// model-view frame. Applying the shard replaces this matrix object.
				if (setup || previousModelView != RenderSystem.getModelViewMatrix()) type.clearRenderState();
			}
			finally { host.bindDestination(); }
		}
	}

	private static Matrix4f projectedTransform() {
		return new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
	}

	/** Use the emitted and transformed native vertices, not a nominal 16-pixel item rectangle. */
	static Rect projectedBounds(MeshData mesh, Matrix4f transform, int width, int height, Rect limit) {
		var state = mesh.drawState();
		var mode = state.mode();
		if (mode == VertexFormat.Mode.LINES || mode == VertexFormat.Mode.LINE_STRIP) return limit;
		int offset = state.format().getOffset(VertexFormatElement.POSITION);
		if (offset < 0) return limit;
		int stride = state.format().getVertexSize();
		var storage = mesh.vertexBuffer();
		var pos = new Vector4f();
		float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
		float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < state.vertexCount(); i++, offset += stride) {
			transform.transform(pos.set(storage.getFloat(offset), storage.getFloat(offset + 4), storage.getFloat(offset + 8), 1));
			if (!pos.isFinite() || pos.w <= 0) return limit; // Cannot project an edge across w=0 from vertices alone.
			float x = (pos.x / pos.w + 1) * .5f * width;
			float y = (pos.y / pos.w + 1) * .5f * height;
			minX = Math.min(minX, x);
			minY = Math.min(minY, y);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, y);
		}
		// One raster pixel guard for rounding and transform association in the shader.
		return new Rect((int)Math.floor(Math.max(0, minX - 1)), (int)Math.floor(Math.max(0, minY - 1)),
			(int)Math.ceil(Math.min(width, maxX + 1)), (int)Math.ceil(Math.min(height, maxY + 1))).intersect(limit);
	}

	private static boolean isGlint(RenderType type) {
		return type == RenderType.glint() || type == RenderType.glintTranslucent() || type == RenderType.entityGlint()
			|| type == RenderType.entityGlintDirect() || type == RenderType.armorEntityGlint();
	}

	/** Use BufferSource's own shared/fixed grouping, sorting, and non-consolidating route semantics. */
	@NotNullByDefault
	static final class Capture extends MultiBufferSource.BufferSource implements AutoCloseable {
		private final @UnmodifiableView SequencedCollection<RenderType> nativeFixedOrder;
		private final Map<RenderType, CaptureType> types = new LinkedHashMap<>();
		private final List<Batch> batches = new ArrayList<>();

		Capture(@UnmodifiableView SequencedCollection<RenderType> nativeFixedOrder) {
			super(new ByteBufferBuilder(1536), new LinkedHashMap<>());
			this.nativeFixedOrder = nativeFixedOrder;
		}

		@Override public VertexConsumer getBuffer(RenderType requested) {
			var proxy = types.computeIfAbsent(requested, type -> new CaptureType(type, batches));
			if (nativeFixedOrder.contains(requested)) fixedBuffers.computeIfAbsent(proxy, ignored -> new ByteBufferBuilder(1536));
			return super.getBuffer(proxy);
		}

		@Override public void endBatch(RenderType requested) {
			// Superclass code can also reach this overload with an already wrapped type.
			if (requested instanceof CaptureType) super.endBatch(requested);
			else {
				@Nullable CaptureType proxy = types.get(requested);
				if (proxy != null) super.endBatch(proxy);
			}
		}

		@Override public void endBatch() {
			super.endLastBatch();
			for (var requested : nativeFixedOrder) endBatch(requested);
		}

		@Override public void close() {
			try {
				for (var batch : batches) batch.mesh.close();
			} finally {
				for (var storage : fixedBuffers.values()) storage.close();
				sharedBuffer.close();
			}
		}
	}

	@NotNullByDefault
	private record Batch(RenderType type, MeshData mesh) {}

	@NotNullByDefault
	private static final class CaptureType extends RenderType {
		private final RenderType original;
		private final List<Batch> output;
		CaptureType(RenderType original, List<Batch> output) {
			super("pingforit_item_capture", original.format(), original.mode(), original.bufferSize(),
				original.affectsCrumbling(), original.sortOnUpload(), () -> {}, () -> {});
			this.original = original;
			this.output = output;
		}
		@Override public void draw(MeshData mesh) { output.add(new Batch(original, mesh)); }
		@Override public boolean canConsolidateConsecutiveGeometry() { return original.canConsolidateConsecutiveGeometry(); }
	}

	/** Called before the Minecraft window destroys its context. */
	public static void closeClientResources() { MASK.close(); }
}
