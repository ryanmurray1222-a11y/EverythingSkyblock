package dev.everythingsb.features.kuudra;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.dungeon.Draw;
import dev.everythingsb.features.kuudra.Spots.Mark;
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

    private static final Pattern TIER = Pattern.compile("Kuudra's Hollow \\(T(\\d)\\)"), PICKUP = Pattern.compile("\\[.*]\\s*(\\d+)%"),
            PLACED = Pattern.compile("^(?:\\[[^]]*] ?)?(\\w{1,16}) recovered .*\\((\\d)/6\\)"), DROPPED = Pattern.compile("^(?:\\[[^]]*] ?)?(\\w{1,16}) dropped Elle's supplies"),
            BUILT = Pattern.compile("(?:Protect Elle\\s*\\(|Building Progress:?\\s*)(\\d+)%"), PILE = Pattern.compile("PROGRESS:\\s*(\\d+)%"),
            BOUGHT = Pattern.compile("^You purchased (.+?)!");
    private static final int BLUE = Ui.BLUE, GREEN = Ui.GREEN, GOLD = Ui.GOLD, RED = Ui.RED, GRAY = 0xFF8A93A5;
    private static KuudraModule active;

    private Object world;
    private int ticks, tier, placed, built;
    private Phase phase = Phase.READY;
    private long started, ended, cratesAt, freshUntil, alertUntil;
    private boolean carrying, checked, inside, frames = true;
    private final List<Vec3> crates = new ArrayList<>(), team = new ArrayList<>(), filled = new ArrayList<>();
    /** Your height while building. The lair is far below it. */
    private double buildY;
    private long eatenAt;
    private Vec3 before, lastBoss;
    private BlockPos floor;
    private String floorWas = "";
    private List<Pile> piles = List.of();
    private final Set<String> bought = new HashSet<>();
    private Vec3 boss;
    private float health = -1;
    private String side = "", alert = "", danger = "", problem = "";
    private float lairHealth;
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
    /** A place you saved, or null. */
    private static BlockPos marked(Mark m) {
        int[] at = c().kuudraMarks.get(m.name());
        return at == null || at.length != 3 ? null : new BlockPos(at[0], at[1], at[2]);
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
        tier = placed = built = 0;
        started = ended = cratesAt = freshUntil = alertUntil = eatenAt = 0;
        carrying = checked = inside = false;
        before = lastBoss = null; floor = null; floorWas = ""; lairHealth = 0; buildY = 0;
        crates.clear(); team.clear(); filled.clear(); bought.clear();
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
        if (next == Phase.LAIR) inside = false;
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
        Vec3 here = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        if (phase == Phase.BUILD && built > 0) buildY = here.y;
        // thrown out again: one long jump, once the trip in is over
        if (inside && before != null && Spots.flat(before, here) > 30 && System.currentTimeMillis() - eatenAt > 3000) inside = false;
        before = here;
        if (tier == 5 && !inside && buildY > 0 && here.y < buildY - 60 && (phase == Phase.DPS || phase == Phase.SKIP)) enter(Phase.LAIR);
        if (ticks % 2 == 0) scan(mc);
        if (phase == Phase.READY && ticks % 20 == 0) lacking = lacking(mc);
        danger(mc);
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
        int biggest = 15;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Giant g) {
                // an invisible giant under the lava holds each crate
                if (phase == Phase.SUPPLIES && g.getY() < mc.player.getY() - 5 && !g.getMainHandItem().isEmpty())
                    crates.add(Spots.hand(g.getX(), g.getY(), g.getZ(), g.getYRot()));
            } else if (e instanceof MagmaCube cube) {
                // nothing else comes close to its size
                if (cube.getSize() < biggest || cube.getHealth() <= 0 || boss != null && cube.getY() < boss.y) continue;
                biggest = cube.getSize();
                boss = new Vec3(cube.getX(), cube.getY(), cube.getZ());
                health = cube.getHealth() / cube.getMaxHealth();
            } else if (e instanceof ArmorStand s && s.hasCustomName()) {
                String name = Stacks.clean(s.getName().getString());
                Vec3 at = new Vec3(s.getX(), s.getY(), s.getZ());
                if (phase.ordinal() <= Phase.SUPPLIES.ordinal()) {
                    // the signs floating over each pile
                    if (name.contains("SUPPL") && name.contains("HERE")) learn(at);
                    else if (name.contains("SUPPL") && name.contains("RECEIVED") && filled.stream().noneMatch(f -> Spots.flat(f, at) < 3)) { learn(at); filled.add(at); }
                }
                if (phase != Phase.BUILD) continue;
                Matcher m = PILE.matcher(name);
                if (m.find()) { found.add(new Pile(at, Integer.parseInt(m.group(1)))); learn(at); }
                m = BUILT.matcher(name);
                if (m.find()) built = Integer.parseInt(m.group(1));
            }
        }
        piles = found;
        if (phase == Phase.SUPPLIES) {
            team.clear();
            // real players have random IDs, Hypixel's own don't
            for (var p : mc.level.players()) if (p != mc.player && p.getUUID().version() == 4) team.add(new Vec3(p.getX(), p.getY(), p.getZ()));
            if (!crates.isEmpty()) crates();
        }
        if (phase == Phase.LAIR && boss != null) {
            lairHealth = Math.max(lairHealth, health);
            side = Spots.turn(mc.player.getYRot(), boss.x - mc.player.getX(), boss.z - mc.player.getZ());
            if (lastBoss == null || Spots.flat(lastBoss, boss) > 12) alert(side, GOLD);
        }
        lastBoss = boss;
    }

    /** Piles are in the same places every run, so they're remembered once seen. */
    private static void learn(Vec3 at) {
        var known = c().kuudraPiles;
        if (known.size() >= 6 || known.stream().anyMatch(k -> Math.hypot(k[0] - at.x, k[2] - at.z) < 3)) return;
        known.add(new double[] {at.x, at.y, at.z});
        c().save();
    }

    /** Right after the crates come up. */
    private void crates() {
        long time = System.currentTimeMillis();
        if (cratesAt == 0) cratesAt = time;
        if (checked || time - cratesAt < 600) return;
        checked = true;
        Vec3 next = nextCrate();
        if (next != null && Spots.flat(before, next) > 30) alert("NO CRATE HERE, FOLLOW THE LINE", RED);
    }

    private void pickup(Minecraft mc) {
        long time = System.currentTimeMillis();
        if (nowAt > 0 && time - nowAt > 1500) noPickup();
        aim = null;
        if (nowAt == 0) return;
        Vec3 to = nearestPile();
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

    /** The closest pile without a crate, or null if none has been seen yet. */
    private Vec3 nearestPile() {
        Vec3 best = null;
        for (double[] k : c().kuudraPiles) {
            Vec3 v = new Vec3(k[0], k[1], k[2]);
            if (filled.stream().noneMatch(f -> Spots.flat(f, v) < 3) && (best == null || flat(v) < flat(best))) best = v;
        }
        return best;
    }

    private static double flat(Vec3 v) {
        var p = Minecraft.getInstance().player;
        return Math.hypot(p.getX() - v.x, p.getZ() - v.z);
    }

    /** The crate to get next, or null if your teammates are closer to all of them. */
    private Vec3 nextCrate() {
        var p = Minecraft.getInstance().player;
        return Spots.yours(new Vec3(p.getX(), p.getY(), p.getZ()), team, crates);
    }

    /** The floor under you turning to coloured clay means a tentacle is about to hit there. */
    private void danger(Minecraft mc) {
        int x = (int) Math.floor(mc.player.getX()), y = (int) Math.floor(mc.player.getY()), z = (int) Math.floor(mc.player.getZ());
        BlockPos p = null;
        String now = "";
        for (int i = 1; i <= 4 && p == null; i++) {
            BlockPos at = new BlockPos(x, y - i, z);
            if (!mc.level.getBlockState(at).isAir()) { p = at; now = String.valueOf(mc.level.getBlockState(at).getBlock()); }
        }
        boolean clay = now.contains("_terracotta"), same = p != null && floor != null && p.getX() == floor.getX() && p.getY() == floor.getY() && p.getZ() == floor.getZ();
        // floors that were always clay don't count, only ones that change
        if (!clay) danger = "";
        else if (same && !floorWas.equals(now)) danger = "MOVE";
        floor = p;
        floorWas = now;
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
        // anything else with a colon is somebody talking
        if (t.contains(": ")) return;
        String me = Minecraft.getInstance().player.getName().getString();
        if (t.equals("KUUDRA DOWN!")) { enter(Phase.DONE); return; }
        if (t.contains(" has been eaten by Kuudra!") && t.contains(me)) { inside = true; eatenAt = System.currentTimeMillis(); return; }
        if (t.contains("destroyed one of Kuudra's pods!")) { enter(Phase.DPS); return; }
        if (t.startsWith("You retrieved some of Elle's supplies")) { carrying = true; noPickup(); return; }
        if (t.startsWith("Your Fresh Tools Perk bonus doubles")) {
            freshUntil = System.currentTimeMillis() + 10_000;
            alert("FRESH, KEEP BUILDING", GREEN);
            if (c().kuudraCalls) Commands.send("pc FRESH");
            return;
        }
        Matcher m = PLACED.matcher(t);
        if (m.find()) {
            placed = Integer.parseInt(m.group(2));
            if (m.group(1).equals(me)) carrying = false;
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

    // ---- telling you about it

    private boolean boughtAny(String perk) { return bought.stream().anyMatch(b -> b.startsWith(perk)); }

    /** What to do right now, most important first. */
    private List<String> steps() {
        Role r = role();
        var mc = Minecraft.getInstance();
        List<String> out = new ArrayList<>();
        switch (phase) {
            case READY -> {
                out.add(marked(Mark.CORNER) != null ? "Go to your corner and stand at the edge." : "Go to a free corner and stand at the edge. Each player takes a different one.");
                out.add("Buy " + r.route + ", then " + r.perks.get(1) + ", as soon as you have 50 tokens.");
            }
            case SUPPLIES -> supplies(mc, out);
            case BUILD -> {
                if (r == Role.STUNNER && tier >= 3 && built >= 80) out.add("Buy Human Cannonball now and walk to a cannon at the side.");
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
                    out.add("Wait on the edge facing Kuudra in Terror armor with Toxic Arrow Poison active. A few early shots build up Terror stacks.");
                    out.add("Shoot as soon as a pod breaks.");
                } else if (inside) out.add("Use Pickobulus on a pod. Move on right after: the bacteria knock you around.");
                else if (!boughtAny("Human Cannonball")) out.add("Buy Human Cannonball in the perk shop.");
                else {
                    out.add("Left click a cannon at the side and aim at the middle of Kuudra.");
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
            out.add("Wait at the edge of your corner. The crates come up soon.");
            out.add("Buy " + role().route + " and " + role().perks.get(1) + " meanwhile.");
        } else {
            out.add(nextCrate() != null ? "Get the green crate: pull it in with your rod, then right click it."
                    : "Your teammates are closer to the crates that are left. Go to the middle and clear mobs.");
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
        if (tier == 0) return List.of(Row.value("Duplex DPS", "Supplies", Ui.GOLD), Row.tip("Get the green crate: pull it in with your rod, then right click it."), Row.value("Supplies", "3/6", Ui.GREEN));
        List<Row> rows = new ArrayList<>();
        rows.add(Row.value(role().label, phase.label, GOLD));
        for (String s : steps()) rows.add(Row.tip(s));
        if (phase == Phase.READY && !lacking.isEmpty()) rows.add(Row.tip("Not in your inventory: " + String.join(", ", lacking) + "."));
        if (phase == Phase.SUPPLIES) rows.add(Row.value("Supplies", placed + "/6", GREEN));
        if (phase == Phase.BUILD) rows.add(Row.bar("Ballista", built + "%", GREEN, built / 100f));
        long fresh = freshUntil - System.currentTimeMillis();
        if (phase == Phase.BUILD && fresh > 0) rows.add(Row.value("Fresh Tools", String.format(Locale.ROOT, "%.1fs", fresh / 1000.0), GREEN));
        if (health > 0 && boss != null && phase.ordinal() >= Phase.FUEL.ordinal() && phase != Phase.DONE) {
            // the lair starts with part of its health gone, so count from there
            float part = phase == Phase.LAIR && lairHealth > 0 ? health / lairHealth : health;
            rows.add(Row.bar("Kuudra" + (phase == Phase.LAIR ? " (" + side.toLowerCase(Locale.ROOT) + ")" : ""), String.format(Locale.ROOT, "%.0f%%", part * 100), RED, part));
        }
        return rows;
    }

    @Override
    public void hud(GuiGraphicsExtractor g, Minecraft mc) {
        if (!on() || !c().kuudraAlerts) return;
        String text = danger;
        int color = RED;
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
            case READY -> place(Mark.CORNER, GREEN, partial);
            case SUPPLIES -> { if (cratesAt == 0) place(Mark.CORNER, GREEN, partial); else drawSupplies(mc, partial); }
            case BUILD -> {
                Pile best = null;
                for (Pile p : piles) if (p.percent() < 100 && (best == null || flat(p.at()) < flat(best.at()))) best = p;
                for (Pile p : piles) if (p.percent() < 100) mark(p.at(), 0.5, 12, p.percent() + "%", p == best ? GREEN : GOLD);
                if (best != null && flat(best.at()) > 5) pointer(best.at(), GREEN, partial);
                if (role() == Role.STUNNER && tier >= 3 && built >= 80) place(Mark.CANNON, BLUE, partial);
            }
            case STUN -> {
                place(role() != Role.STUNNER ? Mark.SHOOT : inside ? Mark.POD : Mark.CANNON, role() == Role.STUNNER ? GREEN : BLUE, partial);
            }
            case DPS, SKIP -> {
                if (inside) { if (tier == 5) place(Mark.SKIP, BLUE, partial); }
                else if (boss != null && role().dps()) pointer(boss.add(0, 8, 0), RED, partial);
            }
            case LAIR -> { if (boss != null) pointer(boss.add(0, 8, 0), RED, partial); }
            default -> {}
        }
    }

    /** One of your saved places, with a line to it. */
    private static void place(Mark m, int color, float partial) {
        BlockPos p = marked(m);
        if (p == null) return;
        mark(p, m == Mark.CORNER ? 30 : 0, m.label, color);
        if (flat(Spots.middle(p)) > 4) pointer(Spots.middle(p).add(0, 0.5, 0), color, partial);
    }

    private void drawSupplies(Minecraft mc, float partial) {
        if (nowAt > 0 || carrying) {
            Vec3 to = nearestPile();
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
        for (Vec3 v : crates) mark(v, 1.5, 30, v == next ? "Your crate" : "", v == next ? GREEN : GRAY);
        if (next != null) pointer(next, GREEN, partial);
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
            }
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
        var marks = ClientCommands.literal("mark");
        for (Mark m : Mark.values()) marks.then(ClientCommands.literal(m.name().toLowerCase(Locale.ROOT)).executes(x -> save(m)));
        node.then(marks);
    }

    /** Saves the block you're standing on, or for a pod the one you're looking at. */
    private static int save(Mark m) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        BlockPos at = null;
        if (m == Mark.POD) {
            Vec3 eye = mc.player.getEyePosition(1), look = mc.player.getViewVector(1);
            for (double d = 0; d < 60 && at == null; d += 0.1) {
                BlockPos p = block(eye.add(look.scale(d)));
                if (!mc.level.getBlockState(p).isAir()) at = p;
            }
        } else at = block(new Vec3(mc.player.getX(), mc.player.getY() - 0.1, mc.player.getZ()));
        if (at == null) { Commands.say("Look at the block first."); return 0; }
        c().kuudraMarks.put(m.name(), new int[] {at.getX(), at.getY(), at.getZ()});
        c().save();
        Commands.say(m.label + " saved.");
        return 1;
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
            ui.header("Your places");
            for (Mark m : Mark.values()) {
                boolean set = marked(m) != null;
                ui.button(m.label + " (" + m.hint + ")", set ? "saved, click to forget" : "/se kuudra mark " + m.name().toLowerCase(Locale.ROOT), () -> { if (c.kuudraMarks.remove(m.name()) != null) c.save(); });
            }
            ui.note("Stand there during a run and type the command. From then on it's shown when you need it. Everything else is found by itself.");
            ui.line("Piles learned", c.kuudraPiles.size() + " of 6", Ui.WHITE);
            ui.button("Forget learned piles", ">", () -> { c.kuudraPiles.clear(); c.save(); });
            ui.header("Show");
            ui.toggle("Waypoints", c.kuudraWaypoints, () -> c.kuudraWaypoints = !c.kuudraWaypoints);
            ui.toggle("Pearl aim and countdown", c.kuudraPearls, () -> c.kuudraPearls = !c.kuudraPearls);
            ui.toggle("Big alerts and danger floor", c.kuudraAlerts, () -> c.kuudraAlerts = !c.kuudraAlerts);
            ui.toggle("Mark perks in the shop", c.kuudraPerks, () -> c.kuudraPerks = !c.kuudraPerks);
            ui.note("Green is what to buy next, gold comes after that.");
            ui.toggle("Tell party when Fresh Tools starts", c.kuudraCalls, () -> c.kuudraCalls = !c.kuudraCalls);
            ui.note("Sends \"FRESH\" in party chat as you. Off unless you turn it on.");
            if (!problem.isEmpty()) ui.note("Problem: " + problem);
        }));
    }
}
