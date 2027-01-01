package dev.everythingsb.features.calc;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In Agatha's and Miria's Starlyn shops: what each item is worth for every coupon it costs, best first. */
public class CouponModule implements Module {
    private static final Pattern BEFORE = Pattern.compile("^([\\d,]+)x? (.+)$"), AFTER = Pattern.compile("^(.+?) x([\\d,]+)$");

    @Override public String id() { return "coupons"; }
    @Override public String name() { return "Starlyn Coupon Values"; }

    private record Offer(String name, double coupons, double worth, double other, String id) {
        double each() { return (worth - other) / coupons; }
    }

    private static Offer read(ItemStack s) {
        if (s.isEmpty()) return null;
        List<String> lore = Stacks.lore(s);
        int from = -1;
        for (int i = 0; i < lore.size(); i++) if (lore.get(i).startsWith("Cost")) from = i;
        if (from < 0) return null;
        double coupons = 0, other = 0;
        for (int i = from; i < lore.size(); i++) {
            String line = lore.get(i).replaceFirst("^Cost:?\\s*", "").replaceAll("^[^A-Za-z0-9]+", "").trim();
            if (line.isEmpty()) { if (i > from) break; else continue; }
            Matcher b = BEFORE.matcher(line), a = AFTER.matcher(line);
            String item = line;
            double n = 1;
            if (b.matches()) { n = Pet.number(b.group(1)); item = b.group(2); }
            else if (a.matches()) { n = Pet.number(a.group(2)); item = a.group(1); }
            if (item.contains("Coupon")) coupons += n;
            else if (item.matches("(?i)coins?")) other += n;
            else other += n * Market.buy(Market.idFor(item));
        }
        if (coupons <= 0) return null;
        String name = Stacks.name(s), id = Stacks.id(s);
        int count = s.getCount();
        Matcher many = Pattern.compile("^(.+?) x(\\d+)$").matcher(name);
        if (many.matches()) { name = many.group(1); count = Integer.parseInt(many.group(2)); }
        double one;
        if (name.endsWith(" Shard")) { id = Shards.id(name); one = Market.sell(id); }
        else if (name.startsWith("[Lvl")) one = Math.max(Market.value(s), Market.sellByName(name));
        else {
            if (id.isEmpty()) id = Market.idFor(name);
            one = Market.sell(id);
        }
        return new Offer(name.replaceAll("^\\[Lvl [^]]*]\\s*", ""), coupons, one * count, other, id);
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        List<Offer> offers = new ArrayList<>();
        for (var slot : v.slots()) {
            Offer o = read(slot.getItem());
            if (o != null) offers.add(o);
        }
        if (offers.isEmpty()) return List.of();
        offers.sort(Comparator.comparingDouble(Offer::each).reversed());
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.section("ITEM", "COUPONS", "PER COUPON"));
        int unsold = 0;
        for (Offer o : offers) {
            if (o.worth() <= 0) { unsold++; continue; }
            var row = Tracker.Row.stat(o.name(), Fmt.num(o.coupons()), Fmt.num(o.each()), rows.size() == 1 ? Ui.GREEN : o.each() > 0 ? Ui.GOLD : Ui.RED);
            rows.add(o.id().isEmpty() ? row : row.onClick(() -> Commands.find(o.id())));
        }
        if (unsold > 0) rows.add(Tracker.Row.tip(unsold + " can't be sold, like permanent stats"));
        rows.add(Tracker.Row.tip("Other costs, like logs and prizes, are already taken off"));
        return List.of(new Panel.Spec("COINS PER COUPON", "", Ui.GREEN, rows));
    }
}
