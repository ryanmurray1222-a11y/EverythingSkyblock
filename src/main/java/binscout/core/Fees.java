package binscout.core;

public final class Fees {
   private Fees() {
   }

   public static double afterFees(double price) {
      double listing = price > 1.0E8 ? 0.025 : (price >= 1.0E7 ? 0.02 : 0.01);
      double claimed = price > 1000000.0 ? Math.max(price * 0.99, 1000000.0) : price;
      return claimed - price * listing;
   }
}
