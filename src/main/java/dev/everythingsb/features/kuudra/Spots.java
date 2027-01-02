package dev.everythingsb.features.kuudra;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Fixed places in Kuudra's Hollow. */
final class Spots {
    /** A place where a crate comes up. stand is the block to stand on or etherwarp to, pile the middle of where its crate goes (Square has no pile of its own). */
    enum Spot {
        X("X", -142.5, -151, 18, new BlockPos(-135, 77, -139), new Vec3(-106, 79, -113)),
        SLASH("Slash", -113.5, -68.5, 18, new BlockPos(-114, 77, -69), new Vec3(-98, 79, -99)),
        EQUALS("Equals", -65.5, -87.5, 18, new BlockPos(-66, 76, -87), new Vec3(-106, 79, -99)),
        TRIANGLE("Triangle", -67.5, -122.5, 18, new BlockPos(-68, 77, -123), new Vec3(-94, 79, -106)),
        X_CANNON("X Cannon", -143, -125, 16, new BlockPos(-130, 78, -115), new Vec3(-110, 79, -106)),
        SQUARE("Square", -143, -80, 20, new BlockPos(-140, 78, -91), null),
        SHOP("Shop", -81, -143, 18, new BlockPos(-88, 78, -128), new Vec3(-98, 79, -113));

        final String label;
        final double x, z, radius;
        final BlockPos stand;
        final Vec3 pile;

        Spot(String label, double x, double z, double radius, BlockPos stand, Vec3 pile) {
            this.label = label; this.x = x; this.z = z; this.radius = radius; this.stand = stand; this.pile = pile;
        }

        double distance(double px, double pz) { return Math.hypot(px - x, pz - z); }
    }

    /** The four corners players start at. */
    static final List<Spot> PRES = List.of(Spot.TRIANGLE, Spot.X, Spot.EQUALS, Spot.SLASH);

    /** The pre you're standing at, or null. X is a bigger corner than the others. */
    static Spot preAt(double x, double z) {
        for (Spot s : PRES) if (s.distance(x, z) < (s == Spot.X ? 30 : 15)) return s;
        return null;
    }

    /** Which spot a crate belongs to, or null if it was dragged somewhere else. */
    static Spot crateAt(double x, double z) { return near(x, z, 0); }

    /** Which spot's crate you can reach from here, or null. */
    static Spot playerAt(double x, double z) { return near(x, z, 4); }

    private static Spot near(double x, double z, double more) {
        Spot best = null;
        for (Spot s : Spot.values()) if (s.distance(x, z) < s.radius + more && (best == null || s.distance(x, z) < best.distance(x, z))) best = s;
        return best;
    }

    /** Where to go for your second crate (or your first, if your own corner has none). missing is the one spot of seven without a crate, or null. */
    static Spot second(Spot pre, Spot missing) {
        if (missing == null) return switch (pre) {
            case X -> Spot.X_CANNON;
            case SLASH -> Spot.SQUARE;
            default -> Spot.SHOP;
        };
        if (missing == pre) return Spot.SHOP;
        return switch (pre) {
            case X -> missing == Spot.X_CANNON ? Spot.SQUARE : Spot.X_CANNON;
            case SLASH -> missing == Spot.SQUARE ? Spot.X_CANNON : Spot.SQUARE;
            case EQUALS -> missing == Spot.SQUARE || missing == Spot.X_CANNON ? Spot.SHOP : Spot.SQUARE;
            default -> switch (missing) {
                case SQUARE, X_CANNON -> Spot.SHOP;
                case X, SHOP -> Spot.X_CANNON;
                default -> Spot.SQUARE;
            };
        };
    }

    /** Pods in the stomach. */
    static final BlockPos[] PODS = {new BlockPos(-168, 28, -168), new BlockPos(-153, 27, -173), new BlockPos(-155, 29, -157)};
    static final String[] POD_NAMES = {"Right", "Left", "Back"};
    /** Where a stunner waits out the damage phase on Infernal. */
    static final BlockPos SKIP = new BlockPos(-175, 31, -156);
    /** The edge damage dealers shoot from while waiting for the stun. */
    static final BlockPos[] SHOOT = {new BlockPos(-111, 78, -72), new BlockPos(-111, 78, -73), new BlockPos(-114, 76, -69)};

    static boolean stomach(double x, double y, double z) { return y > 10 && y < 55 && Math.hypot(x + 161, z + 186) < 40; }

    /** Side of the lair Kuudra is on. */
    static String side(double x, double z) {
        if (x < -128) return "RIGHT";
        if (z > -84) return "FRONT";
        if (x > -72) return "LEFT";
        if (z < -132) return "BACK";
        return "";
    }
}
