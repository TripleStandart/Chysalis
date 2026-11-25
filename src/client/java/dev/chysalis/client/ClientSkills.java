package dev.chysalis.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.chysalis.logic.Skills;
import dev.chysalis.net.ToolPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

import java.util.EnumMap;
import java.util.Map;

/** The local player's tool rules as the server sent them (to grey out what's locked) and the Natural button. */
public final class ClientSkills {
    private ClientSkills() {}

    private static final Map<Skills.Tool, Skills.Skill> RULES = new EnumMap<>(Skills.Tool.class);
    private static final Map<Skills.Tool, Integer> MINE = new EnumMap<>(Skills.Tool.class);
    /** Intensities the Natural button steps through. */
    private static final int[] STEPS = {0, 10, 25, 50, 75, 100};

    public static void receive(String json) {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            for (Skills.Tool t : Skills.Tool.values()) {
                if (!o.has(t.key())) continue;
                JsonObject j = o.getAsJsonObject(t.key());
                RULES.put(t, Skills.Skill.fromJson(j));
                MINE.put(t, j.has("mine") ? j.get("mine").getAsInt() : -1);
            }
        } catch (RuntimeException e) {
            dev.chysalis.Chysalis.LOG.warn("Chysalis: bad skills packet", e);
        }
    }

    public static void clear() {
        RULES.clear();
        MINE.clear();
    }

    public static Skills.Skill of(Skills.Tool t) {
        return RULES.getOrDefault(t, Skills.Skill.OPEN);
    }

    public static int natural(Skills.Tool t) {
        Skills.Skill s = of(t);
        int mine = MINE.getOrDefault(t, -1);
        return s.locked() || mine < 0 ? s.natural() : mine;
    }

    /** "Natural: 25%" button; steps through the intensities, disabled while the rules lock it. */
    public static Button naturalButton(Skills.Tool tool, int x, int y, int w, Runnable after) {
        int now = natural(tool);
        Component label = Component.translatable("chysalis.natural.button",
                now == 0 ? Component.translatable("chysalis.natural.off") : Component.literal(now + "%"));
        Button b = Button.builder(label, btn -> {
            int next = STEPS[0];
            for (int s : STEPS) if (s > now) { next = s; break; }
            MINE.put(tool, next);
            ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.SKILL_NATURAL, InteractionHand.MAIN_HAND, tool.ordinal(), next));
            if (after != null) after.run();
        }).bounds(x, y, w, 20).tooltip(Tooltip.create(Component.translatable(
                of(tool).locked() ? "chysalis.natural.locked" : "chysalis.natural.tip"))).build();
        b.active = !of(tool).locked();
        return b;
    }
}
