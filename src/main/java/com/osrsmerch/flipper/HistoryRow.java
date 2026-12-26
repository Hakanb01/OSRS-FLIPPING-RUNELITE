package com.osrsmerch.flipper;

import java.util.Objects;

/** One line of the in-game Grand Exchange history, as read from the screen (owner 8 Nov: add untracked trades). */
public final class HistoryRow
{
	final int itemId;
	final String itemName;
	final Side side;
	final int quantity;
	/** What was paid or received in total, before tax, as the history shows it. */
	final long totalGp;

	public HistoryRow(int itemId, String itemName, Side side, int quantity, long totalGp)
	{
		this.itemId = itemId;
		this.itemName = itemName;
		this.side = side;
		this.quantity = quantity;
		this.totalGp = totalGp;
	}

	/** Identifies the trade (the history has no time): item, side, amount and total. */
	String key()
	{
		return itemId + "|" + side + "|" + quantity + "|" + totalGp;
	}

	@Override
	public boolean equals(Object o)
	{
		return o instanceof HistoryRow && ((HistoryRow) o).key().equals(key());
	}

	@Override
	public int hashCode()
	{
		return Objects.hash(key());
	}

	/** The first whole number in a history text ("1,234 coins", "= 12 each"), or -1. Tags like col and br are ignored. */
	static long firstNumber(String text)
	{
		if (text == null)
		{
			return -1;
		}
		String plain = text.replaceAll("<[^>]*>", " ");
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9][0-9,]*").matcher(plain);
		if (!m.find())
		{
			return -1;
		}
		try
		{
			return Long.parseLong(m.group().replace(",", ""));
		}
		catch (NumberFormatException e)
		{
			return -1;
		}
	}
}
