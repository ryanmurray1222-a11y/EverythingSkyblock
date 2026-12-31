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
        return IDS.getOrDefault(name, name.toUpperCase().replace("'", "").replace(' ', '_'));
    }
}
