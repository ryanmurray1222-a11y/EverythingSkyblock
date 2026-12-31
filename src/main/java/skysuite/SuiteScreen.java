package skysuite;

import binscout.core.Coins;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The one settings screen, with a tab for each part of the mod. */
public final class SuiteScreen extends Screen implements Page {
   private static final int COLUMN = 150;
   private static final int GAP = 10;
   private static final int ROW = 22;
   private static final int BOX = 48;
   private static final int TAB_GAP = 3;
   private static final int TABS_TOP = 18;
   private static final int TOP = 46;
   private static final int FOOTER = 28;
   private static final int WHITE = -1;
   private static final int GOLD = -22016;
   private static final int RED = -43691;
   private static final int TRACK = 0x40FFFFFF;
   private static final int THUMB = 0xC0FFFFFF;
   private final List<Tab> tabs;
   private final int[] scroll;
   private final List<Entry> entries = new ArrayList<>();
   private int selected;
   private int row;
   private int column;

   public SuiteScreen(List<Tab> tabs, int selected) {
      super(Component.literal("SkyBlock Suite"));
      this.tabs = tabs;
      this.selected = selected;
      this.scroll = new int[tabs.size()];
   }

   @Override
   protected void init() {
      this.entries.clear();
      this.row = 0;
      this.column = 0;
      int names = this.tabs.stream().mapToInt(tab -> this.font.width(tab.name())).sum();
      int spare = 2 * COLUMN + GAP - (this.tabs.size() - 1) * TAB_GAP - names;
      int x = this.left();

      for (int i = 0; i < this.tabs.size(); i++) {
         int tab = i;
         int padding = spare * (i + 1) / this.tabs.size() - spare * i / this.tabs.size();
         int width = this.font.width(this.tabs.get(i).name()) + padding;
         Button button = Button.builder(Component.literal(this.tabs.get(i).name()), pressed -> this.select(tab))
            .bounds(x, TABS_TOP, width, 20)
            .build();
         button.active = i != this.selected;
         this.addRenderableWidget(button);
         x += width + TAB_GAP;
      }

      this.tabs.get(this.selected).build(this);
      this.addRenderableWidget(
         Button.builder(Component.literal("Done"), pressed -> this.onClose()).bounds((this.width - COLUMN) / 2, this.height - 24, COLUMN, 20).build()
      );
      this.place();
   }

   private void select(int tab) {
      SkySuite.remember(tab);
      this.selected = tab;
      this.rebuildWidgets();
   }

   private int left() {
      return this.width / 2 - COLUMN - GAP / 2;
   }

   private int totalRows() {
      return this.column == 0 ? this.row : this.row + 1;
   }

   private int visibleRows() {
      return Math.max(1, (this.height - FOOTER - TOP) / ROW);
   }

   /** Moves every setting to where the scrolling puts it, and hides the ones that don't fit. */
   private void place() {
      int last = Math.max(0, this.totalRows() - this.visibleRows());
      int first = Math.clamp(this.scroll[this.selected], 0, last);
      this.scroll[this.selected] = first;

      for (Entry entry : this.entries) {
         entry.y = TOP + (entry.row - first) * ROW;
         entry.shown = entry.row >= first && entry.row < first + this.visibleRows();
         if (entry.widget != null) {
            entry.widget.setY(entry.y + (entry.widget instanceof EditBox ? 1 : 0));
            entry.widget.visible = entry.shown;
            if (!entry.shown && entry.widget.isFocused()) {
               this.setFocused(null);
            }
         }
      }
   }

   private Entry add(AbstractWidget widget, String label, int color) {
      Entry entry = new Entry(widget, label, color, this.nextX(), this.row);
      this.entries.add(entry);
      if (widget != null) {
         this.addRenderableWidget(widget);
      }

      this.column++;
      if (this.column == 2) {
         this.column = 0;
         this.row++;
      }

      return entry;
   }

   private int nextX() {
      return this.left() + this.column * (COLUMN + GAP);
   }

   @Override
   public void heading(String text) {
      if (this.column == 1) {
         this.column = 0;
         this.row++;
      }

      this.entries.add(new Entry(null, text, GOLD, this.left(), this.row));
      this.row++;
   }

   @Override
   public void toggle(String name, String help, BooleanSupplier value, Runnable flip) {
      this.choice(() -> name + ": " + (value.getAsBoolean() ? "§aON" : "§cOFF"), help, flip);
   }

   @Override
   public void choice(Supplier<String> label, String help, Runnable action) {
      Button button = Button.builder(Component.literal(label.get()), pressed -> {
         action.run();
         pressed.setMessage(Component.literal(label.get()));
      }).bounds(this.nextX(), 0, COLUMN, 20).build();
      button.setTooltip(Tooltip.create(Component.literal(help)));
      this.add(button, null, WHITE);
   }

   @Override
   public void button(String name, String help, Runnable action) {
      this.choice(() -> name, help, action);
   }

   @Override
   public void chatButton(String name, String help, Runnable action) {
      this.button(name, help, () -> {
         this.onClose();
         action.run();
      });
   }

   @Override
   public void number(String name, String help, String value, double min, double max, DoubleConsumer setter) {
      EditBox box = new EditBox(this.font, this.nextX() + COLUMN - BOX, 0, BOX, 17, Component.literal(name));
      box.setMaxLength(16);
      box.setValue(value);
      box.setTooltip(Tooltip.create(Component.literal(help)));
      box.setResponder(text -> {
         try {
            double amount = Coins.parse(text);
            if (amount < min || amount > max) {
               throw new NumberFormatException(text);
            }

            setter.accept(amount);
            box.setTextColor(WHITE);
         } catch (NumberFormatException e) {
            box.setTextColor(RED);
         }
      });
      this.add(box, name, WHITE);
   }

   @Override
   public void reload() {
      this.rebuildWidgets();
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
      super.extractRenderState(graphics, mouseX, mouseY, delta);
      graphics.centeredText(this.font, this.getTitle(), this.width / 2, 6, GOLD);

      for (Entry entry : this.entries) {
         if (entry.shown && entry.label != null) {
            graphics.text(this.font, entry.label, entry.x + 2, entry.y + (entry.widget == null ? 9 : 6), entry.color, true);
         }
      }

      int total = this.totalRows();
      int visible = this.visibleRows();
      if (total > visible) {
         int x = this.left() + 2 * COLUMN + GAP + 1;
         int height = visible * ROW;
         int thumb = Math.max(12, height * visible / total);
         int y = TOP + (height - thumb) * this.scroll[this.selected] / (total - visible);
         graphics.fill(x, TOP, x + 3, TOP + height, TRACK);
         graphics.fill(x, y, x + 3, y + thumb, THUMB);
      }
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
      this.scroll[this.selected] -= (int)Math.signum(vertical);
      this.place();
      return true;
   }

   @Override
   public void removed() {
      super.removed();
      this.tabs.forEach(Tab::save);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   private static final class Entry {
      final AbstractWidget widget;
      final String label;
      final int color;
      final int x;
      final int row;
      int y;
      boolean shown;

      Entry(AbstractWidget widget, String label, int color, int x, int row) {
         this.widget = widget;
         this.label = label;
         this.color = color;
         this.x = x;
         this.row = row;
      }
   }
}
