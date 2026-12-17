# Ghostar Donut Auction

A client-only Fabric mod for Minecraft **26.4**: hold the item you want to sell in your main hand, press `M`, and it looks up the price and lists it on the **DonutSMP auction house** automatically. No server-side install needed.

> A Donut auto-auction mod by Ghostar, using the same price-check logic as Ghostar AutoFish's AH listing. MIT licensed.

[中文 README](README.md)

## How to use

1. Hold the item to sell in your **main hand** (hold a full stack to sell a stack; the count is matched too).
2. Press `M`. The mod automatically:
   - Searches the auction house by the item's **English name**, e.g. `/ah diamond_sword`, `/ah fishing_rod` (English even on a Chinese client);
   - Pages through listings of the same item and count. **Enchantments are compared**: a listing counts when it has every enchantment yours has at an equal or higher level (extra or better enchantments are fine); the first such listing sets the price. Durability and Curse of Vanishing are ignored; variant-defining properties (potion contents, armor trim, shulker box contents, …) must match;
   - Reads the auction price from the listing's last lore line, closes the GUI, re-verifies the main hand still holds the same item, then lists it with `/ah sell` at a tiered undercut; under a 10k reference price it skips the AH and sells directly via `/sell`.
3. On-screen messages show what is being checked and the listing price. Press `M` again while checking to cancel; closing the AH GUI manually also cancels.

## Rules

| Case | Behaviour |
| --- | --- |
| Tiered undercut | Reference **≥1m**: **0.1m** below (configurable), floored to e.g. `1.2m` (never `1234k`); `b` level likewise. **Over 300k**: **3k** below. **100k–300k**: **2k** below. **10k–100k**: **0.5k** below (listed as a plain number, e.g. `49500`) |
| Reference under 10k | Not listed on the AH; sold directly via `/sell`: sends `/sell`, shift-clicks only the main-hand item into the sell GUI, clicks the bottom-right sell slot; nothing else is touched, and the result is reported |
| No match on any page | Nothing is listed. Listings are **never left-clicked** (that would buy them); only the bottom-right slot is clicked to turn pages |
| AH GUI slow to open | Waits 20s, resends `/ah` once and waits another 20s, then gives up |
| Reference price not above the undercut | Only possible with an oversized m-level undercut; nothing is listed, with a message; lower it in settings |
| Main-hand item changed midway | Nothing is listed — selling the wrong item is worse than not selling |
| Empty main hand | A prompt to hold an item first; nothing happens |

## Keys and settings

| Key | Action |
| --- | --- |
| `M` | List the main-hand item (press again while checking to cancel) |
| `Shift+M` | Settings: m-level undercut, UI language (English/中文， English by default) |

`M` can be rebound under Options → Controls → Miscellaneous. Settings live in `config/ghostar-donut-auction.properties` and save immediately:

| Key | Meaning | Default |
| --- | --- | --- |
| `language` | UI language: `en` / `zh` | `en` |
| `auction_undercut_m_tenths` | m-level undercut in 0.1m units (reference ≥ 1m) | `1` (0.1m) |

## Install

Requires Minecraft **26.4**, Fabric Loader **≥0.20.1**, [Fabric API](https://modrinth.com/mod/fabric-api) **0.169.4+26.4**, Java **≥25**.

Drop `ghostar-donut-auction-1.1.1+26.4.jar` and Fabric API into your `mods` folder. Client-only; the server needs nothing.

## Source layout

| File | Role |
| --- | --- |
| `GhostarDonutAuctionClient` | Entry point: registers the M key, ticks the listing state machine |
| `core/AuctionHandler` | Listing state machine: English-name `/ah`, enchantment comparison, paging, price reading, undercut `/ah sell` |
| `core/Enchants` | Reads enchantment registry ids and levels (accurate in any client language) |
| `core/Texts` | English/Chinese UI text |
| `config/AuctionConfig` | Config load/save (language, undercut) |
| `screen/SettingsScreen` | Shift+M settings screen |

## Note

Automation may violate server rules; check DonutSMP's rules before using it, at your own risk. Watch the first run to confirm the item checked, the price read, and the listing price are all correct.
