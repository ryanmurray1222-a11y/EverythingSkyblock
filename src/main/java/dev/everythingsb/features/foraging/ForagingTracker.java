package dev.everythingsb.features.foraging;

import dev.everythingsb.core.Keys;
import dev.everythingsb.features.gathering.SkillTracker;
import java.util.*;
import java.util.regex.Pattern;

public class ForagingTracker extends SkillTracker {
    public ForagingTracker() {
        super("foraging", "Foraging", "(\\bAxe\\b|Hew|Treecapitator|Chopper|Splitter)", Keys.PET_FORAGING, Map.of(
                "HOTF XP", Pattern.compile("\\+?([\\d,]+) (?:HOTF|HotF|Heart of the Forest) (?:XP|EXP|Exp)"),
                "Forest Whispers", Pattern.compile("\\+?([\\d,]+) Forest Whispers"),
                "Desert Whispers", Pattern.compile("\\+?([\\d,]+) Desert Whispers"),
                "Forest Essence", Pattern.compile("\\+?([\\d,]+)x? Forest Essence|Forest Essence x([\\d,]+)")),
                List.of("Forest Whispers", "Desert Whispers"));
    }

    @Override
    protected List<String> counterNames() {
        return List.of("Foraging XP", "HOTF XP", "Forest Whispers", "Desert Whispers", "Forest Essence");
    }

    @Override
    protected boolean wanted(String id) {
        return id.contains("LOG") || id.startsWith("FIG") || id.contains("_FIG") || id.contains("MANG")
                || id.contains("HELIX") || id.equals("TENDER_WOOD") || id.equals("STRETCHING_STICKS");
    }
}
