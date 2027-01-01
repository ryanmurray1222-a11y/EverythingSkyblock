package dev.everythingsb.util;

import bazaarhelper.BazaarData;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Attribute shards from chat. They go straight to your Hunting Box, so they never show up in your inventory or sacks. */
public final class Shards {
    private static final String N = "(?:an? |x?([\\d,]+)x? )?";
    private static final List<Pattern> LINES = List.of(
            Pattern.compile("You caught " + N + "(?:an? )?(.+?) Shards?\\b"),
            Pattern.compile("charmed (?:an? |the )(?<from>.+?) and captured (?:its|([\\d,]+)) Shards?\\b"),
            Pattern.compile("(?:received |and (?=x?\\d))" + N + "(?:an? )?(.+?) Shards?\\b"),
            Pattern.compile("DROP! \\(?" + N + "(.+?) Shards?\\b"));

    /** Item ID -> how many. Empty if the message isn't about getting shards. */
    public static Map<String, Integer> read(String text) {
        if (!text.contains("Shard") || text.contains("Hunting Box") || text.matches("(?s)^[^\\n]{0,40}\\w: .*")) return Map.of();
        Map<String, Integer> out = new HashMap<>();
        for (String line : text.split("\n")) for (Pattern p : LINES) {
            Matcher m = p.matcher(line);
            if (!m.find()) continue;
            boolean charm = p == LINES.get(1);
            String name = charm ? m.group(1) : m.group(2), count = charm ? m.group(2) : m.group(1);
            if (name.split(" ").length > 4) continue;
            out.merge(id(name), count == null ? 1 : Integer.parseInt(count.replace(",", "")), Integer::sum);
            break;
        }
        return out;
    }

    /** "Crow" or "Crow Shard" -> SHARD_CROW. */
    public static String id(String name) {
        String plain = name.replaceAll("^[^A-Za-z]+", "").replaceAll(" Shard$", "").trim();
        String id = "SHARD_" + plain.toUpperCase().replace("'", "").replace(' ', '_').replace('-', '_');
        if (BazaarData.product(id) != null) return id;
        String known = BazaarData.idForName(plain + " Shard");
        return known != null ? known : id;
    }
}
