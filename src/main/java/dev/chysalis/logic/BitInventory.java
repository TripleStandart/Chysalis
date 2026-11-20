package dev.chysalis.logic;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * Deterministic bit economy (tools.lua {@code give_bits / count_bits / take_bits}):
 * carved bits go into Bit Bags first, the rest become bit items (overflow drops at the player);
 * paying takes loose bits first, then bag contents.
 */
public final class BitInventory {
    private BitInventory() {}

    /** Whether this player pays for / receives bits (setting drop_bits, never in creative). */
    public static boolean pays(Player player) {
        return ChysalisConfig.dropBits && !player.isCreative();
    }

    public static ItemStack makeBits(BlockState material, int count) {
        ItemStack stack = new ItemStack(ModItems.BIT, count);
        stack.set(ModComponents.BIT_MATERIAL, material);
        return stack;
    }

    public static boolean isBitOf(ItemStack stack, BlockState material) {
        return stack.is(ModItems.BIT) && material.equals(stack.get(ModComponents.BIT_MATERIAL));
    }

    /** Puts up to n bits of mat into one bag stack (capacity permitting). Returns how many went in. */
    public static int storeInto(ItemStack bagStack, BlockState mat, int n) {
        return storeInto(bagStack, mat, n, false);
    }

    /** As above; respectFilter: skip bags that don't collect this material (automatic pickup). */
    public static int storeInto(ItemStack bagStack, BlockState mat, int n, boolean respectFilter) {
        if (!bagStack.is(ModItems.BIT_BAG) || n <= 0) return 0;
        BagContents bag = bagStack.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
        if (respectFilter && !bag.accepts(mat)) return 0;
        int add = Math.min(n, ChysalisConfig.bagCapacity - bag.total());
        if (add <= 0) return 0;
        bagStack.set(ModComponents.BAG, bag.withCount(mat, bag.count(mat) + add));
        return add;
    }

    /** Fills bits into the bags in the player's inventory (inventory order). Returns how many went in. */
    public static int storeInBags(Player player, BlockState mat, int n) {
        Inventory inv = player.getInventory();
        int stored = 0;
        for (int i = 0; i < inv.getContainerSize() && stored < n; i++) {
            stored += storeInto(inv.getItem(i), mat, n - stored, true);
        }
        return stored;
    }

    public static void give(Player player, Map<BlockState, Integer> counts) {
        Inventory inv = player.getInventory();
        for (Map.Entry<BlockState, Integer> e : counts.entrySet()) {
            BlockState mat = e.getKey();
            int left = e.getValue() - storeInBags(player, mat, e.getValue());
            while (left > 0) {
                int n = Math.min(left, ModItems.BIT.getDefaultMaxStackSize());
                ItemStack bits = makeBits(mat, n);
                inv.add(bits); // leaves whatever did not fit in `bits`
                if (!bits.isEmpty()) ServerCompat.dropAt(player, bits);
                left -= n;
            }
        }
    }

    public static int count(Player player, BlockState mat) {
        Inventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (isBitOf(s, mat)) total += s.getCount();
            else if (s.is(ModItems.BIT_BAG)) total += s.getOrDefault(ModComponents.BAG, BagContents.EMPTY).count(mat);
        }
        for (dev.chysalis.block.BitVaultBlockEntity v : dev.chysalis.block.BitVaultBlockEntity.near(player)) total += v.count(mat);
        return total;
    }

    public static void take(Player player, BlockState mat, int n) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (isBitOf(s, mat)) {
                int t = Math.min(n, s.getCount());
                s.shrink(t);
                n -= t;
            }
        }
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(ModItems.BIT_BAG)) continue;
            BagContents bag = s.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
            int t = Math.min(n, bag.count(mat));
            if (t > 0) {
                s.set(ModComponents.BAG, bag.withCount(mat, bag.count(mat) - t));
                n -= t;
            }
        }
        // then Bit Vaults within reach
        if (n > 0 && !player.level().isClientSide()) {
            for (dev.chysalis.block.BitVaultBlockEntity v : dev.chysalis.block.BitVaultBlockEntity.near(player)) {
                if (n <= 0) break;
                n -= v.extract(mat, n);
            }
        }
        inv.setChanged();
    }
}
