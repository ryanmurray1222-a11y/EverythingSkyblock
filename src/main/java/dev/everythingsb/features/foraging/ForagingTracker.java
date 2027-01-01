package dev.everythingsb.features.foraging;

import dev.everythingsb.core.Keys;
import dev.everythingsb.core.Ui;
import dev.everythingsb.features.gathering.SkillTracker;
import dev.everythingsb.util.Pet;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.regex.Matcher;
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

    @Override protected Map<String, String> valued() { return Map.of("Forest Essence", "ESSENCE_FOREST"); }

    private static final Pattern STAT = Pattern.compile("^((?:\\w+ )?Sweep|(?!Mining|Farming|Hunter|Ore|Block|Gemstone)\\w+ Fortune):\\D*([\\d,]+(?:\\.\\d+)?)"),
            DETAILS = Pattern.compile("Sweep Details: ([\\d,.]*\\d)"), TREE = Pattern.compile("^\\W*(\\w+) (?:Tree|Wood)\\b.*[Tt]oughness");
    /** Latest value, sum and number of readings. */
    private final Map<String, double[]> stats = new LinkedHashMap<>();
    private double sweepDetails;
    private long detailsAt;

    private void reading(String name, double value) {
        double[] s = stats.computeIfAbsent(name, k -> new double[3]);
        s[0] = value;
        s[1] += value;
        s[2]++;
    }

    /** Read once a second, so each second of chopping counts the same. */
    @Override
    protected void tabLine(String line) {
        Matcher m = STAT.matcher(line);
        if (counting() && m.find()) reading(m.group(1), Pet.number(m.group(2)));
    }

    /** With sweep details on, the chat says how much Sweep a throw had and which tree it hit. */
    @Override
    public void chat(Component message, boolean overlay) {
        super.chat(message, overlay);
        if (overlay || !counting()) return;
        for (String line : message.getString().replaceAll("§.", "").split("\n")) {
            Matcher d = DETAILS.matcher(line), t = TREE.matcher(line);
            if (d.find()) { sweepDetails = Pet.number(d.group(1)); detailsAt = System.currentTimeMillis(); }
            else if (t.find() && System.currentTimeMillis() - detailsAt < 1000) reading(t.group(1) + " tree Sweep", sweepDetails);
        }
    }

    @Override public void resetTracker() { super.resetTracker(); stats.clear(); }

    @Override
    protected void extraRows(List<Row> rows) {
        rows.add(Row.line());
        rows.add(Row.section("STATS", "NOW", "AVERAGE"));
        if (stats.isEmpty()) rows.add(Row.tip("Turn on Sweep and Fortune in the Stats widget in /tab"));
        stats.forEach((name, s) -> rows.add(Row.stat(name, String.format("%,.0f", s[0]), String.format("%,.0f", s[1] / s[2]), Ui.GREEN)));
    }

    @Override
    protected boolean wanted(String id) {
        // swapping tools or armour isn't a gain
        if (id.matches(".*(_AXE|_HEW|_CHOPPER|_HELMET|_CHESTPLATE|_LEGGINGS|_BOOTS|_LOCKET|_GRIPPERS|_VINE)")) return false;
        return id.contains("LOG") || id.startsWith("FIG") || id.contains("_FIG") || id.contains("MANG")
                || id.contains("HELIX") || id.equals("TENDER_WOOD") || id.equals("STRETCHING_STICKS");
    }
}
