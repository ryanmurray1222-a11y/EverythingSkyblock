package skysuite;

import binscout.core.Coins;
import java.math.BigDecimal;

/** Writes numbers for the setting boxes without losing any digits. */
public final class Numbers {
   private Numbers() {
   }

   public static String write(double value) {
      String shorter = Coins.format(value).replaceFirst("\\.0+(?=[kmb]?$)", "").replaceFirst("(\\.\\d*[1-9])0+(?=[kmb]$)", "$1");
      return value >= 1000.0 && Coins.parse(shorter) == value ? shorter : new BigDecimal(Double.toString(value)).stripTrailingZeros().toPlainString();
   }
}
