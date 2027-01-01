package dev.everythingsb.features.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Short warp commands like /h, and Tab completion for things you type a lot. */
public class ShortcutModule implements Module {
    /** Short command -> what Hypixel gets. Add your own here. */
    private static final Map<String, String> SHORT = new LinkedHashMap<>();
    static {
        String[][] all = {{"h", "warp hub"}, {"i", "warp island"}, {"gar", "warp garden"}, {"dh", "warp dungeon_hub"},
                {"dm", "warp dwarves"}, {"forge", "warp forge"}, {"base", "warp basecamp"}, {"cry", "warp crystals"}, {"nuc", "warp nucleus"},
                {"deep", "warp deep"}, {"gold", "warp gold"}, {"barn", "warp barn"}, {"desert", "warp desert"}, {"trap", "warp trapper"},
                {"park", "warp park"}, {"gal", "warp galatea"}, {"spider", "warp spider"}, {"arachne", "warp arachne"},
                {"end", "warp end"}, {"drag", "warp drag"}, {"void", "warp void"}, {"nether", "warp nether"}, {"skull", "warp kuudra"},
                {"castle", "warp castle"}, {"crypt", "warp crypts"}, {"wiz", "warp wizard"}, {"da", "warp da"}, {"mus", "warp museum"},
                {"jerry", "warp jerry"}, {"bayou", "warp bayou"}, {"rift", "warp rift"}, {"howl", "warp howl"}};
        for (String[] s : all) SHORT.put(s[0], s[1]);
    }

    private static final List<String> WARPS = List.of("home", "hub", "garden", "dungeon_hub", "dwarves", "forge", "basecamp", "crystals",
            "nucleus", "galatea", "murkwater", "park", "jungle", "howl", "barn", "desert", "trapper", "glowing", "deep", "gold", "spider",
            "mound", "arachne", "end", "drag", "void", "nether", "kuudra", "smoldering", "wasteland", "museum", "castle", "crypts", "da",
            "wizard", "carnival", "elizabeth", "stonks", "taylor", "jerry", "rift", "bayou", "torrhus", "springs", "safari", "lotus",
            "restless", "soul", "spirit");
    private static final List<String> PARTY = List.of("invite ", "accept ", "list", "warp", "leave", "disband", "promote ", "transfer ",
            "kick ", "kickoffline", "mute", "poll ", "settings allinvite", "chat ");
    private static final List<String> INSTANCES = new ArrayList<>();
    static {
        for (String floor : List.of("ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN")) {
            INSTANCES.add("CATACOMBS_FLOOR_" + floor);
            INSTANCES.add("MASTER_CATACOMBS_FLOOR_" + floor);
        }
        INSTANCES.addAll(List.of("CATACOMBS_ENTRANCE", "KUUDRA_NORMAL", "KUUDRA_HOT", "KUUDRA_BURNING", "KUUDRA_FIERY", "KUUDRA_INFERNAL"));
    }

    @Override public String id() { return "shortcuts"; }
    @Override public String name() { return "Short Commands and Tab"; }

    private static boolean on() { return Config.INSTANCE.shortcuts && !Config.INSTANCE.disabled.contains("shortcuts"); }

    public static CompletableFuture<Suggestions> suggest(SuggestionsBuilder b, Collection<String> options) {
        String typed = b.getRemaining().toLowerCase();
        int n = 0;
        for (boolean start : new boolean[] {true, false}) for (String o : options) {
            String low = o.toLowerCase();
            if (n >= 40 || low.startsWith(typed) != start || !low.contains(typed)) continue;
            b.suggest(o);
            n++;
        }
        return b.buildFuture();
    }

    @Override
    public void init() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            SHORT.forEach((name, command) -> dispatcher.register(
                    ClientCommands.literal(name).requires(s -> on()).executes(c -> Commands.send(command))));
            Map<String, Supplier<Collection<String>>> tab = new LinkedHashMap<>();
            tab.put("warp", () -> WARPS);
            tab.put("ahs", Market::names);
            tab.put("recipe", Market::names);
            tab.put("bz", Market::names);
            tab.put("joininstance", () -> INSTANCES);
            tab.put("p", () -> PARTY);
            tab.put("party", () -> PARTY);
            tab.put("ec", () -> numbers(9));
            tab.put("bp", () -> numbers(18));
            tab.put("backpack", () -> numbers(18));
            // passed on to Hypixel exactly as typed
            tab.forEach((name, options) -> dispatcher.register(ClientCommands.literal(name).requires(s -> on())
                    .executes(c -> Commands.send(name))
                    .then(ClientCommands.argument("text", StringArgumentType.greedyString())
                            .suggests((c, b) -> suggest(b, options.get()))
                            .executes(c -> Commands.send(name + " " + StringArgumentType.getString(c, "text"))))));
            // takes an item name as well as an ID
            for (String name : List.of("viewrecipe")) dispatcher.register(ClientCommands.literal(name).requires(s -> on())
                    .executes(c -> Commands.send(name))
                    .then(ClientCommands.argument("item", StringArgumentType.greedyString())
                            .suggests((c, b) -> suggest(b, Market.names()))
                            .executes(c -> Commands.send("viewrecipe " + Market.idFor(StringArgumentType.getString(c, "item"))))));
        });
    }

    private static List<String> numbers(int max) {
        List<String> out = new ArrayList<>();
        for (int i = 1; i <= max; i++) out.add(String.valueOf(i));
        return out;
    }

    @Override
    public void tick(Minecraft mc) {
        Keys.SHORTCUTS.forEach((key, command) -> { while (key.consumeClick()) Commands.send(command); });
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Commands", ui -> {
            Config c = Config.INSTANCE;
            ui.header("Hotkeys");
            ui.note("Warps and menus can each have a key. They start unset: Options > Controls > Key Binds > Everything Skyblock.");
            ui.header("Tab completion");
            ui.note("/warp, /ahs, /bz, /recipe, /viewrecipe, /joininstance, /p, /ec and /bp finish what you type. /recipe takes item names.");
            ui.header("Short warps");
            ui.toggle("Short commands and Tab", c.shortcuts, () -> c.shortcuts = !c.shortcuts);
            SHORT.forEach((name, command) -> ui.line("/" + name, "/" + command, Ui.WHITE));
        }));
    }
}
