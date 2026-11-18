package dev.chysalis.mixin;

import dev.chysalis.logic.LyingDown;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lying down: the crawling (swimming) pose while the player has toggled it, on both sides. */
@Mixin(Player.class)
public abstract class PlayerPoseMixin {
    @Inject(method = "getDesiredPose", at = @At("HEAD"), cancellable = true, require = 0)
    private void chysalis$lieDown(CallbackInfoReturnable<Pose> cir) {
        Player self = (Player) (Object) this;
        if (LyingDown.applies(self)) cir.setReturnValue(Pose.SWIMMING);
    }

    /** Backstop in case another mod changes the pose decision: force the crawl pose at the end. */
    @Inject(method = "updatePlayerPose", at = @At("TAIL"), require = 0)
    private void chysalis$lieDownTail(CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (LyingDown.applies(self) && self.getPose() != Pose.SWIMMING) self.setPose(Pose.SWIMMING);
    }
}
