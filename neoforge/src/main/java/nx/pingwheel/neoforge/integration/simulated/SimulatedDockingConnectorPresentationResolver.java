package nx.pingwheel.neoforge.integration.simulated;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import java.time.Duration;
import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import nx.pingwheel.common.client.outline.BlockPresentationContext;
import nx.pingwheel.common.client.outline.BlockPresentationRelation;
import nx.pingwheel.common.client.outline.BlockPresentationResolution;
import nx.pingwheel.common.client.outline.BlockPresentationResolver;
import nx.pingwheel.common.client.outline.BlockPresentationResolverRegistry;
import nx.pingwheel.common.client.outline.BlockRenderSubject;

/**
 * Presents Simulated's invisible paired docking connector through its owner.
 *
 * <p>The optional integration has no Simulated class dependency. Registry
 * entries are looked up only while resolving a claimed source, after the
 * loader has confirmed that Simulated is present.</p>
 */
public final class SimulatedDockingConnectorPresentationResolver implements BlockPresentationResolver {
	private static final DiagnosticChannel BLOCK_LOOKUP = DiagnosticChannel.interval("simulated-block-lookup", Duration.ofSeconds(10));
	private static final DiagnosticChannel ENTITY_LOOKUP = DiagnosticChannel.interval("simulated-block-entity-lookup", Duration.ofSeconds(10));
	public static final String RESOLVER_ID = "pingforit:simulated_docking_connector_presentation";
	private static final ResourceLocation PAIRED_BLOCK_ID =
		ResourceLocation.parse("simulated:paired_docking_connector");
	private static final ResourceLocation OWNER_BLOCK_ID =
		ResourceLocation.parse("simulated:docking_connector");
	private static final ResourceLocation OWNER_BLOCK_ENTITY_ID =
		ResourceLocation.parse("simulated:docking_connector");

	private static @Nullable BlockPresentationResolverRegistry.Registration registration;
	private final @Nullable RegistryEntries injectedEntries;

	public SimulatedDockingConnectorPresentationResolver() {
		injectedEntries = null;
	}

	/**
	 * Test-only seam for registered vanilla stand-ins. Production registration
	 * uses the no-argument constructor and the optional registry lookups below.
	 */
	SimulatedDockingConnectorPresentationResolver(
		Block pairedBlock,
		Block ownerBlock,
		BlockEntityType<?> ownerBlockEntityType
	) {
		this.injectedEntries = new RegistryEntries(
			pairedBlock,
			registeredBlockId(pairedBlock),
			ownerBlock,
			registeredBlockId(ownerBlock),
			ownerBlockEntityType,
			registeredBlockEntityId(ownerBlockEntityType));
	}

	/**
	 * Called reflectively after NeoForge has confirmed that Simulated is loaded.
	 * The stateless resolver retains this registration for the process lifetime.
	 */
	public static synchronized void register() {
		if (registration != null) {
			return;
		}

		registration = BlockPresentationResolverRegistry.INSTANCE.register(
			new SimulatedDockingConnectorPresentationResolver());
	}

	/** Closes this resolver's retained common-registry registration. */
	public static synchronized void close() {
		if (registration != null) {
			registration.close();
			registration = null;
		}
	}

	/** Reflection-only lifecycle probe used by loader diagnostics. */
	public static synchronized String registrationState() {
		if (registration == null) {
			return "not-registered";
		}
		return registration.accepted() ? "registered" : "rejected";
	}

	@Override
	public String id() {
		return RESOLVER_ID;
	}

	@Override
	public boolean supportsExternalScope() {
		return true;
	}

	@Override
	public BlockPresentationResolution resolve(BlockPresentationContext context) {
		@Nullable RegistryEntries entries = injectedEntries == null ? lookupEntries() : injectedEntries;
		@Nullable BlockState pairedState = context.sourceState();
		if (pairedState == null || entries == null
			|| pairedState.getBlock() != entries.pairedBlock()
			|| !entries.pairedBlockId().equals(BuiltInRegistries.BLOCK.getKey(pairedState.getBlock()))) {
			return BlockPresentationResolution.UNHANDLED;
		}

		if (!pairedState.hasProperty(BlockStateProperties.FACING)) {
			return BlockPresentationResolution.handled(List.of());
		}

		Direction towardOwner = pairedState.getValue(BlockStateProperties.FACING);
		BlockPos pairedPos = context.sourcePos();
		BlockPos ownerPos = pairedPos.relative(towardOwner);
		BlockState ownerState = context.world().getBlockState(ownerPos);
		if (ownerState == null || entries.ownerBlock() == null || entries.ownerBlockEntityType() == null
			|| ownerState.getBlock() != entries.ownerBlock()
			|| !entries.ownerBlockId().equals(BuiltInRegistries.BLOCK.getKey(ownerState.getBlock()))
			|| !ownerState.hasProperty(BlockStateProperties.FACING)
			|| ownerState.getValue(BlockStateProperties.FACING) != towardOwner.getOpposite()
			|| !ownerState.hasProperty(BlockStateProperties.POWERED)
			|| !ownerState.getValue(BlockStateProperties.POWERED)) {
			return BlockPresentationResolution.handled(List.of());
		}

		BlockEntity ownerBlockEntity = context.world().getBlockEntity(ownerPos);
		if (ownerBlockEntity == null || ownerBlockEntity.getType() != entries.ownerBlockEntityType()
			|| !entries.ownerBlockEntityId().equals(
				BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(ownerBlockEntity.getType()))) {
			return BlockPresentationResolution.handled(List.of());
		}

		return BlockPresentationResolution.handled(new BlockRenderSubject(
			"owner",
			ownerPos,
			ownerState,
			entries.ownerBlockId().toString(),
			"entity_block",
			BlockPresentationRelation.PROXY_TO_OWNER));
	}

	private static @Nullable RegistryEntries lookupEntries() {
		@Nullable Block pairedBlock = lookupBlock(PAIRED_BLOCK_ID);
		if (pairedBlock == null) {
			return null;
		}

		return new RegistryEntries(
			pairedBlock,
			PAIRED_BLOCK_ID,
			lookupBlock(OWNER_BLOCK_ID),
			OWNER_BLOCK_ID,
			lookupBlockEntityType(OWNER_BLOCK_ENTITY_ID),
			OWNER_BLOCK_ENTITY_ID);
	}

	private static ResourceLocation registeredBlockId(Block block) {
		return Objects.requireNonNull(BuiltInRegistries.BLOCK.getKey(block), "paired/owner block registry id");
	}

	private static ResourceLocation registeredBlockEntityId(BlockEntityType<?> blockEntityType) {
		return Objects.requireNonNull(
			BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntityType), "block entity registry id");
	}

	private record RegistryEntries(
		Block pairedBlock,
		ResourceLocation pairedBlockId,
		@Nullable Block ownerBlock,
		ResourceLocation ownerBlockId,
		@Nullable BlockEntityType<?> ownerBlockEntityType,
		ResourceLocation ownerBlockEntityId
	) {}

	private static @Nullable Block lookupBlock(ResourceLocation id) {
		return lookupEntry("simulated-block-lookup", id, () -> BuiltInRegistries.BLOCK.getOptional(id));
	}

	private static @Nullable BlockEntityType<?> lookupBlockEntityType(ResourceLocation id) {
		return lookupEntry("simulated-block-entity-lookup", id, () -> BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(id));
	}

	static <T> @Nullable T lookupEntry(String operation, ResourceLocation id, Supplier<Optional<T>> lookup) {
		try {
			return lookup.get().orElse(null);
		} catch (Exception | LinkageError | AssertionError failure) {
			boolean entityLookup = operation.equals("simulated-block-entity-lookup");
			Diagnostics.client().atNormal().rateLimited(entityLookup ? ENTITY_LOOKUP : BLOCK_LOOKUP)
				.report(org.apache.logging.log4j.Level.WARN, operation, "resolver-lookup-unavailable",
					entityLookup ? "The Simulated connector resolver could not look up the block entity type needed to verify the owner."
						: "A block registry lookup failed, so the Simulated resolver could not verify the docking connector pair.",
					() -> "resolver=" + RESOLVER_ID + " id=" + id, failure);
			return null;
		}
	}
}
