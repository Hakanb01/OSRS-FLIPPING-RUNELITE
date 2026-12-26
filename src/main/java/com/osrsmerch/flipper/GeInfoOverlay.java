package com.osrsmerch.flipper;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Shows only (owner 9 Nov): while you look at an item in the Grand Exchange (a clicked offer, or the buy/sell screen), a box
 * ON the chat window in two columns. Left, like the hover tooltip on a slot: your own price with its profit, the bids with the
 * profit when sold at Normal, and the sell prices with their profit. Right: the parts of the day, last 24 hours and merch.
 * Nothing is clicked or changed in the game.
 */
final class GeInfoOverlay extends Overlay
{
	private static final int CHATBOX_GROUP = 162;
	private static final int PAD = 6;
	private static final int GAP = 18;
	private static final Color BG = new Color(20, 20, 20, 225);
	private static final Color BORDER = new Color(90, 75, 50);
	private static final Color GOLD = new Color(255, 200, 61);
	private static final Color MARK = new Color(0, 200, 83);
	private static final Color BAD = new Color(230, 80, 70);
	private final FlipperPlugin plugin;

	GeInfoOverlay(FlipperPlugin plugin)
	{
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	/** One line of the box: text and colour. */
	static final class Line
	{
		final String text;
		final Color color;

		Line(String text, Color color)
		{
			this.text = text;
			this.color = color;
		}
	}

	/** The two columns of the box; the title spans both. */
	static final class Columns
	{
		Line title;
		final List<Line> left = new ArrayList<>();
		final List<Line> right = new ArrayList<>();
	}

	/**
	 * The box for an item. {@code offer} is the clicked GE offer (or null), {@code advice} the bot's sell prices when you hold
	 * it, {@code yourEach} the profit each at your sell price when known. Most important lines first in each column: when the
	 * chat is small the bottom lines are left out, never your price or the bids.
	 */
	static Columns columns(ItemInfo info, SavedOffer offer, Summary.SellAdvice advice, Long yourEach)
	{
		Columns c = new Columns();
		if (info == null)
		{
			c.title = new Line("OSRS Flipping", GOLD);
			c.left.add(new Line("Asking the bot…", Color.LIGHT_GRAY));
			return c;
		}
		boolean held = info.held != null && info.held.quantity > 0;
		String piece = lineStarting(info.lines, "A piece of");
		c.title = new Line(info.name + (held ? "  ·  you have " + info.held.quantity + " (paid " + Money.shortGp(Summary.gp(info.held.costEach)) + " each)" : piece != null ? "  ·  " + piece : ""), GOLD);

		ItemInfo.Option normalSell = option(info.sell, "Normal");
		long sellNet = normalSell == null ? 0 : Tax.afterTax(info.itemId, Summary.gp(normalSell.price));
		boolean sellOffer = offer != null && offer.getSide() == Side.SELL;

		// Your own offer first, like the hover tooltip.
		if (offer != null && offer.getSide() == Side.BUY)
		{
			long bid = offer.getPrice();
			c.left.add(sellNet > 0
				? new Line("Your bid " + Money.exact(bid) + ": " + Money.signed(sellNet - bid) + " ea at Normal", sellNet - bid >= 0 ? MARK : BAD)
				: new Line("Your bid " + Money.exact(bid), Color.WHITE));
		}
		else if (sellOffer)
		{
			int left = Math.max(1, offer.getTotalQuantity() - offer.getQuantitySold());
			c.left.add(yourEach != null
				? new Line("Your price " + Money.exact(offer.getPrice()) + ": " + Money.signed(yourEach) + " ea, " + Money.signed(yourEach * left), yourEach >= 0 ? MARK : BAD)
				: new Line("Your price " + Money.exact(offer.getPrice()), Color.WHITE));
		}

		long nb = Summary.gp(info.nowBuy);
		long ns = Summary.gp(info.nowSell);
		String traded = lineContaining(info.lines, "/h traded");
		if (nb > 0 || ns > 0)
		{
			c.left.add(new Line("Now: buy " + Money.exact(nb) + " · sell " + Money.exact(ns) + (traded == null ? "" : " · " + traded.replace(" (last 24h)", "")), Color.WHITE));
		}

		if (sellOffer && advice != null)
		{
			// Selling: what it cost you and the bot's sell prices with the profit each, as in Discord and the tooltip.
			c.left.add(new Line("Cost " + Money.exact(Summary.gp(advice.costEach)) + " each", Color.LIGHT_GRAY));
			for (Summary.PriceLine p : advice.options)
			{
				long pe = Summary.gp(p.profitEach);
				c.left.add(new Line(p.label + " " + Money.exact(Summary.gp(p.price)) + ": " + Money.signed(pe) + " ea" + (p.hours == null ? "" : " · " + hours(p.hours)), p.ok ? (pe >= 0 ? MARK : BAD) : Color.GRAY));
			}
		}
		else
		{
			// Buying: each bid with how often it fills and the profit when sold at Normal.
			for (String label : new String[]{"Fast", "Normal", "Cheap"})
			{
				ItemInfo.Option o = option(info.buy, label);
				if (o == null)
				{
					continue;
				}
				long bid = Summary.gp(o.price);
				String profit = sellNet > 0 ? ": " + Money.signed(sellNet - bid) + " ea" : "";
				c.left.add(new Line("Buy " + label + " " + Money.exact(bid) + profit + perHour(o.perHour), sellNet <= 0 ? Color.LIGHT_GRAY : sellNet - bid >= 0 ? MARK : BAD));
			}
			for (String label : new String[]{"Fast", "Normal", "Max", "Merch"})
			{
				ItemInfo.Option o = option(info.sell, label);
				if (o == null)
				{
					continue;
				}
				String profit = o.profitEach == null ? "" : ": " + Money.signed(Summary.gp(o.profitEach)) + " ea";
				c.left.add(new Line("Sell " + label + " " + Money.exact(Summary.gp(o.price)) + profit + perHour(o.perHour), Color.LIGHT_GRAY));
			}
		}

		// Right column: the times of day.
		List<ItemInfo.Daypart> parts = info.dayparts == null ? Collections.<ItemInfo.Daypart>emptyList() : info.dayparts;
		if (!parts.isEmpty())
		{
			c.right.add(new Line("Time of day: buy / sell", GOLD));
			ItemInfo.Daypart cheap = extreme(parts, true);
			ItemInfo.Daypart dear = extreme(parts, false);
			for (ItemInfo.Daypart d : parts)
			{
				String t = d.label + " " + (d.buy == null ? "-" : Money.shortGp(Summary.gp(d.buy))) + " / " + (d.sell == null ? "-" : Money.shortGp(Summary.gp(d.sell)));
				String mark = d == cheap && d == dear ? "  cheapest, best" : d == cheap ? "  cheapest" : d == dear ? "  best sell" : "";
				c.right.add(new Line(t + mark, mark.isEmpty() ? Color.LIGHT_GRAY : MARK));
			}
		}
		String day = lineStarting(info.lines, "Last 24h");
		if (day != null)
		{
			c.right.add(new Line(day, Color.LIGHT_GRAY));
		}
		return c;
	}

	/** The part of the day with the lowest buy (cheapest) or highest sell (best), or null. */
	private static ItemInfo.Daypart extreme(List<ItemInfo.Daypart> parts, boolean cheapest)
	{
		ItemInfo.Daypart best = null;
		for (ItemInfo.Daypart d : parts)
		{
			String v = cheapest ? d.buy : d.sell;
			if (v == null || Summary.gp(v) <= 0)
			{
				continue;
			}
			String bv = best == null ? null : cheapest ? best.buy : best.sell;
			if (best == null || (cheapest ? Summary.gp(v) < Summary.gp(bv) : Summary.gp(v) > Summary.gp(bv)))
			{
				best = d;
			}
		}
		return best;
	}

	private static ItemInfo.Option option(List<ItemInfo.Option> options, String label)
	{
		if (options == null)
		{
			return null;
		}
		for (ItemInfo.Option o : options)
		{
			if (label.equals(o.label))
			{
				return o;
			}
		}
		return null;
	}

	private static String perHour(double h)
	{
		return h > 0 ? " · ~" + (h >= 10 ? String.valueOf(Math.round(h)) : String.format("%.1f", h)) + "/h" : "";
	}

	private static String hours(double h)
	{
		if (h < 1)
		{
			return "~" + Math.max(5, Math.round(h * 60 / 5) * 5) + " min";
		}
		return h < 48 ? "~" + (h < 10 ? String.format("%.1f", h) : String.valueOf(Math.round(h))) + " h" : "2+ days";
	}

	private static String lineStarting(List<String> lines, String start)
	{
		for (String raw : lines == null ? Collections.<String>emptyList() : lines)
		{
			String l = ItemInfo.plain(raw);
			if (l.startsWith(start))
			{
				return l;
			}
		}
		return null;
	}

	private static String lineContaining(List<String> lines, String part)
	{
		for (String raw : lines == null ? Collections.<String>emptyList() : lines)
		{
			String l = ItemInfo.plain(raw);
			if (l.contains(part))
			{
				return l;
			}
		}
		return null;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		FlipperConfig cfg = plugin.config();
		if (!cfg.infoBox())
		{
			return null;
		}
		int item = plugin.selectedGeItem();
		if (item <= 0)
		{
			return null;
		}
		SavedOffer offer = plugin.selectedOffer();
		Columns cols = columns(plugin.itemInfo(item), offer, plugin.sellAdvice(item), offer == null ? null : plugin.profitPerItem(offer));
		Font font = TextFonts.of(cfg.textSize());
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		int lineH = fm.getHeight();

		// Where: own X/Y from the settings, else covering the chat window (owner 9 Nov), else bottom left of the game.
		Rectangle chat = chatBounds();
		boolean own = cfg.infoBoxX() > 0 || cfg.infoBoxY() > 0;
		int w = !own && chat != null ? chat.width - 8 : Math.max(cfg.infoBoxWidth(), 360);
		int maxH = !own && chat != null ? chat.height - 8 : 12 * lineH + 2 * PAD;
		int rows = Math.max(1, (maxH - 2 * PAD) / lineH - 1);
		List<Line> left = cols.left.size() > rows ? cols.left.subList(0, rows) : cols.left;
		List<Line> right = cols.right.size() > rows ? cols.right.subList(0, rows) : cols.right;
		int h = (1 + Math.max(left.size(), right.size())) * lineH + 2 * PAD;

		int x;
		int y;
		if (own)
		{
			x = cfg.infoBoxX();
			y = cfg.infoBoxY();
		}
		else if (chat != null)
		{
			x = chat.x + 4;
			y = chat.y + 4;
		}
		else
		{
			x = 8;
			y = plugin.canvasHeight() - h - 8;
		}

		// The left column gets what it needs (at most 60% of the box); the times of day the rest.
		int inner = w - 2 * PAD;
		int leftW = 0;
		for (Line l : left)
		{
			leftW = Math.max(leftW, fm.stringWidth(l.text));
		}
		leftW = right.isEmpty() ? inner : Math.min(leftW, inner * 6 / 10);
		int rightX = x + PAD + leftW + GAP;
		int rightW = x + w - PAD - rightX;

		g.setColor(BG);
		g.fillRect(x, y, w, h);
		g.setColor(BORDER);
		g.drawRect(x, y, w, h);
		int ty = y + PAD + fm.getAscent();
		draw(g, fm, cols.title, x + PAD, ty, inner);
		ty += lineH;
		for (int i = 0; i < Math.max(left.size(), right.size()); i++)
		{
			if (i < left.size())
			{
				draw(g, fm, left.get(i), x + PAD, ty, leftW);
			}
			if (i < right.size() && rightW > 40)
			{
				draw(g, fm, right.get(i), rightX, ty, rightW);
			}
			ty += lineH;
		}
		return new Dimension(w, h);
	}

	private static void draw(Graphics2D g, FontMetrics fm, Line l, int x, int y, int max)
	{
		String t = fit(l.text, fm, max);
		g.setColor(Color.BLACK);
		g.drawString(t, x + 1, y + 1);
		g.setColor(l.color);
		g.drawString(t, x, y);
	}

	private Rectangle chatBounds()
	{
		Widget chat = plugin.widget(CHATBOX_GROUP, 0);
		if (chat == null || chat.isHidden())
		{
			return null;
		}
		Rectangle r = chat.getBounds();
		return r == null || r.width <= 0 || r.height <= 0 ? null : r;
	}

	/** Cuts a line that is too wide with "…", so the box keeps its width. */
	private static String fit(String s, FontMetrics fm, int max)
	{
		if (fm.stringWidth(s) <= max)
		{
			return s;
		}
		String t = s;
		while (t.length() > 1 && fm.stringWidth(t + "…") > max)
		{
			t = t.substring(0, t.length() - 1);
		}
		return t + "…";
	}
}
