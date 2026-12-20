package nx.pingwheel.common;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import nx.pingwheel.common.config.ServerConfig;
import nx.pingwheel.common.core.ServerCore;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.integration.ModContext;
import nx.pingwheel.common.network.InventoryC2SPacket;
import nx.pingwheel.common.network.InventoryMonitorSubscribeC2SPacket;
import nx.pingwheel.common.network.PresentationC2SPacket;
import nx.pingwheel.common.network.PresentationPreviewC2SPacket;
import nx.pingwheel.common.network.ServerConfigRequestC2SPacket;
import nx.pingwheel.common.network.ServerConfigUpdateC2SPacket;
import nx.pingwheel.common.network.ServerPresentationPolicyC2SPacket;
import nx.pingwheel.common.network.UpdateChannelC2SPacket;
import nx.pingwheel.common.platform.IPlatformServerEventService;

import static nx.pingwheel.common.Global.MOD_ID;
import static nx.pingwheel.common.Global.MOD_VERSION;

public class CommonServer {

	public static final CommonServer INSTANCE = new CommonServer();
	private CommonServer() {}

	private boolean serverEventsRegistered;

	public void onInit() {
		Diagnostics.server().atDetailed().info(
			() -> "The server is initializing PingForIt (mod_id=" + MOD_ID + ", mod_version=" + MOD_VERSION + ").");

		ServerConfig.HANDLER.load();

		ModContext.indexMods();
		ServerCore.init();

		if (!serverEventsRegistered) {
			serverEventsRegistered = true;
			ServerCore.initMarkers();
			IPlatformServerEventService.INSTANCE.registerPlayerLogoutEvent(this::onPlayerDisconnect);
			IPlatformServerEventService.INSTANCE.registerServerTickEvent(this::onServerTick);
		}
	}

	public void onChannelUpdatePacket(MinecraftServer server, ServerPlayer player, UpdateChannelC2SPacket packet) {
		ServerCore.onChannelUpdate(player, packet);
	}

	public void onPresentationPacket(MinecraftServer server, ServerPlayer player, PresentationC2SPacket packet) {
		ServerCore.onPresentationPacket(server, player, packet);
	}
	public void onPresentationPreview(MinecraftServer server, ServerPlayer player, PresentationPreviewC2SPacket packet) {
		ServerCore.onPresentationPreview(server, player, packet);
	}
	public void onServerStopped(MinecraftServer server) {
		// Marker authority is released first: committed markers still own live
		// inventory sidecars and external provider references at this point.
		// The remaining presentation lifetimes keep their existing teardown order.
		ServerCore.stopped(server);
		nx.pingwheel.common.presentation.inventory.minecraft.InventoryServer.stopped(server);
		nx.pingwheel.common.presentation.minecraft.PresentationServer.stopped(server);
		nx.pingwheel.common.presentation.minecraft.BudgetDelayMonitoring.stopped(server);
	}

	public void onInventoryPacket(MinecraftServer server, ServerPlayer player, InventoryC2SPacket packet) {
		ServerCore.onInventoryPacket(server, player, packet);
	}

	public void onInventoryMonitorSubscribe(MinecraftServer server, ServerPlayer player, InventoryMonitorSubscribeC2SPacket packet) {
		ServerCore.onInventoryMonitorSubscribe(server, player, packet);
	}

	public void onServerConfigRequestPacket(MinecraftServer server, ServerPlayer player, ServerConfigRequestC2SPacket packet) {
		ServerCore.onServerConfigRequest(server, player, packet);
	}

	public void onServerConfigUpdatePacket(MinecraftServer server, ServerPlayer player, ServerConfigUpdateC2SPacket packet) {
		ServerCore.onServerConfigUpdate(server, player, packet);
	}

	public void onServerPresentationPolicyPacket(MinecraftServer server, ServerPlayer player, ServerPresentationPolicyC2SPacket packet) {
		ServerCore.onServerPresentationPolicy(server, player, packet);
	}

	public void onServerTick(MinecraftServer server) {
		ServerCore.onServerTick(server);
	}

	public void onPlayerDisconnect(ServerPlayer player) {
		ServerCore.onPlayerDisconnect(player);
	}
}
