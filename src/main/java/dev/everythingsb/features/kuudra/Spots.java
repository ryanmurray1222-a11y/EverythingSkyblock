package dev.everythingsb.features.kuudra;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Works out places in Kuudra's Hollow from what's there. No positions are built in. */
final class Spots {
    /** Places you can save yourself with /se kuudra mark. */
    enum Mark {
        CORNER("Your corner", "where you start"), CANNON("Cannon", "where you get in"), SHOOT("Shooting spot", "where you wait for the stun"),
        POD("Pod", "look at the one you break"), SKIP("Stomach spot", "where you wait inside Kuudra");
        final String label, hint;
        Mark(String label, String hint) { this.label = label; this.hint = hint; }
    }

    /**
     * The item a giant holds, from the size of its model: giants are zombies six times as big. The hand is six pixels to
     * the right, ten pixels out and twenty-two pixels up, and a pixel is a sixteenth of a block.
     */
    static Vec3 hand(double x, double y, double z, float yaw) {
        double turn = Math.toRadians(yaw), px = 6 / 16.0, right = 6 * px, out = 10 * px, up = 22 * px;
        return new Vec3(x - Math.sin(turn) * out - Math.cos(turn) * right, y + up, z + Math.cos(turn) * out - Math.sin(turn) * right);
    }

    static double flat(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    /**
     * Shares crates out so nobody runs for the same one: again and again, the closest player and crate go together.
     * Returns yours, or null if there are fewer crates than players closer to them.
     */
    static Vec3 yours(Vec3 you, List<Vec3> team, List<Vec3> crates) {
        List<Vec3> players = new ArrayList<>(team), left = new ArrayList<>(crates);
        players.add(you);
        while (!players.isEmpty() && !left.isEmpty()) {
            Vec3 who = null, what = null;
            for (Vec3 p : players) for (Vec3 c : left) if (who == null || flat(p, c) < flat(who, what)) { who = p; what = c; }
            if (who == you) return what;
            players.remove(who);
            left.remove(what);
        }
        return null;
    }

    /** Which way to turn to face something: AHEAD, RIGHT, BEHIND or LEFT. */
    static String turn(float yaw, double dx, double dz) {
        double off = Math.toDegrees(Math.atan2(-dx, dz)) - yaw;
        off = ((off + 180) % 360 + 360) % 360 - 180;
        return Math.abs(off) <= 45 ? "AHEAD" : Math.abs(off) >= 135 ? "BEHIND" : off > 0 ? "RIGHT" : "LEFT";
    }

    static Vec3 middle(BlockPos p) { return new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5); }
}
