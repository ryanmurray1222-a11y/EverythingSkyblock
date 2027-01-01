package dev.everythingsb.features.bazaar;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.Pet;
import dev.everythingsb.util.Stacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.regex.Pattern;

/** A green check mark over filled bazaar orders, and the percentage over partly filled ones. */
public class FilledOrders implements Module {
    private static final Pattern FULL = Pattern.compile("^Filled: (?:([\\d,.]+[kKmM]?)/\\1(?![\\d,.kKmM])|.*\\b100%)");

    @Override public String id() { return "filledorders"; }
    @Override public String name() { return "Filled Order Check Marks"; }

    private static boolean filled(ItemStack s) {
        return !s.isEmpty() && Stacks.name(s).matches("(BUY|SELL) .+") && Stacks.lore(s).stream().anyMatch(l -> FULL.matcher(l).find());
    }

    private static final Pattern PART = Pattern.compile("^Filled: ([\\d,.]+[kKmM]?)/([\\d,.]+[kKmM]?)(?:.*?([\\d.]+)%)?");

    /** "17%" for an order that's partly filled, or null. */
    private static String part(ItemStack s) {
        if (s.isEmpty() || !Stacks.name(s).matches("(BUY|SELL) .+")) return null;
        for (String l : Stacks.lore(s)) {
            var m = PART.matcher(l);
            if (!m.find()) continue;
            double percent = m.group(3) != null ? Double.parseDouble(m.group(3)) : Pet.number(m.group(1)) / Math.max(1, Pet.number(m.group(2))) * 100;
            return percent <= 0 ? null : percent < 1 ? "<1%" : (int) percent + "%";
        }
        return null;
    }

    @Override
    public void menuUnder(GuiGraphicsExtractor g, Containers.View v, int mouseX, int mouseY) {
        if (!v.title().contains("Bazaar Orders")) return;
        var font = Minecraft.getInstance().font;
        for (var slot : v.slots()) {
            int x = v.left() + slot.x, y = v.top() + slot.y;
            if (!filled(slot.getItem())) {
                String part = part(slot.getItem());
                if (part == null) continue;
                g.nextStratum();
                g.pose().pushMatrix();
                g.pose().translate(x + 8 - font.width(part) * 0.375f, y + 9);
                g.pose().scale(0.75f, 0.75f);
                g.text(font, part, 0, 0, Ui.GOLD, true);
                g.pose().popMatrix();
                continue;
            }
            g.nextStratum();
            g.fill(x, y, x + 16, y + 16, 0x6030C050);
            g.pose().pushMatrix();
            g.pose().translate(x + 8 - font.width("✔") * 0.75f, y + 2);
            g.pose().scale(1.5f, 1.5f);
            g.text(font, "✔", 0, 0, Ui.GREEN, true);
            g.pose().popMatrix();
        }
    }
}
