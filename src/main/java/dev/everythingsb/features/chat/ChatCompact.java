package dev.everythingsb.features.chat;

import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import java.lang.reflect.*;
import java.util.*;

/** The same message again within a minute replaces the old one and gets a count, like "(3)". */
public class ChatCompact implements Module {
    private static final class Seen { Component shown; int count; long at; }
    private final Map<String, Seen> seen = new LinkedHashMap<>();
    /** Set if this game version's chat works differently. Messages are left alone then. */
    private boolean broken;

    @Override public String id() { return "chatcompact"; }
    @Override public String name() { return "Combine Repeated Messages"; }

    @Override
    public void init() {
        ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> overlay || broken || !Config.INSTANCE.compactChat
                || Config.INSTANCE.disabled.contains(id()) || !bazaarhelper.BazaarHelper.isOnSkyBlock() ? message : compact(message));
    }

    private Component compact(Component message) {
        String text = Stacks.clean(message.getString());
        // blank lines and separators belong to the message around them
        if (!text.matches("(?s).*[A-Za-z0-9].*")) return message;
        long now = System.currentTimeMillis();
        seen.values().removeIf(s -> now - s.at > 60_000);
        Seen s = seen.get(text);
        if (s == null || !remove(s.shown)) {
            s = new Seen();
            s.shown = message;
            s.count = 1;
            s.at = now;
            seen.put(text, s);
            return message;
        }
        s.count++;
        s.at = now;
        s.shown = Component.empty().append(message).append(Component.literal(" §8(" + s.count + ")"));
        return s.shown;
    }

    /** Takes a message out of the chat. False if it isn't there any more. */
    private boolean remove(Component shown) {
        try {
            Object chat = ChatLines.chat();
            if (chat == null) return false;
            List<?> all = (List<?>) ChatLines.field(chat, "allMessages");
            for (int i = 0; i < Math.min(100, all.size()); i++) {
                Object content = ChatLines.call(all.get(i), "content");
                if (content != shown && !(content instanceof Component c && c.getString().equals(shown.getString()))) continue;
                all.remove(i);
                ChatLines.call(chat, "refreshTrimmedMessages");
                return true;
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            System.err.println("[everythingsb] combining messages: " + e);
            return false;
        }
    }
}
