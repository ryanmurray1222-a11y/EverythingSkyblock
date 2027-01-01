package dev.everythingsb.util;

import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Link to your global rank for skills at their highest level. It's only a link: the sites with skill leaderboards need
 * an API key (SkyCrypt) or their permission (Elite SkyBlock) before a mod may read ranks from them.
 */
public final class Ranks {
    private static final Pattern BAR = Pattern.compile("\\+[\\d,.]+ ([A-Z][a-z]+) \\(([^)]+)\\)"),
            TAB = Pattern.compile("(?:^|\\s)([A-Z][a-z]+) \\d+:? .*\\bMAX\\b");
    /** Skills the action bar showed as not finished. */
    private static final Set<String> GOING = new HashSet<>();

    /** At the highest level the action bar has no "needed for next level" part, or shows it as 0. */
    public static void overlay(String text) {
        Matcher m = BAR.matcher(text);
        while (m.find()) {
            String progress = m.group(2);
            if (progress.matches("[\\d,.]+[kKmMbB]?(/0)?")) GOING.remove(m.group(1));
            else if (progress.contains("/") || progress.contains("%")) GOING.add(m.group(1));
        }
    }

    public static void tab(List<String> lines) {
        for (String line : lines) {
            Matcher m = TAB.matcher(line);
            if (m.find()) GOING.remove(m.group(1));
        }
    }

    /** Always shown unless the skill still has levels left. Clickable in the inventory. */
    public static void add(List<Tracker.Row> rows, String skill) {
        var mc = Minecraft.getInstance();
        if (GOING.contains(skill)) return;
        if (!(mc.gui.screen() instanceof InventoryScreen)) {
            rows.add(Tracker.Row.value("Global rank", "link in inventory", Ui.DIM));
            return;
        }
        rows.add(Tracker.Row.value("Global rank", "COPY LINK", Ui.BLUE).onClick(() -> {
            String profile = Config.INSTANCE.profile.replaceAll("@.*", "");
            mc.keyboardHandler.setClipboard("https://eliteskyblock.com/@" + mc.player.getName().getString()
                    + (profile.isEmpty() ? "" : "/" + profile + "/ranks"));
            Commands.say("Copied the link to your ranks. Paste it in your browser.");
        }));
    }
}
