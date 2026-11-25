echo "=== lambdas"
javap -p -c -cp "$CP" 'net.minecraft.world.level.levelgen.Heightmap$Types' | grep -A14 "lambda\$static\$[01](" 
javap -p -c -cp "$CP" 'net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase' | grep -B2 -A30 "boolean calculateSolid\|boolean blocksMotion\|public boolean isSolid()" | head -80
