package dev.everythingsb.features.kuudra;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.dungeon.Draw;
import dev.everythingsb.features.kuudra.Spots.Spot;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Says what to do and where to go in every phase of a Kuudra run, for the role you picked. */
public class KuudraModule implements Module, Tracker {
    enum Phase {
        READY("Get ready"), SUPPLIES("Supplies"), BUILD("Build"), FUEL("Fuel"), STUN("Stun"), DPS("Damage"), SKIP("Lair next"), LAIR("Lair"), DONE("Done");
        final String label;
        Phase(String label) { this.label = label; }
    }
    private record Pile(Vec3 at, int percent) {}

    private static final Pattern TIER = Pattern.compile("Kuudra's Hollow \\(T(\\d)\\)"), PICKUP = Pattern.compile("^\\[[| ]+]\\s*(\\d+)%$"),
            PLACED = Pattern.compile("^(?:\\[[^]]*] ?)?(\\w{1,16}) recovered .*\\((\\d)/6\\)"), DROPPED = Pattern.compile("^(?:\\[[^]]*] ?)?(\\w{1,16}) dropped Elle's supplies"),
            BUILT = Pattern.compile("(?:Protect Elle\\s*\\(|Building Progress:?\\s*)(\\d+)%"), PILE = Pattern.compile("PROGRESS:\\s*(\\d+)%"),
            CALL = Pattern.compile("^Party > .*?: (?:\\[\\w+] )?no (x ?cannon|xc|x|square|slash|equals|eq|triangle|tri|shop)\\b", Pattern.CASE_INSENSITIVE),
            BOUGHT = Pattern.compile("^You purchased (.+?)!");
    private static final int BLUE = Ui.BLUE, GREEN = Ui.GREEN, GOLD = Ui.GOLD, RED = Ui.RED, GRAY = 0xFF8A93A5;
    private static KuudraModule active;

    private Object world;
    private int ticks, tier, placed, built;
    private Phase phase = Phase.READY;
    private long started, ended, cratesAt, freshUntil, alertUntil;
    private boolean carrying, checked, inside, frames = true;
    /** Your corner, the spot without a crate, and where the crate you're holding came from. */
    private Spot pre, missing, mine;
    private int delivered;
    private final List<Vec3> crates = new ArrayList<>();
    private final Set<Spot> filled = EnumSet.noneOf(Spot.class);
    private List<Pile> piles = List.of();
    private final Set<String> bought = new HashSet<>();
    private Vec3 boss;
    private float health = -1;
    private String side = "", alert = "", danger = "", problem = "";
    private int alertColor;
    private List<String> lacking = List.of();
    /** Pickup bar: first and latest percentage, and when each was seen. */
    private int from, now;
    private long fromAt, nowAt;
    private Pearl.Aim aim;
    private boolean thrown;

    public KuudraModule() { active = this; }

    @Override public String id() { return "kuudra"; }
    @Override public String name() { return "Kuudra Helper"; }

    private static Config c() { return Config.INSTANCE; }
    private boolean on() { return tier > 0 && !c().disabled.contains(id()); }

    private static Role role() {
        try { return Role.valueOf(c().kuudraRole); } catch (IllegalArgumentException e) { return Role.DUPLEX; }
    }
    private static Spot chosen() {
        for (Spot s : Spots.PRES) if (s.name().equals(c().kuudraPre)) return s;
        return null;
    }

    @Override
    public void init() {
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (!frames || !on() || !c().kuudraWaypoints) return;
            try (var ignored = context.levelRenderer().collectPerFrameRenderThreadGizmos()) {
                draw(context.deltaTracker().getGameTimeDeltaPartialTick(false));
            } catch (Exception e) {
                frames = false; // draw once a tick instead
                problem = "drawing: " + e;
            }
        });
    }

    private void reset() {
        phase = Phase.READY;
        tier = placed = built = delivered = 0;
        started = ended = cratesAt = freshUntil = alertUntil = 0;
        carrying = checked = inside = false;
        pre = missing = mine = null;
        crates.clear(); filled.clear(); bought.clear();
        piles = List.of(); lacking = List.of();
        boss = null; health = -1; side = danger = alert = "";
        noPickup();
    }

    private void noPickup() { from = now = 0; fromAt = nowAt = 0; aim = null; thrown = false; }

    private void enter(Phase next) {
        if (next.ordinal() <= phase.ordinal() && !(phase == Phase.DONE && next == Phase.SUPPLIES)) return;
        phase = next;
        if (next == Phase.SUPPLIES && started == 0) started = System.currentTimeMillis();
        if (next.ordinal() > Phase.SUPPLIES.ordinal()) { carrying = false; noPickup(); }
        if (next == Phase.DONE) ended = System.currentTimeMillis();
        switch (next) {
            case BUILD -> alert(role() == Role.CROWD ? "CLEAR MOBS" : "BUILD", GOLD);
            case FUEL -> alert("FISH FUEL CELLS", GOLD);
            case STUN -> alert(role() == Role.STUNNER ? "GET IN A CANNON" : "WAIT FOR THE STUN", GOLD);
            case DPS -> alert(role() == Role.STUNNER ? tier == 5 ? "STAY FOR THE SKIP" : "STUNNED" : "SHOOT", GREEN);
            case SKIP -> { if (tier == 5) alert("RAGNAROCK", RED); }
            default -> {}
        }
    }

    private void alert(String text, int color) {
        if (!c().kuudraAlerts) return;
        alert = text; alertColor = color;
        alertUntil = System.currentTimeMillis() + 2500;
        var player = Minecraft.getInstance().player;
        if (player != null) player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1f, 1.4f);
    }

    // ---- reading the game

    @Override
    public void tick(Minecraft mc) {
        if (world != mc.level) { world = mc.level; reset(); }
        if (ticks++ % 10 == 0) board(mc);
        if (!on()) return;
        double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
        inside = Spots.stomach(x, y, z);
        if (tier == 5 && y < 10 && (phase == Phase.DPS || phase == Phase.SKIP)) enter(Phase.LAIR);
        if (ticks % 2 == 0) scan(mc);
        if (phase == Phase.READY && ticks % 20 == 0) lacking = lacking(mc);
        if (phase == Phase.READY || phase == Phase.SUPPLIES && cratesAt == 0) {
            Spot here = Spots.preAt(x, z);
            if (here != null) pre = here;
        }
        if (ticks % 5 == 0) danger(mc);
        if (phase == Phase.SUPPLIES) pickup(mc);
        if (!frames && c().kuudraWaypoints) {
            try { draw(1); } catch (RuntimeException e) { problem = "drawing: " + e; }
        }
    }

    private void board(Minecraft mc) {
        for (String l : Place.board) {
            Matcher m = TIER.matcher(l);
            if (m.find()) tier = Integer.parseInt(m.group(1));
            if (tier == 0) continue;
            m = BUILT.matcher(l);
            if (m.find()) built = Integer.parseInt(m.group(1));
            // joined late, or a chat message was missed
            if (l.startsWith("Rescue supplies") && phase == Phase.READY) enter(Phase.SUPPLIES);
            else if (l.startsWith("Protect Elle") && phase.ordinal() < Phase.BUILD.ordinal()) enter(Phase.BUILD);
            else if (l.startsWith("Mine Kuudra's pods") && phase.ordinal() < Phase.STUN.ordinal()) enter(Phase.STUN);
        }
    }

    private void scan(Minecraft mc) {
        crates.clear();
        List<Pile> found = new ArrayList<>();
        boss = null;
        double top = -1000;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Giant g) {
                // an invisible giant under the lava holds each crate
                if (phase != Phase.SUPPLIES || g.getY() >= 67 || g.getMainHandItem().isEmpty()) continue;
                double turn = Math.toRadians(g.getYRot() + 130);
                crates.add(new Vec3(g.getX() + 3.7 * Math.cos(turn), 75, g.getZ() + 3.7 * Math.sin(turn)));
            } else if (e instanceof MagmaCube cube) {
                if (cube.getSize() != 30 || cube.getHealth() <= 0 || cube.getY() < top) continue;
                top = cube.getY();
                boss = new Vec3(cube.getX(), cube.getY(), cube.getZ());
                // the game says 1024 until the real number arrives
                health = cube.getHealth() == 1024 ? 100_000 : cube.getHealth();
            } else if (e instanceof ArmorStand s && s.hasCustomName()) {
                String name = Stacks.clean(s.getName().getString());
                if (phase == Phase.SUPPLIES && name.contains("SUPPLIES RECEIVED"))
                    for (Spot p : Spot.values()) if (p.pile != null && Math.hypot(s.getX() - p.pile.x, s.getZ() - p.pile.z) < 3) filled.add(p);
                if (phase != Phase.BUILD) continue;
                Matcher m = PILE.matcher(name);
                if (m.find()) found.add(new Pile(new Vec3(s.getX(), s.getY(), s.getZ()), Integer.parseInt(m.group(1))));
                m = BUILT.matcher(name);
                if (m.find()) built = Integer.parseInt(m.group(1));
            }
        }
        piles = found;
        if (phase == Phase.SUPPLIES && !crates.isEmpty()) crates();
        if (phase == Phase.LAIR && boss != null) {
            String at = Spots.side(boss.x, boss.z);
            if (!at.isEmpty() && !at.equals(side)) { side = at; alert(at, GOLD); }
        }
    }

    /** Right after the crates come up: six of the seven spots have one. */
    private void crates() {
        long time = System.currentTimeMillis();
        if (cratesAt == 0) cratesAt = time;
        if (checked || time - cratesAt < 600 || delivered > 0 || placed > 0) return;
        checked = true;
        Set<Spot> up = EnumSet.noneOf(Spot.class);
        for (Vec3 v : crates) { Spot s = Spots.crateAt(v.x, v.z); if (s != null) up.add(s); }
        if (up.size() == 6) for (Spot s : Spot.values()) if (!up.contains(s)) missing = s;
        if (pre == null || up.contains(pre)) return;
        missing = pre;
        alert("NO " + pre.label.toUpperCase() + ", GO " + Spots.second(pre, pre).label.toUpperCase(), RED);
        if (c().kuudraCalls) Commands.send("pc No " + pre.label + "!");
    }

    private void pickup(Minecraft mc) {
        long time = System.currentTimeMillis();
        if (nowAt > 0 && time - nowAt > 1500) noPickup();
        aim = null;
        if (nowAt == 0) return;
        Spot here = Spots.playerAt(mc.player.getX(), mc.player.getZ());
        mine = here != null ? here : delivered == 0 ? pre : null;
        Vec3 to = pileFor(mine);
        if (to == null) return;
        if (!c().kuudraPearls) return;
        aim = Pearl.at(mc.player.position(), mc.player.isShiftKeyDown(), to);
        if (aim != null && !thrown && untilThrow(time) == 0) { thrown = true; alert("THROW PEARL", GREEN); }
    }

    /** Milliseconds until the pearl should be thrown so you land just after the crate is yours. -1 while unknown. */
    private long untilThrow(long time) {
        if (aim == null || now <= from || nowAt <= fromAt) return -1;
        double perMs = (now - from) / (double) (nowAt - fromAt);
        return Math.max(0, (long) ((100 - now) / perMs - (time - nowAt) - aim.ticks() * 50 + 100));
    }

    /** From TitleMixin. */
    public static void title(String raw) {
        if (active == null || !active.on() || active.phase != Phase.SUPPLIES) return;
        Matcher m = PICKUP.matcher(Stacks.clean(raw));
        if (!m.find()) return;
        KuudraModule k = active;
        int percent = Integer.parseInt(m.group(1));
        long time = System.currentTimeMillis();
        if (k.nowAt == 0 || percent < k.now) { k.noPickup(); k.from = percent; k.fromAt = time; }
        if (percent != k.now || k.nowAt == 0) { k.now = percent; k.nowAt = time; }
    }

    /** Its own pile if that's still empty. Square's crate goes to the pile of whichever spot had none. */
    private Vec3 pileFor(Spot crate) {
        Spot want = crate == Spot.SQUARE ? missing : crate;
        if (want != null && want.pile != null && !filled.contains(want)) return want.pile;
        return nearestPile();
    }

    private Vec3 nearestPile() {
        var p = Minecraft.getInstance().player;
        Vec3 best = null;
        for (Spot s : Spot.values())
            if (s.pile != null && !filled.contains(s) && (best == null || flat(p, s.pile) < flat(p, best))) best = s.pile;
        return best;
    }

    private static double flat(Entity e, Vec3 v) { return Math.hypot(e.getX() - v.x, e.getZ() - v.z); }

    /** The crate to get next, or null if none are left that you can see. */
    private Vec3 nextCrate() {
        var p = Minecraft.getInstance().player;
        Spot want = pre == null ? null : delivered == 0 && missing != pre ? pre : Spots.second(pre, missing);
        Vec3 near = null;
        for (Vec3 v : crates) {
            if (want != null && Spots.crateAt(v.x, v.z) == want) return v;
            if (near == null || flat(p, v) < flat(p, near)) near = v;
        }
        return near;
    }

    /** The coloured floor shows where a tentacle is about to hit. */
    private void danger(Minecraft mc) {
        danger = "";
        int x = (int) Math.floor(mc.player.getX()), y = (int) Math.floor(mc.player.getY()), z = (int) Math.floor(mc.player.getZ());
        for (int i = 0; i < 5; i++) {
            String s = String.valueOf(mc.level.getBlockState(new BlockPos(x, y - i, z)).getBlock());
            if (!s.endsWith("_terracotta}") || s.contains("glazed")) continue;
            if (s.contains(":yellow_") || s.contains(":orange_") || s.contains(":red_")) danger = "JUMP";
            else if (s.contains(":green_") || s.contains(":lime_")) danger = "MOVE";
            if (!danger.isEmpty()) return;
        }
    }

    private static List<String> lacking(Minecraft mc) {
        var bag = mc.player.getInventory();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack s = bag.getItem(i);
            if (!s.isEmpty()) names.add(Stacks.name(s));
        }
        List<String> out = new ArrayList<>(), want = new ArrayList<>(role().bring);
        want.add("Rod");
        for (String w : want) if (Arrays.stream(w.split("/")).noneMatch(o -> names.stream().anyMatch(n -> n.contains(o)))) out.add(w.equals("Rod") ? "Lava Rod" : w);
        return out;
    }

    @Override
    public void chat(Component message, boolean overlay) {
        if (!on() || overlay) return;
        String t = Stacks.clean(message.getString());
        if (t.startsWith("[NPC] Elle: ")) {
            String said = t.substring(12);
            if (said.startsWith("Okay adventurers, I will go and fish up Kuudra")) enter(Phase.SUPPLIES);
            else if (said.startsWith("OMG! Great work collecting my supplies")) enter(Phase.BUILD);
            else if (said.startsWith("Phew! The Ballista is finally ready")) enter(tier < 3 ? Phase.FUEL : Phase.STUN);
            else if (said.startsWith("POW! SURELY THAT'S IT")) enter(Phase.SKIP);
            else if (said.startsWith("What just happened!? Is this Kuudra's real lair")) enter(Phase.LAIR);
            return;
        }
        Matcher m = CALL.matcher(t);
        if (m.find()) {
            if (phase == Phase.SUPPLIES) missing = named(m.group(1).toLowerCase(Locale.ROOT));
            return;
        }
        // anything else with a colon is somebody talking
        if (t.contains(": ")) return;
        String me = Minecraft.getInstance().player.getName().getString();
        if (t.equals("KUUDRA DOWN!")) { enter(Phase.DONE); return; }
        if (t.contains("destroyed one of Kuudra's pods!")) { enter(Phase.DPS); return; }
        if (t.startsWith("You retrieved some of Elle's supplies")) { carrying = true; noPickup(); return; }
        if (t.startsWith("Your Fresh Tools Perk bonus doubles")) {
            freshUntil = System.currentTimeMillis() + 10_000;
            alert("FRESH, KEEP BUILDING", GREEN);
            if (c().kuudraCalls) Commands.send("pc FRESH");
            return;
        }
        m = PLACED.matcher(t);
        if (m.find()) {
            placed = Integer.parseInt(m.group(2));
            if (m.group(1).equals(me)) { carrying = false; delivered++; mine = null; }
            return;
        }
        m = DROPPED.matcher(t);
        if (m.find()) {
            if (m.group(1).equals(me) || m.group(1).equals("You")) { carrying = false; noPickup(); alert("DROPPED IT", RED); }
            return;
        }
        m = BOUGHT.matcher(t);
        if (m.find()) bought.add(m.group(1));
    }

    private static Spot named(String s) {
        return switch (s.replace(" ", "")) {
            case "xcannon", "xc" -> Spot.X_CANNON;
            case "x" -> Spot.X;
            case "square" -> Spot.SQUARE;
            case "slash" -> Spot.SLASH;
            case "equals", "eq" -> Spot.EQUALS;
            case "triangle", "tri" -> Spot.TRIANGLE;
            default -> Spot.SHOP;
        };
    }

    // ---- telling you about it

    private boolean boughtAny(String perk) { return bought.stream().anyMatch(b -> b.startsWith(perk)); }

    /** What to do right now, most important first. */
    private List<String> steps() {
        Role r = role();
        var mc = Minecraft.getInstance();
        List<String> out = new ArrayList<>();
        switch (phase) {
            case READY -> {
                Spot want = chosen();
                out.add(want != null ? "Go to " + want.label + " and stand at the edge." : pre != null ? "You're at " + pre.label + ". Stand at the edge." : "Go to a free corner. Each player takes a different one.");
                out.add("Buy " + r.route + ", then " + r.perks.get(1) + ", as soon as you have 50 tokens.");
            }
            case SUPPLIES -> supplies(mc, out);
            case BUILD -> {
                if (r == Role.STUNNER && tier >= 3 && built >= 80) out.add("Buy Human Cannonball now and walk to a side cannon.");
                else out.add(r.build());
                if (r.route.equals("Specialist") && built < 50) out.add(r == Role.STUNNER
                        ? "Ballista Mechanic up to III. Keep enough tokens for Human Cannonball." : "Put every token into Ballista Mechanic.");
            }
            case FUEL -> {
                out.add("Fish up 4 Fuel Cells and bring them to the ballista. Shoot the chunks and Kuudra meanwhile.");
                out.add(r == Role.CANNONEER ? "Get on the ballista and fire it at Kuudra: it has to land the last hit." : "Keep mobs off the ballista until it has fired. It has to land the last hit.");
            }
            case STUN -> {
                if (r != Role.STUNNER) {
                    out.add("Wait on the marked edge in Terror armor with Toxic Arrow Poison active. A few early shots build up Terror stacks.");
                    out.add("Shoot as soon as a pod breaks.");
                } else if (inside) out.add("Use Pickobulus on the marked pod. Move on right after: the bacteria knock you around.");
                else if (!boughtAny("Human Cannonball")) out.add("Buy Human Cannonball in the perk shop.");
                else {
                    out.add("Left click a side cannon and aim at the middle of Kuudra.");
                    out.add("You're fired when the countdown ends. Have your pickaxe ready.");
                }
            }
            case DPS -> out.addAll(r.shoot(tier));
            case SKIP -> out.add(tier == 5 ? "Use Ragnarock now, so it's ready again in the lair. Swap to your lair gear." : "Nearly done. Keep shooting.");
            case LAIR -> out.addAll(r.lair());
            case DONE -> out.add("Kuudra is down. Open your chest.");
        }
        return out;
    }

    private void supplies(Minecraft mc, List<String> out) {
        if (nowAt > 0) {
            out.add("Stand still until 100%. Hold your pearls.");
            long wait = untilThrow(System.currentTimeMillis());
            if (aim != null) out.add(wait == 0 ? "Throw the pearl at the green box now!" : "Aim at the box" + (wait > 0 ? String.format(Locale.ROOT, ", throw in %.1fs.", wait / 1000.0) : "."));
        } else if (carrying) out.add("Take the crate to the green pile.");
        else if (placed >= 6) out.add("All in. Buy " + role().perks.get(1) + " and stand at a pile.");
        else if (crates.isEmpty() && cratesAt == 0) {
            out.add(pre == null ? "Go to a free corner and stand at the edge." : "Wait at " + pre.label + ". The crates come up soon.");
            out.add("Buy " + role().route + " and " + role().perks.get(1) + " meanwhile.");
        } else {
            Vec3 next = nextCrate();
            Spot at = next == null ? null : Spots.crateAt(next.x, next.z);
            if (next == null) out.add("No crates left here. Go to the middle and clear mobs.");
            else {
                out.add("Get the " + (at == null ? "nearest" : at.label) + " crate: pull it in with your rod, then right click it.");
                if (at == Spot.SQUARE && missing != null && missing.pile != null) out.add("Its pile is " + missing.label + ".");
            }
        }
    }

    @Override public String trackerTitle() { return "Kuudra" + (tier > 0 ? " T" + tier : ""); }
    @Override public String headerText() {
        if (started == 0) return "";
        long s = ((ended > 0 ? ended : System.currentTimeMillis()) - started) / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }
    @Override public int accent() { return Ui.RED; }
    @Override public Config.HudPos hudPos() { return c().kuudraHud; }
    @Override public boolean showing() { return on(); }
    /** Shown next to whatever else is being tracked. */
    @Override public boolean activity() { return false; }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() {}

    @Override
    public List<Row> rows() {
        if (tier == 0) return List.of(Row.value("Duplex DPS", "Supplies", Ui.GOLD), Row.tip("Get the Shop crate: pull it in with your rod, then right click it."), Row.value("Supplies", "3/6", Ui.GREEN));
        List<Row> rows = new ArrayList<>();
        rows.add(Row.value(role().label, phase.label, GOLD));
        for (String s : steps()) rows.add(Row.tip(s));
        if (phase == Phase.READY && !lacking.isEmpty()) rows.add(Row.tip("Not in your inventory: " + String.join(", ", lacking) + "."));
        if (phase == Phase.SUPPLIES) {
            rows.add(Row.value("Supplies", placed + "/6", GREEN));
            if (missing != null) rows.add(Row.value("No crate at", missing.label, RED));
        }
        if (phase == Phase.BUILD) rows.add(Row.bar("Ballista", built + "%", GREEN, built / 100f));
        long fresh = freshUntil - System.currentTimeMillis();
        if (phase == Phase.BUILD && fresh > 0) rows.add(Row.value("Fresh Tools", String.format(Locale.ROOT, "%.1fs", fresh / 1000.0), GREEN));
        if (health > 0 && boss != null && phase.ordinal() >= Phase.FUEL.ordinal() && phase != Phase.DONE) {
            if (phase == Phase.LAIR) rows.add(Row.bar("Kuudra" + (side.isEmpty() ? "" : " (" + side.toLowerCase(Locale.ROOT) + ")"), String.format(Locale.ROOT, "%.0fM", health * 0.0096), RED, health / 25_000f));
            else rows.add(Row.bar("Kuudra", String.format(Locale.ROOT, "%.0f%%", health / 1000), RED, health / 100_000f));
        }
        return rows;
    }

    @Override
    public void hud(GuiGraphicsExtractor g, Minecraft mc) {
        if (!on() || !c().kuudraAlerts) return;
        String text = danger;
        int color = danger.equals("JUMP") ? GOLD : RED;
        if (text.isEmpty() && System.currentTimeMillis() < alertUntil) { text = alert; color = alertColor; }
        if (text.isEmpty()) return;
        g.pose().pushMatrix();
        g.pose().translate(g.guiWidth() / 2f, g.guiHeight() * 0.3f);
        g.pose().scale(2.5f, 2.5f);
        g.text(mc.font, text, -mc.font.width(text) / 2, 0, color, true);
        g.pose().popMatrix();
    }

    // ---- in the world

    private static BlockPos block(Vec3 v) { return new BlockPos((int) Math.floor(v.x), (int) Math.floor(v.y), (int) Math.floor(v.z)); }
    private static void line(Vec3 a, Vec3 b, int color) { Gizmos.line(a, b, color, 3).setAlwaysOnTop(); }

    private static void mark(Vec3 v, double size, double beam, String text, int color) {
        Draw.box(v.x - size, v.y, v.z - size, v.x + size, v.y + 1, v.z + size, color);
        if (beam > 0) line(v.add(0, 1, 0), v.add(0, beam, 0), color);
        if (!text.isEmpty()) Gizmos.billboardTextOverBlock(text, block(v.add(0, 1.5, 0)), 0, color, 0.8f).setAlwaysOnTop();
    }
    private static void mark(BlockPos p, double beam, String text, int color) { mark(new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5), 0.5, beam, text, color); }

    private static void pointer(Vec3 to, int color, float partial) {
        var player = Minecraft.getInstance().player;
        line(player.getEyePosition(partial).add(player.getViewVector(partial).scale(2)), to, color);
    }

    private void draw(float partial) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        switch (phase) {
            case READY -> corners(partial);
            case SUPPLIES -> { if (cratesAt == 0) corners(partial); else drawSupplies(mc, partial); }
            case BUILD -> {
                Pile best = null;
                for (Pile p : piles) if (p.percent() < 100 && (best == null || flat(mc.player, p.at()) < flat(mc.player, best.at()))) best = p;
                for (Pile p : piles) if (p.percent() < 100) mark(p.at(), 0.5, 12, p.percent() + "%", p == best ? GREEN : GOLD);
                if (best != null && flat(mc.player, best.at()) > 5) pointer(best.at(), GREEN, partial);
            }
            case STUN -> {
                if (role() != Role.STUNNER) for (int i = 0; i < Spots.SHOOT.length; i++) mark(Spots.SHOOT[i], 0, i == 0 ? "Shoot from here" : "", BLUE);
                else if (inside) {
                    BlockPos pod = Spots.PODS[Math.floorMod(c().kuudraPod, Spots.PODS.length)];
                    mark(pod, 0, "Pickobulus", GREEN);
                    pointer(new Vec3(pod.getX() + 0.5, pod.getY() + 0.5, pod.getZ() + 0.5), GREEN, partial);
                }
            }
            case DPS, SKIP -> {
                if (inside && tier == 5) mark(Spots.SKIP, 0, "Etherwarp here", BLUE);
                else if (boss != null && role().dps()) pointer(boss.add(0, 8, 0), RED, partial);
            }
            case LAIR -> { if (boss != null) pointer(boss.add(0, 8, 0), RED, partial); }
            default -> {}
        }
    }

    private void corners(float partial) {
        Spot want = chosen();
        for (Spot s : Spots.PRES) {
            if (want != null && s != want) continue;
            if (pre == s && want == null) continue;
            mark(s.stand, 30, s.label, want != null ? GREEN : GOLD);
        }
        if (want != null && pre != want) pointer(new Vec3(want.stand.getX() + 0.5, want.stand.getY() + 1, want.stand.getZ() + 0.5), GREEN, partial);
    }

    private void drawSupplies(Minecraft mc, float partial) {
        if (nowAt > 0 || carrying) {
            Vec3 to = pileFor(mine);
            if (to != null) mark(to, 1, 30, "Crate here", GREEN);
            if (carrying && to != null) pointer(to, GREEN, partial);
            if (aim != null) {
                boolean go = untilThrow(System.currentTimeMillis()) == 0;
                Vec3 at = mc.player.getEyePosition(partial).add(aim.look().scale(12));
                int color = go ? GREEN : GOLD;
                Draw.box(at.x - 0.15, at.y - 0.15, at.z - 0.15, at.x + 0.15, at.y + 0.15, at.z + 0.15, color);
                pointer(at, color, partial);
            }
            return;
        }
        Vec3 next = nextCrate();
        for (Vec3 v : crates) {
            Spot s = Spots.crateAt(v.x, v.z);
            // the crate itself sits a little off from where the giant points
            mark(new Vec3(v.x + 0.5, v.y, v.z + 1.5), 1, 30, s == null ? "Crate" : s.label, v == next ? GREEN : GRAY);
        }
        if (next == null) return;
        pointer(new Vec3(next.x + 0.5, next.y + 1, next.z + 1.5), GREEN, partial);
        Spot s = Spots.crateAt(next.x, next.z);
        if (s != null && s.distance(mc.player.getX(), mc.player.getZ()) > 25) mark(s.stand, 0, "Etherwarp", BLUE);
    }

    // ---- perk shop

    @Override
    public void menuOverlay(GuiGraphicsExtractor g, Containers.View view, ItemStack hovered, int mouseX, int mouseY) {
        if (!on() || !c().kuudraPerks || !view.title().contains("Perk Menu")) return;
        List<String> perks = role().perks;
        boolean route = boughtAny(role().route) || view.slots().stream().noneMatch(s -> Stacks.name(s.getItem()).startsWith(role().route));
        for (var slot : view.slots()) {
            if (slot.getItem().isEmpty()) continue;
            String name = Stacks.name(slot.getItem());
            int x = view.left() + slot.x, y = view.top() + slot.y;
            int place = -1;
            for (int i = 0; i < perks.size(); i++) if (name.startsWith(perks.get(i))) place = i;
            if (place >= 0) {
                boolean cannon = perks.get(place).equals("Human Cannonball"), late = phase == Phase.STUN || built >= 80;
                int color = place == 0 ? GREEN : !route ? GRAY : role() == Role.STUNNER && late ? cannon ? GREEN : GRAY : place == 1 ? GREEN : GOLD;
                g.fill(x, y, x + 16, y + 1, color); g.fill(x, y + 15, x + 16, y + 16, color);
                g.fill(x, y, x + 1, y + 16, color); g.fill(x + 15, y, x + 16, y + 16, color);
            } else if (Role.waste(name)) g.fill(x, y, x + 16, y + 16, 0xB0101418);
        }
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(x -> { Menu.open("Kuudra"); return 1; });
        for (Role r : Role.values()) node.then(ClientCommands.literal(r.name().toLowerCase(Locale.ROOT)).executes(x -> {
            c().kuudraRole = r.name();
            c().save();
            Commands.say("Kuudra role: " + r.label);
            return 1;
        }));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Kuudra", ui -> {
            Config c = c();
            ui.header("Your role");
            List<Ui.Chip> chips = new ArrayList<>();
            for (Role r : Role.values()) chips.add(new Ui.Chip(r.label, r == role(), () -> { c.kuudraRole = r.name(); c.save(); }));
            ui.chips(chips);
            ui.note(role().about);
            ui.line("Perks, in order", String.join(" > ", role().perks), Ui.WHITE);
            ui.note("Bring: " + String.join(", ", role().bring) + ", Lava Rod.");
            ui.header("Your corner");
            List<Ui.Chip> corners = new ArrayList<>();
            corners.add(new Ui.Chip("Wherever I stand", chosen() == null, () -> { c.kuudraPre = ""; c.save(); }));
            for (Spot s : Spots.PRES) corners.add(new Ui.Chip(s.label, s == chosen(), () -> { c.kuudraPre = s.name(); c.save(); }));
            ui.chips(corners);
            ui.button("Pod to break", Spots.POD_NAMES[Math.floorMod(c.kuudraPod, 3)], () -> c.kuudraPod = (c.kuudraPod + 1) % 3);
            ui.header("Show");
            ui.toggle("Waypoints", c.kuudraWaypoints, () -> c.kuudraWaypoints = !c.kuudraWaypoints);
            ui.toggle("Pearl aim and countdown", c.kuudraPearls, () -> c.kuudraPearls = !c.kuudraPearls);
            ui.toggle("Big alerts and danger floor", c.kuudraAlerts, () -> c.kuudraAlerts = !c.kuudraAlerts);
            ui.toggle("Mark perks in the shop", c.kuudraPerks, () -> c.kuudraPerks = !c.kuudraPerks);
            ui.note("Green is what to buy next, dark is a waste of tokens. Nothing is blocked.");
            ui.toggle("Tell party: no crate, fresh", c.kuudraCalls, () -> c.kuudraCalls = !c.kuudraCalls);
            ui.note("Sends \"No X!\" or \"FRESH\" in party chat as you. Off unless you turn it on.");
            if (!problem.isEmpty()) ui.note("Problem: " + problem);
            ui.header("Thanks to");
            ui.note("IQ (iqaddons, Apache 2.0) and Odin (odtheking, BSD 3-Clause) for positions, chat lines and pearl physics.");
        }));
    }
}
