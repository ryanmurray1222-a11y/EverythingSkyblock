package dev.everythingsb.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the tab list and scoreboard say right now. Read twice a second. */
public final class Place {
    private static final Pattern PURSE = Pattern.compile("(?:Purse|Piggy): ([\\d,.]+)");
    public static List<String> tab = List.of(), board = List.of();
    public static String area = "Unknown";
    public static boolean dungeon;
    /** -1 while unknown. */
    public static double purse = -1;

    /** What was read in the last lobby doesn't count in this one. */
    public static void forget() { area = "Unknown"; tab = board = List.of(); dungeon = false; }

    public static void read(Minecraft mc) {
        if (mc.getConnection() == null || mc.level == null) return;
        List<PlayerInfo> players = new ArrayList<>(mc.getConnection().getListedOnlinePlayers());
        players.sort(Comparator.comparing((PlayerInfo p) -> p.getTeam() == null ? "" : p.getTeam().getName())
                .thenComparing(p -> p.getProfile().name()));
        List<String> lines = new ArrayList<>();
        for (PlayerInfo p : players) if (p.getTabListDisplayName() != null) lines.add(Stacks.clean(p.getTabListDisplayName().getString()));
        tab = lines;
        List<String> side = new ArrayList<>();
        var scores = mc.level.getScoreboard();
        for (var holder : scores.getTrackedPlayers()) {
            var team = scores.getPlayersTeam(holder.getScoreboardName());
            if (team != null) side.add(Stacks.clean(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString()));
        }
        board = side;
        dungeon = false;
        for (String l : lines) {
            if (l.startsWith("Area:")) area = l.substring(5).trim();
            if (l.startsWith("Dungeon:")) dungeon = true;
        }
        for (String l : side) {
            if (l.contains("The Catacombs")) dungeon = true;
            Matcher m = PURSE.matcher(l);
            if (m.find()) purse = Pet.number(m.group(1));
        }
    }
}
