package com.osrsmerch.flipper;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import net.runelite.api.Client;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/**
 * Shows only (owner 8 Nov: "kleurtjes om de vakken heen, synchroon met de huidige prijzen, zoals in DC"): a coloured border
 * around each sell offer in the Grand Exchange window and its profit each at your price, from the bot's numbers (the same
 * Fast / Normal / Max as Discord). Green: your price is at or under Normal, so it sells soon. Orange: up to Max, it may wait.
 * Red: a loss, below the bot's minimum, or above what buyers paid. Hovering a slot shows the prices. Nothing is clicked or
 * changed in the game.
 */
final class GeProfitOverlay extends Overlay
{
	private static final int GE_GROUP = 465;
	private static final int FIRST_SLOT_CHILD = 7;
	private static final Color GREEN = new Color(0, 200, 83);
	private static final Color ORANGE = new Color(255, 152, 31);
	private static final Color RED = new Color(230, 50, 50);

	private final Client client;
	private final FlipperPlugin plugin;
	private final TooltipManager tooltipManager;

	GeProfitOverlay(Client client, FlipperPlugin plugin, TooltipManager tooltipManager)
	{
		this.client = client;
		this.plugin = plugin;
		this.tooltipManager = tooltipManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	/** How a sell price stands against the bot's prices for that item. */
	static Color verdict(long price, long profitEach, Summary.SellAdvice a)
	{
		if (profitEach < 0 || (a != null && price < Summary.gp(a.minPrice)))
		{
			return RED;
		}
		if (a == null)
		{
			return profitEach > 0 ? GREEN : null;
		}
		long normal = 0;
		long max = 0;
		for (Summary.PriceLine p : a.options)
		{
			long v = Summary.gp(p.price);
			if ("Normal".equals(p.label))
			{
				normal = v;
			}
			if ("Max".equals(p.label) || "Merch".equals(p.label))
			{
				max = Math.max(max, v);
			}
		}
		if (normal > 0 && price <= normal)
		{
			return GREEN;
		}
		if (max > 0 && price <= max)
		{
			return ORANGE;
		}
		return normal == 0 && max == 0 ? GREEN : RED;
	}

	/** The font of the profit text in the slots, from the "Text size" setting (owner 9 Nov). */
	private java.awt.Font slotFont = FontManager.getRunescapeSmallFont();

	@Override
	public Dimension render(Graphics2D g)
	{
		if (!plugin.config().colorSlots())
		{
			return null;
		}
		slotFont = TextFonts.of(plugin.config().textSize());
		GrandExchangeOffer[] offers = client.getGrandExchangeOffers();
		if (offers == null)
		{
			return null;
		}
		net.runelite.api.Point mouse = client.getMouseCanvasPosition();
		for (int slot = 0; slot < offers.length; slot++)
		{
			Widget w = client.getWidget(GE_GROUP, FIRST_SLOT_CHILD + slot);
			if (w == null || w.isHidden())
			{
				continue;
			}
			SavedOffer o = SavedOffer.from(offers[slot]);
			if (o.getPhase() == Phase.EMPTY || o.getPrice() <= 0)
			{
				continue;
			}
			ItemInfo info = plugin.itemInfo(o.getItemId());
			Rectangle b = w.getBounds();
			if (o.getSide() == Side.BUY)
			{
				// Owner 9 Nov: buy offers get a colour and the prices too.
				Long buyProfit = buyProfitEach(o, info);
				Color bc = buyVerdict(o.getPrice(), buyProfit, info);
				if (bc != null)
				{
					outline(g, b, bc, buyProfit == null ? null : Money.signed(buyProfit));
				}
				if (info != null && mouse != null && b.contains(mouse.getX(), mouse.getY()) && !client.isMenuOpen())
				{
					tooltipManager.add(new Tooltip(buyTooltip(o, buyProfit, info)));
				}
				continue;
			}
			Summary.SellAdvice a = plugin.sellAdvice(o.getItemId());
			Long each = plugin.profitPerItem(o);
			if (each == null && a != null)
			{
				each = Tax.afterTax(o.getItemId(), o.getPrice()) - Summary.gp(a.costEach);
			}
			if (each == null && info != null && info.held != null)
			{
				each = Tax.afterTax(o.getItemId(), o.getPrice()) - Summary.gp(info.held.costEach);
			}
			if (each == null)
			{
				continue;
			}
			Color c = verdict(o.getPrice(), each, a);
			if (c == null)
			{
				continue;
			}
			// Owner 9 Nov: only the outline, no fill ("lijntjes hoeven niet dikker, gwn alleen de outlining").
			g.setColor(c);
			g.setStroke(new BasicStroke(2f));
			g.drawRect(b.x + 1, b.y + 1, b.width - 3, b.height - 3);
			// The profit each at your price, in the free corner next to "Sell".
			String txt = Money.signed(each);
			g.setFont(slotFont);
			FontMetrics fm = g.getFontMetrics();
			int tx = b.x + b.width - fm.stringWidth(txt) - 5;
			int ty = b.y + fm.getAscent() + 4;
			g.setColor(Color.BLACK);
			g.drawString(txt, tx + 1, ty + 1);
			g.setColor(c);
			g.drawString(txt, tx, ty);
			if (mouse != null && b.contains(mouse.getX(), mouse.getY()) && !client.isMenuOpen())
			{
				tooltipManager.add(new Tooltip(a == null && info != null ? sellInfoTooltip(o, each, info) : tooltip(o, each, a)));
			}
		}
		return null;
	}

	/** Sell slot of an item the summary has no advice for (e.g. not on your list as held): the item screen's sell prices. */
	static String sellInfoTooltip(SavedOffer o, long each, ItemInfo info)
	{
		StringBuilder s = new StringBuilder("OSRS Flipping</br>Your price ").append(Money.exact(o.getPrice())).append(": ")
			.append(col(each >= 0 ? GREEN : RED)).append(Money.signed(each)).append(" ea<col=ffffff>");
		for (ItemInfo.Option x : info.sell)
		{
			s.append("</br>").append(x.label).append(" ").append(Money.exact(Summary.gp(x.price)))
				.append(x.profitEach == null ? "" : ": " + Money.signed(Summary.gp(x.profitEach)) + " ea");
		}
		return s.toString();
	}

	/** The coloured outline of a slot with an optional text in the free top-right corner. */
	private void outline(Graphics2D g, Rectangle b, Color c, String txt)
	{
		g.setColor(c);
		g.setStroke(new BasicStroke(2f));
		g.drawRect(b.x + 1, b.y + 1, b.width - 3, b.height - 3);
		if (txt == null)
		{
			return;
		}
		g.setFont(slotFont);
		FontMetrics fm = g.getFontMetrics();
		int tx = b.x + b.width - fm.stringWidth(txt) - 5;
		int ty = b.y + fm.getAscent() + 4;
		g.setColor(Color.BLACK);
		g.drawString(txt, tx + 1, ty + 1);
		g.setColor(c);
		g.drawString(txt, tx, ty);
	}

	/** What one piece would earn when bought at your bid and sold at the bot's Normal sell price after tax; null when unknown. */
	static Long buyProfitEach(SavedOffer o, ItemInfo info)
	{
		long normal = info == null ? 0 : ItemInfo.price(info.sell, "Normal");
		return normal > 0 ? Tax.afterTax(o.getItemId(), normal) - o.getPrice() : null;
	}

	/**
	 * How a buy offer stands (owner 9 Nov): red when selling at Normal would lose money or the bid is under what even the
	 * cheapest sellers got (it will hardly fill); green at or above the Fast bid (fills soon); orange in between (cheap, may wait).
	 */
	static Color buyVerdict(long bid, Long profitEach, ItemInfo info)
	{
		if (info == null)
		{
			return null;
		}
		if (profitEach != null && profitEach < 0)
		{
			return RED;
		}
		long fast = ItemInfo.price(info.buy, "Fast");
		long cheap = ItemInfo.price(info.buy, "Cheap");
		if (fast > 0 && bid >= fast)
		{
			return GREEN;
		}
		if (cheap > 0 && bid >= cheap)
		{
			return ORANGE;
		}
		return cheap > 0 ? RED : null;
	}

	/** The bot's buy prices for the hovered buy slot. */
	static String buyTooltip(SavedOffer o, Long profitEach, ItemInfo info)
	{
		StringBuilder s = new StringBuilder("OSRS Flipping</br>Your bid ").append(Money.exact(o.getPrice()));
		if (profitEach != null)
		{
			s.append(": ").append(col(profitEach >= 0 ? GREEN : RED)).append(Money.signed(profitEach)).append(" ea at Normal<col=ffffff>");
		}
		for (ItemInfo.Option b : info.buy)
		{
			s.append("</br>Buy ").append(b.label).append(" ").append(Money.exact(Summary.gp(b.price))).append(" · ~").append(Math.round(b.perHour)).append("/h");
		}
		for (ItemInfo.Option x : info.sell)
		{
			if ("Normal".equals(x.label) || "Merch".equals(x.label))
			{
				s.append("</br>Sell ").append(x.label).append(" ").append(Money.exact(Summary.gp(x.price)));
			}
		}
		return s.toString();
	}

	private static String col(Color c)
	{
		return String.format("<col=%02x%02x%02x>", c.getRed(), c.getGreen(), c.getBlue());
	}

	/** The same prices as Discord, for the hovered slot. */
	static String tooltip(SavedOffer o, long each, Summary.SellAdvice a)
	{
		int left = Math.max(0, o.getTotalQuantity() - o.getQuantitySold());
		StringBuilder s = new StringBuilder("OSRS Flipping</br>");
		Color yours = each >= 0 ? GREEN : RED;
		s.append("Your price ").append(Money.exact(o.getPrice())).append(": ").append(col(yours)).append(Money.signed(each)).append(" ea, ")
			.append(Money.signed(each * (long) Math.max(1, left))).append("<col=ffffff>");
		if (a == null)
		{
			return s.toString();
		}
		s.append("</br>Cost ").append(Money.exact(Summary.gp(a.costEach))).append(" each");
		for (Summary.PriceLine p : a.options)
		{
			long pe = Summary.gp(p.profitEach);
			s.append("</br>").append(p.label).append(" ").append(Money.exact(Summary.gp(p.price))).append(": ")
				.append(col(p.ok ? (pe >= 0 ? GREEN : RED) : Color.GRAY)).append(Money.signed(pe)).append(" ea<col=ffffff>")
				.append(p.hours == null ? "" : " · " + hours(p.hours));
		}
		s.append("</br>").append(a.set ? "Least for +50k/set: " : "Break-even: ").append(Money.exact(Summary.gp(a.minPrice)));
		return s.toString();
	}

	private static String hours(double h)
	{
		if (h < 1)
		{
			return "~" + Math.max(5, Math.round(h * 60 / 5) * 5) + " min";
		}
		return h < 48 ? "~" + (h < 10 ? String.format("%.1f", h) : String.valueOf(Math.round(h))) + " h" : "2+ days";
	}
}
