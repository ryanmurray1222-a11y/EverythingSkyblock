package dev.everythingsb.features.dungeon;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A puzzle room seen from its door: positions are steps to the right of the middle, height, and steps away from the door. */
final class Board {
    final int cx, cz;
    private final int fx, fz;
    private Map<String, List<BlockPos>> blocks = Map.of();

    Board(int cx, int cz, int fx, int fz) { this.cx = cx; this.cz = cz; this.fx = fx; this.fz = fz; }

    BlockPos at(int right, int y, int ahead) { return new BlockPos(cx - right * fz + ahead * fx, y, cz + right * fx + ahead * fz); }
    int right(BlockPos p) { return -(p.getX() - cx) * fz + (p.getZ() - cz) * fx; }
    int ahead(BlockPos p) { return (p.getX() - cx) * fx + (p.getZ() - cz) * fz; }
    Vec3 middle(int right, int y, int ahead) { return Room.center(at(right, y, ahead)); }
    String block(int right, int y, int ahead) { return Room.block(at(right, y, ahead)); }
    boolean has(Entity e) { return Math.abs(e.getX() - cx) < 17 && Math.abs(e.getZ() - cz) < 17; }

    List<Entity> entities(String type) {
        List<Entity> out = new ArrayList<>();
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) if (e.getClass().getSimpleName().equals(type) && has(e)) out.add(e);
        return out;
    }

    /** Reads every block of the room once. find() uses what this saw. */
    void scan() {
        Map<String, List<BlockPos>> out = new HashMap<>();
        for (int y = 50; y <= 95; y++) for (int a = -15; a <= 15; a++) for (int b = -15; b <= 15; b++) {
            BlockPos p = new BlockPos(cx + a, y, cz + b);
            String name = Room.block(p);
            if (!name.equals("air")) out.computeIfAbsent(name, k -> new ArrayList<>()).add(p);
        }
        blocks = out;
    }

    List<BlockPos> find(String... names) {
        List<BlockPos> out = new ArrayList<>();
        for (String n : names) out.addAll(blocks.getOrDefault(n, List.of()));
        return out;
    }
}
