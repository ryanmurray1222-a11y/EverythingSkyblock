package dev.skyupgrade.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Finds the best setup from the items a player owns, then ranks what to improve next. */
public final class Advisor {
	public enum Sort { VALUE, GAIN, PRICE }

	public record Result(Map<String, OwnedItem> setup, OwnedItem pet, String using, List<Upgrade> upgrades,
			List<Slayer.Estimate> estimates, int tier) {
	}

	/** Gains smaller than this are noise. */
	private static final double MIN_GAIN = 0.002;
	/** Accessories and attributes are small but add up. */
	private static final double MIN_PASSIVE_GAIN = 0.0005;
	/** Hide replacements that give less than this share of the best one for the same slot. They are starter gear. */
	private static final double MIN_SHARE_OF_BEST = 0.3;
	private static final int MAX_HOT_POTATO_BOOKS = 10;
	private static final int MAX_DUNGEON_STARS = 5;
	/** The stats that dungeons raise on dungeon items. */
	private static final Set<String> DUNGEON_STATS = Set.of("DAMAGE", "HEALTH", "DEFENSE", "STRENGTH", "CRITICAL_DAMAGE", "INTELLIGENCE");
	private static final String TOOL = "Tool";
	private static final Set<String> TOOL_CATEGORIES = Set.of("SWORD", "LONGSWORD", "BOW", "WAND", "DRILL", "PICKAXE",
			"GAUNTLET", "AXE", "HOE", "FARMING_TOOL", "FISHING_ROD", "FISHING_WEAPON");
	private static final String SLOT = "slot:";

	private final GameData data;
	private final SkillProfile skill;
	private Player player = new Player(List.of(), Map.of());
	private OwnedItem pet;
	/** The slayer tier to score, or 0 to pick one. */
	private int tier;
	/** The most Combat Wisdom any owned pet gives. Slayers use that pet until the boss spawns. */
	private double spawnWisdom;
	private OwnedItem spawnPet;
	/** The best owned accessory of each family. */
	private List<OwnedItem> accessories = List.of();
	/** Stats that don't depend on the chosen gear: accessories and attributes. */
	private Stats passive = new Stats();
	/** Display name of each gear slot, and the item categories that go in it. */
	private final Map<String, Set<String>> slots = new LinkedHashMap<>();

	public Advisor(GameData data, SkillProfile skill) {
		this.data = data;
		this.skill = skill;
		if (!skill.tools.isEmpty()) slots.put(TOOL, Set.copyOf(skill.tools));
		slots.put("Helmet", Set.of("HELMET"));
		slots.put("Chestplate", Set.of("CHESTPLATE"));
		slots.put("Leggings", Set.of("LEGGINGS"));
		slots.put("Boots", Set.of("BOOTS"));
		slots.put("Necklace", Set.of("NECKLACE"));
		slots.put("Cloak", Set.of("CLOAK"));
		slots.put("Belt", Set.of("BELT"));
		slots.put("Gloves", Set.of("GLOVES", "BRACELET"));
	}

	/** Scores one slayer tier, or 0 for the one that suits the player best. */
	public Advisor tier(int tier) {
		this.tier = tier;
		return this;
	}

	public Result advise(Collection<OwnedItem> owned, Map<String, Integer> levels, Sort sort, double budget, boolean showLocked) {
		return advise(new Player(owned, levels), sort, budget, showLocked, null);
	}

	/** @param only the one kind of upgrade to show, or null for all */
	public Result advise(Player player, Sort sort, double budget, boolean showLocked, Upgrade.Kind only) {
		Collection<OwnedItem> owned = player.items;
		Map<String, Integer> levels = player.levels;
		this.player = player;
		pet = null;
		accessories = bestAccessories();
		passive = skill.rift ? new Stats() : accessoryStats(accessories).add(attributeStats()).add(levelStats());
		findSpawnPet();
		if (skill.slayer != null) skill.tier = tier > 0 ? Math.min(tier, skill.slayer.tiers.size()) : skill.slayer.highestTier(levels);
		Map<String, OwnedItem> setup = bestSetup(owned);
		if (skill.slayer != null && tier == 0) {
			int best = skill.bestTier(total(setup), levels);
			if (best != skill.tier) {
				skill.tier = best;
				setup = bestSetup(owned);
			}
		}
		Stats total = total(setup);
		List<Upgrade> found = new ArrayList<>();

		for (var slot : slots.entrySet()) {
			OwnedItem current = setup.get(slot.getKey());
			if (!slot.getKey().equals(TOOL) || skill.toolSwap) findReplacements(slot.getKey(), slot.getValue(), setup, total, found);
			if (current != null && (!slot.getKey().equals(TOOL) || skill.toolSwap)) findImprovements(current, total, found);
		}
		findSets(owned, setup, total, found);
		if (!skill.toolSwap) {
			// Each tool has its own job, so suggest improvements for every one of them.
			for (OwnedItem tool : candidates(owned, slots.get(TOOL))) {
				Map<String, OwnedItem> withTool = new HashMap<>(setup);
				withTool.put(TOOL, tool);
				findImprovements(tool, total(withTool), found);
			}
		}

		if (!skill.rift) {
			if (player.petsRead) findPets(total, found);
			if (player.accessoriesRead) findAccessories(total, found);
			if (!player.attributes.isEmpty()) findAttributes(total, found);
		}

		found.removeIf(upgrade -> only != null && upgrade.kind() != only);
		found.removeIf(upgrade -> upgrade.hasPrice() && upgrade.cost() > budget
				|| !upgrade.hasPrice() && budget < Double.MAX_VALUE
				|| !showLocked && upgrade.requirements().stream().anyMatch(r -> r.check(levels) == Requirement.State.NOT_MET));
		Map<String, Double> best = new HashMap<>();
		found.forEach(upgrade -> best.merge(upgrade.group(), upgrade.gain(), Math::max));
		found.removeIf(upgrade -> upgrade.group().startsWith(SLOT) && upgrade.gain() < best.get(upgrade.group()) * MIN_SHARE_OF_BEST);
		found.sort(order(sort));

		// Two identical gem slots on one item would give two identical rows.
		Set<String> rows = new HashSet<>();
		found.removeIf(upgrade -> !rows.add(upgrade.title() + upgrade.detail()));
		Map<String, Integer> shown = new HashMap<>();
		found.removeIf(upgrade -> {
			// Leave room for the strongest one, even if cheaper ones are better value.
			boolean strongest = best.remove(upgrade.group(), upgrade.gain());
			boolean waiting = upgrade.groupLimit() > 1 && best.containsKey(upgrade.group());
			int count = shown.getOrDefault(upgrade.group(), 0);
			if (!strongest && waiting && count >= upgrade.groupLimit() - 1 || count >= upgrade.groupLimit()) return true;
			shown.put(upgrade.group(), count + 1);
			return false;
		});
		// Dozens of accessories and attributes can each help a little, so show the best of them.
		for (Upgrade.Kind kind : List.of(Upgrade.Kind.ACCESSORY, Upgrade.Kind.ATTRIBUTE)) {
			int[] count = {0};
			found.removeIf(upgrade -> upgrade.kind() == kind && ++count[0] > (only == null ? 12 : 60));
		}
		List<Slayer.Estimate> estimates = new ArrayList<>();
		if (skill.slayer != null) {
			for (int i = 1; i <= skill.slayer.tiers.size(); i++) estimates.add(skill.estimate(total, i));
		}
		return new Result(setup, pet, using(setup), found, estimates, skill.tier);
	}

	/** The gear and pet the gains are measured against, so the player can see what was picked. */
	private String using(Map<String, OwnedItem> setup) {
		List<String> names = new ArrayList<>();
		if (pet != null) names.add(petName(pet.pet.type, petRarity(pet)));
		if (spawnPet != null && spawnPet != pet) names.add(petName(spawnPet.pet.type, petRarity(spawnPet)) + " to spawn");
		setup.values().forEach(item -> names.add(data.items.get(item.id).name()));
		return String.join(", ", names);
	}

	/** Whether an item is something you wear or use, rather than a material or collectible. */
	public static boolean isGear(ItemDef item) {
		return item != null && (GameData.ARMOR.contains(item.category()) || GameData.EQUIPMENT.contains(item.category())
				|| TOOL_CATEGORIES.contains(item.category()));
	}

	private static Comparator<Upgrade> order(Sort sort) {
		Comparator<Upgrade> byGain = Comparator.comparingDouble(Upgrade::gain).reversed();
		if (sort == Sort.GAIN) return byGain;
		// Anything without a price goes last, since its value can't be compared.
		Comparator<Upgrade> priced = Comparator.comparing(upgrade -> !upgrade.hasPrice());
		return priced.thenComparing(switch (sort) {
			case PRICE -> Comparator.comparingDouble(upgrade -> upgrade.hasPrice() ? upgrade.cost() : 0);
			default -> Comparator.comparingDouble(Upgrade::value).reversed();
		}).thenComparing(byGain);
	}

	/** Picks the best owned item for each slot. Repeats because stats multiply, so slots affect each other. */
	Map<String, OwnedItem> bestSetup(Collection<OwnedItem> owned) {
		Map<String, OwnedItem> setup = new LinkedHashMap<>();
		for (int pass = 0; pass < 3; pass++) {
			choosePet(setup);
			for (var slot : slots.entrySet()) {
				OwnedItem previous = setup.remove(slot.getKey());
				Stats rest = total(setup);
				OwnedItem best = null;
				double bestScore = skill.score(rest.copy());
				for (OwnedItem item : candidates(owned, slot.getValue())) {
					setup.put(slot.getKey(), item);
					double score = skill.score(total(setup));
					if (score > bestScore) {
						best = item;
						bestScore = score;
					}
				}
				if (best == null) best = previous;
				setup.remove(slot.getKey());
				if (best != null) setup.put(slot.getKey(), best);
			}
		}
		// Set bonuses need several pieces at once, so picking one slot at a time can miss them.
		for (GameData.ArmorSet set : data.sets) {
			Map<String, OwnedItem> withSet = new LinkedHashMap<>(setup);
			for (OwnedItem item : owned) {
				if (set.ids.contains(item.id)) withSet.put(slotOf(data.items.get(item.id)), item);
			}
			withSet.remove("");
			if (skill.score(total(withSet)) > skill.score(total(setup))) setup = withSet;
		}
		choosePet(setup);
		return setup;
	}

	private List<OwnedItem> candidates(Collection<OwnedItem> owned, Set<String> categories) {
		List<OwnedItem> out = new ArrayList<>();
		for (OwnedItem item : owned) {
			ItemDef def = data.items.get(item.id);
			if (def != null && categories.contains(def.category()) && allowed(def)) out.add(item);
		}
		return out;
	}

	/** Tools have to suit the skill. Everything else can always be worn. */
	private boolean allowed(ItemDef item) {
		return item.rift() == skill.rift && (!skill.tools.contains(item.category()) || skill.allowsTool(item.id()));
	}

	private String slotOf(ItemDef item) {
		if (item == null) return "";
		return slots.entrySet().stream().filter(slot -> slot.getValue().contains(item.category())).map(Map.Entry::getKey).findFirst().orElse("");
	}

	private Stats total(Map<String, OwnedItem> setup) {
		Stats total = passive.copy().add(activePet(petStats(pet)));
		setup.values().forEach(item -> total.add(effective(item)));
		return total.add(setBonuses(setup.values().stream().map(item -> item.id).toList()));
	}

	private Stats setBonuses(Collection<String> wornIds) {
		Stats stats = new Stats();
		for (GameData.ArmorSet set : data.sets) {
			if (!set.skills.isEmpty() && !set.skills.contains(skill.id)) continue;
			int worn = (int) wornIds.stream().filter(set.ids::contains).count();
			set.pieces.entrySet().stream().filter(bonus -> bonus.getKey() <= worn)
					.max(Map.Entry.comparingByKey()).ifPresent(bonus -> stats.add(of(bonus.getValue())));
		}
		return stats;
	}

	/** How set bonuses change when the items in some slots are swapped. */
	private Stats setBonusChange(Map<String, OwnedItem> setup, Map<String, String> newIds) {
		Map<String, String> ids = new HashMap<>();
		setup.forEach((slot, item) -> ids.put(slot, item.id));
		Stats before = setBonuses(ids.values());
		ids.putAll(newIds);
		return setBonuses(ids.values()).minus(before);
	}

	private double gain(Stats total, Stats change) {
		return skill.score(total.copy().add(change)) / skill.score(total) - 1;
	}

	// ---- Replacing an item ----

	private void findReplacements(String slot, Set<String> categories, Map<String, OwnedItem> setup, Stats total, List<Upgrade> found) {
		OwnedItem current = setup.get(slot);
		ItemDef currentDef = current == null ? null : data.items.get(current.id);
		GameData.Reforge reforge = current == null ? null : data.reforge(current.reforge);
		int stars = current == null ? 0 : current.knownStars();
		Stats currentStats = currentDef == null ? new Stats() : plain(currentDef, reforge, stars, isDungeonItem(current, currentDef));

		for (ItemDef item : data.items.values()) {
			if (!categories.contains(item.category()) || item.tier().equals("UNOBTAINABLE") || !allowed(item)) continue;
			if (current != null && item.id().equals(current.id)) continue;
			if (slot.equals(TOOL) && skill.breakingPower && currentDef != null
					&& item.stats().get("BREAKING_POWER") < currentDef.stats().get("BREAKING_POWER")) continue;

			double price = priceForSkill(item);
			// No price usually means an unreleased or admin item. Soulbound gear is real, but has to be earned.
			if (Double.isNaN(price) && !item.soulbound() && !skill.rift) continue;

			// Compare like with like: both items with the same reforge and no other extras.
			Stats setChange = setBonusChange(setup, Map.of(slot, item.id()));
			// The item itself has to help. Otherwise any piece of a higher rarity wins, because reforges scale with it.
			if (gain(total, baseStats(item).add(setChange)) < 1e-9) continue;
			Stats change = plain(item, reforge, stars, item.dungeon().possible()).minus(currentStats).add(setChange);
			double gain = gain(total, change);
			if (gain < MIN_GAIN) continue;
			String detail = current == null ? "No " + slot.toLowerCase(Locale.ROOT) + " for this skill found yet. Own one? Open the menu it's in"
					: "Replaces " + currentDef.name() + ", if you redo its " + (stars > 0 ? "stars, " : "") + "reforge, enchants and gems";
			if (item.id().equals(EMERALD_BLADE)) detail = bankNote() + detail;
			found.add(new Upgrade(Upgrade.Kind.GEAR, SLOT + slot + (Double.isNaN(price) ? ":earned" : ""), Double.isNaN(price) ? 1 : 3,
					item.name(), detail, gain, price, change, item.requirements(), item.id()));
		}
	}

	/** An item with only a reforge and stars, which is the fair way to compare two of them. */
	private Stats plain(ItemDef item, GameData.Reforge reforge, int stars, boolean dungeonItem) {
		Stats extra = new Stats();
		boolean reforged = reforge != null && reforge.fits(item);
		if (reforged) extra.add(reforgeStats(reforge, item.tier()));
		Stats stats = withStars(item, extra, stars, dungeonItem);
		return reforged ? stats.add(reforgeAbility(reforge)) : stats;
	}

	/** What it costs to buy an item and make it work here. Some items have to be converted for dungeons first. */
	private double priceForSkill(ItemDef item) {
		ItemDef.Dungeon dungeon = item.dungeon();
		double convert = skill.inDungeon() && !dungeon.always() && dungeon.conversion() != null ? data.price(dungeon.conversion()) : 0;
		return data.price(item.id()) + convert;
	}

	// ---- Stars ----

	private static boolean isDungeonItem(OwnedItem item, ItemDef def) {
		return def.dungeon().always() || item.dungeonized;
	}

	/** How much dungeons multiply an item's stats. Stars and the Catacombs level add together. */
	private double dungeonMultiplier(int stars, boolean dungeonItem) {
		if (!skill.inDungeon() || !dungeonItem) return 1;
		int normal = Math.min(stars, MAX_DUNGEON_STARS);
		int master = Math.min(stars - normal, MAX_DUNGEON_STARS);
		return 1 + (GameData.catacombsBoost(GameData.level(player.levels, "CATACOMBS")) + 10 * normal + 5 * master) / 100.0;
	}

	/** An item's own stats and its extras, raised by its stars. */
	private Stats withStars(ItemDef item, Stats extra, int stars, boolean dungeonItem) {
		Stats base = item.stats().copy().add(bonusStats(item, true));
		double multiplier = dungeonMultiplier(stars, dungeonItem);
		Stats out;
		if (multiplier == 1) {
			// Dungeon items have at most 5 stars that work outside. Others go as high as the item allows.
			int most = item.dungeon().possible() ? MAX_DUNGEON_STARS : item.stars().size();
			out = base.copy().add(base, 0.02 * Math.min(stars, most)).add(extra);
		} else {
			out = inDungeon(base.copy().add(extra), multiplier);
		}
		return out.add(bonusStats(item, false));
	}

	private static Stats inDungeon(Stats stats, double multiplier) {
		if (multiplier == 1) return stats;
		Stats out = new Stats();
		stats.asMap().forEach((stat, amount) -> out.add(stat, DUNGEON_STATS.contains(stat) ? amount * multiplier : amount));
		return out;
	}

	private void findStars(OwnedItem item, ItemDef def, Stats total, String on, String group, List<Upgrade> found) {
		// Gear saved by an older version doesn't say whether it has 5 stars or 10.
		if (item.stars == null) return;
		Stats before = effective(item);
		double cost = 0;
		for (int next = item.stars + 1; next <= def.stars().size(); next++) {
			cost += data.price(def.stars().get(next - 1));
			OwnedItem starred = item.copy();
			starred.stars = next;
			add(found, total, group + "stars", 2, "Stars: " + item.stars + " to " + next, on, effective(starred).minus(before), cost, List.of(), "");
		}
	}

	/** Suggests whole armor sets whose bonus only starts at several pieces. */
	private void findSets(Collection<OwnedItem> owned, Map<String, OwnedItem> setup, Stats total, List<Upgrade> found) {
		for (GameData.ArmorSet set : data.sets) {
			if (!set.skills.isEmpty() && !set.skills.contains(skill.id)) continue;
			if (setup.values().stream().filter(item -> set.ids.contains(item.id)).count() == set.ids.size()) continue;
			Map<String, String> newIds = new HashMap<>();
			Stats change = new Stats();
			double cost = 0;
			boolean available = true;
			List<Requirement> requirements = new ArrayList<>();
			for (String id : set.ids) {
				ItemDef piece = data.items.get(id);
				String slot = slotOf(piece);
				if (slot.isEmpty()) {
					available = false;
					break;
				}
				OwnedItem current = setup.get(slot);
				ItemDef currentDef = current == null ? null : data.items.get(current.id);
				GameData.Reforge reforge = current == null ? null : data.reforge(current.reforge);
				int stars = current == null ? 0 : current.knownStars();
				change.add(plain(piece, reforge, stars, piece.dungeon().possible()));
				if (currentDef != null) change.add(plain(currentDef, reforge, stars, isDungeonItem(current, currentDef)), -1);
				newIds.put(slot, id);
				if (owned.stream().anyMatch(item -> item.id.equals(id))) continue;
				double price = priceForSkill(piece);
				if (Double.isNaN(price) && !piece.soulbound()) available = false;
				cost += price;
				for (Requirement requirement : piece.requirements()) {
					if (!requirements.contains(requirement)) requirements.add(requirement);
				}
			}
			if (!available) continue;
			change.add(setBonusChange(setup, newIds));
			double gain = gain(total, change);
			if (gain >= MIN_GAIN) {
				found.add(new Upgrade(Upgrade.Kind.GEAR, "sets", 2, set.name + " set (" + set.ids.size() + " pieces)",
						"With its set bonus, if you redo stars, reforges, enchants and gems", gain, cost, change, requirements,
						set.ids.stream().filter(id -> owned.stream().noneMatch(item -> item.id.equals(id))).findFirst().orElse("")));
			}
		}
	}

	/** An item's own stats, plus any it only gives for this skill. */
	private Stats baseStats(ItemDef item) {
		return item.stats().copy().add(bonusStats(item, true)).add(bonusStats(item, false));
	}

	private Stats bonusStats(ItemDef item, boolean own) {
		Stats stats = new Stats();
		for (GameData.Bonus bonus : data.bonuses) {
			if (bonus.own != own || !bonus.ids.contains(item.id()) || !bonus.worksFor(skill)) continue;
			stats.add(of(bonus.stats)).add(of(bonus.perCatacombsLevel), GameData.level(player.levels, "CATACOMBS"));
		}
		if (!own && item.id().equals(EMERALD_BLADE)) stats.add("DAMAGE", emeraldBlade(GameData.level(player.levels, "BANK")));
		return stats;
	}

	private static final String EMERALD_BLADE = "EMERALD_BLADE";

	/** Its damage grows with the fourth root of the coins in your bank, which count up to a billion. */
	static double emeraldBlade(int millions) {
		return 2.5 * Math.pow(Math.clamp(millions, 0, 1000) * 1e6, 0.25);
	}

	private Stats reforgeStats(GameData.Reforge reforge, String rarity) {
		Stats stats = new Stats();
		double multiplier = 1;
		for (GameData.ReforgeBonus bonus : data.reforgeBonuses) {
			if (appliesTo(bonus, reforge)) multiplier *= bonus.multiplier;
		}
		return stats.add(GameData.atRarity(reforge.stats(), rarity), multiplier);
	}

	private boolean appliesTo(GameData.ReforgeBonus bonus, GameData.Reforge reforge) {
		return bonus.reforge.equals(GameData.reforgeKey(reforge.name())) && (bonus.skills.isEmpty() || bonus.skills.contains(skill.id));
	}

	/** What a reforge does beyond its stats, such as Ancient's Crit Damage for each Catacombs level. */
	private Stats reforgeAbility(GameData.Reforge reforge) {
		Stats stats = new Stats();
		for (GameData.ReforgeBonus bonus : data.reforgeBonuses) {
			if (!appliesTo(bonus, reforge)) continue;
			stats.add(of(bonus.stats)).add(of(bonus.perCatacombsLevel), GameData.level(player.levels, "CATACOMBS"));
		}
		return stats;
	}

	// ---- Improving an item ----

	private void findImprovements(OwnedItem item, Stats total, List<Upgrade> found) {
		ItemDef def = data.items.get(item.id);
		if (skill.rift) return;
		String rarity = rarity(item, def);
		String on = "On your " + def.name();
		String group = item.key() + ":";
		// Everything on a dungeon item is worth more in dungeons, except enchants.
		double multiplier = dungeonMultiplier(item.knownStars(), isDungeonItem(item, def));

		GameData.Reforge current = data.reforge(item.reforge);
		// A reforge the mod doesn't recognise can't be compared fairly, so leave it alone.
		if (item.reforge.isEmpty() || current != null) {
			Stats before = current == null ? new Stats() : inDungeon(reforgeStats(current, rarity), multiplier).copy().add(reforgeAbility(current));
			for (GameData.Reforge reforge : data.stones) {
				if (reforge == current || !reforge.fits(def)) continue;
				Stats change = inDungeon(reforgeStats(reforge, rarity), multiplier).copy().add(reforgeAbility(reforge)).minus(before);
				// Hitting faster for less only pays off on one mob that lasts, and only with perfect clicking.
				if (GameData.WEAPONS.contains(def.category())
						&& skill.hitDamage(total.copy().add(change)) < skill.hitDamage(total) * (1 - 1e-9)) continue;
				ItemDef stone = data.items.get(reforge.stoneId());
				add(found, total, group + "reforge", 2, "Reforge: " + reforge.name(),
						on + ", using " + (stone == null ? GameData.prettyId(reforge.stoneId()) : stone.name()),
						change,
						data.price(reforge.stoneId()) + reforge.costs().getOrDefault(rarity, 0.0),
						stone == null ? List.of() : stone.requirements(), reforge.stoneId());
			}
		}

		for (GameData.Enchant enchant : data.enchants) {
			if (!enchant.types.contains(def.category())) continue;
			int level = Math.min(item.enchants.getOrDefault(enchant.id, 0), enchant.levels.size());
			// Only one ultimate enchant fits on an item, so don't suggest throwing away another.
			if (enchant.id.startsWith("ultimate_") && level == 0
					&& item.enchants.keySet().stream().anyMatch(other -> other.startsWith("ultimate_"))) continue;
			Stats before = enchantStats(enchant, level);
			for (int next = level + 1; next <= enchant.levels.size(); next++) {
				add(found, total, group + enchant.id, 1, "Enchant: " + enchant.name + " " + next, on,
						enchantStats(enchant, next).minus(before),
						data.price("ENCHANTMENT_" + enchant.id.toUpperCase(Locale.ROOT) + "_" + next), List.of(),
						"ENCHANTMENT_" + enchant.id.toUpperCase(Locale.ROOT) + "_" + next);
			}
		}

		for (GameData.Part part : data.parts) {
			if (!part.types.contains(def.category()) || part.id.equals(item.parts.get(part.slot))) continue;
			// A part with an effect the mod can't measure, such as a Trophy Line, shouldn't be swapped out.
			if (item.parts.containsKey(part.slot) && partStats(item, part.slot).asMap().isEmpty()) continue;
			List<Requirement> needs = part.requires.entrySet().stream().map(e -> Requirement.level(e.getKey(), e.getValue())).toList();
			add(found, total, group + part.slot, 2, "Part: " + part.name, on,
					of(part.stats).minus(partStats(item, part.slot)), data.price(part.id), needs, part.id);
		}

		findStars(item, def, total, on, group, found);
		findGems(item, def, rarity, multiplier, total, on, group, found);

		if (!item.recombobulated && GameData.RARITIES.contains(def.tier())) {
			Stats raised = rarityStats(item, def, GameData.raise(rarity));
			add(found, total, group + "recomb", 1, "Recombobulate", on, inDungeon(raised.minus(rarityStats(item, def, rarity)), multiplier),
					data.price("RECOMBOBULATOR_3000"), List.of(), "RECOMBOBULATOR_3000");
		}

		int books = MAX_HOT_POTATO_BOOKS - item.hotPotatoBooks;
		if (books > 0) {
			add(found, total, group + "potato", 1, books + "x Hot Potato Book", on,
					inDungeon(hotPotato(def, books), multiplier), data.price("HOT_POTATO_BOOK") * books, List.of(), "HOT_POTATO_BOOK");
		}
	}

	private void findGems(OwnedItem item, ItemDef def, String rarity, double multiplier, Stats total, String on, String group, List<Upgrade> found) {
		Map<String, Integer> seen = new HashMap<>();
		for (ItemDef.GemSlot slot : def.gemSlots()) {
			String key = slot.type() + "_" + (seen.merge(slot.type(), 1, Integer::sum) - 1);
			String filled = item.gems.get(key);
			Stats before = gemStats(filled, rarity);
			// A gem that does nothing for this skill is there for another one, so leave it in.
			if (filled != null && Math.abs(gain(total, new Stats().minus(before))) < 1e-9) continue;

			double unlock = 0;
			boolean locked = filled == null && !slot.free() && !item.unlockedGemSlots.contains(key);
			if (locked) {
				unlock = slot.coins();
				for (var need : slot.items().entrySet()) unlock += data.price(need.getKey()) * need.getValue();
			}
			for (String gem : data.gemsFor(slot.type())) {
				for (String quality : List.of("FINE", "FLAWLESS", "PERFECT")) {
					if ((quality + ":" + gem).equals(filled)) continue;
					add(found, total, group + "gem:" + key, 1,
							"Gem: " + Requirement.pretty(quality) + " " + Requirement.pretty(gem),
							on + (locked ? ", including the cost to unlock the slot" : filled == null ? "" : ", replacing " + gemName(filled)),
							inDungeon(data.gemStats(gem, quality, rarity).minus(before), multiplier),
							data.price(quality + "_" + gem + "_GEM") + unlock, List.of(), quality + "_" + gem + "_GEM");
				}
			}
		}
	}

	private void add(List<Upgrade> found, Stats total, String group, int limit, String title, String detail,
			Stats change, double cost, List<Requirement> requirements, String buy) {
		if (Double.isNaN(cost)) return;
		double gain = gain(total, change);
		if (gain >= MIN_GAIN) found.add(new Upgrade(Upgrade.Kind.GEAR, group, limit, title, detail, gain, cost, change, requirements, buy));
	}

	// ---- Pets ----

	private void choosePet(Map<String, OwnedItem> setup) {
		OwnedItem best = null;
		pet = null;
		if (skill.rift) return;
		double bestScore = skill.score(total(setup));
		for (OwnedItem item : player.items) {
			if (item.pet == null) continue;
			pet = item;
			double score = skill.score(total(setup));
			if (score > bestScore) {
				best = item;
				bestScore = score;
			}
		}
		pet = best;
	}

	private void findSpawnPet() {
		spawnPet = null;
		spawnWisdom = 0;
		if (skill.slayer == null || skill.rift) return;
		for (OwnedItem item : player.items) {
			if (item.pet == null) continue;
			double wisdom = petStats(item).get("COMBAT_WISDOM");
			if (wisdom <= Math.max(spawnWisdom, 5)) continue;
			spawnPet = item;
			spawnWisdom = wisdom;
		}
	}

	/** For slayers, Combat Wisdom comes from the best pet for spawning, and the rest from the pet for the boss. */
	private Stats activePet(Stats stats) {
		if (skill.slayer == null) return stats;
		double wisdom = stats.get("COMBAT_WISDOM");
		return stats.copy().add("COMBAT_WISDOM", Math.max(wisdom, spawnWisdom) - wisdom);
	}

	private Stats petStats(OwnedItem item) {
		return item == null ? new Stats() : petStats(item, petLevel(item), item.pet.heldItem);
	}

	private Stats petStats(OwnedItem item, int level, String heldItem) {
		return data.petStats(item.pet.type, petRarity(item), level, heldItem, skill, player.levels);
	}

	static String petRarity(OwnedItem item) {
		return item.pet.heldItem.startsWith("PET_ITEM_TIER_BOOST") ? GameData.raise(item.pet.rarity) : item.pet.rarity;
	}

	private int petLevel(OwnedItem item) {
		return data.petLevel(item.pet.type, item.pet.rarity, item.pet.exp);
	}

	private void findPets(Stats total, List<Upgrade> found) {
		Stats before = activePet(petStats(pet));
		List<Upgrade> ready = new ArrayList<>();
		List<Upgrade> needLeveling = new ArrayList<>();
		// A pet item can be moved to the new pet. A tier boost only helps pets that come in a higher rarity.
		String moved = pet == null || pet.pet.heldItem.startsWith("PET_ITEM_TIER_BOOST")
				|| data.petItems.stream().anyMatch(item -> item.id.equals(pet.pet.heldItem) && !item.only.isEmpty()) ? "" : pet.pet.heldItem;
		String current = pet == null ? "" : "level " + petLevel(pet) + " " + petName(pet.pet.type, petRarity(pet));
		for (String type : data.petTypes()) {
			int max = data.maxPetLevel(type);
			for (int rarity = 0; rarity < GameData.RARITIES.size(); rarity++) {
				String tier = GameData.RARITIES.get(rarity);
				if (!data.hasPet(type, tier)) continue;
				boolean owned = player.items.stream().anyMatch(item -> item.pet != null && item.pet.type.equals(type)
						&& GameData.RARITIES.indexOf(petRarity(item)) >= GameData.RARITIES.indexOf(tier));
				if (owned) continue;
				double leveled = data.price(type + ";" + rarity + "+" + max);
				double price = Double.isNaN(leveled) ? data.price(type + ";" + rarity) : leveled;
				if (Double.isNaN(price)) continue;
				Stats stats = activePet(data.petStats(type, tier, max, moved, skill, player.levels));
				Stats change = stats.minus(before);
				if (onlyForSpawning(change, total)) {
					// Too weak for the boss, but it may still fill the bar faster.
					Stats wisdom = new Stats().add("COMBAT_WISDOM", change.get("COMBAT_WISDOM"));
					addPet(found, total, "spawnpet", 2, "Spawning pet: Level " + max + " " + petName(type, tier),
							"Use it until the boss spawns, then swap" + (pet == null ? "" : " to your " + current)
									+ (Double.isNaN(leveled) ? ". Price is for level 1" : ""), wisdom, price);
					continue;
				}
				String detail = (type.equals("GOLDEN_DRAGON") ? bankNote() : "") + (pet == null ? "None of your pets help here" : "Replaces your " + current)
						+ (Double.isNaN(leveled) ? ". Price is for level 1, so you need to level it" : "");
				addPet(Double.isNaN(leveled) ? needLeveling : ready, total, SLOT + "Pet", 4, "Pet: Level " + max + " " + petName(type, tier), detail, change, price);
			}
		}
		// Higher rarities often add perks that don't matter here, so drop any pet that a cheaper one matches.
		for (List<Upgrade> pets : List.of(ready, needLeveling)) {
			pets.stream().filter(upgrade -> pets.stream().noneMatch(other -> other != upgrade
					&& other.cost() <= upgrade.cost() && other.gain() >= upgrade.gain() - 1e-9
					&& (other.cost() < upgrade.cost() || other.gain() > upgrade.gain() + 1e-9))).forEach(found::add);
		}
		if (pet == null) return;

		for (OwnedItem item : player.items) {
			if (item.pet == null) continue;
			int max = data.maxPetLevel(item.pet.type);
			if (petLevel(item) >= max) continue;
			Stats change = activePet(petStats(item, max, item.pet.heldItem)).minus(before);
			if (onlyForSpawning(change, total)) {
				addPet(found, total, "petlevel", 2, "Level up: " + petName(item.pet.type, petRarity(item)),
						"From level " + petLevel(item) + " to " + max + ", to use until the boss spawns",
						new Stats().add("COMBAT_WISDOM", change.get("COMBAT_WISDOM")), Double.NaN);
				continue;
			}
			addPet(found, total, "petlevel", 2, "Level up: " + petName(item.pet.type, petRarity(item)),
					"From level " + petLevel(item) + " to " + max + (item == pet ? "" : ", replacing your " + current),
					change, Double.NaN);
		}
		// Swapping out a tier boost would also lower the pet's rarity.
		if (pet.pet.heldItem.startsWith("PET_ITEM_TIER_BOOST")) return;
		for (GameData.PetItem petItem : data.petItems) {
			if (petItem.id.equals(pet.pet.heldItem) || !petItem.only.isEmpty() && !petItem.only.equals(pet.pet.type)) continue;
			double price = data.price(petItem.id);
			if (Double.isNaN(price)) continue;
			addPet(found, total, "petitem", 3, "Pet item: " + petItem.name,
					"On your " + current + (pet.pet.heldItem.isEmpty() ? "" : ", replacing " + petItemName(pet.pet.heldItem)),
					activePet(petStats(pet, petLevel(pet), petItem.id)).minus(before), price);
		}
	}

	/** The Golden Dragon gets stronger with the coins in your bank. */
	private String bankNote() {
		return player.levels.containsKey("BANK") ? "With your bank of " + player.levels.get("BANK") + "M. "
				: "Assumes a " + GameData.level(player.levels, "BANK") + "M bank, open yours to check. ";
	}

	/** Whether a pet is worse for the boss than the current one, so it is only worth using before the boss spawns. */
	private boolean onlyForSpawning(Stats change, Stats total) {
		if (skill.slayer == null) return false;
		Stats fight = change.copy().add("COMBAT_WISDOM", -change.get("COMBAT_WISDOM"));
		return gain(total, fight) < MIN_GAIN;
	}

	private void addPet(List<Upgrade> found, Stats total, String group, int limit, String title, String detail, Stats change, double cost) {
		double gain = gain(total, change);
		if (gain >= MIN_GAIN) found.add(new Upgrade(Upgrade.Kind.PET, group, limit, title, detail, gain, cost, change, List.of(),
				Double.isNaN(cost) ? "" : "name:" + title.replaceFirst("^[A-Za-z ]+: ", "").replaceFirst("^Level (\\d+) \\w+ ", detail.contains("Price is for level 1") ? "" : "[Lvl $1] ")));
	}

	private String petItemName(String id) {
		ItemDef item = data.items.get(id);
		return item == null ? GameData.prettyId(id) : item.name();
	}

	static String petName(String type, String rarity) {
		return Requirement.pretty(rarity) + " " + Requirement.pretty(type);
	}

	// ---- Accessories ----

	private List<OwnedItem> bestAccessories() {
		Map<String, OwnedItem> owned = new LinkedHashMap<>();
		for (OwnedItem item : player.items) {
			ItemDef def = data.items.get(item.id);
			if (def == null || def.rift() || !def.category().equals("ACCESSORY")) continue;
			if (!owned.containsKey(item.id) || item.recombobulated) owned.put(item.id, item);
		}
		return owned.values().stream().filter(item -> better(item.id).stream().noneMatch(owned::containsKey)).toList();
	}

	private List<String> better(String id) {
		return data.betterAccessories.getOrDefault(id, List.of());
	}

	private Stats accessoryStats(Collection<OwnedItem> worn) {
		Stats stats = new Stats();
		int power = 0;
		for (OwnedItem item : worn) {
			ItemDef def = data.items.get(item.id);
			stats.add(baseStats(def));
			power += accessoryPower(rarity(item, def));
		}
		return stats.add(powerStats(power));
	}

	private static int accessoryPower(String rarity) {
		return switch (rarity) {
			case "COMMON" -> 3;
			case "UNCOMMON" -> 5;
			case "RARE" -> 8;
			case "EPIC" -> 12;
			case "LEGENDARY" -> 16;
			case "MYTHIC" -> 22;
			default -> 0;
		};
	}

	/** Accessory Power has diminishing returns, following the game's own formula. */
	private Stats powerStats(int power) {
		double multiplier = 29.97 * Math.pow(Math.log(0.0019 * power + 1), 1.2);
		return new Stats().add(of(skill.power), multiplier);
	}

	private void findAccessories(Stats total, List<Upgrade> found) {
		Stats before = accessoryStats(accessories);
		Set<String> ownedIds = new HashSet<>();
		accessories.forEach(item -> ownedIds.add(item.id));
		for (ItemDef item : data.items.values()) {
			if (item.rift() || !item.category().equals("ACCESSORY") || ownedIds.contains(item.id())) continue;
			if (better(item.id()).stream().anyMatch(ownedIds::contains)) continue;
			double price = data.price(item.id());
			if (Double.isNaN(price) && !item.soulbound()) continue;

			OwnedItem bought = new OwnedItem();
			bought.id = item.id();
			List<OwnedItem> after = new ArrayList<>(accessories);
			OwnedItem replaced = accessories.stream().filter(owned -> better(owned.id).contains(item.id())).findFirst().orElse(null);
			after.remove(replaced);
			after.add(bought);
			Stats change = accessoryStats(after).minus(before);
			double gain = gain(total, change);
			if (gain < MIN_PASSIVE_GAIN) continue;
			// Every version of an accessory shares its best version, so only one of them is suggested.
			List<String> better = better(item.id());
			String family = better.isEmpty() ? item.id() : better.getLast();
			String detail = replaced == null ? "You don't have any version of this" : "Upgrades your " + data.items.get(replaced.id).name();
			found.add(new Upgrade(Upgrade.Kind.ACCESSORY, "accessory:" + family, 1, "Accessory: " + item.name(), detail,
					gain, price, change, item.requirements(), item.id()));
		}
	}

	// ---- Levels ----

	/** What skill levels give. Combat's own perk is +4% damage a level, up to 50, and +1% after that. */
	private Stats levelStats() {
		int combat = player.levels.getOrDefault("COMBAT", 0);
		return new Stats().add("LEVEL_DAMAGE_PERCENT", 4 * Math.min(combat, 50) + Math.max(0, combat - 50))
				.add("CRITICAL_CHANCE", 0.5 * combat);
	}

	// ---- Attributes ----

	private Stats attributeStats() {
		Stats stats = new Stats();
		for (GameData.Attribute attribute : data.attributes) {
			if (skill.isIn(attribute.where)) stats.add(of(attribute.stats), player.attributes.getOrDefault(attribute.name, 0));
		}
		return stats;
	}

	private void findAttributes(Stats total, List<Upgrade> found) {
		for (GameData.Attribute attribute : data.attributes) {
			GameData.Shard shard = data.shards.get(attribute.name);
			// Attributes on pages that haven't been opened are unknown, not missing.
			Integer level = player.attributes.get(attribute.name);
			if (shard == null || level == null || !skill.isIn(attribute.where)) continue;
			List<Requirement> needs = switch (shard.rarity()) {
				case "UNCOMMON" -> List.of(Requirement.level("HUNTING", 5));
				case "RARE" -> List.of(Requirement.level("HUNTING", 10));
				case "EPIC" -> List.of(Requirement.level("HUNTING", 15));
				case "LEGENDARY" -> List.of(Requirement.level("HUNTING", 20));
				default -> List.of();
			};
			for (int next = level + 1; next <= 10; next++) {
				int count = data.shardsNeeded(shard.rarity(), level, next);
				double price = data.price(shard.id()) * count;
				Stats change = new Stats().add(of(attribute.stats), next - level);
				double gain = gain(total, change);
				if (Double.isNaN(price) || gain < MIN_PASSIVE_GAIN) continue;
				found.add(new Upgrade(Upgrade.Kind.ATTRIBUTE, "attribute:" + attribute.name, 1, "Attribute: " + attribute.name + " " + next,
						"From level " + level + ", using " + count + " " + shard.name() + (count == 1 ? " shard" : " shards"),
						gain, price, change, needs, shard.id()));
			}
		}
	}

	// ---- What an owned item gives ----

	Stats effective(OwnedItem item) {
		ItemDef def = data.items.get(item.id);
		if (def == null) return new Stats();
		Stats extra = rarityStats(item, def, rarity(item, def)).add(hotPotato(def, item.hotPotatoBooks));
		Stats stats = withStars(def, extra, item.knownStars(), isDungeonItem(item, def));
		GameData.Reforge reforge = data.reforge(item.reforge);
		if (reforge != null) stats.add(reforgeAbility(reforge));
		for (GameData.Enchant enchant : data.enchants) {
			int level = Math.min(item.enchants.getOrDefault(enchant.id, 0), enchant.levels.size());
			stats.add(enchantStats(enchant, level));
		}
		for (String slot : item.parts.keySet()) stats.add(partStats(item, slot));
		return stats;
	}

	private static String rarity(OwnedItem item, ItemDef def) {
		return item.recombobulated ? GameData.raise(def.tier()) : def.tier();
	}

	/** The stats that depend on rarity: the reforge and the gems. */
	private Stats rarityStats(OwnedItem item, ItemDef def, String rarity) {
		Stats stats = new Stats();
		GameData.Reforge reforge = data.reforge(item.reforge);
		if (reforge != null) stats.add(reforgeStats(reforge, rarity));
		item.gems.values().forEach(gem -> stats.add(gemStats(gem, rarity)));
		return stats;
	}

	private Stats gemStats(String gem, String rarity) {
		if (gem == null) return new Stats();
		String[] split = gem.split(":", 2);
		return split.length == 2 ? data.gemStats(split[1], split[0], rarity) : new Stats();
	}

	/** Turns "FLAWLESS:TOPAZ" into "Flawless Topaz". */
	private static String gemName(String gem) {
		return Requirement.pretty(gem.replace(':', '_'));
	}

	private Stats partStats(OwnedItem item, String slot) {
		String id = item.parts.get(slot);
		for (GameData.Part part : data.parts) {
			if (part.id.equals(id)) return of(part.stats);
		}
		return new Stats();
	}

	private Stats enchantStats(GameData.Enchant enchant, int level) {
		return level <= 0 || !skill.isIn(enchant.where) ? new Stats() : of(enchant.levels.get(level - 1));
	}

	private static Stats hotPotato(ItemDef def, int books) {
		if (GameData.ARMOR.contains(def.category())) return new Stats().add("HEALTH", 4 * books).add("DEFENSE", 2 * books);
		if (Set.of("SWORD", "LONGSWORD", "BOW", "GAUNTLET", "FISHING_WEAPON").contains(def.category())) {
			return new Stats().add("STRENGTH", 2 * books).add("DAMAGE", 2 * books);
		}
		return new Stats();
	}

	private static Stats of(Map<String, Double> values) {
		Stats stats = new Stats();
		values.forEach(stats::add);
		return stats;
	}
}
