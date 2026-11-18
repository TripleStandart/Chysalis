echo "=== jade api"
J=$(find ~/.gradle -name 'jade-26.3.5*.jar' | grep -v sources | head -1)
echo "jar: $J"
for c in snownee.jade.api.IWailaPlugin snownee.jade.api.IWailaClientRegistration snownee.jade.api.IWailaCommonRegistration \
  snownee.jade.api.IBlockComponentProvider snownee.jade.api.IComponentProvider snownee.jade.api.IToggleableProvider \
  snownee.jade.api.IServerDataProvider snownee.jade.api.BlockAccessor snownee.jade.api.Accessor snownee.jade.api.ITooltip \
  snownee.jade.api.config.IPluginConfig snownee.jade.api.WailaPlugin snownee.jade.api.IJadeProvider snownee.jade.api.ui.IElementHelper; do
  echo "--- $c"; javap -cp "$J:$CP" "$c" 2>&1 | head -60
done
unzip -p "$J" fabric.mod.json 2>/dev/null | head -40 || jar xf "$J" fabric.mod.json
echo "=== GuiGraphicsExtractor / tooltip"
javap -cp "$CP" net.minecraft.client.gui.screens.Screen 2>&1 | grep -i "scroll\|mouse" | head
