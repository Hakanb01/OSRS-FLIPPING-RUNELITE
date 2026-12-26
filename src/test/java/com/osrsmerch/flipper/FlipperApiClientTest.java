package com.osrsmerch.flipper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import com.google.gson.Gson;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.OkHttpClient;
import org.junit.Test;

/** With "Send trades" off nothing may leave the computer, whichever button is pressed. */
public class FlipperApiClientTest
{
	private final AtomicInteger requests = new AtomicInteger();
	private final TestSupport.Settings settings = new TestSupport.Settings();
	private final HistoryRow row = new HistoryRow(4151, "Abyssal whip", Side.BUY, 1, 1_500_000);

	/** Counts every request and stops it before it reaches the network. */
	private FlipperApiClient client()
	{
		OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain ->
		{
			requests.incrementAndGet();
			throw new IOException("no network in tests");
		}).build();
		return new FlipperApiClient(http, new Gson());
	}

	@Test
	public void sendingOffMakesNoRequestAtAll()
	{
		settings.enabled = false;
		FlipperApiClient c = client();
		assertFalse(c.send(null, settings).success());
		assertNull(c.summary(settings, 1_000_000L, "3d").summary);
		assertNull(c.item(settings, 4151, "3d"));
		assertFalse(c.track(settings, 12960));
		assertEquals(FlipperApiClient.OFF_TEXT, c.addHistory(settings, row));
		assertEquals(0, requests.get());
	}

	@Test
	public void sendingOnReachesTheBot()
	{
		FlipperApiClient c = client();
		c.summary(settings, null, "3d");
		c.item(settings, 4151, "3d");
		c.track(settings, 12960);
		c.addHistory(settings, row);
		assertEquals(4, requests.get());
	}
}
