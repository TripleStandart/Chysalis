package dev.chysalis.mixin;

import dev.chysalis.logic.BitInventory;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bits lying on the ground go straight into the player's Bit Bags when picked up (like carved bits);
 * whatever doesn't fit is picked up normally. Bits already in the inventory are left alone.
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void chysalis$bitsIntoBag(Player player, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level().isClientSide() || self.hasPickUpDelay() || player.isSpectator()) return;
        ItemStack stack = self.getItem();
        if (!stack.is(ModItems.BIT)) return;
        BlockState mat = stack.get(ModComponents.BIT_MATERIAL);
        if (mat == null) return;
        int count = stack.getCount();
        int stored = BitInventory.storeInBags(player, mat, count);
        if (stored <= 0) return;
        player.take(self, stored);
        if (stored >= count) {
            self.discard();
            ci.cancel();
        } else {
            ItemStack rest = stack.copy();
            rest.setCount(count - stored);
            self.setItem(rest); // vanilla picks up the rest into the inventory
        }
    }
}
