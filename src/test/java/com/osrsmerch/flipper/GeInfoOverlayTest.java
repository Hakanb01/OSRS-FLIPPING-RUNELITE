package com.osrsmerch.flipper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class GeInfoOverlayTest
{
	private static ItemInfo.Daypart part(String label, String buy, String sell)
	{
		ItemInfo.Daypart d = new ItemInfo.Daypart();
		d.label = label;
		d.buy = buy;
		d.sell = sell;
		return d;
	}

	private static ItemInfo.Option opt(String label, String price, double perHour, String profit)
	{
		ItemInfo.Option o = new ItemInfo.Option();
		o.label = label;
		o.price = price;
		o.perHour = perHour;
		o.profitEach = profit;
		return o;
	}

	private static ItemInfo helm()
	{
		ItemInfo i = new ItemInfo();
		i.itemId = 29010;
		i.name = "Eclipse Moon helm";
		i.nowBuy = "861000";
		i.nowSell = "867666";
		i.buy = Arrays.asList(opt("Fast", "863420", 7.8, null), opt("Normal", "856919", 5.1, null), opt("Cheap", "843548", 2.7, null));
		i.sell = Arrays.asList(opt("Fast", "865596", 6.9, null), opt("Normal", "868405", 4.3, null), opt("Max", "881002", 2.4, null), opt("Merch", "894280", 2.1, null));
		i.dayparts = Arrays.asList(part("Night", "858016", "878764"), part("Morning", "871633", "886355"), part("Afternoon", "878654", "903322"), part("Evening", "861685", "880311"));
		i.lines = Arrays.asList("You have none of this on your list.", "A piece of your Eclipse Moon armour set: 3/4 in", "**Last 24h:** 765,000 – 894,279", "📊 ~18.5/h traded (last 24h)");
		return i;
	}

	@Test
	public void clickedBuyOfferShowsYourBidAndEveryBidWithProfit()
	{
		long net = Tax.afterTax(29010, 868_405);
		SavedOffer bid = TestSupport.buy(Phase.ACTIVE, 29010, 0, 1, 846_000, 0);
		GeInfoOverlay.Columns c = GeInfoOverlay.columns(helm(), bid, null, null);
		assertEquals("Eclipse Moon helm  ·  A piece of your Eclipse Moon armour set: 3/4 in", c.title.text);
		assertEquals("Your bid 846,000: " + Money.signed(net - 846_000) + " ea at Normal", c.left.get(0).text);
		assertTrue(c.left.get(1).text.startsWith("Now: buy 861,000 · sell 867,666 · ~18.5/h traded"));
		assertEquals("Buy Fast 863,420: " + Money.signed(net - 863_420) + " ea · ~7.8/h", c.left.get(2).text);
		assertTrue(c.left.get(3).text.startsWith("Buy Normal 856,919: "));
		assertTrue(c.left.get(4).text.startsWith("Buy Cheap 843,548: "));
		assertTrue(c.left.get(5).text.startsWith("Sell Fast 865,596"));
		assertTrue(c.left.get(8).text.startsWith("Sell Merch 894,280"));
		// Right column: the times of day with the cheapest and best marked.
		assertEquals("Time of day: buy / sell", c.right.get(0).text);
		assertEquals("Night 858k / 879k  cheapest", c.right.get(1).text);
		assertTrue(c.right.get(3).text.endsWith("best sell"));
		assertEquals("Last 24h: 765,000 – 894,279", c.right.get(5).text);
	}

	@Test
	public void clickedSellOfferShowsCostAndSellPricesWithProfit()
	{
		Summary.SellAdvice a = new Summary.SellAdvice();
		a.costEach = "832123";
		Summary.PriceLine normal = new Summary.PriceLine();
		normal.label = "Normal";
		normal.price = "868405";
		normal.profitEach = "19000";
		normal.ok = true;
		normal.hours = 2.0;
		a.options = Arrays.asList(normal);
		SavedOffer sell = TestSupport.sell(Phase.ACTIVE, 29010, 0, 2, 870_000, 0);
		GeInfoOverlay.Columns c = GeInfoOverlay.columns(helm(), sell, a, 20_000L);
		assertEquals("Your price 870,000: +20k ea, +40k", c.left.get(0).text);
		assertEquals("Cost 832,123 each", c.left.get(2).text);
		assertEquals("Normal 868,405: +19k ea · ~2.0 h", c.left.get(3).text);
	}

	@Test
	public void waiting()
	{
		assertEquals("Asking the bot…", GeInfoOverlay.columns(null, null, null, null).left.get(0).text);
	}
}
