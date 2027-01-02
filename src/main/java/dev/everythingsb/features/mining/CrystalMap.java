package dev.everythingsb.features.mining;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A map of the Crystal Hollows with you on it. Structures are marked from a Wishing Compass, from chat, or when you get close. */
public class CrystalMap implements Module, Tracker {
    /** The hollows run from 202 to 823 both ways. */
    private static final int SIZE = 130, FROM = 202, LENGTH = 621;
    /** Scoreboard name -> short name on the map. */
    private static final Map<String, String> PLACES = new LinkedHashMap<>();
    /** Words people use in chat next to coordinates. */
    private static final Map<String, String> WORDS = new LinkedHashMap<>();
    /** Who stands where. Your game only knows about them once you're fairly close. */
    private static final Map<String, String> PEOPLE = new LinkedHashMap<>();
    private static final List<String> MAIN = List.of("Temple", "Divan", "Queen", "King", "City", "Bal");
    static {
        String[][] places = {{"Jungle Temple", "Temple"}, {"Mines of Divan", "Divan"}, {"Goblin Queen's Den", "Queen"}, {"Lost Precursor City", "City"},
                {"Khazad-dûm", "Bal"}, {"Khazad-dum", "Bal"}, {"Fairy Grotto", "Fairy"}, {"Dragon's Lair", "Dragon"}};
        for (String[] p : places) PLACES.put(p[0], p[1]);
        String[][] words = {{"temple", "Temple"}, {"divan", "Divan"}, {"queen", "Queen"}, {"king", "King"}, {"yolkar", "King"}, {"city", "City"}, {"precursor", "City"},
                {"khazad", "Bal"}, {"bal", "Bal"}, {"fairy", "Fairy"}, {"grotto", "Fairy"}, {"dragon", "Dragon"}, {"odawa", "Odawa"}, {"corleone", "Corleone"}, {"xalx", "Xalx"}};
        for (String[] w : words) WORDS.put(w[0], w[1]);
        String[][] people = {{"Kalhuiki Door Guardian", "Temple"}, {"Keeper of ", "Divan"}, {"King Yolkar", "King"}, {"Professor Robot", "City"},
                {"Boss Corleone", "Corleone"}, {"Odawa", "Odawa"}, {"Xalx", "Xalx"}};
        for (String[] p : people) PEOPLE.put(p[0], p[1]);
    }
    private static final Pattern SPOT = Pattern.compile("(?<!\\d)x?:?\\s*(\\d{3})[, ]+(?:y:?\\s*)?(\\d{2,3})[, ]+(?:z:?\\s*)?(\\d{3})(?!\\d)"), BAL = Pattern.compile("\\bBal\\b.*❤");
    /** sure: 1 from chat, 2 you walked in, 3 from the compass, 4 seen for real. */
    private record Spot(int x, int y, int z, int sure) {}
    private final Map<String, Spot> found = new LinkedHashMap<>();
    /** Zone -> compass trails that haven't led to anything yet. */
    private final Map<String, List<Compass.Line>> lines = new HashMap<>();
    private int ticks;

    @Override public String id() { return "crystalmap"; }
    @Override public String name() { return "Crystal Hollows Map"; }

    private static boolean here() { return Place.area.contains("Crystal Hollows"); }

    private void mark(String label, double x, double y, double z, int sure) {
        if (x < FROM || x > FROM + LENGTH || z < FROM || z > FROM + LENGTH) return;
        Spot old = found.get(label);
        if (old == null || sure > old.sure()) found.put(label, new Spot((int) x, (int) y, (int) z, sure));
    }

    @Override
    public void init() {
        UseItemCallback.EVENT.register((player, level, hand) -> { use(); return InteractionResult.PASS; });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> { use(); return InteractionResult.PASS; });
    }

    private static void use() {
        var me = Minecraft.getInstance().player;
        if (me == null || !here() || me.getMainHandItem() == null || !Stacks.id(me.getMainHandItem()).equals("WISHING_COMPASS")) return;
        Compass.used(me.getX(), me.getY() + 1.6, me.getZ());
    }

    private static String zone(double x, double y, double z) {
        if (x > 462 && x < 564 && z > 462 && z < 564) return "Nucleus";
        return y < 64 ? "Magma" : x < 513 ? z < 513 ? "Jungle" : "Goblin" : z < 513 ? "Mithril" : "Precursor";
    }

    /** What the compass leads to in each zone. */
    private static String target(String zone, Minecraft mc) {
        return switch (zone) {
            case "Jungle" -> mc.player.getInventory().getNonEquipmentItems().stream().anyMatch(s -> !s.isEmpty() && Stacks.id(s).equals("JUNGLE_KEY")) ? "Temple" : "Odawa";
            case "Goblin" -> Place.tab.stream().anyMatch(l -> l.contains("King's Scent")) ? "Queen" : "King";
            case "Mithril" -> "Divan";
            case "Precursor" -> "City";
            default -> "Bal";
        };
    }

    private void compass(Minecraft mc) {
        Compass.Line line = Compass.finished();
        if (line == null) return;
        String zone = zone(line.from()[0], line.from()[1], line.from()[2]);
        if (zone.equals("Nucleus")) { Commands.say("The compass doesn't lead anywhere useful from the Nucleus. Use it in one of the zones."); return; }
        List<Compass.Line> before = lines.computeIfAbsent(zone, k -> new ArrayList<>());
        for (Compass.Line other : before) {
            double[] at = Compass.meet(line, other);
            if (at == null) continue;
            String label = target(zone, mc);
            mark(label, at[0], at[1], at[2], 3);
            if (!found.containsKey(label)) continue;
            before.clear();
            Commands.say(label + " is at " + (int) at[0] + " " + (int) at[1] + " " + (int) at[2] + ", and on your map.");
            return;
        }
        before.add(line);
        Commands.say("Got a direction. Walk about 30 blocks to the side and use another compass to find the exact spot.");
    }

    @Override
    public void tick(Minecraft mc) {
        if (!here()) return;
        compass(mc);
        if (++ticks % 10 != 0) return;
        for (String line : Place.board) PLACES.forEach((name, label) -> {
            if (line.contains(name)) mark(label, mc.player.getX(), mc.player.getY(), mc.player.getZ(), 2);
        });
        for (var e : mc.level.entitiesForRendering()) {
            if (e.getCustomName() == null) continue;
            String name = Stacks.clean(e.getCustomName().getString());
            PEOPLE.forEach((who, label) -> { if (name.contains(who)) mark(label, e.getX(), e.getY(), e.getZ(), 4); });
            if (BAL.matcher(name).find()) mark("Bal", e.getX(), e.getY(), e.getZ(), 4);
        }
    }

    /** Coordinates other players post, if they say what's there. */
    @Override
    public void chat(Component message, boolean overlay) {
        if (overlay || !here()) return;
        String text = Stacks.clean(message.getString());
        int colon = text.indexOf(": ");
        if (colon < 0) return;
        String said = text.substring(colon + 2);
        Matcher m = SPOT.matcher(said);
        List<String> labels = new ArrayList<>();
        for (String word : said.toLowerCase().split("[^a-z]+")) if (WORDS.containsKey(word) && !labels.contains(WORDS.get(word))) labels.add(WORDS.get(word));
        // one place and one spot, or there's no telling which is which
        if (labels.size() == 1 && m.find()) mark(labels.getFirst(), Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), 1);
    }

    private static float spot(double at) { return (float) Math.clamp((at - FROM) / LENGTH * SIZE, 0, SIZE); }

    private static void area(GuiGraphicsExtractor g, Font f, String name, int x, int y, int color) {
        g.fill(x, y, x + 65, y + 65, color);
        g.pose().pushMatrix();
        g.pose().translate(x + 32.5f - f.width(name) * 0.35f, y + (y == 0 ? 8 : 50));
        g.pose().scale(0.7f, 0.7f);
        g.text(f, name, 0, 0, 0xFFE8ECF4, true);
        g.pose().popMatrix();
    }

    private void paint(GuiGraphicsExtractor g, Font f) {
        area(g, f, "Jungle", 0, 0, 0xFF3F6B35);
        area(g, f, "Mithril", 65, 0, 0xFF2F6F73);
        area(g, f, "Goblin", 0, 65, 0xFF8A5A2A);
        area(g, f, "Precursor", 65, 65, 0xFF3C4F8C);
        g.fill(64, 0, 66, SIZE, 0xFF11151E);
        g.fill(0, 64, SIZE, 66, 0xFF11151E);
        g.fill(54, 54, 76, 76, 0xFF11151E);
        g.fill(55, 55, 75, 75, 0xFF9A5CC6);
        found.forEach((name, at) -> {
            int x = (int) spot(at.x()), y = (int) spot(at.z());
            // only as good as the player who typed it
            g.fill(x - 2, y - 2, x + 2, y + 2, at.sure() == 1 ? Ui.BLUE : Ui.GOLD);
            g.pose().pushMatrix();
            g.pose().translate(Math.min(x + 3, SIZE - f.width(name) * 0.6f), y - 2);
            g.pose().scale(0.6f, 0.6f);
            g.text(f, name, 0, 0, Ui.GOLD, true);
            g.pose().popMatrix();
        });
        var me = Minecraft.getInstance().player;
        if (me != null && here()) MapIcon.arrow(g, spot(me.getX()), spot(me.getZ()), me.getYRot() + 180, Ui.WHITE, 1);
        else MapIcon.arrow(g, 90, 40, 45, Ui.WHITE, 1);
    }

    @Override public String trackerTitle() { return "Crystal Hollows"; }
    @Override public String headerText() {
        var me = Minecraft.getInstance().player;
        if (me == null || !here()) return "";
        // everything deep down is the Magma Fields
        return me.getY() < 64 ? "Magma" : "Y " + (int) me.getY();
    }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.crystalHud; }
    @Override public boolean showing() { return here(); }
    @Override public boolean activity() { return false; }
    @Override public boolean editable() { return !Place.dungeon; }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() { found.clear(); lines.clear(); }
    @Override
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        rows.add(Row.canvas(SIZE, SIZE, this::paint));
        found.forEach((name, at) -> rows.add(Row.value(name, at.x() + " " + at.y() + " " + at.z(), at.sure() == 1 ? Ui.BLUE : Ui.GOLD)));
        List<String> left = MAIN.stream().filter(m -> !found.containsKey(m)).toList();
        if (!left.isEmpty() && here()) rows.add(Row.tip("To find: " + String.join(", ", left)));
        return rows;
    }
}
