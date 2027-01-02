package dev.everythingsb.features.mining;

import net.minecraft.core.particles.ParticleTypes;
import java.util.ArrayList;
import java.util.List;

/** Finds where a Wishing Compass points. One trail gives a direction, and where two of them from different spots meet is the place. */
public final class Compass {
    record Line(double[] from, double[] to) {}
    private static final List<double[]> trail = new ArrayList<>();
    private static long usedAt, lastAt;
    private static double[] eye = new double[3];

    static void used(double x, double y, double z) {
        trail.clear();
        usedAt = System.currentTimeMillis();
        eye = new double[] {x, y, z};
    }

    private static double distance(double[] a, double[] b) { return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2])); }

    /** type is compared as it comes, so this costs nothing for all the other particles. */
    public static void particle(Object type, double x, double y, double z) {
        if (type != ParticleTypes.HAPPY_VILLAGER) return;
        long now = System.currentTimeMillis();
        if (now - usedAt > 5000) return;
        double[] at = {x, y, z};
        // gemstones and crops sparkle green too, so each one has to continue the line
        if (distance(at, trail.isEmpty() ? eye : trail.getLast()) > (trail.isEmpty() ? 5 : 2)) return;
        trail.add(at);
        lastAt = now;
    }

    /** The finished trail, once. */
    static Line finished() {
        if (trail.isEmpty() || System.currentTimeMillis() - lastAt < 500) return null;
        Line line = trail.size() >= 8 && distance(trail.getFirst(), trail.getLast()) >= 3 ? new Line(trail.getFirst(), trail.getLast()) : null;
        trail.clear();
        return line;
    }

    /** Where two lines come closest to each other, or null if they don't meet ahead of you. */
    static double[] meet(Line a, Line b) {
        double[] u = direction(a), v = direction(b), w = new double[3];
        for (int i = 0; i < 3; i++) w[i] = a.from()[i] - b.from()[i];
        double uv = dot(u, v), uw = dot(u, w), vw = dot(v, w), bottom = 1 - uv * uv;
        // nearly the same direction: a tiny error would move the result by a lot
        if (bottom < 0.002) return null;
        double s = (uv * vw - uw) / bottom, t = (vw - uv * uw) / bottom;
        if (s < 0 || t < 0) return null;
        double[] p = new double[3], q = new double[3], middle = new double[3];
        for (int i = 0; i < 3; i++) {
            p[i] = a.from()[i] + u[i] * s;
            q[i] = b.from()[i] + v[i] * t;
            middle[i] = (p[i] + q[i]) / 2;
        }
        return distance(p, q) > 10 ? null : middle;
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double[] direction(Line l) {
        double d = distance(l.from(), l.to());
        return new double[] {(l.to()[0] - l.from()[0]) / d, (l.to()[1] - l.from()[1]) / d, (l.to()[2] - l.from()[2]) / d};
    }
}
