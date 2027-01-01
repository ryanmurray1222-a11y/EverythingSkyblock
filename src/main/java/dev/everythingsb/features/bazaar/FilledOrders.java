package dev.everythingsb.features.bazaar;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.Stacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.regex.Pattern;

/** A green check mark over bazaar orders that are completely filled. */
public class FilledOrders implements Module {
    private static final Pattern FULL = Pattern.compile("^Filled: (?:([\\d,.]+[kKmM]?)/\\1(?![\\d,.kKmM])|.*\\b100%)");

    @Override public String id() { return "filledorders"; }
    @Override public String name() { return "Filled Order Check Marks"; }

    private static boolean filled(ItemStack s) {
        return !s.isEmpty() && Stacks.name(s).matches("(BUY|SELL) .+") && Stacks.lore(s).stream().anyMatch(l -> FULL.matcher(l).find());
    }

    @Override
    public void menuOverlay(GuiGraphicsExtractor g, Containers.View v, ItemStack hovered, int mouseX, int mouseY) {
        if (!v.title().contains("Bazaar Orders")) return;
        var font = Minecraft.getInstance().font;
        for (var slot : v.slots()) {
            if (!filled(slot.getItem())) continue;
            int x = v.left() + slot.x, y = v.top() + slot.y;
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
