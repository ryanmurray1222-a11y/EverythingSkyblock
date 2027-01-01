package dev.everythingsb.features.tree;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shows perk levels on the Heart of the Mountain and Forest, and remembers them for the Upgrades tab. */
public class TreeModule implements Module {
    private static final Pattern LEVEL = Pattern.compile("^Level (\\d+)(?:/(\\d+))?$"), TIER = Pattern.compile("^Tier (\\d+)$");
    private int ticks;

    @Override public String id() { return "trees"; }
    @Override public String name() { return "Perk Levels on Trees"; }

    private static String tree(String title) {
        return title.contains("Heart of the Mountain") ? "HOTM" : title.contains("Heart of the Forest") ? "HOTF" : null;
    }

    /** Level, maximum (same as the level once maxed) and what the next level costs. Null if it isn't a perk. */
    private static Config.Perk read(ItemStack s) {
        if (s.isEmpty()) return null;
        List<String> lore = Stacks.lore(s);
        boolean locked = lore.stream().anyMatch(l -> l.equals("Click to unlock!") || l.startsWith("Requires "));
        Config.Perk p = new Config.Perk();
        p.locked = locked;
        int cost = lore.indexOf("Cost");
        if (cost >= 0) {
            List<String> lines = new ArrayList<>();
            for (int i = cost + 1; i < lore.size() && !lore.get(i).isEmpty(); i++) lines.add(lore.get(i));
            p.cost = String.join(" + ", lines);
        }
        Matcher m = lore.isEmpty() ? null : LEVEL.matcher(lore.getFirst());
        if (m != null && m.matches()) {
            p.level = locked ? 0 : Integer.parseInt(m.group(1));
            p.max = m.group(2) == null ? p.level : Integer.parseInt(m.group(2));
            return p;
        }
        boolean perk = locked || lore.contains("ENABLED") || lore.contains("DISABLED") || lore.contains("SELECTED") || lore.contains("Click to select!");
        if (!perk) return null;
        p.level = locked ? 0 : 1;
        p.max = 1;
        return p;
    }

    @Override
    public void menuTick(Containers.View v) {
        String tree = tree(v.title());
        if (tree == null || ++ticks % 5 != 0) return;
        var perks = Config.INSTANCE.progress.trees.computeIfAbsent(tree, k -> new HashMap<>());
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            Matcher t = s.isEmpty() ? null : TIER.matcher(Stacks.name(s));
            if (t != null && t.matches()) {
                if (tree.equals("HOTM") && Stacks.lore(s).contains("UNLOCKED"))
                    Config.INSTANCE.progress.hotmTier = Math.max(Config.INSTANCE.progress.hotmTier, Integer.parseInt(t.group(1)));
                continue;
            }
            Config.Perk p = read(s);
            if (p != null) perks.put(Stacks.name(s), p);
        }
    }

    @Override
    public void menuOverlay(GuiGraphicsExtractor g, Containers.View v, ItemStack hovered, int mouseX, int mouseY) {
        if (!Config.INSTANCE.treeLevels || tree(v.title()) == null) return;
        var font = Minecraft.getInstance().font;
        g.nextStratum();
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            Config.Perk p = read(s);
            // perks without levels don't need a number
            if (p == null || p.locked || p.max == 1 && !Stacks.lore(s).getFirst().startsWith("Level")) continue;
            String text = String.valueOf(p.level);
            float scale = 0.75f;
            g.pose().pushMatrix();
            g.pose().translate(v.left() + slot.x + 17 - font.width(text) * scale, v.top() + slot.y + 10);
            g.pose().scale(scale, scale);
            g.text(font, text, 0, 0, p.level >= p.max ? Ui.GREEN : Ui.GOLD, true);
            g.pose().popMatrix();
        }
    }
}
