package com.osrsmerch.flipper;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.util.ArrayList;
import javax.swing.SwingUtilities;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.InventoryID;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.ItemID;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.widgets.Widget;
import net.runelite.api.events.GrandExchangeOfferChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.ImageUtil;

/**
 * Flipper: sends your Grand Exchange trades to your own OSRS Flipping bot (only when you turn that on) and shows your profit.
 *
 * It only reads and shows. It does not click, place or change offers, fill in prices or quantities, mark widgets as "click
 * here", swap menu entries, or use reflection or JNI. The network is used only through RuneLite's OkHttpClient, from a worker
 * thread, never the client thread.
 */
@Slf4j
@PluginDescriptor(
	name = "OSRS Flipping",
	description = "Sends your Grand Exchange trades to your own OSRS Flipping Discord bot (opt-in) and shows your flipping profit",
	tags = {"flipping", "grand exchange", "merching", "profit", "discord"}
)
public class FlipperPlugin extends Plugin implements SendSettings
{
	/** Events in this many milliseconds after a login or world hop are the game replaying the slots, not new trades. */
	static final long LOGIN_BURST_MS = 5_000;
	private static final int SLOTS = 8;

	@Inject
	private Client client;
	@Inject
	private FlipperConfig config;
	@Inject
	private ConfigManager configManager;
	@Inject
	private ClientToolbar clientToolbar;
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private ItemManager itemManager;
	@Inject
	private TooltipManager tooltipManager;
	@Inject
	private FlipperApiClient apiClient;
	@Inject
	private ScheduledExecutorService executor;
	@Inject
	private Gson gson;

	private FlipperState state;
	private OfferTracker tracker;
	private OfferOutbox outbox;
	private FlipperPanel panel;
	private NavigationButton navButton;
	private GeProfitOverlay geOverlay;
	private InventoryProfitTooltip inventoryTooltip;
	private GeInfoOverlay infoBox;
	private ScheduledFuture<?> sendTask;
	private ScheduledFuture<?> summaryTask;

	private volatile long loginAtMs;
	/** After each login the slots are checked once for offers collected outside RuneLite (owner 9 Nov). */
	private volatile boolean missedChecked = true;
	private final List<OfferTracker.Missed> missed = new java.util.concurrent.CopyOnWriteArrayList<>();
	private volatile long accountHash = -1;
	private volatile Long manualBudget;
	private volatile Summary summary;
	private volatile String summaryError;
	private volatile List<OfferRow> offerRows = new ArrayList<>();
	/** Slot timers (owner 8 Nov): when each slot last filled or was placed, from what this client saw. */
	private final java.util.Map<Integer, Long> slotActiveMs = new java.util.concurrent.ConcurrentHashMap<>();
	private final java.util.Map<Integer, SavedOffer> lastSeen = new java.util.concurrent.ConcurrentHashMap<>();
	/** GE history lines on screen, and what the bot said when one was added (key -> status). */
	private volatile List<HistoryRow> historyRows = new ArrayList<>();
	private final java.util.Map<String, String> historyStatus = new java.util.concurrent.ConcurrentHashMap<>();
	private static final int GE_HISTORY_GROUP = 383;
	private static final int GE_HISTORY_LIST = 3;
	/** The item being looked at in the GE offer screen (VarPlayer CURRENT_GE_ITEM). */
	private static final int CURRENT_GE_ITEM_VARP = 1151;
	private static final int GE_GROUP = 465;
	/** The GE slot you clicked open (1-8, 0 = none). */
	private static final int GE_VIEWED_SLOT_VARBIT = 4439;
	/** The bot's item screens, fetched when an item is shown (slots, selected item, item screen); refreshed after a minute. */
	private final java.util.Map<Integer, ItemInfo> itemCache = new java.util.concurrent.ConcurrentHashMap<>();
	private final java.util.Map<Integer, Long> itemFetched = new java.util.concurrent.ConcurrentHashMap<>();
	private static final long ITEM_REFRESH_MS = 60_000;
	private volatile int selectedGeItem = -1;
	/** The GE offer you clicked open, or null (buy/sell setup screen, overview). */
	private volatile SavedOffer selectedOffer;

	SavedOffer selectedOffer()
	{
		return selectedOffer;
	}
	static final String PERIOD_KEY = "period";
	static final String[] PERIODS = {"4h", "8h", "24h", "3d", "5d", "7d"};

	@Provides
	FlipperConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(FlipperConfig.class);
	}

	FlipperConfig config()
	{
		return config;
	}

	@Override
	protected void startUp()
	{
		state = new FlipperState(new ConfigTrackingStore(configManager), gson);
		state.load();
		tracker = new OfferTracker(state, () -> System.currentTimeMillis() / 1000);
		outbox = new OfferOutbox(state, apiClient, this, System::currentTimeMillis);

		panel = new FlipperPanel(itemManager, this::itemInfo, this::setPeriod, this::trackSet, this::toggleFavourite, this::addHistory, this::setBudget, () -> run(outbox::retryNow), this::clearParked, () -> resolveHeld(true), () -> resolveHeld(false));
		panel.setOnDismissMissed(this::dismissMissed);
		navButton = NavigationButton.builder()
			.tooltip("OSRS Flipping")
			.icon(ImageUtil.loadImageResource(getClass(), "icon.png"))
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);

		geOverlay = new GeProfitOverlay(client, this, tooltipManager);
		inventoryTooltip = new InventoryProfitTooltip(client, this, itemManager, tooltipManager);
		overlayManager.add(geOverlay);
		overlayManager.add(inventoryTooltip);
		infoBox = new GeInfoOverlay(this);
		overlayManager.add(infoBox);

		sendTask = executor.scheduleWithFixedDelay(this::sendTick, 1, 1, TimeUnit.SECONDS);
		summaryTask = executor.scheduleWithFixedDelay(this::summaryTick, 2, 60, TimeUnit.SECONDS);
		refreshPanel();
	}

	@Override
	protected void shutDown()
	{
		if (sendTask != null)
		{
			sendTask.cancel(false);
		}
		if (summaryTask != null)
		{
			summaryTask.cancel(false);
		}
		overlayManager.remove(geOverlay);
		overlayManager.remove(inventoryTooltip);
		overlayManager.remove(infoBox);
		clientToolbar.removeNavigation(navButton);
		if (state != null)
		{
			state.save();
		}
	}

	// ---- game events (client thread): read only

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGGED_IN)
		{
			loginAtMs = System.currentTimeMillis();
			accountHash = client.getAccountHash();
			missedChecked = false;
		}
		else if (e.getGameState() == GameState.HOPPING)
		{
			loginAtMs = System.currentTimeMillis();
			missedChecked = false;
		}
		else if (e.getGameState() == GameState.LOGIN_SCREEN)
		{
			accountHash = -1;
		}
	}

	@Subscribe
	public void onGrandExchangeOfferChanged(GrandExchangeOfferChanged e)
	{
		long hash = client.getAccountHash();
		if (hash == -1 || e.getSlot() < 0 || e.getSlot() >= SLOTS)
		{
			return;
		}
		accountHash = hash;
		// Right after login or a hop the game replays every slot (first as empty); while not logged in the slots read empty.
		boolean burst = System.currentTimeMillis() - loginAtMs < LOGIN_BURST_MS || client.getGameState() != GameState.LOGGED_IN;
		SavedOffer offer = SavedOffer.from(e.getOffer());
		SavedOffer before = burst ? null : lastSeen.put(e.getSlot(), offer);
		if (burst)
		{
			// The login replay is not activity: keep the timer, start one only for a slot never seen.
			if (offer.getPhase() != Phase.EMPTY)
			{
				lastSeen.put(e.getSlot(), offer);
				slotActiveMs.putIfAbsent(e.getSlot(), System.currentTimeMillis());
			}
		}
		else if (offer.getPhase() == Phase.EMPTY)
		{
			slotActiveMs.remove(e.getSlot());
		}
		else if (before == null ? !slotActiveMs.containsKey(e.getSlot()) : OfferTracker.isNewOffer(before, offer) || before.getQuantitySold() != offer.getQuantitySold())
		{
			slotActiveMs.put(e.getSlot(), System.currentTimeMillis());
		}
		String name = config.sendAccount() && client.getLocalPlayer() != null ? client.getLocalPlayer().getName() : null;
		tracker.onOffer(hash, name, config.sendGp() ? coins() : null, e.getSlot(), offer, burst);
		offerRows = readRows();
		refreshPanel();
	}

	/** Reads the GE history window while it is open (client thread, read only): item, bought/sold, amount and total. */
	@Subscribe
	public void onGameTick(GameTick t)
	{
		checkCollectedElsewhere();
		// The item of the GE screen you are on (a clicked slot, or the buy/sell screen): its info box on the chat. Read only.
		int sel = geItemNow();
		if (sel != selectedGeItem)
		{
			selectedGeItem = sel;
			if (sel > 0)
			{
				itemInfo(sel);
				// Owner 9 Nov: the side panel opens the same item screen as its "?" button.
				if (config.openInPanel() && panel != null)
				{
					SwingUtilities.invokeLater(() -> panel.openItem(sel));
				}
			}
		}
		Widget list = client.getWidget(GE_HISTORY_GROUP, GE_HISTORY_LIST);
		if (list == null || list.isHidden())
		{
			if (!historyRows.isEmpty())
			{
				historyRows = new ArrayList<>();
				refreshPanel();
			}
			return;
		}
		List<HistoryRow> rows = readHistory(list);
		if (!rows.equals(historyRows))
		{
			historyRows = rows;
			refreshPanel();
		}
	}

	/**
	 * One history line is several widgets at the same height: the item (id and amount), a "Bought" or "Sold" text and a text with
	 * the total in coins. They are grouped by their vertical position, so the exact order of the widgets does not matter.
	 */
	private List<HistoryRow> readHistory(Widget list)
	{
		List<HistoryRow> out = new ArrayList<>();
		Widget[] kids = list.getDynamicChildren();
		if (kids == null)
		{
			return out;
		}
		for (Widget item : kids)
		{
			if (item == null || item.getItemId() <= 0 || item.getItemQuantity() <= 0)
			{
				continue;
			}
			int top = item.getRelativeY() - 8;
			int bottom = item.getRelativeY() + Math.max(item.getHeight(), 32) + 8;
			Side side = null;
			long total = -1;
			for (Widget w : kids)
			{
				if (w == null || w.getRelativeY() < top || w.getRelativeY() > bottom)
				{
					continue;
				}
				String txt = w.getText();
				if (txt == null || txt.isEmpty())
				{
					continue;
				}
				String low = txt.toLowerCase();
				if (low.contains("bought"))
				{
					side = Side.BUY;
				}
				else if (low.contains("sold"))
				{
					side = Side.SELL;
				}
				if (low.contains("coin") && total < 0)
				{
					total = HistoryRow.firstNumber(txt);
				}
			}
			if (side == null || total < item.getItemQuantity())
			{
				continue;
			}
			int id = itemManager.canonicalize(item.getItemId());
			out.add(new HistoryRow(id, itemManager.getItemComposition(id).getName(), side, item.getItemQuantity(), total));
		}
		return out;
	}

	/** True when any part of the Grand Exchange window is open. */
	boolean geOpen()
	{
		for (int child = 0; child < 20; child++)
		{
			Widget w = client.getWidget(GE_GROUP, child);
			if (w != null && !w.isHidden())
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Owner 9 Nov ("als ik de GE open en op een item druk: mijn buy offers, mijn sell offers; niet bij history"): the item of
	 * the GE screen you are looking at, worked out on the client thread every tick. Never while the History is open. A clicked
	 * slot (the game's "viewed slot" varbit, 1-8) gives that offer's item; the buy/sell setup screen gives the item you picked.
	 * Anything else (the GE overview, the bank, closed GE) gives -1.
	 */
	private int geItemNow()
	{
		selectedOffer = null;
		if (visible(GE_HISTORY_GROUP, 0) || visible(GE_HISTORY_GROUP, GE_HISTORY_LIST) || !geOpen())
		{
			return -1;
		}
		int slot = client.getVarbitValue(GE_VIEWED_SLOT_VARBIT);
		GrandExchangeOffer[] offers = client.getGrandExchangeOffers();
		if (slot >= 1 && slot <= SLOTS && offers != null && slot <= offers.length && offers[slot - 1] != null)
		{
			int id = offers[slot - 1].getItemId();
			if (id > 0 && offers[slot - 1].getState() != GrandExchangeOfferState.EMPTY)
			{
				// Owner 9 Nov: the clicked offer itself too (your price and its profit, as in the hover tooltip).
				selectedOffer = SavedOffer.from(offers[slot - 1]);
				return itemManager.canonicalize(id);
			}
		}
		int picked = client.getVarpValue(CURRENT_GE_ITEM_VARP);
		return picked > 0 ? itemManager.canonicalize(picked) : -1;
	}

	private boolean visible(int group, int child)
	{
		Widget w = client.getWidget(group, child);
		return w != null && !w.isHidden();
	}

	/** The item for the info box (see {@link #geItemNow()}), or -1. */
	int selectedGeItem()
	{
		int s = selectedGeItem;
		return s > 0 ? s : -1;
	}

	/** A game widget (read only), for the info box position. */
	Widget widget(int group, int child)
	{
		return client.getWidget(group, child);
	}

	int canvasHeight()
	{
		return client.getCanvasHeight();
	}

	/**
	 * The bot's item screen for an item from the cache; asks the bot for it (on the worker) when it is missing or a minute old.
	 * Null until the first answer arrives.
	 */
	ItemInfo itemInfo(int itemId)
	{
		if (itemId <= 0)
		{
			return null;
		}
		Long at = itemFetched.get(itemId);
		long now = System.currentTimeMillis();
		if ((at == null || now - at > ITEM_REFRESH_MS) && enabled() && !baseUrl().isEmpty() && !code().isEmpty())
		{
			itemFetched.put(itemId, now);
			String period = period();
			run(() ->
			{
				ItemInfo i = apiClient.item(this, itemId, period);
				if (i != null)
				{
					itemCache.put(itemId, i);
				}
				refreshPanel();
			});
		}
		return itemCache.get(itemId);
	}

	/** The period for Merch and time of day (owner 9 Nov, option B). */
	String period()
	{
		String p = configManager.getConfiguration(FlipperConfig.GROUP, PERIOD_KEY);
		for (String x : PERIODS)
		{
			if (x.equals(p))
			{
				return x;
			}
		}
		return "3d";
	}

	private void setPeriod(String p)
	{
		run(() ->
		{
			configManager.setConfiguration(FlipperConfig.GROUP, PERIOD_KEY, p);
			itemFetched.clear();
			summaryTick();
			refreshPanel();
		});
	}

	/** "Track this set" on a recipe: the bot puts it in 🧩 My sets; the summary then shows it under your sets. */
	private void trackSet(int setId)
	{
		run(() ->
		{
			apiClient.track(this, setId);
			summaryTick();
			refreshPanel();
		});
	}

	/**
	 * Once per login, a few seconds after the replay: a slot the plugin last saw active that is now empty was collected
	 * elsewhere (mobile), so its trades were never seen. The panel asks to add them from the GE History.
	 */
	private void checkCollectedElsewhere()
	{
		if (missedChecked || client.getGameState() != GameState.LOGGED_IN || System.currentTimeMillis() - loginAtMs < LOGIN_BURST_MS + 3_000)
		{
			return;
		}
		missedChecked = true;
		long hash = client.getAccountHash();
		GrandExchangeOffer[] offers = client.getGrandExchangeOffers();
		if (hash == -1 || offers == null)
		{
			return;
		}
		SavedOffer[] now = new SavedOffer[Math.min(offers.length, SLOTS)];
		for (int i = 0; i < now.length; i++)
		{
			now[i] = offers[i] == null ? null : SavedOffer.from(offers[i]);
		}
		List<OfferTracker.Missed> found = tracker.collectedElsewhere(hash, now);
		for (OfferTracker.Missed x : found)
		{
			x.name = itemManager.getItemComposition(x.itemId).getName();
			missed.removeIf(o -> o.itemId == x.itemId && o.side == x.side);
			missed.add(x);
			log.debug("offer collected outside RuneLite: item {}", x.itemId);
		}
		if (!found.isEmpty())
		{
			refreshPanel();
		}
	}

	/** "Got it" on a collected-elsewhere notice. */
	private void dismissMissed(int itemId)
	{
		missed.removeIf(o -> o.itemId == itemId);
		refreshPanel();
	}

	/** The "+ Add" button on a history line: the bot adds it unless it already has that trade. */
	private void addHistory(HistoryRow row)
	{
		historyStatus.put(row.key(), "adding…");
		refreshPanel();
		run(() ->
		{
			String status = apiClient.addHistory(this, row);
			historyStatus.put(row.key(), status);
			if ("added".equals(status) || "tracked".equals(status))
			{
				missed.removeIf(o -> o.itemId == row.itemId && o.side == row.side);
			}
			summaryTick();
			refreshPanel();
		});
	}

	/** Favourites (owner 8 Nov): items to keep an eye on, stored in the plugin settings. */
	java.util.Set<Integer> favourites()
	{
		java.util.Set<Integer> out = new java.util.LinkedHashSet<>();
		String raw = configManager.getConfiguration(FlipperConfig.GROUP, FAVOURITES_KEY);
		if (raw != null)
		{
			for (String p : raw.split(","))
			{
				try
				{
					out.add(Integer.parseInt(p.trim()));
				}
				catch (NumberFormatException ignored)
				{
					// a broken entry is skipped
				}
			}
		}
		return out;
	}

	static final String FAVOURITES_KEY = "favourites";

	private void toggleFavourite(int itemId)
	{
		java.util.Set<Integer> f = favourites();
		if (!f.remove(itemId))
		{
			f.add(itemId);
		}
		StringBuilder b = new StringBuilder();
		for (int id : f)
		{
			b.append(b.length() == 0 ? "" : ",").append(id);
		}
		run(() ->
		{
			configManager.setConfiguration(FlipperConfig.GROUP, FAVOURITES_KEY, b.toString());
			refreshPanel();
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		// The saved tracking state lives in the same config group; its own writes are not a settings change. The refresh runs on
		// the worker, never inside the save that fired this event (that save holds the state lock).
		if (FlipperConfig.GROUP.equals(e.getGroup()) && !ConfigTrackingStore.KEY.equals(e.getKey()))
		{
			run(this::refreshPanel);
		}
	}

	/** Coins in the inventory, read once per offer event. Null when the inventory is not loaded. */
	private Long coins()
	{
		ItemContainer inv = client.getItemContainer(InventoryID.INVENTORY);
		if (inv == null)
		{
			return null;
		}
		long total = 0;
		for (Item i : inv.getItems())
		{
			if (i.getId() == ItemID.COINS_995)
			{
				total += i.getQuantity();
			}
		}
		return total;
	}

	private List<OfferRow> readRows()
	{
		List<OfferRow> rows = new ArrayList<>();
		GrandExchangeOffer[] offers = client.getGrandExchangeOffers();
		if (offers == null)
		{
			return rows;
		}
		for (int slot = 0; slot < offers.length; slot++)
		{
			SavedOffer o = SavedOffer.from(offers[slot]);
			if (o.getPhase() == Phase.EMPTY)
			{
				continue;
			}
			String name = itemManager.getItemComposition(o.getItemId()).getName();
			rows.add(new OfferRow(slot, o.getSide(), o.getPhase(), o.getItemId(), name, o.getQuantitySold(), o.getTotalQuantity(), o.getPrice(), profitPerItem(o), slotActiveMs.get(slot)));
		}
		return rows;
	}

	// ---- helpers for the in-game displays

	/** Known average buy price per piece for the logged-in account. */
	OptionalLong knownCost(int itemId)
	{
		AccountState a = state == null || accountHash == -1 ? null : state.accountOrNull(Long.toString(accountHash));
		return a == null ? OptionalLong.empty() : a.getCostBasis().averageCost(itemId);
	}

	/** The bot's sell prices for an item you hold (same numbers as Discord); null when the bot has none. */
	Summary.SellAdvice sellAdvice(int itemId)
	{
		Summary s = summary;
		if (s == null || s.sellAdvice == null)
		{
			return null;
		}
		for (Summary.SellAdvice a : s.sellAdvice)
		{
			if (a.itemId == itemId)
			{
				return a;
			}
		}
		return null;
	}

	/** Profit per piece after tax for a sell offer; null for anything else or when the buy price is unknown. */
	Long profitPerItem(SavedOffer o)
	{
		if (o.getSide() != Side.SELL || o.getPhase() == Phase.EMPTY || o.getPrice() <= 0)
		{
			return null;
		}
		OptionalLong cost = knownCost(o.getItemId());
		return cost.isPresent() ? Tax.afterTax(o.getItemId(), o.getPrice()) - cost.getAsLong() : null;
	}

	// ---- worker thread: network

	private void sendTick()
	{
		try
		{
			outbox.tick();
			refreshPanel();
		}
		catch (RuntimeException e)
		{
			log.debug("OSRS Flipping: send tick failed: {}", e.getClass().getSimpleName());
		}
	}

	private void summaryTick()
	{
		try
		{
			if (!enabled() || baseUrl().isEmpty() || code().isEmpty())
			{
				return;
			}
			FlipperApiClient.SummaryResult r = apiClient.summary(this, effectiveBudget(), period());
			// The items in your GE slots get their item screen too, so every slot (buy or sell) can be coloured.
			for (OfferRow o : offerRows)
			{
				itemInfo(o.itemId);
			}
			if (r.summary != null)
			{
				summary = r.summary;
				summaryError = null;
			}
			else
			{
				summaryError = r.error;
			}
			refreshPanel();
		}
		catch (RuntimeException e)
		{
			log.debug("OSRS Flipping: summary failed: {}", e.getClass().getSimpleName());
		}
	}

	/** The budget typed in the panel; without it the bot uses the gp it was sent, if the player opted in. */
	private Long effectiveBudget()
	{
		return manualBudget;
	}

	private void setBudget(Long gp)
	{
		manualBudget = gp;
		run(this::summaryTick);
	}

	private void clearParked()
	{
		run(state::clearParked);
		run(this::refreshPanel);
	}

	private void resolveHeld(boolean send)
	{
		run(() -> outbox.resolveHeld(send));
		run(this::refreshPanel);
	}

	private void run(Runnable r)
	{
		executor.execute(r);
	}

	private void refreshPanel()
	{
		if (panel != null && outbox != null)
		{
			PanelModel m = new PanelModel(outbox.view(), enabled(), !baseUrl().isEmpty() && !code().isEmpty(), offerRows, summary, summaryError, manualBudget, config.sendGp());
			m.history = historyRows;
			m.historyStatus = new java.util.HashMap<>(historyStatus);
			m.favourites = favourites();
			m.missed = new ArrayList<>(missed);
			m.period = period();
			panel.update(m);
		}
	}

	// ---- SendSettings (read at every attempt; the code is never logged)

	@Override
	public boolean enabled()
	{
		return config.sendTrades();
	}

	@Override
	public String baseUrl()
	{
		String u = config.serverUrl();
		return u == null ? "" : u.trim();
	}

	@Override
	public String code()
	{
		String c = config.linkCode();
		return c == null ? "" : c.trim();
	}

	@Override
	public boolean includeAccount()
	{
		return config.sendAccount();
	}

	@Override
	public boolean includeGp()
	{
		return config.sendGp();
	}
}
