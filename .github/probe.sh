echo "=== layer maps"; for j in $(echo $CP | tr ':' ' '); do jar tf "$j" 2>/dev/null | grep -iE 'LayerMap|RenderTypes?Map|ChunkSectionLayer' ; done | sort -u | head -20
javap -p -cp "$CP" net.minecraft.client.renderer.ItemBlockRenderTypes 2>&1 | head -30
for c in $(for j in $(echo $CP | tr ':' ' '); do jar tf "$j" 2>/dev/null | grep -iE 'fabric.*LayerMap.*\.class$' | grep -v '\$'; done | sort -u | sed 's/\.class$//; s#/#.#g'); do echo "--- $c"; javap -cp "$CP" $c; done
echo "=== LevelRenderer allChanged"; javap -cp "$CP" net.minecraft.client.renderer.LevelRenderer | grep -i "allChanged\|setSectionDirty\|setBlocksDirty"
echo "=== BlockModel json render type?"; javap -p -cp "$CP" net.minecraft.client.renderer.block.model.BlockModel 2>&1 | head -30
