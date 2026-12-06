package dev.chysalis.logic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.chysalis.Chysalis;
import dev.chysalis.net.SkillsPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * What each player may do with each tool, and how "natural" (unsteady) their hand is: from
 * {@code config/chysalis-skills.json}, with tiers unlocked by stages (History Stages, vanilla entity tags
 * {@code tag:x}, advancements {@code advancement:ns:path}, or any provider an add-on registers).
 * Checked on the server for every action; the client gets the result to grey out what's locked.
 */
public final class Skills {
    private Skills() {}

    /** The tools, in the order they are synced. */
    public enum Tool {
        CHISEL(List.of("carve", "add", "extrude", "pad")),
        BITS(List.of("place", "extrude")),
        SHAPER(List.of("smooth", "stepped")),
        STAMP(List.of("copy", "carve", "reset", "texture")),
        WAND(List.of("blocks", "mirror", "surface", "thicken")),
        WRENCH(List.of("turn", "mirror", "move", "box")),
        BEAM(List.of("place")),
        BLUEPRINT(List.of("copy", "place"));

        public final List<String> modes;

        Tool(List<String> modes) {
            this.modes = modes;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Tool byIndex(int i) {
            Tool[] v = values();
            return i >= 0 && i < v.length ? v[i] : null;
        }
    }

    /**
     * Effective rules of one tool for one player. Null sets mean "everything". natural is the intensity
     * (0-100) the rules give; locked means the player can't choose their own.
     */
    public record Skill(boolean allowed, Set<Integer> sizes, Set<String> shapes, Set<String> modes, int natural, boolean locked) {
        public static final Skill OPEN = new Skill(true, null, null, null, 0, false);

        public boolean size(int s) { return sizes == null || sizes.contains(s); }
        /** Shape ids, or "group:<name>" for a whole Shaper group (slopes, curves, roofs ...). */
        public boolean shape(String s) {
            if (shapes == null) return true;
            String id = s.toLowerCase(Locale.ROOT);
            if (shapes.contains(id)) return true;
            for (var g : dev.chysalis.voxel.ShapeExpr.GROUPS.entrySet()) {
                if (g.getValue().contains(id) && shapes.contains("group:" + g.getKey())) return true;
            }
            return false;
        }
        public boolean mode(String m) { return modes == null || modes.contains(m); }

        /** The allowed size closest to (at most) the wanted one, or the smallest allowed, or -1. */
        public int fitSize(int want, int[] all) {
            if (size(want)) return want;
            int best = -1;
            for (int s : all) if (size(s) && s <= want) best = s;
            if (best < 0) for (int s : all) if (size(s)) return s;
            return best;
        }

        JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("allowed", allowed);
            if (sizes != null) o.add("sizes", ints(sizes));
            if (shapes != null) o.add("shapes", strings(shapes));
            if (modes != null) o.add("modes", strings(modes));
            o.addProperty("natural", natural);
            o.addProperty("locked", locked);
            return o;
        }

        public static Skill fromJson(JsonObject o) {
            return new Skill(!o.has("allowed") || o.get("allowed").getAsBoolean(), intSet(o.get("sizes")),
                    stringSet(o.get("shapes")), stringSet(o.get("modes")),
                    o.has("natural") ? clampNatural(o.get("natural").getAsInt()) : 0,
                    o.has("locked") && o.get("locked").getAsBoolean());
        }
    }

    /** One tier: overrides that apply once all its stages are reached. Null fields leave the value alone. */
    private record Tier(List<String> stages, Boolean allowed, Set<Integer> sizes, Set<String> shapes, Set<String> modes,
                        Integer natural, Boolean locked) {
        Skill over(Skill s) {
            return new Skill(allowed != null ? allowed : s.allowed(), sizes != null ? sizes : s.sizes(),
                    shapes != null ? shapes : s.shapes(), modes != null ? modes : s.modes(),
                    natural != null ? natural : s.natural(), locked != null ? locked : s.locked());
        }
    }

    private record Rules(Tier base, List<Tier> tiers) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile Map<Tool, Rules> rules = new HashMap<>();
    private static volatile int checkEvery = 40;
    /** Stage providers by prefix ("tag", "advancement", "hs" ...); "" = plain names. */
    private static final Map<String, BiPredicate<ServerPlayer, String>> PROVIDERS = new ConcurrentHashMap<>();
    /** Per player, per tool: the intensity they chose (-1 = not chosen). */
    private static final Map<UUID, int[]> CHOSEN = new ConcurrentHashMap<>();
    /** Last synced text per player (resent when it changes). */
    private static final Map<UUID, String> SENT = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------ stages

    public static void registerProvider(String prefix, BiPredicate<ServerPlayer, String> provider) {
        PROVIDERS.put(prefix.toLowerCase(Locale.ROOT), provider);
    }

    static boolean has(ServerPlayer player, String stage) {
        stage = stage.trim();
        if (stage.isEmpty()) return true;
        boolean negate = stage.startsWith("!");
        if (negate) stage = stage.substring(1).trim();
        boolean v = hasPlain(player, stage);
        return negate != v;
    }

    private static boolean hasPlain(ServerPlayer player, String stage) {
        int colon = stage.indexOf(':');
        if (colon > 0) {
            BiPredicate<ServerPlayer, String> p = PROVIDERS.get(stage.substring(0, colon).toLowerCase(Locale.ROOT));
            if (p != null) return safe(p, player, stage.substring(colon + 1));
        }
        // plain names: History Stages if present, else a vanilla entity tag
        BiPredicate<ServerPlayer, String> hs = PROVIDERS.get("hs");
        if (hs != null && HistoryStages.PRESENT) return safe(hs, player, stage);
        return player.entityTags().contains(stage);
    }

    private static boolean safe(BiPredicate<ServerPlayer, String> p, ServerPlayer player, String s) {
        try {
            return p.test(player, s);
        } catch (RuntimeException | LinkageError e) {
            Chysalis.LOG.warn("Chysalis skills: stage check {} failed", s, e);
            return false;
        }
    }

    static {
        registerProvider("tag", (p, s) -> p.entityTags().contains(s));
        registerProvider("advancement", (p, s) -> {
            var id = net.minecraft.resources.Identifier.tryParse(s);
            if (id == null) return false;
            var adv = p.level().getServer().getAdvancements().get(id);
            return adv != null && p.getAdvancements().getOrStartProgress(adv).isDone();
        });
        if (HistoryStages.PRESENT) registerProvider("hs", HistoryStages::has);
    }

    // ------------------------------------------------------------------ rules

    /** The effective rules of a tool for a player. */
    public static Skill of(ServerPlayer player, Tool tool) {
        Rules r = rules.get(tool);
        if (r == null) return Skill.OPEN;
        Skill s = r.base().over(Skill.OPEN);
        for (Tier t : r.tiers()) {
            boolean all = true;
            for (String st : t.stages()) {
                if (!has(player, st)) {
                    all = false;
                    break;
                }
            }
            if (all) s = t.over(s);
        }
        return s;
    }

    /** Intensity used for the player's next action with this tool. */
    public static int natural(ServerPlayer player, Tool tool) {
        Skill s = of(player, tool);
        if (s.locked()) return s.natural();
        int[] c = CHOSEN.get(player.getUUID());
        int v = c == null ? -1 : c[tool.ordinal()];
        return v >= 0 ? v : s.natural();
    }

    /** Client asked for its own intensity (refused while the rules lock it). */
    public static void choose(ServerPlayer player, Tool tool, int value) {
        if (tool == null) return;
        if (of(player, tool).locked()) {
            ServerCompat.actionBar(player, Component.translatable("chysalis.msg.natural_locked"));
            return;
        }
        int[] c = CHOSEN.computeIfAbsent(player.getUUID(), k -> {
            int[] a = new int[Tool.values().length];
            java.util.Arrays.fill(a, -1);
            return a;
        });
        c[tool.ordinal()] = value < 0 ? -1 : clampNatural(value);
        sync(player, true);
    }

    /**
     * May the player use this tool (and mode / shape)? Tells them why not. Size is checked by the callers
     * (they pick the closest allowed size instead of refusing).
     */
    public static boolean allow(ServerPlayer player, Tool tool, String mode, String shape) {
        Skill s = of(player, tool);
        String why = null;
        if (!s.allowed()) why = "chysalis.msg.skill_tool";
        else if (mode != null && !s.mode(mode)) why = "chysalis.msg.skill_mode";
        else if (shape != null && !s.shape(shape)) why = "chysalis.msg.skill_shape";
        if (why == null) return true;
        ServerCompat.actionBar(player, Component.translatable(why,
                Component.translatable("chysalis.skill.tool." + tool.key()),
                mode == null ? "" : mode, shape == null ? "" : shape.toLowerCase(Locale.ROOT)));
        return false;
    }

    /** A random source for natural chiseling. */
    public static RandomSource random(ServerPlayer player) {
        return player.getRandom();
    }

    // ------------------------------------------------------------------ sync

    /** Server tick: resend each player's rules when they changed (stages are polled, any stage mod works). */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % checkEvery != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p, false);
    }

    public static void sync(ServerPlayer player, boolean force) {
        JsonObject o = new JsonObject();
        int[] c = CHOSEN.get(player.getUUID());
        for (Tool t : Tool.values()) {
            JsonObject j = of(player, t).toJson();
            j.addProperty("mine", c == null ? -1 : c[t.ordinal()]);
            o.add(t.key(), j);
        }
        String text = o.toString();
        if (!force && text.equals(SENT.get(player.getUUID()))) return;
        SENT.put(player.getUUID(), text);
        if (ServerPlayNetworking.canSend(player, SkillsPayload.TYPE)) ServerPlayNetworking.send(player, new SkillsPayload(text));
    }

    public static void forget(UUID id) {
        SENT.remove(id);
    }

    public static void joined(ServerPlayer player) {
        SENT.remove(player.getUUID());
        sync(player, true);
    }

    // ------------------------------------------------------------------ config file

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("chysalis-skills.json");
    }

    public static void load() {
        Path f = file();
        try {
            if (!Files.exists(f)) Files.writeString(f, defaultText(), StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            if (upgrade(root)) {
                Files.writeString(f, GSON.toJson(root), StandardCharsets.UTF_8);
                Chysalis.LOG.info("Chysalis: added new tool modes to {}", f);
            }
            parse(root);
        } catch (IOException | RuntimeException e) {
            Chysalis.LOG.warn("Chysalis: could not read {} ({}), every tool is open", f, e.toString());
            rules = new HashMap<>();
        }
        SENT.clear();
    }

    /** File format version; files without it are from 0.4 - 0.7.1. */
    static final int VERSION = 2;
    /** Modes added after a version, per tool: older files get them added wherever the tool's other modes are listed. */
    private static final Map<Integer, Map<String, List<String>>> ADDED = Map.of(
            2, Map.of("stamp", List.of("texture")));

    /**
     * Files written before a mode existed list a tool's modes without it, which would lock the new mode for
     * everyone. Adds such modes to every "modes" list of that tool (the base and each tier). True if changed.
     */
    static boolean upgrade(JsonObject root) {
        int from = root.has("version") ? root.get("version").getAsInt() : 1;
        if (from >= VERSION) return false;
        JsonObject tools = root.has("tools") ? root.getAsJsonObject("tools") : new JsonObject();
        for (int v = from + 1; v <= VERSION; v++) {
            for (var e : ADDED.getOrDefault(v, Map.of()).entrySet()) {
                if (!tools.has(e.getKey())) continue;
                JsonObject t = tools.getAsJsonObject(e.getKey());
                addModes(t, e.getValue());
                if (t.has("stages")) for (JsonElement tier : t.getAsJsonArray("stages")) {
                    if (tier.isJsonObject()) addModes(tier.getAsJsonObject(), e.getValue());
                }
            }
        }
        root.addProperty("version", VERSION);
        return true;
    }

    private static void addModes(JsonObject o, List<String> modes) {
        if (!o.has("modes") || !o.get("modes").isJsonArray()) return;
        JsonArray a = o.getAsJsonArray("modes");
        for (String m : modes) {
            boolean has = false;
            for (JsonElement x : a) has |= x.getAsString().equalsIgnoreCase(m) || x.getAsString().equals("*");
            if (!has) a.add(m);
        }
    }

    static void parse(JsonObject root) {
        checkEvery = root.has("check_every_ticks") ? Math.max(5, root.get("check_every_ticks").getAsInt()) : 40;
        Map<Tool, Rules> out = new HashMap<>();
        JsonObject tools = root.has("tools") ? root.getAsJsonObject("tools") : new JsonObject();
        for (Tool t : Tool.values()) {
            if (!tools.has(t.key())) continue;
            JsonObject o = tools.getAsJsonObject(t.key());
            List<Tier> tiers = new ArrayList<>();
            if (o.has("stages")) for (JsonElement e : o.getAsJsonArray("stages")) tiers.add(tier(e.getAsJsonObject()));
            out.put(t, new Rules(tier(o), tiers));
        }
        rules = out;
    }

    private static Tier tier(JsonObject o) {
        List<String> stages = new ArrayList<>();
        if (o.has("stage")) {
            JsonElement s = o.get("stage");
            if (s.isJsonArray()) for (JsonElement e : s.getAsJsonArray()) stages.add(e.getAsString());
            else stages.add(s.getAsString());
        }
        return new Tier(stages, o.has("allowed") ? o.get("allowed").getAsBoolean() : null, intSet(o.get("sizes")),
                stringSet(o.get("shapes")), stringSet(o.get("modes")),
                o.has("natural") ? clampNatural(o.get("natural").getAsInt()) : null,
                o.has("locked") ? o.get("locked").getAsBoolean() : null);
    }

    private static String defaultText() {
        JsonObject root = new JsonObject();
        root.addProperty("_help", "Per tool: allowed, sizes [1,2,4,8,16], shapes, modes, natural (0-100: how unsteady the hand is), "
                + "locked (players can't change their natural intensity). \"stages\": tiers applied in order once all their "
                + "\"stage\" entries are reached; a tier only changes the fields it lists. Stage names: plain = History Stages "
                + "(or a vanilla /tag if it is not installed), tag:name, advancement:namespace:path, hs:name, !name = not reached. "
                + "Missing lists mean everything. Shaper shapes: shape ids (slope, curve_concave, cove_corner_in ...) or whole groups "
                + "(group:basic, group:slopes, group:sloped_walls, group:corners, group:roofs, group:curves, group:round, group:stairs, "
                + "group:walls); \"full\" is the restore entry. Reload with /chysalis skills reload.");
        root.addProperty("version", VERSION);
        root.addProperty("check_every_ticks", 40);
        JsonObject tools = new JsonObject();
        for (Tool t : Tool.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("allowed", true);
            o.addProperty("natural", 0);
            o.addProperty("locked", false);
            o.add("modes", strings(new LinkedHashSet<>(t.modes)));
            o.add("stages", new JsonArray());
            tools.add(t.key(), o);
        }
        JsonObject example = new JsonObject();
        example.addProperty("stage", "tag:apprentice_carver");
        example.add("sizes", ints(new LinkedHashSet<>(List.of(4, 8, 16))));
        example.addProperty("natural", 40);
        example.addProperty("locked", true);
        tools.getAsJsonObject("chisel").add("_example_stage", example);
        JsonObject shaperExample = new JsonObject();
        shaperExample.addProperty("stage", "tag:mason");
        shaperExample.add("shapes", strings(new LinkedHashSet<>(List.of("full", "group:slopes", "group:stairs", "group:corners"))));
        tools.getAsJsonObject("shaper").add("_example_stage", shaperExample);
        root.add("tools", tools);
        return GSON.toJson(root);
    }

    // ------------------------------------------------------------------ helpers

    static int clampNatural(int v) {
        return Math.max(0, Math.min(100, v));
    }

    private static JsonArray ints(Set<Integer> s) {
        JsonArray a = new JsonArray();
        s.forEach(a::add);
        return a;
    }

    private static JsonArray strings(Set<String> s) {
        JsonArray a = new JsonArray();
        s.forEach(a::add);
        return a;
    }

    private static Set<Integer> intSet(JsonElement e) {
        if (e == null || !e.isJsonArray()) return null;
        Set<Integer> s = new LinkedHashSet<>();
        for (JsonElement x : e.getAsJsonArray()) s.add(x.getAsInt());
        return s;
    }

    private static Set<String> stringSet(JsonElement e) {
        if (e == null || !e.isJsonArray()) return null;
        Set<String> s = new LinkedHashSet<>();
        for (JsonElement x : e.getAsJsonArray()) {
            String v = x.getAsString().toLowerCase(Locale.ROOT);
            if (v.equals("*")) return null;
            s.add(v);
        }
        return s;
    }

    /** History Stages (net.bananemdnsa.historystages), looked up by reflection: no compile dependency. */
    static final class HistoryStages {
        static final boolean PRESENT;
        private static final java.lang.reflect.Method FOR, INDIVIDUAL, GLOBAL;

        static {
            java.lang.reflect.Method f = null, i = null, g = null;
            boolean ok = false;
            if (FabricLoader.getInstance().isModLoaded("historystages")) {
                try {
                    Class<?> c = Class.forName("net.bananemdnsa.historystages.api.stage.StageStates");
                    for (java.lang.reflect.Method m : c.getMethods()) {
                        Class<?>[] ps = m.getParameterTypes();
                        if (ps.length != 2 || ps[0] != String.class) continue;
                        switch (m.getName()) {
                            case "isUnlockedFor" -> f = m;
                            case "isUnlockedIndividual" -> { if (ps[1].isAssignableFrom(ServerPlayer.class)) i = m; }
                            case "isUnlockedGlobal" -> { if (ps[1].isAssignableFrom(net.minecraft.server.level.ServerLevel.class)) g = m; }
                            default -> { }
                        }
                    }
                    ok = f != null || i != null || g != null;
                    if (ok) Chysalis.LOG.info("Chysalis: History Stages found, plain stage names in chysalis-skills.json use it");
                } catch (ClassNotFoundException | LinkageError e) {
                    Chysalis.LOG.info("Chysalis: History Stages is installed but its API was not found ({})", e.toString());
                }
            }
            PRESENT = ok;
            FOR = f;
            INDIVIDUAL = i;
            GLOBAL = g;
        }

        static boolean has(ServerPlayer player, String stage) {
            try {
                if (FOR != null) return (Boolean) FOR.invoke(null, stage, player);
                if (INDIVIDUAL != null && (Boolean) INDIVIDUAL.invoke(null, stage, player)) return true;
                return GLOBAL != null && (Boolean) GLOBAL.invoke(null, stage, player.level());
            } catch (ReflectiveOperationException e) {
                return false;
            }
        }
    }
}
