package io.github.miningcomms;

import bazaarhelper.BazaarData;
import binscout.AuctionData;
import io.github.miningcomms.core.Prices;
import java.util.HashMap;
import java.util.Map;

/** The prices the rest of the mod already has: Hypixel's bazaar, and the lowest BINs from Hypixel's auction list. */
final class Bazaar {
	private Map<?, ?> bazaar;
	private Map<String, Double> auctions;
	private Prices prices = new Prices(Map.of());

	Prices prices() {
		keepFresh();
		return prices;
	}

	/** Costs nothing while neither price list has changed. */
	void keepFresh() {
		var latest = BazaarData.latest();
		var bins = AuctionData.market();
		if (latest == bazaar && bins == auctions) return;
		Map<String, Prices.Quote> quotes = new HashMap<>();
		latest.forEach((id, product) -> quotes.put(id, new Prices.Quote(product.instantSell(), product.instantBuy())));
		prices = new Prices(quotes).withAuctions(bins);
		bazaar = latest;
		auctions = bins;
	}
}
