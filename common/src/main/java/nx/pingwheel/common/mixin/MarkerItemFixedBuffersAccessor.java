package nx.pingwheel.common.mixin;

import java.util.SequencedMap;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.UnmodifiableView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The caller's native material order; the marker never borrows its buffers. */
@NotNullByDefault
@Mixin(MultiBufferSource.BufferSource.class)
public interface MarkerItemFixedBuffersAccessor {

	@Accessor("fixedBuffers")
	@UnmodifiableView SequencedMap<RenderType, ByteBufferBuilder> pingforit$getFixedBuffers();
}
