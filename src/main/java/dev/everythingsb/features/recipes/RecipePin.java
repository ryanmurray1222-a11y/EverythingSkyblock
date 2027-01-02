package dev.everythingsb.features.recipes;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Keeps a recipe on screen while you buy its parts, until you've crafted it. */
public class RecipePin implements Module, Tracker {
    private record Pin(String output, int count, Map<String, Integer> parts) {}
    private static Pin pin;
    /** How many of the result you had, so one more means it's crafted. */
    private static int before = -1;
    private int ticks;
    private Map<String, Integer> have = Map.of();

    /** Called when an ingredient is clicked. parts already has the number of crafts in it. */
    static void pin(String output, int count, Map<String, Integer> parts) {
        if (pin != null && pin.output().equals(output) && pin.parts().equals(parts)) return;
        pin = new Pin(output, count, new LinkedHashMap<>(parts));
        before = -1;
    }

    private static void unpin() { pin = null; before = -1; }

    @Override public String id() { return "recipepin"; }
    @Override public String name() { return "Recipe Stays While Crafting"; }

    private static Map<String, Integer> inventory(Minecraft mc) {
        Map<String, Integer> out = new HashMap<>();
        for (ItemStack s : mc.player.getInventory().getNonEquipmentItems()) {
            if (s.isEmpty()) continue;
            String id = Stacks.tracked(s);
            out.merge(id.isEmpty() ? Market.idFor(Stacks.name(s)) : id, s.getCount(), Integer::sum);
        }
        ItemStack carried = mc.player.containerMenu.getCarried();
        if (carried != null && !carried.isEmpty()) out.merge(Stacks.tracked(carried), carried.getCount(), Integer::sum);
        return out;
    }

    @Override
    public void tick(Minecraft mc) {
        if (pin == null || ++ticks % 5 != 0) return;
        have = inventory(mc);
        int now = have.getOrDefault(pin.output(), 0);
        if (before < 0 || now < before) before = now;
        if (now < before + pin.count()) return;
        Commands.say("§aGot " + Fmt.title(pin.output()) + "§7, so its recipe is off your screen.");
        unpin();
    }

    @Override
    public List<Row> rows() {
        if (pin == null) return List.of(Row.stat("Enchanted Diamond Block", "1/4", "1.2M", Ui.GOLD));
        List<Row> rows = new ArrayList<>();
        rows.add(Row.section("STILL NEEDED", "HAVE", "COST"));
        double cost = 0;
        boolean all = true;
        for (var e : pin.parts().entrySet()) {
            int got = Math.min(e.getValue(), have.getOrDefault(e.getKey(), 0)), missing = e.getValue() - got;
            double price = Market.buy(e.getKey()) * missing;
            cost += price;
            all &= missing == 0;
            rows.add(Row.stat(Market.name(e.getKey()), got + "/" + e.getValue(), missing == 0 ? "done" : price > 0 ? Fmt.num(price) : "-", missing == 0 ? Ui.GREEN : Ui.GOLD)
                    .onClick(() -> Commands.find(e.getKey())));
        }
        rows.add(Row.line());
        rows.add(all ? Row.value("Craft it", "READY", Ui.GREEN) : Row.value("Left to buy", Fmt.num(cost), Ui.GOLD));
        rows.add(Row.tip("Counts your inventory. Parts in sacks count once you craft"));
        return rows;
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        // the recipe's own menu already shows all of it
        if (pin == null || v.title().endsWith(" Recipe")) return List.of();
        List<Row> rows = new ArrayList<>(rows());
        rows.add(Row.value("Open the recipe", ">", Ui.GREEN).onClick(() -> Commands.open("viewrecipe " + pin.output())));
        rows.add(Row.value("Stop showing this", "X", Ui.RED).onClick(RecipePin::unpin));
        return List.of(new Panel.Spec("CRAFTING " + Market.name(pin.output()).toUpperCase(), "", Ui.GOLD, rows, 200));
    }

    @Override public String trackerTitle() { return pin == null ? "Recipe" : "Crafting " + Market.name(pin.output()); }
    @Override public int accent() { return Ui.GOLD; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.recipeHud; }
    @Override public boolean showing() { return pin != null; }
    @Override public boolean recent() { return pin != null; }
    /** It sits next to whatever you're doing. */
    @Override public boolean activity() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() { unpin(); }
    /** Going to the Forge or the Hub for a part isn't giving up. */
    @Override public void newLobby() {}
}
