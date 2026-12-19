package nx.pingwheel.common.screen;

import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationThunk;
import net.minecraft.network.chat.Component;
import nx.pingwheel.common.config.CooldownFeedbackMode;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.config.EntityBlockRenderMode;
import nx.pingwheel.common.config.PlayerInfoMode;
import nx.pingwheel.common.config.TeamColorMode;
import nx.pingwheel.common.screen.SettingsNavigationModel.Category;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static nx.pingwheel.common.screen.SettingsScreenInputLayoutTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/** Mounted client choices: browsing narrates the candidate, confirmation changes the button and its native help. */
@NotNullByDefault
@ResourceLock("minecraft.client")
@ResourceLock("minecraft.language")
class SettingsEnumOptionTest {
	@Test
	void eachEnumHasOneCaptionAndNarratesTheHighlightedModeBeforeSavingOnlyConfirmedChanges() throws Exception {
		withDropdownScreen((screen, config, saves) -> {
			config.setPlayerInfoMode(PlayerInfoMode.ALWAYS);
			config.setTeamColorMode(TeamColorMode.FULL);
			config.setEntityBlockRenderMode(EntityBlockRenderMode.ALL);
			config.setCooldownFeedback(CooldownFeedbackMode.CHAT);
			config.setDirectionIndicatorPosition(DirectionIndicatorPosition.SCREEN_EDGE);

			keyboardOpenCategory(screen, Category.MARKER_DISPLAY);
			assertChoices(screen, "player_info_mode", config::getPlayerInfoMode, List.of(PlayerInfoMode.values()), saves);
			assertChoices(screen, "team_color_mode", config::getTeamColorMode, List.of(TeamColorMode.values()), saves);
			assertChoices(screen, "direction_indicator_position", config::getDirectionIndicatorPosition,
				List.of(DirectionIndicatorPosition.values()), saves);
			pressKey(screen, GLFW_KEY_ESCAPE);
			keyboardOpenCategory(screen, Category.GEOMETRY_CONFIG);
			assertChoices(screen, "entity_block_render_mode", config::getEntityBlockRenderMode,
				List.of(EntityBlockRenderMode.values()), saves);
			pressKey(screen, GLFW_KEY_ESCAPE);
			keyboardOpenCategory(screen, Category.CHANNEL_NOTICES);
			assertChoices(screen, "cooldown_feedback", config::getCooldownFeedback, List.of(CooldownFeedbackMode.values()), saves);
		});
	}

	private static <E extends Enum<E>> void assertChoices(SettingsScreen screen, String id, Supplier<E> current,
		@Unmodifiable List<E> values, IntSupplier saves) {
		String key = "settings.pingforit." + id;
		keyboardFocus(screen, dropdown(screen, current.get()));
		for (E value : values) {
			E before = current.get();
			int previousSaves = saves.getAsInt();
			var button = dropdown(screen, before);
			pressKey(screen, GLFW_KEY_ENTER);
			var menu = openMenu(screen, button);
			assertEquals(values, menu.values(), id);
			highlight(screen, menu, value);
			// In Turkish the two Off translations coincide; the pointer still needs its own value key.
			assertEquals(valueText(value), button.choice().valueText().apply(value));
			var spoken = new Narration();
			screen.updateNarratedWidget(spoken);
			assertEquals(caption(key, value), spoken.title.getString());
			assertEquals(help(key, value), spoken.hint);
			assertEquals(before, current.get());
			assertEquals(caption(key, before), button.getMessage().getString());
			assertEquals(previousSaves, saves.getAsInt());

			pressKey(screen, GLFW_KEY_ENTER);
			assertNull(screen.dropdownMenu());
			assertEquals(value, current.get());
			assertEquals(previousSaves + (before == value ? 0 : 1), saves.getAsInt(), id);
			var selected = dropdown(screen, value); // Pointer mode changes rebuild the page.
			String expected = caption(key, value);
			assertEquals(expected, selected.getMessage().getString());
			var closed = new Narration();
			selected.updateNarration(closed);
			assertEquals(Component.translatable("gui.narrate.button", expected).getString(), closed.title.getString());
			assertEquals(help(key, value), closed.hint);
		}
	}

	private static Component valueText(Enum<?> value) {
		String prefix = value instanceof DirectionIndicatorPosition
			? "value.pingforit.direction_indicator_position." : "value.pingforit.";
		return Component.translatable(prefix + value.name().toLowerCase(Locale.ROOT));
	}

	private static String caption(String key, Enum<?> value) {
		return Component.translatable(key).getString() + ": " + valueText(value).getString();
	}

	private static Component help(String key, Enum<?> value) {
		if (value instanceof DirectionIndicatorPosition || value instanceof CooldownFeedbackMode) {
			return Component.translatable(key + ".tooltip");
		}
		if (value == PlayerInfoMode.HOLD) {
			return Component.translatable(key + ".hold.tooltip",
				Component.translatable("key.playerlist"), Component.translatable("key.keyboard.tab"));
		}
		return Component.translatable(key + "." + value.name().toLowerCase(Locale.ROOT) + ".tooltip");
	}

	@NotNullByDefault
	private static final class Narration implements NarrationElementOutput {
		private Component title = Component.empty();
		private Component hint = Component.empty();

		@Override
		public void add(NarratedElementType type, NarrationThunk<?> contents) {
			throw new AssertionError("expected a native narration component for " + type);
		}

		@Override
		public void add(NarratedElementType type, Component contents) {
			if (type == NarratedElementType.TITLE) this.title = contents;
			if (type == NarratedElementType.HINT) this.hint = contents;
		}

		@Override
		public NarrationElementOutput nest() {
			return this;
		}
	}
}
