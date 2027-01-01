package binscout.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public final class Valuer {
   private static final String[] MASTER_STARS = new String[]{"FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH"};
   private static final String[][] COUNTED = new String[][]{
      {"art_of_war_count", "THE_ART_OF_WAR", "Books"},
      {"artOfPeaceApplied", "THE_ART_OF_PEACE", "Books"},
      {"farming_for_dummies_count", "FARMING_FOR_DUMMIES", "Books"},
      {"jalapeno_count", "JALAPENO_BOOK", "Books"},
      {"polarvoid", "POLARVOID_BOOK", "Books"},
      {"wood_singularity_count", "WOOD_SINGULARITY", "Books"},
      {"mana_disintegrator_count", "MANA_DISINTEGRATOR", "Parts and add-ons"},
      {"tuned_transmission", "TRANSMISSION_TUNER", "Parts and add-ons"},
      {"ethermerge", "ETHERWARP_CONDUIT", "Parts and add-ons"},
      {"divan_powder_coating", "DIVAN_POWDER_COATING", "Parts and add-ons"},
      {"sack_pss", "POCKET_SACK_IN_A_SACK", "Parts and add-ons"}
   };
   private static final String[][] NAMED = new String[][]{
      {"skin", "Skin"},
      {"dye_item", "Dye"},
      {"power_ability_scroll", "Scrolls"},
      {"drill_part_engine", "Parts and add-ons"},
      {"drill_part_fuel_tank", "Parts and add-ons"},
      {"drill_part_upgrade_module", "Parts and add-ons"}
   };
   private static final Map<String, Set<String>> BUILT_IN = Map.of(
      "BONE_BOOMERANG",
      Set.of("overload", "power", "ultimate_soul_eater"),
      "DEATH_BOW",
      Set.of("overload", "power", "ultimate_soul_eater"),
      "STONK_PICKAXE",
      Set.of("efficiency"),
      "PROMISING_SPADE",
      Set.of("efficiency"),
      "GARDENING_AXE",
      Set.of("replenish"),
      "GARDENING_HOE",
      Set.of("replenish"),
      "ADVANCED_GARDENING_AXE",
      Set.of("replenish"),
      "ADVANCED_GARDENING_HOE",
      Set.of("replenish")
   );
   private static final Map<String, String> NEXT_RARITY = Map.of(
      "COMMON", "UNCOMMON", "UNCOMMON", "RARE", "RARE", "EPIC", "EPIC", "LEGENDARY", "LEGENDARY", "MYTHIC"
   );
   private static final JsonObject TABLES = loadTables();
   private final Map<String, Double> parts = new LinkedHashMap();
   private final PriceBook book;
   private final Config config;

   private Valuer(PriceBook book, Config config) {
      this.book = book;
      this.config = config;
   }

   public static Valuer.Estimate estimate(SkyItem item, double lowest, Double maxed, PriceBook book, Config config) {
      Valuer valuer = new Valuer(book, config);
      if (item.isPet()) {
         valuer.pet(item, lowest, maxed);
      } else {
         valuer.item(item, lowest);
      }

      double total = valuer.parts.values().stream().mapToDouble(Double::doubleValue).sum();
      return new Valuer.Estimate(total, valuer.parts);
   }

   private void item(SkyItem item, double lowest) {
      JsonObject data = item.data();
      this.parts.put("Base item", lowest);
      if (!item.tag().startsWith("ENCHANTMENT_") && !item.isRune()) {
         this.enchantments(item.tag(), SkyItem.object(data, "enchantments"));
         String reforge = SkyItem.string(SkyItem.object(TABLES, "reforges"), SkyItem.string(data, "modifier"));
         if (!reforge.isEmpty()) {
            this.add("Reforge", this.book.price(reforge));
         }

         if (SkyItem.integer(data, "rarity_upgrades") > 0 && !data.has("item_tier")) {
            this.add("Recombobulator", this.book.price("RECOMBOBULATOR_3000"));
         }

         int potatoes = SkyItem.integer(data, "hot_potato_count");
         this.add("Books", Math.min(potatoes, 10) * this.book.price("HOT_POTATO_BOOK"));
         this.add("Books", Math.max(potatoes - 10, 0) * this.book.price("FUMING_POTATO_BOOK"));

         for (String[] upgrade : COUNTED) {
            this.add(upgrade[2], SkyItem.integer(data, upgrade[0]) * this.book.price(upgrade[1]));
         }

         for (String[] upgrade : NAMED) {
            String id = SkyItem.string(data, upgrade[0]).toUpperCase(Locale.ROOT);
            if (!id.isEmpty()) {
               this.add(upgrade[1], this.book.price(id));
            }
         }

         JsonElement var16 = data.get("ability_scroll");
         if (var16 instanceof JsonArray) {
            for (JsonElement scroll : (JsonArray)var16) {
               this.add("Scrolls", this.book.price(scroll.getAsString()));
            }
         }

         String enrichment = SkyItem.string(data, "talisman_enrichment").toUpperCase(Locale.ROOT);
         if (!enrichment.isEmpty()) {
            this.add("Enrichment", this.book.price("TALISMAN_ENRICHMENT_" + enrichment));
         }

         JsonObject runes = SkyItem.object(data, "runes");

         for (String rune : runes.keySet()) {
            this.add("Rune", this.rune("RUNE_" + rune.toUpperCase(Locale.ROOT) + "_", SkyItem.integer(runes, rune)));
         }

         this.stars(item.tag(), Math.max(SkyItem.integer(data, "upgrade_level"), SkyItem.integer(data, "dungeon_item_level")));
         this.gems(item.tag(), SkyItem.object(data, "gems"));
         this.boosters(data);
      }
   }

   /** If nobody sells this level: twice as much for each level up, because it takes two to make the next one. */
   private double rune(String id, int level) {
      double price = this.book.price(id + level);
      for (int i = 1; price <= 0.0 && i < 3; i++) {
         price = this.book.price(id + (level - i)) * Math.pow(2.0, i);
         if (price <= 0.0) {
            price = this.book.price(id + (level + i)) / Math.pow(2.0, i);
         }
      }

      return price;
   }

   private void add(String group, double coins) {
      if (coins != 0.0) {
         this.parts.merge(group, coins * this.config.share(group), Double::sum);
      }
   }

   private void enchantments(String tag, JsonObject enchants) {
      Set<String> builtIn = (Set<String>)BUILT_IN.getOrDefault(tag, Set.of());

      for (String name : enchants.keySet()) {
         if (!builtIn.contains(name)) {
            int level = SkyItem.integer(enchants, name);
            if (name.equals("efficiency") && level > 5) {
               this.add("Enchantments", (level - 5) * this.book.price("SIL_EX"));
               level = 5;
            } else if (name.equals("scavenger") && level == 6) {
               this.add("Enchantments", this.book.price("GOLDEN_BOUNTY"));
               level = 5;
            }

            double price = this.book.enchant(name, level);
            if (name.startsWith("ultimate_")) {
               price = Math.max(price, this.book.enchant(name, 1) * Math.pow(2.0, level - 1));
            } else if (price == 0.0) {
               price = this.book.enchant(name, 1);
            }

            this.add("Enchantments", price);
         }
      }
   }

   private void stars(String tag, int level) {
      JsonElement table = SkyItem.object(TABLES, "stars").get(tag);
      int normal = table == null ? 5 : table.getAsJsonArray().size();

      for (int i = 0; table != null && i < Math.min(level, normal); i++) {
         this.add("Stars", this.cost(table.getAsJsonArray().get(i).getAsJsonObject()));
      }

      if (normal <= 5) {
         for (int i = 0; i < Math.min(level - 5, MASTER_STARS.length); i++) {
            this.add("Stars", this.book.price(MASTER_STARS[i] + "_MASTER_STAR"));
         }
      }
   }

   private void gems(String tag, JsonObject gems) {
      JsonObject costs = SkyItem.object(SkyItem.object(TABLES, "slots"), tag);
      Set<String> open = new HashSet();
      JsonElement slot = gems.get("unlocked_slots");
      if (slot instanceof JsonArray) {
         for (JsonElement slotx : (JsonArray)slot) {
            open.add(slotx.getAsString());
         }
      }

      for (Entry<String, JsonElement> entry : gems.entrySet()) {
         String slotx = (String)entry.getKey();
         if (!slotx.endsWith("_gem") && !slotx.equals("unlocked_slots")) {
            String quality = ((JsonElement)entry.getValue()).isJsonObject()
               ? SkyItem.string(((JsonElement)entry.getValue()).getAsJsonObject(), "quality")
               : SkyItem.string(gems, slotx);
            if (!quality.isEmpty()) {
               String gem = SkyItem.string(gems, slotx + "_gem");
               if (gem.isEmpty()) {
                  gem = slotx.replaceFirst("_\\d+$", "");
               }

               this.add("Gems", this.book.price(quality + "_" + gem + "_GEM"));
               open.add(slotx);
            }
         }
      }

      for (String slotx : open) {
         JsonObject cost = SkyItem.object(costs, slotx);
         this.add(cost.has("GEMSTONE_CHAMBER") ? "Gemstone chambers" : "Gem slots", this.cost(cost));
      }
   }

   private void boosters(JsonObject data) {
      JsonObject tiers = SkyItem.object(data, "booster_tiers");

      for (String name : tiers.keySet()) {
         this.booster(name, SkyItem.integer(tiers, name));
      }

      JsonElement var7 = data.get("boosters");
      if (var7 instanceof JsonArray) {
         for (JsonElement name : (JsonArray)var7) {
            if (name.isJsonPrimitive() && !tiers.has(name.getAsString())) {
               this.booster(name.getAsString(), 1);
            }
         }
      }
   }

   private void booster(String name, int tier) {
      String id = name.toUpperCase(Locale.ROOT);
      if (!id.endsWith("_BOOSTER")) {
         id = id + "_BOOSTER";
      }

      if (tier >= 1) {
         double common = this.book.price(id);
         this.add("Boosters", common > 0.0 ? common : this.book.price(id + "_COMMON"));
      }

      if (tier >= 2) {
         this.add("Boosters", this.book.price(id + "_UNCOMMON"));
      }
   }

   /** Experience for the highest level. */
   static double fullXp(String type, String rarity) {
      double xp = SkyItem.number(SkyItem.object(TABLES, "petXpLevel200"), type);
      return xp > 0.0 ? xp : type.equals("BINGO") ? SkyItem.number(TABLES, "petXpBingo") : SkyItem.number(SkyItem.object(TABLES, "petXp"), rarity);
   }

   private void pet(SkyItem item, double lowest, Double maxed) {
      JsonObject pet = item.pet();
      String type = SkyItem.string(pet, "type");
      String held = SkyItem.string(pet, "heldItem");
      String curve = held.startsWith("PET_ITEM_TIER_BOOST") ? (String)NEXT_RARITY.getOrDefault(item.rarity(), item.rarity()) : item.rarity();
      double fullXp = SkyItem.number(SkyItem.object(TABLES, "petXpLevel200"), type);
      if (fullXp == 0.0) {
         fullXp = type.equals("BINGO") ? SkyItem.number(TABLES, "petXpBingo") : SkyItem.number(SkyItem.object(TABLES, "petXp"), curve);
      }

      this.parts.put("Base item", lowest);
      if (maxed != null && maxed > lowest && fullXp > 0.0) {
         this.add("Pet level", (maxed - lowest) * Math.min(1.0, SkyItem.number(pet, "exp") / fullXp));
      }

      double levelled = this.parts.values().stream().mapToDouble(Double::doubleValue).sum();
      String skin = SkyItem.string(pet, "skin");
      if (!skin.isEmpty()) {
         this.add("Skin", this.book.price("PET_SKIN_" + skin));
      }

      if (!held.isEmpty()) {
         this.add("Held item", this.book.price(held));
      }

      if (SkyItem.integer(pet, "candyUsed") > 0) {
         this.add("Pet candy", -levelled * 0.02);
      }
   }

   private double cost(JsonObject ingredients) {
      double total = 0.0;

      for (String id : ingredients.keySet()) {
         double price = this.book.price(id);
         if (price == 0.0) {
            return 0.0;
         }

         total += price * SkyItem.integer(ingredients, id);
      }

      return total;
   }

   private static JsonObject loadTables() {
      try {
         InputStream in = Valuer.class.getResourceAsStream("/binscout/upgrades.json");

         JsonObject var2;
         try {
            if (in == null) {
               throw new IOException("upgrades.json is missing from the mod");
            }

            Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);

            try {
               var2 = JsonParser.parseReader(reader).getAsJsonObject();
            } catch (Throwable var6) {
               try {
                  reader.close();
               } catch (Throwable var5) {
                  var6.addSuppressed(var5);
               }

               throw var6;
            }

            reader.close();
         } catch (Throwable var7) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var4) {
                  var7.addSuppressed(var4);
               }
            }

            throw var7;
         }

         if (in != null) {
            in.close();
         }

         return var2;
      } catch (IOException e) {
         throw new IllegalStateException(e);
      }
   }

   public record Estimate(double total, Map<String, Double> parts) {
   }
}
