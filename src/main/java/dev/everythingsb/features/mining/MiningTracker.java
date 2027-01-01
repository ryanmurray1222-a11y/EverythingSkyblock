package dev.everythingsb.features.mining;

import dev.everythingsb.core.Keys;
import dev.everythingsb.features.gathering.SkillTracker;
import java.util.*;
import java.util.regex.Pattern;

/** Mining profit, measured from what you actually gather. */
public class MiningTracker extends SkillTracker {
    private static final List<String> MATERIALS = List.of("MITHRIL", "TITANIUM", "GEM", "GLACITE", "TUNGSTEN",
            "UMBER", "HARD_STONE", "COBBLESTONE", "COAL", "IRON", "GOLD", "DIAMOND", "REDSTONE", "INK_SACK:4",
            "LAPIS", "EMERALD", "QUARTZ", "OBSIDIAN", "END_STONE", "GLOWSTONE", "GOBLIN_EGG", "TREASURITE",
            "SLUDGE", "SCRAP", "NETHERRACK", "SAND", "ICE");

    public MiningTracker() {
        super("mining", "Mining", "(Drill|Pickaxe|Gauntlet|Stonk|Pickonimbus|Chisel)", Keys.PET_MINING,
                Map.of("HOTM XP", Pattern.compile("\\+?([\\d,]+) (?:HOTM|HotM|Heart of the Mountain) (?:XP|EXP|Exp)")),
                List.of("Mithril Powder", "Gemstone Powder", "Glacite Powder"));
    }

    @Override
    protected List<String> counterNames() {
        return List.of("Mining XP", "HOTM XP", "Mithril Powder", "Gemstone Powder", "Glacite Powder");
    }

    @Override public int accent() { return dev.everythingsb.core.Ui.BLUE; }

    @Override
    protected boolean wanted(String id) {
        if (id.contains("DRILL") || id.contains("PICKAXE") || id.contains("GAUNTLET") || id.contains("ARMOR")
                || id.endsWith("_SWORD")) return false;
        for (String m : MATERIALS) {
            // short words must match a whole part of the ID, so ICE doesn't match SPICE
            boolean hit = m.length() <= 4 ? Arrays.asList(id.split("[_:]")).contains(m) : id.contains(m);
            if (hit) return true;
        }
        return false;
    }
}
