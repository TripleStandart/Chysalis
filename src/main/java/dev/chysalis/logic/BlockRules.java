package dev.chysalis.logic;

import dev.chysalis.Chysalis;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The world owner's block list, config/chysalis-blocks.properties: {@code modid:block=allow|deny}.
 * It overrides the automatic detection. Edited by hand, with /chysalis block ..., and automatically
 * when a block causes an error while being chiseled (it is then denied).
 */
public final class BlockRules {
    private static final Map<String, Boolean> RULES = new ConcurrentHashMap<>();

    private BlockRules() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("chysalis-blocks.properties");
    }

    public static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    public static void load() {
        RULES.clear();
        Path f = file();
        if (!Files.exists(f)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f)) {
            p.load(r);
            for (String k : p.stringPropertyNames()) {
                String v = p.getProperty(k).trim();
                if (v.equalsIgnoreCase("allow")) RULES.put(k, true);
                else if (v.equalsIgnoreCase("deny")) RULES.put(k, false);
            }
        } catch (IOException e) {
            Chysalis.LOG.warn("Could not read chysalis-blocks.properties: {}", e.toString());
        }
    }

    /** TRUE = always chiselable, FALSE = never, null = automatic. */
    public static Boolean get(Block block) {
        return RULES.isEmpty() ? null : RULES.get(id(block));
    }

    /** rule: TRUE allow, FALSE deny, null back to automatic. */
    public static void set(Block block, Boolean rule) {
        if (rule == null) RULES.remove(id(block));
        else RULES.put(id(block), rule);
        Properties p = new Properties();
        RULES.forEach((k, v) -> p.setProperty(k, v ? "allow" : "deny"));
        try (Writer w = Files.newBufferedWriter(file())) {
            p.store(w, "Chysalis block list: modid:block=allow|deny (overrides the automatic detection)");
        } catch (IOException e) {
            Chysalis.LOG.warn("Could not save chysalis-blocks.properties: {}", e.toString());
        }
    }
}
