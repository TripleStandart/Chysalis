package dev.chysalis.block;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.logic.BitInventory;
import dev.chysalis.registry.ModBlockEntities;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bit Vault: large bit storage per material (default 64 blocks' worth of up to 32 materials). Keeps its
 * contents when broken (the item carries them). Players within {@link ChysalisConfig#vaultRange} blocks
 * pay for and place bits from it as if it were a bag in their inventory. A Bitcrusher next to it sends
 * its bits here instead of making full blocks.
 *
 * <p>Automation: top and sides take bit items, the bottom gives bit items (stacks of 64) of the chosen
 * output material (or the most plentiful). Comparators read how full it is.
 */
public class BitVaultBlockEntity extends BlockEntity implements WorldlyContainer {
    public static final int IN = 0, OUT = 1, SIZE = 2;
    private static final int[] IN_SLOTS = {IN}, OUT_SLOTS = {OUT};
    /** Loaded vaults (both sides), for "bits from a vault nearby". */
    private static final Set<BitVaultBlockEntity> LOADED = ConcurrentHashMap.newKeySet();

    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private final Map<BlockState, Integer> store = new LinkedHashMap<>();
    private @Nullable BlockState output;
    private boolean dirty;

    public BitVaultBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BIT_VAULT, pos, state);
    }

    // ------------------------------------------------------------------ nearby vaults

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        LOADED.add(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        LOADED.remove(this);
    }

    /** Vaults within reach of the player (same level), nearest first. */
    public static List<BitVaultBlockEntity> near(Player player) {
        List<BitVaultBlockEntity> out = new ArrayList<>();
        if (ChysalisConfig.vaultRange <= 0) return out;
        double r2 = (double) ChysalisConfig.vaultRange * ChysalisConfig.vaultRange;
        Vec3 eye = player.getEyePosition();
        for (BitVaultBlockEntity v : LOADED) {
            if (v.isRemoved() || v.level != player.level()) continue;
            if (eye.distanceToSqr(Vec3.atCenterOf(v.worldPosition)) <= r2) out.add(v);
        }
        out.sort((a, b) -> Double.compare(eye.distanceToSqr(Vec3.atCenterOf(a.worldPosition)),
                eye.distanceToSqr(Vec3.atCenterOf(b.worldPosition))));
        return out;
    }

    // ------------------------------------------------------------------ storage

    public int count(BlockState m) {
        int n = store.getOrDefault(m, 0);
        ItemStack o = items.get(OUT);
        if (!o.isEmpty() && m.equals(o.get(ModComponents.BIT_MATERIAL))) n += o.getCount();
        return n;
    }

    /** Puts up to n bits in; returns how many went in. */
    public int insert(BlockState m, int n) {
        if (n <= 0) return 0;
        int have = store.getOrDefault(m, 0);
        if (have == 0 && store.size() >= ChysalisConfig.vaultMaterials) return 0;
        int add = Math.min(n, ChysalisConfig.vaultCapacity - have);
        if (add <= 0) return 0;
        store.put(m, have + add);
        changed();
        return add;
    }

    /** Takes up to n bits out (the output slot counts too); returns how many. */
    public int extract(BlockState m, int n) {
        int took = 0;
        int have = store.getOrDefault(m, 0);
        int t = Math.min(n, have);
        if (t > 0) {
            if (have - t > 0) store.put(m, have - t);
            else store.remove(m);
            took += t;
        }
        ItemStack o = items.get(OUT);
        if (took < n && !o.isEmpty() && m.equals(o.get(ModComponents.BIT_MATERIAL))) {
            int u = Math.min(n - took, o.getCount());
            o.shrink(u);
            took += u;
        }
        if (took > 0) changed();
        return took;
    }

    public void setOutput(@Nullable BlockState m) {
        output = m;
        returnOut();
        changed();
    }

    public @Nullable BlockState output() {
        return output;
    }

    public List<BagContents.Entry> stored() {
        Map<BlockState, Integer> all = new LinkedHashMap<>(store);
        ItemStack o = items.get(OUT);
        BlockState om = o.isEmpty() ? null : o.get(ModComponents.BIT_MATERIAL);
        if (om != null) all.merge(om, o.getCount(), Integer::sum);
        List<BagContents.Entry> out = new ArrayList<>();
        all.forEach((m, n) -> out.add(new BagContents.Entry(m, n)));
        out.sort((a, b) -> b.count() - a.count());
        return out;
    }

    public int total() {
        int n = 0;
        for (BagContents.Entry e : stored()) n += e.count();
        return n;
    }

    // ------------------------------------------------------------------ ticking

    public static void tick(Level level, BlockPos pos, BlockState state, BitVaultBlockEntity be) {
        if (!level.isClientSide()) be.serverTick();
    }

    private void serverTick() {
        absorbInput();
        ItemStack o = items.get(OUT);
        if (o.isEmpty()) {
            BlockState m = output != null && store.containsKey(output) ? output : largest();
            if (m != null) {
                int n = Math.min(store.get(m), ModItems.BIT.getDefaultMaxStackSize());
                store.put(m, store.get(m) - n);
                if (store.get(m) <= 0) store.remove(m);
                items.set(OUT, BitInventory.makeBits(m, n));
                dirty = true;
            }
        } else if (output != null && !output.equals(o.get(ModComponents.BIT_MATERIAL))) {
            returnOut();
        }
        if (dirty) {
            dirty = false;
            changed();
        }
    }

    private @Nullable BlockState largest() {
        BlockState best = null;
        int n = 0;
        for (var e : store.entrySet()) if (e.getValue() > n) { n = e.getValue(); best = e.getKey(); }
        return best;
    }

    private void absorbInput() {
        ItemStack in = items.get(IN);
        if (in.isEmpty()) return;
        BlockState m = in.get(ModComponents.BIT_MATERIAL);
        if (m == null) return;
        int took = insert(m, in.getCount());
        if (took > 0) {
            in.shrink(took);
            dirty = true;
        }
    }

    private void returnOut() {
        ItemStack o = items.get(OUT);
        if (o.isEmpty()) return;
        BlockState m = o.get(ModComponents.BIT_MATERIAL);
        items.set(OUT, ItemStack.EMPTY);
        if (m != null) store.merge(m, o.getCount(), Integer::sum);
        dirty = true;
    }

    public void changed() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
        }
    }

    /** Can these bits go in (bit item for hoppers / right-click)? */
    public boolean accepts(ItemStack stack) {
        BlockState m = stack.get(ModComponents.BIT_MATERIAL);
        if (m == null || !stack.is(ModItems.BIT)) return false;
        int have = store.getOrDefault(m, 0);
        if (have == 0 && store.size() >= ChysalisConfig.vaultMaterials) return false;
        return have < ChysalisConfig.vaultCapacity;
    }

    public int signal() {
        int t = total();
        if (t == 0) return 0;
        long cap = (long) ChysalisConfig.vaultCapacity * ChysalisConfig.vaultMaterials;
        return 1 + (int) Math.min(14, t * 14L / Math.max(1, cap));
    }

    // ------------------------------------------------------------------ player actions (server)

    /** Puts a bit stack (or a bag's contents) from the hand into the vault. Returns bits moved. */
    public int storeFrom(ItemStack hand) {
        if (hand.is(ModItems.BIT)) {
            BlockState m = hand.get(ModComponents.BIT_MATERIAL);
            if (m == null) return 0;
            int took = insert(m, hand.getCount());
            hand.shrink(took);
            return took;
        }
        if (hand.is(ModItems.BIT_BAG)) {
            BagContents bag = hand.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
            int moved = 0;
            for (BagContents.Entry e : bag.entries()) {
                int took = insert(e.state(), e.count());
                if (took > 0) {
                    bag = bag.withCount(e.state(), e.count() - took);
                    moved += took;
                }
            }
            hand.set(ModComponents.BAG, bag);
            return moved;
        }
        return 0;
    }

    /** Every loose bit item in the player's inventory goes in. */
    public int storeInventory(Player player) {
        int moved = 0;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(ModItems.BIT)) moved += storeFrom(s);
        }
        inv.setChanged();
        return moved;
    }

    /** Up to one block's worth to the player (bags first). */
    public void takeBits(Player player, BlockState m) {
        int n = extract(m, 4096);
        if (n > 0) BitInventory.give(player, Map.of(m, n));
    }

    // ------------------------------------------------------------------ item form

    /** Contents as an item component (the broken vault keeps them). */
    public BagContents contents() {
        returnOut();
        return BagContents.EMPTY.withEntries(stored(), output);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!stored().isEmpty()) components.set(ModComponents.VAULT, contents());
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        BagContents c = components.get(ModComponents.VAULT);
        if (c != null) {
            store.clear();
            for (BagContents.Entry e : c.entries()) store.merge(e.state(), e.count(), Integer::sum);
            output = c.selectedState();
        }
    }

    @Override
    public void removeComponentsFromTag(ValueOutput output) {
        super.removeComponentsFromTag(output);
        output.discard("bits");
        output.discard("output");
    }

    // ------------------------------------------------------------------ container

    @Override public int getContainerSize() { return SIZE; }
    @Override public boolean isEmpty() { return items.get(IN).isEmpty() && items.get(OUT).isEmpty(); }
    @Override public ItemStack getItem(int slot) { return items.get(slot); }

    @Override
    public ItemStack removeItem(int slot, int count) {
        ItemStack r = ContainerHelper.removeItem(items, slot, count);
        if (!r.isEmpty()) {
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
        items.set(slot, stack);
        if (slot == IN) absorbInput();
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
        return slot == IN && accepts(stack);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUT_SLOTS : IN_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return side != Direction.DOWN && canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side == Direction.DOWN && slot == OUT;
    }

    // ------------------------------------------------------------------ saving / sync

    private static final com.mojang.serialization.Codec<List<BagContents.Entry>> STORE_CODEC = BagContents.Entry.CODEC.listOf();

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
        List<BagContents.Entry> l = new ArrayList<>();
        store.forEach((m, n) -> l.add(new BagContents.Entry(m, n)));
        out.store("bits", STORE_CODEC, l);
        if (output != null) out.store("output", BlockState.CODEC, output);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
        store.clear();
        input.read("bits", STORE_CODEC).ifPresent(l -> l.forEach(e -> store.merge(e.state(), e.count(), Integer::sum)));
        Optional<BlockState> o = input.read("output", BlockState.CODEC);
        output = o.orElse(null);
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
