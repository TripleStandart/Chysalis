package dev.chysalis.logic;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Looks at a block's class to find out whether it does more than a plain building block
 * (works for any mod, no list of known blocks needed; Minecraft 26.x is not obfuscated).
 * <ul>
 *   <li>interactive: some class of the block overrides a right-click / menu / block entity method
 *       - such blocks are never chiselable;</li>
 *   <li>soft flags: a mod class of the block overrides other behaviour (ticking, entity contact,
 *       redstone, placement hooks ...) - chiseling would silently remove that behaviour, so the
 *       player is asked once.</li>
 * </ul>
 */
public final class BlockInspector {
    public record Info(boolean interactive, List<String> soft) {}

    private static final Set<String> HARD = Set.of("useWithoutItem", "useItemOn", "getMenuProvider", "newBlockEntity");
    private static final Set<String> SOFT = Set.of("tick", "randomTick", "entityInside", "stepOn", "fallOn",
            "neighborChanged", "onPlace", "affectNeighborsAfterRemoval", "onRemove", "attack", "animateTick",
            "updateShape", "getSignal", "getDirectSignal", "getAnalogOutputSignal", "onProjectileHit",
            "playerWillDestroy", "playerDestroy", "spawnAfterBreak", "setPlacedBy", "onExplosionHit",
            "updateEntityMovementAfterFallOn", "getTicker", "triggerEvent");

    private static final Map<Class<?>, Info> CACHE = new ConcurrentHashMap<>();

    private BlockInspector() {}

    public static Info of(Block block) {
        return CACHE.computeIfAbsent(block.getClass(), BlockInspector::inspect);
    }

    private static Info inspect(Class<?> type) {
        boolean interactive = false;
        Set<String> soft = new TreeSet<>();
        try {
            for (Class<?> c = type; c != null && c != Block.class && c != BlockBehaviour.class && c != Object.class;
                 c = c.getSuperclass()) {
                boolean vanilla = c.getName().startsWith("net.minecraft.");
                for (Method m : c.getDeclaredMethods()) {
                    String n = m.getName();
                    if (HARD.contains(n)) interactive = true;
                    else if (!vanilla && SOFT.contains(n)) soft.add("code:" + n);
                }
            }
        } catch (Throwable t) {
            // a class that can't be inspected (e.g. client-only signatures on a server): ask the player
            soft.add("uninspectable");
        }
        return new Info(interactive, List.copyOf(soft));
    }
}
