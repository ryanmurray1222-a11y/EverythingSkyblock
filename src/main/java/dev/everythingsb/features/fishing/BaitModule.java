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
    private int inBag = -1, ticks;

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
            if (first != null) Config.INSTANCE.bait = first;
        }
    }

    @Override
    public void chat(Component message, boolean overlay) {
        if (overlay || !Stacks.clean(message.getString()).startsWith("[Sacks]")) return;
        Set<String> texts = new LinkedHashSet<>();
        hovers(message, texts);
        for (String t : texts) for (Matcher m = CHANGE.matcher(t); m.find(); ) {
            String id = Market.idFor(m.group(3));
            if (!bait(id)) continue;
            int n = Integer.parseInt(m.group(2).replace(",", "")) * (m.group(1).equals("-") ? -1 : 1);
            Config.INSTANCE.sacks.computeIfPresent(key(id), (k, have) -> Math.max(0, have + n));
            // what leaves the sack while you fish is what's on the hook
            if (n < 0 && rod()) Config.INSTANCE.bait = id;
        }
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
        if (c.bait.equals("NONE")) text = "Bait: open your fishing bag once";
        else {
            Integer sack = c.sacks.get(key(c.bait));
            text = Market.name(c.bait) + ": " + (sack == null ? "open your sack once" : String.format("%,d", sack)) + (inBag > 0 ? " §7+ " + inBag + " in bag" : "");
        }
        boolean low = c.sacks.getOrDefault(key(c.bait), 1000) < 100;
        g.text(mc.font, text, g.guiWidth() / 2 + 98, g.guiHeight() - 14, low ? Ui.RED : Ui.BLUE, true);
    }
}
