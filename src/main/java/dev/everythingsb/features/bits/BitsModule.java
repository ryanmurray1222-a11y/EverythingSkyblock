package dev.everythingsb.features.bits;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In the bits shop: how many coins each bit is worth if you sell the item. */
public class BitsModule implements Module {
    private static final Pattern COST = Pattern.compile("^(?:Cost:? )?([\\d,]+) Bits$");
    private record Offer(String name, int bits, double perBit) {}

    @Override public String id() { return "bits"; }
    @Override public String name() { return "Coins per Bit"; }

    private static int cost(ItemStack s) {
        for (String line : Stacks.lore(s)) {
            Matcher m = COST.matcher(line);
            if (m.find()) return (int) Pet.number(m.group(1));
        }
        return 0;
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        if (v.title().startsWith("Auction") || v.title().startsWith("Bazaar")) return List.of();
        List<Offer> offers = new ArrayList<>();
        int unknown = 0;
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            int bits = s.isEmpty() ? 0 : cost(s);
            if (bits <= 0) continue;
            String id = Stacks.id(s);
            double value = id.isEmpty() ? Market.sellByName(Stacks.name(s).replaceAll(" x\\d+$", "")) * s.getCount() : Market.value(s);
            if (value <= 0) unknown++;
            else offers.add(new Offer(Stacks.name(s), bits, value / bits));
        }
        if (offers.isEmpty()) return List.of();
        offers.sort(Comparator.comparingDouble(Offer::perBit).reversed());
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.section("BEST FIRST", "BITS", "COINS/BIT"));
        for (Offer o : offers.subList(0, Math.min(14, offers.size())))
            rows.add(Tracker.Row.stat(o.name(), String.format("%,d", o.bits()), Fmt.num(o.perBit()), o == offers.getFirst() ? Ui.GREEN : Ui.GOLD));
        if (unknown > 0) rows.add(Tracker.Row.tip(unknown + " can't be sold or have no price"));
        return List.of(new Panel.Spec("COINS PER BIT", "", Ui.BLUE, rows));
    }
}
