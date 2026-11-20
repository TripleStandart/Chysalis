package dev.chysalis.block;

import dev.chysalis.registry.ModBlockEntities;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.function.Consumer;

/** Bit Vault block (see {@link BitVaultBlockEntity}). Right-click with bits or a Bit Bag stores them; otherwise opens the screen. */
public class BitVaultBlock extends Block implements EntityBlock {
    /** Client hook: open the vault screen (set by the client entry point). */
    public static volatile Consumer<BlockPos> openScreen = pos -> {};

    public BitVaultBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BitVaultBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModBlockEntities.BIT_VAULT) return null;
        return (l, p, s, be) -> BitVaultBlockEntity.tick(l, p, s, (BitVaultBlockEntity) be);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModItems.BIT) && !stack.is(ModItems.BIT_BAG)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (stack.is(ModItems.BIT_BAG) && player.isShiftKeyDown()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof BitVaultBlockEntity be) {
            int n = be.storeFrom(stack);
            if (n > 0) level.playSound(null, pos, SoundEvents.BUNDLE_INSERT, SoundSource.BLOCKS, 0.7f, 0.9f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) openScreen.accept(pos);
        return InteractionResult.SUCCESS;
    }

    /** The vault keeps its bits: the dropped item carries them. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        ItemStack stack = new ItemStack(ModItems.BIT_VAULT);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof BitVaultBlockEntity be && be.total() > 0) {
            stack.set(ModComponents.VAULT, be.contents());
        }
        return List.of(stack);
    }

    /** Creative players breaking a filled vault still get it (like shulker boxes). */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && player.getAbilities().instabuild && level.getBlockEntity(pos) instanceof BitVaultBlockEntity be
                && be.total() > 0) {
            ItemStack stack = new ItemStack(ModItems.BIT_VAULT);
            stack.set(ModComponents.VAULT, be.contents());
            net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof BitVaultBlockEntity be ? be.signal() : 0;
    }
}
