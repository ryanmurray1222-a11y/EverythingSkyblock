package dev.everythingsb.features.dungeon;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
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
    /** The puzzle room you're in, and how often it has been looked at. */
    private Board board;
    private int looks;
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
        AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> {
            if (on() && player == Minecraft.getInstance().player) guard("click", () -> routes.attacked(pos, held()));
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

    private static String held() { return Stacks.id(Minecraft.getInstance().player.getMainHandItem()); }

    private void clicked(BlockPos p) {
        routes.clicked(p, held());
        boss.clicked(p);
        if (puzzle != null && board != null) puzzle.clicked(board, p);
    }

    /** Looks for a puzzle a few times after you walk in, because parts of it can appear late. */
    private void recognise(Minecraft mc) {
        if (scanner.board != board) {
            board = scanner.board;
            looks = 0;
            if (puzzle != null) puzzle.reset();
            puzzle = null;
        }
        if (board == null) return;
        // these two start when somebody talks, however long you've been here
        if (puzzle == null) for (Puzzle p : puzzles) if ((p.name().equals("Quiz") || p.name().equals("Three Weirdos")) && p.here(mc, board)) puzzle = p;
        if (puzzle == null && looks < 10 && ticks % 20 == 0) {
            looks++;
            board.scan();
            for (Puzzle p : puzzles) if (puzzle == null && p.here(mc, board)) puzzle = p;
        }
        if (puzzle != null && room != null && !room.name().equals(puzzle.name()) && room.name().matches("Room \\d+")) { room.entry().name = puzzle.name(); Book.changed(); }
    }

    @Override
    public void tick(Minecraft mc) {
        if (world != mc.level) {
            world = mc.level;
            scanner.reset(); routes.forget(); blood.reset(); boss.reset();
            puzzles.forEach(Puzzle::reset);
            Book.save();
            board = null; room = null; puzzle = null; before = null; found = total = -1;
        }
        if (!on()) return;
        Book.load();
        Data.load();
        ticks++;
        while (Keys.ROUTE_NEXT.consumeClick()) routes.move(1);
        while (Keys.ROUTE_BACK.consumeClick()) routes.move(-1);
        guard("room", () -> scanner.tick(mc));
        if (scanner.current != room) {
            room = scanner.current;
            found = total = -1;
        }
        if (c().dungeonRoutes) guard("route", () -> { routes.enter(room); routes.tick(mc); });
        guard("puzzle", () -> recognise(mc));
        if (ticks % 600 == 0) Book.save();
        BlockPos now = Room.at(mc.player);
        if (puzzle != null && before != null && Math.hypot(now.getX() - before.getX(), now.getZ() - before.getZ()) > 3) {
            BlockPos from = before;
            guard("puzzle", () -> puzzle.teleported(board, from, now));
        }
        before = now;
        if (ticks % 5 == 0) {
            if (puzzle != null && c().dungeonPuzzles) guard("puzzle", () -> puzzle.tick(mc, board));
            guard("boss", () -> boss.tick(mc, Scanner.outside(mc)));
        }
        if (ticks % 10 == 0 && c().dungeonBlood) guard("blood rush", () -> blood.tick(mc));
        if (!frames) guard("drawing", () -> draw(1));
    }

    private void draw(float partial) {
        if (c().dungeonRoutes && room != null) routes.draw(partial);
        if (c().dungeonBlood) blood.draw(partial);
        if (puzzle != null && board != null && c().dungeonPuzzles) puzzle.draw(board, partial);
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
            if (c().dungeonRoutes && found >= 0 && n > found && Integer.parseInt(m.group(2)) == total) routes.counted(total);
            found = n;
            total = Integer.parseInt(m.group(2));
            return;
        }
        if (text.startsWith("[BOSS] The Watcher:") || text.equals("The BLOOD DOOR has been opened!")) blood.opened();
        if (c().dungeonPuzzles) for (Puzzle p : puzzles) guard("puzzle", () -> p.chat(text));
    }

    @Override public String trackerTitle() { return room == null ? "Dungeon" : room.name(); }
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

    @Override
    public void shutdown() { routes.forget(); Book.save(); }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(x -> { Menu.open("Dungeons"); return 1; });
        node.then(ClientCommands.literal("name").then(ClientCommands.argument("name", StringArgumentType.greedyString()).executes(x -> {
            if (room == null) { Commands.say("Stand in a dungeon room first."); return 0; }
            room.entry().name = StringArgumentType.getString(x, "name").trim();
            Book.changed();
            Commands.say("This room is called " + room.name() + " from now on.");
            return 1;
        })));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Dungeons", ui -> {
            Config c = c();
            ui.header("Secrets");
            ui.toggle("Secret routes", c.dungeonRoutes, () -> c.dungeonRoutes = !c.dungeonRoutes);
            ui.toggle("Record routes and secrets while you play", c.dungeonRecord, () -> c.dungeonRecord = !c.dungeonRecord);
            ui.button("Route set", c.dungeonOtherRoutes ? "2" : "1", () -> c.dungeonOtherRoutes = !c.dungeonOtherRoutes);
            ui.toggle("Also show every other secret", c.dungeonAllSecrets, () -> c.dungeonAllSecrets = !c.dungeonAllSecrets);
            ui.note("Play a room and your way through it is saved. A run with more secrets, or the same in less time, replaces it. Each room has two sets. "
                    + "/se dungeon name gives the room you're in a name.");
            ui.button("Forget this room's route", room == null ? "no room" : room.name(), routes::clear);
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
            ui.line("Puzzle", puzzle == null ? "none" : puzzle.name(), Ui.WHITE);
            ui.line("Rooms learned", String.valueOf(Book.rooms()), Ui.WHITE);
            if (!scanner.problem.isEmpty() || !problem.isEmpty()) ui.note("Problem: " + scanner.problem + " " + problem);
        }));
    }
}
