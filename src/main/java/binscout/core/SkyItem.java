package binscout.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public record SkyItem(String tag, String rarity, String filter, JsonObject data) {
   private static final Set<String> VARIES = Set.of(
      new String[]{
         "RUNE",
         "UNIQUE_RUNE",
         "POTION",
         "ATTRIBUTE_SHARD",
         "NEW_YEAR_CAKE",
         "MIDAS_SWORD",
         "MIDAS_STAFF",
         "FACTION_RABBIT",
         "PARTY_HAT_CRAB",
         "PARTY_HAT_CRAB_ANIMATED",
         "PARTY_HAT_SLOTH"
      }
   );
   private static final JsonObject NO_DATA = new JsonObject();

   public static SkyItem of(JsonObject data) {
      String id = string(data, "id");
      if (id.isEmpty()) {
         return null;
      }

      if (id.equals("PET")) {
         try {
            JsonObject pet = JsonParser.parseString(string(data, "petInfo")).getAsJsonObject();
            String type = string(pet, "type");
            String tier = string(pet, "tier");
            return !type.isEmpty() && !tier.isEmpty() ? new SkyItem("PET_" + type, tier, "Rarity=" + tier, data) : null;
         } catch (RuntimeException e) {
            return null;
         }
      } else {
         if (id.equals("ENCHANTED_BOOK")) {
            JsonObject enchants = object(data, "enchantments");
            if (enchants.size() == 1) {
               String name = (String)enchants.keySet().iterator().next();
               return new SkyItem(enchantId(name, integer(enchants, name)), "", "", data);
            }
         }

         if (id.equals("RUNE") || id.equals("UNIQUE_RUNE")) {
            JsonObject runes = object(data, "runes");
            if (runes.size() == 1) {
               String name = (String)runes.keySet().iterator().next();
               String type = name.toUpperCase(Locale.ROOT);
               return new SkyItem(id + "_" + type, "", "RUNE_" + type + "=" + integer(runes, name), data);
            }
         }

         return new SkyItem(id, "", "", data);
      }
   }

   public String key() {
      return this.filter.isEmpty() ? this.tag : this.tag + ";" + this.filter;
   }

   public boolean isPet() {
      return this.tag.startsWith("PET_") && !this.rarity.isEmpty();
   }

   SkyItem light() {
      return new SkyItem(this.tag, this.rarity, this.filter, NO_DATA);
   }

   private static final Set<String> UPGRADES = Set.of(
      "enchantments", "modifier", "rarity_upgrades", "hot_potato_count", "gems", "upgrade_level", "dungeon_item_level", "ability_scroll",
      "art_of_war_count", "artOfPeaceApplied", "talisman_enrichment", "skin", "dye_item", "runes", "ethermerge", "tuned_transmission",
      "drill_part_engine", "drill_part_fuel_tank", "drill_part_upgrade_module", "power_ability_scroll", "gemstone_slots", "wood_singularity_count"
   );
   private static final List<String> RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");

   /** "clean" without upgrades, "new" for a level 1 pet, "max" for a maxed pet, or "" for anything in between. */
   public String kind() {
      if (!this.isPet()) {
         if (this.isRune()) {
            return "clean";
         }
         return this.data.keySet().stream().anyMatch(UPGRADES::contains) ? "" : "clean";
      }
      double xp = number(this.pet(), "exp"), full = Valuer.fullXp(this.tag.substring(4), this.rarity);
      return full > 0.0 && xp >= full ? "max" : xp < 660.0 ? "new" : "";
   }

   /** What this is called in price lists: IDs as they are, pets like SCATHA;4 and SCATHA;4+100, books also like SMITE;7. */
   public List<String> listNames(String kind) {
      if (this.isPet()) {
         int rarity = RARITIES.indexOf(this.rarity);
         String type = this.tag.substring(4), name = type + ";" + rarity;
         if (rarity < 0) {
            return List.of();
         }
         return kind.equals("max") ? List.of(name, name + "+" + (type.matches("(GOLDEN|JADE|ROSE)_DRAGON") ? 200 : 100)) : List.of(name);
      }
      if (this.isRune()) {
         return List.of(this.runeName());
      }
      if (this.tag.equals("ENCHANTED_BOOK") || this.tag.equals("POTION")) {
         return List.of();
      }
      int cut = this.tag.lastIndexOf('_');
      return this.tag.startsWith("ENCHANTMENT_") && cut > 12 ? List.of(this.tag, this.tag.substring(12, cut) + ";" + this.tag.substring(cut + 1)) : List.of(this.tag);
   }

   /** RUNE_TIDAL_3, the same way a rune on another item is looked up. */
   public String runeName() {
      return this.filter.replace('=', '_');
   }

   public boolean isRune() {
      return this.filter.startsWith("RUNE_");
   }

   JsonObject pet() {
      return JsonParser.parseString(string(this.data, "petInfo")).getAsJsonObject();
   }

   public boolean hasAuctionPrice() {
      return !VARIES.contains(this.tag)
         && !this.tag.equals("ENCHANTED_BOOK")
         && !this.tag.startsWith("ENCHANTMENT_")
         && !this.tag.startsWith("BALLOON_HAT_")
         && !this.tag.startsWith("CAKE_HAT_")
         && !this.data.has("is_shiny");
   }

   static String enchantId(String name, int level) {
      return "ENCHANTMENT_" + name.toUpperCase(Locale.ROOT) + "_" + level;
   }

   static String string(JsonObject object, String name) {
      JsonElement value = object.get(name);
      return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
   }

   static JsonObject object(JsonObject object, String name) {
      JsonElement value = object.get(name);
      return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
   }

   static int integer(JsonObject object, String name) {
      return (int)number(object, name);
   }

   static double number(JsonObject object, String name) {
      JsonElement value = object.get(name);
      if (value != null && value.isJsonPrimitive()) {
         try {
            return value.getAsJsonPrimitive().isBoolean() ? (value.getAsBoolean() ? 1 : 0) : value.getAsDouble();
         } catch (NumberFormatException e) {
            return 0.0;
         }
      } else {
         return 0.0;
      }
   }
}
