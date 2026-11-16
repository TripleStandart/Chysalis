package dev.chysalis.client.anim;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Called from the first-person hand renderer (calls inserted by ChysalisMixinPlugin) at the start and
 * at every return of each method that draws one hand: applies the tool animation in camera space,
 * then restores the pose from a snapshot. A depth counter keeps nested matches from applying twice and
 * is reset when a new frame starts, so another mod cancelling the method can never leave it stuck.
 */
public final class FirstPersonHook {
    private static final Matrix4f POSE = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static int depth;
    private static long lastStart;

    private FirstPersonHook() {}

    public static void start(PoseStack ps, Object handOrArm) {
        try {
            long now = System.nanoTime();
            if (now - lastStart > 4_000_000L) depth = 0; // new frame (hands of one frame draw within microseconds)
            lastStart = now;
            if (depth++ > 0) return;
            InteractionHand hand = toHand(handOrArm);
            PoseStack.Pose last = ps.last();
            POSE.set(last.pose());
            NORMAL.set(last.normal());
            if (hand != null) ToolAnimations.apply(ps, hand);
        } catch (RuntimeException e) {
            // never break hand rendering
        }
    }

    public static void end(PoseStack ps) {
        if (depth <= 0) return;
        if (--depth > 0) return;
        PoseStack.Pose last = ps.last();
        last.pose().set(POSE);
        last.normal().set(NORMAL);
    }

    private static InteractionHand toHand(Object o) {
        if (o instanceof InteractionHand h) return h;
        if (o instanceof HumanoidArm arm) {
            var p = Minecraft.getInstance().player;
            HumanoidArm main = p == null ? HumanoidArm.RIGHT : p.getMainArm();
            return arm == main ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        }
        return null;
    }
}
