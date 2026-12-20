package nx.pingwheel.common.screen;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** The current value need not be among the choices offered on this opening. */
@NotNullByDefault
record SettingsChoice<T>(
	@NotNull Supplier<@NotNull T> current,
	@NotNull Supplier<@NotNull @Unmodifiable List<@NotNull T>> choicesOnOpen,
	@NotNull Function<@NotNull T, @NotNull Component> valueText,
	@NotNull Function<@NotNull T, @NotNull Component> caption,
	@NotNull Tooltip settingTooltip,
	@NotNull Function<@NotNull T, @NotNull Tooltip> valueTooltip,
	@NotNull Consumer<@NotNull T> select
) {}
