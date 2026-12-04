package nx.pingwheel.forge.platform;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.EventNetworkChannel;
import net.minecraftforge.network.PacketDistributor;
import nx.pingwheel.common.network.IPacket;
import nx.pingwheel.common.platform.IPlatformNetworkService;

import java.util.HashMap;
import java.util.Map;

public class PlatformNetworkServiceImpl implements IPlatformNetworkService {

	private static final Map<Identifier, EventNetworkChannel> CHANNEL_MAP = new HashMap<>();
	private static volatile Map<Identifier, EventNetworkChannel> sealedChannels;

	/** Registers one channel during mod construction; rejects writes after {@link #seal()}. */
	public static void register(Identifier id, EventNetworkChannel channel) {
		if (sealedChannels != null) {
			throw new IllegalStateException("Forge network channels are already sealed");
		}

		CHANNEL_MAP.put(id, channel);
	}

	/** Publishes the immutable channel snapshot once all 14 channels are registered. */
	public static void seal() {
		if (sealedChannels == null) {
			sealedChannels = Map.copyOf(CHANNEL_MAP);
		}
	}

	/** Read-only lookup; null until sealed or for an unknown packet id. */
	static EventNetworkChannel channel(Identifier id) {
		var channels = sealedChannels;

		return channels == null ? null : channels.get(id);
	}

	@Override
	public void sendToClient(IPacket packet, ServerPlayer player) {
		EventNetworkChannel channel = channel(packet.getId());

		if (channel == null || !channel.isRemotePresent(player.connection.getConnection())) {
			return;
		}

		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		packet.write(buffer);
		channel.send(buffer, PacketDistributor.PLAYER.with(player));
	}
}
