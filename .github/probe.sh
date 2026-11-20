echo "=== container"
javap -cp "$CP" net.minecraft.world.Container
javap -cp "$CP" net.minecraft.world.WorldlyContainer
javap -cp "$CP" net.minecraft.world.Containers | grep static
echo "=== behaviour analog/remove/destroy/tick"
javap -p -cp "$CP" 'net.minecraft.world.level.block.state.BlockBehaviour' | grep -i "analog\|Removal\|onRemove\|playerWillDestroy\|getTicker\|neighborChanged\|useItemOn\|useWithoutItem"
javap -p -cp "$CP" net.minecraft.world.level.block.BaseEntityBlock | grep -i ticker
javap -p -cp "$CP" net.minecraft.world.level.block.entity.HopperBlockEntity | grep -i "static.*Container\|getContainerAt"
javap -cp "$CP" net.minecraft.world.inventory.AbstractContainerMenu | grep -i redstone
javap -cp "$CP" net.minecraft.world.level.block.entity.BlockEntity | grep -i "preRemove\|removeComponents\|implicit"
