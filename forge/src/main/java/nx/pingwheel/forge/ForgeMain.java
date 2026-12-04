package nx.pingwheel.forge;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.EventNetworkChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import nx.pingwheel.common.CommonServer;
import nx.pingwheel.common.network.MarkerCreateC2SPacket;
import nx.pingwheel.common.network.MarkerCreatedS2CPacket;
import nx.pingwheel.common.network.MarkerRejectedS2CPacket;
import nx.pingwheel.common.network.MarkerRemoveC2SPacket;
import nx.pingwheel.common.network.MarkerRemovedS2CPacket;
import nx.pingwheel.common.network.MarkerWinnerChangedS2CPacket;
import nx.pingwheel.common.network.PingLocationC2SPacket;
import nx.pingwheel.common.network.PingLocationS2CPacket;
import nx.pingwheel.common.network.RateLimitPolicyS2CPacket;
import nx.pingwheel.common.network.ServerConfigRequestC2SPacket;
import nx.pingwheel.common.network.ServerConfigSnapshotS2CPacket;
import nx.pingwheel.common.network.ServerConfigUpdateC2SPacket;
import nx.pingwheel.common.network.SyncDurationPolicyS2CPacket;
import nx.pingwheel.common.network.UpdateChannelC2SPacket;
import nx.pingwheel.common.resource.ResourceConstants;
import nx.pingwheel.forge.platform.PlatformNetworkServiceImpl;

import java.util.function.Function;

import static nx.pingwheel.common.Global.MOD_ID;

@Mod(MOD_ID)
public final class ForgeMain {

	private static final DeferredRegister<SoundEvent> SOUND_EVENTS =
		DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MOD_ID);

	static {
		SOUND_EVENTS.register("ping", () -> ResourceConstants.PING_SOUND_EVENT);
	}

	public static final EventNetworkChannel PING_LOCATION_CHANNEL_C2S =
		ChannelBuilder.named(PingLocationC2SPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel PING_LOCATION_CHANNEL_S2C =
		ChannelBuilder.named(PingLocationS2CPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel UPDATE_CHANNEL_C2S =
		ChannelBuilder.named(UpdateChannelC2SPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel MARKER_CREATE_CHANNEL_C2S =
		ChannelBuilder.named(MarkerCreateC2SPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel RATE_LIMIT_POLICY_CHANNEL_S2C =
		ChannelBuilder.named(RateLimitPolicyS2CPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel SYNC_DURATION_POLICY_CHANNEL_S2C =
		ChannelBuilder.named(SyncDurationPolicyS2CPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel SERVER_CONFIG_REQUEST_CHANNEL_C2S =
		ChannelBuilder.named(ServerConfigRequestC2SPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel SERVER_CONFIG_UPDATE_CHANNEL_C2S =
		ChannelBuilder.named(ServerConfigUpdateC2SPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel SERVER_CONFIG_SNAPSHOT_CHANNEL_S2C =
		ChannelBuilder.named(ServerConfigSnapshotS2CPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel MARKER_REMOVE_CHANNEL_C2S =
		ChannelBuilder.named(MarkerRemoveC2SPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel MARKER_CREATED_CHANNEL_S2C =
		ChannelBuilder.named(MarkerCreatedS2CPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel MARKER_REMOVED_CHANNEL_S2C =
		ChannelBuilder.named(MarkerRemovedS2CPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel MARKER_REJECTED_CHANNEL_S2C =
		ChannelBuilder.named(MarkerRejectedS2CPacket.PACKET_ID).optional().eventNetworkChannel();
	public static final EventNetworkChannel MARKER_WINNER_CHANGED_CHANNEL_S2C =
		ChannelBuilder.named(MarkerWinnerChangedS2CPacket.PACKET_ID).optional().eventNetworkChannel();

	public ForgeMain(FMLJavaModLoadingContext context) {
		SOUND_EVENTS.register(context.getModBusGroup());
		registerChannels();
		CommonServer.INSTANCE.onInit();

		if (FMLEnvironment.dist.isClient()) {
			// The bootstrap is the only client entrypoint referenced from this
			// universal mod class; it loads ForgeClient only on the client.
			ForgeClientBootstrap.register(context);
		}
	}

	private static void registerChannels() {
		PlatformNetworkServiceImpl.register(PingLocationC2SPacket.PACKET_ID, PING_LOCATION_CHANNEL_C2S);
		PlatformNetworkServiceImpl.register(PingLocationS2CPacket.PACKET_ID, PING_LOCATION_CHANNEL_S2C);
		PlatformNetworkServiceImpl.register(UpdateChannelC2SPacket.PACKET_ID, UPDATE_CHANNEL_C2S);
		PlatformNetworkServiceImpl.register(MarkerCreateC2SPacket.PACKET_ID, MARKER_CREATE_CHANNEL_C2S);
		PlatformNetworkServiceImpl.register(RateLimitPolicyS2CPacket.PACKET_ID, RATE_LIMIT_POLICY_CHANNEL_S2C);
		PlatformNetworkServiceImpl.register(SyncDurationPolicyS2CPacket.PACKET_ID, SYNC_DURATION_POLICY_CHANNEL_S2C);
		PlatformNetworkServiceImpl.register(ServerConfigRequestC2SPacket.PACKET_ID, SERVER_CONFIG_REQUEST_CHANNEL_C2S);
		PlatformNetworkServiceImpl.register(ServerConfigUpdateC2SPacket.PACKET_ID, SERVER_CONFIG_UPDATE_CHANNEL_C2S);
		PlatformNetworkServiceImpl.register(ServerConfigSnapshotS2CPacket.PACKET_ID, SERVER_CONFIG_SNAPSHOT_CHANNEL_S2C);
		PlatformNetworkServiceImpl.register(MarkerRemoveC2SPacket.PACKET_ID, MARKER_REMOVE_CHANNEL_C2S);
		PlatformNetworkServiceImpl.register(MarkerCreatedS2CPacket.PACKET_ID, MARKER_CREATED_CHANNEL_S2C);
		PlatformNetworkServiceImpl.register(MarkerRemovedS2CPacket.PACKET_ID, MARKER_REMOVED_CHANNEL_S2C);
		PlatformNetworkServiceImpl.register(MarkerRejectedS2CPacket.PACKET_ID, MARKER_REJECTED_CHANNEL_S2C);
		PlatformNetworkServiceImpl.register(MarkerWinnerChangedS2CPacket.PACKET_ID, MARKER_WINNER_CHANGED_CHANNEL_S2C);

		PlatformNetworkServiceImpl.seal();

		registerPacketHandler(PING_LOCATION_CHANNEL_C2S, PingLocationC2SPacket::readSafe,
			CommonServer.INSTANCE::onPingLocationPacket);
		registerPacketHandler(UPDATE_CHANNEL_C2S, UpdateChannelC2SPacket::readSafe,
			CommonServer.INSTANCE::onChannelUpdatePacket);
		registerPacketHandler(MARKER_CREATE_CHANNEL_C2S, MarkerCreateC2SPacket::readSafe,
			CommonServer.INSTANCE::onMarkerCreatePacket);
		registerPacketHandler(MARKER_REMOVE_CHANNEL_C2S, MarkerRemoveC2SPacket::readSafe,
			CommonServer.INSTANCE::onMarkerRemovePacket);
		registerPacketHandler(SERVER_CONFIG_REQUEST_CHANNEL_C2S, ServerConfigRequestC2SPacket::readSafe,
			CommonServer.INSTANCE::onServerConfigRequestPacket);
		registerPacketHandler(SERVER_CONFIG_UPDATE_CHANNEL_C2S, ServerConfigUpdateC2SPacket::readSafe,
			CommonServer.INSTANCE::onServerConfigUpdatePacket);
	}

	private static <T> void registerPacketHandler(
		EventNetworkChannel channel,
		Function<FriendlyByteBuf, T> packetReader,
		PacketHandler<T> packetHandler
	) {
		channel.addListener(event -> {
			var context = event.getSource();

			try {
				var payload = event.getPayload();
				var sender = context.getSender();

				if (payload != null && sender != null) {
					var packet = packetReader.apply(payload);
					context.enqueueWork(() -> {
						var server = sender.level().getServer();

						if (server != null) {
							packetHandler.handle(server, sender, packet);
						}
					});
				}
			} finally {
				context.setPacketHandled(true);
			}
		});
	}

	@FunctionalInterface
	private interface PacketHandler<T> {
		void handle(MinecraftServer server, ServerPlayer player, T packet);
	}
}
