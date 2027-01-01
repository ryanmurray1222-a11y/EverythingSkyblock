package dev.everythingsb.features.dungeon;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Lines, boxes and labels in the world. Everything shows through walls. */
public final class Draw {
    static void line(Vec3 a, Vec3 b, int color, float width) { Gizmos.line(a, b, color, width).setAlwaysOnTop(); }

    static void path(List<Vec3> points, int color, float width) {
        for (int i = 1; i < points.size(); i++) line(points.get(i - 1), points.get(i), color, width);
    }

    /** From your crosshair. */
    static void pointer(Vec3 to, int color, float partial) {
        var player = Minecraft.getInstance().player;
        line(player.getEyePosition(partial).add(player.getViewVector(partial).scale(2)), to, color, 3);
    }

    static void box(BlockPos p, int color) { box(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1, color); }

    public static void box(double x, double y, double z, double x2, double y2, double z2, int color) {
        double[] xs = {x, x2}, ys = {y, y2}, zs = {z, z2};
        for (double a : ys) for (double b : zs) line(new Vec3(x, a, b), new Vec3(x2, a, b), color, 3);
        for (double a : xs) for (double b : zs) line(new Vec3(a, y, b), new Vec3(a, y2, b), color, 3);
        for (double a : xs) for (double b : ys) line(new Vec3(a, b, z), new Vec3(a, b, z2), color, 3);
    }

    static void label(String text, BlockPos above, int row, int color) { Gizmos.billboardTextOverBlock(text, above, row, color, 0.5f).setAlwaysOnTop(); }
}
