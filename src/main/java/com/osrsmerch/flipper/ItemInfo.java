package com.osrsmerch.flipper;

import java.util.Collections;
import java.util.List;

/**
 * The bot's item screen for one item (GET /api/runelite/v2/item), the same as Discord's piece menu: ready-made lines, plus the
 * numbers the GE slot colours need. Gp amounts are text (exact gp); parse with {@link Summary#gp(String)}.
 */
public final class ItemInfo
{
	public int itemId;
	public String name;
	/** Lines in Discord markdown; strip the ** marks to show them. */
	public List<String> lines = Collections.emptyList();
	public String nowBuy;
	public String nowSell;
	public Held held;
	/** What to bid: Fast (fills soon), Normal, Cheap (slow). */
	public List<Option> buy = Collections.emptyList();
	/** What to ask: Fast, Normal, Max, Merch, with the profit each when you hold it. */
	public List<Option> sell = Collections.emptyList();
	public long windowSec;
	/** Prices per part of the day (Night, Morning, Afternoon, Evening) over the period. */
	public List<Daypart> dayparts = Collections.emptyList();

	public static final class Daypart
	{
		public String label;
		public String buy;
		public double buyPerHour;
		public String sell;
		public double sellPerHour;
	}

	public static final class Held
	{
		public int quantity;
		public String costEach;
	}

	public static final class Option
	{
		public String label;
		public String price;
		public double perHour;
		/** Only on sell options when you hold the item. */
		public String profitEach;
	}

	/** The price of an option by label, or 0. */
	static long price(List<Option> options, String label)
	{
		if (options == null)
		{
			return 0;
		}
		for (Option o : options)
		{
			if (label.equals(o.label))
			{
				return Summary.gp(o.price);
			}
		}
		return 0;
	}

	/** A line without the Discord bold marks and without emoji (the RuneScape font has none; they would show as boxes). */
	static String plain(String line)
	{
		if (line == null)
		{
			return "";
		}
		return line.replace("**", "").replaceAll("[\\x{1F000}-\\x{1FFFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{FE0F}\\x{200D}]", "").trim();
	}
}
