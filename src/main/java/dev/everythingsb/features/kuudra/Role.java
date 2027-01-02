package dev.everythingsb.features.kuudra;

import java.util.List;

/** What each role buys, wears and does. Based on guides and patch notes up to December 2026. */
enum Role {
    STUNNER("Stunner", "Specialist", "One per party on Burning and up. Builds, then gets inside Kuudra and breaks a pod.",
            List.of("Specialist", "Ballista Mechanic", "Human Cannonball"), List.of("Ender Pearl", "Pickaxe/Drill/Gauntlet", "Terminator", "Fire Veil")),
    DUPLEX("Duplex DPS", "Specialist", "The usual damage role: builds, then shoots a Duplex Terminator. Easiest to start with.",
            List.of("Specialist", "Ballista Mechanic"), List.of("Ender Pearl", "Terminator", "Toxic Arrow Poison", "Fire Veil")),
    REND("Rend DPS", "Specialist", "Infernal only. Much more damage in the lair, but expensive and hard. Plays like Duplex DPS until then.",
            List.of("Specialist", "Ballista Mechanic"), List.of("Ender Pearl", "Terminator", "Toxic Arrow Poison", "Bonemerang", "Halberd", "Ragnarock", "Fire Veil")),
    CROWD("Crowd Control", "Crowd Control", "Kills mobs so the others can build. Worth one spot in newer parties; good ones run four Specialists.",
            List.of("Crowd Control", "Blight Slayer", "Bonus Damage"), List.of("Ender Pearl", "Terminator", "Toxic Arrow Poison", "Fire Veil")),
    CANNONEER("Cannoneer", "Cannoneer", "Not meta. Only useful on Basic and Hot, where the ballista does the killing.",
            List.of("Cannoneer", "Steady Aim", "Cannon Proficiency"), List.of("Ender Pearl", "Terminator")),
    SUPPORT("Support", "Support", "Not meta. Only for parties that keep dying.",
            List.of("Support", "Healing Aura", "Protective Aura"), List.of("Ender Pearl", "Terminator"));

    final String label, route, about;
    /** Perks in the order to buy them. */
    final List<String> perks;
    /** Parts of item names to bring. A slash means any of them. */
    final List<String> bring;

    Role(String label, String route, String about, List<String> perks, List<String> bring) {
        this.label = label; this.route = route; this.about = about; this.perks = perks; this.bring = bring;
    }

    boolean dps() { return this != STUNNER; }

    String build() {
        return switch (this) {
            case CROWD -> "Kill everything around the ballista first. Build too when it's clear.";
            case SUPPORT -> "Stay near the builders so your auras reach them, and build.";
            default -> "Sneak and spam left click on the marked pile. Use Fire Veil and Hyperion when mobs come.";
        };
    }

    /** What to do once Kuudra is stunned. */
    List<String> shoot(int tier) {
        if (this == STUNNER) return tier == 5
                ? List.of("Etherwarp to the blue box, away from where you came in.", "At about half health, keep throwing pearls at the middle of the stomach so you're still inside when Kuudra drops to 25%.")
                : List.of("Job done. If Kuudra dives before dying, buy another Human Cannonball and stun again.");
        return List.of("Terminator with Toxic Arrow Poison, in Terror armor. Hits count here, not damage: 100 attack speed is all you need.",
                tier == 5 ? "Save Ragnarock and Reaper armor for the moment it reaches 25%." : "If it dives, wait on the edge for the next stun.");
    }

    List<String> lair() {
        return switch (this) {
            case REND -> List.of("1. Ragnarock, then Reaper armor: sneak to start its buff.",
                    "2. Throw the Bonemerang so it hits Kuudra on the way back.",
                    "3. Right click the Halberd at least once before pulling.",
                    "4. Get close and left click with your Rend bow to pull.",
                    "End Stone Sword is no use here since July 2026: it only works in The End.");
            case STUNNER, DUPLEX -> List.of("1. Ragnarock and Reaper armor just before Kuudra comes up.",
                    "2. Back to Terror with a Warden Helmet, Duplex Terminator and Twilight Arrow Poison.",
                    "3. Damage counts now. Weakest geared player (not the stunner) opens with 3 to 5 Last Breath shots.");
            default -> List.of("1. Ragnarock just before Kuudra comes up.", "2. Terror armor, Terminator and Twilight Arrow Poison.",
                    "3. Damage counts now. Open with 3 to 5 Last Breath shots if you have the weakest gear.");
        };
    }

    private static final List<String> SKIP = List.of("Steady Hands", "Mining Frenzy", "Bomberman", "Auto Revive", "Elle's Lava Rod", "Elle's Pickaxe");
    /** Perks no current role spends tokens on. */
    static boolean waste(String perk) { return SKIP.stream().anyMatch(perk::startsWith); }
}
