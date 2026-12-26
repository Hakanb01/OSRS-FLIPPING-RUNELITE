package com.osrsmerch.flipper;

import java.util.Collections;
import java.util.List;

/** The bot's answer to GET /api/runelite/summary. Gp amounts are text (exact gp); parse with {@link #gp(String)}. */
public final class Summary
{
	public int version;
	public long generatedAt;
	/** Newest GE price refresh behind this summary (epoch seconds), or null. */
	public Long pricesAt;
	public String timezone;
	public Today today;
	public String totalProfit;
	public int unknownCostSales;
	public List<AccountLine> accounts = Collections.emptyList();
	public List<ItemLine> items = Collections.emptyList();
	public List<ChartPoint> chart = Collections.emptyList();
	public List<OpenBuy> openBuys = Collections.emptyList();
	public List<FlipLine> lastFlips = Collections.emptyList();
	public Advice advice;
	/** Sell prices per held item, the same numbers as Discord (newer bots; empty otherwise). */
	public List<SellAdvice> sellAdvice = Collections.emptyList();
	/** The member's set projects, as in 🧩 My sets (newer bots; empty otherwise). */
	public List<SetLine> sets = Collections.emptyList();
	/** Profit per period: today, 7d, 30d, all (newer bots; empty otherwise). */
	public List<Total> totals = Collections.emptyList();

	public static final class Total
	{
		public String key;
		public String profit;
		public int flips;
		public String cost;
		public Long firstSaleAt;
	}

	/** The most profitable sets to put together right now (newer bots; empty otherwise). */
	public List<Recipe> recipes = Collections.emptyList();

	/** Owner 9 Nov (choice A): top 10 potions and bulk items by profit per 4 hours within the GE limit (empty from older bots). */
	public List<Pick> potions = Collections.emptyList();
	public List<Pick> bulk = Collections.emptyList();

	public static final class Pick
	{
		public int itemId;
		public String name;
		public String buy;
		public String sell;
		/** Profit each after tax. */
		public String net;
		/** How many to buy per 4 hours (the GE limit, or less when little trades). */
		public int qty;
		public int limit;
		public String profit4h;
		public String cost;
		public double perHour;
	}

	public static final class PieceBid
	{
		public String price;
		public double perHour;
	}

	public static final class Recipe
	{
		/** The set screen as in 🧩 My sets (title first); empty from older bots. */
		public List<String> detail = Collections.emptyList();
		public List<Integer> pieces = Collections.emptyList();
		public List<String> pieceNames = Collections.emptyList();
		/** Per piece the bot's Normal bid (null entries when unknown); empty from older bots. */
		public List<PieceBid> pieceBids = Collections.emptyList();
		public int setId;
		public String name;
		public String cost;
		public String revenue;
		public String profit;
		public double roi;
		public Integer perLimit;
	}

	public static final class Today
	{
		public String day;
		public String profit;
		public int flips;
		/** What today's sold pieces cost (for ROI); null from older bots. */
		public String cost;
		/** First sale today (epoch seconds), for profit per hour; null when none. */
		public Long firstSaleAt;
	}

	public static final class SellAdvice
	{
		public int itemId;
		public String name;
		public int quantity;
		public String costEach;
		public boolean set;
		/** The least to ask for the bot's minimum profit (sets +50k, other items above break-even). */
		public String minPrice;
		public List<PriceLine> options = Collections.emptyList();
		/** When the bot last fetched the prices (epoch seconds). */
		public Long pricesAt;
		/** When one last sold at the GE (epoch seconds); null from older bots. */
		public Long lastSaleAt;
		/** Buy and sell price per part of the day over the last 3 days (newer bots; empty otherwise). */
		public List<Daypart> dayparts = Collections.emptyList();
	}

	public static final class Daypart
	{
		/** Night, Morning, Afternoon or Evening. */
		public String label;
		public int from;
		public String buy;
		public String sell;
		public String profitEach;
	}

	public static final class PriceLine
	{
		/** Fast, Normal, Max or Merch. */
		public String label;
		public String price;
		public String profitEach;
		public double perHour;
		/** Hours until the whole amount sells at this price; null when it rarely trades there. */
		public Double hours;
		/** True when Discord would advise this price. */
		public boolean ok;
	}

	public static final class SetLine
	{
		/** The set screen as in 🧩 My sets (title first); empty from older bots. */
		public List<String> detail = Collections.emptyList();
		public int setId;
		public String name;
		public int sets;
		public int sold;
		public boolean done;
		public List<SetPiece> pieces = Collections.emptyList();
		public String costPerSet;
		public String sellPerSet;
		public String profitPerSet;
	}

	public static final class SetPiece
	{
		public int itemId;
		public String name;
		public int have;
		public int need;
		public String paid;
		public String now;
	}

	public static final class AccountLine
	{
		public String accountHash;
		public String accountName;
		public String today;
		public String total;
	}

	public static final class ItemLine
	{
		public int itemId;
		public String name;
		public int quantity;
		public String today;
		public String total;
	}

	public static final class ChartPoint
	{
		public String day;
		public String profit;
	}

	public static final class OpenBuy
	{
		public int id;
		public int itemId;
		public String name;
		public int quantity;
		public String buyPrice;
		public String buyTotal;
		public long since;
		public String accountHash;
		public String accountName;
	}

	public static final class FlipLine
	{
		public int id;
		public int itemId;
		public String name;
		public int quantity;
		public String soldTotal;
		/** Null when the cost of this sale is unknown. */
		public String profit;
		public boolean costKnown;
		public long soldAt;
		public String accountName;
	}

	public static final class Advice
	{
		/** ok, none, no-budget or vip-only. */
		public String status;
		public String budget;
		public String source;
		public List<AdviceItem> items = Collections.emptyList();
	}

	public static final class AdviceItem
	{
		public int itemId;
		public String name;
		public String buyPrice;
		public String sellPrice;
		public int quantity;
		public String netProfit;
		public Double fillHours;
	}

	/** Exact gp from the bot's text; 0 for anything unreadable. */
	public static long gp(String s)
	{
		if (s == null)
		{
			return 0;
		}
		try
		{
			return Long.parseLong(s);
		}
		catch (NumberFormatException e)
		{
			return 0;
		}
	}
}
