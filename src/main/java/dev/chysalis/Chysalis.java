package dev.chysalis;

import dev.chysalis.command.ChysalisCommands;
import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.logic.ToolGuards;
import dev.chysalis.net.ChysalisNetworking;
import dev.chysalis.registry.ModBlockEntities;
import dev.chysalis.registry.ModBlocks;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import dev.chysalis.registry.ModTab;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Chysalis: chisels and bits for Minecraft (Fabric). Physalis + chisel.
 * Port of the Luanti mod {@code chisel_bits}; see FEATURE_SPEC.md in the project for the spec.
 */
public final class Chysalis implements ModInitializer {
    public static final String MOD_ID = "chysalis";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ChysalisConfig.load();
        dev.chysalis.logic.Skills.load();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(dev.chysalis.logic.Skills::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> dev.chysalis.logic.HeightmapFix.runServer());
        ModComponents.init();
        ModBlocks.init();
        ModItems.init();
        ModBlockEntities.init();
        ModTab.init();
        dev.chysalis.logic.BlockRules.load();
        dev.chysalis.beam.BeamRegistry.init();
        ChysalisNetworking.init();
        ToolGuards.init();
        ChysalisCommands.init();
        LOG.info("Chysalis loaded - happy chiseling");
    }
}
