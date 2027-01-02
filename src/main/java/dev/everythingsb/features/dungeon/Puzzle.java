package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Tracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.List;

/** One puzzle. Add new ones to the list in DungeonModule. It only shows what to do and never clicks for you. */
abstract class Puzzle {
    abstract String name();
    /** Is this the puzzle in this room? Goes by what's in it. The room has just been scanned. */
    abstract boolean here(Minecraft mc, Board room);
    /** Four times a second while you're in the room. */
    void tick(Minecraft mc, Board room) {}
    void draw(Board room, float partial) {}
    /** Every chat line, also before the puzzle is recognised. */
    void chat(String text) {}
    void clicked(Board room, BlockPos at) {}
    /** You jumped more than a few blocks in one tick. */
    void teleported(Board room, BlockPos from, BlockPos to) {}
    void rows(List<Tracker.Row> rows) {}
    void reset() {}
}
