package nx.pingwheel.common.client.marker;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.interaction.cancel.WorldVector;
import nx.pingwheel.common.marker.MarkerAnchor;
import nx.pingwheel.common.marker.MarkerSnapshot;
import nx.pingwheel.common.math.ScreenPos;
import nx.pingwheel.common.presentation.client.HudProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class MarkerOverlayStatePresentationLookupTest {

	private static final String OVERWORLD = "minecraft:overworld";
	private static final String NETHER = "minecraft:the_nether";
	private static final UUID OWNER = new UUID(0L, 1L);

	@Test
	void noMatchingViewReturnsNoPresentationPosition() {
		MarkerOverlayState.INSTANCE.clear();

		assertTrue(MarkerOverlayState.INSTANCE.lookupPresentationPosition(
			new MarkerId(1L),
			new Target.EntityTarget(OVERWORLD, new UUID(0L, 2L)),
			OVERWORLD).isEmpty());
	}

	@Test
	void mismatchedPayloadOrDimensionCannotExposeStalePosition() throws ReflectiveOperationException {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		@NotNull Target originalTarget = new Target.EntityTarget(OVERWORLD, new UUID(0L, 2L));
		@NotNull MarkerView staleView = new MarkerView(marker(originalTarget));
		// Supply a completed frame so the negative controls cannot pass merely because the view is new.
		staleView.completeUpdate(new Vec3(4, 5, 6), new ScreenPos(30, 40, 1), 12);
		assertFalse(MarkerOverlayState.matchingPresentationPosition(staleView, originalTarget, OVERWORLD).orElseThrow().hasItemIcon());
		@NotNull Field stack = MarkerView.class.getDeclaredField("itemStack");
		stack.setAccessible(true);
		stack.set(staleView, new ItemStack(Items.STICK));
		@NotNull HudProperty label = new HudProperty(null, "Health", false, false);
		staleView.replacePresentationLabels(List.of(label));
		@NotNull @Unmodifiable List<@NotNull HudProperty> rows = staleView.getPresentationLabels();
		MarkerOverlayState.@NotNull MarkerPresentation sample = MarkerOverlayState
			.matchingPresentationPosition(staleView, originalTarget, OVERWORLD).orElseThrow();
		assertEquals(new WorldVector(4, 5, 6), sample.position());
		assertTrue(sample.hasItemIcon());

		assertTrue(MarkerOverlayState.matchingPresentationPosition(
			staleView,
			new Target.EntityTarget(OVERWORLD, new UUID(0L, 3L)),
			OVERWORLD).isEmpty());
		assertTrue(MarkerOverlayState.matchingPresentationPosition(
			staleView,
			originalTarget,
			NETHER).isEmpty());
		staleView.replacePayload(marker(originalTarget));
		assertTrue(MarkerOverlayState.matchingPresentationPosition(staleView, originalTarget, OVERWORLD).isEmpty());
		assertNull(staleView.getItemStack());
		assertTrue(staleView.getPresentationLabels().isEmpty());
		assertEquals(List.of(label), rows);
		assertEquals(new WorldVector(4, 5, 6), sample.position());
		assertTrue(sample.hasItemIcon(), "an already prepared sample is detached from subsequent view replacements");
	}

	private static ClientMarker marker(Target target) {
		var snapshot = new MarkerSnapshot(new MarkerId(1L), OWNER, target, "entity", "attention",
			new MarkerAnchor(1.0, 2.0, 3.0), 1L, 100L);
		return ClientMarker.withLocalDuration(snapshot, 0L, 1L, 100L);
	}
}
