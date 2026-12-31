package binscout.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
