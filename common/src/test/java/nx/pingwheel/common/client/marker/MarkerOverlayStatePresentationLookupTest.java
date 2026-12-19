package nx.pingwheel.common.client.marker;

import java.util.List;
import java.util.UUID;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.interaction.cancel.WorldVector;
import nx.pingwheel.common.marker.MarkerAnchor;
import nx.pingwheel.common.marker.MarkerSnapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
		Target originalTarget = new Target.EntityTarget(OVERWORLD, new UUID(0L, 2L));
		MarkerView staleView = new MarkerView(marker(originalTarget));
		// Supply a completed frame so the negative controls cannot pass merely because the view is new.
		var completed = MarkerView.class.getDeclaredField("hasPresentationPosition");
		completed.setAccessible(true);
		completed.setBoolean(staleView, true);
		assertFalse(MarkerOverlayState.matchingPresentationPosition(staleView, originalTarget, OVERWORLD).orElseThrow().hasItemIcon());
		var stack = MarkerView.class.getDeclaredField("itemStack");
		stack.setAccessible(true);
		stack.set(staleView, new ItemStack(Items.STICK));
		staleView.replacePresentationLabels(List.of("Health", "Speed"));
		var sample = MarkerOverlayState.matchingPresentationPosition(staleView, originalTarget, OVERWORLD).orElseThrow();
		assertEquals(new WorldVector(1, 2, 3), sample.position());
		assertTrue(sample.hasItemIcon());
		assertEquals(2, sample.propertyCandidates());
		assertEquals(staleView.getPingColor(), sample.markerArgb());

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
		assertTrue(staleView.getPresentationLabels().isEmpty());
		assertEquals(2, sample.propertyCandidates(), "the count belongs to the completed frame");
		assertTrue(sample.hasItemIcon(), "an already prepared sample is detached from subsequent view replacements");
	}

	private static ClientMarker marker(Target target) {
		var snapshot = new MarkerSnapshot(new MarkerId(1L), OWNER, target, "entity", "attention",
			new MarkerAnchor(1.0, 2.0, 3.0), 1L, 100L);
		return ClientMarker.withLocalDuration(snapshot, 0L, 1L, 100L);
	}
}
