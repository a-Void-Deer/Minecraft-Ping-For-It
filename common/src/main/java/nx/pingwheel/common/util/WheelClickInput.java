package nx.pingwheel.common.util;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Client-thread ownership of native callbacks, independent of how long the wheel stays open. */
@NotNullByDefault
public final class WheelClickInput {
	@NotNullByDefault
	private record Press(long window, InputConstants.@NotNull Key physical) {}

	private final @NotNull Predicate<InputConstants.@NotNull Key> matches;
	private final @NotNull LongPredicate click;
	private final @NotNull Map<@NotNull Press, @NotNull Boolean> consumed = new HashMap<>();

	public WheelClickInput(@NotNull Predicate<InputConstants.@NotNull Key> matches, @NotNull LongPredicate click) {
		this.matches = matches;
		this.click = click;
	}

	public boolean keyboard(long window, int key, int scanCode, int action) {
		InputConstants.@NotNull Key physical = InputConstants.getKey(key, scanCode);
		return handle(new Press(window, physical), physical, action);
	}

	public boolean mouse(long window, int button, int action, int modifiers, boolean macOS) {
		// Match vanilla's Ctrl-click, but pair by the original button even if Ctrl comes up first.
		// Consuming both edges before vanilla also leaves its fake-right and touch depth balanced.
		boolean right = macOS && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
		InputConstants.@NotNull Key physical = InputConstants.Type.MOUSE.getOrCreate(button);
		return handle(new Press(window, physical),
			right ? InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_RIGHT) : physical, action);
	}

	private boolean handle(@NotNull Press press, InputConstants.@NotNull Key mapped, int action) {
		if (action == GLFW.GLFW_RELEASE) return consumed.remove(press) != null;
		@Nullable Boolean down = consumed.get(press);
		if (action != GLFW.GLFW_PRESS) return down != null;
		if (Boolean.TRUE.equals(down)) return true;
		if (down != null) consumed.remove(press);
		if (!matches.test(mapped)) return false;

		// Confirming can synchronously grab the mouse and poll held keys via KeyMapping.setAll.
		consumed.put(press, true);
		boolean claimed = false;
		try {
			claimed = click.test(press.window());
			return claimed;
		} finally {
			if (!claimed) consumed.remove(press);
		}
	}

	public boolean suppressKeyPoll(long window, int key) {
		return !consumed.isEmpty() && consumed.containsKey(new Press(window, InputConstants.Type.KEYSYM.getOrCreate(key)));
	}

	/** Still swallow a late repeat/release, but a missed release across focus loss cannot eat the next press. */
	public void reset() {
		consumed.replaceAll((press, down) -> false);
	}
}
