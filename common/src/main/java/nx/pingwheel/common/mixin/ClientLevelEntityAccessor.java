package nx.pingwheel.common.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.LevelEntityGetter;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes the client world's native entity index for render-time UUID lookups. */
@NotNullByDefault
@Mixin(ClientLevel.class)
public interface ClientLevelEntityAccessor {
	@Invoker("getEntities")
	LevelEntityGetter<Entity> pingforit$getEntities();
}
