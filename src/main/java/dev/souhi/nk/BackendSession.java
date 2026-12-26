package dev.souhi.nk;

import cn.nukkit.Player;
import cn.nukkit.event.server.DataPacketReceiveEvent;
import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import dev.souhi.nk.SouhiPacket.Action;
import dev.souhi.nk.SouhiPacket.Ready;
import dev.souhi.nk.SouhiPacket.Resync;
import dev.souhi.nk.SouhiPacket.Teleport;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Per-connection state, owned by the server tick thread. StartGame establishes epoch zero. */
final class BackendSession {
    private static final long WORLD_TIMEOUT = TimeUnit.SECONDS.toNanos(20);

    private final Player player;
    private final List<String> permissions;
    private final Actions actions = new Actions();
    private List<String> grants;
    private Level level;
    private long epoch;
    private boolean pending;
    private long announced;
    private float lastX = Float.NaN;
    private float lastY;
    private float lastZ;

    BackendSession(Player player, List<String> permissions) {
        this.player = player;
        this.permissions = permissions;
        this.level = player.getLevel();
    }

    void tick(boolean checkPermissions) {
        if (!player.isOnline()) {
            return;
        }
        checkWorld();
        if (pending && System.nanoTime() - announced >= WORLD_TIMEOUT) {
            player.close("Souhi world sync timed out.");
            return;
        }
        if (checkPermissions) {
            boolean admin = player.hasPermission("souhi.admin");
            List<String> current = permissions.stream()
                    .filter(name -> player.hasPermission(name) || (admin && !player.isPermissionSet(name)))
                    .toList();
            if (!current.equals(grants) && player.dataPacket(
                    SouhiPacket.permissions(player.getUniqueId().toString(), current))) {
                grants = current;
            }
        }
        snapshot(false);
    }

    void checkWorld() {
        Level current = player.getLevel();
        if (level == current || current == null) {
            return;
        }
        level = current;
        epoch++;
        pending = true;
        announced = System.nanoTime();
        if (!player.dataPacket(SouhiPacket.world(epoch, current.getFolderName(), current.getDimension(),
                player.getPosition(), (float) player.getYaw(), (float) player.getPitch()))) {
            player.close("Souhi world announcement failed.");
        }
    }

    boolean acceptsAction(long expected) {
        return !pending && matches(expected);
    }

    private boolean matches(long expected) {
        return epoch == expected && level == player.getLevel();
    }

    void receive(DataPacketReceiveEvent event) {
        if (!(event.getPacket() instanceof SouhiPacket packet)) {
            actions.observe(event);
            return;
        }
        if (event.isCancelled()) {
            return;
        }
        event.setCancelled();
        checkWorld();
        if (!player.isOnline()) {
            return;
        }
        switch (packet) {
            case Action action -> {
                int status = actions.dispatch(player, action, this);
                if (status == Actions.REJECTED) {
                    StateSync.refresh(player, Resync.INVENTORY);
                }
                player.dataPacket(SouhiPacket.result(action.id, action.epoch, status));
            }
            case Teleport teleport -> {
                if (!pending && player.isAlive()) {
                    Vector3 pos = teleport.position;
                    if (Math.abs(pos.x) <= 30_000_000 && Math.abs(pos.y) <= 30_000_000
                            && Math.abs(pos.z) <= 30_000_000
                            && player.setPositionAndRotation(pos, teleport.yaw, teleport.pitch)) {
                        player.onGround = teleport.onGround;
                    }
                    snapshot(true);
                }
            }
            case Ready ready -> {
                if (!ready.acknowledged && ready.epoch > 0 && matches(ready.epoch)) {
                    if (pending) {
                        StateSync.refresh(player, Resync.PLAYER);
                    }
                    if (matches(ready.epoch) && player.dataPacket(SouhiPacket.ready(ready.epoch))
                            && matches(ready.epoch)) {
                        // A packet listener can start another transfer during publication.
                        pending = false;
                        snapshot(true);
                    }
                }
            }
            case Resync request -> {
                if (matches(request.epoch)) {
                    StateSync.refresh(player, request.flags);
                    if (matches(request.epoch)) {
                        StateSync.refreshTerrain(player, request);
                        if ((request.flags & Resync.STATE) != 0) {
                            snapshot(true);
                        }
                    }
                }
            }
            default -> throw new IllegalStateException("Unexpected Souhi packet direction");
        }
    }

    private void snapshot(boolean force) {
        if (pending || level != player.getLevel()) {
            return;
        }
        float x = (float) player.x;
        float y = (float) player.y;
        float z = (float) player.z;
        if ((force || x != lastX || y != lastY || z != lastZ)
                && player.dataPacket(SouhiPacket.position(epoch, new Vector3(x, y, z)))) {
            lastX = x;
            lastY = y;
            lastZ = z;
        }
    }
}
