# OSRS Flipping

OSRS Flipping sends your Grand Exchange trades (bought, sold, partly filled, cancelled) to **your own OSRS Flipping Discord bot** and shows your flipping profit in a side panel. It **only reads and shows**: it never clicks, places or changes offers, or fills in prices or quantities. You do everything in the game yourself.

## What it does

- Tracks every Grand Exchange slot per account. Several accounts on one pc stay apart, and a partly filled offer that completes or is cancelled counts once.
- Side panel with five tabs: **Slots** (running offers), **Flips** (your latest flips), **Owned** (what you hold), **Sets** (your sets and recipes) and **Stats** (profit after tax, per item and per account). It can also show the bot's best flip for your gp.
- In game: your sell offers get a coloured border based on the bot's prices, an info box shows the prices of the item you selected in the Grand Exchange, and inventory items show their profit in a tooltip. You can switch these off in the settings.
- Traded on mobile? Open the Grand Exchange history and press **+ Add** in the side panel to add a trade the plugin did not see.

## Link the plugin to your bot

You need a Discord server that uses the OSRS Flipping bot.

1. Ask the owner of the bot for the **Server URL** (it starts with `https://`).
2. In Discord, use `/runelite link`. The bot shows a code that only you can see.
3. In RuneLite, open the settings of **OSRS Flipping**. Paste the code at **Link code** and fill in the **Server URL**.
4. Turn on **Send trades** and accept the warning. Nothing is sent before you do this.

Lost your code? Use `/runelite link` again and paste the new code.

## Privacy

- **Sending is off by default.** While it is off, the plugin makes no network requests at all.
- When it is on, the plugin also asks the bot for prices, so the bot sees which items you look at in the Grand Exchange or open in the side panel. A budget you type, a set you track and a trade you add from the Grand Exchange history are sent too.
- When it is on, the plugin sends the item, buy or sell, quantity, gp, status, time and a random offer id of your Grand Exchange offers to the Server URL you filled in. That server also sees your IP address. It is not controlled or verified by the RuneLite developers.
- Your account name and account hash, and the gp in your inventory, are only sent if you turn on **Send account name and ID** or **Send gp stack**. Both are off by default.
- Keep your link code private.
- Trades that could not be sent wait on your computer until the bot has confirmed them.

## Good to know

- Only Grand Exchange offers are tracked. Shop sales, trades with other players and dropped items are not seen.
- Tax is worked out per fill, so the profit can be 1 gp off when one fill mixes prices.

## License

BSD 2-Clause, see `LICENSE` and `THIRD_PARTY_NOTICES.md`.

Not affiliated with Jagex. RuneScape and Old School RuneScape are trademarks of Jagex Limited.
