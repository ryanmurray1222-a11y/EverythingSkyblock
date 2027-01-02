package dev.everythingsb.features.inventory;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A small level number on pets, skills and bestiary entries in their menus. */
public class SlotNumbers implements Module {
    private static final Pattern PET = Pattern.compile("\\[Lvl (\\d+)]"), LAST = Pattern.compile("^[A-Za-z' -]+ ([IVXLCDM]+|\\d+)$");

    @Override public String id() { return "slotnumbers"; }
    @Override public String name() { return "Level Numbers in Menus"; }

    private record Number(String text, boolean max) {}

    private static Number read(String title, ItemStack s) {
        if (s.isEmpty()) return null;
        String name = Stacks.name(s);
        if (title.contains("Pet")) {
            Matcher m = PET.matcher(name);
            return m.find() ? new Number(m.group(1), m.group(1).equals("200") || m.group(1).equals("100") && !name.matches(".*(Golden|Jade|Rose) Dragon.*")) : null;
        }
        boolean skills = title.startsWith("Your Skills"), bestiary = title.contains("Bestiary ➜") || title.contains("Fishing ➜");
        if (!skills && !bestiary) return null;
        Matcher m = LAST.matcher(name);
        int level = m.matches() ? Stacks.level(m.group(1)) : 0;
        var lore = Stacks.lore(s);
        // a skill you haven't levelled has no number in its name
        if (level == 0) return skills && lore.stream().anyMatch(l -> l.startsWith("Progress to Level")) ? new Number("0", false) : null;
        return new Number(String.valueOf(level), lore.stream().anyMatch(l -> l.contains("Max Skill level reached") || l.contains("Overall Progress: 100%")));
    }

    /** Trackers need your levels to turn a percentage into XP. */
    @Override
    public void menuTick(Containers.View v) {
        if (!v.title().startsWith("Your Skills")) return;
        for (var slot : v.slots()) {
            if (slot.getItem().isEmpty()) continue;
            String name = Stacks.name(slot.getItem());
            Matcher m = LAST.matcher(name);
            if (m.matches() && name.matches("(Farming|Mining|Combat|Foraging|Fishing) \\S+")) SkillXp.saveLevel(name.split(" ")[0], Stacks.level(m.group(1)));
        }
    }

    @Override
    public void menuUnder(GuiGraphicsExtractor g, Containers.View v, int mouseX, int mouseY) {
        if (!Config.INSTANCE.slotNumbers) return;
        var font = Minecraft.getInstance().font;
        boolean first = true;
        for (var slot : v.slots()) {
            Number n = read(v.title(), slot.getItem());
            if (n == null) continue;
            if (first) { g.nextStratum(); first = false; }
            float scale = 0.75f;
            g.pose().pushMatrix();
            g.pose().translate(v.left() + slot.x + 17 - font.width(n.text()) * scale, v.top() + slot.y + 10);
            g.pose().scale(scale, scale);
            g.text(font, n.text(), 0, 0, n.max() ? Ui.GOLD : Ui.WHITE, true);
            g.pose().popMatrix();
        }
    }
}
