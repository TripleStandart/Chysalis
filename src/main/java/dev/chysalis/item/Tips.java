package dev.chysalis.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Tooltip helper: control lines item.chysalis.&lt;name&gt;.tip1..n in grey. */
final class Tips {
    private Tips() {}

    static void lines(String item, int n, Consumer<Component> tooltip) {
        for (int i = 1; i <= n; i++) {
            tooltip.accept(Component.translatable("item.chysalis." + item + ".tip" + i).withStyle(ChatFormatting.GRAY));
        }
    }
}
