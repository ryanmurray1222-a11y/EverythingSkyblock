package skysuite;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;

/** What a tab can put on the settings screen. Settings fill two columns, left to right. */
public interface Page {
   void heading(String text);

   void toggle(String name, String help, BooleanSupplier value, Runnable flip);

   /** A button whose label changes when it is pressed. */
   void choice(Supplier<String> label, String help, Runnable action);

   /** A number box. The setter only runs for amounts from min to max. */
   void number(String name, String help, String value, double min, double max, DoubleConsumer setter);

   void button(String name, String help, Runnable action);

   /** A button that closes the screen first, for actions that answer in chat. */
   void chatButton(String name, String help, Runnable action);

   /** Builds the page again, to show values that changed. */
   void reload();
}
