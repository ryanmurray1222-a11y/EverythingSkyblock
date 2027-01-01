package dev.everythingsb.features.visual;

import dev.everythingsb.core.Module;
import dev.everythingsb.features.dungeon.Draw;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** A purple box on the block you'd etherwarp to while holding an Aspect of the Void. */
public class EtherwarpModule implements Module {
    private static final int PURPLE = 0xFFC060FF;
    private boolean frames = true;

    @Override public String id() { return "etherwarp"; }
    @Override public String name() { return "Aspect of the Void Highlight"; }

    @Override
    public void init() {
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (!frames || !Config.INSTANCE.etherwarp || Config.INSTANCE.disabled.contains(id())) return;
            try (var ignored = context.levelRenderer().collectPerFrameRenderThreadGizmos()) {
                draw(context.deltaTracker().getGameTimeDeltaPartialTick(false));
            } catch (Exception e) {
                frames = false;
                System.err.println("[everythingsb] etherwarp: " + e);
            }
        });
    }

    private static void draw(float partial) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack held = mc.player.getMainHandItem();
        String id = held == null ? "" : Stacks.id(held);
        if (!id.equals("ASPECT_OF_THE_VOID") && !(id.equals("ASPECT_OF_THE_END") && Stacks.data(held).getIntOr("ethermerge", 0) > 0)) return;
        BlockPos at = target(mc.player.getEyePosition(partial), mc.player.getViewVector(partial), 57 + Stacks.data(held).getIntOr("tuned_transmission", 0));
        if (at == null) return;
        double e = 0.003;
        // three boxes inside each other make the outline look solid
        for (int i = 0; i < 3; i++) Draw.box(at.getX() - e + i * 0.02, at.getY() - e + i * 0.02, at.getZ() - e + i * 0.02,
                at.getX() + 1 + e - i * 0.02, at.getY() + 1 + e - i * 0.02, at.getZ() + 1 + e - i * 0.02, PURPLE);
    }

    /** The first solid block along your view, if there's room to stand on it. */
    static BlockPos target(Vec3 eye, Vec3 look, int reach) {
        BlockPos last = null;
        for (double d = 0; d <= reach; d += 0.1) {
            BlockPos p = new BlockPos((int) Math.floor(eye.x + look.x * d), (int) Math.floor(eye.y + look.y * d), (int) Math.floor(eye.z + look.z * d));
            if (p.equals(last)) continue;
            last = p;
            if (open(p)) continue;
            return open(new BlockPos(p.getX(), p.getY() + 1, p.getZ())) && open(new BlockPos(p.getX(), p.getY() + 2, p.getZ())) ? p : null;
        }
        return null;
    }

    /** Air and things you can walk through, like grass. */
    private static boolean open(BlockPos p) {
        var level = Minecraft.getInstance().level;
        var state = level.getBlockState(p);
        return state.isAir() || state.getCollisionShape(level, p).isEmpty();
    }
}
