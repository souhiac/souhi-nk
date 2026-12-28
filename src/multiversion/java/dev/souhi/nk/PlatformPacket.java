package dev.souhi.nk;

import cn.nukkit.Player;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.DataPacket;
import cn.nukkit.network.protocol.InventoryTransactionPacket;
import cn.nukkit.network.protocol.LevelChunkPacket;
import cn.nukkit.network.protocol.NetworkChunkPublisherUpdatePacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import cn.nukkit.network.protocol.SubChunkPacket;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Lumi and MOT register full integer IDs for a specific client protocol. */
abstract class PlatformPacket extends DataPacket {
    PlatformPacket() {
        protocol = ProtocolInfo.CURRENT_PROTOCOL;
    }

    @Override
    public final byte pid() {
        throw new UnsupportedOperationException("Souhi packets require full Bedrock packet IDs");
    }

    static Optional<Runnable> install(Network network, List<Supplier<SouhiPacket>> factories) {
        int protocol = ProtocolInfo.CURRENT_PROTOCOL;
        for (int id = SouhiPacket.PERMISSIONS; id <= SouhiPacket.RESULTS; id++) {
            if (network.getPacket(id, protocol) != null) {
                throw new IllegalStateException("Bedrock packet ID already in use: " + id);
            }
        }
        for (Supplier<SouhiPacket> factory : factories) {
            Platform.register(network, factory);
            SouhiPacket expected = factory.get();
            DataPacket actual = network.getPacket(expected.packetId(), protocol);
            if (!expected.getClass().isInstance(actual) || actual.packetId() != expected.packetId()) {
                throw new IllegalStateException("Packet registration failed for " + expected.packetId());
            }
        }
        // These registries have no symmetric public unregister operation.
        return Optional.empty();
    }

    static boolean accepts(Player player) {
        return Platform.accepts(player);
    }

    static boolean isTerrain(DataPacket packet) {
        return packet instanceof NetworkChunkPublisherUpdatePacket
                || packet instanceof LevelChunkPacket || packet instanceof SubChunkPacket;
    }

    static InventoryTransactionPacket transaction(Player player) {
        InventoryTransactionPacket packet = new InventoryTransactionPacket();
        Platform.prepare(player, packet);
        return packet;
    }

    static int blockRuntimeId(Player player, Vector3 pos) {
        return player.getLevel().getBlockRuntimeId(player.protocol,
                pos.getFloorX(), pos.getFloorY(), pos.getFloorZ(), 0);
    }
}
