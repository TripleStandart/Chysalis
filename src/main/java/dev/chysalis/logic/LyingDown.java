package dev.chysalis.logic;

import net.minecraft.world.entity.player.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lying down (Vintage Story style): the player drops to the crawling pose on open ground so low spots of
 * a carving are easy to reach and look at. Toggled with a key; standing up again with the key or jump.
 * One set serves both sides (in singleplayer the client and server player share the UUID; on a server
 * the client keeps its own copy for prediction and tells the server with {@code LiePayload}).
 */
public final class LyingDown {
    private static final Set<UUID> LYING = ConcurrentHashMap.newKeySet();

    private LyingDown() {}

    public static boolean isLying(Player p) {
        return LYING.contains(p.getUUID());
    }

    public static void set(Player p, boolean lying) {
        if (lying) LYING.add(p.getUUID());
        else LYING.remove(p.getUUID());
    }

    public static void forget(UUID id) {
        LYING.remove(id);
    }

    /** Whether the pose override applies right now (never while flying, riding, sleeping, gliding, swimming). */
    public static boolean applies(Player p) {
        return isLying(p) && !p.isSpectator() && !p.isPassenger() && !p.isSleeping() && !p.isFallFlying()
                && !p.getAbilities().flying && !p.isInWater();
    }
}
