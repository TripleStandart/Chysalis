package dev.chysalis.block;

import dev.chysalis.api.ChysalisApi;
import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.logic.BitInventory;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.registry.ModBlockEntities;
import dev.chysalis.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Bitcrusher: turns anything made of bits back into bits (chiseled and shaped blocks, add-on items such
 * as Unfurl designs, loose bits, plain chiselable blocks while it isn't making full blocks). Bits are kept
 * as counts per material; with "make full blocks" on, a full-cube material reaching 4096 bits becomes the
 * block in the output slots.
 *
 * <p>Automation: top and sides insert into the input slot (only things with bits), the bottom takes full
 * blocks out of the output slots, or bit items (full stacks) in "bits out" mode. A redstone signal
 * pauses it; comparators read the output.
 */
public class BitcrusherBlockEntity extends BlockEntity implements WorldlyContainer {
    public static final int INPUT = 0, OUT_FIRST = 1, OUT_COUNT = 9, BITS = 10, SIZE = 11;
    /** Most different materials kept at once. */
    public static final int MAX_MATERIALS = 16;
    /** Most bits of one material kept when they can't (or may not) become blocks: 4 blocks' worth. */
    public static final int LOOSE_CAP = 4096 * 4;
    private static final int[] IN_SLOTS = {INPUT}, OUT_SLOTS = {1, 2, 3, 4, 5, 6, 7, 8, 9}, BIT_SLOTS = {BITS};

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private final Map<BlockState, Integer> store = new LinkedHashMap<>();
    private int progress, duration;
    private boolean makeBlocks = ChysalisConfig.crusherMakeBlocks, bitsOut = ChysalisConfig.crusherBitsOut;
    /** When the grinding sound plays: 0 always, 1 only for things a player put in (not hoppers), 2 never. */
    private int soundMode = 0;
    /** The current input was put in by a player (right-click), not by automation. */
    private boolean handFed;
    private boolean dirty;

    public BitcrusherBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BITCRUSHER, pos, state);
    }

    // ------------------------------------------------------------------ what it takes

    /** Bits one item of the stack becomes here, or null if the crusher doesn't take it (right now). */
    public @Nullable Map<BlockState, Integer> bitsFor(ItemStack stack) {
        Map<BlockState, Integer> m = ChysalisApi.bitsOf(stack);
        if (m != null) return m;
        if (makeBlocks || !ChysalisConfig.crusherPlainBlocks) return null;
        if (!(stack.getItem() instanceof BlockItem bi)) return null;
        BlockState st = bi.getBlock().defaultBlockState();
        if (ChiselRules.isChiseled(st) || ChiselRules.isShaped(st)) return null;
        try {
            if (ChiselRules.whyNot(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, st, false) != null) return null;
            if (!ChiselRules.isFull(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, st)) return null;
        } catch (RuntimeException e) {
            return null;
        }
        return Map.of(st, 4096);
    }

    /** A material whose 4096 bits make one block item of it. */
    public static boolean compactable(BlockState m) {
        Block b = m.getBlock();
        if (b instanceof SlabBlock || b.asItem() == Items.AIR) return false;
        try {
            return m.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Whether the bits fit (simulates crushing, including the blocks it would make). */
    boolean fits(Map<BlockState, Integer> bits) {
        Map<BlockState, Integer> s = new LinkedHashMap<>(store);
        bits.forEach((m, n) -> s.merge(m, n, Integer::sum));
        if (s.size() > MAX_MATERIALS) return false;
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < OUT_COUNT; i++) out.add(items.get(OUT_FIRST + i).copy());
        for (var e : s.entrySet()) {
            int n = e.getValue();
            if (makeBlocks && compactable(e.getKey())) {
                int blocks = n / 4096;
                if (blocks > 0 && insert(out, new ItemStack(e.getKey().getBlock().asItem(), blocks), true) > 0) return false;
                n -= blocks * 4096;
            }
            if (n > LOOSE_CAP) return false;
        }
        return true;
    }

    /** Puts a stack into the list (merging first), returns what is left. simulate=true changes the list copies only. */
    private static int insert(List<ItemStack> slots, ItemStack stack, boolean simulate) {
        int left = stack.getCount();
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < slots.size() && left > 0; i++) {
                ItemStack s = slots.get(i);
                if (pass == 0 && !s.isEmpty() && ItemStack.isSameItemSameComponents(s, stack)) {
                    int add = Math.min(left, s.getMaxStackSize() - s.getCount());
                    if (add > 0) {
                        s.grow(add);
                        left -= add;
                    }
                } else if (pass == 1 && s.isEmpty()) {
                    int add = Math.min(left, stack.getMaxStackSize());
                    slots.set(i, stack.copyWithCount(add));
                    left -= add;
                }
            }
        }
        return left;
    }

    // ------------------------------------------------------------------ ticking

    public static void tick(Level level, BlockPos pos, BlockState state, BitcrusherBlockEntity be) {
        if (level.isClientSide()) return;
        be.serverTick((ServerLevel) level, pos, state);
    }

    private void serverTick(ServerLevel level, BlockPos pos, BlockState state) {
        boolean powered = level.hasNeighborSignal(pos);
        ItemStack in = items.get(INPUT);
        Map<BlockState, Integer> bits = in.isEmpty() || powered ? null : bitsFor(in);
        boolean working = bits != null && fits(bits);
        if (working) {
            int total = 0;
            for (int n : bits.values()) total += n;
            duration = 8 + Math.min(total, 4096 * 4) / 256;
            if (progress == 0 && (soundMode == 0 || soundMode == 1 && handFed)) level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.5f, 0.8f + level.getRandom().nextFloat() * 0.3f);
            if (++progress >= duration) {
                progress = 0;
                bits.forEach((m, n) -> store.merge(m, n, Integer::sum));
                in.shrink(1);
                pushToVault(level, pos);
                makeBlocks();
                dirty = true;
            }
            if (progress % 4 == 1) dirty = true; // keep the progress bar moving for open screens
        } else if (progress != 0) {
            progress = 0;
            dirty = true;
        }
        if (level.getGameTime() % 20 == 0) pushToVault(level, pos);
        if (bitsOut) {
            if (items.get(BITS).isEmpty() && !store.isEmpty()) {
                var e = store.entrySet().iterator().next();
                int n = Math.min(e.getValue(), ModItems.BIT.getDefaultMaxStackSize());
                items.set(BITS, BitInventory.makeBits(e.getKey(), n));
                take(e.getKey(), n);
                dirty = true;
            }
        } else if (!items.get(BITS).isEmpty()) {
            returnBitSlot();
            dirty = true;
        }
        if (state.getValue(BitcrusherBlock.WORKING) != working) {
            level.setBlock(pos, state.setValue(BitcrusherBlock.WORKING, working), Block.UPDATE_ALL);
        }
        if (dirty) {
            dirty = false;
            changed();
        }
    }

    /** A Bit Vault next to the crusher takes its bits (so they are kept as bits, not made into blocks). */
    private void pushToVault(Level level, BlockPos pos) {
        if (store.isEmpty()) return;
        for (Direction d : Direction.values()) {
            if (!(level.getBlockEntity(pos.relative(d)) instanceof BitVaultBlockEntity v)) continue;
            for (BlockState m : new ArrayList<>(store.keySet())) {
                int n = v.insert(m, store.get(m));
                if (n > 0) {
                    take(m, n);
                    dirty = true;
                }
            }
            if (store.isEmpty()) return;
        }
    }

    private void returnBitSlot() {
        ItemStack b = items.get(BITS);
        BlockState m = b.get(dev.chysalis.registry.ModComponents.BIT_MATERIAL);
        if (m != null) store.merge(m, b.getCount(), Integer::sum);
        items.set(BITS, ItemStack.EMPTY);
    }

    private void take(BlockState m, int n) {
        int left = store.getOrDefault(m, 0) - n;
        if (left > 0) store.put(m, left);
        else store.remove(m);
    }

    /** Turns full blocks' worth of compactable materials into block items while the output has room. */
    private void makeBlocks() {
        if (!makeBlocks) return;
        List<ItemStack> out = items.subList(OUT_FIRST, OUT_FIRST + OUT_COUNT);
        for (BlockState m : new ArrayList<>(store.keySet())) {
            if (!compactable(m)) continue;
            int blocks = store.get(m) / 4096;
            if (blocks <= 0) continue;
            int left = insert(out, new ItemStack(m.getBlock().asItem(), blocks), false);
            take(m, (blocks - left) * 4096);
        }
    }

    public void changed() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------ player actions (server)

    /** Right-click with an item: puts it (sneaking: one) into the input slot. Returns how many went in. */
    public int insertFrom(ItemStack hand, boolean one) {
        if (bitsFor(hand) == null) return 0;
        ItemStack in = items.get(INPUT);
        if (!in.isEmpty() && !ItemStack.isSameItemSameComponents(in, hand)) return 0;
        int room = in.isEmpty() ? hand.getMaxStackSize() : in.getMaxStackSize() - in.getCount();
        int n = Math.min(one ? 1 : hand.getCount(), room);
        if (n <= 0) return 0;
        handFed = true;
        if (in.isEmpty()) items.set(INPUT, hand.copyWithCount(n));
        else in.grow(n);
        hand.shrink(n);
        changed();
        return n;
    }

    public void takeBlocks(Player player) {
        for (int i = OUT_FIRST; i < OUT_FIRST + OUT_COUNT; i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) continue;
            player.getInventory().add(s);
            if (!s.isEmpty()) break;
            items.set(i, ItemStack.EMPTY);
        }
        makeBlocks();
        changed();
    }

    public void takeInput(Player player) {
        ItemStack s = items.get(INPUT);
        if (s.isEmpty()) return;
        player.getInventory().add(s);
        if (s.isEmpty()) items.set(INPUT, ItemStack.EMPTY);
        changed();
    }

    /** Hands up to one block's worth of a stored material to the player (bags first). */
    public void takeBits(Player player, BlockState m) {
        int n = Math.min(store.getOrDefault(m, 0), 4096);
        if (n <= 0) return;
        take(m, n);
        BitInventory.give(player, Map.of(m, n));
        changed();
    }

    public void toggle(int which) {
        if (which == 0) {
            makeBlocks = !makeBlocks;
            makeBlocks();
        } else if (which == 1) {
            bitsOut = !bitsOut;
        } else {
            soundMode = (soundMode + 1) % 3;
        }
        changed();
    }

    /** The block is broken by a player: stored bits go to them (bags first, like carving). */
    public void giveStoreTo(Player player) {
        if (!items.get(BITS).isEmpty()) returnBitSlot();
        if (store.isEmpty()) return;
        BitInventory.give(player, new LinkedHashMap<>(store));
        store.clear();
    }

    /** Removed: slots drop, leftover bits drop as bit items. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level == null) return;
        net.minecraft.world.Containers.dropContents(level, pos, items);
        items.clear();
        for (var e : store.entrySet()) {
            int n = e.getValue();
            while (n > 0) {
                int c = Math.min(n, ModItems.BIT.getDefaultMaxStackSize());
                net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        BitInventory.makeBits(e.getKey(), c));
                n -= c;
            }
        }
        store.clear();
    }

    // ------------------------------------------------------------------ client view

    public List<BagContents.Entry> stored() {
        List<BagContents.Entry> out = new ArrayList<>();
        store.forEach((m, n) -> out.add(new BagContents.Entry(m, n)));
        out.sort((a, b) -> b.count() - a.count());
        return out;
    }

    public boolean makesBlocks() { return makeBlocks; }
    public boolean bitsOut() { return bitsOut; }
    public int soundMode() { return soundMode; }
    /** Sounds for player interaction (inserting by hand): all modes but "never". */
    public boolean interactionSounds() { return soundMode != 2; }
    public float progress() { return duration <= 0 ? 0 : progress / (float) duration; }
    public ItemStack input() { return items.get(INPUT); }

    public int outputCount() {
        int n = 0;
        for (int i = OUT_FIRST; i < OUT_FIRST + OUT_COUNT; i++) n += items.get(i).getCount();
        return n;
    }

    public List<ItemStack> outputs() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = OUT_FIRST; i < OUT_FIRST + OUT_COUNT; i++) if (!items.get(i).isEmpty()) out.add(items.get(i));
        return out;
    }

    /** Comparator signal: how full the output (or the bit slot in bits mode) is. */
    public int signal() {
        if (bitsOut) return store.isEmpty() && items.get(BITS).isEmpty() ? 0 : Math.max(1, Math.min(15, (store.size() * 15) / MAX_MATERIALS));
        float f = 0;
        boolean any = false;
        for (int i = OUT_FIRST; i < OUT_FIRST + OUT_COUNT; i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) continue;
            any = true;
            f += s.getCount() / (float) s.getMaxStackSize();
        }
        return any ? 1 + (int) (f / OUT_COUNT * 14) : 0;
    }

    // ------------------------------------------------------------------ container

    @Override public int getContainerSize() { return SIZE; }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) if (!s.isEmpty()) return false;
        return true;
    }

    @Override public ItemStack getItem(int slot) { return items.get(slot); }

    @Override
    public ItemStack removeItem(int slot, int count) {
        ItemStack r = ContainerHelper.removeItem(items, slot, count);
        if (!r.isEmpty()) {
            if (slot != BITS) makeBlocks();
            dirty = true;
            setChanged();
        }
        return r;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot == INPUT) handFed = false; // hoppers and other automation
        items.set(slot, stack);
        dirty = true;
        setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == INPUT && bitsFor(stack) != null;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.DOWN) return bitsOut ? BIT_SLOTS : OUT_SLOTS;
        return IN_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return side != Direction.DOWN && canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side == Direction.DOWN && slot != INPUT;
    }

    // ------------------------------------------------------------------ saving / sync

    private static final com.mojang.serialization.Codec<List<BagContents.Entry>> STORE_CODEC = BagContents.Entry.CODEC.listOf();

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, items);
        output.store("bits", STORE_CODEC, stored());
        output.putInt("progress", progress);
        output.putInt("duration", duration);
        output.putBoolean("make_blocks", makeBlocks);
        output.putBoolean("bits_out", bitsOut);
        output.putInt("sound_mode", soundMode);
        output.putBoolean("hand_fed", handFed);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
        store.clear();
        input.read("bits", STORE_CODEC).ifPresent(l -> l.forEach(e -> store.merge(e.state(), e.count(), Integer::sum)));
        progress = input.getIntOr("progress", 0);
        duration = input.getIntOr("duration", 0);
        makeBlocks = input.getBooleanOr("make_blocks", ChysalisConfig.crusherMakeBlocks);
        bitsOut = input.getBooleanOr("bits_out", ChysalisConfig.crusherBitsOut);
        soundMode = Math.floorMod(input.getIntOr("sound_mode", 0), 3);
        handFed = input.getBooleanOr("hand_fed", false);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
