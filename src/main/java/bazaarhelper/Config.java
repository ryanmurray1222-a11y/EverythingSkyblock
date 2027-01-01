package bazaarhelper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import net.fabricmc.loader.api.FabricLoader;

public class Config {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static Config instance = new Config();
   public boolean showTooltips = true;
   public boolean showFlips = true;
   public boolean showFlipsEverywhere = false;
   public double npcRadius = 5.0;
   public int flipRows = 5;
   public boolean showCrafts = true;
   public boolean showNpc = true;
   public boolean craftInstantBuy = true;
   public double craftMaxMarginPercent = 100.0;
   public boolean showMaxBuy = true;
   public boolean showLimit = true;
   public int limitGap = 31;
   public boolean showOrderOverlay = true;
   public boolean orderAlerts = true;
   public boolean alerts = true;
   public double alertCoinsPerHour = 2.0E7;
   public int hudX = 4;
   public int hudY = 4;
   public double taxPercent = 1.25;
   public double budget = 0.0;
   public double minMarginPercent = 2.0;
   public double maxMarginPercent = 40.0;
   public double minUnitsPerHour = 10.0;

   public static Config get() {
      return instance;
   }

   public static void load() {
      Path var0 = file();
      if (Files.exists(var0, new LinkOption[0])) {
         try {
            Config var1 = (Config)GSON.fromJson(Files.readString(var0), Config.class);
            if (var1 != null) {
               instance = var1;
            }
         } catch (IOException | JsonParseException var2) {
            BazaarHelper.LOGGER.warn("Could not read settings, using defaults", var2);
         }
      }
   }

   public static void save() {
      try {
         Files.createDirectories(file().getParent(), new FileAttribute[0]);
         Files.writeString(file(), GSON.toJson(instance), new OpenOption[0]);
      } catch (IOException var1) {
         BazaarHelper.LOGGER.warn("Could not save settings", var1);
      }
   }

   private static Path file() {
      return folder().resolve("bazaarhelper.json");
   }

   static Path folder() {
      return FabricLoader.getInstance().getConfigDir();
   }
}
