package com.osrsmerch.flipper;

import java.awt.Font;
import net.runelite.client.ui.FontManager;

/** The font for the in-game texts by the "Text size" setting (owner 9 Nov). */
final class TextFonts
{
	private TextFonts()
	{
	}

	static Font of(FlipperConfig.TextSize size)
	{
		if (size == FlipperConfig.TextSize.LARGE)
		{
			return FontManager.getRunescapeBoldFont();
		}
		if (size == FlipperConfig.TextSize.NORMAL)
		{
			return FontManager.getRunescapeFont();
		}
		return FontManager.getRunescapeSmallFont();
	}
}
