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
    private static final Set<String> MAXED = new HashSet<>();

    /** At the highest level the action bar has no "needed for next level" part, or shows it as 0. */
    public static void overlay(String text) {
        Matcher m = BAR.matcher(text);
        while (m.find()) {
            String progress = m.group(2);
            if (progress.matches("[\\d,.]+[kKmMbB]?(/0)?")) MAXED.add(m.group(1));
            else if (progress.contains("/") || progress.contains("%")) MAXED.remove(m.group(1));
        }
    }

    public static void tab(List<String> lines) {
        for (String line : lines) {
            Matcher m = TAB.matcher(line);
            if (m.find()) MAXED.add(m.group(1));
        }
    }

    /** A clickable line for the inventory, or nothing if the skill isn't maxed. */
    public static void add(List<Tracker.Row> rows, String skill) {
        var mc = Minecraft.getInstance();
        if (!MAXED.contains(skill) || !(mc.gui.screen() instanceof InventoryScreen)) return;
        rows.add(Tracker.Row.value(skill + " global rank", "COPY LINK", Ui.BLUE).onClick(() -> {
            String profile = Config.INSTANCE.profile.replaceAll("@.*", "");
            mc.keyboardHandler.setClipboard("https://eliteskyblock.com/@" + mc.player.getName().getString()
                    + (profile.isEmpty() ? "" : "/" + profile + "/ranks"));
            Commands.say("Copied the link to your ranks. Paste it in your browser.");
        }));
    }
}
