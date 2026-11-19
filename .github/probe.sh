echo "=== turn"
javap -p -cp "$CP" net.minecraft.world.entity.Entity | grep -i " turn\|setYRot\|setXRot"
javap -p -cp "$CP" net.minecraft.client.MouseHandler | head -60
javap -p -c -cp "$CP" net.minecraft.client.MouseHandler | grep -i "invokevirtual.*turn" | head
echo "=== shapes"
javap -p -cp "$CP" 'net.minecraft.world.level.block.state.BlockBehaviour' | grep -i "Shape"
echo "=== section compiler BE"
javap -p -c -cp "$CP" net.minecraft.client.renderer.chunk.SectionCompiler 2>/dev/null | grep -i "invoke.*BlockEntity\|getBlockState" | head
