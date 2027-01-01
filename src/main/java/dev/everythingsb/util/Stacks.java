package dev.everythingsb.util;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** Reads SkyBlock data from an item. */
public final class Stacks {
    public static String clean(String s) { return s.replaceAll("§.", "").trim(); }

    public static String name(ItemStack s) { return clean(s.getHoverName().getString()); }

    public static CompoundTag data(ItemStack s) {
        var data = s.get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    public static String id(ItemStack s) { return data(s).getStringOr("id", ""); }

    public static List<String> lore(ItemStack s) {
        var lore = s.get(DataComponents.LORE);
        return lore == null ? List.of() : lore.lines().stream().map(l -> clean(l.getString())).toList();
    }

    /** Accessories you don't have are shown as gray dye without a SkyBlock ID. */
    public static boolean ownedInBag(ItemStack s) { return !id(s).isEmpty(); }

    private static final List<String> ROMAN = List.of("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X",
            "XI", "XII", "XIII", "XIV", "XV", "XVI", "XVII", "XVIII", "XIX", "XX");

    /** VII or 7 -> 7. 0 if it isn't a level. */
    public static int level(String s) {
        return s == null || s.isEmpty() ? 0 : s.matches("\\d+") ? Integer.parseInt(s) : ROMAN.indexOf(s) + 1;
    }
}
