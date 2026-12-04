echo "=== hopper"
javap -p -c -cp "$CP" net.minecraft.world.level.block.entity.HopperBlockEntity | grep -E "^  (private|public|protected|static)|removeItem|invokestatic|invokevirtual.*addItem" | head -120
echo "=== max stack"
javap -p -c -cp "$CP" net.minecraft.core.component.DataComponents | grep -B2 -A6 "MAX_STACK_SIZE" | head -40
javap -p -c -cp "$CP" net.minecraft.world.item.ItemStack | grep -E "intRange|99|CODEC" | head -20
javap -p -cp "$CP" net.minecraft.world.item.Item | grep -iE "stack|MAX" | head
echo "=== spreading"
javap -p -cp "$CP" net.minecraft.world.level.block.SpreadingSnowyDirtBlock | head -30
javap -p -cp "$CP" net.minecraft.world.level.block.Block | grep -iE "randomTick|isRandomlyTicking" ; javap -p -cp "$CP" net.minecraft.world.level.block.state.BlockBehaviour | grep -iE "randomTick|isRandomlyTicking"
javap -p -cp "$CP" net.minecraft.world.level.lighting.LightEngine | grep -i "getLightBlockInto\|static" | head
