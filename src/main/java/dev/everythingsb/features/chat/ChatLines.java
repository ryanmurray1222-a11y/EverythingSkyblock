package dev.everythingsb.features.chat;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import java.lang.reflect.*;
import java.util.*;

/** Finds which chat message is under the mouse. Looks the chat up by name, so it can say what went wrong. */
public final class ChatLines {
    /** The game's chat, set by ChatComponentMixin and looked up if that didn't happen. */
    public static Object current;
    /** Why the last copy didn't work. */
    static String problem = "";

    static Object chat() throws ReflectiveOperationException {
        if (current == null) current = find(Minecraft.getInstance().gui, 3, new IdentityHashMap<>());
        return current;
    }

    /** The whole message at this screen position, or null. */
    static String at(double x, double y, int screenHeight) {
        problem = "";
        try {
            Object chat = chat();
            if (chat == null) { problem = "the chat wasn't found"; return null; }
            double scale = ((Number) call(chat, "getScale")).doubleValue();
            int lineHeight = ((Number) call(chat, "getLineHeight")).intValue(), perPage = ((Number) call(chat, "getLinesPerPage")).intValue();
            List<?> lines = (List<?>) field(chat, "trimmedMessages");
            int scrolled = ((Number) field(chat, "chatScrollbarPos")).intValue();
            // the newest line ends 40 pixels above the bottom of the screen
            double up = Math.floor((screenHeight - 40) / scale) - y / scale;
            int row = (int) Math.floor(up / lineHeight);
            if (up < 0 || row >= perPage || row + scrolled >= lines.size()) { problem = "no message there"; return null; }
            return ((Component) call(call(lines.get(row + scrolled), "parent"), "content")).getString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            problem = e.getClass().getSimpleName() + " " + e.getMessage();
            current = null;
            return null;
        }
    }

    private static Object find(Object from, int depth, Map<Object, Boolean> seen) throws ReflectiveOperationException {
        if (from == null || seen.put(from, true) != null) return null;
        if (from.getClass().getSimpleName().equals("ChatComponent")) return from;
        if (depth == 0) return null;
        for (Class<?> c = from.getClass(); c != null && c.getName().startsWith("net.minecraft.client"); c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !f.getType().getName().startsWith("net.minecraft.client.gui")) continue;
                f.setAccessible(true);
                Object found = find(f.get(from), depth - 1, seen);
                if (found != null) return found;
            }
        return null;
    }

    static Object call(Object on, String name) throws ReflectiveOperationException {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) for (Method m : c.getDeclaredMethods())
            if (m.getName().equals(name) && m.getParameterCount() == 0) { m.setAccessible(true); return m.invoke(on); }
        throw new NoSuchMethodException(name);
    }

    static Object field(Object on, String name) throws ReflectiveOperationException {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) for (Field f : c.getDeclaredFields())
            if (f.getName().equals(name)) { f.setAccessible(true); return f.get(on); }
        throw new NoSuchFieldException(name);
    }
}
