package com.osrsmerch.flipper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.util.Arrays;
import org.junit.Test;

public class GeProfitOverlayTest
{
	private static Summary.PriceLine line(String label, long price, long profit)
	{
		Summary.PriceLine p = new Summary.PriceLine();
		p.label = label;
		p.price = Long.toString(price);
		p.profitEach = Long.toString(profit);
		p.ok = profit > 0;
		p.hours = 2.0;
		return p;
	}

	private static Summary.SellAdvice advice()
	{
		Summary.SellAdvice a = new Summary.SellAdvice();
		a.itemId = 29424;
		a.costEach = "3770747";
		a.minPrice = "3900000";
		a.set = true;
		a.options = Arrays.asList(line("Fast", 3_900_000, 51_000), line("Normal", 3_943_539, 93_000), line("Max", 3_944_498, 94_000), line("Merch", 3_980_000, 129_000));
		return a;
	}

	@Test
	public void coloursFollowTheBotsPrices()
	{
		Summary.SellAdvice a = advice();
		Color green = GeProfitOverlay.verdict(3_940_000, 90_000, a);
		Color orange = GeProfitOverlay.verdict(3_970_000, 120_000, a);
		Color redHigh = GeProfitOverlay.verdict(4_100_000, 250_000, a);
		Color redLow = GeProfitOverlay.verdict(3_850_000, 1_000, a);
		Color redLoss = GeProfitOverlay.verdict(3_700_000, -70_000, a);
		assertEquals(0, green.getRed());
		assertEquals(255, orange.getRed());
		assertEquals(230, redHigh.getRed());
		assertEquals(230, redLow.getRed());
		assertEquals(230, redLoss.getRed());
	}

	@Test
	public void tooltipShowsTheSamePricesAsDiscord()
	{
		SavedOffer o = new SavedOffer(Side.SELL, Phase.ACTIVE, 29424, 0, 9, 3_944_000, 0);
		String t = GeProfitOverlay.tooltip(o, 94_000, advice());
		assertTrue(t, t.contains("Normal 3,943,539"));
		assertTrue(t, t.contains("Least for +50k/set: 3,900,000"));
	}
}
