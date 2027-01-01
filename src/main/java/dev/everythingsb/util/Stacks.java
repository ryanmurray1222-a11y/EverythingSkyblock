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

    /** The new Accessory Bag also lists accessories you don't have, so only count real items. */
    public static boolean ownedInBag(ItemStack s) {
        return !id(s).isEmpty() && lore(s).stream().noneMatch(
                l -> l.matches("(?i).*(\\bmissing\\b|not owned|don't (have|own)|haven't|not in your).*"));
    }
}
