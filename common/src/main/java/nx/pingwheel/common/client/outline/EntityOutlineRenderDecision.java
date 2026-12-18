package nx.pingwheel.common.client.outline;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import nx.pingwheel.common.domain.EntityLocator;
import nx.pingwheel.common.interaction.MinecraftEntityTargetAdapter;

/** Entity-outline redirect decisions, independent of the mixin runtime. */
public final class EntityOutlineRenderDecision {

	private EntityOutlineRenderDecision() {}

	public static boolean shouldAppearGlowing(Minecraft minecraft, Entity entity) {
		if (minecraft.shouldEntityAppearGlowing(entity)) return true;

		EntityLocator locator = MinecraftEntityTargetAdapter.locatorFor(entity);
		boolean pingOutline = EntityOutlineState.INSTANCE.shouldOutline(locator);
		boolean claimed = pingOutline && EntityOutlineSourceRegistry.INSTANCE.handlesAny(entity, locator);
		boolean requestSucceeded = EntityOutlineFrameState.INSTANCE.requestSucceeded();
		boolean selected = shouldShowPingOutline(pingOutline, requestSucceeded, claimed);
		if (pingOutline) {
			EntityOutlineDiagnostics.INSTANCE.ordinaryGate(locator, requestSucceeded, claimed, selected);
		}
		return selected;
	}

	public static int teamColor(Entity entity) {
		EntityLocator locator = MinecraftEntityTargetAdapter.locatorFor(entity);
		int color = EntityOutlineState.INSTANCE.colorFor(locator);
		if (color == 0) return entity.getTeamColor();
		EntityOutlineDiagnostics.INSTANCE.ordinaryColor(locator, color);
		return color;
	}

	/**
	 * Returns whether the ordinary ping outline should remain in the vanilla
	 * entity pass. A registered source may suppress that ping route only after
	 * the outline-effect request succeeded and the source claims the entity.
	 */
	public static boolean shouldShowPingOutline(
		boolean pingOutline,
		boolean requestSucceeded,
		boolean sourceHandlesEntity
	) {
		return pingOutline && !(requestSucceeded && sourceHandlesEntity);
	}
}
