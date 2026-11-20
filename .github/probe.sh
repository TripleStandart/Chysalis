echo "=== ctors"
for c in FenceGateBlock ButtonBlock LeverBlock PressurePlateBlock LadderBlock FaceAttachedHorizontalDirectionalBlock BasePressurePlateBlock; do
  javap -p -cp "$CP" net.minecraft.world.level.block.$c | grep -E "public|protected" | grep -E "\(|static final" | head -40
done
echo "=== BlockSetType / WoodType"
javap -cp "$CP" net.minecraft.world.level.block.state.properties.BlockSetType | grep "static final" | head
javap -cp "$CP" net.minecraft.world.level.block.state.properties.WoodType | grep "static final" | head -5
echo "=== loot copy components"
javap -cp "$CP" net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction | head -30
unzip -p $(echo "$CP" | tr ':' '\n' | grep -m1 "minecraft-merged\|minecraft-common\|minecraft-.*26" ) data/minecraft/loot_table/blocks/shulker_box.json 2>/dev/null | head -40
for j in $(echo "$CP" | tr ':' '\n'); do unzip -l "$j" 2>/dev/null | grep -q "data/minecraft/loot_table/blocks/shulker_box.json" && { unzip -p "$j" data/minecraft/loot_table/blocks/shulker_box.json; break; }; done
for j in $(echo "$CP" | tr ':' '\n'); do unzip -l "$j" 2>/dev/null | grep -q "assets/minecraft/models/block/orientable_with_bottom.json" && { echo found orientable_with_bottom in $j; break; }; done
