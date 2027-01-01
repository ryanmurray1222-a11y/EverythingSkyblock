package dev.everythingsb.features.drops;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** After a rare drop, says what it's worth and the Magic Find it dropped with. */
public class DropModule implements Module {
    private static final Pattern DROP = Pattern.compile("^\\W*((?:[A-Z]+ ){1,4}DROP!)\\s+(.+)$");
    private static final Pattern MAGIC = Pattern.compile("([\\d,.]+)%?[^()\\d]*Magic Find");
    private static final double[] MINIMUMS = {0, 100_000, 1_000_000, 10_000_000, 50_000_000};

    private record Pending(String kind, String item, int count, String magic, long at) {}
    private final List<Pending> pending = new ArrayList<>();

    @Override public String id() { return "drops"; }
    @Override public String name() { return "RNG Drop Messages"; }

    @Override
    public void chat(Component message, boolean overlay) {
        if (overlay) return;
        Matcher m = DROP.matcher(Stacks.clean(message.getString()));
        if (!m.find()) return;
        String rest = m.group(2);
        Matcher mf = MAGIC.matcher(rest);
        String magic = mf.find() ? mf.group(1) : null;
        String item = rest.replaceAll("\\([^()]*(Magic Find|Pet Luck|Overbloom)[^()]*\\)", "").trim();
        item = item.replaceAll("^\\((.*)\\)$", "$1").replaceAll("[!.]+$", "").trim();
        int count = 1;
        Matcher n = Pattern.compile("^(\\d+)x (.+)$").matcher(item);
        Matcher after = Pattern.compile("^(.+) x(\\d+)$").matcher(item);
        if (n.find()) { count = Integer.parseInt(n.group(1)); item = n.group(2); }
        else if (after.find()) { count = Integer.parseInt(after.group(2)); item = after.group(1); }
        item = item.replaceAll("^[^A-Za-z0-9\\[]+", "").replaceAll("^\\((.*)\\)$", "$1").trim();
        if (!item.isEmpty()) pending.add(new Pending(m.group(1), item, count, magic, System.currentTimeMillis()));
    }

    @Override
    public void tick(Minecraft mc) {
        for (Pending d : List.copyOf(pending)) {
            long age = System.currentTimeMillis() - d.at();
            double value = Market.sellByName(d.item()) * d.count();
            // give prices a moment to load
            if (value <= 0 && age < 2000) continue;
            pending.remove(d);
            if (value < Config.INSTANCE.dropMinimum) continue;
            mc.player.sendSystemMessage(Component.literal("§3[SE] §d§l" + d.kind() + " §f" + (d.count() > 1 ? d.count() + "x " : "") + d.item()
                    + " §7worth §6" + (value > 0 ? Fmt.num(value) : "unknown")
                    + (d.magic() == null ? "" : " §7with §b" + d.magic() + " Magic Find")));
        }
    }

    /** Hypixel's own line, when this mod's line takes its place. */
    @Override
    public boolean hides(Component message) {
        if (!Config.INSTANCE.replaceDrops || pending.isEmpty() || !DROP.matcher(Stacks.clean(message.getString())).find()) return false;
        Pending d = pending.getLast();
        return Config.INSTANCE.dropMinimum <= 0 || Market.sellByName(d.item()) * d.count() >= Config.INSTANCE.dropMinimum;
    }

    static String minimum() { return Config.INSTANCE.dropMinimum == 0 ? "ALL" : Fmt.num(Config.INSTANCE.dropMinimum) + "+"; }

    /** Settings for the Extras tab. */
    public static void settings(Ui ui) {
        ui.button("Rare drop messages", minimum(), () -> {
            int at = 0;
            for (int i = 0; i < MINIMUMS.length; i++) if (MINIMUMS[i] == Config.INSTANCE.dropMinimum) at = i;
            Config.INSTANCE.dropMinimum = MINIMUMS[(at + 1) % MINIMUMS.length];
        });
        ui.toggle("Hide Hypixel's own drop message", Config.INSTANCE.replaceDrops, () -> Config.INSTANCE.replaceDrops = !Config.INSTANCE.replaceDrops);
    }
}
