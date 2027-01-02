package dev.everythingsb.util;

public final class Fmt {
    public static String num(double v) {
        double a = Math.abs(v);
        if (a >= 1e9) return String.format("%.2fB", v / 1e9);
        if (a >= 1e6) return String.format("%.2fM", v / 1e6);
        if (a >= 1e3) return String.format("%.1fk", v / 1e3);
        return String.format("%.0f", v);
    }

    public static String time(long ms) {
        long s = ms / 1000;
        return String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    /** ROUGH_AMETHYST_GEM -> Rough Amethyst Gem */
    public static String title(String id) {
        if (id.startsWith("SHARD_")) return Market.title(id.substring(6)) + " Shard";
        if (id.startsWith("ENCHANTMENT_")) return Market.title(id.substring(12).replaceFirst("^ULTIMATE_(?!WISE|JERRY)", "")) + " Book";
        return Market.title(id.replace(':', ' '));
    }

    public static String item(String id) { return id.replace('_', ' ').toLowerCase(); }
}
