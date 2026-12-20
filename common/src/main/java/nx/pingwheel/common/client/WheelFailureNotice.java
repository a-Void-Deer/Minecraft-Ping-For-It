package nx.pingwheel.common.client;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.interaction.state.PingInteractionAction;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** One local chat notice when an active wheel is interrupted by a display-preparation failure. */
@NotNullByDefault
final class WheelFailureNotice {
	static final String MESSAGE_KEY = "pingforit.chat.wheel_failure";
	private static final String FALLBACK_FAILURE_TYPE = "Throwable";
	private static final AtomicBoolean SHOWN = new AtomicBoolean();

	private WheelFailureNotice() {
	}

	static void showOnce(@Nullable Throwable failure) {
		showOnce(failure, SHOWN, MinecraftLocalErrorSink::currentPlayerChat);
	}

	/** Package-private seam resolving the current player chat before consuming the once gate. */
	static void showOnce(@Nullable Throwable failure, AtomicBoolean shown,
		Supplier<@Nullable Consumer<Component>> player) {
		if (shown.get()) return;
		try {
			@Nullable Consumer<Component> chat = player.get();
			if (chat == null || !shown.compareAndSet(false, true)) return;
			chat.accept(MinecraftLocalErrorSink.componentFor(MESSAGE_KEY,
				PingInteractionAction.TargetGone.TARGET_GONE_COLOR, failureTypeName(failure)));
		} catch (RuntimeException | LinkageError unavailable) {
			shown.set(true);
			Diagnostics.client().atNormal().report(Level.WARN, "chat/wheel-failure-notice", "delivery-failed",
				"The wheel interruption notice could not be displayed in client chat, so the notice was dropped without retry.",
				null, unavailable);
		}
	}

	static String failureTypeName(@Nullable Throwable failure) {
		if (failure == null) return FALLBACK_FAILURE_TYPE;
		String simpleName = failure.getClass().getSimpleName();
		return simpleName.isBlank() ? FALLBACK_FAILURE_TYPE : simpleName;
	}
}
