package nx.pingwheel.common.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import nx.pingwheel.common.client.SelectionToggleNoticeState;
import nx.pingwheel.common.resource.LanguageUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Draws the latest target-selection toggle notice above the crosshair. */
public final class SelectionToggleNoticeRenderer {
	private static final int WHITE = 0xFFFFFF;
	private static final int LIGHT_GREEN = 0x55FF55;
	private static final int LIGHT_RED = 0xFF5555;
	private static final DrawHost NATIVE_HOST = new NativeHost();

	private SelectionToggleNoticeRenderer() {}

	@NotNullByDefault
	interface DrawHost {
		void enableBlend();
		void setShaderColor(float red, float green, float blue, float alpha);
		void drawString(GuiGraphics graphics, Font font, Component text, int x, int y, int color, boolean shadow);
	}

	@NotNullByDefault
	private static final class NativeHost implements DrawHost {
		@Override public void enableBlend() { RenderSystem.enableBlend(); }
		@Override public void setShaderColor(float red, float green, float blue, float alpha) {
			RenderSystem.setShaderColor(red, green, blue, alpha);
		}
		@Override public void drawString(GuiGraphics graphics, Font font, Component text, int x, int y, int color, boolean shadow) {
			graphics.drawString(font, text, x, y, color, shadow);
		}
	}

	@NotNullByDefault
	private record Prepared(String kind, Font font, MutableComponent prefix, MutableComponent stateWord,
		int prefixWidth, int totalWidth, float scale, float anchorX, float anchorY, float alpha, int lineHeight) {}

	public static void draw(
		@Nullable GuiGraphics guiGraphics,
		@Nullable SelectionToggleNoticeState state,
		int sizePercent,
		long nowMillis) {
		draw(guiGraphics, state, sizePercent, nowMillis, NATIVE_HOST);
	}

	static void draw(
		@Nullable GuiGraphics guiGraphics,
		@Nullable SelectionToggleNoticeState state,
		int sizePercent,
		long nowMillis,
		DrawHost host) {
		if (guiGraphics == null || state == null
			|| !SelectionToggleNoticeRenderPolicy.isVisibleAtSize(sizePercent)) {
			return;
		}

		@Nullable Prepared prepared = prepare(guiGraphics, state, sizePercent, nowMillis);
		if (prepared == null) return;
		SelectionToggleNoticeDiagnostics.prepared();
		drawPrepared(guiGraphics, prepared, host);
	}

	/** Pure preparation before pose or host state is touched; failures skip only this draw. */
	private static @Nullable Prepared prepare(
		GuiGraphics guiGraphics,
		SelectionToggleNoticeState state,
		int sizePercent,
		long nowMillis) {
		String stage = "snapshot";
		@Nullable String kind = null;
		try {
			final SelectionToggleNoticeState.@Nullable Snapshot snapshot = state.snapshot(nowMillis).orElse(null);
			if (snapshot == null) return null;
			kind = snapshot.kind().name();

			stage = "text";
			final Minecraft minecraft = Minecraft.getInstance();
			final Font font = minecraft.font;
			final MutableComponent prefix = Component.translatable(snapshot.kind().translationKey())
				.withStyle(style -> style.withColor(TextColor.fromRgb(WHITE)));
			final MutableComponent stateWord = Component.translatable(
					snapshot.enabled()
						? LanguageUtils.keyOf("notice", "on")
						: LanguageUtils.keyOf("notice", "off"))
				.withStyle(style -> style.withColor(TextColor.fromRgb(
					snapshot.enabled() ? LIGHT_GREEN : LIGHT_RED)));

			stage = "measure";
			final int prefixWidth = font.width(prefix);
			final int stateWidth = font.width(stateWord);
			final int totalWidth = prefixWidth + stateWidth;

			stage = "layout";
			final float scale = SelectionToggleNoticeRenderPolicy.scaleFor(sizePercent);
			final float anchorX = SelectionToggleNoticeRenderPolicy.anchorX(guiGraphics.guiWidth());
			final float anchorY = SelectionToggleNoticeRenderPolicy.anchorY(guiGraphics.guiHeight());
			final float alpha = snapshot.alpha() / 255.0F;
			final int lineHeight = font.lineHeight;
			return new Prepared(kind, font, prefix, stateWord, prefixWidth, totalWidth,
				scale, anchorX, anchorY, alpha, lineHeight);
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			SelectionToggleNoticeDiagnostics.prepareFailed(kind, stage, failure);
			return null;
		}
	}

	private static void drawPrepared(GuiGraphics guiGraphics, Prepared prepared, DrawHost host) {
		@Nullable PoseStack pose = null;
		@Nullable Throwable failure = null;
		String stage = "pose";
		boolean pushed = false;
		try {
			pose = guiGraphics.pose();
			pose.pushPose();
			pushed = true;
			stage = "transform";
			pose.translate(prepared.anchorX(), prepared.anchorY(), 0.0F);
			pose.scale(prepared.scale(), prepared.scale(), 1.0F);

			// Style colors supply the separate white/status colors.  Shader alpha is
			// applied around both runs so a fade can never leave one run opaque.
			stage = "blend";
			host.enableBlend();
			stage = "color";
			host.setShaderColor(1.0F, 1.0F, 1.0F, prepared.alpha());
			stage = "text";
			host.drawString(guiGraphics, prepared.font(), prepared.prefix(),
				-prepared.totalWidth() / 2, -prepared.lineHeight() / 2, WHITE, true);
			host.drawString(guiGraphics, prepared.font(), prepared.stateWord(),
				-prepared.totalWidth() / 2 + prepared.prefixWidth(), -prepared.lineHeight() / 2, WHITE, true);
		} catch (RuntimeException | LinkageError | AssertionError thrown) {
			failure = thrown;
		}

		if (pushed && pose != null) {
			try {
				host.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
			} catch (RuntimeException | LinkageError | AssertionError cleanup) {
				if (failure == null) stage = "cleanup";
				failure = firstFailure(failure, cleanup);
			}
			try {
				pose.popPose();
			} catch (RuntimeException | LinkageError | AssertionError cleanup) {
				if (failure == null) stage = "cleanup";
				failure = firstFailure(failure, cleanup);
			}
		}
		if (failure != null) {
			SelectionToggleNoticeDiagnostics.drawFailed(prepared.kind(), stage, failure);
			if (failure instanceof RuntimeException runtime) throw runtime;
			throw (Error)failure;
		}
	}

	/** Keeps the first failure and suppresses later distinct ones; a reused throwable is not self-suppressed. */
	private static Throwable firstFailure(@Nullable Throwable primary, Throwable thrown) {
		if (primary == null) return thrown;
		if (primary != thrown) primary.addSuppressed(thrown);
		return primary;
	}
}
