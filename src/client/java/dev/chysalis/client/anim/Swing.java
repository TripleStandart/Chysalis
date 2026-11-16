package dev.chysalis.client.anim;

import dev.chysalis.Chysalis;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Plays the vanilla arm swing for the local player (which Punchy! and other animation mods pick up).
 * 26.x changed LivingEntity#swing to take a swing-animation argument, so the method is looked up by
 * name at runtime (26.x is not obfuscated): extra boolean parameters get true, other parameters the
 * type's static default instance (a static field of that type, preferring one named DEFAULT).
 */
final class Swing {
    private static Method method;
    private static Object[] extra;
    private static boolean failed;

    private Swing() {}

    static void trigger(InteractionHand hand) {
        var player = Minecraft.getInstance().player;
        if (player == null || failed) return;
        try {
            if (method == null) resolve();
            Object[] args = new Object[extra.length + 1];
            args[0] = hand;
            System.arraycopy(extra, 0, args, 1, extra.length);
            method.invoke(player, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            Chysalis.LOG.warn("Chysalis: arm swing unavailable ({})", e.toString());
        }
    }

    private static void resolve() throws ReflectiveOperationException {
        Method best = null;
        for (Method m : LivingEntity.class.getMethods()) {
            if (!m.getName().equals("swing") || m.getParameterCount() == 0) continue;
            if (m.getParameterTypes()[0] != InteractionHand.class) continue;
            if (best == null || m.getParameterCount() < best.getParameterCount()) best = m;
        }
        if (best == null) throw new NoSuchMethodException("LivingEntity.swing");
        Class<?>[] types = best.getParameterTypes();
        Object[] ex = new Object[types.length - 1];
        for (int i = 1; i < types.length; i++) ex[i - 1] = defaultOf(types[i]);
        method = best;
        extra = ex;
    }

    private static Object defaultOf(Class<?> type) throws ReflectiveOperationException {
        if (type == boolean.class) return true;
        if (type == int.class) return 6;
        if (type == float.class) return 1f;
        if (type.isEnum()) return type.getEnumConstants().length > 1 ? type.getEnumConstants()[1] : type.getEnumConstants()[0];
        Field any = null;
        for (Field f : type.getFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != type) continue;
            if (f.getName().equals("DEFAULT")) return f.get(null);
            if (any == null) any = f;
        }
        if (any != null) return any.get(null);
        throw new NoSuchFieldException("no default for " + type.getName());
    }
}
