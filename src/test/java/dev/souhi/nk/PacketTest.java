package dev.souhi.nk;

import cn.nukkit.math.Vector2;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.LevelChunkPacket;
import cn.nukkit.network.protocol.NetworkChunkPublisherUpdatePacket;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;

public final class PacketTest {
    private static final HexFormat HEX = HexFormat.of();
    private static final String VECTOR_123 = "0000803f0000004000004040";
    private static final String VECTOR_456 = "000080400000a0400000c040";

    private PacketTest() {
    }

    public static void main(String[] args) {
        if (!PlatformPacket.isTerrain(new NetworkChunkPublisherUpdatePacket())
                || !PlatformPacket.isTerrain(new LevelChunkPacket())
                || PlatformPacket.isTerrain(new SouhiPacket.Ready())) {
            throw new AssertionError("World checks must precede both publisher and direct terrain packets");
        }
        decodeActions();
        decodeSynchronization();
        rejectMalformedPackets();
        encodePackets();
    }

    private static void decodeActions() {
        // Full wire frames from SouhiPNX's PacketCodecRegistryTest.
        SouhiPacket.Action hotbar = decodeAction(0, "fa03ac02010003");
        check(hotbar.slot == 3, "hotbar slot");

        SouhiPacket.Action attack = decodeAction(1, "fa03ac020101100300");
        check(attack.target == 16 && attack.slot == 3 && attack.hand == 0, "attack fields");

        SouhiPacket.Action entity = decodeAction(2, "fa03ac020102100300" + VECTOR_123);
        check(entity.target == 16 && entity.slot == 3 && entity.hand == 0, "entity interaction fields");
        checkVector(entity.click, 1, 2, 3, "entity interaction click");

        SouhiPacket.Action use = decodeAction(3, "fa03ac0201030300" + VECTOR_123 + VECTOR_456);
        check(use.slot == 3 && use.hand == 0, "item use fields");
        checkVector(use.position, 1, 2, 3, "item use position");
        checkVector(use.click, 4, 5, 6, "item use click");

        SouhiPacket.Action offhand = decodeAction(3, "fa03ac0201030301" + VECTOR_123 + VECTOR_456);
        check(offhand.slot == 3 && offhand.hand == 1, "offhand item use fields");
        checkVector(offhand.position, 1, 2, 3, "offhand item use position");
        checkVector(offhand.click, 4, 5, 6, "offhand item use click");

        SouhiPacket.Action block = decodeAction(4, "fa03ac020104030005100004" + VECTOR_123 + VECTOR_456 + "01");
        check(block.slot == 3 && block.hand == 0 && block.face == 2 && block.prediction == 1, "block interaction fields");
        checkVector(block.block, -3, 8, 0, "block interaction block");
        checkVector(block.click, 1, 2, 3, "block interaction click");
        checkVector(block.position, 4, 5, 6, "block interaction position");

        SouhiPacket.Action release = decodeAction(5, "fa03ac020105030000" + VECTOR_123);
        check(release.slot == 3 && release.hand == 0 && release.releaseType == 0, "item release fields");
    }

    private static void decodeSynchronization() {
        SouhiPacket.Teleport teleport = decodeFixture(SouhiPacket.Teleport::new, "f903" + "00".repeat(20) + "01");
        checkVector(teleport.position, 0, 0, 0, "teleport position");
        check(teleport.yaw == 0 && teleport.pitch == 0 && teleport.onGround, "teleport rotation and ground state");

        SouhiPacket.Teleport rotated = decodeFixture(
                SouhiPacket.Teleport::new, "f903" + VECTOR_123 + "000080400000a04000");
        checkVector(rotated.position, 1, 2, 3, "second teleport position");
        check(rotated.yaw == 4 && rotated.pitch == 5 && !rotated.onGround, "second teleport rotation and ground state");

        SouhiPacket.Ready ready = decodeFixture(SouhiPacket.Ready::new, "fc030100");
        check(ready.epoch == 1 && !ready.acknowledged, "world ready request");

        SouhiPacket.Resync state = decodeFixture(SouhiPacket.Resync::new, "fe0305000000");
        check(state.flags == 5 && state.epoch == 0 && state.blocks.isEmpty() && state.chunks.isEmpty(), "state resync");

        SouhiPacket.Resync area = decodeFixture(SouhiPacket.Resync::new, "fe0318070101100401030a");
        check(area.flags == 24 && area.epoch == 7, "area resync flags and epoch");
        check(area.blocks.size() == 1 && area.chunks.size() == 1, "area resync counts");
        checkVector(area.blocks.getFirst(), -1, 8, 2, "area resync block");
        Vector2 chunk = area.chunks.getFirst();
        check(chunk.getX() == -2 && chunk.getY() == 5, "area resync chunk");
    }

    private static void rejectMalformedPackets() {
        reject(SouhiPacket.Action::new, payload("fa03ac020106"), "unknown action");
        reject(SouhiPacket.Resync::new, payload("fe0300000000"), "empty resync flags");
        reject(SouhiPacket.Resync::new, payload("fe0320000000"), "unknown resync flag");
        reject(SouhiPacket.Resync::new, payload("fe0308000000"), "block flag without blocks");
        reject(SouhiPacket.Resync::new, payload("fe0310000000"), "chunk flag without chunks");
        reject(SouhiPacket.Resync::new, payload("fe0301000100000000"), "blocks without a block flag");
        reject(SouhiPacket.Resync::new, payload("fe03010000010000"), "chunks without a chunk flag");
        reject(SouhiPacket.Resync::new, payload("fe03080011" + "000000".repeat(17) + "00"), "too many blocks");
        reject(SouhiPacket.Resync::new, payload("fe0310000005" + "0000".repeat(5)), "too many chunks");
    }

    private static void encodePackets() {
        checkWire(SouhiPacket.permissions("u", List.of()), "f80301750100");
        checkWire(SouhiPacket.permissions("u", List.of("a.b", "c.d")), "f8030175010203612e6203632e64");
        checkWire(SouhiPacket.world(1, "w", 0, new Vector3(), 0, 0), "fb0301017700" + "00".repeat(20));
        checkWire(SouhiPacket.ready(1), "fc030101");
        checkWire(SouhiPacket.position(1, new Vector3()), "fd0301" + "00".repeat(12));
        checkWire(SouhiPacket.result(1, 0, 0), "ff0301010000");
    }

    private static SouhiPacket.Action decodeAction(int kind, String frame) {
        SouhiPacket.Action action = decodeFixture(SouhiPacket.Action::new, frame);
        check(action.id == 300 && action.epoch == 1 && action.kind == kind, "action header " + frame);
        return action;
    }

    private static <T extends SouhiPacket> T decodeFixture(Supplier<T> factory, String frame) {
        byte[] wire = HEX.parseHex(frame);
        byte[] payload = Arrays.copyOfRange(wire, 2, wire.length);
        T packet = factory.get();
        int id = (wire[0] & 0x7f) | ((wire[1] & 0x7f) << 7);
        check(packet.packetId() == id, "decoder ID for " + frame);

        packet.setBuffer(payload);
        packet.decode();

        for (int length = 0; length < payload.length; length++) {
            reject(factory, Arrays.copyOf(payload, length), "truncated " + frame + " at " + length);
        }
        reject(factory, Arrays.copyOf(payload, payload.length + 1), "extra byte in " + frame);
        return packet;
    }

    private static byte[] payload(String frame) {
        byte[] wire = HEX.parseHex(frame);
        return Arrays.copyOfRange(wire, 2, wire.length);
    }

    private static void reject(Supplier<? extends SouhiPacket> factory, byte[] payload, String description) {
        SouhiPacket packet = factory.get();
        packet.setBuffer(payload);
        try {
            packet.decode();
        } catch (RuntimeException expected) {
            return;
        }
        throw new AssertionError("Decoded " + description);
    }

    private static void checkWire(SouhiPacket packet, String expected) {
        packet.encode();
        String actual = HEX.formatHex(packet.getBuffer());
        check(actual.equals(expected), "encoded " + actual + " instead of " + expected);
    }

    private static void checkVector(Vector3 vector, double x, double y, double z, String description) {
        check(vector != null && vector.getX() == x && vector.getY() == y && vector.getZ() == z, description);
    }

    private static void check(boolean passed, String description) {
        if (!passed) {
            throw new AssertionError(description);
        }
    }
}
