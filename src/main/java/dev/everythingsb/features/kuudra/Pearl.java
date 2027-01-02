package dev.everythingsb.features.kuudra;

import net.minecraft.world.phys.Vec3;

/** Where to aim an ender pearl so it lands on a point. Hypixel moves pearls the 1.8 way: move, then slow down, then fall. */
final class Pearl {
    record Aim(Vec3 look, double ticks) {}

    private static final double SPEED = 1.5, DRAG = 0.99, GRAVITY = 0.03;

    /** How far it gets and how long it takes to fall through a height, or null if it never comes down there. */
    private static double[] fly(double pitch, double drop) {
        double x = 0, y = 0, vx = SPEED * Math.cos(pitch), vy = SPEED * Math.sin(pitch);
        for (int t = 0; t < 300; t++) {
            if (y >= drop && y + vy < drop) {
                double part = (y - drop) / -vy;
                // you end up where the pearl was at the start of that tick: half a tick back, on average
                return new double[] {x + vx * (part - 0.5), t + part};
            }
            x += vx; y += vy;
            vx *= DRAG; vy = vy * DRAG - GRAVITY;
        }
        return null;
    }

    /** The lowest throw that gets there, or null if it's out of reach. */
    static Aim at(Vec3 feet, boolean sneaking, Vec3 target) {
        double dx = target.x - feet.x, dz = target.z - feet.z, far = Math.hypot(dx, dz);
        if (far < 4) return null;
        double drop = target.y - (feet.y + (sneaking ? 1.17 : 1.52)), before = 0;
        boolean first = true;
        for (double deg = -30; deg <= 50; deg += 0.1) {
            double[] hit = fly(Math.toRadians(deg), drop);
            if (hit == null) { first = true; continue; }
            if (!first && before < far && hit[0] >= far || first && Math.abs(hit[0] - far) < 0.3) {
                double flat = Math.cos(Math.toRadians(deg));
                return new Aim(new Vec3(dx / far * flat, Math.sin(Math.toRadians(deg)), dz / far * flat), hit[1]);
            }
            before = hit[0];
            first = false;
        }
        return null;
    }
}
