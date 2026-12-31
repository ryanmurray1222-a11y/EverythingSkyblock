package skysuite;

/** One tab of the settings screen. */
public interface Tab {
   String name();

   /** Adds this tab's settings to the page. Runs again whenever the window is resized. */
   void build(Page page);

   /** Runs when the settings screen closes. */
   void save();
}
