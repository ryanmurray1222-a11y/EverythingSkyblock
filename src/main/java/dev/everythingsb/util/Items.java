package dev.everythingsb.util;


import java.util.HashMap;
import java.util.Map;

/** Display name -> SkyBlock ID, plus NPC sell prices. Check NPC values in game and add your own. */
public final class Items {
    public static final Map<String, String> IDS = new HashMap<>();
    public static final Map<String, Double> NPC = new HashMap<>();

    static {
        add("Raw Cod", "RAW_FISH", 6);
        add("Raw Fish", "RAW_FISH", 6);
        add("Raw Salmon", "RAW_FISH:1", 10);
        add("Clownfish", "RAW_FISH:2", 20);
        add("Tropical Fish", "RAW_FISH:2", 20);
        add("Pufferfish", "RAW_FISH:3", 15);
        add("Prismarine Shard", "PRISMARINE_SHARD", 5);
        add("Prismarine Crystals", "PRISMARINE_CRYSTALS", 5);
        add("Sponge", "SPONGE", 50);
        add("Lily Pad", "WATER_LILY", 10);
        add("Ink Sac", "INK_SACK", 2);
        add("Clay", "CLAY_BALL", 3);
    }

    private static void add(String name, String id, double npc) {
        IDS.put(name, id);
        NPC.put(id, npc);
    }

    public static String idFor(String name) {
        String plain = name.replaceAll("^[^A-Za-z0-9\\[]+", "").trim();
        if (IDS.containsKey(plain)) return IDS.get(plain);
        String id = plain.toUpperCase().replace("'", "").replace(' ', '_');
        if (id.endsWith("_GEMSTONE")) return id.replace("_GEMSTONE", "_GEM");
        if (id.endsWith("_GOBLIN_EGG")) return "GOBLIN_EGG_" + id.replace("_GOBLIN_EGG", "").replace("ENCHANTED_", "");
        if (id.equals("LAPIS_LAZULI")) return "INK_SACK:4";
        return id;
    }
}
