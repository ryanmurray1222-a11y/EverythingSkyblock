package bazaarhelper;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;

final class SkyBlock {
   private SkyBlock() {
   }

   static boolean isHere(Minecraft client) {
      if (client.level == null) {
         return false;
      }

      Objective sidebar = client.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
      if (sidebar == null) {
         return false;
      }

      String title = sidebar.getDisplayName().getString().replaceAll("§.", "").toUpperCase(Locale.ROOT);
      return title.contains("SKYBLOCK") || title.contains("SKIBLOCK");
   }
}
