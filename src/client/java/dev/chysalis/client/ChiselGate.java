package dev.chysalis.client;

import dev.chysalis.Chysalis;
import dev.chysalis.client.render.ModelCheck;
import dev.chysalis.logic.BlockRules;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.net.ToolPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The client-side safety check before a tool touches a plain block for the first time:
 * <ol>
 *   <li>blocks the rules clearly allow or refuse go straight to the server (which answers);</li>
 *   <li>the block's model is compared with its shape ({@link ModelCheck}); a 3D model is refused;</li>
 *   <li>"unsure" blocks (a mod block with behaviour of its own) open a one-time question; the answer
 *       is remembered per block in config/chysalis-block-choices.properties.</li>
 * </ol>
 */
public final class ChiselGate {
    private static final Map<String, Boolean> CHOICES = new ConcurrentHashMap<>();
    private static final Set<Block> AUTO = ConcurrentHashMap.newKeySet();
    private static final Set<Block> SENT = ConcurrentHashMap.newKeySet();

    private ChiselGate() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("chysalis-block-choices.properties");
    }

    public static void init() {
        Path f = file();
        if (Files.exists(f)) {
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(f)) {
                p.load(r);
                for (String k : p.stringPropertyNames()) CHOICES.put(k, "allow".equalsIgnoreCase(p.getProperty(k).trim()));
            } catch (IOException e) {
                Chysalis.LOG.warn("Could not read block choices: {}", e.toString());
            }
        }
        ChiselRules.localVouch = b -> AUTO.contains(b) || Boolean.TRUE.equals(CHOICES.get(BlockRules.id(b)));
    }

    private static void save() {
        Properties p = new Properties();
        CHOICES.forEach((k, v) -> p.setProperty(k, v ? "allow" : "never"));
        try (Writer w = Files.newBufferedWriter(file())) {
            p.store(w, "Chysalis: your answers to 'chisel this unusual block?' (allow / never). Delete a line to be asked again.");
        } catch (IOException e) {
            Chysalis.LOG.warn("Could not save block choices: {}", e.toString());
        }
    }

    public static int choiceCount() {
        return CHOICES.size();
    }

    public static void forgetChoices() {
        CHOICES.clear();
        AUTO.clear();
        save();
    }

    /** New world / server: confirmations have to be sent again. */
    public static void onJoin() {
        SENT.clear();
    }

    private static void vouch(Block block) {
        if (SENT.add(block)) {
            ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.VOUCH, InteractionHand.MAIN_HAND, BuiltInRegistries.BLOCK.getId(block)));
        }
    }

    /** Runs the action if the block at pos may be worked on; may refuse with a message or ask first. */
    public static void run(BlockPos pos, Runnable action) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir() || ChiselRules.isChiseled(state) || ChiselRules.isShaped(state) || ChiselRules.isBeam(state)) {
            action.run();
            return;
        }
        ChiselRules.Verdict v = ChiselRules.verdict(mc.level, pos, state, true);
        if (v.kind() == ChiselRules.Kind.DENY || v.explicit()) {
            action.run(); // the server answers (with the reason, if refused)
            return;
        }
        Block block = state.getBlock();
        ModelCheck.Result model = ModelCheck.check(state, mc.level, pos);
        if (model == ModelCheck.Result.NOT_BOX) {
            ClientCompat.overlay(Component.translatable("chysalis.msg.cant_chisel", Component.translatable("chysalis.why.model")));
            return;
        }
        List<String> flags = new ArrayList<>(v.flags());
        if (model == ModelCheck.Result.UNKNOWN) flags.add("model_unknown");
        // the model check has just proven this one harmless
        if (model == ModelCheck.Result.BOX) flags.remove("see_through");
        Boolean choice = CHOICES.get(BlockRules.id(block));
        if (Boolean.FALSE.equals(choice)) {
            ClientCompat.overlay(Component.translatable("chysalis.msg.never", block.getName()));
            return;
        }
        if (flags.isEmpty() || Boolean.TRUE.equals(choice)) {
            if (v.kind() == ChiselRules.Kind.UNSURE) {
                AUTO.add(block);
                vouch(block);
            }
            action.run();
            return;
        }
        ClientCompat.openScreen(new ConfirmChiselScreen(block, flags, allow -> {
            CHOICES.put(BlockRules.id(block), allow);
            save();
            if (allow) {
                vouch(block);
                action.run();
            }
        }));
    }
}
