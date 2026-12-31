package dev.everythingsb.features.fishing;

import dev.everythingsb.util.*;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;

/** Fixed progression ladders. Matched by item name, so reforges don't matter. Edit as the meta changes. */
final class Upgrades {
    record Tier(String match, String suggest, int level) {}

    private static final Tier[] WATER = {
        t("Fishing Rod", 0), t("Challenging Rod", 5), t("Rod of Champions", 15),
        t("Rod of Legends", 20), t("Rod of the Sea", 24)};
    private static final Tier[] LAVA = {
        t("Starter Lava Rod", 10), t("Topaz Rod", 19), t("Magma Rod", 27),
        t("Inferno Rod", 30), t("Hellfire Rod", 35)};

    private static final EquipmentSlot[] SLOTS =
        {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Tier[][] ARMOR = {
        ladder("Helmet", "Taurus Helmet", 35),
        ladder("Chestplate", "Flaming Chestplate", 33),
        ladder("Leggings", "Moogma Leggings", 28),
        ladder("Boots", "Slug Boots", 27)};

    private static Tier t(String name, int level) { return new Tier(name, name, level); }

    private static Tier[] ladder(String piece, String lavaPiece, int lavaLevel) {
        return new Tier[] {
            new Tier("Angler", "Angler " + piece, 0),
            new Tier("Backwater", "Backwater " + piece, 5),
            new Tier("Salmon", "Salmon " + piece, 13),
            new Tier("Sponge", "Sponge " + piece, 17),
            new Tier("Diver", "Diver's " + piece, 20),
            new Tier("Shark Scale", "Shark Scale " + piece, 24),
            new Tier(lavaPiece, lavaPiece, lavaLevel),
            new Tier("Thunder", "Thunder " + piece, 36),
            new Tier("Magma Lord", "Magma Lord " + piece, 45)};
    }

    private static int rank(Tier[] ladder, String name) {
        for (int i = ladder.length - 1; i >= 0; i--)
            if (name.contains(ladder[i].match)) return i;
        return -1;
    }

    /** One line per slot: what you have and the next step up. First entry is the HUD suggestion. */
    static java.util.List<String> report(LocalPlayer player) {
        String rod = "";
        for (var stack : player.getInventory().getNonEquipmentItems()) {
            String n = stack.getHoverName().getString();
            if (!n.contains("Rod")) continue;
            if (rod.isEmpty() || stack == player.getMainHandItem()) rod = n;
        }
        Tier[] line = rank(LAVA, rod) >= 0 ? LAVA : WATER;
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(row("Rod", rod, line, rank(line, rod)));
        String[] names = {"Helmet", "Chest", "Legs", "Boots"};
        for (int s = 0; s < 4; s++) {
            var stack = player.getItemBySlot(SLOTS[s]);
            String have = stack.isEmpty() ? "" : stack.getHoverName().getString();
            out.add(row(names[s], have, ARMOR[s], rank(ARMOR[s], have)));
        }
        return out;
    }

    private static String row(String slot, String have, Tier[] ladder, int r) {
        String now = have.isEmpty() ? "nothing" : have;
        if (r >= ladder.length - 1) return slot + ": " + now + " (top of list)";
        Tier up = ladder[r + 1];
        return slot + ": " + now + " -> " + up.suggest + " (Fishing " + up.level + ")";
    }

    static String next(LocalPlayer player) {
        var rows = report(player);
        for (String r : rows) if (r.contains("->")) return r.substring(0, r.indexOf(':')) + ": " + r.substring(r.indexOf("->") + 3);
        return "top of the list in every slot";
    }
}
