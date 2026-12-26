package com.osrsmerch.flipper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.PluginPanel;
import org.junit.Test;

/**
 * Owner 9 Nov ("kan je dat checken voordat ik elke keer moet herstarten"): builds the side panel with realistic data (long
 * names, a long GE history, sets), lays it out at the side-panel size and draws every tab to build/panel-*.png. The panel
 * must never ask for more than the side-panel width, whatever is in it.
 */
public class PanelRenderTest
{
	private static Summary.PriceLine line(String label, long price, long profit, double h)
	{
		Summary.PriceLine p = new Summary.PriceLine();
		p.label = label;
		p.price = Long.toString(price);
		p.profitEach = Long.toString(profit);
		p.ok = profit > 50_000;
		p.hours = h;
		p.perHour = 2;
		return p;
	}

	private static Summary.Pick pick(int id, String name, long buy, long sell, long net, int qty)
	{
		Summary.Pick p = new Summary.Pick();
		p.itemId = id;
		p.name = name;
		p.buy = Long.toString(buy);
		p.sell = Long.toString(sell);
		p.net = Long.toString(net);
		p.qty = qty;
		p.limit = qty;
		p.profit4h = Long.toString(net * qty);
		p.cost = Long.toString(buy * qty);
		p.perHour = 900;
		return p;
	}

	private static Summary summary()
	{
		Summary s = new Summary();
		s.generatedAt = System.currentTimeMillis() / 1000;
		s.pricesAt = s.generatedAt - 120;
		s.today = new Summary.Today();
		s.today.profit = "1584263";
		s.today.flips = 12;
		s.today.cost = "40000000";
		s.today.firstSaleAt = s.generatedAt - 6 * 3600;
		s.totalProfit = "8912000";
		s.potions = Arrays.asList(pick(6685, "Saradomin brew(4)", 9000, 9600, 408, 2000), pick(2434, "Prayer potion(4)", 8000, 8300, 134, 2000));
		s.bulk = Arrays.asList(pick(2503, "Black d'hide body", 7400, 7600, 48, 10000));
		Summary.SellAdvice a = new Summary.SellAdvice();
		a.itemId = 29424;
		a.name = "Sunfire fanatic armour set";
		a.quantity = 7;
		a.costEach = "3770747";
		a.set = true;
		a.minPrice = "3900000";
		a.pricesAt = s.generatedAt - 60;
		a.lastSaleAt = s.generatedAt - 600;
		a.options = Arrays.asList(line("Fast", 3_941_338, 92_000, 1.7), line("Normal", 3_943_539, 94_000, 2.3), line("Max", 3_943_995, 94_500, 3.8), line("Merch", 4_020_000, 169_000, 7.9));
		List<Summary.Daypart> parts = new ArrayList<>();
		String[] labels = {"Night", "Morning", "Afternoon", "Evening"};
		for (int i = 0; i < 4; i++)
		{
			Summary.Daypart d = new Summary.Daypart();
			d.label = labels[i];
			d.from = i * 6;
			d.buy = Long.toString(3_880_000 + i * 10_000);
			d.sell = Long.toString(3_960_000 + i * 12_000);
			d.profitEach = Long.toString(110_000 + i * 12_000);
			parts.add(d);
		}
		a.dayparts = parts;
		s.sellAdvice = Arrays.asList(a);
		Summary.FlipLine f = new Summary.FlipLine();
		f.itemId = 29684;
		f.name = "Guthixian temple teleport";
		f.quantity = 1489;
		f.profit = "49137";
		f.soldAt = s.generatedAt - 1200;
		s.lastFlips = Arrays.asList(f, f, f);
		Summary.SetLine set = new Summary.SetLine();
		set.setId = 29424;
		set.name = "Sunfire fanatic armour set";
		set.sets = 10;
		set.sold = 3;
		Summary.SetPiece p = new Summary.SetPiece();
		p.itemId = 28933;
		p.name = "Sunfire fanatic helm with a very long name to test cutting";
		p.have = 7;
		p.need = 7;
		p.paid = "745836";
		p.now = "723000";
		set.pieces = Arrays.asList(p, p, p);
		set.detail = Arrays.asList("🧩 Sunfire fanatic armour set · 10 sets · 3 of 10 sold", "✅ **Sunfire fanatic helm** 7/7 · paid 742,317 · now **755,968** · ~16/h traded", "", "Cost per set: **3,770,747** (what you paid + the rest at today's buy price)", "💰 **Price check** (what buyers paid in the last 6 hours):", "• **Fast: 3,942,774** → +93.2k per set", "✅ **Profitable**: +81.1k per set, +811k for 10.");
		set.costPerSet = "3770747";
		set.sellPerSet = "3865120";
		set.profitPerSet = "94373";
		s.sets = Arrays.asList(set);
		Summary.Recipe r = new Summary.Recipe();
		r.setId = 31142;
		r.name = "Eclipse Moon armour set";
		r.cost = "5076065";
		r.revenue = "5300000";
		r.profit = "223935";
		r.roi = 0.044;
		r.perLimit = 8;
		r.detail = Arrays.asList("🧩 Eclipse Moon armour set · 1 set", "⬜ **Eclipse Moon helm** 0/1 · now **832,222** · ~21/h traded", "Cost per set: **5,076,065**", "✅ **Profitable**: +200k per set, +200k for 1.");
		r.pieces = Arrays.asList(29010, 29004, 29007, 29000);
		r.pieceNames = Arrays.asList("Eclipse Moon helm", "Eclipse Moon chestplate", "Eclipse Moon tassets", "Eclipse atlatl");
		s.recipes = Arrays.asList(r, r);
		Summary.ItemLine it = new Summary.ItemLine();
		it.itemId = 31142;
		it.name = "Eclipse Moon armour set";
		it.quantity = 6;
		it.today = "833000";
		it.total = "1200000";
		s.items = Arrays.asList(it);
		return s;
	}

	private static PanelModel model()
	{
		List<OfferRow> offers = new ArrayList<>();
		offers.add(new OfferRow(0, Side.SELL, Phase.ACTIVE, 29684, "Guthixian temple teleport", 1476, 2000, 4100, 33L, System.currentTimeMillis() - 40 * 60_000));
		offers.add(new OfferRow(1, Side.SELL, Phase.ACTIVE, 29424, "Sunfire fanatic armour set", 2, 9, 3_944_000, null, System.currentTimeMillis() - 4 * 60_000));
		offers.add(new OfferRow(2, Side.BUY, Phase.ACTIVE, 28939, "Sunfire fanatic chausses", 0, 2, 1_850_000, null, System.currentTimeMillis() - 3 * 3600_000));
		PanelModel m = new PanelModel(null, true, true, offers, summary(), null, null, false);
		List<HistoryRow> h = new ArrayList<>();
		for (int i = 0; i < 25; i++)
		{
			h.add(new HistoryRow(29684 + i, "Guthixian temple teleport number " + i, i % 2 == 0 ? Side.SELL : Side.BUY, 100 + i, 410_000L + i));
		}
		m.history = h;
		m.historyStatus = new HashMap<>();
		m.historyStatus.put(h.get(1).key(), "added");
		m.favourites = new LinkedHashSet<>(Arrays.asList(29424, 29684));
		OfferTracker.Missed x = new OfferTracker.Missed(29007, Side.BUY, 0, 6);
		x.name = "Eclipse Moon tassets";
		m.missed = new ArrayList<>(Arrays.asList(x));
		return m;
	}

	@Test
	public void everyTabFitsTheSidePanel() throws Exception
	{
		new File("build").mkdirs();
		final FlipperPanel[] holder = new FlipperPanel[1];
		ItemInfo info = itemInfo();
		SwingUtilities.invokeAndWait(() -> holder[0] = new FlipperPanel(null, id -> info, p -> { }, id -> { }, id -> { }, row -> { }, gp -> { }, () -> { }, () -> { }, () -> { }, () -> { }));
		FlipperPanel panel = holder[0];
		PanelModel m = model();
		for (FlipperPanel.Tab t : FlipperPanel.Tab.values())
		{
			draw(panel, m, "panel-" + t.name().toLowerCase(), () -> panel.showTab(t));
		}
		// Owner 9 Nov: the item screen, an opened set and an opened recipe.
		draw(panel, m, "panel-item", () -> panel.openItem(29424));
		draw(panel, m, "panel-sets-open", () ->
		{
			panel.showTab(FlipperPanel.Tab.SETS);
			panel.openSet(29424);
			panel.openSet(31142);
		});
		m.history = new ArrayList<>();
		draw(panel, m, "panel-slots-buy", () -> panel.showTab(FlipperPanel.Tab.SLOTS));
	}

	private static void draw(FlipperPanel panel, PanelModel m, String name, Runnable setup) throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			panel.update(m);
			setup.run();
			panel.setSize(PluginPanel.PANEL_WIDTH, 900);
			layoutAll(panel);
		});
		Dimension pref = panel.getPreferredSize();
		assertEquals(name + " width", PluginPanel.PANEL_WIDTH, pref.width);
		assertTrue(name + " asks for a height", pref.height <= 0);
		BufferedImage img = new BufferedImage(PluginPanel.PANEL_WIDTH, 900, BufferedImage.TYPE_INT_RGB);
		SwingUtilities.invokeAndWait(() ->
		{
			Graphics2D g = img.createGraphics();
			panel.paint(g);
			g.dispose();
		});
		ImageIO.write(img, "png", new File("build/" + name + ".png"));
	}

	private static ItemInfo itemInfo()
	{
		ItemInfo i = new ItemInfo();
		i.itemId = 29424;
		i.name = "Sunfire fanatic armour set";
		i.lines = Arrays.asList("You have **7** at **3,770,747** each", "🧩 A piece of your **Sunfire fanatic armour set**: 7/9 in", "Now: buy **3,880,000** · sell **3,944,000**", "Last 24h: 3,850,000 – 3,990,000", "📊 ~4.3/h traded (last 24h)", "", "🛒 **To buy** (what sellers got, last 24h):", "• **Fast: 3,900,000** · ~3.1/h at this price or lower", "", "🕒 **By time of day** (last 3 days):", "🌅 Morning 06:00–12:00: buy **3,870,000** (~2.1/h) · sell **4,012,408** (~1.2/h) ← cheapest buy, best sell");
		ItemInfo.Option fast = new ItemInfo.Option();
		fast.label = "Fast";
		fast.price = "3900000";
		ItemInfo.Option cheap = new ItemInfo.Option();
		cheap.label = "Cheap";
		cheap.price = "3850000";
		ItemInfo.Option normal = new ItemInfo.Option();
		normal.label = "Normal";
		normal.price = "3943539";
		i.buy = Arrays.asList(fast, cheap);
		i.sell = Arrays.asList(normal);
		return i;
	}

	private static void layoutAll(java.awt.Container c)
	{
		c.doLayout();
		for (java.awt.Component k : c.getComponents())
		{
			if (k instanceof java.awt.Container)
			{
				layoutAll((java.awt.Container) k);
			}
		}
		c.validate();
	}
}
