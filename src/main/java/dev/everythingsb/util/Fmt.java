package dev.everythingsb.util;

public final class Fmt {
    public static String num(double v) {
        double a = Math.abs(v);
        if (a >= 1e9) return String.format("%.2fB", v / 1e9);
        if (a >= 1e6) return String.format("%.2fM", v / 1e6);
        if (a >= 1e3) return String.format("%.1fk", v / 1e3);
        return String.format("%.0f", v);
    }

    public static String item(String id) { return id.replace('_', ' ').toLowerCase(); }
}
