package dev.chysalis.net;

import dev.chysalis.Chysalis;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/**
 * Client -> server: "do this tool action at this exact hit point". The server re-derives the voxel from
 * the hit point and validates reach, permissions and bits; client voxel data is never trusted.
 * Brush settings travel with each action (they are per player and harmless to trust within range).
 */
public record ChiselActionPayload(BlockPos pos, Vec3 hit, Direction face, Action action,
                                  int size, int shape, int extrude, InteractionHand hand) implements CustomPacketPayload {

    public enum Action {
        /** chisel left-click: remove voxels */
        CARVE,
        /** chisel right-click: refill voxels inside the block with the material you point at */
        RESTORE,
        /** bits / bag right-click: add voxels on the face you point at (may start a new block) */
        PLACE,
        /** wrench right-click */
        ROTATE,
        /** wrench left-click */
        ROTATE_BACK,
        /** wrench sneak + right-click */
        MIRROR
    }

    public static final Type<ChiselActionPayload> TYPE = new Type<>(Chysalis.id("chisel_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChiselActionPayload> CODEC =
            StreamCodec.ofMember(ChiselActionPayload::write, ChiselActionPayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeDouble(hit.x);
        buf.writeDouble(hit.y);
        buf.writeDouble(hit.z);
        buf.writeByte(face.get3DDataValue());
        buf.writeByte(action.ordinal());
        buf.writeByte(size);
        buf.writeByte(shape);
        buf.writeByte(extrude);
        buf.writeBoolean(hand == InteractionHand.OFF_HAND);
    }

    private static ChiselActionPayload read(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        Vec3 hit = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Direction face = Direction.from3DDataValue(buf.readByte());
        Action[] actions = Action.values();
        Action action = actions[Math.floorMod(buf.readByte(), actions.length)];
        int size = buf.readByte();
        int shape = buf.readByte();
        int extrude = buf.readByte();
        InteractionHand hand = buf.readBoolean() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        return new ChiselActionPayload(pos, hit, face, action, size, shape, extrude, hand);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
