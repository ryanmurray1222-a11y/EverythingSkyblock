package dev.everythingsb.features.fishing;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** While you hold a rod: which bait you use and how much is left. Counts come from sack menus, the fishing bag and [Sacks] messages. */
public class BaitModule implements Module {
    private static final Pattern STORED = Pattern.compile("^Stored: ([\\d,]+)"), CHANGE = Pattern.compile("([+-])([\\d,]+) (.+? Bait) \\(.*Sack");
    private static int inBag = -1;
    private int ticks;

    // ---- What a cast uses. Sack messages say what was really used but come every 30 seconds, so casts are counted
    // right away and put right when the message arrives.
    /** Casts counted since the last message that said how much bait was used. */
    private static int unsure;
    private static String unsureOf = "";
    /** Casts since the last sack message of any kind, and when that was. */
    private static int casts;
    private static long messageAt, firstCast;
    /** Any sack message this session? Without them there's nothing to check casts against. */
    private static boolean heard;
    /** No bait left your sacks while you kept casting. */
    private static boolean off;

    private static double each() { return Config.INSTANCE.baitUsePercent / 100; }

    static void reset() { unsure = casts = 0; unsureOf = ""; }

    /** You cast your rod. */
    static void cast() {
        String bait = Config.INSTANCE.bait;
        if (casts++ == 0) firstCast = System.currentTimeMillis();
        if (bait.equals("NONE")) return;
        // the fishing bag was seen with bait in it: that gets used first
        if (inBag > 0) { inBag--; FishingTracker.bait(bait, each()); return; }
        if (off) return;
        Integer left = Config.INSTANCE.sacks.get(key(bait));
        if (left != null && left <= 0) { stop(); return; }
        if (!bait.equals(unsureOf)) { unsure = 0; unsureOf = bait; }
        unsure++;
        FishingTracker.bait(bait, each());
        if (left != null) Config.INSTANCE.sacks.put(key(bait), left - 1);
        // catches land in the sacks too, so a minute of casting without any message at all means nothing is used
        if (heard && casts >= 6 && System.currentTimeMillis() - Math.max(messageAt, firstCast) > 75_000) stop();
    }

    /** Takes back what was counted without proof. */
    private static void undo() {
        if (unsure > 0) {
            FishingTracker.bait(unsureOf, -unsure * each());
            int back = unsure;
            Config.INSTANCE.sacks.computeIfPresent(key(unsureOf), (k, have) -> have + back);
        }
        unsure = 0;
    }

    private static void stop() { undo(); off = true; }

    @Override public String id() { return "bait"; }
    @Override public String name() { return "Bait Left"; }

    private static String key(String id) { return Config.INSTANCE.profile + "/" + id; }

    private static boolean bait(String id) { return id.endsWith("_BAIT"); }

    @Override
    public void menuTick(Containers.View v) {
        if (++ticks % 5 != 0) return;
        boolean bag = v.title().contains("Fishing Bag");
        if (!bag && !v.title().contains("Sack")) return;
        int total = 0;
        String first = null;
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            if (s.isEmpty()) continue;
            String name = Stacks.name(s);
            if (!name.endsWith(" Bait")) continue;
            String id = Market.idFor(name);
            if (bag) {
                // bait is taken from the front of the bag
                if (first == null) first = id;
                if (id.equals(first)) total += s.getCount();
                continue;
            }
            for (String l : Stacks.lore(s)) {
                Matcher m = STORED.matcher(l);
                if (m.find()) Config.INSTANCE.sacks.put(key(id), Integer.parseInt(m.group(1).replace(",", "")));
            }
        }
        if (bag) {
            inBag = total;
            off = false;
            if (first != null) Config.INSTANCE.bait = first;
        }
    }

    @Override
    public void chat(Component message, boolean overlay) {
        if (overlay || !Stacks.clean(message.getString()).startsWith("[Sacks]")) return;
        Set<String> texts = new LinkedHashSet<>();
        hovers(message, texts);
        boolean fishing = rod() || casts > 0, used = false;
        heard = true;
        for (String t : texts) for (Matcher m = CHANGE.matcher(t); m.find(); ) {
            String id = Market.idFor(m.group(3));
            if (!bait(id)) continue;
            int n = Integer.parseInt(m.group(2).replace(",", "")) * (m.group(1).equals("-") ? -1 : 1);
            if (n < 0 && fishing) {
                // the real number instead of the counted casts
                undo();
                FishingTracker.bait(id, -n);
                used = true;
                off = false;
                // what leaves the sack while you fish is what's on the hook
                Config.INSTANCE.bait = id;
            }
            Config.INSTANCE.sacks.computeIfPresent(key(id), (k, have) -> Math.max(0, have + n));
        }
        // a few casts, and the sacks say nothing about bait: you aren't using any. The last cast can be too new to show up
        if (!used && casts >= 3 && inBag <= 0) stop();
        casts = 0;
        messageAt = System.currentTimeMillis();
    }

    private static void hovers(Component c, Set<String> out) {
        if (c.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) out.add(show.value().getString().replaceAll("§.", ""));
        for (Component child : c.getSiblings()) hovers(child, out);
    }

    private static boolean rod() {
        var player = Minecraft.getInstance().player;
        if (player == null || player.getMainHandItem() == null) return false;
        return Stacks.id(player.getMainHandItem()).contains("ROD");
    }

    @Override
    public void hud(GuiGraphicsExtractor g, Minecraft mc) {
        Config c = Config.INSTANCE;
        if (!c.baitCount || !rod()) return;
        String text;
        if (off) text = "Not using bait";
        else if (c.bait.equals("NONE")) text = "Bait: open your fishing bag once";
        else {
            Integer sack = c.sacks.get(key(c.bait));
            text = Market.name(c.bait) + ": " + (sack == null ? "open your sack once" : String.format("%,d", sack)) + (inBag > 0 ? " §7+ " + inBag + " in bag" : "");
        }
        boolean low = !off && c.sacks.getOrDefault(key(c.bait), 1000) < 100;
        g.text(mc.font, text, g.guiWidth() / 2 + 98, g.guiHeight() - 14, low ? Ui.RED : Ui.BLUE, true);
    }
}
