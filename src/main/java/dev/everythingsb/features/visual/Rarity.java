package dev.everythingsb.features.visual;

import dev.everythingsb.util.Config;
import dev.everythingsb.util.Stacks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The colour of an item's rarity as a soft square behind it, in every menu and the hotbar. */
public final class Rarity {
    private static final Map<String, Integer> COLORS = Map.ofEntries(Map.entry("COMMON", 0xFFFFFF), Map.entry("UNCOMMON", 0x55FF55),
            Map.entry("RARE", 0x5555FF), Map.entry("EPIC", 0xAA00AA), Map.entry("LEGENDARY", 0xFFAA00), Map.entry("MYTHIC", 0xFF55FF),
            Map.entry("DIVINE", 0x55FFFF), Map.entry("SPECIAL", 0xFF5555), Map.entry("VERY SPECIAL", 0xFF5555),
            Map.entry("ULTIMATE", 0xAA0000), Map.entry("SUPREME", 0xAA0000));
    /** The line is in capitals: "a LEGENDARY DUNGEON SWORD a" once recombobulated, just "RARE" on materials. */
    private static final Pattern LINE = Pattern.compile("(?:^|^\\S )(?:SHINY )?(VERY SPECIAL|SPECIAL|ULTIMATE|SUPREME|DIVINE|MYTHIC|LEGENDARY|EPIC|RARE|UNCOMMON|COMMON)(?: [A-Z' -]+)?(?: \\S)?$"),
            PET = Pattern.compile("\"tier\"\\s*:\\s*\"([A-Z_]+)\"");
    /** By the stack itself: reading text for ninety slots every frame would be slow. The server sends a new stack for every change. */
    private static final Map<ItemStack, Integer> SEEN = new WeakHashMap<>();

    public static void draw(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        if (!Config.INSTANCE.rarityColors || stack.isEmpty()) return;
        int color = SEEN.computeIfAbsent(stack, Rarity::read);
        if (color < 0) return;
        // rounded corners, lighter towards the top
        for (int row = 0; row < 16; row++) {
            int in = row == 0 || row == 15 ? 2 : row == 1 || row == 14 ? 1 : 0;
            g.fill(x + in, y + row, x + 16 - in, y + row + 1, 0x48 + row * 3 << 24 | color);
        }
    }

    private static int read(ItemStack stack) {
        List<String> lore = Stacks.lore(stack);
        for (int i = lore.size() - 1; i >= 0; i--) {
            Matcher m = LINE.matcher(lore.get(i));
            if (m.find()) return COLORS.get(m.group(1));
        }
        Matcher pet = PET.matcher(Stacks.data(stack).getStringOr("petInfo", ""));
        return pet.find() ? COLORS.getOrDefault(pet.group(1), -1) : -1;
    }
}
