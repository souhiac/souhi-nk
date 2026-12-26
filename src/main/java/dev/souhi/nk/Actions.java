package dev.souhi.nk;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.server.DataPacketReceiveEvent;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.inventory.transaction.data.ReleaseItemData;
import cn.nukkit.inventory.transaction.data.UseItemData;
import cn.nukkit.inventory.transaction.data.UseItemOnEntityData;
import cn.nukkit.math.BlockFace;
import cn.nukkit.math.BlockVector3;
import cn.nukkit.math.Vector3;
import cn.nukkit.math.Vector3f;
import cn.nukkit.network.protocol.InventoryTransactionPacket;
import cn.nukkit.network.protocol.types.NetworkInventoryAction;
import dev.souhi.nk.SouhiPacket.Action;

/** Retain native item, game mode, range and plugin checks by dispatching normal transactions. */
final class Actions {
    static final int APPLIED = 0;
    static final int REJECTED = 1;
    static final int STALE = 2;
    static final int PROCESSED = 3;

    private long lastId;
    private InventoryTransactionPacket dispatching;
    private DataPacketReceiveEvent transaction;

    void observe(DataPacketReceiveEvent event) {
        if (dispatching == event.getPacket()) {
            transaction = event;
        }
    }

    int dispatch(Player player, Action action, BackendSession session) {
        if (action.id <= lastId) {
            return REJECTED;
        }
        lastId = action.id;
        if (!session.acceptsAction(action.epoch)) {
            return STALE;
        }
        if (dispatching != null || !player.spawned || !player.isAlive() || player.isSpectator() || action.hand != 0) {
            // Some supported handlers ignore the hand field and always use the selected main-hand item.
            return REJECTED;
        }
        if (!validTarget(player, action)) {
            return REJECTED;
        }

        PlayerInventory inventory = player.getInventory();
        int slot = action.slot == -1 ? inventory.getHeldItemIndex() : action.slot;
        if (slot < 0 || slot > 8) {
            return REJECTED;
        }
        if (slot != inventory.getHeldItemIndex()) {
            boolean changed = inventory.equipItem(slot);
            // An item-held listener can teleport the player to another world.
            if (!session.acceptsAction(action.epoch)) {
                return STALE;
            }
            if (!changed) {
                return REJECTED;
            }
        }
        if (slot != inventory.getHeldItemIndex()) {
            return REJECTED;
        }
        if (action.kind == Action.HOTBAR) {
            return APPLIED;
        }

        InventoryTransactionPacket packet = PlatformPacket.transaction(player);
        packet.actions = new NetworkInventoryAction[0];
        switch (action.kind) {
            case Action.ATTACK, Action.INTERACT -> {
                UseItemOnEntityData data = new UseItemOnEntityData();
                data.actionType = action.kind == Action.ATTACK
                        ? InventoryTransactionPacket.USE_ITEM_ON_ENTITY_ACTION_ATTACK
                        : InventoryTransactionPacket.USE_ITEM_ON_ENTITY_ACTION_INTERACT;
                data.entityRuntimeId = action.target;
                data.hotbarSlot = slot;
                data.itemInHand = inventory.getItemInHand();
                data.playerPos = player.getPosition();
                data.clickPos = action.click == null ? new Vector3() : action.click;
                packet.transactionType = InventoryTransactionPacket.TYPE_USE_ITEM_ON_ENTITY;
                packet.transactionData = data;
            }
            case Action.USE, Action.USE_BLOCK -> {
                boolean block = action.kind == Action.USE_BLOCK;
                UseItemData data = new UseItemData();
                data.actionType = block
                        ? InventoryTransactionPacket.USE_ITEM_ACTION_CLICK_BLOCK
                        : InventoryTransactionPacket.USE_ITEM_ACTION_CLICK_AIR;
                data.triggerType = 1; // Player input
                data.blockPos = block ? new BlockVector3(action.block.getFloorX(), action.block.getFloorY(),
                        action.block.getFloorZ()) : new BlockVector3(0, 0, 0);
                data.face = BlockFace.fromIndex(block ? action.face : 0);
                data.hotbarSlot = slot;
                data.itemInHand = inventory.getItemInHand();
                data.playerPos = player.getPosition();
                data.clickPos = new Vector3f((float) action.click.x, (float) action.click.y, (float) action.click.z);
                data.clientInteractPrediction = action.prediction;
                if (block) {
                    data.blockRuntimeId = PlatformPacket.blockRuntimeId(player, action.block);
                }
                packet.transactionType = InventoryTransactionPacket.TYPE_USE_ITEM;
                packet.transactionData = data;
            }
            case Action.RELEASE -> {
                ReleaseItemData data = new ReleaseItemData();
                data.actionType = action.releaseType;
                data.hotbarSlot = slot;
                data.itemInHand = inventory.getItemInHand();
                data.headRot = action.position;
                packet.transactionType = InventoryTransactionPacket.TYPE_RELEASE_ITEM;
                packet.transactionData = data;
            }
            default -> throw new IllegalStateException("Undecoded Souhi action");
        }
        // Nukkit dispatches the receive event synchronously. Inspect its final cancellation
        // state after all listeners have run so a veto also restores the proxy's prediction.
        dispatching = packet;
        try {
            player.handleDataPacket(packet);
            return transaction != null && !transaction.isCancelled() ? PROCESSED : REJECTED;
        } finally {
            transaction = null;
            dispatching = null;
        }
    }

    private boolean validTarget(Player player, Action action) {
        return switch (action.kind) {
            case Action.ATTACK, Action.INTERACT -> {
                Entity target = player.getLevel().getEntity(action.target);
                yield target != null && target != player && target.isAlive();
            }
            case Action.USE_BLOCK -> action.face >= 0 && action.face <= 5 && StateSync.visible(player, action.block);
            case Action.RELEASE -> action.releaseType == InventoryTransactionPacket.RELEASE_ITEM_ACTION_RELEASE
                    || action.releaseType == InventoryTransactionPacket.RELEASE_ITEM_ACTION_CONSUME;
            default -> true;
        };
    }
}
