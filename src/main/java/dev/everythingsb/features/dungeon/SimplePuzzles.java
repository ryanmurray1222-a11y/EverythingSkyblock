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

    private static String tag(Entity e) { return e.getCustomName() == null ? "" : e.getCustomName().getString().replaceAll("§.", ""); }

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

        private List<String> right = List.of();
        private String shown = "";
        private String letter = "";
        private boolean talking;
        private BlockPos pad;

        @Override String name() { return "Quiz"; }
        @Override boolean here(Minecraft mc, Board room) { return talking; }
        @Override void reset() { clear(); talking = false; }
        private void clear() { right = List.of(); shown = letter = ""; pad = null; }

        static List<String> answer(String question) {
            if (question.equals("What SkyBlock year is it?")) return List.of("Year " + ((System.currentTimeMillis() - 1_560_275_700_000L) / 446_400_000L + 1));
            Matcher m = SOULS.matcher(question);
            if (m.matches()) {
                var souls = Data.souls();
                if (m.group(1) != null || m.group(2) == null) return souls.has("Max Souls") ? List.of(souls.get("Max Souls").getAsInt() + " Fairy Souls") : List.of();
                String island = ISLANDS.get(m.group(2));
                return island != null && souls.has(island) ? List.of(souls.getAsJsonArray(island).size() + " Fairy Souls") : List.of();
            }
            return ANSWERS.getOrDefault(question, List.of());
        }

        @Override
        void chat(String text) {
            if (text.startsWith("[STATUE] Oruo the Omniscient:")) { clear(); talking = true; return; }
            if (!talking) return;
            Matcher c = CHOICE.matcher(text);
            if (c.matches()) {
                if (!right.contains(c.group(2))) return;
                letter = c.group(1);
                shown = c.group(2);
            } else if (text.startsWith(" ") && text.endsWith("?")) {
                clear();
                right = answer(text.trim());
                if (right.isEmpty()) shown = "answer not known";
            }
        }

        /** The letters also float above the buttons. */
        @Override
        void tick(Minecraft mc, Board room) {
            pad = null;
            if (letter.isEmpty()) return;
            for (Entity e : mc.level.entitiesForRendering())
                if (room.has(e) && tag(e).contains(letter)) pad = new BlockPos(Room.at(e).getX(), Room.at(e).getY() - 1, Room.at(e).getZ());
        }

        @Override
        void draw(Board room, float partial) {
            if (pad == null) return;
            Draw.box(pad, Ui.GREEN);
            Draw.label(shown, pad, 0, Ui.GREEN);
        }

        @Override void rows(List<Tracker.Row> rows) { if (!shown.isEmpty()) rows.add(Tracker.Row.value("Answer", shown, letter.isEmpty() ? Ui.RED : Ui.GREEN)); }
    }

    static final class Weirdos extends Puzzle {
        private static final Pattern NPC = Pattern.compile("^\\[NPC] (\\w+): (.+)$");
        /** Only the one with the reward can say one of these, whichever of them is lying. */
        private static final List<Pattern> TRUE = List.of(
                Pattern.compile("The reward is not in my chest!"), Pattern.compile("The reward isn't in any of our chests\\."),
                Pattern.compile("My chest doesn't have the reward\\. We are all telling the truth\\."), Pattern.compile("My chest has the reward and I'm telling the truth!"),
                Pattern.compile("At least one of them is lying, and the reward is not in \\w+'s chest!"),
                Pattern.compile("Both of them are telling the truth\\. Also, \\w+ has the reward in their chest!"));
        private BlockPos chest;
        private String who = "";

        @Override String name() { return "Three Weirdos"; }
        @Override boolean here(Minecraft mc, Board room) { return !who.isEmpty(); }
        @Override void reset() { chest = null; who = ""; }

        static boolean right(String line) { return TRUE.stream().anyMatch(p -> p.matcher(line).matches()); }

        @Override
        void chat(String text) {
            Matcher m = NPC.matcher(text.trim());
            if (!m.matches() || !right(m.group(2))) return;
            who = m.group(1);
            chest = null;
        }

        /** Everyone stands next to their own chest. */
        @Override
        void tick(Minecraft mc, Board room) {
            if (chest != null) return;
            double best = 4;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!room.has(e) || !tag(e).equals(who)) continue;
                BlockPos at = Room.at(e);
                for (int x = -3; x <= 3; x++) for (int y = -2; y <= 2; y++) for (int z = -3; z <= 3; z++) {
                    BlockPos p = new BlockPos(at.getX() + x, at.getY() + y, at.getZ() + z);
                    double far = Math.hypot(p.getX() + 0.5 - e.getX(), p.getZ() + 0.5 - e.getZ());
                    if (far < best && Room.block(p).endsWith("chest")) { best = far; chest = p; }
                }
            }
        }

        @Override void draw(Board room, float partial) { if (chest != null) { Draw.box(chest, Ui.GREEN); Draw.label("Open this one", chest, 0, Ui.GREEN); } }
        @Override void rows(List<Tracker.Row> rows) { if (!who.isEmpty()) rows.add(Tracker.Row.value("Open the chest of", who, Ui.GREEN)); }
    }

    static final class Blaze extends Puzzle {
        private static final Pattern HEALTH = Pattern.compile("Blaze .*/([\\d,]+)");
        private List<Entity> order = List.of();

        @Override String name() { return "Higher or Lower"; }
        @Override boolean here(Minecraft mc, Board room) { return !blazes(mc, room).isEmpty(); }
        @Override void reset() { order = List.of(); }

        private static Map<Entity, Integer> blazes(Minecraft mc, Board room) {
            Map<Entity, Integer> health = new HashMap<>();
            for (Entity e : mc.level.entitiesForRendering()) {
                Matcher m = HEALTH.matcher(tag(e));
                if (room.has(e) && m.find()) health.put(e, Integer.parseInt(m.group(1).replace(",", "")));
            }
            return health;
        }

        @Override
        void tick(Minecraft mc, Board room) {
            Map<Entity, Integer> health = blazes(mc, room);
            List<Entity> sorted = new ArrayList<>(health.keySet());
            sorted.sort(Comparator.comparing(health::get));
            // below the walkway you start with the most health, above it with the least
            if (!sorted.isEmpty() && sorted.getFirst().getY() < 69) Collections.reverse(sorted);
            order = sorted;
        }

        @Override
        void draw(Board room, float partial) {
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

        @Override String name() { return "Creeper Beams"; }
        @Override boolean here(Minecraft mc, Board room) {
            return !room.entities("Creeper").isEmpty() && room.find("sea_lantern", "prismarine").size() >= 6;
        }
        @Override void reset() { beams = List.of(); }

        @Override
        void tick(Minecraft mc, Board room) {
            if (!beams.isEmpty()) return;
            List<Entity> creepers = room.entities("Creeper");
            if (creepers.isEmpty()) return;
            Entity e = creepers.getFirst();
            BlockPos under = new BlockPos(Room.at(e).getX(), 0, Room.at(e).getZ());
            List<BlockPos> lamps = new ArrayList<>();
            // what the creeper stands on is made of the same blocks
            for (BlockPos p : room.find("sea_lantern", "prismarine")) if (Math.hypot(p.getX() - under.getX(), p.getZ() - under.getZ()) > 3 && shown(p)) lamps.add(p);
            beams = pairs(new Vec3(e.getX(), e.getY() + 0.85, e.getZ()), lamps);
        }

        /** Lamps stick out into the room, unlike blocks inside a wall. */
        private static boolean shown(BlockPos p) {
            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
                if (Room.air(new BlockPos(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2]))) return true;
            return false;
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
        void draw(Board room, float partial) {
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

        @Override String name() { return "Tic Tac Toe"; }
        @Override boolean here(Minecraft mc, Board room) { return !frames(mc, room).isEmpty() && grid(frames(mc, room), room) != null; }
        @Override void reset() { best = null; }

        private static Map<BlockPos, ItemFrame> frames(Minecraft mc, Board room) {
            Map<BlockPos, ItemFrame> out = new HashMap<>();
            for (Entity e : mc.level.entitiesForRendering()) if (e instanceof ItemFrame f && room.has(e) && f.hasFramedMap()) out.put(Room.at(e), f);
            return out;
        }

        /** The nine squares: a map where somebody has played, a button everywhere else. Top left first. */
        private static BlockPos[] grid(Map<BlockPos, ItemFrame> frames, Board room) {
            BlockPos one = frames.keySet().iterator().next();
            List<BlockPos> all = new ArrayList<>(frames.keySet());
            for (int x = -3; x <= 3; x++) for (int y = -2; y <= 2; y++) for (int z = -3; z <= 3; z++) {
                BlockPos p = new BlockPos(one.getX() + x, one.getY() + y, one.getZ() + z);
                if (Room.block(p).endsWith("_button")) all.add(p);
            }
            int lowX = all.stream().mapToInt(BlockPos::getX).min().getAsInt(), highX = all.stream().mapToInt(BlockPos::getX).max().getAsInt();
            int lowZ = all.stream().mapToInt(BlockPos::getZ).min().getAsInt(), highZ = all.stream().mapToInt(BlockPos::getZ).max().getAsInt();
            int high = all.stream().mapToInt(BlockPos::getY).max().getAsInt();
            boolean alongX = highX - lowX > highZ - lowZ;
            if (Math.max(highX - lowX, highZ - lowZ) != 2) return null;
            BlockPos[] out = new BlockPos[9];
            for (BlockPos p : all) {
                int row = high - p.getY(), column = alongX ? p.getX() - lowX : p.getZ() - lowZ;
                if (row > 2) return null;
                out[row * 3 + column] = p;
            }
            return Arrays.stream(out).anyMatch(Objects::isNull) ? null : out;
        }

        @Override
        void tick(Minecraft mc, Board room) {
            best = null;
            var frames = frames(mc, room);
            // the computer starts, so it's your turn when an odd number is filled in
            if (frames.size() % 2 == 0 || frames.size() > 8) return;
            BlockPos[] grid = grid(frames, room);
            if (grid == null) return;
            char[] board = new char[9];
            for (int i = 0; i < 9; i++) {
                ItemFrame f = frames.get(grid[i]);
                var map = f == null ? null : MapItem.getSavedData(f.getFramedMapId(f.getItem()), mc.level);
                if (f == null) continue;
                if (map == null) return;
                board[i] = cross(map.colors);
            }
            int move = move(board);
            if (move >= 0) best = grid[move];
        }

        /** Compares the middle with where only an X has ink: halfway to a corner. */
        static char cross(byte[] map) {
            byte middle = map[64 + 64 * 128];
            int same = 0;
            for (int[] p : new int[][] {{52, 52}, {76, 52}, {52, 76}, {76, 76}}) if (map[p[0] + p[1] * 128] == middle) same++;
            int straight = 0;
            for (int[] p : new int[][] {{64, 50}, {64, 78}, {50, 64}, {78, 64}}) if (map[p[0] + p[1] * 128] == middle) straight++;
            return same >= 3 && straight <= 1 ? 'X' : 'O';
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

        @Override void draw(Board room, float partial) { if (best != null) { Draw.box(best, Ui.GREEN); Draw.pointer(Room.center(best), Ui.GREEN, partial); } }
    }

    static final class Maze extends Puzzle {
        private static final int APART = 6;
        private List<BlockPos> pads = List.of();
        private final Set<BlockPos> used = new HashSet<>();

        @Override String name() { return "Teleport Maze"; }
        @Override
        boolean here(Minecraft mc, Board room) {
            pads = corners(room.find("end_portal_frame"));
            return pads.size() >= 12;
        }
        @Override void reset() { used.clear(); pads = List.of(); }

        /** Every small room has a pad in each corner. The pads you start and finish on stand alone, so they're left out. */
        static List<BlockPos> corners(List<BlockPos> all) {
            Set<String> have = new HashSet<>();
            for (BlockPos p : all) have.add(p.getX() + " " + p.getZ());
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos p : all) for (int a : new int[] {-APART, APART}) for (int b : new int[] {-APART, APART})
                if (!out.contains(p) && have.contains(p.getX() + a + " " + p.getZ()) && have.contains(p.getX() + " " + (p.getZ() + b)) && have.contains(p.getX() + a + " " + (p.getZ() + b))) out.add(p);
            return out;
        }

        @Override
        void teleported(Board room, BlockPos from, BlockPos to) {
            for (BlockPos end : List.of(from, to)) for (BlockPos pad : pads)
                if (Math.abs(pad.getX() - end.getX()) <= 1 && Math.abs(pad.getZ() - end.getZ()) <= 1) used.add(pad);
        }

        private List<BlockPos> left() { return pads.stream().filter(p -> !used.contains(p)).toList(); }

        @Override
        void draw(Board room, float partial) {
            for (BlockPos p : used) Draw.box(p, Ui.RED);
            if (left().size() != 1) return;
            Draw.box(left().getFirst(), Ui.GREEN);
            Draw.pointer(Room.center(left().getFirst()), Ui.GREEN, partial);
        }

        @Override void rows(List<Tracker.Row> rows) { rows.add(Tracker.Row.value("Pads not tried", left().size() + ", avoid red", Ui.GREEN)); }
    }
}
