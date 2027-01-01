package dev.everythingsb.features.ah;

import dev.everythingsb.core.Containers;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import java.lang.reflect.*;
import java.util.*;

/** The search sign: recognises it, and fills it in with what was picked on the search screen. */
public final class SearchSign {
    private static final int LINE = 15;
    /** What happened with the last sign, for /se debug. */
    public static String last = "none seen";

    private static boolean wanted(List<String> lines) {
        String title = Containers.lastTitle;
        boolean menu = System.currentTimeMillis() - Containers.lastOpen < 5000 && (title.contains("Auction") || title.startsWith("Bazaar"));
        // other signs in these menus ask for prices and amounts
        boolean query = lines.isEmpty() ? Containers.lastClick.endsWith("on Search") : lines.stream().anyMatch(l -> l.toLowerCase().contains("query"));
        last = "after \"" + title + "\" " + lines + " -> " + (menu && query ? "search" : "left alone");
        return menu && query && Config.INSTANCE.searchScreen && !Config.INSTANCE.disabled.contains("search");
    }

    private static boolean bazaar() { return Containers.lastTitle.startsWith("Bazaar"); }

    /** Returns true if the search screen takes the sign's place. */
    public static boolean open(SignBlockEntity sign, SignTextSlot slot) {
        List<String> lines = text(sign);
        if (!wanted(lines)) return false;
        boolean bazaar = bazaar();
        Config.INSTANCE.searchBazaar = bazaar;
        Screens.open(() -> new SearchScreen(bazaar, query -> {
            var connection = Minecraft.getInstance().getConnection();
            if (connection != null) connection.send(new ServerboundSignUpdatePacket(sign.getBlockPos(), fill(query, lines), slot));
        }));
        return true;
    }

    /** If the sign opened anyway: use the search screen with commands instead. */
    static void opened(Screen screen) {
        if (!screen.getClass().getSimpleName().contains("SignEdit")) return;
        List<String> lines = new ArrayList<>();
        try {
            for (Class<?> c = screen.getClass(); c != null; c = c.getSuperclass()) for (Field f : c.getDeclaredFields()) {
                if (f.getType() != String[].class) continue;
                f.setAccessible(true);
                for (String s : (String[]) f.get(screen)) if (s != null) lines.add(s);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {} // goes by the last click instead
        if (!wanted(lines)) return;
        last += " (backup)";
        Config.INSTANCE.searchBazaar = bazaar();
        Screens.open(SearchScreen::new);
    }

    /** Long searches go over the first two lines, which Hypixel joins. The rest stays as it was. */
    static List<String> fill(String query, List<String> before) {
        List<String> out = new ArrayList<>(before.size() >= 4 ? before.subList(0, 4) : List.of("", "^^^^^^^^^^^^^^^", "Enter query", ""));
        if (query.length() <= LINE) { out.set(0, query); return out; }
        int cut = query.lastIndexOf(' ', LINE);
        if (cut <= 0) cut = LINE;
        out.set(0, query.substring(0, cut));
        out.set(1, query.substring(cut).trim());
        return out;
    }

    /** The sign's lines. Looked up by type, so it doesn't depend on method names. */
    private static List<String> text(Object sign) {
        List<List<String>> sides = new ArrayList<>();
        try { collect(sign, sides, 0); } catch (ReflectiveOperationException | RuntimeException ignored) {}
        for (var side : sides) if (side.stream().anyMatch(l -> l.toLowerCase().contains("query"))) return side;
        return sides.isEmpty() ? List.of() : sides.getFirst();
    }

    private static void collect(Object from, List<List<String>> sides, int depth) throws ReflectiveOperationException {
        if (from == null || depth > 4) return;
        if (from instanceof Map<?, ?> map) { for (Object o : map.values()) collect(o, sides, depth + 1); return; }
        Collection<?> list = from instanceof Collection<?> c ? c : from instanceof Object[] a ? Arrays.asList(a) : null;
        if (list != null) {
            if (list.stream().anyMatch(o -> o instanceof Component))
                sides.add(list.stream().map(o -> o instanceof Component c ? Stacks.clean(c.getString()) : "").toList());
            else for (Object o : list) collect(o, sides, depth + 1);
            return;
        }
        if (!from.getClass().getSimpleName().contains("Sign") && !from.getClass().getName().contains("$")) return;
        for (Class<?> c = from.getClass(); c != null && c.getSimpleName().contains("Sign"); c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                collect(f.get(from), sides, depth + 1);
            }
    }
}
