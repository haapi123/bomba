<p align="center"><img src="docs/banner.png" alt="BetterLoka — the companion mod for Loka" width="680"></p>

# BetterLoka

A client-side Fabric mod for **[Loka](https://lokamc.com)** (`play.lokamc.com`), Minecraft **26.3**.

> **Loka's rules.** Loka's staff publish
> [what a mod may and may not do](https://forums.lokamc.com/threads/allowed-clients-mod-features.12306/),
> and every feature of a mod has to be allowed, switched on or not. See
> [Loka's mod rules](#lokas-mod-rules) for what BetterLoka leaves out because of them.

BetterLoka adds an in-game menu, opened with a key you bind yourself, that pulls live data from
Loka's public API and from [EldritchBot](https://eldritchbot.com). It is entirely client-side: it
never talks to the game server and sends nothing about you anywhere — with one exception you opt
into: a question you ask **Loka Assistant** goes, with your name, to the assistant server you set.

## Modules

![The BetterLoka menu](docs/menu.png)

| Module | Status |
| --- | --- |
| **Leaderboard** | Working (Elo opens in the browser, below) |
| **Player Finder** | Working |
| **Translator** | Working |
| **Loka Market** | Working |
| **Loka Map** (with towns) | Working |
| **Town Logger** | Working |
| **Loka Grinder** | Working |
| **Loka Helper** | Working |
| **Loka Calculator** | Working |
| **Loka Assistant** | Working (needs the BetterLoka server) |

Each module is a tile with its icon and a line on what it does; **Join our Discord**, under them,
opens the official BetterLoka Discord, [discord.gg/3Wwbq8mrKR](https://discord.gg/3Wwbq8mrKR). It goes
through the game's own "open this link?" screen first, which shows the address and also offers to copy
it instead. **Colours**, beside it, opens the mod's colours (below), and the Leaderboard has a gold
banner of its own across the top.

### The look

Every module opens in a window of the same kind: by default a navy panel over the game, with the logo, the
module's name and what it is for along its header, and **×** in the corner (Esc works too) — there is
no Back button to find any more. Inside, the game's own buttons and text boxes are drawn in the same
style rather than the game's stone: navy, lighter under the pointer, a gold edge on the box being typed
in, and a gold bar under the chosen tab. Cards have rounded corners, scroll bars are thin, and the
timers, coordinates and waypoints over the world sit in small navy boxes of the same kind.

The window is as big as the module needs and shrinks to fit a small screen, so every module works from
GUI scale 2 at 1080p down to GUI scale 3 at 720p. The duel screen keeps its own layout, in the
same colours.


### Colours

![Colours](docs/colours.png)

**Colours**, at the bottom of the menu, changes the whole mod at once: nine ready-made palettes, or
your own background, accent and text colour from a picker or a `#RRGGBB` code, and how see-through the
windows are. Everything drawn in the mod's navy and gold is worked out from those three, so cards,
edges, buttons and the boxes over the world all follow, and the screen changes as you drag, so it is its
own preview. The picker only goes as light or dark as can still be read. Colours that mean something —
green for a win, a rank, a K/D's band — stay as they are. **Reset to default** brings back the original.

## Leaderboard

![Leaderboard](docs/leaderboard.png)

The top 20 of Loka at one thing at a time: the first three on a podium in their own skins in 3D, the
rest listed beside it, your own line lit up. A click on a player opens them in the Player Finder.
Nothing is read until a board is opened, and one still being read shows how far it has got.

| Board | What it counts | Where from |
| --- | --- | --- |
| **Ranked Potion** | Ranked 1v1: the rank, then wins–losses | Loka's player records at `api.lokamc.com`, collected by the [BetterLoka server](#betterloka-server) |
| **Kills** | Kills in Conquest fights this calendar month (New York time), without RIVI | Loka's battle archive |
| **Charges** | Charges taken this month | EldritchBot's fight pages, each read once and kept |
| **Elo** | Opens the leaderboard in your browser | — |
| **RIVI kills** | Kills in RIVI fights, all time or this month | Loka's battle archive |

Kills, charges and RIVI kills open at once: the [BetterLoka server](#betterloka-server) adds them up in
its database as fights end, and the mod asks it for the finished boards in one small request. When the
server does not answer within a couple of seconds, or its numbers are hours old, the mod reads the
sources itself, as far as it has got shown meanwhile: the month's kills take a minute, RIVI of all time
several, the first time.

**Ranked comes from the server alone.** Loka's own [arena leaderboard](https://lokamc.com/leaderboards/arena)
cannot be read by a program: the page first has Cloudflare check that a person is looking, and the
service behind it answers `403` to anything that has not passed. BetterLoka does not try to get round
that. Loka's public API does give each player's rank, wins and losses, one player at a time, so the
BetterLoka server asks about everyone who has fought in the last half year — some 3,400 players, one a
second, so the first round takes about an hour — and the top is asked again every ten minutes. Without
the server the board says so and offers the website.

**Elo is not listed in the mod.** The `robots.txt` of loka-elo.pages.dev says its data files are not for
game mods and to ask the owner first, so the board only links to the page. With the owner's word,
`Leaderboards.ELO_PERMITTED` is the one thing to change.

## Player Finder

![Player Finder](docs/player-finder.png)

Type a Loka player's name, hit Search, and their whole Conquest record comes back in about a second,
laid out like a market item's profile:

- **On the left, the player themselves** — their own skin in 3D, turning slowly on a stand over a
  glow in their K/D's colour. Drag it to turn it yourself. Under it: their name, their Loka rank, when they first appeared on Loka, and their **K/D** on
  a tag at the foot of the stand.
- **On the right, the numbers**, in coloured tiles:
  - **Conquest Elo** — the rating, the place on the leaderboard, the best it has been and how many
    rated fights it rests on, from [loka-elo.pages.dev](https://loka-elo.pages.dev) (below); the
    rating hangs on a second tag at the foot of the stand, beside the K/D
  - **Combat** — kills, deaths, K/D, assists, first bloods, close calls, and their nemesis (whoever
    has killed them most)
  - **Conquest record** — wins, losses, fights, win rate, and a bar of wins against losses
  - **Supplies used** — golems, lamps, potions, pearls, food and ancient ingots
  - Their **town** — level, continent, member count, whether it is recruiting — and **who they
    currently fight for**, since Loka lets players reinforce towns other than their own
  - **RIVI vs Conquest**, and their **last 5 fights** (below); on your own profile, **Ranked 1v1** too

The skin is the one the game already has when the player is on the same server; anybody else's is
asked of Mojang by UUID and drawn by the game's own skin manager, exactly as for a player you meet.
Until it arrives — a moment — the default skin stands in.

![Career statistics](docs/player-finder-stats.png)

Name lookup is case-insensitive.

### Trait chips

![Trait chips](docs/player-finder-traits.png)

A row of coloured chips under the name, summing up how someone plays. Hover one and it says what
earned it. Green, yellow, red — and **no chip at all** when there is nothing to base one on, because
"does not duel" and "duels badly" are different claims and only one of them is an accusation.

| Chip | Green | Yellow | Red | Absent |
| --- | --- | --- | --- | --- |
| **K/D** | above 3.00 | 1.00 to 3.00 | below 1.00 | never fought |
| **Active** | every listed fight inside 30 days | 1–8 fights in 30 days | none in 30 days | — |
| **Charge** | 0.70+ charges a fight | 0.15 to 0.70 | below 0.15 | under 10 fights |
| **Duels** | above Diamond III | Emerald I to Diamond III | below Emerald I | anybody but you; not on either ladder |

Two of these are not quite what was asked for, because the data does not go that far:

- **Charge** was meant to be a success rate. Nothing publishes one: EldritchBot records every charge
  a player *took* — the count matches their golems and lamps exactly, in every fight checked — and no
  source anywhere records how many they went for, so there is no denominator to divide by. Charges
  per fight is the measure the data supports, and it still separates the dedicated charge-takers
  from the players who never touch it. The cuts are 0.70 and 0.15; across a sample of live careers
  the spread ran 0.00 to 2.15 with a median of 0.64, so 0.70 is about the top third.
- **Active** was meant to be "more than 10 fights in 30 days". EldritchBot lists nine recent fights
  and stops, so past nine there is nothing to count. Green therefore means *every listed fight was
  inside the window* — at least nine, and the list ran out — which the tooltip says outright.

### RIVI vs Conquest

![RIVI split](docs/player-finder-rivi.png)

The two formats side by side — kills, deaths, assists and K/D each.

A fight is RIVI when EldritchBot names its map `the_*`: the_rivi_shores, the_jade_highlands,
the_verdant_hollows. Across every fight sampled those run about twenty players, against fifty to two
hundred and seventy on the Conquest territories, whose maps are named after the biome exactly as
Loka's own territory list has them. A live test re-checks that on every run, because if the naming
ever changes the split would quietly file fights under the wrong format.

**This is a sample, not a career.** EldritchBot publishes career totals as one lump and lists only
the nine most recent fights per player, and which map a fight was on is on that fight's own page —
so the split can only cover those nine, and the header says how many it is over.

### Month

![Month tab](docs/player-finder-month.png)

The current calendar month: fights, wins, losses, win rate, K/D, kills, deaths, assists, golems,
lamps, potions, pearls, and how many of the month's fights were RIVI. Same nine-fight ceiling, same
caveat in the header.

### Ranked 1v1

![Ranked 1v1](docs/player-finder-ranked.png)

**On your own profile only**: Loka's staff allow a mod to show you your own duel statistics, not
another player's. Below the Conquest record, both of Loka's ranked 1v1 ladders — Potion and Barebones — with this
season's **duels, wins, losses, win rate, rank** and ladder position, and underneath it the **best
rank they have ever held and the season they held it in**.

Loka's ladder pages answer only a browser that has passed a human check at the moment. While that is so
the card is filled from your own record on Loka: the rank, the wins and the losses, without the place
or the past seasons. What follows is how it is read when the ladders do answer.

Loka publishes ladders rather than players, so a lookup means fetching a ladder and indexing it: the
current standings are two requests and arrive with the rest of the profile. "Best rank ever" needs
every past season's final table — about forty requests — so it is built once in the background and
the line fills in when it lands. Both are shared by every player you then look up.

A season's weekly snapshots are cumulative, which is what makes its **last published week** that
season's result and keeps this to one table per season rather than one per week. Players are followed
by UUID, not by name, because names change between seasons.

### Conquest Elo

![Conquest Elo](docs/player-finder-elo.png)

[Loka Elo](https://loka-elo.pages.dev) rates every Conquest player from their fights. The site
publishes its whole leaderboard as one static file — every rated player with UUID, name, former
names and rating — which is exactly what its own page loads, and that file is all the mod reads: about
a megabyte compressed, fetched once per version (the site regenerates it about daily), kept on disk
(`elo.json`) and checked for a newer one every half hour. The site's `/api/` is behind a challenge
and disallowed to robots, and is never touched; players the site hides are hidden here too.

> **To be settled with the site's owner:** its `robots.txt` now also rules out game mods, the data files
> included, unless the owner agrees. The Player Finder has read them since 0.41, before anybody here
> noticed. The mod's own test runs no longer do.

Because the whole leaderboard is on disk, a lookup is instant and costs nothing — and it needs no
request per player.

### A player who has renamed

EldritchBot answers by name, so somebody who renamed yesterday 302s away from their new one, and an
old name finds nobody at all — even while they are standing on the server. The mod finds the
**account** behind the name instead and asks EldritchBot by UUID, which it answers whatever the
player is called today. The account comes from the Elo leaderboard, which lists **every name each
account has had** — so a search for `jagardumm` finds Blissterz, `Rezorie` finds spookyrezor and
`xPabloFights_YT` finds babisoy, none of which Loka's own lookup could — or else from Loka. The card
shows the current name.

### Why a search is quick, every time

Searching the same names over and over against the live services, with everything the game runs in
the background running too, turned up the stall that came and went: **api.lokamc.com** sits behind
several nodes, each with a budget of about thirty requests refilling at about one a second, and when
background work spent a node's budget it answered 429 with a wait of up to **33 seconds**. The mod
held every request to the host for all of it — and the Player Finder's headline waited on Loka's
record of the player, so a search sat on "Searching" for half a minute with EldritchBot's numbers long
since in. Now:

- **The headline does not wait on Loka.** EldritchBot's numbers go out the moment they are in; Loka's
  rank and account age follow when Loka answers.
- **A 429 on background work holds back only background work.** One on a request somebody is waiting
  on holds it at most a second and a half, since the retry may well reach another node.
- **Background work stays under Loka's refill**: at most one and a half requests a second, and it stops
  while any node reports its budget low — the lowest reading of the last five seconds, not the last
  one, since readings alternate between nodes.

Sixteen searches in a row (renamed players included) under that load: every headline in 0.3–1.5 s.

## Translator

![Translator](docs/translator.png)

For playing on an English-speaking server without speaking English.

- **Reading**: turn *Auto-translate* on and every chat line is translated into your language as it
  arrives. The Translator shows the translation with the original underneath.
- **Writing**: type a reply in your own language, press **Translate**, and **Copy** puts the English
  version on your clipboard — paste it into chat.

Messages are listed newest first as `Name: message`. Only actual chat is kept — join notices,
territory announcements and command output are filtered out, so the conversation is not buried and
no requests are wasted translating them.

**Town and alliance chat are translated too**, and marked as such: a `[Town]` or `[Alliance]` badge
and a coloured spine down the left of the card. Loka does not label those channels in the text — it
colours them, green for town and light blue for alliance — so the mod reads the colour off the
message rather than its wording, and matches by hue so a hand-picked shade still counts. Team chat
is also parsed more loosely once identified, since it is often written `Name » message` rather than
`Name: message`.

Both languages are pickers, so this works for any pair, not just Polish and English. The mod never
sends anything to the Minecraft server itself; you always paste it yourself.

**Translated by AI.** Lines go to the BetterLoka server (the one behind Loka Assistant), which
translates them with Claude — its cheapest model, Claude Haiku 5.5, with thinking off and effort low,
since a line of chat needs no deliberation. It reads slang, abbreviations and mixed languages better
than a plain machine translator, and keeps names, coordinates and commands as they are. To keep it
cheap:

- lines asked for within a moment of each other go **together**, up to twenty a request (opening the
  Translator on sixty lines of chat is three or four requests, not sixty);
- the server **keeps every translation**, so a line every player with the Translator open asks for is
  paid for once, and the mod keeps its own too;
- each player has a daily allowance of new lines (2000 by default), and translations spend from the
  same monthly budget as Loka Assistant. Roughly, a thousand lines cost two cents.

The API key stays on the server; the mod logs in to it the way Loka Assistant does. **When the server
cannot translate** — it is down, out of budget, the allowance is spent, or the game has no Minecraft
login — the line goes to Google's free translator instead, as before, and the server is left alone
for a while (a minute, or a quarter of an hour when it is out of budget). Under your own translated
text it says which did it: `English → Polski · AI` or `· Google`. The server does not write the lines
down anywhere; they are other players' chat. `translatorAi` in `config/betterloka/config.json` turns
the AI off, and every line goes to Google.

## Loka Market

![The market square](docs/market-square.png)

The Market opens on a **market square**: a stall for each kind of goods, drawn in three quarters
view out of the game's own block textures — a planked counter, posts, a striped awning in the
stall's colour — with the goods it has most of standing on the counter as real little item models.
Hovering a stall says what it sells and how much of it there is; clicking it opens the stall.

Fifteen stalls: **Building Blocks, Colored Blocks, Misc Building, Nature, Redstone, Materials,
Food & Farming, Brewing, Enchanting, Loka & Misc, Tools, Weapons, Armor, Nether, End**. Loka's API
has no categories — an offer is an item type, a price and a seller — so the stalls are the mod's
own, modelled on the game's creative tabs: every item is placed by its id (`_sword`, `_wool`,
`_ore`...), checked by a test against all 1,658 items in the game and every type on the market.
Loka's own items — Recall Stones, Reinforced Hoppers, Void Storage markers — are listed under a
type of Loka's over an ordinary material, and go to **Loka & Misc** with a *Loka* badge.

The square is the whole market: every page of `/market_sales` (the API hands out twenty offers a
page, so about forty-five requests), fetched ahead of time in the background and kept for ten
minutes. **Refresh** fetches it again now — on threads of its own and as a request somebody is waiting
on, which brings it in within a few seconds (measured: 45 pages in 3.7 s with the battle archive,
the ranked history and a stream of searches all running alongside). It used to queue behind those
in the shared background lane, paced as work nobody was watching, and took minutes.

![A stall and its Filter](docs/market-stall.png)

A stall lists every offer it has: the item in a slot, with its count, wear and enchantment glint;
its name in its own colours; the seller and when it was listed; the price and how many are left.
Hovering the item shows its tooltip. A field narrows the stall down by name or enchantment
(`mending`), and **Filter** puts it in one of four orders: **Newest**, **Oldest**, **Most
expensive**, **Cheapest**.

![Search](docs/market-search.png)

**Search** works as before: type an item — `diamond sword`, or `xp bottle` for Loka's own bottles —
and get every offer of it, with type suggestions as you type and the same Filter.

![An item's profile](docs/market-profile.png)

Clicking any offer opens its **profile**: the item four times its size on a stand, turning slowly,
with its name and lore exactly as the game colours them, its enchantments, durability or potion
effect, the seller, when it was listed, and what it costs a unit, an item and all told. **Other
offers** searches the same item; **Copy seller** puts the seller's name on the clipboard.

Prices are read as Loka's API documents them: `price` is for one unit, a stack of `stackSize`
items, of which `quantity` are left. A stack of sixty-four gunpowder at 390 is about six shards a
powder, and orders by price compare the price of one item, so a stack and a single can be compared.

## Loka Grinder

![Shulker timer](docs/grinder-shulker.png)

Countdowns for the things worth grinding. The timers live outside the screen, so they keep running
with the menu shut — a twenty-minute countdown that only advanced while you watched it would be no
use at all.

- **Shulker Timer** — 20 minutes, started by the box in the corner of the card or by its key.
- **Glowstone** — 3 hours, adjustable in five-minute steps with the `-` and `+` buttons.
- **Shrines Grinder** — the Nether shrines, with their coordinates and how far each is. Their
  waypoints show only in the Nether, with a switch for all of them and one per mob. Each shrine has
  a 20-minute timer (adjustable) that you start with its **Start** button when you have cleared it,
  and, if you want, a reminder in your own chat when it runs out. **Statistics** keeps what each
  shrine has given you: the inventory when you walked onto its ground, against the inventory ten
  seconds after you pressed Start.

**Every timer is started by hand.** Nothing starts one for you: BetterLoka does not watch kills or
read the server's purge messages to start a timer.

Both have a **keybind** (`G` and `H` by default, rebindable in Options → Controls) that starts the
timer without opening anything, which is the point of it while you are grinding. Pressing it again
restarts the countdown — the second kill of the night should not be ignored because the first timer
is still running — and pressing it on a timer that has already run out clears it.

### On-screen countdown

![Countdown](docs/grinder-hud.png)

A running timer counts down in the **top right of the screen**: shulkers in purple, glowstone in
gold. It draws nothing until a timer is started, disappears when the timer is cleared, and each one
can be switched off from its own tab in the Loka Grinder screen.

## Loka Map

![Loka Map](docs/map-kalros.png)

**M** opens the map from the game, exactly as it was closed: the same continent, place and zoom, the
same territory chosen and the same panel open. M again closes it. The place and the zoom on every
continent are kept between starts of the game. **You are the arrow**, turned the way you look, with a
ring round it so it is found at once; the arrow button under the zoom buttons goes to you from anywhere.
Nobody else is ever on the map.

### Minimap

![Minimap](docs/minimap.png)

The same map in the top left corner while you play, with you in the middle, whose territory you stand
on under it, your waypoints (one further off waits on the edge it lies past) and the important places.
**=** zooms in and **-** zooms out, a tap at a time or held down, from a street to half a continent;
**N** hides it and shows it again. Its size, its switch and all the keys are in **Loka Helper → HUD &
View**. It is seen from above, as Loka's website shows it: no caves, no radar, no other players. The
coordinates box moves under it when both are in that corner.

Loka's own map, drawn from Loka's own outlines, with all five continents: **Kalros, Ascalon, Garama,
Rivina and Balak**.

`map.lokamc.com` runs Dynmap and publishes each continent's territory borders as marker data — the
same file the website draws from. So the shapes here are not approximated from a beacon coordinate:
they are the real polygons, up to twenty-six sides apiece, 516 of them across the five continents.
About 440 KB in total, cached for a day, because a border moves when a territory is captured and not
otherwise.

Each territory is drawn exactly as the website draws it: its fill colour at the fill opacity the
marker file gives it, its outline colour at the file's outline opacity and weight, and the same
marker in the middle — the keep for a held territory, the plainer one for neutral ground. Those
values are copied rather than approximated because no fixed table could match them: across the five
continents the file uses six fill opacities, two outline opacities and two weights.

The claims are painted into the ground tiles once, as each tile is decoded in the background, rather
than drawn every frame. Drawing them per frame — one small quad per pixel of outline — was what made
the map lag: with a whole continent on screen it was twenty thousand quads and three tenths of a
second a frame. Painted into the tiles, a frame of the map costs well under a millisecond. When a
territory changes hands, every tile it touches is repainted in the background and swapped in place. **Hovering** one shows the card the website shows: the holding town, its alliance and
strength, its members and how many territories it holds — and **when it can be attacked**: its
vulnerability window in your own clock (its alliance's, when it is in one) and whether it is open
right now, with how long it has left or how long until it opens. See *Towns* below for how the hours
are worked out.

The markers are Loka's artwork, so they are fetched at runtime the way a browser viewing the map
fetches them and cached under `config/betterloka/map-icons` — about ten kilobytes, once, and never
bundled into the jar.

Clicking a territory names it and offers two things:

- **Set waypoint** — drawn out in the world at the place itself, through walls and terrain, with the
  distance under it in metres or kilometres. It also lists in the corner of the screen with an arrow
  that turns as you do. Only waypoints for the continent you are standing on are drawn: a marker set
  on Kalros points nowhere useful from Garama.
- **Copy coordinates** — straight to the clipboard, in the form a command will take.

**Clear waypoints** removes them all; setting one on a territory that already has one takes that one
off.

Hit-testing is ray casting against the real outline rather than a bounding box. Loka's territories
are not rectangles, and a box would hand a corner to the neighbour.

### Important places

![Important places on the map](docs/map-places.png)

Loka Helper's important waypoints are pinned on the map too, on the continents the map has (spawn,
Aladra, is not one of them): each continent's **docks**, its **resource island** and its **boss** —
Kalros' Witch Hunter, Garama's Golem, Balak's Warden. A pin is the same picture the marker in the
world carries, on a gold-edged tile pointing at the spot. Hovering one shows its name, its
coordinates and whether Loka Helper marks it in the world. They show whether or not that continent's
markers are switched on in Loka Helper: the map is where you look for them.

### Panning, zoom, and where the ground is

It opens about six territories across — measured, not guessed: Kalros's territories have a median
width of 584 blocks, and a first attempt at two blocks to a pixel put one hex wider than the whole
panel. Drag to move, scroll to zoom about the cursor, **Fit continent** to get back out.

The ground is Loka's own, the tiles its website draws, fetched from `assets.lokamc.com` at whatever
zoom the screen needs and kept on disk. Each continent's coarsest level — the whole island in a few
dozen tiles, under two hundred across all five — is fetched in the background shortly after the game
starts, so opening a continent shows the island at once and sharpens as the closer tiles arrive. The
download button under the zoom controls fetches a continent's closer levels ahead of time as well.

The map opens on the centre Loka publishes rather than the middle of the territory outlines. That is
not cosmetic either: the geometric centre of Kalros is bare sea floor with no tiles at all, against
40 of 169 at Loka's own centre.

Tiles are fetched newest first, and a request nobody has asked for again in the last second is
dropped rather than fetched. Before 0.48 they queued first in, first out, so pressing zoom in and out
a dozen times queued hundreds of tiles for views already gone; switching continent after that left
the new one blank for about ten seconds while the old queue drained. Now its ground is there within
about a second.

### Fights

![Fights on the map](docs/map-fights.png)

The fights Loka has on its books are on the map — the list the Fight Manager used to be. The
territory being fought over **blinks red**, with a sword on it and a countdown to the start, and the
continent tabs carry how many fights each has, so on opening the map it is plain where the fighting
is. The list itself starts **hidden**, so the map opens as a map: **Fights** over its top right
opens it, and picking a blinking territory or the banner of a new fight opens it on that fight.

Each fight in the list says who is fighting whom, their towns, where, whether reinforcements may be
called, when it starts, how many are warping in on each side and **what Strength a win is worth to
each side**. Clicking one flies the map to it and opens its details; so does clicking a territory
that is blinking.

![A fight's details](docs/map-fight-details.png)

The details: **when it starts** — a countdown and the clock time, in your own time zone — and when
it was declared; whether **reinforcements** are on; the **Strength at stake** — what the winner
gains and the loser loses if the attackers win and if the defenders win, and the continent's ranking
after each (see *Loka Calculator* for the arithmetic); the two sides, each with its alliance, town
and strength and how many are warping in; and the ground itself: its **mutator**, its
**bonus**, what it produces and what it is worth.

The start time is worked out, because Loka publishes none until a fight begins. It does not need to:
a fight goes off a fixed time after it is declared, and the declaration is in the record's id, a
MongoDB ObjectId. Read off two hundred fights over ten days of `/battlezones`, that time is fifteen
minutes for neutral ground, thirty for a held territory on Rivina and an hour for a held territory
anywhere else.

It is live: while the map is open the fights are asked for every fifteen seconds — one small request
— so a fight declared now is on the map within a quarter of a minute, announced across its top, and
the warping counts fill in as people sign up. Nothing is fetched while the map is shut.

### Towns

![A town](docs/map-town.png)

The Town Finder is gone; towns live on the map now. Click a territory — or search a town's name —
and **Town info** opens the town that holds it: its banner on the left, waving in the town's own map
colour with its initial on it, its name, standing (*Capital of Ascalon*), continent, alliance,
whether it is recruiting and its motto, with its level and members on tags at the foot; and on the
right, in tiles and cards:

- **Founded** — the date and time the town was made. Loka publishes no founding date, but every
  town's ID is a MongoDB ObjectID, which begins with the second the record was created. Sixteen of
  the eighty-odd live towns carry IDs stamped inside the same five seconds in May 2021 — Loka's
  oldest towns, given new records when the database they live in was built — so those read **"On
  record since"** rather than "Founded". Presenting an import as a founding would be inventing a
  fact.
- **Active members**, and how long the town has left — see below
- **Level, strength, members, territories**
- **Vulnerable from** — the eight hours it is attackable for, in your own clock (the time zone your
  computer is set to, named: `21:00 – 05:00 CET`), the same hours **in Loka's time**, and **right
  now**: open with how long it has left, or closed with how long until it opens. A town in an alliance
  is attackable in the **alliance's** window — an alliance has one, set with `/town a vulnerable` —
  so that is the one shown, and the label says so.

  Loka's API gives the window as the number chosen with `/town vulnerable <1-24>`, not as a time, and
  Loka's wiki tables what it means: an hour of Loka's day, which is **US Eastern** time — 1 is 9 pm to
  5 am, each number an hour later, 24 is 8 pm to 4 am. So a town on 19 opens at 3 pm in New York, which
  is 21:00 in Poland winter and summer alike (apart from the few weeks each spring and autumn when
  America and Europe change their clocks on different dates). Before 0.64 the number was read as a UTC
  hour, which agrees with this in a Central European summer and was an hour early all winter.
- **Leader** and **sub-owners**, resolved from the identity IDs the roster stores them as, three to
  a row so a town with thirty of them still fits
- **Alliance** it belongs to now, and **who it has been allied with, longest first**
- Every **territory it holds** — its seat first — with number, area, coordinates and what it is
  worth; clicking one goes back to the map and flies to it, and **Show on map** does that for the
  seat.

A town that is gone is recognised from the deleted-town roster and says so.

#### When a town will be deleted

Loka deletes a town once it has gone **a month with no active members**. That makes the deletion date
knowable in advance, and the active count is the one number that decides it.

It is published nowhere. Every field of the town record was checked, on both the list and the
single-town endpoint, and on all 11,338 member entries across the live roster: a member entry carries
`subowner` and nothing else. The count exists only on the panel `/town info` opens.

So the mod reads it off that panel. Open `/town info <town>` yourself and point at the town's item: the reading is recorded —
name, members, active, and when it was read. Nothing is sent: the mod never runs the command, it
looks at a screen you opened, which is the same screen you are looking at.

With a reading in hand the town shows the active count, when it was taken, and — once the
count is at zero — how many days it has been there and the date Loka could remove it.

That date is deliberately labelled **"no earlier than"**. The mod can only count from the first zero
*it* saw, and a town may have been at zero for weeks before anybody opened its panel, which would
bring the real date forward. Checking a town every few days tightens the estimate; any reading above
zero resets the clock, because the town was alive that day.

#### Who they usually ally with

Loka's API publishes the alliances that exist right now and keeps **no history at all**, and nothing
else publishes one either — so this is the one thing here that cannot be answered on the spot. The
Town Logger takes a reading of every alliance on each sweep (one small request) and counts the days
each pair of towns has been allied, so the list fills in from the day the mod is first run. Until
then it says so rather than showing nothing.

## Discord bot

[`bot/`](bot/README.md) is part of the [BetterLoka server](#betterloka-server) that watches for towns falling and **pings a Discord
role** when one does, with the continent, the territory number and the beacon coordinates — so people
can get to the territory while it is still open.

It is not part of the mod on purpose: the mod runs only while somebody's game is open, and on every
player's machine, so the channel would get one ping per player per town and nothing overnight. The
bot is one process watching on everyone's behalf.

It shares the mod's data layer rather than reimplementing it — `FallenTowns`, `LokaApi` and the
models compile straight out of `src/main/java` into the bot, so the two cannot disagree about what
counts as a fallen town.

It checks **every 30 seconds** and still costs about 1.6 MB an hour, because a town falling changes
nothing in the territory list — it changes the size of Loka's deleted-town list. Asking for that
count is one 1.2 KB request; the megabyte-sized sweep behind it runs only when the count moves.
Polling the territory list directly at that rate would have been ~100 MB an hour.

On first run it records the standing backlog **quietly** rather than announcing it: there are usually
a dozen long-dead towns still holding ground, and pinging a role with all of them is how a bot gets
muted.

It has no jar of its own any more: it runs inside `betterloka-server.jar`.

### Server commands

With a bot token the bot also serves the Discord server itself: **`/test`** (is it connected, can it
reach Loka, is the watch running — and a sample alert everywhere the real ones go),
**`/verification`** (a message with a green button that gives a role) and **`/suggestions`** (a panel
whose green button opens a form; a suggestion is posted by the bot in the suggestions channel, with a
discussion thread) and **`/stats`** (live stat tiles: locked voice channels named after Loka's numbers
— players on, fights on, this month's most conquest kills and damage, #1 ranked potion — renamed
every ten minutes). Alerts can go to several channels and servers (`alsoPostTo`), and the commands can
be registered in several servers (`guildId: "id1, id2"`). See
[the bot's README](bot/README.md#the-servers-own-commands).

### `/check <town>`

The bot also answers a slash command: **when a town was founded, and how recently each of its members
has been seen doing anything.** It exists to guess which towns are close to being deleted.

It needs a **bot token**, not a webhook — a webhook can only speak, and a slash command has to be
listened for. With one set, the bot opens a gateway connection (about 200 lines of `java.net.http`,
no Discord library) and registers the command itself. Without one, the fallen-town watch runs exactly
as before and the log says what `/check` would need.

**"Last seen" is not a login time, and the reply says so every time.** Loka publishes no last-login
field anywhere — there is no `lastSeen` on a player record and no online-players endpoint — so the
report uses the newest of two things that only happen while somebody is actually playing: their most
recent Conquest fight, per EldritchBot, and the newest item they have listed on the market, whose
ObjectID says when it was posted. It is a **lower bound**: a player who logs in daily but neither
fights nor trades leaves no trace in anything Loka publishes, and shows as "no record".

How much of the roster it checks is `maxMembersChecked` in the config (100 by default, `0` for no
limit) — but the owner and every sub-owner are always checked on top of it, and the rest are an even
spread rather than the first N, because Loka stores members in join order and the oldest accounts are
the least active ones.

The same report runs on the console without any Discord setup at all, which is the way to see what it
answers:

```bash
java -jar betterloka-server.jar --check "Hilo"
```

See [bot/README.md](bot/README.md) for the webhook and bot-token setup.

## Town Logger

![Town Logger](docs/town-logger.png)

The towns that have fallen, newest first, and the tiles they left. Each tile has its continent, its
number and its **coordinates**. **Click a tile** and Loka Map opens on it, lit up with the fallen town's
name over it; click the town's name for all of its tiles at once. The bell marks the tile the town
itself stood on.

![The tile of a fallen town](docs/town-logger-map.png)

Loka is asked every **30 seconds** whether a town has fallen, by itself, and **Check now** looks at
everything again at once.

A territory that moves from one living town to another was taken in a fight and is not listed. What is
listed is a town Loka has deleted. Loka publishes no deletion date, so a fall is dated to when it was
seen, which is to within half a minute while the game runs; a town that was already gone when the mod
first looked says *date unknown*.

Where the tiles come from: every territory the town held at the last look before it fell, those that
still name it, and the one it stood on, which Loka's list of deleted towns names for every town ever
deleted. So a town whose land has long been cleared still has its place. The log is kept in
`config/betterloka/town-log.json`.

### What it costs to leave running

The half-minute check is one request of a kilobyte: how many towns Loka has deleted. Only when that
number moves is everything read again — who holds what and the living towns, about 2 MB, then the list
of deleted towns, forty-odd small requests — and once an hour regardless (the list of deleted towns
twice a day), the first time five minutes after launch. None of it competes with a
screen you are looking at: background requests yield their place in the queue.

## Loka's mod rules

Loka's [Allowed Clients & Mod Features](https://forums.lokamc.com/threads/allowed-clients-mod-features.12306/)
(December 21, 2026) lists what a mod may do; anything not on the list needs the staff's approval, and
a feature that is not allowed makes the whole mod not allowed even when it is switched off. So these
are **not in the mod at all**:

| Not in BetterLoka | Why |
| --- | --- |
| Clear lava | Named by the staff; Rule 2.2 |
| `/tl` on a key, joining a duel by itself | A macro: the mod sends no command or chat, ever |
| Scanning shulkers | Only the item under your cursor may be looked into |
| The opponent's duel statistics: the VS screen, their accuracy, crits, pots and ping, the shared duel database, ranked 1v1 of other players in the Player Finder | Named by the staff: your own only |
| K/D, Elo and ping over other players' heads (only in [the other jar](#the-jar-with-numbers-over-heads)); whether a player is online or in a fight; who is warping in to a fight | Tracking other players' state or status |
| Timers that start themselves | Nothing acts for the player |

The Player Finder, Market, Translator, Town Logger, fights on the map, Calculator, Assistant and
shrine loot statistics read public web pages, your own chat or your own inventory. They are neither
allowed nor forbidden by name in the list, so they rest on the staff's approval of this mod.

New in 0.67 and **to be put to the staff before it is used on the server**:

- **Leaderboard, Ranked Potion** — shows other players' ranked wins and losses, from Loka's public
  API. The staff named "reading the other player's duel stats" as not allowed; whether the
  public top 20 counts as that is theirs to say.
- **Slot Lock** — the list allows locking hotbar slots against dropping. Locking the rest of the
  inventory, and moves into chests and shulkers goes further than that.
- **Duels Bind**, the other leaderboards and the colours are not on the list either way.

The minimap and your own arrow on the map are on the allowed list: a surface map with your own position
and heading and fixed waypoints, and no cave mode, radar or markers of other players.

### The jar with numbers over heads

`betterloka-<version>-nametags.jar` is the same mod with one thing more: K/D, Elo and ping over other
players' heads, switched on and off under Player Finder, all three off to begin with. **Loka's rules do
not allow it, and a mod that can do it is not allowed even while it is switched off**, so using that jar
on Loka risks a punishment. The plain `betterloka-<version>.jar` has none of it: the build leaves out the
whole `com.betterloka.nametags` package, its mixin and its texts. Put only one of the two in `mods/`.

## Installing

1. Install [Fabric Loader](https://fabricmc.net/use/installer) 0.20.0+ for Minecraft 26.3.
2. Drop [Fabric API](https://modrinth.com/mod/fabric-api) into `mods/`.
3. Drop `betterloka-<version>.jar` into `mods/`.

Then open **Options → Controls → Key Binds**, find the **BetterLoka** category, and bind
**Open BetterLoka menu** to whatever key you like. It defaults to `L`.

Settings live in `config/betterloka/config.json` and are written as you change them in the GUI.

## Where the data comes from

**EldritchBot** parses Loka's Conquest fight logs and publishes per-player career totals. It has one
JSON endpoint (`/api/player/<name>` — kills and deaths only, and case sensitive), so everything else
is read from the server-rendered player page, and each fight's breakdown from the fight page it
links to.

**Loka's own API** supplies rank, account age, town rosters, territory ownership, the deleted-town
roster and the battles running right now — the things EldritchBot does not track.

**Loka's ranked ladders** at `webapi.lokamc.com` are what the leaderboard page on the site reads. It
answers only a browser that has passed Cloudflare's check, so the Leaderboard's Ranked board comes from
Loka's player records through the BetterLoka server instead.

**Loka Elo** at `loka-elo.pages.dev` supplies the Conquest Elo and every name each account has had —
its public `meta.json` and `leaderboard.json`, the two files its own page loads, and nothing else.

**Mojang's session server** supplies a searched player's skin, through the game's own skin manager —
the same request the game makes for every player it meets.

**The BetterLoka server** answers Loka Assistant's questions (see [Loka Assistant](#loka-assistant) for
what is sent) and hands out the Leaderboard's ranked, kills and charges from its database. The Leaderboard
asks for them without logging in and without saying who is asking.

A full profile is about ten requests and lands in roughly a second. The card appears as soon as the
career totals arrive; the fight rows fill in behind it.

Several things are done deliberately in the HTTP layer, all measured against the live services:

- Requests are paced by a token bucket, one per host. A 429 holds background work back for as long
  as the server asked, and a request somebody is waiting on for at most a second and a half.
- The client speaks **HTTP/1.1 on purpose**. Over HTTP/2 the JDK client multiplexes every request
  onto one connection per host and parallel work serialises behind it — the same sweep measured 8x
  slower, with rate-limit backoff on top.
- **Background work yields.** A sweep or an index build hangs back before taking its permit, so a
  search never queues behind traffic nobody asked for.

## Loka Helper

![Loka Helper](docs/helper.png)

Loka Helper is a window of its own, in BetterLoka's navy and gold: its sections down the left —
**Waypoints**, **HUD & View**, **Duels** and **Slot Lock** — and on each one every
setting on a card that says what it does, with a switch that slides, arrows for a number and a box
for a key. Cards with more to say have a **?** beside their name. On a small screen the sidebar
shrinks to its icons and the cards scroll with the mouse wheel; **↑** and **↓** move between the
sections, and the window remembers the one you left it on.

![HUD & View](docs/helper-display.png)

- **GUI scale** — an inventory big enough to hit a slot without aiming, and a hotbar that stays the
  size it was.
- **Coordinates and facing** — where you stand and which way you look (eight points, with the axes:
  *North-East +X -Z*), in a small box. **Off until you turn it on.** **P** opens a screen where the
  box is dragged wherever it should go — it snaps to the edges and the middle — or nudged with the
  arrow keys; the buttons there switch it on or off and make it **smaller or bigger** (50–150 %, also
  with the mouse wheel over the box or the minus and plus keys). P is rebindable under Options →
  Controls → BetterLoka or on **HUD & View** (click the key box, then press the key); vanilla's
  Social Interactions is on P as well, and this takes precedence.
- **Important Waypoints** — a marker with a picture over each place that matters, on the continent
  you are standing on and only there: each continent's **docks**, **resource island** and **boss**
  (Kalros' Witch Hunter, Balak's Warden, Garama's Golem), and at spawn, Aladra, the **Town Portal, Loka Market, End
  Portal, Zyre Portal, Gambling, Nether Portal, Balak & Reins Teleports, Rivi Portal and the
  Continent Portals**. Each continent has its own switch and **every one starts off**. They are on
  the **Waypoints** page, where the continents lie as **islands on a sea** round Aladra — their real
  outlines from Loka's map, each territory in its biome's colour, so Kalros comes out snowy, Garama
  sandy and Balak with its volcano. An island lifts under the pointer; a click on it opens the panel
  beside the sea with what it marks, its switch, **Open on Loka Map** and **All off**, and a click on
  a place there copies its coordinates. A dot by each name says whether its markers are on, and a
  gold pin stands over the island you are on. The picture says what the place is — a boat, a
  diamond pickaxe, the boss's egg (witch, warden, iron golem), a house, a market stall, a roulette
  wheel, a Nether portal, crossed swords, a compass — and the name shows on the marker nearest the
  crosshair. The same places are pinned on **Loka Map**.

- **Slot Lock** — keeps what you lock from being dropped or put away by mistake.

  ![Slot Lock](docs/slot-lock.png)

  - **K** (rebindable) locks the slot in your hand, or the one under the pointer in an open inventory;
    again unlocks it. The page shows your inventory: a click there, or dragging over several slots, puts on
    **the same lock**, with the same gold padlock.
  - Things can be put into a locked slot, and more of the same added, but nothing comes out until you unlock
    it: Q, F, shift-click, number keys, picking it up, chests, shulker boxes, item frames. The lock stays
    with the slot, so it is there for the next item you put in it, and an empty slot can be locked too.
  - It only ever leaves *your own* click or key press unsent; it never moves an item or sends anything.
    Dying still drops everything, and so does whatever the server itself moves.
  - Items locked with the key in 0.67 and 0.68 (the blue padlock) become locks on the slots they are in.
- **Duels Bind** (on the **Duels** page, on) — a short sound when Loka says `Match Ready!`: **Default** or
  **Faceit Song**, with its own volume and a button to hear it. Only you hear it, and it joins nothing.
  Another sound is an `.ogg` in `assets/betterloka/sounds/duel`, a line in `sounds.json` and one in
  `DuelBind.Sound`.
- **Duels** — **Stats in chat** (on): **your own** statistics after a duel. Your
  opponent's are not read, counted, shown or sent anywhere; the mod keeps only who they were. Joining
  a duel is always your own click on Loka's `Match Ready! [Click to join]`: the mod never sends `/join`.
  - **The summary**: when the duel ends, one line in chat — `Duel vs Knucior · 0:42 · Won` and
    *▸ Click to see your stats*. The click opens the duel's screen: your accuracy (hits landed of
    swings), hits, best combo, crits and sweeps (as a share of the hits landed), and your ping in that
    duel — average, highest, spikes; **Pots left** — the splash Instant Health II you threw and how many
    of the kit's 24 you had left, with a pip for each pot; then your season, career and ranks, and your
    previous names. Beside it, the result and your record against that player. Accuracy shows as **—**
    when fewer swings were seen than hits landed: a percentage would be made up.
  - **Who won**: Loka ends a duel on the lethal blow without letting anybody die. The mod reads the
    result from what the server says as the duel ends — a title, subtitle, the action bar or a chat line
    such as *Victory*, *Defeat*, *Knucior won the duel*, *+15 ELO* (chat that starts with a player's name
    is a player talking, and is not read) — and, if that says nothing, from **your own ranked record on
    Loka**: the record when `Match Ready!` came against the record after the duel, a few times over eight
    minutes. The duel's screen shows *Checking the result…* meanwhile.

  ![Duel summary](docs/duel-result.png)

  Where the numbers come from:
  - **This season**: your own Loka profile (`rankedStats`), which has every game of yours.
  - **Career, best rank, last season**: Loka's published season tables. They list only the top 500 with
    ten games or more, so a season you played outside them is missing from your career.
  - **Your record against someone, your usual ping**: the duels **this mod** has counted, kept on your
    computer (`config/betterloka/duel-log.json`, the latest 300). What versions before 0.66 kept there
    about opponents is not read any more, and is gone from the file after your next duel.
  - **Ping in the duel**: your own, from the player list (Tab), which the server refreshes about **every
    30 seconds**; the tooltip says how many readings there were. A **spike** is a change of 20 ms or more
    from one reading to the next.
  - Your **swings** are your left clicks at a player or at the air, with a weapon; a **hit** is the
    server's damage event naming you as the attacker (melee only); a **crit** is the crit animation on
    whoever you hit; a **sweep** is the sweep sound where you stand. A crit or sweep is tied to the hit it
    came with.

  A duel starts with Loka's `Match Ready!` line — only Loka's own: the same words typed by a player
  arrive as `Name: Match Ready!…` and do nothing. It ends when the server says how it went, when you
  die, when you are sent to another server or world after fighting, or when nobody has struck for
  twenty seconds. The summary is said **after you arrive** where you are sent next, or where you are
  with no move within eight seconds. Nothing is sent to the server.

![Important Waypoints](docs/helper-important.png)

![Important Waypoints at spawn](docs/helper-important-hud.png)

Which continent you are on is worked out from the world the server puts you in: its name if Loka
names its worlds after the continents, otherwise its **spawn point** — the game is told it on
arrival, every continent's is its docks (the map's own centres put them there to within forty
blocks), and Aladra's is near the middle of the world. When it cannot be told, nothing is drawn,
and the screen says so.

![Coordinates, placed and sized](docs/helper-coords.png)

## Loka Calculator

Two tabs: **Strength**, for conquest fights, and **Brewer Calculator**, for a potion machine. The
module opens whichever was open last.

![Loka Calculator](docs/calculator.png)

What a conquest fight is worth in Strength, before it is fought, in three steps down the window:

1. **Your town.** Type it, or your alliance (the first time it is looked up from your own name). A
   green tick says who was found; a town in an alliance fights with the alliance's Strength. Beside it,
   **the continent or Balak**. **?** explains the rest.
2. **The fight**, picked in one of four ways:
   - **Rivals** — the ranking, with a bar for each side's Strength and what beating them gives (green)
     and losing costs (red). Click whom you fight.
   - **Declared** — the fights Loka has on its books for you: a sword where you attack, a shield where
     you defend, and when it starts.
   - **Series** — several fights in a row, each from the Strength the one before left: **Win**,
     **Loss**, or five at once, with a bar for every fight. Five wins are worth less than five times
     the first.
   - **By hand** — your Strength, theirs and the lower town's level.
3. **The result**, always at the bottom: you against them, and two tiles — **if you win** in green and
   **if you lose** in red — with the change, the Strength it leaves and the place in the ranking. A
   fight Loka would not allow (either side's win worth 3 or less) says so in amber instead.

![A series of fights](docs/calculator-simulation.png)

The same numbers are on the **Loka Map**: every fight in the Fights list says what it is worth to
each side, the territory's card says it too, and a fight's details show both outcomes and the
continent's ranking after each.

### The formula

```
change = floor(k / (1 + 10 ^ ((winner - loser) / 250))) - 1
k      = 28 - (25 - lower town level)     on Kalros, Ascalon and Garama
k      = 14                               on Balak
```

The winner gains `change` and the loser loses exactly as much. Two equal sides at level 25 trade 13.

Loka's wiki gives the shape of this (an Elo rating, and the k-factor) but with older constants.
These were fitted to Loka's own records: a finished battle carries both sides' Strength as it
began, so the change shows in each side's next battle. Thirty-four fights of October and November
2026 whose effect could be read cleanly — nothing else moving either side's Strength in between —
come out to the point, on the continents and on Balak, and they are the formula's tests. With the wiki's `/400`, Golden
Hooligans' win over Primate Pact on Ascalon 63 would have been worth 19; it was worth 22.

Not counted, because nothing published explains them: the wiki's penalties for a territory that
decays (25) and for losing your last one (50), and what neutral ground on Balak is worth. Rivina is
fought for conquest points, not Strength.

Alliances hold nearly all the Strength there is and Loka lists them in one small request, so that
is read afresh — at most once a minute, and only while the calculator or a fight for Strength is on
screen. A town in no alliance carries its own Strength, which the saved town roster may have hours
old, so the few that matter are read again one at a time.

### Brewer Calculator

![Brewer Calculator](docs/brewer.png)

What a potion machine makes, and everything it takes. Pick the potion (the arrows, the mouse wheel,
or click it for every potion at once), drink, splash or lingering, and base, **II** or long; the row
under it shows the steps in the order they go in, from water bottles to the finished potion.

- **From mats.** How many of every ingredient go into each brewing stand, and how many stands. One
  mat brews three bottles, so **64 mats in each of 8 stands make 1,536 potions — 24 stacks of
  bottles.** When the bottles would not come to whole stacks (63 mats: 23×64 + 40), the nearest
  amounts that do are offered under the boxes, one click each.
- **For a target.** How many potions you want (`20000` or `20k`) and how many stands, and three ways
  to fill each stand, **always in whole stacks of bottles**: the nearest above (20k on 8 stands: 840
  each, 20,160 potions, 315×64), the nearest below (832, 19,968), and whole stacks of every
  ingredient (896 = 14×64, 21,504). Click one to see it in full.

![Brewer Calculator, for a target](docs/brewer-target.png)

For whatever it comes to: the **empty bottles** (to fill with water), **every ingredient**, in total,
in stacks and per stand, and the **blaze powder** each stand burns as fuel — beside the ingredients,
on its own line. Then the **brewing time** (all stands at once), the **shulker boxes** the finished
potions fill (they do not stack: 27 a box), and everything worked **back to raw materials** — glass
for the bottles, blaze rods for all the powder (fuel and ingredient), gold ingots and melon slices
for glistering melons, carrots for golden carrots, spider eyes, mushrooms and sugar cane for
fermented spider eyes. **Copy list** puts it on the clipboard.

The rules are vanilla's: one ingredient per step, up to three bottles a step, 20 seconds a step, and
**one blaze powder lasts 20 steps** — 20 brews, so up to 60 bottles, not 20 potions. Every step
burns fuel, so a splash Healing II (nether wart, glistering melon, glowstone, gunpowder) burns four
times what a one-step potion does: 64 mats is 256 brews, 13 blaze powder a stand. A stand cannot
hand the rest of a powder to the next, so each one's is rounded up on its own.

## Loka Assistant

![Loka Assistant](docs/assistant.png)

Ask anything about Loka — towns, conquest, bosses, the market, places, events — and an AI (Claude,
by Anthropic) answers in your language from what Loka has published and what players have taught it.
Each answer can be marked **✔ Good** or **✘ Wrong**.

A red line under the chat says what the assistant is not: it can be wrong, and for bans, mutes and
other punishments players should ask Loka's staff in a ticket on Discord rather than rely on it.

![Help it learn](docs/assistant-help.png)

**Help it learn** lists what the assistant could not answer, and answers players marked wrong, most
asked first. Anyone can pick one and write the answer; it goes to the BetterLoka team's Discord
channel, where it is approved or rejected, and only an approved answer goes into the knowledge base — from
the next question on. Nothing a player writes is learned on its own.

The answering happens on a **separate server** ([`assistant/`](assistant/README.md)), which holds the
Claude API key, the knowledge base, the budget and the per-player limits. The key is never in the mod,
where anyone could take it. Every copy of the mod talks to the BetterLoka assistant server
(`ent-8.icehost.pl:40076`); it is built in, not a setting, so there is nothing to enter.

What is sent, and when: nothing until you open Loka Assistant and agree to the note it shows first.
From then on, opening it logs you in (your name, checked with Mojang as below), and asking, rating or
proposing an answer sends that — your question with the last few for context, and your game
language — to the assistant server, which asks Claude. Nothing goes to Loka's server. Your
account is checked with Mojang the way any Minecraft server checks it: the game tells Mojang you are
"joining" a one-time id from the assistant server, which then asks Mojang whether you did — your
password and Minecraft token never leave the game.

## What it costs a connection

Three of the things the mod reads are large and barely change, and re-fetching them every session was
most of what it cost — enough that on a home connection the Player Finder and the town pages could
look like they were not loading at all. They are cached to disk in `config/betterloka/`:

| Cached | Size | Kept for | Why that is safe |
| --- | --- | --- | --- |
| `towns.json` | 968 KB → 48 KB | 12 hours | Loka ships every town with its full member list; the mod uses a dozen fields, so only those are stored. |
| `fights.json` | ~110 KB per fight | 30 days | A finished fight's numbers never change again. |
| `arena-history-v2.json` | ~1.8 MB | 24 hours | A finished season's final table never changes again; only a complete index is saved. |
| `market-cache.json` | ~0.6 MB | until replaced (7 days at most) | Shown only until the background refresh lands. |
| `elo.json` | ~1.5 MB | until a newer version (14 days at most) | Replaced whenever the site publishes a new leaderboard. |

Measured end to end, opening the Player Finder and then the town roster:

| | Before | After (cold) | After (cached) |
| --- | --- | --- | --- |
| Town roster | 6755 ms | 99 ms | **99 ms** |
| Player Finder, complete | 2750 ms | 2153 ms | **1894 ms** |
| Downloaded | ~4 MB | ~1.2 MB | **~0.2 MB** |

The territory sweep runs once an hour, and at once when Loka's count of deleted towns moves; the first
one is five minutes after launch — starting the game already saturates a connection, and a sweep on top
of that is exactly when somebody opens the first screen.

### Nothing waits for a sweep

- **The market** is fetched ahead of time while you are online — straight after joining, then every
  ten minutes — and the last whole market is kept on disk (`market-cache.json`), so the square opens
  full at once, even on a fresh start, and a refresh replaces it when it lands. A search shows the
  offers already in hand immediately and swaps in the current ones a moment later.
- **Your own best rank** is found in an index built with every season in parallel (about four seconds rather than eight) — and only a
  complete index is saved. One that came back with a season missing used to be kept for the session
  and saved for a day, which is how a player's Best rank could stay blank.
- **Long jobs have their own lane.** The battle archive, the ranked history and the market sweep run
  on background threads of their own, so the Player Finder's own requests — the Loka record behind its
  headline, the fight pages — no longer queue behind minutes of somebody else's sweep.
- **The server's own budget is respected.** api.lokamc.com reports what is left of its rate limit with
  every answer; background work stays below its refill and stops short of the last ten on any node,
  so a sweep rarely draws a 429 — and when one does, only background work waits it out.

### What is not shown

**Charge success rate** is not available. EldritchBot publishes how many golems and lamps a player
has taken, but not how many they attempted, so a percentage cannot be computed without downloading
every fight that player has ever been in.

**Total currency on the server** is not available either — Loka's market endpoints cover listings,
not balances.

## BetterLoka server

[`assistant/`](assistant/README.md) builds **`betterloka-server.jar`**, one jar for the whole server
side, so one panel server hosts all of it:

- **Loka Assistant and the translator.** It builds the knowledge base (it reads Loka's website, the
  forum's announcements and the wiki, politely and within their `robots.txt`, then has Claude write it
  up by topic) and answers players from it, within a monthly budget it never goes over. Questions it
  could not answer can go to a Discord channel, where members with a chosen role answer them through a
  form and members with an approving role approve them into the knowledge base.
- **The [Discord bot](#discord-bot).**
- **The Leaderboard's numbers.** It adds up every player's kills and charges by month in a MySQL or
  MariaDB database, collects everyone's ranked record beside them, and gives the mod the finished boards.

Everything is set in one file, `betterloka-server.json`, written on the first start: the leaderboard's
database, the Claude API key, the Discord bot and the assistant. What the files of the two older jars
hold is copied into it by itself.

Its README has the setup, the settings and what a question costs.

## Logo

The logo is a Loka territory hex in a gold rim with an **L** and a **+** — Loka, plus. It is drawn,
not painted: `docs/logo/gen.py` writes it as SVG and `docs/logo/render.js` renders it with
Playwright's Chromium, at 128 px for the mod's icon, at the exact pixel size of every GUI scale for
the menu, and for the README. The same script makes the Discord avatar (the hex on a dark
background, inside the circle Discord crops to) and banner.

The windows are drawn the same way, from fills rather than pictures, so they stay sharp at every GUI
scale: `gui/LokaWindow.java` is the frame and `gui/HelperUi.java` the palette and the shapes, and two
small mixins draw the game's buttons and text boxes in it — on BetterLoka's screens only, never the
game's own.

Loka Helper's islands are drawn too: `docs/islands/islands.py` takes each territory's outline from
Loka's map and its biome from Loka's API, colours it, and adds the beach and the shallows round the
coast; Aladra, on neither, is drawn as a ring of hexes round its portal. Run it again when the
continents change.

## Building

Requires JDK 25 — the version Minecraft 26.3 itself runs on, and the one the Fabric build tooling
now needs just to start. From 26.1 the game ships unobfuscated with Mojang's own names, so there are
no mappings to download and the code reads the same as the game.

```bash
./gradlew build          # jars land in build/libs/
```

Two jars of the mod: the plain one, and `-nametags` ([above](#the-jar-with-numbers-over-heads)).

`./gradlew build` also builds the server, with the Discord bot in it:
`assistant/build/libs/betterloka-server.jar`.

## Testing

```bash
./gradlew test                            # offline: HTML/JSON parsing
./gradlew test -Pbetterloka.live=true     # also hits the live services end to end
```

The parsing tests run against fixtures shaped like the real markup; the live suite is what catches
those sites changing. It checks a real career, a real fight breakdown, the
not-found path, case-insensitive lookup, the market, translation in both directions, both ranked
ladders and the territory sweep — and asserts that a whole profile still costs only a handful of
requests.

Some of those live checks are load-bearing assumptions rather than parsing:

- the ranked history is only usable per season because a season's weekly snapshots are **cumulative**,
  so the test asserts a later week includes the earlier one;
- the Town Logger only works because Loka **leaves a deleted town's id on its territories**, so the
  test sweeps every continent and resolves each dangling holder against the deleted-town roster;
- the vulnerability window is only an hour of the day if it reads as one, so the test asserts it;
- the RIVI split rests on the map naming, so the test classifies a real player's recent fights and
  asserts no Conquest territory is ever filed as RIVI and no RIVI fight is a hundred players.

`FinderLatencyLiveTest` (live) is the Player Finder searched sixteen times in a row — renamed players
included — while the battle archive, the market, the ranked history run alongside, as they do in the game. It prints each search's time, every 429 by host and
every request that took over a second and a half, which is how the stall described under *Why a
search is quick, every time* was found.

The offline suite covers the log's persistence too. Its baseline, its already-reported towns and its
alliance history are all written as records, and a serialiser that could not read them back would
look exactly like a logger that forgets everything on restart.

### Screenshots

The pictures in this README are taken by a real client, not mocked up. `BETTERLOKA_SHOTS=1` turns on
a driver that creates a flat world, walks the screens and saves each shot to `run/screenshots`:

```bash
BETTERLOKA_SHOTS=1 xvfb-run -a ./gradlew runClient
```

It is how the on-screen countdown is checked at all — a HUD element only renders in a loaded world,
so nothing about it can be verified from a title screen. Without the variable the driver is never
constructed.

## License

MIT. Not affiliated with or endorsed by Loka or EldritchBot.
