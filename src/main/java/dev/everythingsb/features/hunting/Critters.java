package dev.everythingsb.features.hunting;

import java.util.*;

/** The animals of the Critter Safari: where they are, how rare, and what to do. */
final class Critters {
    enum Rarity {
        COMMON(100, 1, 0xFFFFFFFF), UNCOMMON(75, 2, 0xFF55FF55), RARE(50, 3, 0xFF5C8CFF), EPIC(25, 5, 0xFFC45CFF), LEGENDARY(5, 20, 0xFFFFAA00);
        /** Chance of each capsule in percent, and the throw that always works. */
        final int chance, sure, color;
        Rarity(int chance, int sure, int color) { this.chance = chance; this.sure = sure; this.color = color; }

        /** Capsules it takes on average from here on, after this many misses. */
        double throwsLeft(int missed) {
            double out = 0, open = 1;
            for (int i = missed + 1; i <= sure; i++) { out += open; open *= i == sure ? 0 : 1 - chance / 100.0; }
            return Math.max(1, out);
        }
    }

    record Critter(String name, String biome, Rarity rarity, String how) {}

    private static Critter c(String biome, String name, Rarity rarity, String how) { return new Critter(name, biome, rarity, how); }

    static final List<String> BIOMES = List.of("Canyon", "Forest", "Haunted", "Icy");

    static final List<Critter> ALL = List.of(
            c("Canyon", "Cavernfish", Rarity.COMMON, "Swims in the water"),
            c("Canyon", "Flitter", Rarity.COMMON, "Flies around in the caves"),
            c("Canyon", "Shyworm", Rarity.COMMON, "Digs through the ground. Wait for it to pop up, it hides again quickly"),
            c("Canyon", "Driftling", Rarity.UNCOMMON, "Drifts with the wind up on the surface"),
            c("Canyon", "Chuckwalla", Rarity.RARE, "Runs into a small tunnel close by. Stand in front of the tunnel first"),
            c("Canyon", "Rockmite", Rarity.RARE, "Break the mounds. About one in four has one"),
            c("Canyon", "Scrappy", Rarity.RARE, "Feed it three times: wheat, fish or lily pads from the Safari"),
            c("Canyon", "Snoozle", Rarity.RARE, "Run into cracked cave walls until they break. Half of them have one behind"),
            c("Canyon", "Gemzie", Rarity.EPIC, "Put the orange, purple and lime gem on their pedestals"),
            c("Forest", "Foxtrot", Rarity.COMMON, "Runs around on the forest floor"),
            c("Forest", "Bluebird", Rarity.UNCOMMON, "Comes to the birdfeeder. Yogi Berries work best"),
            c("Forest", "Honeybug", Rarity.UNCOMMON, "Punch a beehive"),
            c("Forest", "Treefrog", Rarity.UNCOMMON, "Hops away when you come close, so throw from a distance"),
            c("Forest", "Woodchucker", Rarity.UNCOMMON, "Up in the treetops. It throws wood at you"),
            c("Forest", "Fluffling", Rarity.RARE, "Sleeps upside down underground"),
            c("Forest", "Hideonfloor", Rarity.RARE, "Looks like part of the floor and runs once it's hit"),
            c("Forest", "Parakeet", Rarity.RARE, "Comes to the birdfeeder. Wriggleworms work best"),
            c("Forest", "Macaw", Rarity.LEGENDARY, "Comes to the birdfeeder in pairs. A Bag of Seeds works best"),
            c("Haunted", "Areita", Rarity.UNCOMMON, "In the attic of the mansion"),
            c("Haunted", "Bloodbat", Rarity.UNCOMMON, "Asleep on ceilings. The first capsule wakes it, the second can catch it"),
            c("Haunted", "Duplico", Rarity.UNCOMMON, "A block that looks out of place. Right click it, then throw"),
            c("Haunted", "Gazer", Rarity.UNCOMMON, "Try to sleep in the bed, then look around the bedroom"),
            c("Haunted", "Litterbug", Rarity.UNCOMMON, "On the floor of the kitchen and the attic"),
            c("Haunted", "Solsnatcher", Rarity.UNCOMMON, "High in the sky outside the mansion"),
            c("Haunted", "Gimmiegold", Rarity.RARE, "Throw a Shining Coin into the water in the basement"),
            c("Haunted", "Hideonwall", Rarity.RARE, "Behind the paintings"),
            c("Haunted", "Hideyho", Rarity.RARE, "Plays hide and seek. Find it each time it moves. Needs no capsules"),
            c("Haunted", "Doomspiral", Rarity.LEGENDARY, "Light the four candles in the ritual cave with Soothing Incense, and break the sensors that appear"),
            c("Icy", "Strongarm", Rarity.COMMON, "The snow golems on the hillside"),
            c("Icy", "Tepid", Rarity.COMMON, "In the icy lakes"),
            c("Icy", "Polaris", Rarity.UNCOMMON, "In the big cave by the entrance. It charges at you"),
            c("Icy", "Shuddersquid", Rarity.UNCOMMON, "In the hidden pool behind the waterfall, higher up"),
            c("Icy", "Billygoat", Rarity.RARE, "On top of the mountain"),
            c("Icy", "Mantis Shrimp", Rarity.RARE, "At the bottom of the icy lakes"),
            c("Icy", "Nozzlenose", Rarity.RARE, "Deep in the lakes. Hides in tunnels when hit"),
            c("Icy", "Troodon", Rarity.RARE, "Inside ice walls. Break them with an Icebreaker"),
            c("Icy", "Wumpa", Rarity.LEGENDARY, "Catch every other Icy critter first. Let it run into the obsidian pillar, then throw while it's stunned"));

    private static final Map<String, Critter> BY_NAME = new HashMap<>();
    static { ALL.forEach(c -> BY_NAME.put(c.name().toLowerCase(), c)); }

    static Critter get(String name) { return name == null ? null : BY_NAME.get(name.toLowerCase().trim()); }
}
