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
 * Client -> server request for every tool except the chisel / wrench / bits basics (ChiselActionPayload):
 * an operation code, the aimed block, hit point and face, the hand, plus small int / double arguments.
 * The server validates everything (reach, protection, held item, bits).
 */
public record ToolPayload(int op, BlockPos pos, Vec3 hit, Direction face, InteractionHand hand,
                          int[] ints, double[] nums) implements CustomPacketPayload {

    // Block Shaper
    public static final int SHAPE = 1;
    // Stamp
    public static final int STAMP_COPY = 10, STAMP_APPLY = 11, STAMP_TURN = 12, STAMP_MIRROR = 13,
            STAMP_MODE = 14, STAMP_CLEAR = 15;
    /** Texture stamp: switch pattern / texture kind; arg0 = new texture style (with STAMP_TEXTURE). */
    public static final int STAMP_KIND = 16, STAMP_TEXTURE = 17;
    // Blueprint
    public static final int BP_COPY = 20, BP_PLACE = 21, BP_ROTATE = 22, BP_MIRROR = 23, BP_CLEAR = 24;
    // Bag / bits
    public static final int BAG_USE = 30, BAG_TAKE = 31, BAG_STORE = 32, BIT_COMPACT = 33,
            BAG_FILTER_MODE = 34, BAG_FILTER = 35;
    // Chisel pad
    public static final int PAD_ADD = 40;
    // Beams
    public static final int BEAM_PLACE = 50, BEAM_SET = 51, BEAM_PICK = 52, BEAM_BREAK = 53,
            BEAM_WRENCH = 54, BEAM_SYNC = 55;

    // Bitcrusher (pos = the crusher): take blocks, take bits (state id), toggle (0 = make blocks, 1 = bits out), take input
    public static final int CRUSHER_BLOCKS = 70, CRUSHER_BITS = 71, CRUSHER_TOGGLE = 72, CRUSHER_INPUT = 73;
    // Bit Vault (pos = the vault): take bits (state id), set output (state id, -1 = most), store all bit items
    public static final int VAULT_TAKE = 75, VAULT_OUTPUT = 76, VAULT_STORE = 77;
    // Wrench on a box (pos = clicked block; optional box corners ax ay az bx by bz at the end):
    // move: dx dy dz (voxels) [corners]; region: axis, quarter turns, mirror (0/1) [corners]
    public static final int WRENCH_MOVE = 80, WRENCH_REGION = 81;
    /** Chysalis Wand: mode, chisel size. */
    public static final int WAND = 90;
    /** Natural chiseling intensity the player picked: arg0 = Skills.Tool ordinal, arg1 = 0-100 (-1 = rules default). */
    public static final int SKILL_NATURAL = 100;

    /** "I confirm these unusual blocks may be chiseled" (ints = block registry ids). */
    public static final int VOUCH = 60;

    public static final Type<ToolPayload> TYPE = new Type<>(Chysalis.id("tool"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ToolPayload> CODEC =
            StreamCodec.ofMember(ToolPayload::write, ToolPayload::read);

    public static ToolPayload simple(int op, InteractionHand hand, int... ints) {
        return new ToolPayload(op, BlockPos.ZERO, Vec3.ZERO, Direction.UP, hand, ints, new double[0]);
    }

    public static ToolPayload at(int op, BlockPos pos, Vec3 hit, Direction face, InteractionHand hand, int... ints) {
        return new ToolPayload(op, pos, hit, face, hand, ints, new double[0]);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(op);
        buf.writeBlockPos(pos);
        buf.writeDouble(hit.x);
        buf.writeDouble(hit.y);
        buf.writeDouble(hit.z);
        buf.writeByte(face.get3DDataValue());
        buf.writeBoolean(hand == InteractionHand.OFF_HAND);
        buf.writeVarInt(ints.length);
        for (int i : ints) buf.writeVarInt(i);
        buf.writeVarInt(nums.length);
        for (double d : nums) buf.writeDouble(d);
    }

    private static ToolPayload read(RegistryFriendlyByteBuf buf) {
        int op = buf.readVarInt();
        BlockPos pos = buf.readBlockPos();
        Vec3 hit = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Direction face = Direction.from3DDataValue(buf.readByte());
        InteractionHand hand = buf.readBoolean() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        int n = Math.min(buf.readVarInt(), 64);
        int[] ints = new int[n];
        for (int i = 0; i < n; i++) ints[i] = buf.readVarInt();
        int m = Math.min(buf.readVarInt(), 64);
        double[] nums = new double[m];
        for (int i = 0; i < m; i++) nums[i] = buf.readDouble();
        return new ToolPayload(op, pos, hit, face, hand, ints, nums);
    }

    public int arg(int i, int def) {
        return i < ints.length ? ints[i] : def;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
