package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import java.util.*;

/** Floor 5: the real Livid. Floor 7: the Simon Says device. */
final class BossHelpers {
    private static final Map<String, String> LIVIDS = Map.of("red", "Hockey", "yellow", "Arcade", "lime", "Smile", "green", "Frog", "blue", "Scream",
            "magenta", "Crossed", "purple", "Purple", "gray", "Doctor", "white", "Vendetta");
    private final List<BlockPos> pattern = new ArrayList<>();
    private final Set<BlockPos> lit = new HashSet<>();
    private int pressed;
    private Entity livid;
    private String color = "";
    private long colorAt;

    void reset() { pattern.clear(); lit.clear(); pressed = 0; livid = null; color = ""; }

    /** outside: past the rooms, where the boss is. */
    void tick(Minecraft mc, boolean outside) {
        livid = null;
        if (!outside) return;
        livid(mc);
        simon(mc);
    }

    /** The wool on the ceiling shows the real one's colour, but only settles a moment into the fight. */
    private void livid(Minecraft mc) {
        List<Entity> all = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) if (e.getName().getString().endsWith(" Livid")) all.add(e);
        if (all.isEmpty()) return;
        String now = Room.block(new BlockPos(5, 110, 42)).replace("_wool", "");
        if (!now.equals(color)) { color = now; colorAt = System.currentTimeMillis(); }
        if (!LIVIDS.containsKey(color) || System.currentTimeMillis() - colorAt < 2000) return;
        for (Entity e : all) if (e.getName().getString().replaceAll("§.", "").equals(LIVIDS.get(color) + " Livid")) livid = e;
    }

    private void simon(Minecraft mc) {
        if (Math.abs(mc.player.getX() - 108) > 12 || Math.abs(mc.player.getZ() - 94) > 12) return;
        boolean buttons = false;
        for (int y = 120; y <= 123; y++) for (int z = 92; z <= 95; z++) {
            BlockPos p = new BlockPos(111, y, z);
            boolean on = Room.block(p).equals("sea_lantern");
            if (on && lit.add(p)) {
                // a light after you've started pressing means a new round
                if (pressed > 0) { pattern.clear(); pressed = 0; }
                pattern.add(p);
            }
            if (!on) lit.remove(p);
            if (Room.block(new BlockPos(110, y, z)).equals("stone_button")) buttons = true;
        }
        if (!buttons && pressed > 0) { pattern.clear(); pressed = 0; }
    }

    void clicked(BlockPos p) {
        if (p.equals(new BlockPos(110, 121, 91))) { pattern.clear(); pressed = 0; }
        else if (pressed < pattern.size() && p.equals(button(pressed))) pressed++;
    }

    private BlockPos button(int i) { BlockPos p = pattern.get(i); return new BlockPos(110, p.getY(), p.getZ()); }

    void draw(float partial) {
        for (int i = pressed; i < Math.min(pattern.size(), pressed + 2); i++)
            if (Room.block(button(i)).equals("stone_button")) Draw.box(button(i), i == pressed ? Ui.GREEN : Ui.GOLD);
        if (livid == null) return;
        var p = livid.getPosition(partial);
        Draw.box(p.x - 0.4, p.y, p.z - 0.4, p.x + 0.4, p.y + 1.9, p.z + 0.4, Ui.GREEN);
        Draw.pointer(p.add(0, 1, 0), Ui.GREEN, partial);
    }
}
