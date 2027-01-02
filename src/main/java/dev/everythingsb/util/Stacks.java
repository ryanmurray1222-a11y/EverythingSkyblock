package dev.everythingsb.util;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** Reads SkyBlock data from an item. */
public final class Stacks {
    /** Characters that only add space in Hypixel's texture pack. Anywhere else they're drawn as white boxes. */
    private static final java.util.regex.Pattern SPACERS = java.util.regex.Pattern.compile("[\\x{F0000}-\\x{10FFFD}\\x{F000}-\\x{F8FF}\\x{200B}-\\x{200F}\\x{FEFF}]");

    public static String clean(String s) { return SPACERS.matcher(s.replaceAll("§.", "")).replaceAll("").trim(); }

    public static String name(ItemStack s) { return clean(s.getHoverName().getString()); }

    public static CompoundTag data(ItemStack s) {
        var data = s.get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    public static String id(ItemStack s) { return data(s).getStringOr("id", ""); }

    /** The ID prices go by. Enchanted books all share one ID, so this names the enchant on them: ENCHANTMENT_SHARPNESS_7. */
    public static String tracked(ItemStack s) {
        CompoundTag data = data(s);
        String id = data.getStringOr("id", "");
        if (!id.equals("ENCHANTED_BOOK")) return id;
        CompoundTag enchants = data.getCompoundOrEmpty("enchantments");
        String best = id;
        double most = -1;
        // with several on one book, the most valuable one is what it's worth
        for (String key : enchants.keySet()) {
            String book = "ENCHANTMENT_" + key.toUpperCase() + "_" + enchants.getIntOr(key, 1);
            double worth = Market.sell(book);
            if (worth > most) { most = worth; best = book; }
        }
        return best;
    }

    public static List<String> lore(ItemStack s) {
        var lore = s.get(DataComponents.LORE);
        return lore == null ? List.of() : lore.lines().stream().map(l -> clean(l.getString())).toList();
    }

    /** Accessories you don't have are shown as gray dye without a SkyBlock ID. */
    public static boolean ownedInBag(ItemStack s) { return !id(s).isEmpty(); }

    private static int worth(char c) {
        return switch (c) { case 'I' -> 1; case 'V' -> 5; case 'X' -> 10; case 'L' -> 50; case 'C' -> 100; case 'D' -> 500; default -> 1000; };
    }

    /** VII or 7 -> 7. 0 if it isn't a level. */
    public static int level(String s) {
        if (s == null || s.isEmpty()) return 0;
        if (s.matches("\\d{1,6}")) return Integer.parseInt(s);
        if (!s.matches("M{0,3}(CM|CD|D?C{0,3})(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})")) return 0;
        int out = 0;
        for (int i = 0; i < s.length(); i++) {
            int v = worth(s.charAt(i));
            out += i + 1 < s.length() && worth(s.charAt(i + 1)) > v ? -v : v;
        }
        return out;
    }
}
