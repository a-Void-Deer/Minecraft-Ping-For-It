package nx.pingwheel.common.presentation.preview.client;

import net.minecraft.client.Minecraft;
import nx.pingwheel.common.diagnostics.Diagnostics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import nx.pingwheel.common.domain.EntityLocator;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.integration.externalblock.ResolvedBlockReadSource;
import nx.pingwheel.common.integration.sable.client.SableClientProvider;
import nx.pingwheel.common.mixin.ClientLevelPreviewAccessor;
import nx.pingwheel.common.presentation.minecraft.MinecraftBlockReadSources;

/** Tick-local view of the current client world. Consumers retain detached observations only. */
public record MinecraftPreviewReadContext(ClientLevel level, long tick) implements MinecraftPreviewFieldAccess.WorldContext {
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel PREDICTION_FAILURE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-preview-prediction", java.time.Duration.ofSeconds(10));
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel SOURCE_FAILURE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-preview-source", java.time.Duration.ofSeconds(10));
	public MinecraftPreviewReadContext {
		if (level == null || tick < 0) throw new IllegalArgumentException("preview world");
	}
	@Override public Object levelIdentity() { return level; }
	@Override public String dimensionId() { return level.dimension().location().toString(); }
	private boolean current() {
		Minecraft game = Minecraft.getInstance();
		return game != null && game.level == level && game.isSameThread();
	}
	@Override public Entity entity(EntityLocator locator) {
		if (!current()) return null;
		if (locator instanceof EntityLocator.RuntimeId runtime) {
			Entity entity = level.getEntity(runtime.value());
			return entity instanceof ExperienceOrb ? entity : null;
		}
		int scanned = 0;
		for (Entity entity : level.entitiesForRendering()) {
			if (++scanned > 4096) return null;
			if (entity.getUUID().equals(((EntityLocator.UUID) locator).value())) return entity;
		}
		return null;
	}
	@Override public BlockState blockState(Target.BlockTarget target) {
		if (!current() || !dimensionId().equals(target.dimensionId())) return null;
		BlockPos pos = new BlockPos(target.x(), target.y(), target.z());
		if (level.isOutsideBuildHeight(pos)) return null;
		var chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
		if (chunk == null) return null;
		try {
			if (!((Object) level instanceof ClientLevelPreviewAccessor access)) return null;
			BlockStatePredictionHandler handler = access.pingforit$predictionHandler();
			if (!((Object) handler instanceof PreviewPredictionView predictions)
				|| predictions.pingforit$hasPendingPrediction(pos)) return null;
		} catch (RuntimeException | LinkageError unavailable) {
			Diagnostics.client().atDetailed().rateLimited(PREDICTION_FAILURE).warn("presentation/preview-prediction", "unavailable", unavailable,
				() -> "Reading the client block prediction guard failed, so the block state is treated as unavailable; target=" + target);
			return null;
		}
		BlockState state = chunk.getBlockState(pos);
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(target.blockRegistryId()) ? state : null;
	}
	@Override public BlockEntity blockEntity(Target.BlockTarget target) {
		if (blockState(target) == null) return null;
		BlockEntity entity = level.getBlockEntity(new BlockPos(target.x(), target.y(), target.z()));
		return entity == null || entity.isRemoved() || entity.getLevel() != level ? null : entity;
	}
	/**
	 * Ordinary blocks keep the direct received-state route. A Sable external
	 * target resolves its provider source and is admitted only when the actual
	 * physical state still passes the same received-chunk, prediction and
	 * expected-registry checks.
	 */
	@Override public MinecraftPreviewFieldAccess.SafeBlockSource blockSource(Target target) {
		if (!current()) return null;
		if (target instanceof Target.BlockTarget block)
			return new MinecraftPreviewFieldAccess.SafeBlockSource(block, null);
		if (!(target instanceof Target.ExternalBlockTarget external)) return null;
		ResolvedBlockReadSource source;
		try { source = SableClientProvider.resolvePreviewReadSource(level, external).orElse(null); }
		catch (RuntimeException | LinkageError unavailable) {
			Diagnostics.client().atDetailed().rateLimited(SOURCE_FAILURE).warn("presentation/preview-source", "unavailable", unavailable,
				() -> "Resolving the client preview block source failed, so this external target has no preview source; target=" + external);
			source = null;
		}
		if (source == null || !MinecraftBlockReadSources.sameReadBinding(source.descriptor().target(), external)) return null;
		Target.BlockTarget physical = source.descriptor().blockTarget();
		if (!physical.dimensionId().equals(dimensionId()) || blockState(physical) == null) return null;
		return new MinecraftPreviewFieldAccess.SafeBlockSource(physical, source::containsMember);
	}
	@Override public String encodeName(Component name) { return Component.Serializer.toJson(name, level.registryAccess()); }
}
