package dev.everythingsb.util;

import bazaarhelper.Recipe;
import java.util.HashMap;
import java.util.Map;

/** Which items are just many of another one pressed together, like Figstone from Enchanted Fig Logs. */
public final class Compacting {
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
