package dev.chysalis.client.mixin;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Empty mixin: it only makes ChysalisMixinPlugin see the first-person hand renderer
 * (26.3: FirstPersonHandsAndItemsRenderer; before: ItemInHandRenderer), where the plugin inserts
 * the FirstPersonHook calls by parameter types rather than by method name.
 */
@Mixin(targets = {"net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer",
        "net.minecraft.client.renderer.ItemInHandRenderer"})
public abstract class FirstPersonHandsMixin {
}
