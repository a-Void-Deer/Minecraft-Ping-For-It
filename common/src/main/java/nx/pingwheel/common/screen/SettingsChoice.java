package nx.pingwheel.common.screen;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** The current value need not be among the choices offered on this opening. */
@NotNullByDefault
record SettingsChoice<T>(
	Supplier<T> current,
	Supplier<@Unmodifiable List<T>> choicesOnOpen,
	Function<T, Component> valueText,
	Function<T, Component> caption,
	Function<T, Tooltip> tooltip,
	Consumer<T> select
) {}
