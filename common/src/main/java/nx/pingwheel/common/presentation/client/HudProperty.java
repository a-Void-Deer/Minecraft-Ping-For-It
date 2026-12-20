package nx.pingwheel.common.presentation.client;

import java.util.Objects;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/**
 * One marker's display-ready property. An explicit selection may occupy the
 * default row; its reference identifies the selection, not the formatting
 * context. Only legacy text providers supply rows without a reference.
 */
@NotNullByDefault
public record HudProperty(@Nullable PresentationPropertyRef ref, @NotNull String text,
	boolean explicit, boolean defaultRow) {
	public HudProperty {
		Objects.requireNonNull(text, "text");
	}
}
