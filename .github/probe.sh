echo "=== ItemStackRenderState"; javap -p -cp "$CP" net.minecraft.client.renderer.item.ItemStackRenderState | head -60
echo "=== ItemModel"; javap -p -cp "$CP" net.minecraft.client.renderer.item.ItemModel
echo "=== ItemModel.Unbaked"; javap -p -cp "$CP" 'net.minecraft.client.renderer.item.ItemModel$Unbaked'
echo "=== ItemModel.BakingContext"; javap -p -cp "$CP" 'net.minecraft.client.renderer.item.ItemModel$BakingContext'
echo "=== SpecialModelWrapper"; javap -p -cp "$CP" net.minecraft.client.renderer.item.SpecialModelWrapper
echo "=== ItemModelResolver"; javap -p -cp "$CP" net.minecraft.client.renderer.item.ItemModelResolver | head -30
echo "=== BlockRenderLayerMap"; for j in $(echo $CP | tr ':' ' '); do jar tf "$j" 2>/dev/null | grep -i 'BlockRenderLayerMap' ; done | sort -u
javap -cp "$CP" net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap 2>&1 | head
echo "=== MutableQuadView ao"; javap -cp "$CP" net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView | grep -i "ambient\|shade\|TriState"
echo "=== TransparentBlock"; javap -cp "$CP" net.minecraft.world.level.block.TransparentBlock | head -5
echo "=== Player tick pose"; javap -c -p -cp "$CP" net.minecraft.world.entity.player.Player | grep -A40 "void updatePlayerPose()" | head -45
javap -c -p -cp "$CP" net.minecraft.world.entity.player.Player | grep -B2 -A2 "updatePlayerPose:()V" | head -20
echo "=== Avatar?"; javap -p -cp "$CP" net.minecraft.world.entity.Avatar 2>&1 | grep -i pose | head
