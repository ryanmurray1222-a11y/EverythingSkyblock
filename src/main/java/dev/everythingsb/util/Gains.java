package dev.everythingsb.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Items that appear in your inventory or sacks. */
public final class Gains {
    private static final Pattern SACK = Pattern.compile("\\+([\\d,]+) (.+?) \\(.*Sack");
    private Map<String, Integer> before;
    private Object world;
    private long joined;

    /** New items since the last call. Empty while a menu is open or right after changing server. */
    public Map<String, Integer> inventory(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (world != mc.level) { world = mc.level; joined = now; before = null; }
        Map<String, Integer> current = new HashMap<>(), out = new HashMap<>();
        for (ItemStack s : mc.player.getInventory().getNonEquipmentItems()) {
            String id = s.isEmpty() ? "" : Stacks.tracked(s);
            if (!id.isEmpty() && !id.equals("SKYBLOCK_MENU")) current.merge(id, s.getCount(), Integer::sum);
        }
        if (before != null && mc.gui.screen() == null && now - joined > 5000) current.forEach((id, n) -> {
            int gain = n - before.getOrDefault(id, 0);
            if (gain > 0) out.put(id, gain);
        });
        before = current;
        return out;
    }

    public static Map<String, Integer> sacks(Component message) {
        if (!Stacks.clean(message.getString()).startsWith("[Sacks]")) return Map.of();
        Set<String> texts = new LinkedHashSet<>();
        hovers(message, texts);
        Map<String, Integer> out = new HashMap<>();
        for (String t : texts) for (Matcher m = SACK.matcher(t); m.find(); )
            out.merge(Market.idFor(m.group(2)), (int) Pet.number(m.group(1)), Integer::sum);
        return out;
    }

    private static void hovers(Component c, Set<String> out) {
        if (c.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) out.add(show.value().getString().replaceAll("§.", ""));
        for (Component child : c.getSiblings()) hovers(child, out);
    }
}
