package dev.everythingsb.util;


import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;

public class Config {
    public enum PriceMode {
        INSTA_SELL("Insta sell"), SELL_OFFER("Sell offer"), NPC("NPC");
        public final String label;
        PriceMode(String label) { this.label = label; }
    }
    public void nextPriceMode() { priceMode = PriceMode.values()[(priceMode.ordinal() + 1) % 3]; save(); }

    public int x = 6, y = 40;
    public float scale = 1.0f;
    public boolean visible = true, showStats = true, showUpgrade = true;
    public PriceMode priceMode = PriceMode.INSTA_SELL;
    public int killsSinceRng = 0;
    public String petTarget = "";
    public static class HudPos {
        public int x, y;
        public float scale = 1;
        public HudPos() {}
        public HudPos(int x, int y) { this.x = x; this.y = y; }
    }
    public HudPos fishingHud = new HudPos(6, 40), foragingHud = new HudPos(160, 40), miningHud = new HudPos(314, 40), miningProfitHud = new HudPos(9999, 9999);
    /** Items clicked off a tracker, as "tracker:ITEM_ID". */
    public java.util.Set<String> hidden = new java.util.HashSet<>();
    public java.util.Set<String> owned = new java.util.HashSet<>(), ticked = new java.util.HashSet<>();
    public String upgradeSkill = "Mining";
    public HudPos slayerHud = new HudPos(6, 200), riftHud = new HudPos(160, 200);
    /** Menu name -> pages opened, and how many pages it has. Used by the Upgrades tab. */
    public java.util.Map<String, java.util.Set<Integer>> seenPages = new java.util.HashMap<>();
    public java.util.Map<String, Integer> pageCounts = new java.util.HashMap<>();
    public boolean newBagReset = false;
    /** Accessory bag click: 0 left, 2 middle, -1 off. */
    public int bagClick = 0;
    public boolean shortcuts = true, chroma = true, hideExplosions = false, searchScreen = true, hideOnWarp = true, backpackPreview = true;
    public boolean attributesToMax = false, accessoryByPrice = false, showContainerValue = true;
    public static class CorpseStat { public int count; public double loot, keys; }
    public java.util.Map<String, CorpseStat> corpseStats = new java.util.HashMap<>();
    /** Accessory ID -> rarity number, 0 common to 5 mythic. */
    public java.util.Map<String, Integer> accessoryRarity = new java.util.HashMap<>();

    /** What menus have shown about this profile, for the Upgrades tab. */
    public static class Progress {
        public java.util.Map<String, GearItem> gear = new java.util.HashMap<>();
        /** "HOTM" or "HOTF" -> perk name -> level. */
        public java.util.Map<String, java.util.Map<String, Perk>> trees = new java.util.HashMap<>();
        /** "WITHER:Forbidden Health" -> level, and how much of each essence you have. */
        public java.util.Map<String, Integer> essence = new java.util.HashMap<>(), essenceHave = new java.util.HashMap<>();
        public java.util.Map<String, Attribute> attributes = new java.util.HashMap<>();
        public java.util.Map<String, SlayerStat> slayers = new java.util.HashMap<>();
        /** Accessory names the bag shows as not owned. */
        public java.util.Set<String> missingAccessories = new java.util.HashSet<>();
        public int bagUsed, bagSize, hotmTier, hotfTier;
        /** "HOTM" or "HOTF" -> tokens not spent yet. */
        public java.util.Map<String, Integer> treeTokens = new java.util.HashMap<>();
    }
    public static class GearItem {
        public String id, name;
        public java.util.Map<String, Integer> enchants = new java.util.HashMap<>();
        public boolean recomb;
        public int potatoes, stars;
    }
    public static class Perk { public int level, max; public boolean locked; public String cost = ""; }
    public static class Attribute { public String shard; public int level, next, toMax; }
    public static class SlayerStat {
        public int started, spawns, kills, fails, hits;
        public long activeMs, spawnMs, killMs, damageMs;
        public double damage, hitDamage, cost, coins;
        /** Only your own hits, since 6.0.0. */
        public double ownDamage, ownHitDamage;
        public int ownHits;
        public long ownMs, bestMs;
        public java.util.Map<String, Long> items = new java.util.HashMap<>();
    }
    public Progress progress = new Progress();
    /** Inventory buttons: command for each of the 14 places, "" for none. null on means "on unless Skyblocker has its own". */
    public Boolean inventoryButtons = null;
    public java.util.List<String> buttons = new java.util.ArrayList<>(java.util.List.of("sbmenu", "equipment", "pets", "wardrobe", "loadout",
            "storage", "ec", "warp hub", "warp garden", "warp dungeon_hub", "warp forge", "ah", "bz", "craft"));
    public boolean slayerInDungeons = false, treeLevels = true, accessoryShowNew = false, accessoryHighest = false, forgeByItem = false;

    /** Everything that belongs to one SkyBlock profile. The profile you're on lives in the fields themselves. */
    public static class ProfileData {
        public java.util.Set<String> owned = new java.util.HashSet<>(), ownedPets = new java.util.HashSet<>(), ticked = new java.util.HashSet<>(),
                accessories = new java.util.HashSet<>(), enigmaSouls = new java.util.HashSet<>();
        public java.util.Map<String, java.util.Set<Integer>> seenPages = new java.util.HashMap<>();
        public java.util.Map<String, Integer> pageCounts = new java.util.HashMap<>(), accessoryRarity = new java.util.HashMap<>();
        public java.util.Map<String, CorpseStat> corpseStats = new java.util.HashMap<>();
        public Progress progress = new Progress();
    }
    public java.util.Map<String, ProfileData> profiles = new java.util.HashMap<>();
    /** "Fruit@player", or empty until the first one is seen. */
    public String profile = "";

    /** Swaps in another profile's saved data. What was saved before profiles existed goes to the first one seen. */
    public void useProfile(String name) {
        if (name.equals(profile)) return;
        if (!profile.isEmpty()) {
            ProfileData now = new ProfileData();
            now.owned = owned; now.ownedPets = ownedPets; now.ticked = ticked; now.accessories = accessories; now.enigmaSouls = enigmaSouls;
            now.seenPages = seenPages; now.pageCounts = pageCounts; now.accessoryRarity = accessoryRarity; now.corpseStats = corpseStats; now.progress = progress;
            profiles.put(profile, now);
            ProfileData next = profiles.remove(name);
            if (next == null) next = new ProfileData();
            owned = next.owned; ownedPets = next.ownedPets; ticked = next.ticked; accessories = next.accessories; enigmaSouls = next.enigmaSouls;
            seenPages = next.seenPages; pageCounts = next.pageCounts; accessoryRarity = next.accessoryRarity; corpseStats = next.corpseStats; progress = next.progress;
        }
        profile = name;
        save();
    }
    /** Tracker background, 0 (none) to 100 (solid). */
    public int trackerOpacity = 100;
    /** Download the auction list while on SkyBlock. Off means no auction prices. */
    public boolean auctionScan = true;
    public boolean slayerLines = true;
    /** Smallest drop value worth a chat message. */
    public double dropMinimum = 0;
    public java.util.List<String> searchHistory = new java.util.ArrayList<>();
    public boolean searchMaxPet = false;
    public java.util.List<String> bazaarHistory = new java.util.ArrayList<>();
    /** Inventory slots that can't be clicked or dropped. 0 to 8 is the hotbar. */
    public java.util.Set<Integer> lockedSlots = new java.util.HashSet<>();
    public HudPos dungeonHud = new HudPos(6, 120);
    public boolean slayerBar = true, dungeonRoutes = true, dungeonBlood = true, dungeonPuzzles = true, dungeonAllSecrets = false, dungeonOtherRoutes = false, dungeonRecord = true;
    public int searchStars = 0;
    public HudPos crystalHud = new HudPos(9999, 6), dungeonMapHud = new HudPos(9999, 6);
    public boolean slotNumbers = true, etherwarp = true, hideSweep = true, replaceDrops = true, compactChat = true, baitCount = true,
            equipmentSlots = true, buttonsEverywhere = true, storageSearch = true, sacksButton = false;
    /** How far down the slayer boss bar sits, in percent of the screen. */
    public int slayerBarDown = 0;
    /** "profile/ITEM_ID" -> how many are in your sacks, from the last time a sack menu showed it. */
    public java.util.Map<String, Integer> sacks = new java.util.HashMap<>();
    /** "profile/Fishing" -> level. */
    public java.util.Map<String, Integer> skillLevels = new java.util.HashMap<>();
    public boolean doubleHooks = true, npcPrices = true;
    public HudPos kuudraHud = new HudPos(6, 120);
    /** A Role name from features/kuudra. */
    public String kuudraRole = "DUPLEX";
    /** Places you saved, and piles seen in earlier runs. */
    public java.util.Map<String, int[]> kuudraMarks = new java.util.HashMap<>();
    public java.util.List<double[]> kuudraPiles = new java.util.ArrayList<>();
    /** Forge recipes faster than this many minutes are left out. */
    public int forgeMinMinutes = 30;
    public boolean rarityColors = true, hideCrimsonFog = true, slayerBoxes = true, attributeLevels = true, huntBoxes = true, huntTips = true, hotfEarlyBird = true, treeLayout = true;
    /** A goal from features/tree/Layouts, for the Heart of the Mountain. */
    public String hotmGoal = "Gemstones";
    public HudPos recipeHud = new HudPos(6, 200), huntingHud = new HudPos(6, 40);
    /** Smallest shard price that gets a mob highlighted. */
    public int huntMinimum = 1000;
    public java.util.Set<String> watchedShards = new java.util.HashSet<>();
    /** Every critter you've caught in the Safari, by name. */
    public java.util.Map<String, Integer> critters = new java.util.HashMap<>();
    public boolean kuudraWaypoints = true, kuudraPearls = true, kuudraAlerts = true, kuudraPerks = true, kuudraCalls = false;
    public java.util.Set<String> enigmaSouls = new java.util.HashSet<>();
    public int riftRoute = 0;
    public double corpseExtra = 0, targetCoins = 0;
    public int[] corpses = new int[4];
    public int secondsPerCorpse = 60, entrySeconds = 30;
    public java.util.Map<String, String> petTargets = new java.util.HashMap<>();
    public java.util.Map<String, Integer> petLevels = new java.util.HashMap<>();
    public java.util.Set<String> disabled = new java.util.HashSet<>();
    public java.util.Set<String> accessories = new java.util.HashSet<>(), ownedPets = new java.util.HashSet<>();
    /** SkyBlock item ID of the bait you're using, or NONE. */
    public String bait = "NONE";
    /** Lower this if enchants or perks often save your bait. */
    public double baitUsePercent = 100;
    public java.util.List<String> rareCreatures = new java.util.ArrayList<>(java.util.List.of(
            "Great White Shark", "Water Hydra", "The Loch Emperor", "Phantom Fisher", "Grim Reaper",
            "Yeti", "Reindrake", "Abyssal Miner", "Thunder", "Lord Jawbus", "Plhlegblast", "Ragnarok"));
    public java.util.Map<String, Rare> rares = new java.util.LinkedHashMap<>();
    public static class Rare { public int count; public long lastAt; public int killsAt; }
    public java.util.List<String> pastSessions = new java.util.ArrayList<>();
    public int petLevel = 0;
    public double rngMinimum = 1_000_000;
    /** For drops the price lookup can't find: "Item Name": coins */
    public java.util.Map<String, Double> rngValues = new java.util.HashMap<>();
    public String lastRng = "none";
    public String magicRegex = "^[^:]*Magic Find.*";
    /** Unused since 1.1.0. Chat lines that reset "kills since RNG". Add "RARE DROP!" here if you want it to count. */
    public String rngRegex = "^\\s*(VERY RARE DROP!|CRAZY RARE DROP!|INSANE DROP!|PRAY TO RNGESUS DROP!|.{0,3}OUTSTANDING CATCH!).*";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("fishprofit.json");

    public static final Config INSTANCE = load();

    private static Config load() {
        try {
            if (Files.exists(FILE)) return GSON.fromJson(Files.readString(FILE), Config.class);
        } catch (Exception e) {
            System.err.println("[fishprofit] bad config, using defaults: " + e);
        }
        return new Config();
    }

    public void save() {
        try { Files.writeString(FILE, GSON.toJson(this)); }
        catch (Exception e) { System.err.println("[fishprofit] save failed: " + e); }
    }
}
