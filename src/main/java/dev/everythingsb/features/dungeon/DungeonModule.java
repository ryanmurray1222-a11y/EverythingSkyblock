package dev.everythingsb.features.dungeon;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dungeon room, secret route, blood rush line and puzzle help. */
public class DungeonModule implements Module, Tracker {
    private static final Pattern SECRETS = Pattern.compile("(\\d+)/(\\d+) Secrets");
    private final Scanner scanner = new Scanner();
    private final Routes routes = new Routes();
    private final BloodRush blood = new BloodRush();
    private final BossHelpers boss = new BossHelpers();
    private final List<Puzzle> puzzles = new ArrayList<>(SimplePuzzles.all());
    { puzzles.addAll(GridPuzzles.all()); }

    private Object world;
    private Room room;
    private Puzzle puzzle;
    private BlockPos before;
    private int ticks, found = -1, total = -1;
    private boolean frames = true;
    private String problem = "";

    @Override public String id() { return "dungeon"; }
    @Override public String name() { return "Dungeon Routes, Blood Rush and Puzzles"; }

    private static Config c() { return Config.INSTANCE; }
    private boolean on() { return Place.dungeon && !c().disabled.contains(id()); }

    @Override
    public void init() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (on() && player == Minecraft.getInstance().player) guard("click", () -> clicked(hit.getBlockPos()));
            return InteractionResult.PASS;
        });
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (!frames || !on()) return;
            try (var ignored = context.levelRenderer().collectPerFrameRenderThreadGizmos()) {
                draw(context.deltaTracker().getGameTimeDeltaPartialTick(false));
            } catch (Exception e) {
                frames = false; // draw once a tick instead
                problem = "drawing: " + e;
            }
        });
    }

    /** One broken part shouldn't stop the rest, or the game. */
    private void guard(String part, Runnable what) {
        try { what.run(); }
        catch (RuntimeException e) {
            if (!problem.startsWith(part)) { System.err.println("[everythingsb] dungeon " + part); e.printStackTrace(); }
            problem = part + ": " + e;
        }
    }

    private void clicked(BlockPos p) {
        routes.clicked(p);
        boss.clicked(p);
        if (puzzle != null && room != null) puzzle.clicked(room, p);
    }

    @Override
    public void tick(Minecraft mc) {
        if (world != mc.level) {
            world = mc.level;
            scanner.reset(); routes.forget(); blood.reset(); boss.reset();
            puzzles.forEach(Puzzle::reset);
            room = null; puzzle = null; before = null; found = total = -1;
        }
        if (!on()) return;
        Data.load();
        ticks++;
        while (Keys.ROUTE_NEXT.consumeClick()) routes.move(1);
        while (Keys.ROUTE_BACK.consumeClick()) routes.move(-1);
        guard("room", () -> scanner.tick(mc));
        if (scanner.current != room) {
            room = scanner.current;
            found = total = -1;
            puzzle = room == null ? null : puzzles.stream().filter(p -> p.rooms().contains(room.name())).findFirst().orElse(null);
        }
        if (c().dungeonRoutes) guard("route", () -> { routes.enter(room); routes.tick(); });
        BlockPos now = Room.at(mc.player);
        if (puzzle != null && before != null && Math.hypot(now.getX() - before.getX(), now.getZ() - before.getZ()) > 3) {
            BlockPos from = before;
            guard("puzzle", () -> puzzle.teleported(room, from, now));
        }
        before = now;
        if (ticks % 5 == 0) {
            if (puzzle != null && c().dungeonPuzzles) guard("puzzle", () -> puzzle.tick(mc, room));
            guard("boss", () -> boss.tick(mc, room));
        }
        if (ticks % 10 == 0 && c().dungeonBlood) guard("blood rush", () -> blood.tick(mc, room));
        if (!frames) guard("drawing", () -> draw(1));
    }

    private void draw(float partial) {
        if (c().dungeonRoutes && room != null) routes.draw(partial);
        if (c().dungeonBlood) blood.draw(partial);
        if (puzzle != null && room != null && c().dungeonPuzzles) puzzle.draw(room, partial);
        boss.draw(partial);
    }

    @Override
    public void chat(Component message, boolean overlay) {
        if (!on()) return;
        String text = message.getString().replaceAll("§.", "");
        if (overlay) {
            Matcher m = SECRETS.matcher(text);
            if (!m.find()) return;
            int n = Integer.parseInt(m.group(1));
            if (found >= 0 && n > found && Integer.parseInt(m.group(2)) == total) routes.counted();
            found = n;
            total = Integer.parseInt(m.group(2));
            return;
        }
        if (text.startsWith("[BOSS] The Watcher:") || text.equals("The BLOOD DOOR has been opened!")) blood.opened();
        if (puzzle != null && room != null && c().dungeonPuzzles) guard("puzzle", () -> puzzle.chat(room, text));
    }

    @Override public String trackerTitle() { return room == null ? "Dungeon" : room.name().replaceAll("[-_]", " ").replaceAll(" \\d+$", ""); }
    @Override public String headerText() { return total < 0 ? "" : found + "/" + total + " secrets"; }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return c().dungeonHud; }
    @Override public boolean showing() { return on(); }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() {}

    @Override
    public List<Row> rows() {
        if (!Place.dungeon) return List.of(Row.value("Route", "step 2 of 5", Ui.GREEN), Row.value("Etherwarp", "1 of 2", Ui.PURPLE),
                Row.value("Dungeonbreaker", "4 blocks", Ui.GOLD), Row.value("Blood rush", "Wither door, 2 doors", Ui.RED));
        List<Row> rows = new ArrayList<>();
        if (c().dungeonBlood) blood.rows(rows);
        if (c().dungeonRoutes) routes.rows(rows);
        if (puzzle != null && c().dungeonPuzzles) puzzle.rows(rows);
        if (room == null && !scanner.problem.isEmpty()) rows.add(Row.tip(scanner.problem));
        return rows;
    }

    @Override public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) { node.executes(x -> { Menu.open("Dungeons"); return 1; }); }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Dungeons", ui -> {
            Config c = c();
            ui.header("Secrets");
            ui.toggle("Secret routes", c.dungeonRoutes, () -> c.dungeonRoutes = !c.dungeonRoutes);
            ui.button("Routes made by", c.dungeonOtherRoutes ? "3ppopka" : "FlameOfWar", () -> c.dungeonOtherRoutes = !c.dungeonOtherRoutes);
            ui.toggle("Also show every other secret", c.dungeonAllSecrets, () -> c.dungeonAllSecrets = !c.dungeonAllSecrets);
            ui.note("Green line: walk. Purple: etherwarp here. Gold: break with the Dungeonbreaker. Red: Superboom. Blue: click. Green box: the secret. "
                    + "It moves on by itself. Keys to skip or go back are under Options > Controls.");
            ui.header("Blood rush");
            ui.toggle("Line to the next wither or blood door", c.dungeonBlood, () -> c.dungeonBlood = !c.dungeonBlood);
            ui.note("Follows the map in your hotbar, so it only knows rooms your team has found.");
            ui.header("Puzzles");
            ui.toggle("Solve puzzles", c.dungeonPuzzles, () -> c.dungeonPuzzles = !c.dungeonPuzzles);
            ui.note("Quiz, Three Weirdos, Blaze, Creeper Beams, Water Board, Ice Fill, Ice Path, Tic Tac Toe, Teleport Maze and Boulder.");
            ui.header("Right now");
            ui.line("Room", room == null ? "none recognised" : room.name(), Ui.WHITE);
            ui.line("Data still missing", !Place.dungeon && Data.missing().length() > 30 ? "loads in a dungeon" : Data.missing().isEmpty() ? "nothing" : Data.missing(), Ui.WHITE);
            if (!scanner.problem.isEmpty() || !problem.isEmpty()) ui.note("Problem: " + scanner.problem + " " + problem);
            ui.header("Thanks to");
            ui.note("Secret Routes Mod (yourboykyle, wyannnnn, FlameOfWar, 3ppopka and others) and Dungeon Rooms Mod (Quantizr) for rooms and routes, "
                    + "Odin for room fingerprints, and Skyblocker for water board timings and puzzle positions.");
        }));
    }
}
