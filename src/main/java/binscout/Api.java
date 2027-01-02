package binscout;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpClient.Version;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.zip.GZIPInputStream;

final class Api {
   static final String HYPIXEL = "https://api.hypixel.net/v2/skyblock/";
   private static final HttpClient CLIENT = HttpClient.newBuilder()
      .version(Version.HTTP_1_1)
      .connectTimeout(Duration.ofSeconds(10L))
      .followRedirects(Redirect.NORMAL)
      .build();

   private Api() {
   }

   static JsonElement get(String url) throws IOException, InterruptedException {
      HttpRequest request = HttpRequest.newBuilder(URI.create(url))
         .timeout(Duration.ofSeconds(30L))
         .header("User-Agent", "BinScout-SkyBlock-Mod/1.0")
         .header("Accept-Encoding", "gzip")
         .build();
      HttpResponse<InputStream> response = CLIENT.send(request, BodyHandlers.ofInputStream());

      try {
         InputStream body = (InputStream)response.body();

         JsonElement var17;
         try {
            if (response.statusCode() != 200) {
               throw new IOException("HTTP " + response.statusCode() + " from " + request.uri().getHost());
            }

            boolean gzip = ((String)response.headers().firstValue("Content-Encoding").orElse("")).equalsIgnoreCase("gzip");
            Reader reader = new InputStreamReader((InputStream)(gzip ? new GZIPInputStream(body) : body), StandardCharsets.UTF_8);

            try {
               var17 = JsonParser.parseReader(reader);
            } catch (Throwable var11) {
               try {
                  reader.close();
               } catch (Throwable var10) {
                  var11.addSuppressed(var10);
               }

               throw var11;
            }

            reader.close();
         } catch (Throwable var14) {
            if (body != null) {
               try {
                  body.close();
               } catch (Throwable var9) {
                  var14.addSuppressed(var9);
               }
            }

            throw var14;
         }

         if (body != null) {
            body.close();
         }

         return var17;
      } catch (RuntimeException e) {
         throw new IOException("Unreadable answer from " + request.uri().getHost(), e);
      }
   }
}
