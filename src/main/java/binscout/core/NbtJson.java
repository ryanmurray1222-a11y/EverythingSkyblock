package binscout.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.zip.GZIPInputStream;

public final class NbtJson {
   private static final int MAX_DEPTH = 64;

   private NbtJson() {
   }

   public static JsonObject decode(String base64) throws IOException {
      byte[] raw = Base64.getMimeDecoder().decode(base64);
      DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(raw), 4096));

      JsonObject var3;
      try {
         if (in.readByte() != 10) {
            throw new IOException("Item data does not start with a compound");
         }

         in.readUTF();
         var3 = read(in, 10, 0).getAsJsonObject();
      } catch (Throwable var6) {
         try {
            in.close();
         } catch (Throwable var5) {
            var6.addSuppressed(var5);
         }

         throw var6;
      }

      in.close();
      return var3;
   }

   private static JsonElement read(DataInputStream in, int type, int depth) throws IOException {
      if (depth > 64) {
         throw new IOException("Item data is nested too deeply");
      }

      return (JsonElement)(switch (type) {
         case 1 -> new JsonPrimitive(in.readByte());
         case 2 -> new JsonPrimitive(in.readShort());
         case 3 -> new JsonPrimitive(in.readInt());
         case 4 -> new JsonPrimitive(in.readLong());
         case 5 -> new JsonPrimitive(in.readFloat());
         case 6 -> new JsonPrimitive(in.readDouble());
         case 7 -> array(in, 1, in.readInt(), depth);
         case 8 -> new JsonPrimitive(in.readUTF());
         case 9 -> {
            int child = in.readByte();
            yield array(in, child, in.readInt(), depth);
         }
         case 10 -> {
            JsonObject object = new JsonObject();

            for (int child = in.readByte(); child != 0; child = in.readByte()) {
               String name = in.readUTF();
               object.add(name, read(in, child, depth + 1));
            }

            yield object;
         }
         case 11 -> array(in, 3, in.readInt(), depth);
         case 12 -> array(in, 4, in.readInt(), depth);
         default -> throw new IOException("Unknown item data type " + type);
      });
   }

   private static JsonArray array(DataInputStream in, int type, int length, int depth) throws IOException {
      JsonArray array = new JsonArray();

      for (int i = 0; i < length; i++) {
         array.add(read(in, type, depth + 1));
      }

      return array;
   }
}
