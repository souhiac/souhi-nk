package dev.souhi.nk;

import cn.nukkit.Player;
import cn.nukkit.level.Level;
import cn.nukkit.math.BlockFace;
import cn.nukkit.math.Vector2;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.protocol.UpdateBlockPacket;
import dev.souhi.nk.SouhiPacket.Resync;

import java.util.LinkedHashSet;
import java.util.Set;

final class StateSync {
    private StateSync() {
    }

    static void refresh(Player player, int flags) {
        if ((flags & Resync.INVENTORY) != 0) {
            player.sendAllInventories();
            player.getInventory().sendHeldItem(player);
        }
        if ((flags & Resync.ATTRIBUTES) != 0) {
            player.sendAttributes();
            player.sendExperience();
            player.sendExperienceLevel();
        }
        if ((flags & Resync.STATE) != 0) {
            player.sendData(player);
            player.sendSettings();
        }
    }

    static void refreshTerrain(Player player, Resync request) {
        Level level = player.getLevel();
        if (!request.blocks.isEmpty()) {
            Set<Vector3> blocks = new LinkedHashSet<>();
            for (Vector3 block : request.blocks) {
                if (visible(player, block)) {
                    blocks.add(block);
                    for (BlockFace face : BlockFace.values()) {
                        Vector3 adjacent = block.getSide(face);
                        if (visible(player, adjacent)) {
                            blocks.add(adjacent);
                        }
                    }
                }
            }
            if (!blocks.isEmpty()) {
                level.sendBlocks(new Player[]{player}, blocks.toArray(Vector3[]::new), UpdateBlockPacket.FLAG_ALL);
            }
        }
        for (Vector2 chunk : request.chunks) {
            int x = chunk.getFloorX();
            int z = chunk.getFloorY();
            if (level != player.getLevel()) {
                return;
            }
            if (Math.abs((long) x - (player.getFloorX() >> 4)) > 4
                    || Math.abs((long) z - (player.getFloorZ() >> 4)) > 4) {
                continue;
            }
            if (watching(player, x, z)) {
                level.requestChunk(x, z, player);
            }
        }
    }

    static boolean visible(Player player, Vector3 pos) {
        Level level = player.getLevel();
        int y = pos.getFloorY();
        return y >= level.getMinBlockY() && y <= level.getMaxBlockY() && player.distanceSquared(pos) <= 64 * 64
                && watching(player, pos.getFloorX() >> 4, pos.getFloorZ() >> 4);
    }

    private static boolean watching(Player player, int x, int z) {
        return Boolean.TRUE.equals(player.usedChunks.get(Level.chunkHash(x, z)))
                && player.getLevel().getChunkIfLoaded(x, z) != null;
    }
}
