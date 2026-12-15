package nx.pingwheel.common.screen;

import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationThunk;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import nx.pingwheel.common.config.ClientConfig;
import nx.pingwheel.common.config.CooldownFeedbackMode;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.config.EntityBlockRenderMode;
import nx.pingwheel.common.config.PlayerInfoMode;
import nx.pingwheel.common.config.TeamColorMode;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the screen's real enum formatters through native OptionInstance/CycleButton label and narration. */
@NotNullByDefault
class SettingsEnumOptionTest {
	@Test
	void eachEnumControlHasExactlyOneNativeCaptionAndKeepsDynamicHelpWhenItsDisplayedValueChanges() {
		Language previous = Language.getInstance();
		Language.inject(new TestLanguage(previous, Map.ofEntries(
			Map.entry("options.generic_value", "%1$s: %2$s"),
			Map.entry("gui.narrate.button", "Button %s"),
			Map.entry("settings.pingforit.format.name_value", "%1$s: %2$s"),
			Map.entry("settings.pingforit.player_info_mode", "Author label"),
			Map.entry("settings.pingforit.team_color_mode", "Team formatting"),
			Map.entry("settings.pingforit.entity_block_render_mode", "Entity geometry"),
			Map.entry("settings.pingforit.cooldown_feedback", "Cooldown notice"),
			Map.entry("settings.pingforit.direction_indicator_position", "Direction indicator"),
			Map.entry("value.pingforit.off", "Shared off"),
			Map.entry("value.pingforit.direction_indicator_position.off", "Pointer off"),
			Map.entry("value.pingforit.direction_indicator_position.crosshair", "Crosshair"),
			Map.entry("value.pingforit.direction_indicator_position.screen_edge", "Screen edge"))));
		try {
			var config = new ClientConfig();
			config.setPlayerInfoMode(PlayerInfoMode.ALWAYS);
			config.setTeamColorMode(TeamColorMode.FULL);
			config.setEntityBlockRenderMode(EntityBlockRenderMode.ALL);
			config.setCooldownFeedback(CooldownFeedbackMode.CHAT);
			config.setDirectionIndicatorPosition(DirectionIndicatorPosition.SCREEN_EDGE);
			var screen = new SettingsScreen(() -> config, null);
			assertEnum(screen.getPlayerInfoModeOption(), "settings.pingforit.player_info_mode", "Author label",
				PlayerInfoMode.DISABLED, PlayerInfoMode.ALWAYS, PlayerInfoMode.COMPACT);
			assertEnum(screen.getTeamColorModeOption(), "settings.pingforit.team_color_mode", "Team formatting",
				TeamColorMode.values());
			assertEnum(screen.getEntityBlockRenderModeOption(), "settings.pingforit.entity_block_render_mode", "Entity geometry",
				EntityBlockRenderMode.values());
			assertEnumWithSharedTooltip(screen.getCooldownFeedbackOption(),
				"settings.pingforit.cooldown_feedback.tooltip", "Cooldown notice", "value.pingforit.",
				CooldownFeedbackMode.values());
			assertEnumWithSharedTooltip(screen.getDirectionIndicatorPositionOption(),
				"settings.pingforit.direction_indicator_position.tooltip", "Direction indicator",
				"value.pingforit.direction_indicator_position.", DirectionIndicatorPosition.values());
			assertEquals(PlayerInfoMode.ALWAYS, config.getPlayerInfoMode());
			assertEquals(TeamColorMode.FULL, config.getTeamColorMode());
			assertEquals(EntityBlockRenderMode.ALL, config.getEntityBlockRenderMode());
			assertEquals(CooldownFeedbackMode.CHAT, config.getCooldownFeedback());
			assertEquals(DirectionIndicatorPosition.SCREEN_EDGE, config.getDirectionIndicatorPosition());
		} finally {
			Language.inject(previous);
		}
	}

	@SafeVarargs
	private static <E extends Enum<E>> void assertEnumWithSharedTooltip(OptionInstance<E> option,
		String tooltipKey, String caption, String valueKeyPrefix, E @Unmodifiable ... values) {
		CycleButton<?> nativeButton = assertInstanceOf(CycleButton.class, option.createButton(null, 0, 0, 310));
		CycleButton<E> button = typedButton(nativeButton);
		assertCaption(button, caption, valueKeyPrefix, option.get());
		for (E value : values) {
			button.setValue(value);
			assertCaption(button, caption, valueKeyPrefix, value);
			var tooltip = assertInstanceOf(Tooltip.class, button.getTooltip());
			Component help = tooltipMessage(tooltip);
			assertEquals(tooltipKey, assertInstanceOf(TranslatableContents.class, help.getContents()).getKey());
		}
	}

	@SafeVarargs
	private static <E extends Enum<E>> void assertEnum(OptionInstance<E> option, String settingKey, String caption,
		E @Unmodifiable ... values) {
		// Native enum construction does not dereference Options; setValue updates
		// native labels/tooltips without invoking the persistence callback or GLFW.
		CycleButton<?> nativeButton = assertInstanceOf(CycleButton.class, option.createButton(null, 0, 0, 310));
		CycleButton<E> button = typedButton(nativeButton);
		assertCaption(button, caption, "value.pingforit.", option.get());
		for (E value : values) {
			button.setValue(value);
			assertCaption(button, caption, "value.pingforit.", value);
			var tooltip = assertInstanceOf(Tooltip.class, button.getTooltip());
			Component help = tooltipMessage(tooltip);
			assertEquals(settingKey + "." + value + ".tooltip",
				assertInstanceOf(TranslatableContents.class, help.getContents()).getKey());
		}
	}

	private static <E extends Enum<E>> void assertCaption(CycleButton<E> button, String caption, String valueKeyPrefix, E value) {
		String expected = caption + ": " + Component.translatable(valueKeyPrefix + value.name().toLowerCase(Locale.ROOT)).getString();
		assertEquals(expected, button.getMessage().getString());
		assertEquals("Button " + expected, button.createDefaultNarrationMessage().getString());
	}

	@SuppressWarnings("unchecked")
	private static <E> CycleButton<E> typedButton(CycleButton<?> button) {
		return (CycleButton<E>) button;
	}

	private static Component tooltipMessage(Tooltip tooltip) {
		var collector = new TooltipNarration();
		tooltip.updateNarration(collector);
		return collector.message;
	}

	@NotNullByDefault
	private static final class TooltipNarration implements NarrationElementOutput {
		private Component message = Component.empty();

		@Override
		public void add(NarratedElementType type, NarrationThunk<?> contents) {
			throw new AssertionError("the native tooltip should narrate its Component directly");
		}

		@Override
		public void add(NarratedElementType type, Component contents) {
			this.message = contents;
		}

		@Override
		public NarrationElementOutput nest() {
			return this;
		}
	}

	@NotNullByDefault
	private static final class TestLanguage extends Language {
		private final Language fallback;
		private final @Unmodifiable Map<String, String> translations;

		private TestLanguage(Language fallback, Map<String, String> translations) {
			this.fallback = fallback;
			this.translations = Map.copyOf(translations);
		}

		@Override
		public String getOrDefault(String key, String defaultValue) {
			return this.translations.getOrDefault(key, this.fallback.getOrDefault(key, defaultValue));
		}

		@Override
		public boolean has(String key) {
			return this.translations.containsKey(key) || this.fallback.has(key);
		}

		@Override
		public boolean isDefaultRightToLeft() {
			return false;
		}

		@Override
		public FormattedCharSequence getVisualOrder(FormattedText text) {
			return this.fallback.getVisualOrder(text);
		}
	}
}
