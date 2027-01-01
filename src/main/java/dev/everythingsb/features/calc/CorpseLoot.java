package dev.everythingsb.features.calc;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Says the profit of each corpse you loot, and keeps the lifetime total for the profile. */
public class CorpseLoot implements Module {
    private static final Pattern START = Pattern.compile("^(LAPIS|TUNGSTEN|UMBER|VANGUARD) CORPSE LOOT!?$");
    private static final Pattern AMOUNT = Pattern.compile("^(.+?) x([\\d,]+)$"), BEFORE = Pattern.compile("^\\+?([\\d,]+)x? (.+)$");
    private static final Map<String, String> KEYS = Map.of("TUNGSTEN", "TUNGSTEN_KEY", "UMBER", "UMBER_KEY", "VANGUARD", "SKELETON_KEY");

    private static final class Loot {
        final String type;
        final Map<String, Long> items = new LinkedHashMap<>();
        long last = System.currentTimeMillis();
        boolean closed;
        Loot(String type) { this.type = type; }
    }

    private final List<Loot> waiting = new ArrayList<>();
    private Loot reading;
    private static long resetAsked;

    @Override public String id() { return "corpses"; }
    @Override public String name() { return "Corpse Profit Messages"; }

    @Override
    public void chat(Component message, boolean overlay) {
        if (overlay) return;
        for (String line : message.getString().split("\n")) read(Stacks.clean(line));
    }

    private void read(String line) {
        Matcher start = START.matcher(line);
        if (start.find()) {
            reading = new Loot(start.group(1));
            waiting.add(reading);
            return;
        }
        if (reading == null) return;
        reading.last = System.currentTimeMillis();
        if (line.contains("▬▬▬")) { reading.closed = true; reading = null; return; }
        String item = line.replaceAll("^[^A-Za-z0-9+]+", "").trim();
        // player chat in the middle of the list
        if (item.isEmpty() || item.equalsIgnoreCase("REWARDS") || item.matches("^[^\\n]{0,40}\\w: .*")) return;
        long n = 1;
        Matcher after = AMOUNT.matcher(item), before = BEFORE.matcher(item);
        if (after.find()) { item = after.group(1); n = (long) Pet.number(after.group(2)); }
        else if (before.find()) { item = before.group(2); n = (long) Pet.number(before.group(1)); }
        if (item.matches(".*(Powder|HOTM|HotM|Heart of the Mountain|Mining XP|Experience).*")) return;
        reading.items.merge(item.replaceAll("^Enchanted Book \\((.+)\\)$", "$1"), n, Long::sum);
    }

    @Override
    public void tick(Minecraft mc) {
        for (var it = waiting.iterator(); it.hasNext(); ) {
            Loot l = it.next();
            long age = System.currentTimeMillis() - l.last;
            if (!l.closed && age < 1500) continue;
            if (l == reading) reading = null;
            double loot = 0;
            List<String> unknown = new ArrayList<>();
            for (var e : l.items.entrySet()) {
                double each = Market.sellByName(e.getKey());
                if (each <= 0) unknown.add(e.getKey());
                loot += each * e.getValue();
            }
            String keyId = KEYS.get(l.type);
            double key = keyId == null ? 0 : Market.buy(keyId);
            // prices can still be loading right after you join
            if ((!unknown.isEmpty() || keyId != null && key <= 0) && age < 15_000) continue;
            it.remove();
            if (l.items.isEmpty()) { Commands.say("Couldn't read that corpse's loot, so it isn't in your total."); continue; }
            finish(l.type, loot, key, unknown, keyId != null && key <= 0);
        }
    }

    private static void finish(String type, double loot, double key, List<String> unknown, boolean keyUnknown) {
        double profit = loot - key;
        var stat = Config.INSTANCE.corpseStats.computeIfAbsent(type, k -> new Config.CorpseStat());
        stat.count++;
        stat.loot += loot;
        stat.keys += key;
        Config.INSTANCE.save();
        Commands.say("§f" + Market.title(type) + " corpse: " + signed(profit) + " §7(loot " + Fmt.num(loot)
                + (key > 0 ? ", key " + Fmt.num(key) : keyUnknown ? ", key price unknown" : "") + ")"
                + (unknown.isEmpty() ? "" : " §8no price: " + String.join(", ", unknown)));
    }

    private static String signed(double v) { return v >= 0 ? "§a§l+" + Fmt.num(v) : "§c§l" + Fmt.num(v); }

    /** Lifetime totals for the Corpses tab. */
    static void lifetime(Ui ui) {
        var stats = Config.INSTANCE.corpseStats;
        ui.header("Lifetime corpse profit");
        double total = stats.values().stream().mapToDouble(s -> s.loot - s.keys).sum();
        int count = stats.values().stream().mapToInt(s -> s.count).sum();
        ui.card("All corpses", Fmt.num(total), count == 0 ? "Loot a corpse and it will be added here."
                : count + " looted, " + Fmt.num(total / count) + " each on average", total >= 0 ? Ui.GREEN : Ui.RED, -1);
        for (String type : List.of("LAPIS", "TUNGSTEN", "UMBER", "VANGUARD")) {
            var s = stats.get(type);
            if (s != null) ui.card(Market.title(type), Fmt.num(s.loot - s.keys), s.count + " looted. Loot " + Fmt.num(s.loot)
                    + ", keys " + Fmt.num(s.keys), s.loot >= s.keys ? Ui.GREEN : Ui.RED, -1);
        }
        ui.note("Profile: " + (Config.INSTANCE.profile.isEmpty() ? "not seen yet" : Config.INSTANCE.profile.replaceAll("@.*", ""))
                + ". Prices are from when you looted each corpse. Powder isn't counted as coins.");
        if (count == 0) return;
        boolean sure = System.currentTimeMillis() - resetAsked < 4000;
        ui.button("Reset lifetime total", sure ? "CLICK AGAIN TO ERASE" : "RESET", () -> {
            if (sure) { stats.clear(); resetAsked = 0; }
            else resetAsked = System.currentTimeMillis();
        });
    }
}
