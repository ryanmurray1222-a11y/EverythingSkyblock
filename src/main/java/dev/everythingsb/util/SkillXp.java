package dev.everythingsb.util;

import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * XP gained in one skill this session. The action bar says how much each action gave, but messages get skipped or look the same twice.
 * The Skills widget in /tab shows how far into the level you are, so it keeps the total right.
 */
public final class SkillXp {
    /** From each level to the next one. */
    private static final int[] NEED = {50, 125, 200, 300, 500, 750, 1000, 1500, 2000, 3500, 5000, 7500, 10000, 15000, 20000, 30000, 50000, 75000,
            100000, 200000, 300000, 400000, 500000, 600000, 700000, 800000, 900000, 1000000, 1100000, 1200000, 1300000, 1400000, 1500000,
            1600000, 1700000, 1800000, 1900000, 2000000, 2100000, 2200000, 2300000, 2400000, 2500000, 2600000, 2750000, 2900000, 3100000,
            3400000, 3700000, 4000000, 4300000, 4600000, 4900000, 5200000, 5500000, 5800000, 6100000, 6400000, 6700000, 7000000};

    private final String skill;
    private final Pattern bar, tab;
    /** What you gained this session. Only ever grows by what messages add up to, never by where you are in a level. */
    private double gained;
    /** All XP in this skill, and the last time that came from exact numbers. -1 while unknown. */
    private double now = -1, exactTotal = -1;
    /** The last percentage in XP and how far it can be off. The anchor is the first one of an unbroken row, and what was gained by then. */
    private double percentAt = -1, step, anchor = -1, anchorStep, anchorGained;
    private int level = -1;
    private boolean max;
    private double have = -1, need = -1;
    private String last = "";
    private long seenAt, exactAt;
    private double lastGain;

    public SkillXp(String skill) {
        this.skill = skill;
        bar = Pattern.compile("\\+([\\d,.]+) " + skill + " \\(([^)]+)\\)");
        tab = Pattern.compile("\\b" + skill + " (\\d+):? *(?:([\\d.]+)%|MAX)");
    }

    /** Until something says otherwise, you could be anywhere by now. */
    public void reset() { gained = 0; now = percentAt = anchor = have = need = exactTotal = -1; }

    private static double before(int level) {
        double sum = 0;
        for (int i = 0; i < Math.min(level, NEED.length); i++) sum += NEED[i];
        return sum;
    }

    private int level() { return level >= 0 ? level : Config.INSTANCE.skillLevels.getOrDefault(Config.INSTANCE.profile + "/" + skill, -1); }

    /** Also called with what the skills menu shows. */
    public static void saveLevel(String skill, int level) { Config.INSTANCE.skillLevels.put(Config.INSTANCE.profile + "/" + skill, level); }

    /** Reads the action bar. Returns true if you gained something. */
    public boolean bar(String text, boolean paused) {
        Matcher m = bar.matcher(text);
        if (!m.find()) return false;
        double gain = Pet.number(m.group(1)), add = 0;
        long time = System.currentTimeMillis();
        // the game keeps repeating each message, so the same one only counts again after it was gone
        if (!m.group().equals(last) || time - seenAt > 2500) add = gain;
        seenAt = time;
        last = m.group();
        if (gain > 0) lastGain = gain;
        String progress = m.group(2).trim();
        if (progress.matches("[\\d,.]+[kKmM]?/[\\d,.]+[kKmM]?")) {
            String[] part = progress.split("/");
            double total = Pet.number(part[0]), goal = Pet.number(part[1]);
            max = goal == 0;
            if (!part[0].matches(".*[kKmM]")) {
                double start = startOf(goal), whole = start < 0 ? -1 : start + total;
                // messages get skipped, and two exact numbers say what came in between
                double between = whole >= 0 && exactTotal >= 0 ? whole - exactTotal : goal == need && have >= 0 ? total - have : -1;
                // but never more than twenty skipped messages a second
                double most = gain * Math.clamp((time - exactAt) / 50.0 + 2, 2, 200);
                if (between > 0 && between <= most) add = between;
                have = total;
                need = goal;
                exactTotal = whole;
                exactAt = time;
                if (whole >= 0) {
                    for (int i = 0; i < NEED.length; i++) if (NEED[i] == goal) level = i;
                    now = whole;
                }
            }
        } else if (progress.matches("[\\d.]+%") && level() >= 0 && level() < NEED.length) {
            int lv = level();
            double percent = Double.parseDouble(progress.replace("%", ""));
            // a new level starts here before /tab shows it
            if (now >= 0 && lv + 1 < NEED.length && (now - before(lv)) / NEED[lv] > 0.6 && percent < 40) lv++;
            level = lv;
            if (!paused) gained += add;
            percent(lv, progress.replace("%", ""), paused);
            return add > 0;
        }
        if (!paused) gained += add;
        return add > 0;
    }

    /** XP it took to reach the level that needs this much for the next one, or -1. */
    private static double startOf(double goal) {
        double sum = 0;
        for (int n : NEED) { if (n == goal) return sum; sum += n; }
        return -1;
    }

    public void tab(List<String> lines, boolean paused) {
        for (String line : lines) {
            Matcher m = tab.matcher(line);
            if (!m.find()) continue;
            int shown = Integer.parseInt(m.group(1));
            saveLevel(skill, shown);
            max = m.group(2) == null || shown >= NEED.length;
            // right after a level up /tab still shows the old one
            if (shown >= level || System.currentTimeMillis() - exactAt > 60_000) level = shown;
            if (!max && shown == level) percent(level, m.group(2), paused);
            return;
        }
    }

    /** A percentage only fills in what the action bar missed, and never more than could have been missed. */
    private void percent(int level, String text, boolean paused) {
        if (level >= NEED.length || System.currentTimeMillis() - exactAt < 60_000) return;
        int decimals = text.contains(".") ? text.length() - text.indexOf('.') - 1 : 0;
        double size = NEED[level] / 100.0, total = before(level) + Double.parseDouble(text) * size, precision = size / Math.pow(10, decimals);
        double rise = total - percentAt;
        // the action bar and /tab can round differently, so one may be a little behind the other
        if (rise < 0 && rise > -precision - step) return;
        boolean follows = anchor >= 0 && !paused && rise >= 0
                && rise <= Math.max(NEED[level] * (NEED[level] < 100_000 ? 0.5 : 0.05), Math.max(lastGain * 50, precision));
        percentAt = total;
        step = precision;
        if (!follows) { anchor = total; anchorStep = precision; anchorGained = gained; }
        // both ends are rounded
        else gained = Math.max(gained, anchorGained + total - anchor - precision - anchorStep);
        if (exactTotal < 0 || total > now) now = total;
    }

    public double gained() { return gained; }

    /** All XP you have in this skill, or -1. */
    public double total() {
        if (max) return have > 0 && need == 0 ? have : -1;
        return now;
    }

    /** "46 in 1h 12m". */
    public String next(long activeMs) {
        if (max) return "max level";
        double left = now >= 0 ? before(level + 1) - now : need > 0 ? need - have : -1;
        if (left < 0) return "open /skills once";
        double rate = activeMs < 60_000 ? 0 : gained() / activeMs;
        String name = level >= 0 ? level + 1 + " in " : "in ";
        if (rate <= 0) return name + "...";
        long minutes = (long) Math.ceil(left / rate / 60_000);
        return name + (minutes >= 60 ? minutes / 60 + "h " : "") + minutes % 60 + "m";
    }

    /** The lines every tracker shows. */
    public void rows(List<Tracker.Row> rows, long activeMs) {
        if (!max && level() < NEED.length) rows.add(Tracker.Row.value("Next " + skill + " level", next(activeMs), Ui.GREEN));
        if (total() > 0) rows.add(Tracker.Row.value("Total " + skill + " XP", Fmt.num(total()), Ui.BLUE));
    }
}
