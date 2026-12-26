package com.osrsmerch.flipper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class HistoryRowTest
{
	@Test
	public void readsTheTotalFromHistoryText()
	{
		assertEquals(8_116_000L, HistoryRow.firstNumber("8,116,000 coins"));
		assertEquals(3_944_000L, HistoryRow.firstNumber("<col=ffb83f>3,944,000</col> coins<br>(= 3,944,000 each)"));
		assertEquals(-1L, HistoryRow.firstNumber("Bought:"));
		assertEquals(-1L, HistoryRow.firstNumber(null));
	}

	@Test
	public void sameTradeSameKey()
	{
		HistoryRow a = new HistoryRow(29684, "Guthixian temple teleport", Side.SELL, 2000, 8_200_000);
		HistoryRow b = new HistoryRow(29684, "Guthixian temple teleport", Side.SELL, 2000, 8_200_000);
		HistoryRow c = new HistoryRow(29684, "Guthixian temple teleport", Side.BUY, 2000, 8_200_000);
		assertEquals(a, b);
		assertNotEquals(a, c);
	}
}
