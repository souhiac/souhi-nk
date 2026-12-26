package dev.souhi.nk;

import cn.nukkit.Player;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.DataPacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import souhi.transport.nk.TransportPlayerSession;

import java.util.function.Supplier;

final class Platform {
    private Platform() {
    }

    static boolean accepts(Player player) {
        return player.protocol == ProtocolInfo.CURRENT_PROTOCOL
                && player.getNetworkSession() instanceof TransportPlayerSession;
    }

    static void register(Network network, Supplier<SouhiPacket> factory) {
        SouhiPacket packet = factory.get();
        network.registerPacketNew(ProtocolInfo.CURRENT_PROTOCOL, packet.packetId(), packet.getClass());
    }

    static void prepare(Player player, DataPacket packet) {
        packet.protocol = player.protocol;
        packet.gameVersion = player.getGameVersion();
    }
}
