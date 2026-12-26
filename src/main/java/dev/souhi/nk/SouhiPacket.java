package dev.souhi.nk;

import cn.nukkit.math.Vector2;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.DataPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Private Waterdog frames. Only the four proxy-to-server types enter Nukkit's decoder pool. */
public abstract class SouhiPacket extends PlatformPacket {
    static final int PERMISSIONS = 0x1f8;
    static final int TELEPORT = 0x1f9;
    static final int ACTION = 0x1fa;
    static final int CHANGE_WORLD = 0x1fb;
    static final int WORLD_READY = 0x1fc;
    static final int POSITION = 0x1fd;
    static final int RESYNC = 0x1fe;
    static final int RESULTS = 0x1ff;

    private final int type;

    private SouhiPacket(int type) {
        this.type = type;
    }

    @Override
    public final int packetId() {
        return type;
    }

    @Override
    public final void decode() {
        readBody();
        if (getOffset() != getCount()) {
            throw new IllegalArgumentException("Invalid Souhi payload length");
        }
    }

    abstract void readBody();

    @Override
    public void encode() {
        throw new UnsupportedOperationException("Cannot send a serverbound Souhi packet");
    }

    final long identifier() {
        long value = getUnsignedVarLong();
        if (value < 0) {
            throw new IllegalArgumentException("Invalid Souhi identifier");
        }
        return value;
    }

    final int bit() {
        int value = getByte();
        if (value > 1) {
            throw new IllegalArgumentException("Expected 0 or 1");
        }
        return value;
    }

    final float coordinate() {
        if (getCount() - getOffset() < Float.BYTES) {
            throw new IllegalArgumentException("Truncated Souhi coordinate");
        }
        float value = getLFloat();
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("Invalid Souhi coordinate");
        }
        return value;
    }

    final Vector3 vector() {
        return new Vector3(coordinate(), coordinate(), coordinate());
    }

    final Vector3 blockPosition() {
        return new Vector3(getVarInt(), getVarInt(), getVarInt());
    }

    public static final class Action extends SouhiPacket {
        static final int HOTBAR = 0;
        static final int ATTACK = 1;
        static final int INTERACT = 2;
        static final int USE = 3;
        static final int USE_BLOCK = 4;
        static final int RELEASE = 5;

        long id;
        long epoch;
        long target;
        int kind;
        int slot;
        int hand;
        int face;
        int prediction;
        int releaseType;
        Vector3 position;
        Vector3 click;
        Vector3 block;

        public Action() {
            super(ACTION);
        }

        @Override
        void readBody() {
            id = identifier();
            epoch = identifier();
            kind = (int) getUnsignedVarInt();
            if (id == 0) {
                throw new IllegalArgumentException("Missing Souhi action ID");
            }
            switch (kind) {
                case HOTBAR -> slot = getByte();
                case ATTACK, INTERACT -> {
                    target = getUnsignedVarLong();
                    slot = (byte) getByte();
                    hand = bit();
                    if (kind == INTERACT) {
                        click = vector();
                    }
                }
                case USE, USE_BLOCK, RELEASE -> {
                    slot = (int) getUnsignedVarInt();
                    hand = bit();
                    if (kind == RELEASE) {
                        releaseType = (int) getUnsignedVarInt();
                        position = vector();
                    } else if (kind == USE) {
                        position = vector();
                        click = vector();
                    } else {
                        block = blockPosition();
                        face = getVarInt();
                        click = vector();
                        position = vector();
                        prediction = bit();
                    }
                }
                default -> throw new IllegalArgumentException("Unknown Souhi action");
            }
        }
    }

    public static final class Teleport extends SouhiPacket {
        Vector3 position;
        float yaw;
        float pitch;
        boolean onGround;

        public Teleport() {
            super(TELEPORT);
        }

        @Override
        void readBody() {
            position = vector();
            yaw = coordinate();
            pitch = coordinate();
            onGround = bit() == 1;
        }
    }

    public static final class Ready extends SouhiPacket {
        long epoch;
        boolean acknowledged;

        public Ready() {
            super(WORLD_READY);
        }

        @Override
        void readBody() {
            epoch = identifier();
            acknowledged = bit() == 1;
        }
    }

    public static final class Resync extends SouhiPacket {
        static final int INVENTORY = 1;
        static final int ATTRIBUTES = 2;
        static final int STATE = 4;
        static final int BLOCKS = 8;
        static final int CHUNKS = 16;
        static final int PLAYER = INVENTORY | ATTRIBUTES | STATE;

        int flags;
        long epoch;
        List<Vector3> blocks;
        List<Vector2> chunks;

        public Resync() {
            super(RESYNC);
        }

        @Override
        void readBody() {
            flags = getByte();
            if (flags == 0 || (flags & ~(PLAYER | BLOCKS | CHUNKS)) != 0) {
                throw new IllegalArgumentException("Invalid Souhi resync flags");
            }
            epoch = identifier();
            int blockCount = count(BLOCKS, 16);
            blocks = new ArrayList<>(blockCount);
            for (int i = 0; i < blockCount; i++) {
                blocks.add(blockPosition());
            }
            int chunkCount = count(CHUNKS, 4);
            chunks = new ArrayList<>(chunkCount);
            for (int i = 0; i < chunkCount; i++) {
                chunks.add(new Vector2(getVarInt(), getVarInt()));
            }
        }

        private int count(int flag, int maximum) {
            long length = getUnsignedVarInt();
            if (length > maximum || (length != 0) != ((flags & flag) != 0)) {
                throw new IllegalArgumentException("Invalid Souhi resync count");
            }
            return (int) length;
        }
    }

    static SouhiPacket permissions(String uuid, List<String> grants) {
        return new Outbound(PERMISSIONS, packet -> {
            packet.putString(uuid);
            packet.putByte((byte) 1);
            packet.putUnsignedVarInt(grants.size());
            grants.forEach(packet::putString);
        });
    }

    static SouhiPacket world(long epoch, String name, int dimension, Vector3 pos, float yaw, float pitch) {
        return new Outbound(CHANGE_WORLD, packet -> {
            packet.putUnsignedVarLong(epoch);
            packet.putString(name);
            packet.putVarInt(dimension);
            packet.putVector3f((float) pos.x, (float) pos.y, (float) pos.z);
            packet.putLFloat(yaw);
            packet.putLFloat(pitch);
        });
    }

    static SouhiPacket ready(long epoch) {
        return new Outbound(WORLD_READY, packet -> {
            packet.putUnsignedVarLong(epoch);
            packet.putBoolean(true);
        });
    }

    static SouhiPacket position(long epoch, Vector3 pos) {
        return new Outbound(POSITION, packet -> {
            packet.putUnsignedVarLong(epoch);
            packet.putVector3f((float) pos.x, (float) pos.y, (float) pos.z);
        });
    }

    static SouhiPacket result(long id, long epoch, int status) {
        return new Outbound(RESULTS, packet -> {
            packet.putUnsignedVarInt(1);
            packet.putUnsignedVarLong(id);
            packet.putUnsignedVarLong(epoch);
            packet.putByte((byte) status);
        });
    }

    private static final class Outbound extends SouhiPacket {
        private final Consumer<DataPacket> writer;

        Outbound(int type, Consumer<DataPacket> writer) {
            super(type);
            this.writer = writer;
        }

        @Override
        void readBody() {
            throw new UnsupportedOperationException("Unexpected clientbound Souhi packet");
        }

        @Override
        public void encode() {
            reset();
            writer.accept(this);
        }
    }
}
