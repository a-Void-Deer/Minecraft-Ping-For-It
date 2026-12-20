package nx.pingwheel.common.screen;

import net.minecraft.SharedConstants;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationThunk;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Pure menu geometry and narration boundaries; screen input dispatch lives in the mounted tests. */
@NotNullByDefault
class SettingsDropdownMenuTest {
	private static final @Unmodifiable List<String> VALUES = List.of("alpha", "beta", "gamma", "delta");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void menuPrefersDownwardWhenSpaceAllowsAndFlipsUpwardAtTheBottom() {
		var fixture = new Fixture("beta");
		SettingsDropdownMenu<String> below = open(fixture, 30, 40, 0, 240);
		assertTrue(below.bounds().top() >= fixture.button.getBottom(), "space below must be preferred");
		assertInside(below.bounds(), 0, 240);
		below.close();

		SettingsDropdownMenu<String> above = open(fixture, 30, 220, 0, 240);
		assertTrue(above.bounds().bottom() <= fixture.button.getY(), "no room below must open upward");
		assertInside(above.bounds(), 0, 240);
	}

	@Test
	void compactMenuOpensInBothNarrowViewportsAndShortestViewportScrollsToHitEndsAtCenter() {
		assertCompactOpen(30, 40, 40, 60);
		assertCompactOpen(30, 52, 33, 77);

		var down = new Fixture(VALUES.getFirst());
		SettingsDropdownMenu<String> downMenu = open(down, 30, 40, 40, 60);
		for (int step = 0; step < VALUES.size(); step++) downMenu.scroll(-1);
		clickCenter(downMenu);
		assertEquals(List.of(VALUES.getLast()), down.selections);

		var up = new Fixture(VALUES.getLast());
		SettingsDropdownMenu<String> upMenu = open(up, 30, 40, 40, 60);
		for (int step = 0; step < VALUES.size(); step++) upMenu.scroll(1);
		clickCenter(upMenu);
		assertEquals(List.of(VALUES.getFirst()), up.selections);
	}

	@Test
	void tooltipPlacementStaysOnScreenAndClearOfTheWholeMenu() {
		assertTooltipClear(5, 63, 310, 0, 240, 320, 240, 167, 60);
		assertTooltipClear(245, 10, 150, 0, 140, 640, 140, 180, 80);
	}

	@Test
	void narrationPositionAndHintMatchTheHighlightedCandidateAcrossAbsentCurrentAndInputMovement() {
		var fixture = new Fixture("retired");
		SettingsDropdownMenu<String> menu = open(fixture, 30, 40, 0, 240);
		String opened = menu.highlighted();
		assertTrue(VALUES.contains(opened), "an absent current value must still highlight a candidate");
		assertNarration(menu, opened);

		int openedIndex = VALUES.indexOf(opened);
		String next = VALUES.get((openedIndex + 1) % VALUES.size());
		int delta = VALUES.indexOf(next) - openedIndex;
		for (int step = 0; step < Math.abs(delta); step++) menu.move(delta < 0 ? -1 : 1);
		assertNarration(menu, next);

		String hovered = VALUES.get((VALUES.indexOf(next) + 2) % VALUES.size());
		ScreenRectangle bounds = menu.bounds();
		menu.mouseMoved(bounds.left() + bounds.width() / 2.0,
			bounds.top() + bounds.height() * (VALUES.indexOf(hovered) + 0.5) / VALUES.size());
		assertNarration(menu, hovered);
		assertEquals("retired", fixture.current.get());
		assertTrue(fixture.selections.isEmpty());
	}

	private static void assertCompactOpen(int x, int y, int top, int bottom) {
		var fixture = new Fixture("outside");
		SettingsDropdownMenu<String> menu = open(fixture, x, y, top, bottom);
		assertInside(menu.bounds(), top, bottom);
	}

	private static void assertTooltipClear(int x, int y, int width, int top, int bottom,
		int screenWidth, int screenHeight, int tooltipWidth, int tooltipHeight) {
		var fixture = new Fixture("beta");
		fixture.button.setRectangle(width, 20, x, y);
		@Nullable SettingsDropdownMenu<String> menu = fixture.button.open(top, bottom);
		assertNotNull(menu, "the menu must open inside viewport " + top + ".." + bottom);
		var position = Objects.requireNonNull(menu).positionTooltip(
			screenWidth, screenHeight, 0, 0, tooltipWidth, tooltipHeight);
		var tooltip = new ScreenRectangle(position.x(), position.y(), tooltipWidth, tooltipHeight);
		assertTrue(tooltip.left() >= 0 && tooltip.top() >= 0
			&& tooltip.right() <= screenWidth && tooltip.bottom() <= screenHeight,
			"tooltip " + tooltip + " must stay inside " + screenWidth + "x" + screenHeight);
		assertFalse(tooltip.overlaps(Objects.requireNonNull(menu).bounds()),
			"tooltip " + tooltip + " must not cover menu " + menu.bounds());
	}

	static @NotNull Component buttonHint(@NotNull AbstractWidget button) {
		final @NotNull Narration narration = new Narration();
		button.updateNarration(narration);
		return narration.at(NarratedElementType.HINT);
	}

	static @NotNull Component menuHint(@NotNull SettingsScreen screen) {
		final @NotNull Narration narration = new Narration();
		screen.updateNarratedWidget(narration);
		return narration.at(NarratedElementType.HINT);
	}

	private static void assertNarration(SettingsDropdownMenu<String> menu, String expected) {
		assertEquals(expected, menu.highlighted());
		var narration = new Narration();
		menu.updateNarration(narration);
		int index = VALUES.indexOf(expected);
		assertEquals(Component.translatable("narrator.position.list", index + 1, VALUES.size()),
			narration.at(NarratedElementType.POSITION));
		assertEquals(Component.literal("help-" + expected), narration.at(NarratedElementType.HINT));
	}

	private static SettingsDropdownMenu<String> open(Fixture fixture, int x, int y, int top, int bottom) {
		fixture.button.setRectangle(150, 20, x, y);
		@Nullable SettingsDropdownMenu<String> menu = fixture.button.open(top, bottom);
		assertNotNull(menu, "the menu must open inside viewport " + top + ".." + bottom);
		return Objects.requireNonNull(menu);
	}

	private static void clickCenter(SettingsDropdownMenu<String> menu) {
		ScreenRectangle bounds = menu.bounds();
		menu.click(bounds.left() + bounds.width() / 2.0, bounds.top() + bounds.height() / 2.0, 0);
	}

	private static void assertInside(ScreenRectangle bounds, int top, int bottom) {
		assertTrue(bounds.top() >= top && bounds.bottom() <= bottom && bounds.height() > 0,
			"menu " + bounds + " must fit inside " + top + ".." + bottom);
	}

	@NotNullByDefault
	private static final class Fixture {
		private final AtomicReference<String> current;
		private final List<String> selections = new ArrayList<>();
		private final SettingsDropdownButton<String> button;

		private Fixture(String initial) {
			this.current = new AtomicReference<>(initial);
			final @NotNull SettingsChoice<@NotNull String> choice = new SettingsChoice<>(this.current::get, () -> VALUES,
				value -> Component.literal("value-" + value),
				value -> Component.literal("caption-" + value),
				Tooltip.create(Component.literal("setting-help")),
				value -> Tooltip.create(Component.literal("help-" + value)),
				value -> {
					this.selections.add(value);
					this.current.set(value);
				});
			this.button = new SettingsDropdownButton<>(choice, ignored -> {});
		}
	}

	@NotNullByDefault
	private static final class Narration implements NarrationElementOutput {
		private final Map<NarratedElementType, Component> entries = new EnumMap<>(NarratedElementType.class);

		@Override public void add(NarratedElementType type, Component contents) { this.entries.put(type, contents); }
		@Override public void add(NarratedElementType type, NarrationThunk<?> contents) { throw new AssertionError("expected Component narration for " + type); }
		@Override public NarrationElementOutput nest() { return this; }
		private Component at(NarratedElementType type) { return Objects.requireNonNull(this.entries.get(type), "missing narration for " + type); }
	}
}
