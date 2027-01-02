package dev.skyupgrade.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Everything the advisor knows about the game: items, reforges, gems, enchants and prices. */
public final class GameData {
	static final List<String> RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC", "DIVINE");
	static final Set<String> ARMOR = Set.of("HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS");
	static final Set<String> WEAPONS = Set.of("SWORD", "LONGSWORD");
	static final Set<String> EQUIPMENT = Set.of("NECKLACE", "CLOAK", "BELT", "GLOVES", "BRACELET");

	/** Reforge item types and the item categories they cover. */
	private static final Map<String, Set<String>> REFORGE_TYPES = Map.of(
			"ARMOR", ARMOR,
			"EQUIPMENT", EQUIPMENT,
			"PICKAXE", Set.of("PICKAXE", "DRILL", "GAUNTLET"),
			"SWORD", Set.of("SWORD", "LONGSWORD", "GAUNTLET", "FISHING_WEAPON"),
			"ROD", Set.of("FISHING_ROD", "FISHING_WEAPON"),
			"FARMING_TOOL", Set.of("FARMING_TOOL", "HOE"));

	/** Gem slots that accept several gems. Every other slot takes the gem it is named after. */
	private static final Map<String, List<String>> GEM_SLOTS = Map.of(
			"MINING", List.of("JADE", "AMBER", "TOPAZ"),
			"COMBAT", List.of("RUBY", "AMETHYST", "JASPER", "SAPPHIRE", "ONYX", "OPAL"),
			"DEFENSIVE", List.of("RUBY", "AMETHYST", "OPAL"),
			"OFFENSIVE", List.of("JASPER", "SAPPHIRE"));

	public record Reforge(String name, String stoneId, Set<String> categories, Set<String> itemIds,
			Map<String, Stats> stats, Map<String, Double> costs) {
		boolean fits(ItemDef item) {
			return categories.contains(item.category()) || itemIds.contains(item.id());
		}
	}

	public static final class Enchant {
		public String id = "";
		public String name = "";
		public List<String> types = List.of();
		public List<String> where = List.of();
		/** Stats at each level, starting from level 1. */
		public List<Map<String, Double>> levels = List.of();
	}

	public static final class Part {
		public String id = "";
		public String name = "";
		public String slot = "";
		public List<String> types = List.of();
		public Map<String, Double> stats = Map.of();
		public Map<String, Integer> requires = Map.of();
	}

	/** Extra stats an item only gives for certain skills, such as a Tiki Mask in a hotspot. */
	public static final class Bonus {
		public List<String> ids = List.of();
		public List<String> skills = List.of();
		public List<String> where = List.of();
		public Map<String, Double> stats = Map.of();
		public Map<String, Double> perCatacombsLevel = Map.of();
		/** Whether it is part of the item's own stats, so stars and dungeons raise it too. */
		public boolean own;

		boolean worksFor(SkillProfile skill) {
			return (skills.isEmpty() || skills.contains(skill.id)) && skill.isIn(where);
		}
	}

	/** One thing a pet does beyond its plain stats. */
	public static final class PetEffect {
		public String stat = "";
		/** Which of the pet's ability numbers to use, or -1 to use the fixed value. */
		public int index = -1;
		public double value;
		/** Levels to multiply by, such as "HOTM" or "MINING+FISHING". */
		public String scale = "";
		public double times = 1;
		/** Largest useful total, or 0 for no limit. */
		public double max;
		public List<String> where = List.of();
	}

	public static final class PetItem {
		public String id = "";
		public String name = "";
		public Map<String, Double> flat = Map.of();
		/** Percent increase of the pet's own stats. "*" means all of them. */
		public Map<String, Double> percent = Map.of();
		public Map<String, Double> perLevel = Map.of();
		/** The only pet it works on, or empty for any. */
		public String only = "";
	}

	/** An attribute and what each level gives. */
	public static final class Attribute {
		public String name = "";
		public List<String> where = List.of();
		public Map<String, Double> stats = Map.of();
	}

	/** The shard that levels an attribute. */
	public record Shard(String id, String name, String rarity) {
	}

	public static final class ReforgeBonus {
		public String reforge = "";
		/** The skills it works for, or empty for all of them. */
		public List<String> skills = List.of();
		public double multiplier = 1;
		public Map<String, Double> stats = Map.of();
		public Map<String, Double> perCatacombsLevel = Map.of();
	}

	/** An armor set whose bonus depends on how many pieces are worn. No skills means all of them. */
	public static final class ArmorSet {
		public String name = "";
		public List<String> ids = List.of();
		public List<String> skills = List.of();
		public Map<Integer, Map<String, Double>> pieces = Map.of();
	}

	private static final class Effects {
		List<Bonus> bonuses = List.of();
		List<ReforgeBonus> reforgeBonuses = List.of();
		List<ArmorSet> sets = List.of();
		Map<String, List<PetEffect>> pets = Map.of();
		List<PetItem> petItems = List.of();
		List<Attribute> attributes = List.of();
		List<List<String>> families = List.of();
		List<Enchant> enchants = List.of();
		List<Part> parts = List.of();
	}

	/** Used until the player opens the menu that shows the real one. */
	static final Map<String, Integer> ASSUMED_LEVELS = Map.of("CATACOMBS", 25, "BANK", 250);

	public final Map<String, ItemDef> items = new LinkedHashMap<>();
	private final Map<String, String> names = new HashMap<>();
	private final Set<String> riftIds = new HashSet<>();
	public final List<Reforge> stones = new ArrayList<>();
	public final Map<String, Reforge> reforgesByKey = new HashMap<>();
	/** Gem name, then quality, then rarity. */
	public final Map<String, Map<String, Map<String, Stats>>> gems = new HashMap<>();
	public List<Enchant> enchants = List.of();
	public List<Part> parts = List.of();
	public List<Bonus> bonuses = List.of();
	public List<ReforgeBonus> reforgeBonuses = List.of();
	public List<ArmorSet> sets = List.of();
	public Map<String, List<PetEffect>> petEffects = Map.of();
	public List<PetItem> petItems = List.of();
	public List<Attribute> attributes = List.of();
	public final Map<String, Shard> shards = new HashMap<>();
	private final Map<String, List<Integer>> shardsPerLevel = new HashMap<>();
	/** Accessory id to every better version of it. Only the best one you own counts. */
	public final Map<String, List<String>> betterAccessories = new HashMap<>();
	private JsonObject petNumbers = new JsonObject();
	private JsonObject petLevels = new JsonObject();
	private Map<String, Double> bazaar = Map.of();
	/** Replaced from the download thread while the menu may be open. */
	private volatile Map<String, Double> auctions = Map.of();

	public void loadEffects(String json) {
		Effects effects = new Gson().fromJson(json, Effects.class);
		enchants = effects.enchants;
		parts = effects.parts;
		bonuses = effects.bonuses;
		reforgeBonuses = effects.reforgeBonuses;
		sets = effects.sets;
		petEffects = effects.pets;
		petItems = effects.petItems;
		attributes = effects.attributes;
		for (List<String> family : effects.families) {
			for (int i = 0; i < family.size() - 1; i++) betterAccessories.put(family.get(i), family.subList(i + 1, family.size()));
		}
	}

	/** Hypixel's /v2/resources/skyblock/items. */
	public void loadItems(JsonObject json) {
		for (JsonElement element : json.getAsJsonArray("items")) {
			JsonObject item = element.getAsJsonObject();
			String id = Json.string(item, "id", "");
			String category = Json.string(item, "category", "").replace(' ', '_');
			if (id.isEmpty()) continue;
			names.put(id, stripColors(Json.string(item, "name", id)));
			boolean rift = Json.string(item, "origin", "").equals("RIFT");
			if (rift) riftIds.add(id);
			if (category.isEmpty()) continue;
			if (id.startsWith("TEST_")) continue;
			Stats stats = Json.stats(Json.object(item, "stats"));
			Json.stats(Json.object(item, "tiered_stats")).asMap().forEach((stat, amount) -> {
				if (stats.get(stat) == 0) stats.add(stat, amount);
			});
			// Starred items come from adding fragments and share their name with the normal version.
			String name = (id.startsWith("STARRED_") ? "Fragged " : "") + names.get(id);
			items.put(id, new ItemDef(id, name, category,
					Json.string(item, "tier", "COMMON"), stats, Requirement.parseAll(item), parseGemSlots(item),
					item.has("soulbound"), parseDungeon(item), parseStars(item),
					rift));
		}
	}

	public boolean isRift(String id) {
		return riftIds.contains(id);
	}

	/** The name of any item, including ones that aren't gear. */
	String itemName(String id) {
		return names.getOrDefault(id, prettyId(id));
	}

	private static ItemDef.Dungeon parseDungeon(JsonObject item) {
		boolean always = item.has("dungeon_item") && item.get("dungeon_item").getAsBoolean();
		JsonObject conversion = Json.object(item, "dungeon_item_conversion_cost");
		return new ItemDef.Dungeon(always, conversion.size() == 0 ? null : parseCost(List.of(conversion)));
	}

	private static List<ItemDef.Cost> parseStars(JsonObject item) {
		List<ItemDef.Cost> stars = new ArrayList<>();
		if (item.get("upgrade_costs") instanceof JsonArray levels) {
			for (JsonElement level : levels) {
				if (level instanceof JsonArray costs) stars.add(parseCost(costs));
			}
		}
		return stars;
	}

	private static ItemDef.Cost parseCost(Iterable<? extends JsonElement> costs) {
		double coins = 0;
		Map<String, Integer> needed = new HashMap<>();
		for (JsonElement element : costs) {
			JsonObject cost = element.getAsJsonObject();
			int amount = (int) Json.number(cost, "amount", 1);
			if (cost.has("essence_type")) needed.merge("ESSENCE_" + Json.string(cost, "essence_type", ""), amount, Integer::sum);
			else if (Json.string(cost, "type", "").equals("COINS")) coins += Json.number(cost, "coins", 0);
			else needed.merge(Json.string(cost, "item_id", "?"), amount, Integer::sum);
		}
		return new ItemDef.Cost(coins, needed);
	}

	private static List<ItemDef.GemSlot> parseGemSlots(JsonObject item) {
		List<ItemDef.GemSlot> slots = new ArrayList<>();
		if (!item.has("gemstone_slots") || !item.get("gemstone_slots").isJsonArray()) return slots;
		for (JsonElement element : item.getAsJsonArray("gemstone_slots")) {
			JsonObject slot = element.getAsJsonObject();
			ItemDef.Cost cost = parseCost(slot.get("costs") instanceof JsonArray costs ? costs : List.of());
			slots.add(new ItemDef.GemSlot(Json.string(slot, "slot_type", ""), cost.coins(), cost.items()));
		}
		return slots;
	}

	/** reforges.json and reforgestones.json from the NotEnoughUpdates data repository. */
	public void loadReforges(JsonObject json) {
		for (var entry : json.entrySet()) {
			if (!entry.getValue().isJsonObject()) continue;
			JsonObject source = entry.getValue().getAsJsonObject();
			String name = Json.string(source, "reforgeName", entry.getKey());
			String stone = Json.string(source, "internalName", "");

			Set<String> categories = new HashSet<>();
			Set<String> ids = new HashSet<>();
			JsonElement types = source.get("itemTypes");
			if (types != null && types.isJsonPrimitive()) {
				for (String type : types.getAsString().split("/")) {
					categories.addAll(REFORGE_TYPES.getOrDefault(type, Set.of(type)));
				}
			} else if (types != null && types.isJsonObject() && types.getAsJsonObject().get("internalName") instanceof JsonArray list) {
				list.forEach(id -> {
					ids.add(id.getAsString());
					// This list says SILVER_FROGGLES where Hypixel says FROGGLES_SILVER.
					ids.add(id.getAsString().replaceFirst("^(SILVER|GOLD|DIAMOND)(?:EN)?_(FROGGLES)$", "$2_$1"));
				});
			}

			Map<String, Stats> stats = new HashMap<>();
			for (var tier : Json.object(source, "reforgeStats").entrySet()) {
				if (tier.getValue().isJsonObject()) stats.put(tier.getKey(), Json.stats(tier.getValue().getAsJsonObject()));
			}
			Map<String, Double> costs = new HashMap<>();
			for (var tier : Json.object(source, "reforgeCosts").entrySet()) {
				costs.put(tier.getKey(), Json.number(tier.getValue(), 0));
			}

			Reforge reforge = new Reforge(name, stone, categories, ids, stats, costs);
			reforgesByKey.put(reforgeKey(name), reforge);
			String nbtName = Json.string(source, "nbtModifier", "");
			if (!nbtName.isEmpty()) reforgesByKey.put(reforgeKey(nbtName), reforge);
			if (!stone.isEmpty()) stones.add(reforge);
		}
	}

	/** gemstones.json from the NotEnoughUpdates data repository. */
	public void loadGems(JsonObject json) {
		for (var gem : Json.object(json, "gemstoneTypes").entrySet()) {
			JsonObject source = gem.getValue().getAsJsonObject();
			String stat = Json.string(source, "statName", "");
			Map<String, Map<String, Stats>> qualities = new HashMap<>();
			for (var quality : Json.object(source, "stats").entrySet()) {
				Map<String, Stats> tiers = new HashMap<>();
				for (var tier : quality.getValue().getAsJsonObject().entrySet()) {
					tiers.put(tier.getKey(), new Stats().add(stat, Json.number(tier.getValue(), 0)));
				}
				qualities.put(quality.getKey(), tiers);
			}
			gems.put(gem.getKey(), qualities);
		}
	}

	/** petnums.json and pets.json from the NotEnoughUpdates data repository. */
	public void loadPets(JsonObject numbers, JsonObject levels) {
		petNumbers = numbers;
		petLevels = levels;
	}

	/** attribute_shards.json from the NotEnoughUpdates data repository. */
	public void loadShards(JsonObject json) {
		for (var rarity : Json.object(json, "attribute_levelling").entrySet()) {
			List<Integer> needed = new ArrayList<>();
			rarity.getValue().getAsJsonArray().forEach(count -> needed.add(count.getAsInt()));
			shardsPerLevel.put(rarity.getKey(), needed);
		}
		for (JsonElement element : json.getAsJsonArray("attributes")) {
			JsonObject shard = element.getAsJsonObject();
			shards.put(Json.string(shard, "abilityName", ""), new Shard(Json.string(shard, "bazaarName", ""),
					Json.string(shard, "displayName", ""), Json.string(shard, "rarity", "")));
		}
	}

	/** misc.json from the NotEnoughUpdates data repository. */
	public void loadAccessoryFamilies(JsonObject json) {
		for (var entry : Json.object(json, "talisman_upgrades").entrySet()) {
			List<String> better = new ArrayList<>();
			if (entry.getValue() instanceof JsonArray list) list.forEach(id -> better.add(id.getAsString()));
			betterAccessories.put(entry.getKey(), better);
		}
	}

	/** Shards needed to go from one attribute level to another. */
	int shardsNeeded(String rarity, int from, int to) {
		List<Integer> needed = shardsPerLevel.getOrDefault(rarity, List.of());
		return to > needed.size() ? Integer.MAX_VALUE : needed.subList(from, to).stream().mapToInt(Integer::intValue).sum();
	}

	Set<String> petTypes() {
		return petNumbers.keySet();
	}

	boolean hasPet(String type, String rarity) {
		return Json.object(petNumbers, type).has(rarity);
	}

	int maxPetLevel(String type) {
		return (int) Json.number(Json.object(Json.object(petLevels, "custom_pet_leveling"), type), "max_level", 100);
	}

	int petLevel(String type, String rarity, double exp) {
		JsonObject custom = Json.object(Json.object(petLevels, "custom_pet_leveling"), type);
		if (!petLevels.has("pet_levels")) return 1;
		int offset = (int) Json.number(Json.object(petLevels, "pet_rarity_offset"), rarity, 0);
		if (custom.has("rarity_offset")) offset = (int) Json.number(Json.object(custom, "rarity_offset"), rarity, 0);
		List<Double> steps = new ArrayList<>();
		JsonArray standard = petLevels.getAsJsonArray("pet_levels");
		for (int i = offset; i < standard.size() && steps.size() < 99; i++) steps.add(standard.get(i).getAsDouble());
		if (custom.get("pet_levels") instanceof JsonArray extra) extra.forEach(step -> steps.add(step.getAsDouble()));
		double left = exp * Json.number(custom, "xp_multiplier", 1);
		int level = 1;
		for (double step : steps) {
			if (left < step) break;
			left -= step;
			level++;
		}
		return Math.min(level, maxPetLevel(type));
	}

	/** What a pet gives for one skill. Levels are the player's own, since some pets scale with them. */
	Stats petStats(String type, String rarity, int level, String heldItem, SkillProfile skill, Map<String, Integer> levels) {
		JsonObject numbers = Json.object(Json.object(petNumbers, type), rarity);
		JsonObject low = Json.object(numbers, "1");
		JsonObject high = Json.object(numbers, "100");
		// Dragons hatch at level 100, so their numbers run from 101 to 200 instead.
		double progress = (level - (numbers.has("stats_levelling_curve") ? 101 : 1)) / 99.0;
		double part = Math.clamp(progress, 0, 1);

		Stats stats = new Stats();
		Stats lowStats = Json.stats(Json.object(low, "statNums"));
		Json.stats(Json.object(high, "statNums")).asMap().forEach((stat, max) ->
				stats.add(stat, lowStats.get(stat) + (max - lowStats.get(stat)) * part));

		for (PetItem item : petItems) {
			if (!item.id.equals(heldItem)) continue;
			Stats plain = stats.copy();
			item.percent.forEach((stat, percent) -> {
				if (stat.equals("*")) stats.add(plain, percent / 100);
				else stats.add(stat, plain.get(stat) * percent / 100);
			});
			item.flat.forEach(stats::add);
			item.perLevel.forEach((stat, amount) -> stats.add(stat, Math.floor(level * amount)));
		}
		for (PetEffect effect : petEffects.getOrDefault(type, List.of())) {
			if (!skill.isIn(effect.where)) continue;
			double amount = effect.value;
			if (effect.index >= 0) {
				double min = ability(low, effect.index);
				amount = min + (ability(high, effect.index) - min) * part;
			}
			if (!effect.scale.isEmpty()) {
				int sum = 0;
				for (String name : effect.scale.split("\\+")) sum += level(levels, name);
				amount *= sum;
			}
			amount *= effect.times;
			stats.add(effect.stat, effect.max > 0 ? Math.min(amount, effect.max) : amount);
		}
		return stats;
	}

	static int level(Map<String, Integer> levels, String name) {
		return levels.getOrDefault(name, ASSUMED_LEVELS.getOrDefault(name, 0));
	}

	/** Percent added to dungeon items at a Catacombs level. Each group of levels gives a bit more than the last. */
	static int catacombsBoost(int level) {
		int boost = 10;
		for (int i = 1; i <= Math.min(level, 50); i++) {
			boost += i <= 5 ? 4 : i <= 10 ? 5 : i <= 15 ? 6 : i <= 20 ? 7 : i <= 25 ? 8 : i <= 30 ? 9
					: i <= 35 ? 10 : i <= 40 ? 12 : i <= 45 ? 14 : i - 30;
		}
		return boost;
	}

	private static double ability(JsonObject numbers, int index) {
		return numbers.get("otherNums") instanceof JsonArray list && index < list.size() ? Json.number(list.get(index), 0) : 0;
	}

	/** Hypixel's /v2/skyblock/bazaar. */
	public void loadBazaar(JsonObject json) {
		Map<String, Double> prices = new HashMap<>();
		for (var product : Json.object(json, "products").entrySet()) {
			double price = Json.number(Json.object(product.getValue().getAsJsonObject(), "quick_status"), "buyPrice", 0);
			if (price > 0) prices.put(product.getKey(), price);
		}
		bazaar = prices;
	}

	/** Lowest Buy It Now prices, with pets as "SCATHA;4" for any level and "SCATHA;4+100" for maximum level. */
	public void loadAuctions(JsonObject json) {
		Map<String, Double> prices = new HashMap<>();
		for (var entry : json.entrySet()) {
			double price = Json.number(entry.getValue(), 0);
			if (price > 0) prices.put(entry.getKey(), price);
		}
		auctions = prices;
	}

	/** Coins to buy one, or NaN if nobody is selling it. */
	public double price(String id) {
		Double price = bazaar.get(id);
		if (price == null) price = auctions.get(id);
		return price == null ? Double.NaN : price;
	}

	/** Coins to pay a whole cost, or NaN if part of it isn't for sale. */
	double price(ItemDef.Cost cost) {
		double total = cost.coins();
		for (var need : cost.items().entrySet()) total += price(need.getKey()) * need.getValue();
		return total;
	}

	public boolean hasPrices() {
		return !bazaar.isEmpty() || !auctions.isEmpty();
	}

	Reforge reforge(String modifier) {
		if (modifier.isEmpty()) return null;
		String key = reforgeKey(modifier);
		Reforge found = reforgesByKey.get(key);
		// Some basic reforges are saved as "odd_sword" or "rich_bow".
		if (found == null) found = reforgesByKey.get(key.replaceFirst("_(sword|bow)$", ""));
		return found;
	}

	Stats gemStats(String gem, String quality, String rarity) {
		Map<String, Stats> tiers = gems.getOrDefault(gem, Map.of()).getOrDefault(quality, Map.of());
		return atRarity(tiers, rarity);
	}

	/** Falls back to the highest listed rarity, since some lists stop at Mythic. */
	static Stats atRarity(Map<String, Stats> tiers, String rarity) {
		for (int i = Math.max(0, RARITIES.indexOf(rarity)); i >= 0; i--) {
			Stats stats = tiers.get(RARITIES.get(i));
			if (stats != null) return stats;
		}
		return new Stats();
	}

	List<String> gemsFor(String slotType) {
		if (slotType.equals("UNIVERSAL")) return List.copyOf(gems.keySet());
		return GEM_SLOTS.getOrDefault(slotType, List.of(slotType));
	}

	static String raise(String rarity) {
		int index = RARITIES.indexOf(rarity);
		return index < 0 || index == RARITIES.size() - 1 ? rarity : RARITIES.get(index + 1);
	}

	static String reforgeKey(String name) {
		return name.toLowerCase(Locale.ROOT).replace("'", "").replace('-', '_').replace(' ', '_');
	}

	static String stripColors(String text) {
		return text.replaceAll("(?i)[§%][0-9a-fk-or]", "").trim();
	}

	static String prettyId(String id) {
		return String.join(" ", Arrays.stream(id.split("_")).map(Requirement::pretty).toList());
	}
}
