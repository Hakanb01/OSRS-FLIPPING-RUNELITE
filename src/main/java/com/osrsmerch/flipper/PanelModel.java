package com.osrsmerch.flipper;

import java.util.Collections;
import java.util.List;

/** Everything the panel shows, in one object, so the panel is only drawing. Built off the Swing thread, drawn on it. */
public final class PanelModel
{
	final OfferOutbox.View link;
	final boolean sendingEnabled;
	final boolean linkConfigured;
	final List<OfferRow> offers;
	/** Null until the bot answered once. */
	final Summary summary;
	final String summaryError;
	/** The budget typed in the panel, or null. */
	final Long manualBudget;
	final boolean gpOptIn;
	/** GE history lines on screen (empty when the history window is closed). */
	List<HistoryRow> history = Collections.emptyList();
	/** What the bot said per added history line (key -> added / tracked / no-buy / adding…). */
	java.util.Map<String, String> historyStatus = Collections.emptyMap();
	/** Offers collected outside RuneLite (mobile) since the plugin last saw them: their trades may be missing. */
	List<OfferTracker.Missed> missed = Collections.emptyList();
	/** Favourite item ids. */
	java.util.Set<Integer> favourites = Collections.emptySet();
	/** The period for Merch and time of day ("4h" .. "7d"). */
	String period = "3d";

	public PanelModel(OfferOutbox.View link, boolean sendingEnabled, boolean linkConfigured, List<OfferRow> offers, Summary summary, String summaryError, Long manualBudget, boolean gpOptIn)
	{
		this.link = link;
		this.sendingEnabled = sendingEnabled;
		this.linkConfigured = linkConfigured;
		this.offers = offers == null ? Collections.emptyList() : offers;
		this.summary = summary;
		this.summaryError = summaryError;
		this.manualBudget = manualBudget;
		this.gpOptIn = gpOptIn;
	}
}
