package dev.everythingsb.core;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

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

    private static KeyMapping key(String name, int code) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.everythingskyblock." + name, InputConstants.Type.KEYBOARD, code, CATEGORY));
    }

    /** Forces the static fields to register during startup. */
    public static void init() {}
}
