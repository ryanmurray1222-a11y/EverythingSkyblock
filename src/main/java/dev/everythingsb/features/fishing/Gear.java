package dev.everythingsb.features.fishing;

import dev.everythingsb.util.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Suggestions for enchants, rod parts, talismans, pets and bait. Based on community guides, not a simulation. */
final class Gear {
    private static final String[][] ENCHANTS = {{"angler", "6"}, {"blessing", "5"}, {"caster", "5"}, {"charm", "5"},
            {"expertise", "10"}, {"frail", "6"}, {"luck_of_the_sea", "6"}, {"lure", "6"}, {"magnet", "6"},
            {"piscary", "6"}, {"spiked_hook", "6"}};
    private static final String[] PETS = {"Squid", "Dolphin", "Flying Fish", "Ammonite"};

    static List<String> report(LocalPlayer player, double fishingSpeed) {
        List<String> out = new ArrayList<>(Upgrades.report(player));
        ItemStack rod = ItemStack.EMPTY;
        for (ItemStack s : player.getInventory().getNonEquipmentItems())
            if (s.getHoverName().getString().contains("Rod") && (rod.isEmpty() || s == player.getMainHandItem())) rod = s;
        var data = rod.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();

        CompoundTag have = tag.getCompoundOrEmpty("enchantments");
        List<String> missing = new ArrayList<>();
        for (String[] e : ENCHANTS) {
            int level = have.getIntOr(e[0], 0);
            if (level < Integer.parseInt(e[1])) missing.add(e[0].replace('_', ' ') + " " + level + "->" + e[1]);
        }
        out.add("Enchants: " + (rod.isEmpty() ? "no rod found" : missing.isEmpty() ? "all on list" : ""));
        for (int i = 0; i < missing.size(); i += 4)
            out.add("  " + String.join(", ", missing.subList(i, Math.min(i + 4, missing.size()))));

        out.add(part(tag, "hook", "Hotspot Hook (hotspots, Fishing 20) or Treasure Hook (treasure)"));
        out.add(part(tag, "line", "Speedy Line for speed; Titan Line at Fishing 30"));
        out.add(part(tag, "sinker", "Stingy Sinker saves bait; Hotspot Sinker at hotspots"));

        Set<String> acc = Config.INSTANCE.accessories;
        if (acc.isEmpty()) out.add("Talismans: open your Accessory Bag (every page) once");
        else {
            out.add(ladder(acc, "Bait", "Bait Talisman", "Bait Ring", "Bait Artifact"));
            out.add(ladder(acc, "Sea creature", "Sea Creature Talisman", "Sea Creature Ring", "Sea Creature Artifact"));
        }

        Set<String> pets = Config.INSTANCE.ownedPets;
        if (pets.isEmpty()) out.add("Pets: open your Pets menu (every page) once");
        else {
            List<String> want = new ArrayList<>();
            for (String p : PETS) if (!pets.contains(p)) want.add(p);
            out.add("Fishing pets not seen: " + (want.isEmpty() ? "none" : String.join(", ", want)));
        }
        out.add("Bait for sea creatures: Whale. For speed: " + (fishingSpeed >= 335 ? "Hot Bait" : "Fish Bait"));
        return out;
    }

    private static String part(CompoundTag tag, String key, String advice) {
        String current = tag.getCompoundOrEmpty(key).getStringOr("part", "");
        return "Rod " + key + ": " + (current.isEmpty() ? "none detected" : current.replace('_', ' ')) + ". " + advice;
    }

    private static String ladder(Set<String> owned, String label, String... tiers) {
        int best = -1;
        for (int i = 0; i < tiers.length; i++) {
            String tier = tiers[i];
            if (owned.stream().anyMatch(n -> n.endsWith(tier))) best = i;
        }
        return label + " accessory: " + (best == tiers.length - 1 ? "maxed" : "get " + tiers[best + 1]);
    }

    /** Remembers accessories and pets while their menus are open. */
    static void scan(String title, List<ItemStack> menuItems) {
        boolean bag = title.contains("Accessory Bag"), petMenu = title.contains("Pets");
        if (!bag && !petMenu) return;
        boolean changed = false;
        for (ItemStack s : menuItems) {
            if (s.isEmpty()) continue;
            String name = s.getHoverName().getString().replaceAll("§.", "");
            if (bag) changed |= Stacks.ownedInBag(s) && Config.INSTANCE.accessories.add(name);
            else if (name.startsWith("[Lvl "))
                changed |= Config.INSTANCE.ownedPets.add(Pet.clean(name.substring(name.indexOf(']') + 1)));
        }
        if (changed) Config.INSTANCE.save();
    }
}
