package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Tracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.List;

/** One puzzle. Add new ones to the list in DungeonModule. It only shows what to do and never clicks for you. */
abstract class Puzzle {
    /** Room names this works in, as they're written in rooms.json. */
    abstract List<String> rooms();
    /** Four times a second while you're in the room. */
    void tick(Minecraft mc, Room room) {}
    void draw(Room room, float partial) {}
    void chat(Room room, String text) {}
    void clicked(Room room, BlockPos at) {}
    /** You jumped more than a few blocks in one tick. */
    void teleported(Room room, BlockPos from, BlockPos to) {}
    void rows(List<Tracker.Row> rows) {}
    void reset() {}
}
