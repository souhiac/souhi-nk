package dev.souhi.nk;

import cn.nukkit.Player;
import cn.nukkit.level.GlobalBlockPalette;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.DataPacket;
import cn.nukkit.network.protocol.InventoryTransactionPacket;
import cn.nukkit.network.protocol.LevelChunkPacket;
import cn.nukkit.network.protocol.NetworkChunkPublisherUpdatePacket;
import souhi.transport.nk.TransportInterface;
import souhi.transport.nk.TransportPacket;
import souhi.transport.nk.TransportPlayerSession;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/** Classic Nukkit has a byte-indexed pool. Reserve the full IDs on Transport only. */
abstract class PlatformPacket extends TransportPacket {
    static Optional<Runnable> install(Network network, List<Supplier<SouhiPacket>> factories) {
        TransportInterface transport = network.getInterfaces().stream()
                .filter(TransportInterface.class::isInstance)
                .map(TransportInterface.class::cast)
                .findFirst().orElseThrow(() -> new IllegalStateException("Missing Transport listener"));
        Map<Integer, Supplier<? extends TransportPacket>> types = new HashMap<>();
        for (Supplier<SouhiPacket> factory : factories) {
            types.put(factory.get().packetId(), factory);
        }
        return Optional.of(transport.registerPackets(types));
    }

    static boolean accepts(Player player) {
        return player.getNetworkSession() instanceof TransportPlayerSession;
    }

    static boolean isTerrain(DataPacket packet) {
        return packet instanceof NetworkChunkPublisherUpdatePacket || packet instanceof LevelChunkPacket;
    }

    static InventoryTransactionPacket transaction(Player player) {
        return new InventoryTransactionPacket();
    }

    static int blockRuntimeId(Player player, Vector3 pos) {
        int state = player.getLevel().getFullBlock(pos.getFloorX(), pos.getFloorY(), pos.getFloorZ());
        return GlobalBlockPalette.getOrCreateRuntimeId(state);
    }
}
