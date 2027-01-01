package dev.everythingsb.features.inventory;

import net.minecraft.client.gui.screens.Screen;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

/** Where a menu really is, which moves when the recipe book is open. Falls back to the middle of the screen. */
public final class ScreenSpot {
    private static final Map<String, Field> FIELDS = new HashMap<>();

    public static int left(Screen s, int menuWidth) { return read(s, "leftPos", (s.width - menuWidth) / 2); }
    public static int top(Screen s, int menuHeight) { return read(s, "topPos", (s.height - menuHeight) / 2); }

    public static int width(Screen s, int fallback) { return read(s, "imageWidth", fallback); }
    public static int height(Screen s, int fallback) { return read(s, "imageHeight", fallback); }

    private static int read(Screen s, String name, int fallback) {
        try {
            if (!FIELDS.containsKey(name)) {
                Field found = null;
                for (Class<?> c = s.getClass(); c != null && found == null; c = c.getSuperclass())
                    for (Field f : c.getDeclaredFields()) if (f.getName().equals(name) && f.getType() == int.class) found = f;
                if (found != null) found.setAccessible(true);
                FIELDS.put(name, found);
            }
            Field f = FIELDS.get(name);
            return f == null ? fallback : f.getInt(s);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return fallback;
        }
    }
}
