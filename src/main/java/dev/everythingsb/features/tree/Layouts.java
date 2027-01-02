package dev.everythingsb.features.tree;

import java.util.*;

/**
 * Both heart trees as a grid, what each perk costs to level, and the best set of perks for a goal. The set is worked out here:
 * every perk has a weight for the goal, and the heaviest connected group you have enough tokens for wins.
 */
final class Layouts {
    /** pow: level n costs (n + 1)^pow. 0 for perks without levels. */
    record Perk(String name, int column, int tier, int max, double pow) {
        String powder(boolean mountain) {
            if (mountain) return tier <= 3 ? "Mithril Powder" : tier <= 7 ? "Gemstone Powder" : "Glacite Powder";
            return tier <= 3 ? "Forest Whispers" : "Desert Whispers";
        }
        boolean heart() { return name.endsWith("of the Mountain") || name.endsWith("of the Forest") && column == 4; }
    }

    private static Perk p(String name, int column, int tier, int max, double pow) { return new Perk(name, column, tier, max, pow); }

    /** Odd tiers above the first have perks in columns 2, 4 and 6, even ones in all seven. */
    static final List<Perk> MOUNTAIN = List.of(p("Mining Speed", 4, 1, 50, 3),
            p("Mining Speed Boost", 2, 2, 1, 0), p("Precision Mining", 3, 2, 1, 0), p("Mining Fortune", 4, 2, 50, 3.05), p("Titanium Insanium", 5, 2, 50, 3.1), p("Pickobulus", 6, 2, 1, 0),
            p("Luck of the Cave", 2, 3, 45, 3.07), p("Efficient Miner", 4, 3, 100, 2.6), p("Quick Forge", 6, 3, 20, 4),
            p("Sky Mall", 1, 4, 1, 0), p("Old-School", 2, 4, 20, 4), p("Professional", 3, 4, 140, 2.3), p("Mole", 4, 4, 200, 2.2), p("Gem Lover", 5, 4, 20, 4), p("Seasoned Mineman", 6, 4, 100, 2.3), p("Front Loaded", 7, 4, 1, 0),
            p("Daily Grind", 2, 5, 1, 0), p("Core of the Mountain", 4, 5, 10, 0), p("Daily Powder", 6, 5, 1, 0),
            p("Tunnel Vision", 1, 6, 1, 0), p("Blockhead", 2, 6, 20, 4), p("Subterranean Fisher", 3, 6, 40, 3.7), p("Keep It Cool", 4, 6, 50, 3.07), p("Lonesome Miner", 5, 6, 45, 3.07), p("Great Explorer", 6, 6, 20, 4), p("Maniac Miner", 7, 6, 1, 0),
            p("Speedy Mineman", 2, 7, 50, 3.2), p("Powder Buff", 4, 7, 50, 3.2), p("Fortunate Mineman", 6, 7, 50, 3.2),
            p("Miner's Blessing", 1, 8, 1, 0), p("No Stone Unturned", 2, 8, 50, 3.05), p("Strong Arm", 3, 8, 100, 2.3), p("Steady Hand", 4, 8, 100, 2.6), p("Warm Heart", 5, 8, 50, 3.1), p("Surveyor", 6, 8, 20, 4), p("Mineshaft Mayhem", 7, 8, 1, 0),
            p("Metal Head", 2, 9, 20, 4), p("Rags to Riches", 4, 9, 50, 3.05), p("Eager Adventurer", 6, 9, 100, 2.3),
            p("Gemstone Infusion", 1, 10, 1, 0), p("Crystalline", 2, 10, 50, 3.3), p("Gifts from the Departed", 3, 10, 100, 2.45), p("Mining Master", 4, 10, 10, 6), p("Dead Man's Chest", 5, 10, 50, 3.2), p("Vanguard Seeker", 6, 10, 50, 3.1), p("Sheer Force", 7, 10, 1, 0));

    static final List<Perk> FOREST = List.of(p("Sweep", 4, 1, 50, 3),
            p("Damage Boost", 2, 2, 1, 0), p("Luck of the Forest", 3, 2, 40, 3.07), p("Foraging Fortune", 4, 2, 50, 3.05), p("Collector", 5, 2, 50, 2.9), p("Axe Toss", 6, 2, 1, 0),
            p("Deep Waters", 2, 3, 50, 2.9), p("Hunter's Luck", 4, 3, 50, 3.2), p("Galatea's Might", 6, 3, 50, 3.2),
            p("Lottery", 1, 4, 1, 0), p("Foraging Madness", 2, 4, 1, 0), p("Iron Lungs", 3, 4, 50, 2.9), p("250 Gifts", 4, 4, 40, 3.07), p("Daily Wishes", 5, 4, 100, 0), p("Early Bird", 6, 4, 1, 0), p("Precision Cutting", 7, 4, 1, 0),
            p("Tree Whisperer", 2, 5, 1, 0), p("Center of the Forest", 4, 5, 5, 0), p("Free Trial", 6, 5, 1, 0),
            p("Homing Axe", 1, 6, 1, 0), p("Forest Fisher", 2, 6, 40, 3.07), p("Strength Boost", 3, 6, 50, 3.1), p("Starlyn Supreme", 4, 6, 100, 2.6), p("Speed Boost", 5, 6, 50, 3.1), p("Efficient Forager", 6, 6, 100, 2.6), p("Maniac Slicer", 7, 6, 1, 0),
            p("Half Empty", 2, 7, 25, 4.1), p("Ricochet", 4, 7, 10, 5.5), p("Half Full", 6, 7, 25, 4.1),
            p("Monster Hunter", 1, 8, 1, 0), p("Forest Speed", 2, 8, 50, 3.4), p("Essence Fortune", 3, 8, 50, 3.2), p("Timber", 4, 8, 10, 6), p("Two-for-one", 5, 8, 100, 2.45), p("Forest Strength", 6, 8, 50, 3.4), p("Beekeeper", 7, 8, 1, 0));

    static List<Perk> tree(boolean mountain) { return mountain ? MOUNTAIN : FOREST; }

    /** Cost to go from level to level + 1. */
    private static double step(Perk p, int level) {
        if (p.name().equals("Daily Wishes")) return 200 + (level + 1) * 18;
        // these two have ten levels that start expensive
        if (p.name().equals("Mining Master") || p.name().equals("Timber")) return Math.pow(level + 8, 5);
        return Math.floor(Math.pow(level + 2, p.pow()));
    }

    private static final double[][] CORE = {{0, 0, 50_000, 100_000, 0, 0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 200_000, 300_000, 400_000, 500_000, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 750_000, 1_000_000, 1_250_000}}, CENTER = {{0, 0, 50_000, 100_000, 0, 0}, {0, 0, 0, 0, 200_000, 300_000}};

    /**
     * What's left from this level to the highest, by kind of powder.
     * next: what the game says the next level costs, or 0. It corrects the formula if Hypixel changed the price.
     */
    static Map<String, Double> left(Perk p, boolean mountain, int level, double next) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (p.heart()) {
            List<String> names = kinds(mountain);
            double[][] costs = mountain ? CORE : CENTER;
            for (int k = 0; k < costs.length; k++) for (int i = Math.max(2, level + 1); i < costs[k].length; i++)
                if (costs[k][i] > 0) out.merge(names.get(k), costs[k][i], Double::sum);
            return out;
        }
        if (p.max() <= 1) return out;
        double sum = 0;
        // the first level is paid with a token
        for (int i = Math.max(1, level); i < p.max(); i++) sum += step(p, i);
        double usual = step(p, level);
        if (level >= 1 && next > 0 && Math.abs(next / usual - 1) > 0.02) sum *= next / usual;
        if (sum > 0) out.put(p.powder(mountain), sum);
        return out;
    }

    static List<String> kinds(boolean mountain) {
        return mountain ? List.of("Mithril Powder", "Gemstone Powder", "Glacite Powder") : List.of("Forest Whispers", "Desert Whispers");
    }

    // ---- The best set

    static final List<String> MOUNTAIN_GOALS = List.of("Gemstones", "Powder", "Commissions");
    static final String EARLY = "Early Bird", NORMAL = "No Early Bird";

    /** How much each perk is worth for a goal, 10 for the best ones. Anything left out is only taken as a way to something better. */
    private static Map<String, Integer> weights(boolean mountain, String goal) {
        if (!mountain) {
            Map<String, Integer> w = new HashMap<>(Map.ofEntries(Map.entry("Sweep", 10), Map.entry("Foraging Fortune", 10), Map.entry("Luck of the Forest", 7),
                    Map.entry("Half Full", 9), Map.entry("Half Empty", 8), Map.entry("Foraging Madness", 7), Map.entry("Forest Strength", 8), Map.entry("Forest Speed", 8),
                    Map.entry("Timber", 6), Map.entry("Two-for-one", 5), Map.entry("Ricochet", 4), Map.entry("Lottery", 3), Map.entry("Efficient Forager", 3),
                    Map.entry("Essence Fortune", 2), Map.entry("Strength Boost", 2), Map.entry("Speed Boost", 2), Map.entry("Starlyn Supreme", 2), Map.entry("Collector", 1)));
            if (goal.equals(EARLY)) {
                // the day's first 250: +100 fortune and sweep on trees, 40% more from gifts, and the daily whispers
                w.put("Early Bird", 12);
                w.put("250 Gifts", 9);
                w.put("Daily Wishes", 6);
            }
            return w;
        }
        Map<String, Integer> w = new HashMap<>(Map.of("Mining Speed", 9, "Mining Fortune", 9, "Efficient Miner", 6, "Sky Mall", 5, "Speedy Mineman", 8, "Fortunate Mineman", 8));
        switch (goal) {
            case "Powder" -> w.putAll(Map.of("Powder Buff", 14, "Mole", 6, "Great Explorer", 7, "Daily Powder", 3, "Strong Arm", 4, "Gifts from the Departed", 2));
            case "Commissions" -> w.putAll(Map.of("Professional", 6, "Mole", 5, "Strong Arm", 7, "Surveyor", 6, "Mining Master", 5, "Warm Heart", 4,
                    "No Stone Unturned", 5, "Dead Man's Chest", 4, "Pickobulus", 4, "Eager Adventurer", 4));
            default -> w.putAll(Map.of("Professional", 9, "Gem Lover", 9, "Mole", 6, "Strong Arm", 6, "Steady Hand", 5, "Mining Master", 6, "Gemstone Infusion", 5,
                    "Sheer Force", 5, "Mining Speed Boost", 4, "Eager Adventurer", 4));
        }
        return w;
    }

    /** Tokens you have in total at each tier. The heart itself gives one more at its first and another at a later level. */
    static int tokens(boolean mountain, int tier, int heart) {
        int out = 0;
        for (int t = 1; t <= tier; t++) out += t == 1 ? 1 : mountain && t == 7 ? 3 : 2;
        if (tier >= 5 && heart >= 1) out++;
        if (mountain) return out + (heart >= 5 ? 1 : 0) + (heart >= 7 ? 1 : 0) + (heart >= 10 ? 1 : 0);
        return out + (heart >= 5 ? 1 : 0);
    }

    record Layout(List<Perk> perks, Set<String> bridges) {
        boolean has(String name) { return perks.stream().anyMatch(p -> p.name().equals(name)); }
    }

    private static final Map<String, Layout> FOUND = new HashMap<>();

    static Layout best(boolean mountain, String goal, int tier, int tokens) {
        return FOUND.computeIfAbsent(mountain + goal + tier + "/" + tokens, k -> search(tree(mountain), weights(mountain, goal), tier, tokens));
    }

    private record State(long set, int score, int used) {}

    /** Grows groups from the first perk one at a time and keeps the most promising ones of each size. */
    private static Layout search(List<Perk> tree, Map<String, Integer> weights, int tier, int tokens) {
        int n = tree.size();
        long[] near = new long[n];
        int[] worth = new int[n];
        for (int i = 0; i < n; i++) {
            // the heart costs no token and gives tokens back
            worth[i] = tree.get(i).heart() ? 10 : weights.getOrDefault(tree.get(i).name(), 0);
            for (int j = 0; j < n; j++)
                if (Math.abs(tree.get(i).column() - tree.get(j).column()) + Math.abs(tree.get(i).tier() - tree.get(j).tier()) == 1 && tree.get(j).tier() <= tier) near[i] |= 1L << j;
        }
        State best = new State(1, worth[0], 1);
        List<State> states = List.of(best);
        while (!states.isEmpty()) {
            Map<Long, State> next = new HashMap<>();
            for (State s : states) {
                long around = 0;
                for (int i = 0; i < n; i++) if ((s.set() >> i & 1) == 1) around |= near[i];
                around &= ~s.set();
                for (int i = 0; i < n; i++) {
                    if ((around >> i & 1) == 0 || rival(tree, s.set(), i)) continue;
                    int used = s.used() + (tree.get(i).heart() ? 0 : 1);
                    if (used <= tokens) next.putIfAbsent(s.set() | 1L << i, new State(s.set() | 1L << i, s.score() + worth[i], used));
                }
            }
            states = next.values().stream().sorted(Comparator.comparingInt(State::score).reversed().thenComparingLong(State::set)).limit(2500).toList();
            for (State s : states) if (s.score() > best.score() || s.score() == best.score() && s.used() < best.used()) best = s;
        }
        List<Perk> perks = new ArrayList<>();
        Set<String> bridges = new HashSet<>();
        for (int i = 0; i < n; i++) if ((best.set() >> i & 1) == 1) {
            perks.add(tree.get(i));
            if (worth[i] <= 1 && !tree.get(i).heart()) bridges.add(tree.get(i).name());
        }
        return new Layout(perks, bridges);
    }

    /** Only one of these two does anything at a time. */
    private static boolean rival(List<Perk> tree, long set, int i) {
        String other = switch (tree.get(i).name()) { case "Half Full" -> "Half Empty"; case "Half Empty" -> "Half Full"; default -> null; };
        if (other == null) return false;
        for (int j = 0; j < tree.size(); j++) if ((set >> j & 1) == 1 && tree.get(j).name().equals(other)) return true;
        return false;
    }
}
