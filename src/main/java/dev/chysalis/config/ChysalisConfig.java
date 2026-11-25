package dev.chysalis.config;

import dev.chysalis.Chysalis;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Server/common settings (Luanti settingtypes.txt equivalents), stored in config/chysalis.properties.
 * A plain properties file keeps the mod free of config-library dependencies.
 */
public final class ChysalisConfig {
    /** true: Chisels&Bits style (carved voxels drop bits, filling costs bits). false: Vintage Story style (free). */
    public static boolean dropBits = true;
    /** Chisel durability in voxel-action batches. */
    public static int chiselUses = 1000;
    /** Bit bag capacity in bits (131072 = 32 blocks). */
    public static int bagCapacity = 131072;
    /** Wrench durability. */
    public static int wrenchUses = 2000;
    /** Block Shaper durability. */
    public static int shaperUses = 500;
    /** Voxel step of stepped shapes: 1 = finest, 2 (default), 4 = chunky. */
    public static int shaperDetail = 2;
    /** Longest beam in blocks. */
    public static int beamMaxLength = 8;
    /** Crowbar durability (one use per beam broken). */
    public static int crowbarUses = 300;

    /** Smooth (non-chiseled) shaper shapes trade bits like chiseling (off: smooth shapes are free). */
    public static boolean shapesUseBits = false;
    /** The Bitcrusher also crushes plain chiselable blocks (into 4096 bits) while it isn't making full blocks. */
    public static boolean crusherPlainBlocks = true;
    /** New Bitcrushers: make full blocks (true) / keep bits; bottom gives bits instead of blocks. */
    public static boolean crusherMakeBlocks = true, crusherBitsOut = false;
    /** Bit Vault: bits per material, number of materials, reach for building from it (0 = off). */
    public static int vaultCapacity = 4096 * 64, vaultMaterials = 32, vaultRange = 6;
    /** Wrench: largest box (blocks per side) that can be moved or turned at once. */
    public static int wrenchMaxBlocks = 8;
    /** Chysalis Wand: most blocks (block modes) and bits (surface mode) per use. */
    public static int wandMaxBlocks = 64, wandMaxBits = 8192;

    private ChysalisConfig() {}

    /** Changes one setting from the in-game config screen and rewrites the file. */
    public static void setShapesUseBits(boolean on) {
        shapesUseBits = on;
        save();
    }

    private static Properties current() {
        Properties p = new Properties();
        p.setProperty("drop_bits", Boolean.toString(dropBits));
        p.setProperty("chisel_uses", Integer.toString(chiselUses));
        p.setProperty("bag_capacity", Integer.toString(bagCapacity));
        p.setProperty("wrench_uses", Integer.toString(wrenchUses));
        p.setProperty("shaper_uses", Integer.toString(shaperUses));
        p.setProperty("shaper_detail", Integer.toString(shaperDetail));
        p.setProperty("beam_max_length", Integer.toString(beamMaxLength));
        p.setProperty("crowbar_uses", Integer.toString(crowbarUses));
        p.setProperty("shapes_use_bits", Boolean.toString(shapesUseBits));
        p.setProperty("crusher_plain_blocks", Boolean.toString(crusherPlainBlocks));
        p.setProperty("crusher_make_blocks", Boolean.toString(crusherMakeBlocks));
        p.setProperty("crusher_bits_out", Boolean.toString(crusherBitsOut));
        p.setProperty("vault_capacity", Integer.toString(vaultCapacity));
        p.setProperty("vault_materials", Integer.toString(vaultMaterials));
        p.setProperty("vault_range", Integer.toString(vaultRange));
        p.setProperty("wrench_max_blocks", Integer.toString(wrenchMaxBlocks));
        p.setProperty("wand_max_blocks", Integer.toString(wandMaxBlocks));
        p.setProperty("wand_max_bits", Integer.toString(wandMaxBits));
        return p;
    }

    private static void save() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("chysalis.properties");
        try (Writer w = Files.newBufferedWriter(file)) {
            current().store(w, "Chysalis settings. drop_bits=false gives Vintage Story style chiseling (no bit drops, no costs)."
                    + " shapes_use_bits=true makes smooth shaper shapes give/take bits.");
        } catch (IOException e) {
            Chysalis.LOG.warn("Could not write {}: {}", file, e.toString());
        }
    }

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("chysalis.properties");
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            } catch (IOException e) {
                Chysalis.LOG.warn("Could not read {}: {}", file, e.toString());
            }
        }
        dropBits = Boolean.parseBoolean(p.getProperty("drop_bits", Boolean.toString(dropBits)));
        chiselUses = intProp(p, "chisel_uses", chiselUses, 10, 100_000);
        bagCapacity = intProp(p, "bag_capacity", bagCapacity, 4096, 4096 * 1024);
        wrenchUses = intProp(p, "wrench_uses", wrenchUses, 1, 1_000_000);
        shaperUses = intProp(p, "shaper_uses", shaperUses, 10, 100_000);
        shaperDetail = intProp(p, "shaper_detail", shaperDetail, 1, 4);
        if (shaperDetail == 3) shaperDetail = 2;
        beamMaxLength = intProp(p, "beam_max_length", beamMaxLength, 1, 32);
        crowbarUses = intProp(p, "crowbar_uses", crowbarUses, 1, 100_000);

        shapesUseBits = Boolean.parseBoolean(p.getProperty("shapes_use_bits", Boolean.toString(shapesUseBits)));
        crusherPlainBlocks = Boolean.parseBoolean(p.getProperty("crusher_plain_blocks", Boolean.toString(crusherPlainBlocks)));
        crusherMakeBlocks = Boolean.parseBoolean(p.getProperty("crusher_make_blocks", Boolean.toString(crusherMakeBlocks)));
        crusherBitsOut = Boolean.parseBoolean(p.getProperty("crusher_bits_out", Boolean.toString(crusherBitsOut)));
        vaultCapacity = intProp(p, "vault_capacity", vaultCapacity, 4096, 4096 * 4096);
        vaultMaterials = intProp(p, "vault_materials", vaultMaterials, 1, 256);
        vaultRange = intProp(p, "vault_range", vaultRange, 0, 32);
        wrenchMaxBlocks = intProp(p, "wrench_max_blocks", wrenchMaxBlocks, 1, 16);
        wandMaxBlocks = intProp(p, "wand_max_blocks", wandMaxBlocks, 1, 1024);
        wandMaxBits = intProp(p, "wand_max_bits", wandMaxBits, 16, 65536);
        save();
    }

    private static int intProp(Properties p, String key, int def, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(key, Integer.toString(def)).trim())));
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
