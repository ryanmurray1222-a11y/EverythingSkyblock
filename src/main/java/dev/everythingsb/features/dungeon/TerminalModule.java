package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Floor 7 terminals: marks what to click. */
public class TerminalModule implements Module {
    private static final Pattern STARTS = Pattern.compile("^What starts with: '(.)'\\?$"), COLOR = Pattern.compile("^Select all the ([A-Z ]+) items!$");
    private static final List<String> CYCLE = List.of("red", "orange", "yellow", "green", "blue");
    private static final Map<String, String> ODD = Map.of("bone_meal", "white", "lapis_lazuli", "blue", "cocoa_beans", "brown", "ink_sac", "black");
    private final Set<Integer> clicked = new HashSet<>();
    private String title = "";

    @Override public String id() { return "terminals"; }
    @Override public String name() { return "Floor 7 Terminals"; }

    private static String item(ItemStack s) { String id = String.valueOf(s.getItem()); return id.substring(id.indexOf(':') + 1); }

    static String color(String item) {
        if (ODD.containsKey(item)) return ODD.get(item);
        Matcher m = Pattern.compile("^(.+)_(dye|wool|stained_glass|terracotta|concrete|carpet|stained_glass_pane)$").matcher(item);
        return m.matches() ? m.group(1) : "";
    }

    /** Clicks for each pane to reach the same colour in the fewest clicks. Negative means right clicks. */
    static Map<Integer, Integer> same(Map<Integer, Integer> panes) {
        Map<Integer, Integer> best = Map.of();
        int least = Integer.MAX_VALUE;
        for (int target = 0; target < 5; target++) {
            Map<Integer, Integer> clicks = new HashMap<>();
            int sum = 0;
            for (var e : panes.entrySet()) {
                int up = Math.floorMod(target - e.getValue(), 5), n = up <= 2 ? up : up - 5;
                clicks.put(e.getKey(), n);
                sum += Math.abs(n);
            }
            if (sum < least) { least = sum; best = clicks; }
        }
        return best;
    }

    private static void mark(GuiGraphicsExtractor g, Containers.View v, int slot, int color, String text) {
        int x = v.left() + v.slots().get(slot).x, y = v.top() + v.slots().get(slot).y;
        g.fill(x, y, x + 16, y + 16, color & 0xFFFFFF | 0xA0000000);
        var font = Minecraft.getInstance().font;
        if (!text.isEmpty()) g.text(font, text, x + 8 - font.width(text) / 2, y + 4, Ui.WHITE, true);
    }

    @Override
    public boolean slotClick(Containers.View v, ItemStack stack, int button) {
        if (STARTS.matcher(v.title()).matches()) clicked.add(v.indexOf(stack));
        return false;
    }

    @Override
    public void menuUnder(GuiGraphicsExtractor g, Containers.View v, int mouseX, int mouseY) {
        if (!v.title().equals(title)) { title = v.title(); clicked.clear(); }
        Matcher starts = STARTS.matcher(title), color = COLOR.matcher(title);
        boolean letter = starts.matches(), dye = color.matches(), order = title.equals("Click in order!"), same = title.equals("Change all to same color!"),
                panes = title.equals("Correct all the panes!");
        if (!letter && !dye && !order && !same && !panes) return;
        g.nextStratum();
        Map<Integer, Integer> numbers = new TreeMap<>(), colors = new HashMap<>();
        String wanted = dye ? color.group(1).toLowerCase().replace("silver", "light_gray").replace(' ', '_') : "";
        for (int i = 0; i < v.slots().size(); i++) {
            ItemStack s = v.slots().get(i).getItem();
            if (s.isEmpty()) continue;
            String item = item(s);
            boolean inside = i % 9 > 0 && i % 9 < 8 && i >= 9 && i < v.slots().size() - 9;
            if (letter && inside && !clicked.contains(i) && !item.equals("black_stained_glass_pane") && Stacks.name(s).startsWith(starts.group(1))) mark(g, v, i, Ui.GREEN, "");
            if (dye && inside && !s.hasFoil() && color(item).equals(wanted) && !Stacks.name(s).isEmpty()) mark(g, v, i, Ui.GREEN, "");
            if (order && item.equals("red_stained_glass_pane")) numbers.put(s.getCount(), i);
            if (panes && item.equals("red_stained_glass_pane")) mark(g, v, i, Ui.GOLD, "");
            if (same && item.endsWith("_stained_glass_pane") && CYCLE.contains(item.replace("_stained_glass_pane", ""))) colors.put(i, CYCLE.indexOf(item.replace("_stained_glass_pane", "")));
        }
        int n = 0;
        for (var e : numbers.entrySet()) {
            if (n == 3) break;
            mark(g, v, e.getValue(), n == 0 ? Ui.GREEN : n == 1 ? Ui.GOLD : Ui.RED, String.valueOf(e.getKey()));
            n++;
        }
        same(colors).forEach((slot, clicks) -> { if (clicks != 0) mark(g, v, slot, clicks > 0 ? Ui.BLUE : Ui.PURPLE, String.valueOf(clicks)); });
    }
}
