package dev.chysalis.item;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.logic.BitInventory;
import dev.chysalis.logic.ServerCompat;
import dev.chysalis.registry.ModItems;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import dev.chysalis.registry.ModComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/**
 * Bit Bag: stores bits of many materials (capacity setting bag_capacity, default 32 blocks).
 * Carved bits go into bags first; restoring and placing draw from bags too.
 * Right-click a block: place the selected material. Sneak + right-click: bag screen (client side).
 * In inventories it works like the bundle: right-click bits with the bag (or the bag with bits) to put
 * them in, right-click with an empty cursor to take a stack of the selected material out.
 * Bits picked up from the ground go into bags first (ItemEntityMixin).
 */
public class BitBagItem extends Item {
    public BitBagItem(Properties properties) {
        super(properties);
    }

    // ------------------------------------------------------------------------------------------------
    // Inventory handling like the bundle: right-click to move bits in, right-click empty to take some out
    // ------------------------------------------------------------------------------------------------

    /** The bag is on the cursor and right-clicks a slot: bits in the slot go into the bag; an empty slot gets a stack out. */
    @Override
    public boolean overrideStackedOnOther(ItemStack bagStack, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        ItemStack other = slot.getItem();
        if (other.isEmpty()) {
            ItemStack out = takeSelected(bagStack);
            if (out.isEmpty()) return false;
            ItemStack rest = slot.safeInsert(out);
            if (!rest.isEmpty()) putBack(bagStack, rest);
            playRemove(player);
            return true;
        }
        if (!other.is(ModItems.BIT)) return false;
        BlockState mat = other.get(ModComponents.BIT_MATERIAL);
        if (mat == null) return false;
        int stored = BitInventory.storeInto(bagStack, mat, other.getCount());
        if (stored <= 0) return true; // full: swallow the click like a full bundle
        other.shrink(stored);
        slot.setChanged();
        playInsert(player);
        return true;
    }

    /** Something on the cursor right-clicks the bag in a slot: bits go in; an empty cursor takes a stack out. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack bagStack, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess cursor) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        if (other.isEmpty()) {
            ItemStack out = takeSelected(bagStack);
            if (out.isEmpty()) return false;
            cursor.set(out);
            playRemove(player);
            return true;
        }
        if (!other.is(ModItems.BIT)) return false;
        BlockState mat = other.get(ModComponents.BIT_MATERIAL);
        if (mat == null) return false;
        int stored = BitInventory.storeInto(bagStack, mat, other.getCount());
        if (stored > 0) {
            other.shrink(stored);
            playInsert(player);
        }
        return true;
    }

    /** Removes up to one stack of the selected material (or the largest one) from the bag. */
    private static ItemStack takeSelected(ItemStack bagStack) {
        BagContents bag = bagStack.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
        BlockState mat = bag.selectedState();
        if ((mat == null || bag.count(mat) == 0) && !bag.entries().isEmpty()) mat = bag.entries().get(0).state();
        if (mat == null) return ItemStack.EMPTY;
        int n = Math.min(bag.count(mat), ModItems.BIT.getDefaultMaxStackSize());
        if (n <= 0) return ItemStack.EMPTY;
        bagStack.set(ModComponents.BAG, bag.withCount(mat, bag.count(mat) - n));
        return BitInventory.makeBits(mat, n);
    }

    private static void putBack(ItemStack bagStack, ItemStack bits) {
        BlockState mat = bits.get(ModComponents.BIT_MATERIAL);
        if (mat == null) return;
        BagContents bag = bagStack.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
        bagStack.set(ModComponents.BAG, bag.withCount(mat, bag.count(mat) + bits.getCount()));
    }

    private static void playInsert(Player player) {
        player.playSound(SoundEvents.BUNDLE_INSERT, 0.8f, 0.8f + player.level().getRandom().nextFloat() * 0.4f);
    }

    private static void playRemove(Player player) {
        player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8f, 0.8f + player.level().getRandom().nextFloat() * 0.4f);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        BagContents bag = stack.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
        tooltip.accept(Component.translatable("item.chysalis.bit_bag.fill", bag.total(), ChysalisConfig.bagCapacity)
                .withStyle(ChatFormatting.GOLD));
        BlockState sel = bag.selectedState();
        int shown = 0;
        for (BagContents.Entry e : bag.entries()) {
            if (shown++ >= 5) {
                tooltip.accept(Component.translatable("item.chysalis.bit_bag.more", bag.entries().size() - 5)
                        .withStyle(ChatFormatting.DARK_GRAY));
                break;
            }
            Component line = Component.translatable("item.chysalis.bit_bag.line", e.count(), e.state().getBlock().getName());
            tooltip.accept(e.state().equals(sel) ? line.copy().withStyle(ChatFormatting.YELLOW)
                    : line.copy().withStyle(ChatFormatting.GRAY));
        }
        Tips.lines("bit_bag", 3, tooltip);
    }
}
