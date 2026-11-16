package dev.chysalis.client.anim;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import dev.chysalis.client.ClientBrush;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;

/**
 * First-person tool animations in the spirit of Punchy!: every tool action plays a short, eased motion of
 * the held item (the chisel jabs and recoils, the wrench twists, the shaper scrapes, the stamp lifts and
 * slams, the blueprint flips, the beam tool kicks back, the crowbar levers), and switching to a tool plays
 * a little spin-in. Applied by ItemInHandRendererMixin in camera space, around the hand.
 * Toggle and strength: ClientBrush.animations / animStrength (Mod Menu config screen).
 */
public final class ToolAnimations {
    public enum Kind {
        /** chisel carve: quick jab forward with a hammer-tap recoil */
        CHISEL_TAP(5),
        /** chisel restore / pad add: gentle press in and back */
        CHISEL_PRESS(7),
        /** bits / bag: flick forward */
        PLACE(5),
        /** wrench: twist around the view axis (sign = direction) */
        WRENCH_TURN(8),
        WRENCH_BACK(8),
        /** wrench mirror: flip over */
        WRENCH_FLIP(10),
        /** shaper: sideways scraping arc */
        SHAPER_SCRAPE(10),
        /** stamp copy: lift off the surface */
        STAMP_LIFT(8),
        /** stamp apply: raise, slam, squash */
        STAMP_PRESS(14),
        /** blueprint copy / turn: flip the sheet around */
        BLUEPRINT_FLIP(10),
        /** blueprint place: push forward and settle */
        BLUEPRINT_PLACE(9),
        /** beam tool: recoil kick */
        BEAM_SHOOT(7),
        /** crowbar: hook in, lever back hard */
        CROWBAR_PRY(12),
        /** switching to a tool: spin in from below */
        DRAW(10),
        /** opening a tool's menu: lift it up, turn it over and look at it */
        INSPECT(28);

        final int ticks;

        Kind(int ticks) {
            this.ticks = ticks;
        }
    }

    private static final class Slot {
        Kind kind;
        long startTick;
        float startPartial;
    }

    private static final Slot MAIN = new Slot(), OFF = new Slot();
    /** Punchy! installed (it replaces the vanilla first-person hand drawing). */
    public static final boolean PUNCHY = isLoaded("punchy") || isLoaded("punchy-fpa") || isLoaded("punchy_fpa");

    private static boolean isLoaded(String id) {
        return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(id);
    }

    private ToolAnimations() {}

    private static Slot slot(InteractionHand hand) {
        return hand == InteractionHand.OFF_HAND ? OFF : MAIN;
    }

    private static long now() {
        var mc = Minecraft.getInstance();
        return mc.level == null ? 0 : mc.level.getGameTime();
    }

    /**
     * Feedback for a tool action: our own animation if enabled; the vanilla / Punchy! arm swing when
     * configured (Auto = only while our animations are off).
     */
    public static void play(Kind kind, InteractionHand hand) {
        if (ClientBrush.animations) {
            Slot s = slot(hand);
            s.kind = kind;
            s.startTick = now();
            s.startPartial = 0;
        }
        boolean swing = switch (ClientBrush.armSwing) {
            case 1 -> true;
            case 2 -> false;
            // Auto: Punchy! draws the hands itself, so give it the swing it animates
            default -> !ClientBrush.animations || PUNCHY;
        };
        if (swing && kind != Kind.DRAW && kind != Kind.INSPECT) Swing.trigger(hand);
    }

    public static void stop() {
        MAIN.kind = null;
        OFF.kind = null;
    }

    /**
     * Applies the current animation of a hand to the pose (called at the start of the vanilla arm/item
     * draw, inside a push/pop pair). Coordinates: camera space, x right, y up, -z forward.
     */
    public static void apply(PoseStack ps, InteractionHand hand) {
        if (!ClientBrush.animations) return;
        float partialTick = dev.chysalis.client.ClientCompat.partialTick();
        Slot s = slot(hand);
        if (s.kind == null) return;
        float t = (now() - s.startTick + partialTick) / s.kind.ticks;
        if (t >= 1 || t < 0) {
            s.kind = null;
            return;
        }
        var mc = Minecraft.getInstance();
        boolean rightArm = mc.player == null || (hand == InteractionHand.MAIN_HAND) == (mc.player.getMainArm() == HumanoidArm.RIGHT);
        float side = rightArm ? 1 : -1;
        float k = ClientBrush.animStrength / 100f;
        // pivot near where the hand holds the item
        float px = 0.56f * side, py = -0.52f, pz = -0.72f;
        ps.translate(px, py, pz);
        switch (s.kind) {
            case CHISEL_TAP -> {
                // fast strike (first 35 %), overshoot recoil, settle
                float strike = t < 0.35f ? Ease.outCubic(t / 0.35f) : 1 - Ease.outBack((t - 0.35f) / 0.65f);
                float shake = (float) Math.sin(t * Math.PI * 6) * (1 - t) * 1.5f;
                ps.translate(0, -0.04f * strike * k, -0.16f * strike * k);
                rotX(ps, (-28 * strike + shake) * k);
                rotZ(ps, -6 * side * strike * k);
            }
            case CHISEL_PRESS -> {
                float p = Ease.bell(t);
                ps.translate(0, 0, -0.1f * p * k);
                rotX(ps, -12 * p * k);
            }
            case PLACE -> {
                float p = Ease.bell(t);
                ps.translate(0, 0.03f * p * k, -0.12f * p * k);
                rotX(ps, -18 * p * k);
            }
            case WRENCH_TURN, WRENCH_BACK -> {
                float dir = s.kind == Kind.WRENCH_TURN ? 1 : -1;
                float turn = t < 0.5f ? Ease.outBack(t / 0.5f) : 1 - Ease.inOutCubic((t - 0.5f) / 0.5f);
                ps.translate(0, 0, -0.06f * turn * k);
                rotZ(ps, -70 * dir * side * turn * k);
            }
            case WRENCH_FLIP -> {
                float f = Ease.inOutCubic(t);
                ps.translate(0, 0.08f * Ease.bell(t) * k, 0);
                rotY(ps, 360 * f * side * Math.min(1, k));
            }
            case SHAPER_SCRAPE -> {
                float a = Ease.inOutCubic(t);
                float arc = Ease.bell(t);
                ps.translate((0.12f - 0.24f * a) * side * k, -0.05f * arc * k, -0.1f * arc * k);
                rotY(ps, (25 - 50 * a) * side * k);
                rotX(ps, -20 * arc * k);
            }
            case STAMP_LIFT -> {
                float p = Ease.bell(t);
                ps.translate(0, 0.08f * p * k, 0.04f * p * k);
                rotX(ps, 15 * p * k);
            }
            case STAMP_PRESS -> {
                // wind up, slam onto the block in front (face first), hold with a squash, lift off
                float x, y, z, rot, sq = 1;
                if (t < 0.25f) {
                    float a = Ease.outCubic(t / 0.25f);
                    x = 0; y = 0.07f * a; z = 0.06f * a; rot = 12 * a;
                } else if (t < 0.4f) {
                    float a = Ease.inCubic((t - 0.25f) / 0.15f);
                    x = -0.22f * side * a; y = 0.07f - 0.2f * a; z = 0.06f - 0.4f * a; rot = 12 - 77 * a;
                } else if (t < 0.6f) {
                    float a = (t - 0.4f) / 0.2f;
                    x = -0.22f * side; y = -0.13f; z = -0.34f; rot = -65;
                    sq = 1 - 0.14f * (float) Math.sin(Math.PI * a) * (1 - 0.5f * a);
                    y += 0.01f * (float) Math.sin(a * Math.PI * 4) * (1 - a);
                } else {
                    float a = Ease.outBack((t - 0.6f) / 0.4f);
                    x = -0.22f * side * (1 - a); y = -0.13f * (1 - a); z = -0.34f * (1 - a); rot = -65 * (1 - a);
                }
                ps.translate(x * k, y * k, z * k);
                rotX(ps, rot * Math.min(1.2f, k));
                ps.scale(1 + (1 - sq) * 0.4f, sq, 1 + (1 - sq) * 0.4f);
            }
            case BLUEPRINT_FLIP -> {
                float f = Ease.inOutCubic(t);
                ps.translate(-0.05f * side * Ease.bell(t) * k, 0.1f * Ease.bell(t) * k, 0);
                rotX(ps, -360 * f * Math.min(1, k));
            }
            case BLUEPRINT_PLACE -> {
                float p = t < 0.4f ? Ease.outCubic(t / 0.4f) : 1 - Ease.outBack((t - 0.4f) / 0.6f);
                ps.translate(0, 0.02f * p * k, -0.2f * p * k);
                rotX(ps, -30 * p * k);
            }
            case BEAM_SHOOT -> {
                float kick = t < 0.15f ? Ease.outCubic(t / 0.15f) : 1 - Ease.outCubic((t - 0.15f) / 0.85f);
                ps.translate(0, 0.04f * kick * k, 0.14f * kick * k);
                rotX(ps, 22 * kick * k);
            }
            case CROWBAR_PRY -> {
                // hook in and down, then lever up and back with a jolt
                float rot, z, y;
                if (t < 0.35f) {
                    float a = Ease.outCubic(t / 0.35f);
                    rot = -35 * a; z = -0.14f * a; y = -0.04f * a;
                } else if (t < 0.6f) {
                    float a = Ease.inOutCubic((t - 0.35f) / 0.25f);
                    rot = -35 + 75 * a; z = -0.14f + 0.2f * a; y = -0.04f + 0.1f * a;
                } else {
                    float a = Ease.outBack((t - 0.6f) / 0.4f);
                    rot = 40 * (1 - a); z = 0.06f * (1 - a); y = 0.06f * (1 - a);
                }
                ps.translate(0, y * k, z * k);
                rotX(ps, rot * k);
                rotZ(ps, -10 * side * Ease.bell(t) * k);
            }
            case INSPECT -> {
                // bring it up to the middle, turn it to look at one side, then the other, put it back
                float in = t < 0.2f ? Ease.outCubic(t / 0.2f) : t > 0.8f ? 1 - Ease.inOutCubic((t - 0.8f) / 0.2f) : 1;
                float look = t < 0.2f ? 0 : t > 0.8f ? 0 : (float) Math.sin((t - 0.2f) / 0.6f * Math.PI * 2);
                float k1 = Math.min(1, k);
                ps.translate(-0.28f * side * in * k1, 0.1f * in * k1, 0.08f * in * k1);
                rotY(ps, (-35 * side * in + 40 * look) * k1);
                rotX(ps, (20 * in + 10 * Math.abs(look)) * k1);
                rotZ(ps, 15 * side * in * k1);
            }
            case DRAW -> {
                float a = Ease.outBack(t);
                ps.translate(0, -0.35f * (1 - a) * Math.min(1, k), 0);
                rotY(ps, -180 * side * (1 - Ease.outCubic(t)) * Math.min(1, k));
                rotX(ps, 30 * (1 - a) * Math.min(1, k));
            }
        }
        ps.translate(-px, -py, -pz);
    }

    // 26.3 renamed PoseStack#mulPose(Quaternionf) to rotate; mulPose(Matrix4fc) is stable.
    private static void rotX(PoseStack ps, float deg) {
        ps.mulPose(new Matrix4f().rotationX((float) Math.toRadians(deg)));
    }

    private static void rotY(PoseStack ps, float deg) {
        ps.mulPose(new Matrix4f().rotationY((float) Math.toRadians(deg)));
    }

    private static void rotZ(PoseStack ps, float deg) {
        ps.mulPose(new Matrix4f().rotationZ((float) Math.toRadians(deg)));
    }

    /** Easing curves (t in 0..1). */
    static final class Ease {
        private Ease() {}

        static float outCubic(float t) {
            float u = 1 - t;
            return 1 - u * u * u;
        }

        static float inCubic(float t) {
            return t * t * t;
        }

        static float inOutCubic(float t) {
            return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
        }

        static float outBack(float t) {
            float c1 = 1.70158f, c3 = c1 + 1, u = t - 1;
            return 1 + c3 * u * u * u + c1 * u * u;
        }

        /** 0 -> 1 -> 0 hump. */
        static float bell(float t) {
            return (float) Math.sin(Math.PI * t);
        }
    }
}
