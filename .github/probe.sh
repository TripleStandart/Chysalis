echo "=== statebase"
javap -cp "$CP" 'net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase' | grep -i "solid\|motion\|blocks"
javap -p -cp "$CP" 'net.minecraft.world.level.levelgen.Heightmap$Types' | head -30
javap -p -c -cp "$CP" 'net.minecraft.world.level.levelgen.Heightmap$Types' | grep -i "invoke" | head -20
