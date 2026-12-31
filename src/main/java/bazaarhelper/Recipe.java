package bazaarhelper;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public record Recipe(String output, int count, Map<String, Integer> ingredients, String requires, String via) {
   private static final String FILE = "/bazaarhelper/recipes.json";
   private static final List<Recipe> ALL = load();

   public static List<Recipe> all() {
      return ALL;
   }

   private static List<Recipe> load() {
      try {
         InputStream var0 = Recipe.class.getResourceAsStream("/bazaarhelper/recipes.json");

         List var1;
         try {
            if (var0 == null) {
               throw new IOException("/bazaarhelper/recipes.json is missing");
            }

            var1 = List.of((Recipe[])new Gson().fromJson(new InputStreamReader(var0, StandardCharsets.UTF_8), Recipe[].class));
         } catch (Throwable var4) {
            if (var0 != null) {
               try {
                  var0.close();
               } catch (Throwable var3) {
                  var4.addSuppressed(var3);
               }
            }

            throw var4;
         }

         if (var0 != null) {
            var0.close();
         }

         return var1;
      } catch (IOException | JsonParseException var5) {
         BazaarHelper.LOGGER.warn("Could not load recipes, craft flips are off", var5);
         return List.of();
      }
   }
}
