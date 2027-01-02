package dev.everythingsb.core;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shows up under Options > Controls > Key Binds > Everything Skyblock. */
public final class Keys {
    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("everythingskyblock", "main"));
    private static final int NONE = InputConstants.UNKNOWN.getValue();

    public static final KeyMapping MENU = key("menu", InputConstants.KEY_RSHIFT);
    public static final KeyMapping EDIT_GUI = key("gui", NONE);
    public static final KeyMapping PAUSE = key("pause", NONE);
    public static final KeyMapping RESET = key("reset", NONE);
    public static final KeyMapping PET_FISHING = key("pet_fishing", InputConstants.KEY_P);
    public static final KeyMapping PET_FORAGING = key("pet_foraging", InputConstants.KEY_O);
    public static final KeyMapping PET_MINING = key("pet_mining", InputConstants.KEY_I);

    /** Optional keys that send a command. All start unset. */
    public static final Map<KeyMapping, String> SHORTCUTS = new LinkedHashMap<>();
    static {
        String[][] all = {{"warp_hub", "warp hub"}, {"warp_island", "warp island"}, {"warp_garden", "warp garden"},
                {"warp_dungeon_hub", "warp dungeon_hub"}, {"warp_forge", "warp forge"}, {"warp_basecamp", "warp basecamp"},
                {"warp_crystals", "warp crystals"}, {"warp_galatea", "warp galatea"}, {"warp_end", "warp end"}, {"warp_nether", "warp nether"},
                {"open_menu", "sbmenu"}, {"open_pets", "pets"}, {"open_wardrobe", "wardrobe"}, {"open_equipment", "equipment"},
                {"open_storage", "storage"}, {"open_accessories", "accessorybag"}, {"open_ah", "ah"}, {"open_bz", "bz"},
                {"open_craft", "craft"}, {"open_ec", "ec"}};
        for (String[] k : all) SHORTCUTS.put(key(k[0], NONE), k[1]);
    }
    public static final KeyMapping CLAIM_STASH = key("claim_stash", InputConstants.KEY_V);
    public static final KeyMapping SEARCH = key("search", NONE);
    public static final KeyMapping SEARCH_BAZAAR = key("search_bazaar", NONE);
    public static final KeyMapping UPGRADES = key("upgrades", InputConstants.KEY_U);
    public static final KeyMapping ROUTE_NEXT = key("route_next", NONE);
    public static final KeyMapping ROUTE_BACK = key("route_back", NONE);
    public static final KeyMapping FIND_ON_AH = key("find_on_ah", NONE);

    private static KeyMapping key(String name, int code) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.everythingskyblock." + name, InputConstants.Type.KEYBOARD, code, CATEGORY));
    }

    /** Forces the static fields to register during startup. */
    public static void init() {}
}
