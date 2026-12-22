package nx.pingwheel.common.render;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.config.PlayerInfoMode;
import nx.pingwheel.common.config.TeamColorMode;
import nx.pingwheel.common.math.ScreenPos;
import nx.pingwheel.common.render.MarkerHudFrame.PropertyRow;
import nx.pingwheel.common.render.RenderColorPolicy.LabelColor;
import nx.pingwheel.common.resource.LanguageUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import static nx.pingwheel.common.CommonClient.Game;

@NotNullByDefault
public class PingLocationRenderer {
	private PingLocationRenderer() {}

	private static final int WHITE = 0xFFFFFFFF;

	static void draw(@NotNull DrawContext ctx, @NotNull MarkerView ping, @NotNull ClientConfig config,
		@NotNull MarkerHudLayout layout, @NotNull MarkerHudFrame hud) {
		final @Nullable ScreenPos screenPos = ping.getScreenPos();

		if (screenPos == null) {
			return;
		}

		final var m = ctx.getMatrices();
		final float factor = ping.getDistanceFactor();
		final @Nullable ItemStack stack = ping.getItemStack();
		final var icon = layout.icon(stack != null);
		final float above = layout.iconHalfHeight(icon, factor, ctx.framebufferScale, layout.distanceTextScale);
		final @Nullable PlayerInfo author = ping.getPlayerInfo();
		final @Nullable PlayerInfo compactPlayerInfo = config.getPlayerInfoMode() == PlayerInfoMode.COMPACT ? author : null;

		m.pushPose();
		try {
			m.translate(screenPos.x, screenPos.y, 0);
			m.scale(factor, factor, 1f);

			final @Nullable Component distanceText = distanceLabel(ping);
			if (distanceText != null) ctx.renderLabel(layout.font, distanceText, layout.distanceY - above,
				layout.distanceTextScale, compactPlayerInfo, RenderColorPolicy.distanceTextColor());
			final int markerArgb = RenderColorPolicy.markerColor(ping.getPingColor());
			m.pushPose();
			try {
				m.scale(layout.iconScale, layout.iconScale, 1f);
				ctx.renderPing(stack, icon, markerArgb);
			} finally { m.popPose(); }

			final @Nullable PropertyRow count = hud.itemCount(ping);
			final @NotNull LabelColor nameColor = hud.targetText(ping, markerArgb);
			if (count == null) {
				ctx.renderLabel(layout.font, ping.getTargetName(), layout.targetY - above, layout.targetTextScale,
					null, nameColor, null);
			} else {
				ctx.renderLabelWithSuffix(layout.font, layout.targetBottom - above,
					ping.getTargetName(), layout.targetTextScale, nameColor,
					Component.literal(count.property().text()), layout.extraTextScale, hud.propertyText(count));
			}
			@NotNull @Unmodifiable List<@NotNull PropertyRow> properties = hud.properties(ping);
			int rows = hud.propertyRows(properties.size());
			for (int row = 0; row < rows; row++) {
				@NotNull PropertyRow property = properties.get(row);
				ctx.renderLabel(layout.font, Component.literal(property.property().text()), layout.extraY(row, count != null) - above,
					layout.extraTextScale, null, hud.propertyText(property), null);
			}

			final @Nullable Component displayName = author == null ? null : authorLabel(ping, config, author);
			if (displayName != null) {
				float below = layout.iconHalfHeight(icon, factor, ctx.framebufferScale, layout.authorLabelScale);
				ctx.renderLabel(layout.font, displayName, layout.authorY + below, layout.authorLabelScale, author, WHITE);
			}
		} finally {
			m.popPose();
		}
	}

	private static @Nullable Component distanceLabel(MarkerView ping) {
		try {
			return LanguageUtils.UNIT_METERS.get("%,.1f".formatted(ping.getDistance()));
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			MarkerHudDraw.Preparation.LABEL.failed(failure, () -> ping.diagnosticContext() + " row=distance");
			return null;
		}
	}

	private static @Nullable Component authorLabel(MarkerView ping, ClientConfig config, PlayerInfo author) {
		try {
			var mode = config.getPlayerInfoMode();
			if (mode != PlayerInfoMode.ALWAYS && !(mode == PlayerInfoMode.HOLD && Game.options.keyPlayerList.isDown())) return null;
			var name = PlayerTeam.formatNameForTeam(author.getTeam(), Component.literal(author.getProfile().getName()));
			return config.getTeamColorMode() == TeamColorMode.FULL || config.getTeamColorMode() == TeamColorMode.LABELS_ONLY
				? name : name.withStyle(ChatFormatting.RESET);
		} catch (RuntimeException | LinkageError | AssertionError failure) {
			MarkerHudDraw.Preparation.LABEL.failed(failure, () -> ping.diagnosticContext() + " row=author");
			return null;
		}
	}
}
