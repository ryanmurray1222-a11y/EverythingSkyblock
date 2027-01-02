package dev.everythingsb.core;

import java.util.List;

/** Only one tracker at a time: the one for what you're doing. Its place is kept until it goes away by itself or you're clearly doing something else. */
public final class Focus {
    private static final long SWITCH_AFTER = 20_000;
    private static Tracker current;

    public static void clear() { current = null; }

    static boolean takesOver(Tracker other, Tracker now) { return other.workedAt() - now.workedAt() > SWITCH_AFTER; }

    public static void tick(List<Tracker> trackers) {
        boolean keep = current != null && trackers.contains(current) && current.showing();
        Tracker next = keep ? current : null;
        for (Tracker t : trackers) {
            if (t == next || !t.activity() || !t.showing()) continue;
            if (next == null || (next == current ? takesOver(t, next) : t.workedAt() > next.workedAt())) next = t;
        }
        // nothing going on: remember the last one, for the inventory
        if (next != null) current = next;
    }

    /** False while another tracker is the active one, so the same things aren't counted twice. */
    public static boolean mine(Tracker t) { return current == null || current == t; }

    public static boolean shows(Tracker t) { return !t.activity() || current == t; }
}
