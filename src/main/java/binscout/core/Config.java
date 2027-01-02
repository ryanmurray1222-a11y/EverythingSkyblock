package binscout.core;

import java.util.LinkedHashMap;
import java.util.Map;

public class Config {
   public static final String BASE = "Base item";
   public static final String ENCHANTMENTS = "Enchantments";
   public static final String REFORGE = "Reforge";
   public static final String RECOMBOBULATOR = "Recombobulator";
   public static final String BOOKS = "Books";
   public static final String STARS = "Stars";
   public static final String GEMS = "Gems";
   public static final String GEM_SLOTS = "Gem slots";
   public static final String CHAMBERS = "Gemstone chambers";
   public static final String BOOSTERS = "Boosters";
   public static final String SCROLLS = "Scrolls";
   public static final String PARTS = "Parts and add-ons";
   public static final String ENRICHMENT = "Enrichment";
   public static final String DYE = "Dye";
   public static final String SKIN = "Skin";
   public static final String RUNE = "Rune";
   public static final String PET_LEVEL = "Pet level";
   public static final String PET_ITEM = "Held item";
   public static final String PET_CANDY = "Pet candy";
   public boolean tooltips = true;
   public boolean bazaarPrices = false;
   public boolean alwaysBreakdown = false;
   public double minProfit = 500000.0;
   public double minMargin = 5.0;
   public double minSalesPerDay = 3.0;
   public double budget = 0.0;
   public int maxResults = 10;
   public boolean panel = true;
   public boolean alerts = true;
   /** Work out what an item usually sells for from the auction list, until this mod has seen enough sales itself. */
   public boolean estimateFromListings = true;
   public double alertProfit = 1000000.0;
   public boolean countUpgradesInFull = false;
   public Map<String, Double> upgradeShares = defaultShares();

   public static Map<String, Double> defaultShares() {
      Map<String, Double> shares = new LinkedHashMap();
      shares.put("Enchantments", 0.85);
      shares.put("Reforge", 0.9);
      shares.put("Recombobulator", 0.8);
      shares.put("Books", 0.75);
      shares.put("Stars", 0.8);
      shares.put("Gems", 0.95);
      shares.put("Gem slots", 0.6);
      shares.put("Gemstone chambers", 0.9);
      shares.put("Boosters", 0.75);
      shares.put("Scrolls", 0.9);
      shares.put("Parts and add-ons", 0.9);
      shares.put("Enrichment", 0.5);
      shares.put("Dye", 0.9);
      shares.put("Skin", 0.65);
      shares.put("Rune", 0.5);
      shares.put("Pet level", 1.0);
      shares.put("Held item", 1.0);
      shares.put("Pet candy", 1.0);
      return shares;
   }

   double share(String group) {
      return this.countUpgradesInFull ? 1.0 : this.savedShare(group);
   }

   public double savedShare(String group) {
      Double share = this.upgradeShares == null ? null : (Double)this.upgradeShares.get(group);
      return share != null ? share : (Double)defaultShares().getOrDefault(group, 1.0);
   }

   boolean accepts(double cost, double profit) {
      return profit >= this.minProfit && profit >= cost * this.minMargin / 100.0 && (this.budget <= 0.0 || cost <= this.budget);
   }
}
