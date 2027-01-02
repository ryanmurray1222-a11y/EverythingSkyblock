package dev.everythingsb.features.dungeon;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A recognised room. Saved positions are relative to its corner and turned the same way every time. */
record Room(Book.Entry entry, int x, int z, Turn turn, Set<Long> cells) {
    String name() { return entry.name; }

    /** Where the corner marker is, seen from the middle of a room tile. */
    enum Turn {
        NORTH(15, 15), SOUTH(-15, -15), WEST(15, -15), EAST(-15, 15);
        final int dx, dz;
        Turn(int dx, int dz) { this.dx = dx; this.dz = dz; }
    }

    BlockPos world(int rx, int y, int rz) {
        return switch (turn) {
            case SOUTH -> new BlockPos(x + rx, y, z + rz);
            case WEST -> new BlockPos(x - rz, y, z + rx);
            case NORTH -> new BlockPos(x - rx, y, z - rz);
            case EAST -> new BlockPos(x + rz, y, z - rx);
        };
    }

    BlockPos world(BlockPos p) { return world(p.getX(), p.getY(), p.getZ()); }

    BlockPos local(BlockPos p) {
        int dx = p.getX() - x, dz = p.getZ() - z;
        return switch (turn) {
            case SOUTH -> new BlockPos(dx, p.getY(), dz);
            case WEST -> new BlockPos(dz, p.getY(), -dx);
            case NORTH -> new BlockPos(-dx, p.getY(), -dz);
            case EAST -> new BlockPos(-dz, p.getY(), dx);
        };
    }

    Vec3 middle(int rx, int y, int rz) { return center(world(rx, y, rz)); }

    /** Block at a saved position, like "red_wool". */
    String block(int rx, int y, int rz) { return block(world(rx, y, rz)); }

    static Vec3 center(BlockPos p) { return new Vec3(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5); }

    private static final Map<Object, String> NAMES = new IdentityHashMap<>();

    /** Names instead of the game's own block list, so a renamed field can't break this. */
    static String block(BlockPos p) {
        return NAMES.computeIfAbsent(Minecraft.getInstance().level.getBlockState(p).getBlock(), b -> {
            String s = String.valueOf(b);
            return s.substring(s.indexOf(':') + 1).replace("}", "");
        });
    }

    static boolean air(BlockPos p) { return Minecraft.getInstance().level.getBlockState(p).isAir(); }

    static BlockPos at(net.minecraft.world.entity.Entity e) {
        return new BlockPos((int) Math.floor(e.getX()), (int) Math.floor(e.getY()), (int) Math.floor(e.getZ()));
    }
}
