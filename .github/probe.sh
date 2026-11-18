echo "=== Player pose"
javap -p -cp "$CP" net.minecraft.world.entity.player.Player | grep -i "pose\|crouch\|swim" 
javap -p -cp "$CP" net.minecraft.world.entity.Entity | grep -i "setPose\|getPose\|refreshDimensions\|canEnterPose"
javap -p -cp "$CP" net.minecraft.world.entity.LivingEntity | grep -i "pose"
javap -p -cp "$CP" net.minecraft.client.player.LocalPlayer | grep -i "pose\|crouch\|swim\|aiStep"
echo "=== conventional glass tags"
for j in $(echo $CP | tr ':' ' '); do jar tf "$j" 2>/dev/null | grep -i 'convention/v2/ConventionalBlockTags' ; done | sort -u
javap -cp "$CP" net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags 2>/dev/null | grep -i glass
