package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Puzzles that only need a few facts: quiz, three weirdos, blaze, creeper beams, tic tac toe and the teleport maze. */
final class SimplePuzzles {
    static List<Puzzle> all() { return List.of(new Quiz(), new Weirdos(), new Blaze(), new Creeper(), new TicTacToe(), new Maze()); }

    private static String name(Entity e) { return e.getCustomName() == null ? "" : e.getCustomName().getString().replaceAll("§.", ""); }

    static final class Quiz extends Puzzle {
        private static final Map<String, List<String>> ANSWERS = new HashMap<>();
        private static void fact(String question, String... answers) { ANSWERS.put(question, List.of(answers)); }
        static {
            fact("What is the status of The Watcher?", "Stalker");
            fact("What is the status of Bonzo?", "New Necromancer");
            fact("What is the status of Scarf?", "Apprentice Necromancer");
            fact("What is the status of The Professor?", "Professor");
            fact("What is the status of Thorn?", "Shaman Necromancer");
            fact("What is the status of Livid?", "Master Necromancer");
            fact("What is the status of Sadan?", "Necromancer Lord");
            for (String lord : List.of("Maxor", "Storm", "Goldor", "Necron", "Maxor, Storm, Goldor, and Necron")) fact("What is the status of " + lord + "?", "The Wither Lords");
            fact("Which brother is on the Spider's Den?", "Rick");
            fact("What is the name of Rick's brother?", "Pat");
            // this question is two lines long, and the last one decides
            fact("glass?", "Wool Weaver");
            fact("What is the name of the person that upgrades pets?", "Kat");
            fact("What is the name of the lady of the Nether?", "Elle");
            fact("Which villager in the Village gives you a Rogue Sword?", "Jamie");
            fact("How many unique minions are there?", "69 Minions");
            fact("Which of these enemies does not spawn in the Spider's Den?", "Zombie Spider", "Cave Spider", "Wither Skeleton", "Dashing Spooder", "Broodfather", "Night Spider");
            fact("Which of these monsters only spawns at night?", "Zombie Villager", "Ghast");
            fact("Which of these is not a dragon in The End?", "Zoomer Dragon", "Weak Dragon", "Stonk Dragon", "Holy Dragon", "Boomer Dragon", "Booger Dragon", "Older Dragon", "Elder Dragon", "Stable Dragon", "Professor Dragon");
        }
        private static final Map<String, String> ISLANDS = Map.ofEntries(Map.entry("Spider's Den", "combat_1"), Map.entry("The End", "combat_3"),
                Map.entry("The Farming Islands", "farming_1"), Map.entry("Crimson Isle", "crimson_isle"), Map.entry("The Park", "foraging_1"),
                Map.entry("Jerry's Workshop", "winter"), Map.entry("Hub", "hub"), Map.entry("The Hub", "hub"), Map.entry("Deep Caverns", "mining_2"),
                Map.entry("Gold Mine", "mining_1"), Map.entry("Dungeon Hub", "dungeon_hub"));
        private static final Pattern CHOICE = Pattern.compile("^\\s*([ⓐⓑⓒ]) (.+?)\\s*$"), SOULS = Pattern.compile("How many (total )?Fairy Souls are there(?: in (.+))?\\?");
        private static final int[][] PADS = {{20, 70, 6}, {15, 70, 9}, {10, 70, 6}};

        private List<String> right = List.of();
        private String shown = "";
        private int pad = -1;

        @Override List<String> rooms() { return List.of("Trivia-Room"); }
        @Override void reset() { right = List.of(); shown = ""; pad = -1; }

        static List<String> answer(String question) {
            if (question.equals("What SkyBlock year is it?")) return List.of("Year " + ((System.currentTimeMillis() - 1_560_275_700_000L) / 446_400_000L + 1));
            Matcher m = SOULS.matcher(question);
            if (m.matches()) {
                var souls = Data.object("souls");
                if (m.group(1) != null || m.group(2) == null) return souls.has("Max Souls") ? List.of(souls.get("Max Souls").getAsInt() + " Fairy Souls") : List.of();
                String island = ISLANDS.get(m.group(2));
                return island != null && souls.has(island) ? List.of(souls.getAsJsonArray(island).size() + " Fairy Souls") : List.of();
            }
            return ANSWERS.getOrDefault(question, List.of());
        }

        @Override
        void chat(Room room, String text) {
            if (text.startsWith("[STATUE] Oruo the Omniscient:")) { reset(); return; }
            Matcher c = CHOICE.matcher(text);
            if (c.matches()) {
                if (!right.contains(c.group(2))) return;
                pad = "ⓐⓑⓒ".indexOf(c.group(1));
                shown = c.group(2);
            } else if (text.startsWith(" ") && text.endsWith("?")) {
                reset();
                right = answer(text.trim());
                if (right.isEmpty()) shown = "answer not known";
            }
        }

        @Override
        void draw(Room room, float partial) {
            if (pad < 0) return;
            BlockPos p = room.world(PADS[pad][0], PADS[pad][1], PADS[pad][2]);
            Draw.box(p, Ui.GREEN);
            Draw.label(shown, p, 0, Ui.GREEN);
        }

        @Override void rows(List<Tracker.Row> rows) { if (!shown.isEmpty()) rows.add(Tracker.Row.value("Answer", shown, pad < 0 ? Ui.RED : Ui.GREEN)); }
    }

    static final class Weirdos extends Puzzle {
        private static final Pattern NPC = Pattern.compile("^\\[NPC] (\\w+): (.+)$");
        /** Only the one with the reward can say one of these, whichever of them is lying. */
        private static final List<Pattern> TRUE = List.of(
                Pattern.compile("The reward is not in my chest!"), Pattern.compile("The reward isn't in any of our chests\\."),
                Pattern.compile("My chest doesn't have the reward\\. We are all telling the truth\\."), Pattern.compile("My chest has the reward and I'm telling the truth!"),
                Pattern.compile("At least one of them is lying, and the reward is not in \\w+'s chest!"),
                Pattern.compile("Both of them are telling the truth\\. Also, \\w+ has the reward in their chest!"));
        private static final int[][] STANDS = {{13, 69, 24}, {15, 69, 25}, {17, 69, 24}};
        private BlockPos chest;
        private String who = "";

        @Override List<String> rooms() { return List.of("Three-Chests"); }
        @Override void reset() { chest = null; who = ""; }

        static boolean right(String line) { return TRUE.stream().anyMatch(p -> p.matcher(line).matches()); }

        @Override
        void chat(Room room, String text) {
            Matcher m = NPC.matcher(text.trim());
            if (!m.matches() || !right(m.group(2))) return;
            who = m.group(1);
            for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
                if (!name(e).equals(who)) continue;
                for (int[] s : STANDS) if (room.world(s[0], s[1], s[2]).equals(Room.at(e)) || Math.hypot(room.world(s[0], 0, s[2]).getX() + 0.5 - e.getX(), room.world(s[0], 0, s[2]).getZ() + 0.5 - e.getZ()) < 1)
                    chest = room.world(s[0] + 1, s[1], s[2]);
            }
        }

        @Override void draw(Room room, float partial) { if (chest != null) { Draw.box(chest, Ui.GREEN); Draw.label("Open this one", chest, 0, Ui.GREEN); } }
        @Override void rows(List<Tracker.Row> rows) { if (!who.isEmpty()) rows.add(Tracker.Row.value("Open the chest of", who, Ui.GREEN)); }
    }

    static final class Blaze extends Puzzle {
        private static final Pattern HEALTH = Pattern.compile("Blaze .*/([\\d,]+)");
        private List<Entity> order = List.of();

        @Override List<String> rooms() { return List.of("Blaze-Room-1-High", "Blaze-Room-1-Low"); }
        @Override void reset() { order = List.of(); }

        @Override
        void tick(Minecraft mc, Room room) {
            Map<Entity, Integer> health = new HashMap<>();
            for (Entity e : mc.level.entitiesForRendering()) {
                Matcher m = HEALTH.matcher(name(e));
                if (m.find() && e.distanceTo(mc.player) < 120) health.put(e, Integer.parseInt(m.group(1).replace(",", "")));
            }
            List<Entity> sorted = new ArrayList<>(health.keySet());
            sorted.sort(Comparator.comparing(health::get));
            // below the walkway you start with the most health, above it with the least
            if (!sorted.isEmpty() && sorted.getFirst().getY() < 69) Collections.reverse(sorted);
            order = sorted;
        }

        @Override
        void draw(Room room, float partial) {
            List<Vec3> line = new ArrayList<>();
            int[] colors = {Ui.GREEN, Ui.GOLD, Ui.RED};
            for (int i = 0; i < Math.min(3, order.size()); i++) {
                Vec3 p = order.get(i).getPosition(partial);
                Draw.box(p.x - 0.5, p.y - 2, p.z - 0.5, p.x + 0.5, p.y, p.z + 0.5, colors[i]);
                line.add(new Vec3(p.x, p.y - 1, p.z));
            }
            Draw.path(line, Ui.WHITE, 3);
        }

        @Override void rows(List<Tracker.Row> rows) { if (!order.isEmpty()) rows.add(Tracker.Row.value("Blazes left", order.size() + ", shoot green", Ui.GREEN)); }
    }

    static final class Creeper extends Puzzle {
        private static final int[] COLORS = {Ui.BLUE, Ui.GREEN, Ui.GOLD, Ui.PURPLE, Ui.RED};
        private List<BlockPos[]> beams = List.of();

        @Override List<String> rooms() { return List.of("Creeper-Room"); }
        @Override void reset() { beams = List.of(); }

        private static boolean lamp(BlockPos p) { String b = Room.block(p); return b.equals("sea_lantern") || b.equals("prismarine"); }

        @Override
        void tick(Minecraft mc, Room room) {
            if (!beams.isEmpty()) return;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!e.getClass().getSimpleName().equals("Creeper") || !lamp(new BlockPos(Room.at(e).getX(), 74, Room.at(e).getZ()))) continue;
                int x = Room.at(e).getX(), z = Room.at(e).getZ();
                List<BlockPos> lamps = new ArrayList<>();
                for (int a = x - 15; a <= x + 16; a++) for (int y = 68; y <= 86; y++) for (int b = z - 15; b <= z + 16; b++)
                    if (lamp(new BlockPos(a, y, b))) lamps.add(new BlockPos(a, y, b));
                beams = pairs(new Vec3(x + 0.5, 75.75, z + 0.5), lamps);
                return;
            }
        }

        /** Pairs of lamps whose beam passes closest to the creeper, each lamp used once. */
        static List<BlockPos[]> pairs(Vec3 creeper, List<BlockPos> lamps) {
            record Beam(BlockPos a, BlockPos b, double off) {}
            List<Beam> all = new ArrayList<>();
            for (int i = 0; i < lamps.size(); i++) for (int j = i + 1; j < lamps.size(); j++) {
                Vec3 a = Room.center(lamps.get(i)), b = Room.center(lamps.get(j));
                all.add(new Beam(lamps.get(i), lamps.get(j), off(creeper, a, b)));
            }
            all.sort(Comparator.comparingDouble(Beam::off));
            List<BlockPos[]> out = new ArrayList<>();
            Set<BlockPos> used = new HashSet<>();
            for (Beam b : all) {
                if (out.size() == 5 || used.contains(b.a()) || used.contains(b.b())) continue;
                used.add(b.a());
                used.add(b.b());
                out.add(new BlockPos[] {b.a(), b.b()});
            }
            return out;
        }

        private static double off(Vec3 p, Vec3 a, Vec3 b) {
            double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z, px = p.x - a.x, py = p.y - a.y, pz = p.z - a.z;
            double cx = py * dz - pz * dy, cy = pz * dx - px * dz, cz = px * dy - py * dx;
            return Math.sqrt(cx * cx + cy * cy + cz * cz) / Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        @Override
        void draw(Room room, float partial) {
            for (int i = 0; i < beams.size(); i++) {
                BlockPos a = beams.get(i)[0], b = beams.get(i)[1];
                if (Room.block(a).equals("prismarine") && Room.block(b).equals("prismarine")) continue;
                Draw.box(a, COLORS[i]);
                Draw.box(b, COLORS[i]);
                Draw.line(Room.center(a), Room.center(b), COLORS[i], 3);
            }
        }
    }

    static final class TicTacToe extends Puzzle {
        private BlockPos best;

        @Override List<String> rooms() { return List.of("Tic-Tac-Toe-1"); }
        @Override void reset() { best = null; }

        @Override
        void tick(Minecraft mc, Room room) {
            best = null;
            char[] board = new char[9];
            int used = 0;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!(e instanceof ItemFrame frame) || e.distanceTo(mc.player) > 30 || !frame.hasFramedMap()) continue;
                used++;
                var map = MapItem.getSavedData(frame.getFramedMapId(frame.getItem()), mc.level);
                BlockPos p = room.local(Room.at(e));
                int row = 72 - p.getY(), column = 17 - p.getZ();
                if (map == null || row < 0 || row > 2 || column < 0 || column > 2) continue;
                int color = map.colors[64 + 64 * 128] & 255;
                board[row * 3 + column] = color == 114 ? 'X' : color == 33 ? 'O' : 0;
            }
            // the computer starts, so it's your turn when an odd number is filled in
            if (used % 2 == 0 || used == 9) return;
            int move = move(board);
            if (move >= 0) best = room.world(8, 72 - move / 3, 17 - move % 3);
        }

        /** Your best square. You're O. */
        static int move(char[] board) {
            int pick = -1, top = -100;
            for (int i = 0; i < 9; i++) {
                if (board[i] != 0) continue;
                board[i] = 'O';
                int score = score(board, 'X', 1);
                board[i] = 0;
                if (score > top) { top = score; pick = i; }
            }
            return pick;
        }

        private static int score(char[] b, char turn, int depth) {
            if (won(b, 'O')) return 10 - depth;
            if (won(b, 'X')) return depth - 10;
            int best = turn == 'O' ? -100 : 100;
            boolean full = true;
            for (int i = 0; i < 9; i++) {
                if (b[i] != 0) continue;
                full = false;
                b[i] = turn;
                int s = score(b, turn == 'O' ? 'X' : 'O', depth + 1);
                b[i] = 0;
                best = turn == 'O' ? Math.max(best, s) : Math.min(best, s);
            }
            return full ? 0 : best;
        }

        private static boolean won(char[] b, char who) {
            for (int[] l : new int[][] {{0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}})
                if (b[l[0]] == who && b[l[1]] == who && b[l[2]] == who) return true;
            return false;
        }

        @Override void draw(Room room, float partial) { if (best != null) { Draw.box(best, Ui.GREEN); Draw.pointer(Room.center(best), Ui.GREEN, partial); } }
    }

    static final class Maze extends Puzzle {
        private static final List<BlockPos> PADS = new ArrayList<>();
        static {
            int[][] rows = {{6, 4, 10, 20, 26}, {12, 4, 10, 20, 26}, {14, 4, 10, 20, 26}, {20, 4, 10, 20, 26}, {22, 4, 10, 12, 18, 20, 26}, {28, 4, 10, 12, 18, 20, 26}};
            for (int[] r : rows) for (int i = 1; i < r.length; i++) PADS.add(new BlockPos(r[i], 69, r[0]));
        }
        private final Set<BlockPos> used = new HashSet<>();

        @Override List<String> rooms() { return List.of("Teleport-Pad-Room"); }
        @Override void reset() { used.clear(); }

        @Override
        void teleported(Room room, BlockPos from, BlockPos to) {
            for (BlockPos end : List.of(from, to)) {
                BlockPos p = room.local(end);
                for (BlockPos pad : PADS) if (Math.abs(pad.getX() - p.getX()) <= 1 && Math.abs(pad.getZ() - p.getZ()) <= 1) used.add(pad);
            }
        }

        private List<BlockPos> left() { return PADS.stream().filter(p -> !used.contains(p)).toList(); }

        @Override
        void draw(Room room, float partial) {
            for (BlockPos p : used) Draw.box(room.world(p), Ui.RED);
            if (left().size() != 1) return;
            Draw.box(room.world(left().getFirst()), Ui.GREEN);
            Draw.pointer(Room.center(room.world(left().getFirst())), Ui.GREEN, partial);
        }

        @Override void rows(List<Tracker.Row> rows) { rows.add(Tracker.Row.value("Pads not tried", left().size() + ", avoid red", Ui.GREEN)); }
    }
}
