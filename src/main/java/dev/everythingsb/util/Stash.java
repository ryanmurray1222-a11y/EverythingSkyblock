package dev.everythingsb.util;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Things that went to your stash because your inventory and sacks were full. Hypixel only says how many there are, not which,
 * so trackers price them like the item you gathered most.
 */
public final class Stash {
    private static final Pattern COUNT = Pattern.compile("You have ([\\d,]+) (items?|materials?) stashed away"),
            ALL = Pattern.compile("(?i)picked up all.*stash"), SOME = Pattern.compile("(?i)picked up ([\\d,]+) items from your (item|material) stash");
    /** Items and materials. -1 until the first message. */
    private static final long[] NOW = {-1, -1}, AT = new long[2];
    private static long joinedAt = System.currentTimeMillis();

    public static void joined() { joinedAt = System.currentTimeMillis(); }

    public static void chat(String text) {
        long time = System.currentTimeMillis();
        Matcher m = COUNT.matcher(text), some = SOME.matcher(text);
        if (m.find()) {
            int k = m.group(2).startsWith("item") ? 0 : 1;
            long n = Long.parseLong(m.group(1).replace(",", ""));
            // the reminder comes every minute, so a first one this late means the stash was empty before
            if (NOW[k] < 0) fresh[k] = time - joinedAt > 120_000;
            NOW[k] = n;
            AT[k] = time;
        } else if (ALL.matcher(text).find()) { NOW[0] = Math.min(NOW[0], 0); NOW[1] = Math.min(NOW[1], 0); }
        else if (some.find()) {
            int k = some.group(2).equalsIgnoreCase("item") ? 0 : 1;
            if (NOW[k] > 0) NOW[k] = Math.max(0, NOW[k] - Long.parseLong(some.group(1).replace(",", "")));
        }
    }
    private static final boolean[] fresh = new boolean[2];

    /** One tracker's share: what was added while it was active. */
    public static final class Share {
        private final long[] seen = {-1, -1};
        private long gained;

        public void reset() { gained = 0; System.arraycopy(NOW, 0, seen, 0, 2); }

        /** Call every tick. Taking things out lowers it again, because those are counted when they reach your inventory or sacks. */
        public void tick(boolean active) {
            for (int k = 0; k < 2; k++) {
                // no reminder for five minutes: it's empty
                if (NOW[k] > 0 && System.currentTimeMillis() - AT[k] > 300_000) NOW[k] = 0;
                if (NOW[k] == seen[k]) continue;
                long from = seen[k] < 0 ? fresh[k] ? 0 : NOW[k] : seen[k];
                if (active || NOW[k] < from) gained = Math.max(0, gained + NOW[k] - from);
                seen[k] = NOW[k];
            }
        }

        public long gained() { return gained; }

        /** At the price of what you gathered most this session. */
        public double value(Map<String, ? extends Number> items, java.util.function.ToDoubleFunction<String> price) {
            if (gained == 0) return 0;
            String most = null;
            for (var e : items.entrySet()) if (most == null || e.getValue().doubleValue() > items.get(most).doubleValue()) most = e.getKey();
            return most == null ? 0 : Math.max(0, price.applyAsDouble(most)) * gained;
        }
    }
}
