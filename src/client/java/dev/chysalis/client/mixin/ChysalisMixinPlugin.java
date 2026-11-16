package dev.chysalis.client.mixin;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Hooks the first-person hand renderer without knowing its method names (26.3 rewrote it as
 * FirstPersonHandsAndItemsRenderer): every method that takes a PoseStack and an InteractionHand (or a
 * HumanoidArm) gets FirstPersonHook.start(poseStack, hand) at its start and FirstPersonHook.end(poseStack)
 * before each return. If nothing matches, the candidate methods are logged so the hook can be fixed.
 */
public class ChysalisMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOG = LoggerFactory.getLogger("chysalis");
    private static final String POSE = "Lcom/mojang/blaze3d/vertex/PoseStack;";
    private static final String HAND = "Lnet/minecraft/world/InteractionHand;";
    private static final String ARM = "Lnet/minecraft/world/entity/HumanoidArm;";
    private static final String HOOK = "dev/chysalis/client/anim/FirstPersonHook";

    @Override
    public void preApply(String targetClassName, ClassNode target, String mixinClassName, IMixinInfo mixinInfo) {
        int hooked = 0;
        List<String> candidates = new ArrayList<>();
        for (MethodNode m : target.methods) {
            if (m.name.startsWith("<") || (m.access & Opcodes.ACC_ABSTRACT) != 0) continue;
            boolean isStatic = (m.access & Opcodes.ACC_STATIC) != 0;
            int slot = isStatic ? 0 : 1, poseSlot = -1, handSlot = -1, armSlot = -1;
            for (Type t : Type.getArgumentTypes(m.desc)) {
                String d = t.getDescriptor();
                if (d.equals(POSE) && poseSlot < 0) poseSlot = slot;
                else if (d.equals(HAND) && handSlot < 0) handSlot = slot;
                else if (d.equals(ARM) && armSlot < 0) armSlot = slot;
                slot += t.getSize();
            }
            if (poseSlot >= 0) candidates.add(m.name + m.desc);
            int hs = handSlot >= 0 ? handSlot : armSlot;
            if (poseSlot < 0 || hs < 0) continue;

            InsnList head = new InsnList();
            head.add(new VarInsnNode(Opcodes.ALOAD, poseSlot));
            head.add(new VarInsnNode(Opcodes.ALOAD, hs));
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "start",
                    "(Lcom/mojang/blaze3d/vertex/PoseStack;Ljava/lang/Object;)V", false));
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                int op = insn.getOpcode();
                if (op >= Opcodes.IRETURN && op <= Opcodes.RETURN) {
                    InsnList tail = new InsnList();
                    tail.add(new VarInsnNode(Opcodes.ALOAD, poseSlot));
                    tail.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "end",
                            "(Lcom/mojang/blaze3d/vertex/PoseStack;)V", false));
                    m.instructions.insertBefore(insn, tail);
                }
            }
            m.instructions.insert(head);
            m.maxStack += 2;
            hooked++;
            LOG.info("Chysalis: tool animations hooked into {}.{}", targetClassName, m.name);
        }
        if (hooked == 0) {
            LOG.warn("Chysalis: no first-person hand method found in {}; tool animations are off. Methods with a PoseStack: {}",
                    targetClassName, candidates);
        }
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
