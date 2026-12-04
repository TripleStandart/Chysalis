package dev.chysalis.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.chysalis.registry.ModItems;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hoppers move bits a whole stack at a time (vanilla: one item per transfer, far too slow for bits).
 * The take is widened to the whole stack; what the target can't hold goes straight back into the slot it
 * came from, and a partial move counts as a success. Every injector is optional: if a name changes in a
 * later Minecraft version, hoppers simply move bits one by one again.
 */
@Mixin(HopperBlockEntity.class)
public abstract class HopperBitsMixin {
    /** The bit stack taken by the current transfer: where it came from. */
    @org.spongepowered.asm.mixin.Unique
    private static final ThreadLocal<Object[]> CHYSALIS$TAKEN = new ThreadLocal<>();

    @WrapOperation(method = {"ejectItems", "tryTakeInItemFromSlot"}, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/Container;removeItem(II)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack chysalis$takeStack(Container from, int slot, int n, Operation<ItemStack> original) {
        return chysalis$take(from, slot, n, original);
    }

    @WrapOperation(method = "ejectItems", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;removeItem(II)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack chysalis$takeStackSelf(HopperBlockEntity from, int slot, int n, Operation<ItemStack> original) {
        return chysalis$take(from, slot, n, original);
    }

    @org.spongepowered.asm.mixin.Unique
    private static ItemStack chysalis$take(Container from, int slot, int n, Operation<ItemStack> original) {
        CHYSALIS$TAKEN.remove();
        ItemStack there = from.getItem(slot);
        if (n == 1 && there.is(ModItems.BIT) && there.getCount() > 1) {
            ItemStack taken = original.call(from, slot, there.getCount());
            CHYSALIS$TAKEN.set(new Object[]{from, slot, taken.getCount()});
            return taken;
        }
        return original.call(from, slot, n);
    }

    @WrapOperation(method = {"ejectItems", "tryTakeInItemFromSlot"}, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack chysalis$putBack(Container source, Container target, ItemStack stack, Direction dir, Operation<ItemStack> original) {
        Object[] taken = CHYSALIS$TAKEN.get();
        CHYSALIS$TAKEN.remove();
        ItemStack rest = original.call(source, target, stack, dir);
        if (taken == null) return rest;
        Container from = (Container) taken[0];
        int slot = (Integer) taken[1], count = (Integer) taken[2];
        // the slot was emptied by the take: put back what didn't fit (vanilla would restore the whole stack)
        if (!rest.isEmpty()) from.setItem(slot, rest);
        // nothing moved: let vanilla carry on as for a failed move (the slot already holds the stack again)
        if (rest.getCount() >= count) return rest;
        return ItemStack.EMPTY;
    }
}
