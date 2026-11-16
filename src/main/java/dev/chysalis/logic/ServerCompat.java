package dev.chysalis.logic;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side helpers built on long-stable vanilla classes (several convenience methods such as
 * Player#displayClientMessage, Player#canInteractWithBlock and LivingEntity#getSlotForHand are gone in 26.3).
 */
public final class ServerCompat {
    /** Generous reach limit (vanilla survival 4.5, creative 5) plus slack for latency. */
    private static final double MAX_REACH = 8.0;

    private ServerCompat() {}

    public static void actionBar(Player player, Component msg) {
        if (player instanceof ServerPlayer sp) sp.connection.send(new ClientboundSetActionBarTextPacket(msg));
    }

    public static boolean inReach(Player player, BlockPos pos) {
        return player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= MAX_REACH * MAX_REACH;
    }

    public static EquipmentSlot slot(InteractionHand hand) {
        return hand == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
    }

    public static void dropAt(Player player, ItemStack stack) {
        ItemEntity e = new ItemEntity(player.level(), player.getX(), player.getY() + 0.5, player.getZ(), stack);
        e.setNoPickUpDelay();
        player.level().addFreshEntity(e);
    }
}
