package dev.everythingsb.util;

import net.minecraft.client.Minecraft;

/** Arrow and distance to a spot, relative to where you're looking. */
public final class Nav {
    private static final String ARROWS = "↑↗→↘↓↙←↖";

    public static double distance(double x, double y, double z) {
        var p = Minecraft.getInstance().player;
        double dx = x - p.getX(), dy = y - p.getY(), dz = z - p.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static String to(double x, double y, double z) {
        var p = Minecraft.getInstance().player;
        double yaw = Math.toDegrees(Math.atan2(-(x - p.getX()), z - p.getZ()));
        int step = Math.floorMod((int) Math.round((yaw - p.getYRot()) / 45), 8);
        double up = y - p.getY();
        return ARROWS.charAt(step) + (up > 3 ? " up" : up < -3 ? " down" : "") + " " + (int) distance(x, y, z) + "m";
    }
}
