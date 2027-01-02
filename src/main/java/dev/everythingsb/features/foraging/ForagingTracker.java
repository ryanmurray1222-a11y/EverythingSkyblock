package dev.everythingsb.features.foraging;

import dev.everythingsb.core.Keys;
import dev.everythingsb.core.Ui;
import dev.everythingsb.features.gathering.SkillTracker;
import dev.everythingsb.util.*;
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

    /** Galatea (the Moonglade Marsh), Torrhus or the Park. null anywhere else, where wood only moves around. */
    private static String island() {
        String a = Place.area;
        return a.contains("Torrhus") ? "Torrhus" : a.contains("Galatea") || a.contains("Moonglade") ? "Galatea" : a.contains("Park") ? "Park" : null;
    }

    @Override protected boolean here() { return island() != null; }
    @Override public String trackerTitle() { return (island() == null ? "" : island() + " ") + "Foraging"; }

    /** Changing island is changing lobby, so each one has a session of its own. */
    @Override
    protected List<String> counterNames() {
        String island = island();
        if ("Park".equals(island)) return List.of("Foraging XP");
        return List.of("Foraging XP", "HOTF XP", "Tree Gifts", "Torrhus".equals(island) ? "Desert Whispers" : "Forest Whispers", "Forest Essence");
    }

    @Override protected Map<String, String> valued() { return Map.of("Forest Essence", "ESSENCE_FOREST"); }

    private static final Pattern STAT = Pattern.compile("^((?:\\w+ )?Sweep|(?!Mining|Farming|Hunter|Ore|Block|Gemstone)\\w+ Fortune):\\s*([^\\d\\s]*)\\s*([\\d,]+(?:\\.\\d+)?)"),
            DETAILS = Pattern.compile("Sweep Details: ([\\d,.]*\\d)([^\\d\\s]*)"), TREE = Pattern.compile("^\\W*(\\w+) (?:Tree|Wood)\\b.*[Tt]oughness"),
            REST = Pattern.compile("\\w+ (?:Tree|Wood) Toughness:|^\\W*Axe throw: -|^\\W*Wrong Style: -"),
            SWOOP = Pattern.compile("(?is)^\\W*(?:\\[NPC]\\W*)?Swoop: .*(?:sweep|tough|style|throw|logs?\\b|axe)");
    /** Latest value, sum and number of readings. */
    private final Map<String, double[]> stats = new LinkedHashMap<>();
    private double sweepDetails;
    private long detailsAt, giftAt;
    private String sweepIcon = "∮";

    private void reading(String name, double value) {
        double[] s = stats.computeIfAbsent(name, k -> new double[3]);
        s[0] = value;
        s[1] += value;
        s[2]++;
    }

    /** Fortune once a second from /tab. Sweep only until the first sweep details in chat, which say what each throw really had. */
    @Override
    protected void tabLine(String line) {
        Matcher m = STAT.matcher(line);
        if (!counting() || !m.find()) return;
        boolean sweep = m.group(1).endsWith("Sweep");
        if (sweep && detailsAt > 0) return;
        String icon = m.group(2).isEmpty() ? sweep ? "∮" : "☘" : m.group(2), kind = m.group(1).replaceAll("^(Foraging )?(Sweep|Fortune)$|\\s*(Sweep|Fortune)$", "");
        reading((icon + " " + kind).trim(), Pet.number(m.group(3)));
    }

    private long lootAt;
    private String lastShard = "";
    private long lastShardAt;
    private boolean lastLoose;

    /**
     * Tree gifts can hold a shard, such as the Chameleon's. Those lines only name it, without "You caught", and the message
     * about your Hunting Box may be the only other one. So everything that names a shard right after a gift counts, once.
     */
    @Override
    protected Map<String, Integer> shards(String text, String all) {
        long now = System.currentTimeMillis();
        if (all.contains("TREE GIFT")) lootAt = now;
        Map<String, Integer> out = Shards.read(text);
        boolean loose = out.isEmpty() && now - lootAt < 3000;
        if (loose) out = Shards.loose(all);
        if (out.isEmpty()) return out;
        String found = out.toString();
        // the gift and the message after it can both name the same one
        if ((loose || lastLoose) && found.equals(lastShard) && now - lastShardAt < 3000) return Map.of();
        lastLoose = loose;
        lastShard = found;
        lastShardAt = now;
        return out;
    }

    @Override
    public void chat(Component message, boolean overlay) {
        super.chat(message, overlay);
        if (overlay || !counting()) return;
        String all = Stacks.clean(message.getString());
        long now = System.currentTimeMillis();
        if (all.contains("TREE GIFT") && now - giftAt > 300) { giftAt = now; add("Tree Gifts", 1); }
        for (String line : all.split("\n")) {
            Matcher d = DETAILS.matcher(line), t = TREE.matcher(line);
            if (d.find()) {
                sweepDetails = Pet.number(d.group(1));
                if (!d.group(2).isEmpty()) sweepIcon = d.group(2);
                if (detailsAt == 0) stats.keySet().removeIf(k -> k.startsWith("∮") || k.startsWith(sweepIcon));
                detailsAt = now;
                reading(sweepIcon, sweepDetails);
            } else if (t.find() && now - detailsAt < 1000) reading(sweepIcon + " " + t.group(1), sweepDetails);
        }
    }

    @Override
    public boolean hides(Component message) {
        if (!Config.INSTANCE.hideSweep) return false;
        String text = Stacks.clean(message.getString());
        return text.contains("Sweep Details") || REST.matcher(text).find() || SWOOP.matcher(text).find();
    }

    @Override protected void settings(Ui ui) { ui.toggle("Hide sweep details in chat", Config.INSTANCE.hideSweep, () -> Config.INSTANCE.hideSweep = !Config.INSTANCE.hideSweep); }

    @Override public void resetTracker() { super.resetTracker(); stats.clear(); detailsAt = 0; }

    @Override
    protected void extraRows(List<Row> rows) {
        rows.add(Row.line());
        rows.add(Row.section("STATS", "NOW", "AVERAGE"));
        if (stats.isEmpty()) rows.add(Row.tip("Turn on sweep details, or Sweep in the Stats widget in /tab"));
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
