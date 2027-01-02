package dev.everythingsb.features.visual;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.drops.DropModule;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Rainbow colour for maxed enchants, the explosion switch and other small settings. */
public class ExtrasModule implements Module {
    private record Enchant(int max, Pattern text) {}

    private final Map<String, Enchant> enchants = new HashMap<>();
    private final Map<String, boolean[]> checked = new HashMap<>();

    @Override public String id() { return "extras"; }
    @Override public String name() { return "Extras"; }
    @Override public boolean canDisable() { return false; }

    @Override
    public void init() {
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/enchants.txt")), StandardCharsets.UTF_8))) {
            in.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).forEach(l -> {
                String[] p = l.split(" ", 3);
                String name = p.length > 2 ? p[2] : p[0].replace('_', ' ');
                enchants.put(p[0], new Enchant(Integer.parseInt(p[1]), Pattern.compile("(?i)(?<![A-Za-z])"
                        + name.replaceAll("[ -]", "[ -]") + " ([IVX]+|\\d{1,2})(?![A-Za-z0-9])")));
            });
        } catch (Exception e) {
            System.err.println("[everythingsb] enchants.txt: " + e);
        }
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (Config.INSTANCE.chroma) chroma(stack, lines);
        });
    }

    private void chroma(ItemStack stack, List<Component> lines) {
        // goes by the text on the item, because some enchants have a different ID than their name
        if (Stacks.data(stack).getCompoundOrEmpty("enchantments").isEmpty()) return;
        for (int i = 1; i < lines.size(); i++) {
            String text = lines.get(i).getString();
            boolean[] on = checked.computeIfAbsent(text, this::maxed);
            if (on.length > 0) lines.set(i, paint(lines.get(i), text, on));
        }
        if (checked.size() > 2000) checked.clear();
    }

    /** Which letters belong to an enchant at its highest level. Empty if none do. */
    private boolean[] maxed(String text) {
        boolean[] on = null;
        for (Enchant e : enchants.values()) for (Matcher m = e.text().matcher(text); m.find(); ) {
            if (Stacks.level(m.group(1).toUpperCase()) < e.max()) continue;
            if (on == null) on = new boolean[text.length()];
            Arrays.fill(on, m.start(), m.end(), true);
        }
        return on == null ? new boolean[0] : on;
    }

    /** Rebuilds a line, keeping each part's own style except where the rainbow goes. */
    private static Component paint(Component line, String text, boolean[] on) {
        Style[] styles = new Style[text.length()];
        styles(line, Style.EMPTY, styles, 0);
        MutableComponent out = Component.empty();
        for (int i = 0, end; i < text.length(); i = end) {
            end = i + 1;
            Style style = styles[i] == null ? Style.EMPTY : styles[i];
            if (on[i]) style = style.withColor(rainbow(i));
            else while (end < text.length() && !on[end] && Objects.equals(styles[end], styles[i])) end++;
            out.append(Component.literal(text.substring(i, end)).withStyle(style));
        }
        return out;
    }

    private static int styles(Component c, Style parent, Style[] out, int at) {
        Style style = c.getStyle().applyTo(parent);
        int own = c.getString().length();
        for (Component child : c.getSiblings()) own -= child.getString().length();
        for (int i = 0; i < own && at < out.length; i++) out[at++] = style;
        for (Component child : c.getSiblings()) at = styles(child, style, out, at);
        return at;
    }

    private static int rainbow(int index) {
        double t = (System.currentTimeMillis() % 3000) / 3000.0 * Math.PI * 2 - index * 0.25;
        int r = (int) (165 + 90 * Math.sin(t)), g = (int) (165 + 90 * Math.sin(t + 2.094)), b = (int) (165 + 90 * Math.sin(t + 4.189));
        return r << 16 | g << 8 | b;
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Extras", ui -> {
            Config c = Config.INSTANCE;
            ui.header("Looks");
            ui.toggle("Rainbow maxed enchants", c.chroma, () -> c.chroma = !c.chroma);
            ui.toggle("Rarity colors behind items", c.rarityColors, () -> c.rarityColors = !c.rarityColors);
            ui.toggle("No fog on the Crimson Isle", c.hideCrimsonFog, () -> c.hideCrimsonFog = !c.hideCrimsonFog);
            ui.toggle("Levels in the Attribute Menu", c.attributeLevels, () -> c.attributeLevels = !c.attributeLevels);
            ui.toggle("Perk levels on heart trees", c.treeLevels, () -> c.treeLevels = !c.treeLevels);
            ui.toggle("Levels on pets, skills and bestiary", c.slotNumbers, () -> c.slotNumbers = !c.slotNumbers);
            ui.toggle("Highlight where the Aspect of the Void points", c.etherwarp, () -> c.etherwarp = !c.etherwarp);
            ui.toggle("Bait left while holding a rod", c.baitCount, () -> c.baitCount = !c.baitCount);
            ui.toggle("Hide explosion particles", c.hideExplosions, () -> c.hideExplosions = !c.hideExplosions);
            ui.toggle("Hide trackers after warping", c.hideOnWarp, () -> c.hideOnWarp = !c.hideOnWarp);
            ui.toggle("Backpack and ender chest preview", c.backpackPreview, () -> c.backpackPreview = !c.backpackPreview);
            ui.toggle("NPC sell price on items", c.npcPrices, () -> c.npcPrices = !c.npcPrices);
            ui.toggle("Search in storage menus", c.storageSearch, () -> c.storageSearch = !c.storageSearch);
            ui.header("Chat");
            ui.toggle("Combine repeated messages", c.compactChat, () -> c.compactChat = !c.compactChat);
            DropModule.settings(ui);
            ui.note("Backpack previews show what was inside the last time you opened that page.");
        }));
    }
}
