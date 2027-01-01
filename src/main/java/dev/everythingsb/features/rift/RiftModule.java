package dev.everythingsb.features.rift;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Rift time left, and arrows to Enigma Souls you haven't found and unbroken Blood Effigies. */
public class RiftModule implements Module, Tracker {
    private record Soul(String name, double x, double y, double z) {}
    private static final String[] ROUTES = {"Enigma Souls", "Blood Effigies", "Off"};
    private static final Pattern TIME = Pattern.compile("((?:\\d+m ?)?\\d+s|[\\d,]+)ф");
    private static final double[][] EFFIGIES = {{150.5, 73, 95.5}, {193.5, 87, 119.5}, {235.5, 104, 147.5},
            {240.5, 123, 118.5}, {262.5, 93, 94.5}, {293.5, 90, 134.5}};
    private static final long EFFIGY_MS = 20 * 60_000;

    private final List<Soul> souls = new ArrayList<>();
    private final long[] broken = new long[EFFIGIES.length];
    private boolean inRift;
    private String time = "";
    private int ticks;

    @Override public String id() { return "rift"; }
    @Override public String name() { return "Rift Helper"; }

    @Override
    public void init() {
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/enigma_souls.txt")), StandardCharsets.UTF_8))) {
            in.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).forEach(l -> {
                String[] p = l.split(" ", 4);
                souls.add(new Soul(p[3], Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])));
            });
        } catch (Exception e) {
            System.err.println("[everythingsb] enigma_souls.txt: " + e);
        }
    }

    @Override
    public void tick(Minecraft mc) {
        if (++ticks % 20 != 0) return;
        inRift = false;
        if (mc.getConnection() != null) for (var p : mc.getConnection().getListedOnlinePlayers()) {
            if (p.getTabListDisplayName() == null) continue;
            String line = Stacks.clean(p.getTabListDisplayName().getString());
            if (line.startsWith("Area:") && line.contains("Rift")) inRift = true;
        }
        if (!inRift) { time = ""; return; }
        // an effigy is a redstone block, and bedrock while it's broken
        for (int i = 0; i < EFFIGIES.length; i++) {
            Boolean state = effigyBroken(mc, EFFIGIES[i]);
            if (state == null) continue;
            if (!state) broken[i] = 0;
            else if (broken[i] == 0) broken[i] = System.currentTimeMillis();
        }
    }

    private static Boolean effigyBroken(Minecraft mc, double[] e) {
        for (int dy = 0; dy <= 8; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Block b = mc.level.getBlockState(new BlockPos((int) Math.floor(e[0]) + dx, (int) e[1] - 1 + dy, (int) Math.floor(e[2]) + dz)).getBlock();
            if (b == Blocks.REDSTONE_BLOCK) return false;
            if (b == Blocks.BEDROCK) return true;
        }
        return null;
    }

    @Override
    public void chat(Component message, boolean overlay) {
        String text = Stacks.clean(message.getString());
        if (overlay) {
            Matcher m = TIME.matcher(text);
            if (m.find()) time = m.group(1);
            return;
        }
        if (!inRift || !text.contains("Enigma Soul") || text.matches("^[^\\n]{0,40}\\w: .*")) return;
        souls.stream().filter(s -> Nav.distance(s.x(), s.y(), s.z()) < 12)
                .min(Comparator.comparingDouble(s -> Nav.distance(s.x(), s.y(), s.z())))
                .ifPresent(s -> { if (Config.INSTANCE.enigmaSouls.add(s.name())) Config.INSTANCE.save(); });
    }

    private static void nextRoute() { Config.INSTANCE.riftRoute = (Config.INSTANCE.riftRoute + 1) % ROUTES.length; }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Rift"); return 1; });
    }

    @Override public String trackerTitle() { return "The Rift"; }
    @Override public String headerText() { return time; }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.riftHud; }
    @Override public boolean showing() { return inRift; }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() {}

    @Override
    public List<Row> rows() {
        if (!inRift) return List.of(Row.value("Enigma Souls", "12/52", Ui.PURPLE), Row.value("Tel Kar", "↖ 42m", Ui.GREEN));
        List<Row> rows = new ArrayList<>();
        var found = Config.INSTANCE.enigmaSouls;
        rows.add(Row.value("Enigma Souls", found.size() + "/" + souls.size(), Ui.PURPLE));
        if (Config.INSTANCE.riftRoute == 0) {
            rows.add(Row.line());
            souls.stream().filter(s -> !found.contains(s.name()))
                    .sorted(Comparator.comparingDouble(s -> Nav.distance(s.x(), s.y(), s.z()))).limit(3)
                    .forEach(s -> rows.add(Row.value(s.name(), Nav.to(s.x(), s.y(), s.z()), Ui.GREEN)));
        } else if (Config.INSTANCE.riftRoute == 1) {
            rows.add(Row.line());
            for (int i = 0; i < EFFIGIES.length; i++) {
                long left = broken[i] == 0 ? 0 : EFFIGY_MS - (System.currentTimeMillis() - broken[i]);
                double[] e = EFFIGIES[i];
                rows.add(left > 0 ? Row.value("Effigy " + (i + 1) + " broken", left / 60_000 + "m left", Ui.DIM)
                        : Row.value("Effigy " + (i + 1), Nav.to(e[0], e[1], e[2]), Ui.RED));
            }
        }
        return rows;
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Rift", ui -> {
            var found = Config.INSTANCE.enigmaSouls;
            ui.header("Rift helper");
            ui.button("Point to", ROUTES[Config.INSTANCE.riftRoute], RiftModule::nextRoute);
            ui.note("Souls tick themselves off when you collect them, or click one again in game. You can also click them here.");
            ui.header("Enigma Souls " + found.size() + "/" + souls.size());
            for (Soul s : souls) ui.check(s.name(), found.contains(s.name()), () -> { if (!found.remove(s.name())) found.add(s.name()); });
        }));
    }
}
