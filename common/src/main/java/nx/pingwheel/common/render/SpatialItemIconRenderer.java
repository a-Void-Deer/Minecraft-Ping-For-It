package nx.pingwheel.common.render;

import java.time.Duration;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.render.WheelRenderAttempt.Cleanup;
import nx.pingwheel.common.render.WheelRenderAttempt.Stage;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** GUI-item-only alpha routes. No world render type, global hook or persistent GPU allocation. */
final class SpatialItemIconRenderer {
	private static final DiagnosticChannel MODEL_FAILURES =
		DiagnosticChannel.interval("selector/item-model", Duration.ofSeconds(10));

	private SpatialItemIconRenderer() {}

	@NotNullByDefault
	private record Model(ItemRenderer renderer, BakedModel model, boolean flat) {}

	/** Track only exceptional/missing icons, not a second inventory or a log of successful rows. */
	@NotNullByDefault
	static final class Observations {
		@NotNullByDefault
		private record Key(String row, @Nullable String item) {}
		private final Map<Key, String> degraded = new LinkedHashMap<>();

		void clear() { degraded.clear(); }

		<T> @Nullable T lookup(SpatialInventoryView.Row row, Supplier<@Nullable T> lookup) {
			try {
				@Nullable T model = lookup.get();
				if (model != null) return model;
			} catch (RuntimeException | LinkageError | AssertionError | java.util.ServiceConfigurationError failure) {
				if (Diagnostics.client().atNormal().rateLimited(MODEL_FAILURES).report(Level.WARN, "selector/item-model", "text-only",
					"Looking up an item model failed, so the wheel will draw the row text without the icon.",
					() -> "stage=item-model" + WheelLayoutFailure.rowDetail(row), failure)) {
					remember(row, "lookup-failed");
				}
				return null;
			}
			degraded(row, "model-missing");
			return null;
		}

		private void remember(SpatialInventoryView.Row row, String reason) {
			var key = new Key(row.key(), row.itemId());
			if (degraded.size() >= 512 && !degraded.containsKey(key)) return;
			degraded.put(key, reason);
		}

		private void degraded(SpatialInventoryView.Row row, String reason) {
			if (!Diagnostics.client().atDetailed().isEnabled(Level.DEBUG)) return;
			var key = new Key(row.key(), row.itemId());
			if (degraded.size() >= 512 && !degraded.containsKey(key)) return;
			if (reason.equals(degraded.put(key, reason))) return;
			Diagnostics.client().atDetailed().report(Level.DEBUG, "selector/item-icon", reason,
				"The wheel has no usable item icon, so it will draw the row text without the icon.",
				() -> "stage=item-model" + WheelLayoutFailure.rowDetail(row), null);
		}

		/** Independent detached icon copy; a native item hook failure leaves the row text intact. */
		ItemStack icon(SpatialInventoryView.Row row, Supplier<ItemStack> copy) {
			try {
				return copy.get();
			} catch (RuntimeException | LinkageError | AssertionError | java.util.ServiceConfigurationError failure) {
				if (Diagnostics.client().atNormal().rateLimited(MODEL_FAILURES).report(Level.WARN, "selector/item-model", "text-only",
					"Preparing an inventory row's item icon failed, so the wheel will draw the row text without the icon.",
					() -> "stage=item-copy" + WheelLayoutFailure.rowDetail(row), failure)) {
					remember(row, "copy-failed");
				}
				return ItemStack.EMPTY;
			}
		}

		void rendered(SpatialInventoryView.Row row) {
			if (degraded.isEmpty() || degraded.remove(new Key(row.key(), row.itemId())) == null) return;
			Diagnostics.client().atDetailed().report(Level.DEBUG, "selector/item-icon", "recovered",
				"The wheel drew an item icon that was previously unavailable.",
				() -> "stage=item-render" + WheelLayoutFailure.rowDetail(row), null);
		}
	}

	static void draw(GuiGraphics graphics, ItemStack stack, int x, int y, float tint, float alpha,
		SpatialInventoryView.Row row, WheelRenderAttempt attempt) {
		if (stack.isEmpty() || alpha <= 0.0f) {
			return;
		}
		if (attempt.itemIcons == null) attempt.itemIcons = new Observations();
		@Nullable Model icon = attempt.itemIcons.lookup(row, () -> {
			@Nullable Minecraft game = Minecraft.getInstance();
			if (game == null) return null;
			var renderer = game.getItemRenderer();
			@Nullable var model = renderer.getModel(stack, game.level, game.player, 0);
			return model == null ? null : new Model(renderer, model, !model.usesBlockLight());
		});
		if (icon == null) return;
		// The isolated pass cannot flush or tint already queued panel/text data.
		attempt.submitting();
		graphics.flush();
		attempt.stage = Stage.ICON;
		attempt.row = row;
		float @Unmodifiable [] previousColor = RenderSystem.getShaderColor().clone();
		PoseStack pose = iconPose(graphics.pose(), x, y);
		Buffers buffers = new Buffers(alpha, tint);
		runPass(attempt, () -> {
				if (icon.flat()) Lighting.setupForFlatItems();
				icon.renderer().render(stack, ItemDisplayContext.GUI, false, pose, buffers,
					15728880, OverlayTexture.NO_OVERLAY, icon.model());
			}, () -> {
				RenderSystem.disableDepthTest();
				buffers.flush();
			}, buffers::close, () -> {
				try (Cleanup color = () -> RenderSystem.setShaderColor(previousColor[0], previousColor[1], previousColor[2], previousColor[3])) {
					RenderSystem.enableDepthTest();
					if (icon.flat()) Lighting.setupFor3DItems();
				}
			});
		attempt.itemIcons.rendered(row);
	}

	/** Failure never flushes partial item geometry; resource/state cleanup still runs. */
	static void runPass(Runnable render, Runnable flush, Runnable dispose, Runnable restore) {
		runPass(new WheelRenderAttempt(), render, flush, dispose, restore);
	}

	static void runPass(WheelRenderAttempt attempt, Runnable render, Runnable flush, Runnable dispose, Runnable restore) {
		attempt.stage = Stage.MODEL;
		@Nullable Throwable failure = null;
		try {
			render.run();
			attempt.stage = Stage.ICON_FLUSH;
			flush.run();
			attempt.stage = Stage.DISPOSE;
		} catch (RuntimeException | Error thrown) {
			failure = thrown;
		} finally {
			try {
				dispose.run();
				// Advance only after success: cleanup must not overwrite a preceding failure's stage.
				if (attempt.stage == Stage.DISPOSE) attempt.stage = Stage.RESTORE;
			} catch (RuntimeException | Error cleanup) {
				failure = RenderCleanup.merge(failure, cleanup);
			} finally {
				try {
					restore.run();
				} catch (RuntimeException | Error cleanup) {
					failure = RenderCleanup.merge(failure, cleanup);
				}
			}
		}
		if (failure != null) RenderCleanup.rethrow(failure);
	}

	/** Own pose, so even an item renderer throwing after a push cannot corrupt the GUI pose. */
	static PoseStack iconPose(PoseStack guiPose, int x, int y) {
		PoseStack icon = new PoseStack();
		// Use the host multiplication API so non-uniform GUI scaling carries
		// its untrusted-normal flag as well as its matrices into the item pose.
		icon.mulPose(guiPose.last().pose());
		icon.translate(x + 8.0f, y + 8.0f, 150.0f);
		icon.scale(16.0f, -16.0f, 16.0f);
		return icon;
	}

	/** Each route gets a fixed buffer: foil and base consumers may be written interleaved. */
	private static final class Buffers implements MultiBufferSource, AutoCloseable {
		private final LinkedHashMap<RenderType, ByteBufferBuilder> fixed = new LinkedHashMap<>();
		private final ByteBufferBuilder shared = new ByteBufferBuilder(1536);
		private final MultiBufferSource.BufferSource source = MultiBufferSource.immediateWithBuffers(fixed, shared);
		private final MultiBufferSource mapped;

		Buffers(float alpha, float tint) {
			mapped = alphaBuffers(source, alpha, tint,
				type -> fixed.put(type, new ByteBufferBuilder(type.bufferSize())));
		}

		@Override
		public VertexConsumer getBuffer(RenderType requested) {
			return mapped.getBuffer(requested);
		}

		void flush() {
			// Native getFoilBuffer asks for glint BEFORE the base consumer. Its
			// EQUAL depth test needs the base written first, not insertion order.
			flushRoutes(fixed.keySet(), source::endBatch);
		}

		@Override
		public void close() {
			// Failure discards unsent geometry rather than submitting it after color restoration.
			for (ByteBufferBuilder buffer : fixed.values()) {
				buffer.close();
			}
			shared.close();
		}
	}

	/** Native requests are remapped before any buffer is obtained, including custom native item models. */
	static MultiBufferSource alphaBuffers(MultiBufferSource destination, float alpha, float tint,
		Consumer<AlphaType> prepare) {
		Map<RenderType, AlphaType> routes = new IdentityHashMap<>();
		return requested -> {
			AlphaType route = routes.computeIfAbsent(requested, type -> {
				AlphaType mapped = new AlphaType(type, alpha, tint);
				prepare.accept(mapped);
				return mapped;
			});
			return destination.getBuffer(route);
		};
	}

	static void flushRoutes(Iterable<RenderType> routes, Consumer<RenderType> flush) {
		for (boolean glint : new boolean[] { false, true }) {
			for (RenderType type : routes) {
				if (((AlphaType) type).isGlintRoute() == glint) flush.accept(type);
			}
		}
	}

	/** Actual route installed into the item-only buffer source, not just an outside blend toggle. */
	static final class AlphaType extends RenderType {
		private final RenderType original;
		private final float alpha;
		private final float tint;
		private final boolean glint;
		private final StateAccess state;

		AlphaType(RenderType original, float alpha, float tint) {
			this(original, alpha, tint, NATIVE_STATE);
		}

		AlphaType(RenderType original, float alpha, float tint, StateAccess state) {
			super("pingforit_spatial_item", original.format(), original.mode(), original.bufferSize(),
				original.affectsCrumbling(), original.sortOnUpload(), () -> {}, () -> {});
			this.original = original;
			// Saturate the composed opacity and transition before the native blend
			// or the glint's RGB compensation can amplify the original texture.
			this.alpha = Math.clamp(alpha, 0.0f, 1.0f);
			this.tint = tint;
			this.glint = isGlint(original);
			this.state = state;
			if (!glint && original.format() != DefaultVertexFormat.NEW_ENTITY) {
				throw new IllegalArgumentException("unsupported GUI item vertex format: " + original.format());
			}
		}

		RenderType original() { return original; }
		boolean isGlintRoute() { return glint; }
		float surfaceAlpha() { return glint ? 1.0f : alpha; }
		float colorMultiplier() { return glint ? tint * (float) Math.sqrt(alpha) : tint; }
		RenderStateShard alphaShader() { return RENDERTYPE_ENTITY_TRANSLUCENT_SHADER; }
		RenderStateShard alphaBlend() { return TRANSLUCENT_TRANSPARENCY; }

		@Override
		public void setupRenderState() {
			state.setupNative(original);
			if (!glint) {
				// Unlike translucent-cull's shader, this shader discards texture alpha
				// BEFORE modulation. Low transition opacity therefore never cuts out
				// the entire icon. All native item surfaces use NEW_ENTITY vertices.
				state.setup(alphaShader());
				state.setup(LIGHTMAP);
				state.setup(OVERLAY);
				state.setup(alphaBlend());
			}
			// Native glint uses SRC_COLOR/ONE, not alpha blending. Scaling RGB by
			// sqrt(opacity) scales its squared additive contribution by opacity,
			// while alpha stays one so its shader's alpha cutoff does not snap.
			float rgb = colorMultiplier();
			state.color(rgb, surfaceAlpha());
		}

		@Override
		public void clearRenderState() {
			try (Cleanup alpha = () -> {
				if (!glint) {
					state.clear(OVERLAY);
					state.clear(LIGHTMAP);
					state.clear(alphaBlend());
				}
			}) {
				state.clearNative(original);
			}
		}

		@Override
		public void draw(MeshData mesh) {
			try (Cleanup restore = this::clearRenderState) {
				setupRenderState();
				BufferUploader.drawWithShader(mesh);
			}
		}
	}

	/** Narrow host-state seam; tests exercise route setup/cleanup without creating a GL context. */
	interface StateAccess {
		void setupNative(RenderType type);
		void clearNative(RenderType type);
		void setup(RenderStateShard shard);
		void clear(RenderStateShard shard);
		void color(float rgb, float alpha);
	}

	private static final StateAccess NATIVE_STATE = new StateAccess() {
		public void setupNative(RenderType type) { type.setupRenderState(); }
		public void clearNative(RenderType type) { type.clearRenderState(); }
		public void setup(RenderStateShard shard) { shard.setupRenderState(); }
		public void clear(RenderStateShard shard) { shard.clearRenderState(); }
		public void color(float rgb, float alpha) { RenderSystem.setShaderColor(rgb, rgb, rgb, alpha); }
	};

	private static boolean isGlint(RenderType type) {
		return type == RenderType.glint() || type == RenderType.glintTranslucent()
			|| type == RenderType.entityGlint() || type == RenderType.entityGlintDirect()
			|| type == RenderType.armorEntityGlint();
	}
}
