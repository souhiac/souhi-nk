package dev.souhi.nk;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.event.server.DataPacketReceiveEvent;
import cn.nukkit.event.server.DataPacketSendEvent;
import cn.nukkit.network.protocol.InventoryTransactionPacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import cn.nukkit.permission.Permission;
import cn.nukkit.plugin.PluginBase;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

public final class SouhiPlugin extends PluginBase implements Listener {
    private static final List<Supplier<SouhiPacket>> INCOMING = List.of(
            SouhiPacket.Teleport::new, SouhiPacket.Action::new, SouhiPacket.Ready::new, SouhiPacket.Resync::new);

    private final Map<Player, BackendSession> sessions = new IdentityHashMap<>();
    private Optional<Runnable> unregister = Optional.empty();
    private List<String> permissions;
    private int ticks;

    @Override
    public void onEnable() {
        int protocol = ProtocolInfo.CURRENT_PROTOCOL;
        permissions = getDescription().getPermissions().stream().map(Permission::getName).toList();
        unregister = PlatformPacket.install(getServer().getNetwork(), INCOMING);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().scheduleRepeatingTask(this, this::tick, 1);
        getLogger().info("Registered Souhi-NK on Transport for Bedrock protocol " + protocol);
    }

    @Override
    public void onDisable() {
        unregister.ifPresent(Runnable::run);
        unregister = Optional.empty();
        sessions.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (PlatformPacket.accepts(player)) {
            BackendSession session = new BackendSession(player, permissions);
            sessions.put(player, session);
            session.tick(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onReceive(DataPacketReceiveEvent event) {
        if (!(event.getPacket() instanceof SouhiPacket || event.getPacket() instanceof InventoryTransactionPacket)) {
            return;
        }
        BackendSession session = sessions.get(event.getPlayer());
        if (session != null) {
            session.receive(event);
        } else if (event.getPacket() instanceof SouhiPacket) {
            event.setCancelled();
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSend(DataPacketSendEvent event) {
        // SetSpawnPosition is sent inside switchLevel, before the final coordinates are assigned.
        // The tick normally announces the change. Also check before sending destination terrain.
        if (!PlatformPacket.isTerrain(event.getPacket()) || !getServer().isPrimaryThread()) {
            return;
        }
        BackendSession session = sessions.get(event.getPlayer());
        if (session != null) {
            session.checkWorld();
        }
    }

    private void tick() {
        boolean permissions = ++ticks % 10 == 0;
        // A timeout may synchronously fire PlayerQuitEvent and remove the current session.
        for (BackendSession session : List.copyOf(sessions.values())) {
            session.tick(permissions);
        }
    }
}
