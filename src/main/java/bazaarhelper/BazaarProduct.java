package bazaarhelper;

public record BazaarProduct(String id, double instantBuy, double instantSell, long weeklyBought, long weeklySold, int topSellOffers, int topBuyOrders) {
}
