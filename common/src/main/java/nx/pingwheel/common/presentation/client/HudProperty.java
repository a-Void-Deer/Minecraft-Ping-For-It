package nx.pingwheel.common.presentation.client;

import java.util.Objects;
import nx.pingwheel.common.presentation.PresentationBasic;
import nx.pingwheel.common.presentation.PresentationPropertyRef;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/**
 * One marker's contribution to the HUD. Only legacy text providers supply
 * rows without a reference. An item ID marks the existing name for emphasis;
 * its text is never a replacement for that name.
 */
@NotNullByDefault
public record HudProperty(@Nullable PresentationPropertyRef ref, @NotNull String text,
	boolean explicit, @NotNull Placement placement) {
	@NotNullByDefault
	public enum Placement { ROW, DEFAULT_ROW, ITEM_NAME, ITEM_COUNT }

	static final @NotNull PresentationPropertyRef ITEM_ID =
		PresentationPropertyRef.root(PresentationBasic.ID, PresentationBasic.ITEM_ID);
	static final @NotNull PresentationPropertyRef ITEM_COUNT =
		PresentationPropertyRef.root(PresentationBasic.ID, PresentationBasic.ITEM_COUNT);

	public HudProperty {
		Objects.requireNonNull(text, "text");
		Objects.requireNonNull(placement, "placement");
	}

	public HudProperty(@Nullable PresentationPropertyRef ref, @NotNull String text, boolean explicit, boolean defaultRow) {
		this(ref, text, explicit, defaultRow ? Placement.DEFAULT_ROW : Placement.ROW);
	}

	public static @NotNull HudProperty itemName(@NotNull String itemId) {
		return new HudProperty(ITEM_ID, itemId, true, Placement.ITEM_NAME);
	}

	public static @NotNull HudProperty itemCount(@NotNull String number, boolean explicit) {
		return new HudProperty(ITEM_COUNT, " x " + Objects.requireNonNull(number, "number"), explicit, Placement.ITEM_COUNT);
	}

	public boolean defaultRow() {
		return placement == Placement.DEFAULT_ROW;
	}

	public boolean occupiesRow() {
		return defaultRow() || placement == Placement.ROW;
	}
}
