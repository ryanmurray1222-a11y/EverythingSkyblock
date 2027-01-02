package dev.everythingsb.util;

import bazaarhelper.Recipe;
import java.util.HashMap;
import java.util.Map;

/** Which items are just many of another one pressed together, like Figstone from Enchanted Fig Logs. */
public final class Compacting {
    /** What left your inventory or sacks lately, so the same things aren't counted again when they come back in another form or place. */
    public static final class Gone {
        private record Loss(long count, long at) {}
        private final Map<String, Loss> lost = new HashMap<>();
        private final long keepMs;
        public Gone(long keepMs) { this.keepMs = keepMs; }

        public void clear() { lost.clear(); }

        public void add(String id, long n) {
            long now = System.currentTimeMillis();
            lost.values().removeIf(l -> now - l.at() > keepMs);
            if (n > 0) lost.merge(id, new Loss(n, now), (a, b) -> new Loss(a.count() + b.count(), now));
        }

        /** Uses up to n of what's gone and says how many that were. */
        public long take(String id, long n) {
            Loss l = lost.get(id);
            if (l == null || n <= 0 || System.currentTimeMillis() - l.at() > keepMs) return 0;
            long used = Math.min(n, l.count());
            if (used == l.count()) lost.remove(id); else lost.put(id, new Loss(l.count() - used, l.at()));
            return used;
        }
    }

    public record Part(String id, int count) {}
    private static Map<String, Part> parts;

    /** What one of these is compacted from, or null. */
    public static Part from(String id) {
        if (parts == null) {
            parts = new HashMap<>();
            for (Recipe r : Recipe.all()) {
                if (r.count() != 1 || r.ingredients().size() != 1) continue;
                var only = r.ingredients().entrySet().iterator().next();
                parts.putIfAbsent(r.output(), new Part(only.getKey(), only.getValue()));
            }
        }
        return parts.get(id);
    }
}
