package binscout;

import binscout.core.Coins;
import binscout.core.Flips;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class FlipPanel extends AbstractWidget {
   private static final int ROWS = 10;
   private static final int LINE = 12;
   private static final int HEIGHT = 148;
   private static final int MAX_WIDTH = 250;
   private static final int MIN_WIDTH = 170;
   private static final int MENU_HALF = 96;
   private static final int GRAY = -5592406;
   private static final int WHITE = -1;
   private static final int GOLD = -22016;
   private static final int GREEN = -11141291;
   private static final int AQUA = -11141121;
   private static boolean showCrafts;

   private FlipPanel(int x, int y, int width) {
      super(x, y, width, 148, Component.literal("BinScout flips"));
   }

   static FlipPanel create(int screenWidth, int screenHeight) {
      int width = Math.min(250, screenWidth / 2 - 96 - 4);
      if (width >= 170 && screenHeight >= 156) {
         int y = Math.min(screenHeight / 2 - 20, screenHeight - 148 - 4);
         return new FlipPanel(screenWidth / 2 - 96 - width, Math.max(4, y), width);
      } else {
         return null;
      }
   }

   private static List<FlipPanel.Row> rows() {
      List<FlipPanel.Row> rows = new ArrayList();
      if (showCrafts) {
         for (Flips.CraftFlip craft : LiveFlips.crafts()) {
            rows.add(
               new FlipPanel.Row(craft.name(), craft.cost(), craft.profit(), lines(craft.name(), BinScoutClient.details(craft)), "viewrecipe " + craft.itemId())
            );
         }
      } else {
         for (Flips.BinFlip flip : LiveFlips.flips()) {
            String name = BinScoutClient.name(flip);
            rows.add(
               new FlipPanel.Row(name, flip.listing().price(), flip.profit(), lines(name, BinScoutClient.details(flip)), "viewauction " + flip.listing().uuid())
            );
         }
      }

      return rows.subList(0, Math.min(rows.size(), 10));
   }

   private static List<Component> lines(String title, String details) {
      List<Component> lines = new ArrayList();
      lines.add(Component.literal(title));

      for (String line : details.split("\n")) {
         lines.add(Component.literal(line));
      }

      return lines;
   }

   protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
      Font font = Minecraft.getInstance().font;
      int left = this.getX() + 4;
      int right = this.getX() + this.getWidth() - 4;
      int profitRight = right - 34;
      int costRight = profitRight - 46;
      graphics.fill(this.getX(), this.getY(), this.getX() + this.getWidth(), this.getY() + this.getHeight(), -1072689136);
      boolean overTitle = this.isMouseOver(mouseX, mouseY) && this.row(mouseY) == -2;
      if (overTitle) {
         graphics.fill(this.getX(), this.getY(), this.getX() + this.getWidth(), this.getY() + 12 + 1, 1090519039);
      }

      draw(graphics, font, showCrafts ? "Craft flips  [show BINs]" : "BIN flips  [show crafts]", left, this.getY() + 3, -22016);
      drawRight(graphics, font, (!showCrafts && BinScoutClient.config().useSkyCofl ? "data from sky.coflnet.com, " : "") + LiveFlips.status(), right, this.getY() + 3, -5592406);
      int header = this.getY() + 12 + 3;
      draw(graphics, font, "Item", left, header, -5592406);
      drawRight(graphics, font, "Cost", costRight, header, -5592406);
      drawRight(graphics, font, "Profit", profitRight, header, -5592406);
      drawRight(graphics, font, "%", right, header, -5592406);
      List<FlipPanel.Row> rows = rows();
      if (rows.isEmpty()) {
         draw(graphics, font, "Nothing matches your settings yet", left, header + 12, -5592406);
      }

      int hovered = this.isMouseOver(mouseX, mouseY) ? this.row(mouseY) : -1;

      for (int i = 0; i < rows.size(); i++) {
         FlipPanel.Row row = (FlipPanel.Row)rows.get(i);
         int y = header + 12 * (i + 1);
         if (i == hovered) {
            graphics.fill(this.getX(), y - 2, this.getX() + this.getWidth(), y + 12 - 2, 1090519039);
         }

         draw(graphics, font, font.plainSubstrByWidth(row.name(), costRight - 40 - left), left, y, -1);
         drawRight(graphics, font, Coins.format(row.cost()), costRight, y, -22016);
         drawRight(graphics, font, "+" + Coins.format(row.profit()), profitRight, y, -11141291);
         drawRight(graphics, font, String.format(Locale.ROOT, "%.0f%%", new Object[]{row.profit() / row.cost() * 100.0}), right, y, -11141121);
      }

      if (hovered >= 0 && hovered < rows.size()) {
         graphics.setComponentTooltipForNextFrame(font, ((FlipPanel.Row)rows.get(hovered)).details(), mouseX, mouseY);
      }
   }

   private static void draw(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int color) {
      graphics.text(font, Component.literal(text), x, y, color, true);
   }

   private static void drawRight(GuiGraphicsExtractor graphics, Font font, String text, int right, int y, int color) {
      draw(graphics, font, text, right - font.width(text), y, color);
   }

   private int row(double mouseY) {
      return (int)Math.floor((mouseY - this.getY() - 1.0) / 12.0) - 2;
   }

   public void onClick(MouseButtonEvent click, boolean doubled) {
      int row = this.row(click.y());
      if (row == -2) {
         showCrafts = !showCrafts;
      } else {
         List<FlipPanel.Row> rows = rows();
         Minecraft client = Minecraft.getInstance();
         if (row >= 0 && row < rows.size() && client.player != null) {
            client.player.connection.sendCommand(((FlipPanel.Row)rows.get(row)).command());
         }
      }
   }

   public boolean shouldTakeFocusAfterInteraction() {
      return false;
   }

   protected void updateWidgetNarration(NarrationElementOutput output) {
   }

   private record Row(String name, double cost, double profit, List<Component> details, String command) {
   }
}
