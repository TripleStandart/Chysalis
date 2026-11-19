echo "=== BlockStateBase collision"
javap -p -cp "$CP" 'net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase' | grep -i "collision\|large"
echo "=== BlockCollisions"
javap -p -c -cp "$CP" net.minecraft.world.level.BlockCollisions | grep -i "invoke" | grep -i "BlockState\|Shape\|Cursor" | head -20
