package com.osrsmerch.flipper;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * The side panel, with four tabs (owner 8 Nov: "doe het zoals die fotos"): Slots (a card per GE slot with the item, a fill
 * bar, the profit at your price and a "?" for the sell prices), Flips, Sets and Stats. It only draws a {@link PanelModel};
 * nothing here touches the game or the network. Call {@link #update} from any thread: it hops to the Swing thread itself.
 */
final class FlipperPanel extends PluginPanel
{
	static final String DISCLAIMER = "Not affiliated with Jagex. RuneScape and Old School RuneScape are trademarks of Jagex Limited. "
		+ "This plugin only reads and shows; you do every action in the game yourself.";

	private static final Color GREEN = ColorScheme.PROGRESS_COMPLETE_COLOR;
	private static final Color RED = ColorScheme.PROGRESS_ERROR_COLOR;
	private static final Color ORANGE = ColorScheme.PROGRESS_INPROGRESS_COLOR;
	private static final Color GOLD = new Color(255, 200, 61);
	private static final Color SELL_BG = new Color(48, 60, 64);
	private static final Color BUY_BG = new Color(64, 52, 46);
	private static final Color CARD_BG = ColorScheme.DARKER_GRAY_COLOR;
	private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

	enum Tab
	{
		SLOTS("Slots"), FLIPS("Flips"), OWNED("Owned"), SETS("Sets"), STATS("Stats");

		final String label;

		Tab(String label)
		{
			this.label = label;
		}
	}

	private final JPanel content = new JPanel();
	private final ItemManager itemManager;
	private final Consumer<Long> onBudget;
	private final Consumer<Integer> onFavourite;
	private final Consumer<HistoryRow> onAddHistory;
	private final Runnable onRetry;
	private final Runnable onClearParked;
	private final Runnable onSendHeld;
	private final Runnable onDropHeld;
	private String budgetText = "";
	private Tab tab = Tab.SLOTS;
	private PanelModel last;
	/** Items whose "?" (sell prices) is open. */
	private final Set<Integer> open = new HashSet<>();
	/** Sets (by set id) opened in the Sets tab. */
	private final Set<Integer> openSets = new HashSet<>();
	/** The item screen being shown (item id), or -1; "Back" returns to the tab. */
	private int itemView = -1;
	private final java.util.function.IntFunction<ItemInfo> itemLookup;
	private final Consumer<String> onPeriod;
	private final Consumer<Integer> onTrack;
	private static final String[] TOTAL_LABELS = {"Today", "7 days", "30 days", "All time"};
	private static final String[] TOTAL_KEYS = {"today", "7d", "30d", "all"};
	private int totalIndex = 0;
	/** An update that arrived while you were typing; drawn when you leave the field (owner 9 Nov: typing kept losing focus). */
	private PanelModel pending;

	FlipperPanel(ItemManager itemManager, Consumer<Integer> onFavourite, Consumer<HistoryRow> onAddHistory, Consumer<Long> onBudget, Runnable onRetry, Runnable onClearParked, Runnable onSendHeld, Runnable onDropHeld)
	{
		this(itemManager, id -> null, p -> { }, id -> { }, onFavourite, onAddHistory, onBudget, onRetry, onClearParked, onSendHeld, onDropHeld);
	}

	FlipperPanel(ItemManager itemManager, java.util.function.IntFunction<ItemInfo> itemLookup, Consumer<String> onPeriod, Consumer<Integer> onTrack, Consumer<Integer> onFavourite, Consumer<HistoryRow> onAddHistory, Consumer<Long> onBudget, Runnable onRetry, Runnable onClearParked, Runnable onSendHeld, Runnable onDropHeld)
	{
		super(false);
		this.itemManager = itemManager;
		this.itemLookup = itemLookup;
		this.onPeriod = onPeriod;
		this.onTrack = onTrack;
		this.onFavourite = onFavourite;
		this.onAddHistory = onAddHistory;
		this.onBudget = onBudget;
		this.onRetry = onRetry;
		this.onClearParked = onClearParked;
		this.onSendHeld = onSendHeld;
		this.onDropHeld = onDropHeld;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		content.setBackground(ColorScheme.DARK_GRAY_COLOR);
		content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		// Owner 9 Nov ("me client werd facking groot" on the GE history): the panel scrolls itself, so a long list never
		// makes RuneLite taller or wider.
		JPanel holder = new WidthTracking();
		holder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		holder.add(content, BorderLayout.NORTH);
		javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(holder, javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(BorderFactory.createEmptyBorder());
		scroll.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
		scroll.getVerticalScrollBar().setUnitIncrement(16);
		scroll.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
		add(scroll, BorderLayout.CENTER);
		update(new PanelModel(null, false, false, null, null, null, null, false));
	}

	/**
	 * Owner 9 Nov ("mijn runelite wordt te groot"): the panel never asks for more than RuneLite's side-panel width; a long
	 * line is cut with "…" instead of widening the client.
	 */
	@Override
	public Dimension getPreferredSize()
	{
		// Never taller or wider than what RuneLite gives the side panel: the scroll pane handles the rest.
		return new Dimension(PANEL_WIDTH, 0);
	}

	/** A label that may be narrower than its text (it then ends in "…"), so it never pushes the panel wider. */
	private static JLabel shrink(JLabel l)
	{
		int h = l.getPreferredSize().height;
		l.setMinimumSize(new Dimension(0, h));
		l.setPreferredSize(new Dimension(0, h));
		l.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
		l.setAlignmentX(LEFT_ALIGNMENT);
		l.setToolTipText(l.getText());
		return l;
	}

	void update(PanelModel m)
	{
		if (!SwingUtilities.isEventDispatchThread())
		{
			SwingUtilities.invokeLater(() -> update(m));
			return;
		}
		// While you type in a field, nothing is redrawn (that took the cursor away every second); it catches up afterwards.
		java.awt.Component focus = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
		if (focus instanceof JTextField && SwingUtilities.isDescendingFrom(focus, content))
		{
			pending = m;
			return;
		}
		pending = null;
		last = m;
		content.removeAll();
		content.add(title(m));
		content.add(tabBar());
		content.add(periodBar(m));
		content.add(Box.createVerticalStrut(8));
		if (m.link != null && m.link.status == OfferOutbox.Status.HELD)
		{
			content.add(heldCard(m.link.heldMessages));
		}
		if (itemView > 0)
		{
			content.add(itemScreen(itemView));
			content.add(Box.createVerticalStrut(8));
			content.add(text(DISCLAIMER, ColorScheme.LIGHT_GRAY_COLOR, true));
			content.revalidate();
			content.repaint();
			return;
		}
		switch (tab)
		{
			case OWNED:
				content.add(ownedCard(m));
				break;
			case SLOTS:
				if (needsLinkCard(m))
				{
					content.add(linkCard(m));
				}
				if (!m.missed.isEmpty())
				{
					content.add(missedCard(m));
				}
				if (!m.history.isEmpty())
				{
					content.add(historyCard(m));
				}
				addSlotCards(m);
				break;
			case FLIPS:
				if (!m.history.isEmpty())
				{
					content.add(historyCard(m));
				}
				if (!m.favourites.isEmpty())
				{
					content.add(favouritesCard(m));
				}
				content.add(flipsCard(m));
				content.add(holdingCard(m));
				content.add(adviceCard(m));
				break;
			case SETS:
				addSetCards(m);
				content.add(recipesCard(m));
				// Owner 9 Nov: under Recipes the top 10 potions, then the top 10 bulk items, each with "?".
				content.add(picksCard("POTIONS (TOP 10)", m.summary, m.summary == null ? null : m.summary.potions));
				content.add(picksCard("BULK (TOP 10)", m.summary, m.summary == null ? null : m.summary.bulk));
				break;
			default:
				content.add(totalCard(m));
				content.add(itemsCard(m));
				content.add(linkCard(m));
				break;
		}
		content.add(Box.createVerticalStrut(8));
		content.add(text(DISCLAIMER, ColorScheme.LIGHT_GRAY_COLOR, true));
		content.revalidate();
		content.repaint();
	}

	/** The scrolled content always takes the visible width (only scrolls up and down), so nothing runs off the right. */
	private static final class WidthTracking extends JPanel implements javax.swing.Scrollable
	{
		WidthTracking()
		{
			super(new BorderLayout());
		}

		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d)
		{
			return 16;
		}

		@Override
		public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d)
		{
			return r.height;
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return false;
		}
	}

	/** Draws the update that waited while you were typing. */
	private void catchUp()
	{
		PanelModel p = pending;
		if (p != null)
		{
			java.awt.Component focus = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
			if (!(focus instanceof JTextField && SwingUtilities.isDescendingFrom(focus, content)))
			{
				update(p);
			}
		}
	}

	/** For tests: switch tab without a click. */
	void showTab(Tab t)
	{
		tab = t;
		itemView = -1;
		redraw();
	}

	/** For tests and clicks: open the item screen of an item. */
	void openItem(int itemId)
	{
		itemView = itemId;
		redraw();
	}

	/** For tests: open a set in the Sets tab. */
	void openSet(int setId)
	{
		openSets.add(setId);
		redraw();
	}

	/** Owner 9 Nov, option B: the period for Merch and time of day (Fast/Normal/Max stay as in Discord). */
	private Component periodBar(PanelModel m)
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		row.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
		JLabel l = new JLabel("Period (Merch, time of day)");
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		row.add(shrink(l), BorderLayout.CENTER);
		javax.swing.JComboBox<String> box = new javax.swing.JComboBox<>(FlipperPlugin.PERIODS);
		box.setSelectedItem(m.period);
		box.setFocusable(false);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.addActionListener(e ->
		{
			Object v = box.getSelectedItem();
			if (v != null && !v.equals(m.period))
			{
				onPeriod.accept(v.toString());
			}
		});
		row.add(box, BorderLayout.EAST);
		return row;
	}

	/** Makes a row open the item screen when clicked (owner 9 Nov: one item screen from Slots, Owned and Sets). */
	private <T extends java.awt.Component> T clickable(T c, int itemId)
	{
		c.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		c.addMouseListener(new java.awt.event.MouseAdapter()
		{
			@Override
			public void mouseClicked(java.awt.event.MouseEvent e)
			{
				openItem(itemId);
			}
		});
		return c;
	}

	/** The item screen: the bot's lines for this item (the same as Discord), and a way back. */
	private Component itemScreen(int itemId)
	{
		ItemInfo info = itemLookup.apply(itemId);
		JPanel c = card(null, SELL_BG, GOLD);
		JPanel top = new JPanel(new BorderLayout(4, 0));
		top.setOpaque(false);
		top.setAlignmentX(LEFT_ALIGNMENT);
		top.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
		JButton back = new JButton("← Back");
		back.setFocusable(false);
		back.setFont(FontManager.getRunescapeSmallFont());
		back.setMargin(new java.awt.Insets(1, 4, 1, 4));
		back.addActionListener(e ->
		{
			itemView = -1;
			redraw();
		});
		top.add(back, BorderLayout.WEST);
		c.add(top);
		c.add(Box.createVerticalStrut(4));
		c.add(itemRow(itemId, 1, info == null ? "Item " + itemId : info.name, null, null, Color.WHITE));
		if (info == null)
		{
			c.add(text("Asking the bot…", ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		for (String raw : info.lines)
		{
			String line = ItemInfo.plain(raw);
			if (line.isEmpty())
			{
				c.add(Box.createVerticalStrut(4));
				continue;
			}
			Color col = line.contains("cheapest buy") || line.contains("best sell") ? GREEN : line.startsWith("You have") || line.startsWith("Now:") ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR;
			c.add(text(line, col, true));
		}
		return done(c);
	}

	/** Owned (owner 9 Nov): everything you hold, set pieces under their set; click a row for the item screen. */
	private Component ownedCard(PanelModel m)
	{
		JPanel c = card("OWNED");
		Summary s = m.summary;
		List<Summary.SellAdvice> held = s == null || s.sellAdvice == null ? Collections.emptyList() : s.sellAdvice;
		if (held.isEmpty())
		{
			c.add(text(s == null ? "Waiting for the bot." : "You don't hold anything the bot tracks.", ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		java.util.Map<Integer, String> pieceOf = new java.util.HashMap<>();
		if (s.sets != null)
		{
			for (Summary.SetLine set : s.sets)
			{
				for (Summary.SetPiece p : set.pieces)
				{
					pieceOf.put(p.itemId, set.name);
				}
			}
		}
		java.util.Map<String, List<Summary.SellAdvice>> groups = new java.util.LinkedHashMap<>();
		for (Summary.SellAdvice a : held)
		{
			groups.computeIfAbsent(pieceOf.getOrDefault(a.itemId, ""), k -> new java.util.ArrayList<>()).add(a);
		}
		for (java.util.Map.Entry<String, List<Summary.SellAdvice>> g : groups.entrySet())
		{
			if (!g.getKey().isEmpty())
			{
				c.add(Box.createVerticalStrut(4));
				c.add(text("Set: " + g.getKey(), ORANGE, true));
			}
			for (Summary.SellAdvice a : g.getValue())
			{
				long cost = Summary.gp(a.costEach);
				long normal = 0;
				for (Summary.PriceLine p : a.options)
				{
					if ("Normal".equals(p.label))
					{
						normal = Summary.gp(p.price);
					}
				}
				Long now = normal > 0 ? Tax.afterTax(a.itemId, normal) - cost : null;
				String right = now == null ? null : Money.signed(now * (long) a.quantity);
				c.add(clickable(itemRow(a.itemId, a.quantity, a.name, "×" + a.quantity + " · cost " + Money.shortGp(cost) + (normal > 0 ? " · now " + Money.shortGp(normal) : ""), right, now == null ? Color.WHITE : profitColor(now)), a.itemId));
			}
		}
		c.add(text("Click an item for its prices.", ColorScheme.LIGHT_GRAY_COLOR, true));
		return done(c);
	}

	/** The bot's set screen (the same as 🧩 My sets in Discord), shown when a set is opened. */
	private void addSetDetail(JPanel c, List<String> detail)
	{
		if (detail == null || detail.isEmpty())
		{
			return;
		}
		c.add(Box.createVerticalStrut(4));
		for (int i = 1; i < detail.size(); i++)
		{
			String raw = detail.get(i) == null ? "" : detail.get(i);
			String line = ItemInfo.plain(raw);
			if (line.isEmpty())
			{
				c.add(Box.createVerticalStrut(3));
				continue;
			}
			Color col = raw.startsWith("✅") ? GREEN : raw.startsWith("⏳") || raw.startsWith("🟡") ? ORANGE : ColorScheme.LIGHT_GRAY_COLOR;
			c.add(text(line, col, true));
		}
	}

	/** A set header that opens or closes the set. */
	/** A row that opens (or closes) the set when clicked. */
	private Component opensSet(JPanel row, int setId)
	{
		row.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		row.setToolTipText("Open: the pieces of this set, each with what to bid");
		row.addMouseListener(new java.awt.event.MouseAdapter()
		{
			@Override
			public void mouseClicked(java.awt.event.MouseEvent e)
			{
				if (!openSets.remove(setId))
				{
					openSets.add(setId);
				}
				redraw();
			}
		});
		return row;
	}

	/** "bid 857k · ~5.1/h" from the bot's Normal buy price, or a wait text while it is fetched. */
	static String bidLine(ItemInfo info)
	{
		if (info == null || info.buy == null)
		{
			return "asking the bot…";
		}
		for (ItemInfo.Option o : info.buy)
		{
			if ("Normal".equals(o.label))
			{
				return "bid " + Money.shortGp(Summary.gp(o.price)) + (o.perHour > 0 ? String.format(" · ~%.1f/h", o.perHour) : "");
			}
		}
		return "no buy price yet";
	}

	/** An item row with the "?" button (item screen) on the right. */
	private Component withInfo(Component itemRow, int itemId)
	{
		JPanel line = new JPanel(new BorderLayout(4, 0));
		line.setOpaque(false);
		line.setAlignmentX(LEFT_ALIGNMENT);
		line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
		line.add(itemRow, BorderLayout.CENTER);
		line.add(infoButton(itemId), BorderLayout.EAST);
		return line;
	}

	private Component setToggle(int setId, String name, String right)
	{
		boolean isOpen = openSets.contains(setId);
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
		JLabel l = new JLabel((isOpen ? "▾ " : "▸ ") + name);
		l.setFont(FontManager.getRunescapeBoldFont());
		l.setForeground(GOLD);
		row.add(shrink(l), BorderLayout.CENTER);
		if (right != null)
		{
			JLabel r = new JLabel(right);
			r.setFont(FontManager.getRunescapeSmallFont());
			r.setForeground(Color.WHITE);
			row.add(r, BorderLayout.EAST);
		}
		row.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		row.setToolTipText(isOpen ? "Close" : "Open: prices, pieces and the set screen from Discord");
		row.addMouseListener(new java.awt.event.MouseAdapter()
		{
			@Override
			public void mouseClicked(java.awt.event.MouseEvent e)
			{
				if (!openSets.remove(setId))
				{
					openSets.add(setId);
				}
				redraw();
			}
		});
		return row;
	}

	private void redraw()
	{
		if (last != null)
		{
			update(last);
		}
	}

	// ---- header and tabs

	private Component title(PanelModel m)
	{
		JPanel row = new JPanel(new BorderLayout());
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		JLabel l = new JLabel("OSRS Flipping");
		l.setFont(FontManager.getRunescapeBoldFont());
		l.setForeground(Color.WHITE);
		row.add(l, BorderLayout.WEST);
		Color dot = linkColor(m);
		JLabel status = new JLabel(dot == GREEN ? "● linked" : dot == RED ? "● link" : "● ...");
		status.setFont(FontManager.getRunescapeSmallFont());
		status.setForeground(dot);
		row.add(status, BorderLayout.EAST);
		row.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
		return row;
	}

	private Component tabBar()
	{
		JPanel row = new JPanel(new GridLayout(1, Tab.values().length, 2, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		for (Tab t : Tab.values())
		{
			JButton b = new JButton(t.label);
			b.setFocusable(false);
			b.setFont(FontManager.getRunescapeSmallFont());
			b.setForeground(t == tab ? GOLD : ColorScheme.LIGHT_GRAY_COLOR);
			b.setBackground(t == tab ? CARD_BG : ColorScheme.DARK_GRAY_COLOR);
			b.setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, t == tab ? GOLD : CARD_BG));
			b.addActionListener(e ->
			{
				tab = t;
				redraw();
			});
			row.add(b);
		}
		return row;
	}

	// ---- building blocks

	private JPanel card(String heading)
	{
		return card(heading, CARD_BG, ColorScheme.BRAND_ORANGE);
	}

	private JPanel card(String heading, Color bg, Color headColor)
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBackground(bg);
		p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(bg.brighter(), 1), BorderFactory.createEmptyBorder(6, 8, 6, 8)));
		p.setAlignmentX(LEFT_ALIGNMENT);
		if (heading != null)
		{
			JLabel h = new JLabel(heading);
			h.setFont(FontManager.getRunescapeBoldFont());
			h.setForeground(headColor);
			h.setAlignmentX(LEFT_ALIGNMENT);
			p.add(h);
			p.add(Box.createVerticalStrut(4));
		}
		JPanel outer = new JPanel(new BorderLayout());
		outer.setBackground(ColorScheme.DARK_GRAY_COLOR);
		outer.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
		outer.setAlignmentX(LEFT_ALIGNMENT);
		outer.add(p, BorderLayout.CENTER);
		cards.put(p, outer);
		return p;
	}

	private final java.util.Map<JPanel, JPanel> cards = new java.util.IdentityHashMap<>();

	private Component done(JPanel p)
	{
		return cards.remove(p);
	}

	private static JLabel text(String s, Color c, boolean small)
	{
		JLabel l = new JLabel("<html><body style='width:135px'>" + escape(s) + "</body></html>");
		l.setFont(small ? FontManager.getRunescapeSmallFont() : FontManager.getRunescapeFont());
		l.setForeground(c);
		l.setAlignmentX(LEFT_ALIGNMENT);
		return l;
	}

	private static String escape(String s)
	{
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static JPanel pair(String left, String right, Color rightColor)
	{
		JPanel p = new JPanel(new BorderLayout());
		p.setOpaque(false);
		p.setAlignmentX(LEFT_ALIGNMENT);
		JLabel l = new JLabel(left);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		JLabel r = new JLabel(right);
		r.setFont(FontManager.getRunescapeSmallFont());
		r.setForeground(rightColor);
		p.add(shrink(l), BorderLayout.CENTER);
		p.add(r, BorderLayout.EAST);
		// Full width in a card, so the label starts at the left edge (it was centred in the Stats card).
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height + 2));
		return p;
	}

	/** An item row: icon, name (and a small line under it), and a value on the right. */
	private JPanel itemRow(int itemId, int qty, String name, String sub, String right, Color rightColor)
	{
		JPanel p = new JPanel(new BorderLayout(6, 0));
		p.setOpaque(false);
		p.setAlignmentX(LEFT_ALIGNMENT);
		p.add(icon(itemId, qty), BorderLayout.WEST);
		JPanel mid = new JPanel();
		mid.setOpaque(false);
		mid.setLayout(new BoxLayout(mid, BoxLayout.Y_AXIS));
		JLabel n = new JLabel(name);
		n.setFont(FontManager.getRunescapeSmallFont());
		n.setForeground(Color.WHITE);
		mid.add(shrink(n));
		if (sub != null)
		{
			JLabel s = new JLabel(sub);
			s.setFont(FontManager.getRunescapeSmallFont());
			s.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			mid.add(shrink(s));
		}
		p.add(mid, BorderLayout.CENTER);
		if (right != null)
		{
			JLabel r = new JLabel(right);
			r.setFont(FontManager.getRunescapeSmallFont());
			r.setForeground(rightColor);
			p.add(r, BorderLayout.EAST);
		}
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
		return p;
	}

	private JLabel icon(int itemId, int qty)
	{
		JLabel l = new JLabel();
		l.setPreferredSize(new Dimension(36, 32));
		l.setHorizontalAlignment(SwingConstants.CENTER);
		if (itemManager != null && itemId > 0)
		{
			itemManager.getImage(itemId, Math.max(1, qty), qty > 1).addTo(l);
		}
		return l;
	}

	private static Color profitColor(long v)
	{
		return v > 0 ? GREEN : v < 0 ? RED : Color.WHITE;
	}

	private static JButton button(String label, Runnable action)
	{
		JButton b = new JButton(label);
		b.setFocusable(false);
		b.addActionListener(e -> action.run());
		return b;
	}

	private static String hours(Double h)
	{
		if (h == null)
		{
			return "rarely";
		}
		if (h < 1)
		{
			return "~" + Math.max(5, Math.round(h * 60 / 5) * 5) + " min";
		}
		return h < 48 ? "~" + (h < 10 ? String.format("%.1f", h) : String.valueOf(Math.round(h))) + " h" : "2+ days";
	}

	/** Owner 9 Nov: when the GE prices behind a block were last refreshed; orange once older than 10 minutes. */
	static JLabel freshLine(Summary s)
	{
		Long at = s == null ? null : s.pricesAt;
		boolean old = at == null || System.currentTimeMillis() / 1000 - at > 600;
		JLabel l = text(at == null ? "Prices: not refreshed yet" : "Prices refreshed " + clock(at) + (old ? " (old)" : ""), old ? ORANGE : ColorScheme.LIGHT_GRAY_COLOR, true);
		l.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
		return l;
	}

	private static String clock(Long epochSec)
	{
		return epochSec == null ? "?" : HHMM.format(Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()));
	}

	// ---- link

	private static Color linkColor(PanelModel m)
	{
		OfferOutbox.View v = m.link;
		if (!m.sendingEnabled || v == null || v.status == OfferOutbox.Status.OFF)
		{
			return ColorScheme.LIGHT_GRAY_COLOR;
		}
		switch (v.status)
		{
			case LINK_EXPIRED:
				return RED;
			case BACKOFF:
			case HELD:
			case WAITING:
				return ORANGE;
			default:
				return GREEN;
		}
	}

	private static boolean needsLinkCard(PanelModel m)
	{
		return linkColor(m) != GREEN || (m.link != null && m.link.parked > 0);
	}

	private Component linkCard(PanelModel m)
	{
		JPanel c = card("LINK");
		OfferOutbox.View v = m.link;
		String line;
		Color color = linkColor(m);
		if (!m.sendingEnabled || v == null || v.status == OfferOutbox.Status.OFF)
		{
			line = !m.sendingEnabled ? "Sending is off. Turn it on in the plugin settings." : "Fill in the server address and link code in the settings.";
		}
		else
		{
			switch (v.status)
			{
				case LINK_EXPIRED:
					line = OfferOutbox.EXPIRED_TEXT;
					break;
				case BACKOFF:
					line = "Bot not reachable, trying again" + (v.error == null ? "" : ": " + v.error);
					break;
				case HELD:
					line = "On hold: the link changed while trades were waiting.";
					break;
				case WAITING:
					line = "Sending…";
					break;
				default:
					line = "Linked";
					break;
			}
		}
		c.add(text(line, color, false));
		if (v != null)
		{
			c.add(pair("Waiting to send", Integer.toString(v.queued), v.queued > 0 ? ORANGE : Color.WHITE));
			if (v.parked > 0)
			{
				c.add(pair("Refused by the bot", Integer.toString(v.parked), RED));
				if (v.error != null)
				{
					c.add(text(v.error, RED, true));
				}
				c.add(button("Clear refused", onClearParked));
			}
			if (v.status == OfferOutbox.Status.LINK_EXPIRED || v.status == OfferOutbox.Status.BACKOFF)
			{
				c.add(button("Try again now", onRetry));
			}
		}
		return done(c);
	}

	private Component heldCard(int held)
	{
		JPanel c = card("NEW LINK");
		c.add(text(held + " trade(s) were waiting for the old link. Send them to the new link, or throw them away?", ORANGE, true));
		JPanel row = new JPanel(new GridLayout(1, 2, 4, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.add(button("Send", onSendHeld));
		row.add(button("Discard", onDropHeld));
		c.add(row);
		return done(c);
	}

	// ---- Slots tab

	private static Summary.SellAdvice adviceFor(PanelModel m, int itemId)
	{
		if (m.summary == null || m.summary.sellAdvice == null)
		{
			return null;
		}
		for (Summary.SellAdvice a : m.summary.sellAdvice)
		{
			if (a.itemId == itemId)
			{
				return a;
			}
		}
		return null;
	}

	/** "Sell" / "Buy" with the slot timer (time since it last filled or was placed) and the favourite star. */
	private Component slotHeader(String side, OfferRow o, PanelModel m)
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));
		JLabel l = new JLabel(side);
		l.setFont(FontManager.getRunescapeBoldFont());
		l.setForeground(GOLD);
		row.add(l, BorderLayout.WEST);
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		right.setOpaque(false);
		if (o.lastActiveMs != null && o.phase == Phase.ACTIVE)
		{
			long sec = Math.max(0, (System.currentTimeMillis() - o.lastActiveMs) / 1000);
			JLabel t = new JLabel(String.format("%02d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60));
			t.setFont(FontManager.getRunescapeSmallFont());
			t.setForeground(sec >= 7200 ? RED : sec >= 1800 ? ORANGE : Color.WHITE);
			t.setToolTipText("Time since this offer last filled (or was placed)");
			right.add(t);
		}
		right.add(starButton(o.itemId, m));
		row.add(right, BorderLayout.EAST);
		return row;
	}

	private JButton starButton(int itemId, PanelModel m)
	{
		boolean fav = m.favourites.contains(itemId);
		JButton b = new JButton(fav ? "★" : "☆");
		b.setFocusable(false);
		b.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
		b.setForeground(fav ? GOLD : ColorScheme.LIGHT_GRAY_COLOR);
		b.setMargin(new java.awt.Insets(0, 2, 0, 2));
		b.setBorderPainted(false);
		b.setContentAreaFilled(false);
		b.setToolTipText(fav ? "Remove from favourites" : "Add to favourites");
		b.addActionListener(e -> onFavourite.accept(itemId));
		return b;
	}

	/** The GE history window is open: each line with "+ Add" for trades the bot does not have yet. */
	private java.util.function.IntConsumer onDismissMissed = id -> { };

	void setOnDismissMissed(java.util.function.IntConsumer c)
	{
		onDismissMissed = c == null ? id -> { } : c;
	}

	/** Owner 9 Nov: offers collected outside RuneLite (mobile); their trades are missing until added from the GE History. */
	private Component missedCard(PanelModel m)
	{
		JPanel c = card("⚠ MISSED ON MOBILE?", CARD_BG, ORANGE);
		c.add(text("These offers were collected elsewhere (mobile), so I didn't see what they did. Open the GE History and press + Add on them.", ColorScheme.LIGHT_GRAY_COLOR, true));
		c.add(Box.createVerticalStrut(4));
		for (OfferTracker.Missed x : m.missed)
		{
			JPanel row = new JPanel(new BorderLayout(4, 0));
			row.setOpaque(false);
			row.setAlignmentX(LEFT_ALIGNMENT);
			String name = x.name == null ? "Item " + x.itemId : x.name;
			String what = (x.side == Side.BUY ? "Buy · " : "Sell · ") + x.seenFilled + "/" + x.total + " seen";
			row.add(itemRow(x.itemId, x.total, name, what, null, Color.WHITE), BorderLayout.CENTER);
			JButton ok = new JButton("Got it");
			ok.setMargin(new java.awt.Insets(1, 3, 1, 3));
			ok.setFocusable(false);
			ok.setFont(FontManager.getRunescapeSmallFont());
			ok.addActionListener(e -> onDismissMissed.accept(x.itemId));
			row.add(ok, BorderLayout.EAST);
			row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
			c.add(row);
		}
		return done(c);
	}

	private Component historyCard(PanelModel m)
	{
		JPanel c = card("GE HISTORY");
		c.add(text("Trades made elsewhere (mobile)? Add them here. The bot skips trades it already has.", ColorScheme.LIGHT_GRAY_COLOR, true));
		c.add(Box.createVerticalStrut(4));
		for (HistoryRow h : m.history)
		{
			JPanel row = new JPanel(new BorderLayout(4, 0));
			row.setOpaque(false);
			row.setAlignmentX(LEFT_ALIGNMENT);
			boolean buy = h.side == Side.BUY;
			row.add(itemRow(h.itemId, h.quantity, h.itemName, (buy ? "Bought " : "Sold ") + h.quantity + " · " + Money.shortGp(h.totalGp), null, Color.WHITE), BorderLayout.CENTER);
			String status = m.historyStatus.get(h.key());
			if (status == null)
			{
				JButton add = new JButton("+ Add");
				add.setMargin(new java.awt.Insets(1, 3, 1, 3));
				add.setFocusable(false);
				add.setFont(FontManager.getRunescapeSmallFont());
				add.addActionListener(e -> onAddHistory.accept(h));
				row.add(add, BorderLayout.EAST);
			}
			else
			{
				JLabel s = new JLabel("added".equals(status) ? "added" : "tracked".equals(status) ? "already in" : "no-buy".equals(status) ? "no buy known" : status);
				s.setFont(FontManager.getRunescapeSmallFont());
				s.setForeground("added".equals(status) ? GREEN : "tracked".equals(status) ? ColorScheme.LIGHT_GRAY_COLOR : ORANGE);
				row.add(s, BorderLayout.EAST);
			}
			row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
			c.add(row);
		}
		return done(c);
	}

	/** Favourites: the GE price now and, when you hold it, the bot's Normal sell price with profit. */
	private Component favouritesCard(PanelModel m)
	{
		JPanel c = card("FAVOURITES");
		for (int id : m.favourites)
		{
			String name = itemManager == null ? "item " + id : itemManager.getItemComposition(id).getName();
			long ge = itemManager == null ? 0 : itemManager.getItemPrice(id);
			Summary.SellAdvice a = adviceFor(m, id);
			String right = null;
			Color rc = Color.WHITE;
			if (a != null)
			{
				for (Summary.PriceLine p : a.options)
				{
					if ("Normal".equals(p.label))
					{
						long pe = Summary.gp(p.profitEach);
						right = Money.signed(pe) + " ea";
						rc = profitColor(pe);
					}
				}
			}
			JPanel row = new JPanel(new BorderLayout(4, 0));
			row.setOpaque(false);
			row.setAlignmentX(LEFT_ALIGNMENT);
			row.add(itemRow(id, 1, name, "GE " + Money.exact(ge), right, rc), BorderLayout.CENTER);
			row.add(starButton(id, m), BorderLayout.EAST);
			row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
			c.add(row);
		}
		return done(c);
	}

	/** Recipes: the most profitable sets to put together now, as on the 🧩 sets card in Discord. */
	private Component recipesCard(PanelModel m)
	{
		JPanel c = card("RECIPES (MAKE A SET)");
		Summary s = m.summary;
		c.add(freshLine(s));
		List<Summary.Recipe> recipes = s == null || s.recipes == null ? Collections.emptyList() : s.recipes;
		if (recipes.isEmpty())
		{
			c.add(text(s == null ? "Waiting for the bot." : "No set is profitable to make right now.", ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		for (Summary.Recipe r : recipes)
		{
			long p = Summary.gp(r.profit);
			String sub = Money.shortGp(Summary.gp(r.cost)) + " → " + Money.shortGp(Summary.gp(r.revenue)) + " · " + String.format("%.1f%%", r.roi * 100) + (r.perLimit == null ? "" : " · " + r.perLimit + "/4h");
			// Owner 9 Nov: a recipe opens like a set: the set screen from Discord, its pieces (click for the item screen) and "Track".
			c.add(setToggle(r.setId, r.name, Money.signed(p)));
			if (!openSets.contains(r.setId))
			{
				// Owner 9 Nov: clicking a recipe opens it (pieces to choose from), not the set's own price screen.
				c.add(opensSet(itemRow(r.setId, 1, r.name, sub + " · click: pieces", null, Color.WHITE), r.setId));
				continue;
			}
			// Owner 9 Nov: the set price first, then each piece with what to bid for it.
			c.add(pair("Pieces cost now", Money.shortGp(Summary.gp(r.cost)), Color.WHITE));
			c.add(pair("Set sells for (after tax)", Money.shortGp(Summary.gp(r.revenue)), Color.WHITE));
			c.add(pair("Profit per set", Money.signed(p), profitColor(p)));
			c.add(Box.createVerticalStrut(3));
			addSetDetail(c, r.detail);
			c.add(Box.createVerticalStrut(3));
			c.add(text("Pick a piece: what to bid (Normal) · ? = all prices", ORANGE, true));
			for (int i = 0; i < r.pieces.size(); i++)
			{
				int id = r.pieces.get(i);
				String name = i < r.pieceNames.size() ? r.pieceNames.get(i) : "Item " + id;
				Summary.PieceBid bid = r.pieceBids != null && i < r.pieceBids.size() ? r.pieceBids.get(i) : null;
				String bidText = bid != null && bid.price != null
					? "bid " + Money.shortGp(Summary.gp(bid.price)) + (bid.perHour > 0 ? String.format(" · ~%.1f/h", bid.perHour) : "")
					: bidLine(itemLookup.apply(id));
				c.add(withInfo(clickable(itemRow(id, 1, name, bidText, null, Color.WHITE), id), id));
			}
			c.add(withInfo(clickable(itemRow(r.setId, 1, r.name, "the whole set", null, Color.WHITE), r.setId), r.setId));
			boolean tracked = s.sets != null && s.sets.stream().anyMatch(x -> x.setId == r.setId);
			JButton track = new JButton(tracked ? "Tracked in My sets" : "Track this set");
			track.setFocusable(false);
			track.setEnabled(!tracked);
			track.setFont(FontManager.getRunescapeSmallFont());
			track.setAlignmentX(LEFT_ALIGNMENT);
			track.addActionListener(e ->
			{
				track.setEnabled(false);
				track.setText("Tracking…");
				onTrack.accept(r.setId);
			});
			c.add(track);
			c.add(Box.createVerticalStrut(3));
			c.add(closeButton(r.setId));
			c.add(Box.createVerticalStrut(6));
		}
		return done(c);
	}

	/** Owner 9 Nov ("ik wil dicht kunnen klappen"): an opened set or recipe gets a clear Close button at its bottom. */
	private Component closeButton(int setId)
	{
		JButton b = new JButton("Close");
		b.setFocusable(false);
		b.setFont(FontManager.getRunescapeSmallFont());
		b.setAlignmentX(LEFT_ALIGNMENT);
		b.setToolTipText("Fold this set closed again");
		b.addActionListener(e ->
		{
			openSets.remove(setId);
			redraw();
		});
		return b;
	}

	private static final String[] SLOT_FILTERS = {"Both", "Sell", "Buy"};
	private int slotFilter = 0;

	/** Owner 9 Nov: show sell slots, buy slots or both. */
	private Component slotFilterBar()
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		row.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
		JLabel l = new JLabel("Show");
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		row.add(l, BorderLayout.WEST);
		javax.swing.JComboBox<String> box = new javax.swing.JComboBox<>(SLOT_FILTERS);
		box.setSelectedIndex(slotFilter);
		box.setFocusable(false);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.addActionListener(e ->
		{
			slotFilter = Math.max(0, box.getSelectedIndex());
			redraw();
		});
		row.add(box, BorderLayout.EAST);
		return row;
	}

	private void addSlotCards(PanelModel m)
	{
		if (m.offers.isEmpty())
		{
			JPanel c = card("GE SLOTS");
			c.add(text("No offers in the Grand Exchange. Open the GE once to load your slots.", ColorScheme.LIGHT_GRAY_COLOR, true));
			content.add(done(c));
			return;
		}
		content.add(slotFilterBar());
		for (OfferRow o : m.offers)
		{
			boolean buy = o.side == Side.BUY;
			if ((slotFilter == 1 && buy) || (slotFilter == 2 && !buy))
			{
				continue;
			}
			JPanel c = card(null, buy ? BUY_BG : SELL_BG, GOLD);
			c.add(slotHeader(buy ? "Buy" : "Sell", o, m));
			// Owner 9 Nov: every slot (buy and sell) opens the item screen, by clicking the item or its "i" button.
			JPanel itemLine = new JPanel(new BorderLayout(4, 0));
			itemLine.setOpaque(false);
			itemLine.setAlignmentX(LEFT_ALIGNMENT);
			itemLine.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
			itemLine.add(clickable(itemRow(o.itemId, o.totalQuantity, o.itemName, o.quantitySold + " / " + o.totalQuantity, null, Color.WHITE), o.itemId), BorderLayout.CENTER);
			itemLine.add(infoButton(o.itemId), BorderLayout.EAST);
			c.add(itemLine);
			if (buy)
			{
				addBuyLines(c, o, itemLookup.apply(o.itemId));
			}
			c.add(Box.createVerticalStrut(3));
			Color bar = o.phase == Phase.CANCELLED ? RED : o.phase == Phase.DONE ? GREEN : ORANGE;
			c.add(new FillBar(o.fraction(), bar, Money.exact(o.price) + " coins"));
			c.add(Box.createVerticalStrut(3));
			Summary.SellAdvice a = adviceFor(m, o.itemId);
			if (!buy)
			{
				// The profit at your price: the plugin's own buy price, else what the bot has on your list (same as Discord).
				Long each = o.profitPerItem;
				if (each == null && a != null)
				{
					each = Tax.afterTax(o.itemId, o.price) - Summary.gp(a.costEach);
				}
				JPanel row = new JPanel(new BorderLayout(4, 0));
				row.setOpaque(false);
				row.setAlignmentX(LEFT_ALIGNMENT);
				if (each == null)
				{
					row.add(pairLabel("Profit", "no buy known", ColorScheme.LIGHT_GRAY_COLOR), BorderLayout.CENTER);
				}
				else
				{
					long left = Math.max(0, o.totalQuantity - o.quantitySold);
					row.add(pairLabel("Profit", Money.signed(each) + " ea · " + Money.signed(each * (long) Math.max(1, left)), profitColor(each)), BorderLayout.CENTER);
				}
				// The "?" next to the item opens the full item screen (one button per slot).
				c.add(row);
			}
			else
			{
				c.add(pair("Total", Money.shortGp(o.price * (long) o.totalQuantity), Color.WHITE));
			}
			content.add(done(c));
		}
	}

	private static JPanel pairLabel(String left, String right, Color c)
	{
		return pair(left, right, c);
	}

	/**
	 * Potions or bulk (owner 9 Nov, choice A): ranked by profit per 4 hours within the GE limit. Per item: buy → sell, profit
	 * each, how many per 4 hours and what that earns; the "?" (or clicking the item) opens the item screen.
	 */
	private Component picksCard(String title, Summary s, List<Summary.Pick> picks)
	{
		JPanel c = card(title);
		c.add(freshLine(s));
		if (picks == null || picks.isEmpty())
		{
			c.add(text(s == null ? "Waiting for the bot." : "Nothing with a safe profit right now.", ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		for (Summary.Pick p : picks)
		{
			JPanel line = new JPanel(new BorderLayout(4, 0));
			line.setOpaque(false);
			line.setAlignmentX(LEFT_ALIGNMENT);
			line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
			String sub = Money.shortGp(Summary.gp(p.buy)) + " → " + Money.shortGp(Summary.gp(p.sell)) + " · " + Money.signed(Summary.gp(p.net)) + " ea";
			line.add(clickable(itemRow(p.itemId, p.qty, p.name, sub, null, Color.WHITE), p.itemId), BorderLayout.CENTER);
			line.add(infoButton(p.itemId), BorderLayout.EAST);
			c.add(line);
			c.add(pair(p.qty + "× per 4h", Money.signed(Summary.gp(p.profit4h)), GREEN));
			c.add(Box.createVerticalStrut(3));
		}
		return done(c);
	}

	/** The "i" button on every slot: opens the item screen. */
	private JButton infoButton(int itemId)
	{
		JButton b = new JButton("?");
		b.setFocusable(false);
		b.setFont(FontManager.getRunescapeBoldFont());
		b.setForeground(GOLD);
		b.setMargin(new java.awt.Insets(0, 4, 0, 4));
		b.setToolTipText("All prices for this item: now, to buy, to sell, by time of day");
		b.addActionListener(e -> openItem(itemId));
		return b;
	}

	/** A buy slot: how your bid stands against the bot's buy prices and what selling at Normal would earn (owner 9 Nov). */
	private void addBuyLines(JPanel c, OfferRow o, ItemInfo info)
	{
		if (info == null)
		{
			return;
		}
		long fast = ItemInfo.price(info.buy, "Fast");
		long cheap = ItemInfo.price(info.buy, "Cheap");
		long normal = ItemInfo.price(info.sell, "Normal");
		String state = fast > 0 && o.price >= fast ? "fills soon" : cheap > 0 && o.price >= cheap ? "cheap, may wait" : cheap > 0 ? "below what sellers got" : "no data";
		Color sc = fast > 0 && o.price >= fast ? GREEN : cheap > 0 && o.price >= cheap ? ORANGE : RED;
		c.add(pair("Your bid", state, sc));
		if (normal > 0)
		{
			long each = Tax.afterTax(o.itemId, normal) - o.price;
			c.add(pair("Sold at Normal " + Money.shortGp(normal), Money.signed(each) + " ea", profitColor(each)));
		}
	}

	private JButton questionButton(int itemId)
	{
		JButton q = new JButton(open.contains(itemId) ? "×" : "?");
		q.setFocusable(false);
		q.setFont(FontManager.getRunescapeBoldFont());
		q.setForeground(GOLD);
		q.setMargin(new java.awt.Insets(0, 4, 0, 4));
		q.setToolTipText("Sell prices: what buyers paid, the profit and how long it takes");
		q.addActionListener(e ->
		{
			if (!open.remove(itemId))
			{
				open.add(itemId);
			}
			redraw();
		});
		return q;
	}

	/** The "?" details: the bot's sell prices for this item, the same numbers as Discord. */
	private void addPriceLines(JPanel c, Summary.SellAdvice a, Long yourPrice)
	{
		c.add(Box.createVerticalStrut(4));
		c.add(pair("Cost each", Money.exact(Summary.gp(a.costEach)) + " (" + a.quantity + "×)", Color.WHITE));
		for (Summary.PriceLine p : a.options)
		{
			long profit = Summary.gp(p.profitEach);
			String left = p.label + " " + Money.exact(Summary.gp(p.price));
			String right = Money.signed(profit) + " · " + hours(p.hours);
			c.add(pair(left, right, p.ok ? profitColor(profit) : ColorScheme.LIGHT_GRAY_COLOR));
		}
		c.add(pair(a.set ? "Least for +50k/set" : "Break-even", Money.exact(Summary.gp(a.minPrice)), ORANGE));
		if (yourPrice != null && yourPrice > 0 && yourPrice < Summary.gp(a.minPrice))
		{
			c.add(text("Your price is below that.", RED, true));
		}
		if (a.dayparts != null && !a.dayparts.isEmpty())
		{
			c.add(Box.createVerticalStrut(4));
			c.add(text("By time of day (last 3 days)", ORANGE, true));
			for (Summary.Daypart d : a.dayparts)
			{
				String range = String.format("%02d-%02d", d.from, (d.from + 6) % 24);
				String left = d.label + " " + range;
				String prices = (d.buy == null ? "-" : Money.shortGp(Summary.gp(d.buy))) + " / " + (d.sell == null ? "-" : Money.shortGp(Summary.gp(d.sell)));
				long pe = d.profitEach == null ? 0 : Summary.gp(d.profitEach);
				c.add(pair(left, prices + (d.profitEach == null ? "" : " " + Money.signed(pe)), d.profitEach == null ? Color.WHITE : profitColor(pe)));
			}
			c.add(text("buy / sell · profit each if you sell then", ColorScheme.LIGHT_GRAY_COLOR, true));
		}
		c.add(text("Updated " + clock(a.pricesAt) + (a.lastSaleAt == null ? "" : " · last sale " + clock(a.lastSaleAt)), ColorScheme.LIGHT_GRAY_COLOR, true));
	}

	// ---- Flips tab

	private Component flipsCard(PanelModel m)
	{
		JPanel c = card("LAST FLIPS");
		Summary s = m.summary;
		List<Summary.FlipLine> flips = s == null ? Collections.emptyList() : s.lastFlips;
		if (flips.isEmpty())
		{
			c.add(text("No flips yet.", ColorScheme.LIGHT_GRAY_COLOR, true));
		}
		for (Summary.FlipLine f : flips)
		{
			String right = f.profit == null ? "?" : Money.signed(Summary.gp(f.profit));
			Color color = f.profit == null ? ColorScheme.LIGHT_GRAY_COLOR : profitColor(Summary.gp(f.profit));
			c.add(itemRow(f.itemId, f.quantity, f.name, "×" + f.quantity + " · " + clock(f.soldAt), right, color));
		}
		return done(c);
	}

	private Component holdingCard(PanelModel m)
	{
		JPanel c = card("HOLDING");
		Summary s = m.summary;
		List<Summary.SellAdvice> held = s == null || s.sellAdvice == null ? Collections.emptyList() : s.sellAdvice;
		if (held.isEmpty())
		{
			c.add(text("Nothing bought that is still waiting to sell.", ColorScheme.LIGHT_GRAY_COLOR, true));
		}
		for (Summary.SellAdvice a : held)
		{
			JPanel row = new JPanel(new BorderLayout(4, 0));
			row.setOpaque(false);
			row.setAlignmentX(LEFT_ALIGNMENT);
			row.add(itemRow(a.itemId, a.quantity, a.name, "×" + a.quantity + " · cost " + Money.shortGp(Summary.gp(a.costEach)), null, Color.WHITE), BorderLayout.CENTER);
			JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
			btns.setOpaque(false);
			btns.add(starButton(a.itemId, m));
			btns.add(questionButton(a.itemId));
			row.add(btns, BorderLayout.EAST);
			row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
			c.add(row);
			if (open.contains(a.itemId))
			{
				addPriceLines(c, a, null);
				c.add(Box.createVerticalStrut(4));
			}
		}
		return done(c);
	}

	private Component adviceCard(PanelModel m)
	{
		JPanel c = card("BEST FLIP FOR YOUR GP");
		JTextField field = new JTextField(budgetText, 8);
		field.setToolTipText("Your budget, for example 25m. Used only for this advice; press Enter.");
		field.setAlignmentX(LEFT_ALIGNMENT);
		field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		if (m.manualBudget != null && budgetText.isEmpty())
		{
			field.setText(Money.shortGp(m.manualBudget));
		}
		field.addActionListener(e ->
		{
			budgetText = field.getText().trim();
			onBudget.accept(Money.parse(budgetText));
			// Enter: done typing, so catch up with what came in meanwhile.
			content.requestFocusInWindow();
			catchUp();
		});
		field.addFocusListener(new java.awt.event.FocusAdapter()
		{
			@Override
			public void focusLost(java.awt.event.FocusEvent e)
			{
				budgetText = field.getText().trim();
				SwingUtilities.invokeLater(FlipperPanel.this::catchUp);
			}
		});
		c.add(field);
		c.add(Box.createVerticalStrut(4));
		Summary s = m.summary;
		if (s == null)
		{
			c.add(text(m.summaryError != null ? m.summaryError : "Waiting for the bot.", ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		Summary.Advice a = s.advice;
		if (a == null || a.items.isEmpty())
		{
			String why = a == null ? "none" : String.valueOf(a.status);
			String msg = "no-budget".equals(why)
				? (m.gpOptIn ? "Your gp stack is not known yet." : "Type a budget above, or turn on 'Send gp stack' in the settings.")
				: "vip-only".equals(why) ? "This advice is for VIP members." : "No flip fits right now.";
			c.add(text(msg, ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		c.add(text("Budget " + Money.shortGp(Summary.gp(a.budget)) + (a.source == null ? "" : " (" + a.source + ")"), ColorScheme.LIGHT_GRAY_COLOR, true));
		for (Summary.AdviceItem i : a.items)
		{
			c.add(itemRow(i.itemId, i.quantity, i.name + " ×" + i.quantity, "Buy " + Money.exact(Summary.gp(i.buyPrice)) + " · sell " + Money.exact(Summary.gp(i.sellPrice)), Money.signed(Summary.gp(i.netProfit)), profitColor(Summary.gp(i.netProfit))));
		}
		return done(c);
	}

	// ---- Sets tab

	private void addSetCards(PanelModel m)
	{
		Summary s = m.summary;
		List<Summary.SetLine> sets = s == null || s.sets == null ? Collections.emptyList() : s.sets;
		if (sets.isEmpty())
		{
			JPanel c = card("MY SETS");
			c.add(text(s == null ? "Waiting for the bot." : "No sets tracked. Buy pieces of a set, or track one in Discord (🧩 My sets).", ColorScheme.LIGHT_GRAY_COLOR, true));
			content.add(done(c));
			return;
		}
		content.add(freshLine(s));
		for (Summary.SetLine set : sets)
		{
			JPanel c = card(null, SELL_BG, GOLD);
			// Owner 9 Nov: click the set to open the same set screen as 🧩 My sets in Discord.
			c.add(setToggle(set.setId, set.name, null));
			if (openSets.contains(set.setId))
			{
				addSetDetail(c, set.detail);
				c.add(closeButton(set.setId));
				c.add(Box.createVerticalStrut(4));
			}
			int left = Math.max(0, set.sets - set.sold);
			c.add(pair("Sets", set.sets + (set.sold > 0 ? " · " + set.sold + " sold" : "") + (set.done && left > 0 ? " · all pieces in" : ""), Color.WHITE));
			int have = 0;
			int need = 0;
			for (Summary.SetPiece p : set.pieces)
			{
				have += Math.min(p.have, p.need);
				need += p.need;
			}
			c.add(Box.createVerticalStrut(3));
			c.add(new FillBar(need == 0 ? 1 : (double) have / need, have >= need ? GREEN : ORANGE, have + " / " + need + " pieces"));
			c.add(Box.createVerticalStrut(3));
			for (Summary.SetPiece p : set.pieces)
			{
				String sub = (p.paid == null ? "" : "paid " + Money.shortGp(Summary.gp(p.paid)) + " · ") + "now " + (p.now == null ? "?" : Money.shortGp(Summary.gp(p.now)));
				c.add(clickable(itemRow(p.itemId, 1, p.name, sub, p.have + "/" + p.need, p.have >= p.need ? GREEN : ORANGE), p.itemId));
			}
			c.add(Box.createVerticalStrut(3));
			if (set.costPerSet != null)
			{
				c.add(pair("Cost per set", Money.exact(Summary.gp(set.costPerSet)), Color.WHITE));
			}
			if (set.sellPerSet != null)
			{
				c.add(pair("Sells for (after tax)", Money.exact(Summary.gp(set.sellPerSet)), Color.WHITE));
			}
			if (set.profitPerSet != null)
			{
				long p = Summary.gp(set.profitPerSet);
				c.add(pair("Profit per set", Money.signed(p), profitColor(p)));
			}
			Summary.SellAdvice a = adviceFor(m, set.setId);
			if (a != null)
			{
				JPanel row = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
				row.setOpaque(false);
				row.setAlignmentX(LEFT_ALIGNMENT);
				JLabel hint = new JLabel("Sell prices ");
				hint.setFont(FontManager.getRunescapeSmallFont());
				hint.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
				row.add(hint);
				row.add(questionButton(set.setId));
				c.add(row);
				if (open.contains(set.setId))
				{
					addPriceLines(c, a, null);
				}
			}
			content.add(done(c));
		}
	}

	// ---- Stats tab

	private Component totalCard(PanelModel m)
	{
		JPanel c = card(null);
		Summary s = m.summary;
		// Owner 9 Nov: "bij total profit ook per dag of weken": a choice of period next to the title.
		JPanel headRow = new JPanel(new BorderLayout(4, 0));
		headRow.setOpaque(false);
		headRow.setAlignmentX(LEFT_ALIGNMENT);
		headRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		JLabel head = new JLabel("Total profit:");
		head.setFont(FontManager.getRunescapeBoldFont());
		head.setForeground(GOLD);
		headRow.add(head, BorderLayout.WEST);
		javax.swing.JComboBox<String> box = new javax.swing.JComboBox<>(TOTAL_LABELS);
		box.setSelectedIndex(totalIndex);
		box.setFocusable(false);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.addActionListener(e ->
		{
			totalIndex = Math.max(0, box.getSelectedIndex());
			redraw();
		});
		headRow.add(box, BorderLayout.EAST);
		c.add(headRow);
		if (s == null)
		{
			c.add(text(m.summaryError != null ? m.summaryError : "Waiting for the bot.", ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		Summary.Total t = null;
		if (s.totals != null)
		{
			for (Summary.Total x : s.totals)
			{
				if (TOTAL_KEYS[totalIndex].equals(x.key))
				{
					t = x;
				}
			}
		}
		// Older bots only know today and all time.
		long profit = t != null ? Summary.gp(t.profit) : totalIndex == 3 ? Summary.gp(s.totalProfit) : s.today == null ? 0 : Summary.gp(s.today.profit);
		int flips = t != null ? t.flips : s.today == null ? 0 : s.today.flips;
		long cost = t != null ? Summary.gp(t.cost) : s.today == null || s.today.cost == null ? 0 : Summary.gp(s.today.cost);
		Long first = t != null ? t.firstSaleAt : s.today == null ? null : s.today.firstSaleAt;
		JLabel big = new JLabel(Money.signed(profit) + " gp", SwingConstants.CENTER);
		big.setFont(FontManager.getRunescapeBoldFont().deriveFont(Font.PLAIN, 26f));
		big.setForeground(profitColor(profit));
		big.setAlignmentX(LEFT_ALIGNMENT);
		big.setMaximumSize(new Dimension(Integer.MAX_VALUE, big.getPreferredSize().height));
		c.add(big);
		c.add(Box.createVerticalStrut(6));
		String roi = cost > 0 ? String.format("%.2f%%", 100.0 * profit / cost) : "-";
		c.add(pair("ROI", roi, profitColor(profit)));
		c.add(pair("Flips", Integer.toString(flips), Color.WHITE));
		if (first != null)
		{
			double h = Math.max(1.0, (s.generatedAt - first) / 3600.0);
			long perHour = Math.round(profit / h);
			c.add(pair(totalIndex == 0 ? "Hourly profit" : "Per hour (since first sale)", Money.signed(perHour) + "/hr", profitColor(perHour)));
		}
		if (totalIndex != 3)
		{
			long total = Summary.gp(s.totalProfit);
			c.add(pair("All time", Money.signed(total), profitColor(total)));
		}
		c.add(Box.createVerticalStrut(6));
		c.add(new ProfitChart(s.chart));
		return done(c);
	}

	private Component itemsCard(PanelModel m)
	{
		JPanel c = card("ITEMS");
		Summary s = m.summary;
		if (s == null || s.items.isEmpty())
		{
			c.add(text("No sales yet.", ColorScheme.LIGHT_GRAY_COLOR, true));
			return done(c);
		}
		for (Summary.ItemLine i : s.items)
		{
			long total = Summary.gp(i.total);
			long today = Summary.gp(i.today);
			c.add(itemRow(i.itemId, i.quantity, i.name, Money.signed(today) + " today (×" + i.quantity + " sold)", Money.signed(total), profitColor(total)));
		}
		if (s.accounts.size() > 1)
		{
			c.add(Box.createVerticalStrut(4));
			c.add(text("Per account", ORANGE, true));
			for (Summary.AccountLine a : s.accounts)
			{
				String name = a.accountName != null ? a.accountName : a.accountHash != null ? "Account " + a.accountHash : "Unknown account";
				c.add(pair(name, Money.signed(Summary.gp(a.today)), profitColor(Summary.gp(a.today))));
			}
		}
		return done(c);
	}
}
