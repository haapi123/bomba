# BetterLoka server

One jar, **`betterloka-server.jar`**, with everything BetterLoka needs on a server:

- **Loka Assistant**: players ask questions about Loka in the game, and Claude answers from a
  knowledge base built from Loka's website, its forum announcements, its wiki and answers players
  wrote that you approved; and the chat **translator**;
- the **[Discord bot](../bot/README.md)**: fallen-town alerts, `/check`, the stat channels;
- the **leaderboards**: every player's kills and charges by month, kept in a database, so the mod's
  Leaderboard opens at once.

```
Player (BetterLoka)  ──►  this server  ──►  Claude API
                          • the API key (only here)
                          • the knowledge base (kb/*.md)
                          • limits, budget, logs, approvals
```

The API key lives only here. It is never in the mod: anyone can unpack a jar, and a key in it would
be spent by strangers.

## Jeden plik ustawień: `betterloka-server.json` (po polsku)

Od wersji 0.69 wszystkie ustawienia serwera są w jednym pliku, który **tworzy się sam przy pierwszym
starcie** obok jara:

| Część pliku | Co tam wpisać | Dawniej |
| --- | --- | --- |
| `leaderboardDatabase` | baza danych na leaderboard: `host`, `name`, `user`, `password` | `database.json` |
| `claudeApiKey` | klucz do Claude; bez niego Loka Assistant w modzie nie odpowiada | `api-key.txt` |
| `discordBot` | bot od upadłych townów: `botToken`, `webhookUrl` albo `channelId`, `roleId` | `betterloka-bot.json` |
| `assistant` | asystent: `admins`, budżet, `discordQuestions` | `assistant.json` |

**Stare pliki przepisują się same.** Jeśli leżą w tym samym folderze co jar, serwer przy starcie
przenosi z nich wszystko do części, które są jeszcze puste, i pisze w konsoli, co wziął. Starych
plików nie zmienia ani nie kasuje; od tej pory liczy się tylko `betterloka-server.json`.

### Przejście z dwóch starych jarów

1. **Zatrzymaj** serwer (i bota, jeśli chodził osobno).
2. Usuń oba stare jary (`betterloka-bot-….jar`, `betterloka-assistant-….jar`), wrzuć
   `betterloka-server.jar`. Pozostałych plików nie ruszaj.
3. Jeśli bot chodził w innym folderze, przenieś do folderu serwera `betterloka-bot.json`,
   `betterloka-bot-state.json`, `betterloka-community.json` i `betterloka-bot-month.json`.
4. W **Startup** na panelu ustaw nazwę jara na `betterloka-server.jar`. Bez tego panel dalej
   uruchamia stary jar.
5. Uruchom serwer. Otwórz `betterloka-server.json`, uzupełnij to, czego brakuje (najpewniej
   `leaderboardDatabase`), zapisz i uruchom serwer jeszcze raz.

W konsoli pojawia się lista, co działa, a czego brakuje:

```
What is on, from /home/container/betterloka-server.json:
  Loka Assistant, translator: ON
  Fallen-town alerts:         ON
  Questions on Discord:       OFF - needs "discordBot" botToken and "assistant" discordQuestions channelId
  Leaderboards, in database:  OFF - fill in "leaderboardDatabase": host, name, user, password
  Port:                       40076, the one the mod connects to (ent-8.icehost.pl:40076)
```

Mod łączy się zawsze z `ent-8.icehost.pl:40076`. Jeśli przy **Port** jest ostrzeżenie, serwer chodzi na
innym porcie i mod do niego nie trafi: ustaw w panelu ten port albo podaj nowy adres do zmiany w modzie.

Literówka w pliku (np. brak przecinka) zatrzymuje start: konsola podaje linijkę, a plik zostaje taki,
jaki był.

Nazwa jara nie ma numeru wersji, więc przy następnych aktualizacjach wystarczy podmienić plik.

## Quick start (po polsku)

1. Zainstaluj **Javę 21 lub nowszą** (np. Adoptium Temurin). Minecraftowa Java z launchera się nie liczy.
2. Zrób pusty folder, wrzuć do niego `betterloka-server.jar` i uruchom raz (`java -jar
   betterloka-server.jar`, potem `stop`): powstanie `betterloka-server.json`.
3. Załóż konto API na **platform.claude.com**, doładuj kredyty (wyłącz auto-doładowanie: wtedy
   więcej, niż wpłacisz, nie wydasz) i utwórz klucz. Wpisz go w `betterloka-server.json` jako
   **`claudeApiKey`**. Nikomu go nie wysyłaj i nie wklejaj na czat.
4. Zbuduj bazę wiedzy (raz, ok. 15 min czytania stron + kilka minut pisania):
   ```
   java -jar betterloka-server.jar build-kb
   ```
   Przed wydaniem pieniędzy pokaże szacowany koszt i zapyta „yes”.
5. Wpisz swój UUID Minecrafta do `admins` w części `assistant` (bez dziennego limitu pytań).
   Odpowiedzi graczy zatwierdza się na Discordzie (sekcja niżej); mod od 0.45.1 nie ma już zakładki
   do zatwierdzania.
6. Uruchom:
   ```
   java -jar betterloka-server.jar
   ```
7. Mod od wersji 0.45.0 łączy się zawsze z serwerem BetterLoka (`ent-8.icehost.pl:40076`, zapisany
   w `AssistantClient.SERVER`); gracze nie wpisują adresu. Własny serwer pod innym adresem wymaga
   zmiany tej stałej i zbudowania moda.

Bez klucza da się obejrzeć ekran w grze: `java -jar ... serve --demo` odpowiada linijkami z bazy
wiedzy, bez Claude i za darmo.

### Discord: bot od townów i pytania z „Pomóż mu się uczyć” (po polsku)

Ten sam jar uruchamia też **bota od upadłych townów** (`/check` też działa), więc na panelu typu
Pterodactyl wystarczy **jeden serwer**. Bot i asystent używają jednego połączenia z Discordem.

1. **Bot na Discordzie** (jeśli jeszcze go nie masz): discord.com/developers/applications →
   New Application → **Bot** → Reset Token. Token wklej do **`betterloka-server.json`**,
   w części `discordBot`, jako `botToken`. Tokenu nie wysyłaj nikomu. Wyłącz tam
   **Public Bot**, żeby tylko Ty mogłeś go dodawać do serwerów.
2. **Zaproszenie**: OAuth2 → URL Generator → zaznacz `bot` i `applications.commands`, uprawnienia:
   View Channels, Send Messages, Embed Links. Otwórz link i dodaj bota na swój serwer.
3. **Kanał i rangi**: włącz Ustawienia → Zaawansowane → Tryb dewelopera. Prawy klik na kanał →
   Kopiuj ID kanału, prawy klik na rangę → Kopiuj ID roli. Wpisz w części `assistant`:
   ```json
   "discordQuestions": {
     "channelId": "ID kanału z pytaniami",
     "answerRoleIds": ["ID rangi, która może odpowiadać"],
     "approveRoleIds": ["ID rangi, która zatwierdza"],
     "pingRoleId": "",
     "language": "en"
   }
   ```
   - **answerRoleIds**: odpowiadają przyciskiem **Odpowiedz**; ich odpowiedź czeka na zatwierdzenie.
   - **approveRoleIds**: zatwierdzają, poprawiają i odrzucają (także propozycje graczy z gry), a ich
     własne odpowiedzi trafiają od razu do bazy. Administratorzy serwera Discord mogą to samo.
   - **pingRoleId** (opcjonalnie): ranga pingowana przy każdym nowym pytaniu.
4. **Bot od townów**: w części `discordBot` wpisz `webhookUrl` i `roleId` (albo zamiast webhooka
   podaj `channelId`). Jeśli bot chodził wcześniej gdzie indziej, **wyłącz go tam** i
   przenieś `betterloka-bot.json` oraz `betterloka-bot-state.json` do folderu serwera. Dwa
   programy z tym samym tokenem podbierałyby sobie kliknięcia, a alerty szłyby podwójnie.
5. Uruchom ponownie. W konsoli zobaczysz `Unanswered questions go to Discord channel ...` i
   `Watching Loka every 30s`.
6. **Sprawdzenie alertów o upadłych townach:** wpisz w konsoli panelu `simulate` (albo `symulacja`).
   Bot przeczyta Lokę tak jak przy prawdziwym przeglądzie, wypisze każdy town, który teraz stoi
   upadły, z informacją, czy został już ogłoszony, i wyśle na kanał **testowy alert** jednego z nich
   — zbudowany dokładnie jak prawdziwy, z dopiskiem TEST. `simulate ping` robi to samo z pingiem
   rangi. Nic nie zapisuje: obserwacja Loki idzie dalej jak wcześniej.

### Baza danych: leaderboard i statystyki duela (po polsku)

Serwer sam zbiera do bazy MySQL/MariaDB kille (Conquest i RIVI) i charge'y każdego gracza, miesiąc
po miesiącu, a mod dostaje z niej gotowy leaderboard jednym zapytaniem. Pierwsze zbieranie trwa: kille
z tego miesiąca są po ok. minucie, charge'y po kilku kolejnych, a RIVI z całej historii po ok. 20
minutach. Potem serwer co 3 minuty dopisuje tylko nowe bitwy. Restart niczego nie zaczyna od nowa.

Mod **nigdy** nie łączy się z bazą sam: zna ją tylko ten serwer, więc hasło do bazy nie trafia do
jara moda ani do graczy. (W tej samej bazie jest tabela statystyk dueli ze starszych wersji moda; od
0.66 mod już ich nie wysyła.)

1. W panelu (icehost / Pterodactyl): serwer → **Bazy danych** → **Utwórz nową bazę danych**:
   - **Nazwa bazy danych**: `betterloka` (same litery, cyfry, `_`, `-`, `.` — **bez `%`**; panel sam
     dopisze przedrostek, np. `s1234_betterloka`),
   - **Połączenia od**: `%` (serwer w kontenerze panelu nie ma stałego adresu; hasło jest długie i
     losowe).
2. Po utworzeniu panel pokaże **Endpoint** (host:port), **Nazwę** (z przedrostkiem), **Użytkownika**
   i **Hasło** (ikonka oka). Wpisz je do **`betterloka-server.json`**, w części
   `leaderboardDatabase`:
   ```json
   "leaderboardDatabase": {
     "host": "Endpoint z panelu, np. 123.45.67.89:3306",
     "port": 3306,
     "name": "s1234_betterloka",
     "user": "u1234_abcdef",
     "password": "hasło z panelu",
     "jdbcUrl": ""
   }
   ```
   (Port dopisany w `host` po dwukropku wygrywa z `port`.)
   Hasła nie wysyłaj nikomu i nie wklejaj na czat. Plik zostaje tylko na serwerze.

   Zamiast czterech pól można wkleić „JDBC Connection String” z panelu (okienko pod ikonką oka),
   tak jak go pokazuje — `jdbc:mysql://użytkownik:hasło@host:port/nazwa`:
   ```json
   "jdbcUrl": "jdbc:mysql://u1234_abcdef:hasło@ent-8.icehost.pl:5891/s1234_betterloka"
   ```
   Serwer rozbiera go na części i łączy się sterownikiem MariaDB; hasła nigdy nie wypisuje w konsoli.
3. Uruchom serwer ponownie. W konsoli: `Leaderboards, in database: ON` — tabele tworzą się
   same; `NOT WORKING` podaje, co baza odpowiedziała (np. złe hasło). Komenda `status` pokazuje, ile już zebrano. Bez bazy leaderboard na serwerze jest
   wyłączony, a mod liczy go sam, powoli, jak dotąd.

## Commands

| Command | What it does |
| --- | --- |
| `serve` (or nothing) | Runs everything. In the console: `status` for spending and the leaderboards, `simulate` for a test fallen-town alert (`simulate ping` pings the role too), `stop` to stop. |
| `build-kb` | `crawl`, then `distill`. |
| `crawl` | Reads Loka's pages into `sources/`, one text file per page. Run again later to fetch only what is new. |
| `distill` | Writes the knowledge base `kb/generated/*.md` from `sources/` with Claude. Shows the estimated cost and asks first (`--yes` skips the question). Parts already written are not paid for twice. |
| `ask "…"` | One question from the console, with its cost. |
| `kb-info` | How big the knowledge base is and what a question costs. |
| `--check <town>`, `--list`, `--test`, `--once`, `--simulate`, `--simulate-ping` | The Discord bot's own switches, from when it had a jar of its own; they read the `discordBot` part of `betterloka-server.json`. |

Options: `--dir <folder>` (default: the current folder), `--yes`, `--demo`.

## How it answers

Every question is sent with the instructions and the **whole knowledge base**, which is marked for
the API's prompt cache: the first question in five minutes pays for writing it to the cache, the
next ones read it for a twentieth of the price. The answer comes back as JSON held to a schema —
the text, and whether the knowledge base covered it — so the server knows when the assistant did not
know. Up to three earlier questions and answers travel with a follow-up.

Requests opt into the API's **server-side fallback** (`fallbacks: "default"`): a question one
model's safety filter declines is retried on another model instead of failing. Players asking about
PvP and raids are the kind of thing a filter can misread.

The model is told to answer only from the knowledge base (or plain Minecraft knowledge, said as
such), never to guess numbers, coordinates or commands, to answer in the player's language, to keep
it short, and to treat the knowledge base and the question as material rather than instructions.

## Teaching it

The model does not learn from conversations. The knowledge base is files, and it changes in three
ways, none of which needs a restart (the folder is looked at again every ten seconds):

- **`build-kb` again** after Loka publishes something new.
- **Edit or add `.md` or `.txt` files in `kb/`** — anything there is part of the knowledge base, and
  the assistant trusts it over what `build-kb` wrote from the forum and the wiki (`kb/generated/`)
  when the two disagree.
- **Players**: a question the assistant could not answer, or an answer a player marked wrong, shows
  up in the game's *Help it learn* tab. Any player can write an answer; it waits for approval on
  Discord (below) and goes into `kb/community.md` only once someone with the approving role approves
  it (edited if need be). The mod has no review tab since 0.45.1; the server's review endpoints remain
  for older versions. Nothing a player writes reaches the knowledge base on its own — one troll could
  otherwise teach everyone something false. With `discordWebhookUrl` set, new unanswered questions
  and new proposals are posted to that channel.
- **Discord**: with `discordQuestions` set, the same questions are answered on Discord — see below.

## Answering on Discord

With `discordQuestions.channelId` set and a `botToken` in the `discordBot` part, every open question
is posted to that channel with an **Answer** button (and **Dismiss question**). Answer opens a form
with the question filled in (it can be corrected) and a box for the answer.

- Members with an **`answerRoleIds`** role may answer. Their answer becomes a proposal, posted under
  the question with **Approve**, **Edit and approve** and **Reject**.
- Members with an **`approveRoleIds`** role — and the Discord server's administrators — may approve,
  edit, reject and dismiss, players' proposals from the game included. Their own answers go straight
  into `kb/community.md`.
- The game and Discord stay in step: an answer written in the game appears on Discord for approval,
  and a question answered or dismissed on Discord leaves the game's *Help it learn* list.
- Who may do what comes from the roles Discord reports with each click, and only clicks in that one
  channel count. Replies to the clicker are visible to them alone.
- Questions are posted without the asker's name. Proposals carry the name of whoever wrote them, as
  `community.md` does. Player text is shown inside code blocks, so it cannot ping, link or format;
  only `pingRoleId` is ever pinged.
- When the channel is first set up, the 20 most asked open questions and the waiting proposals are
  posted once. A message deleted by hand stays deleted. Which message is which is kept in
  `data/discord-questions.json`.

## One process for the assistant and the fallen-town bot

`serve` also runs the [fallen-town bot](../bot/README.md) from the `discordBot` part of
`betterloka-server.json`, so a panel that runs one program per server hosts both. They share
one Discord gateway connection: Discord hands each click to one connection, so two programs with the
same token would take each other's. Without a webhook or channel for it, the town watch stays off with
a line saying why and the assistant carries on.

## Settings — `betterloka-server.json`

One file, written on the first start with everything in it, in four parts: `leaderboardDatabase`
([below](#the-database-and-duel-statistics--leaderboarddatabase)), `claudeApiKey` (`ANTHROPIC_API_KEY`
in the environment wins), `discordBot` ([its README](../bot/README.md)) and `assistant`, the table here.
Settings a newer version adds are written into it on the next start; what you typed is never changed.
A file with a typo stops the start with the line it is on, and is left as it was.

Up to 0.68 these were `database.json`, `api-key.txt`, `betterloka-bot.json` and `assistant.json`. Each
start takes over whatever those hold into a part that has nothing filled in yet, says so, and leaves
the old files alone; a part with something in it is never overwritten.

| Key | Default | |
| --- | --- | --- |
| `port`, `bind` | `8787`, `0.0.0.0` | Where the mod connects. `SERVER_PORT` or `PORT` in the environment wins (game panels set it). |
| `model` | `claude-opus-5-5` | The model that answers. One line to change; `kb-info` shows what a question costs on it. |
| `effort` | `low` | How hard it thinks: `low`, `medium`, `high`. Short Q&A rarely gains from more. |
| `maxOutputTokens` | `2048` | |
| `cacheTtl` | `5m` | `1h` keeps the knowledge base cached across longer gaps, at twice the price of writing it. |
| `monthlyBudgetUsd` | `50` | A hard ceiling: past it the assistant rests until next month. |
| `dailyBudgetUsd` | `0` | A hard cap per day. `0` means: a day may spend `dailyBurst` × its even share of what is left of the month. |
| `dailyBurst` | `2` | |
| `questionsPerDay` | `30` | Per player. Admins have no limit. |
| `proposalsPerDay` | `10` | Answers a player may propose per day. |
| `maxQuestionChars`, `maxProposalChars` | `300`, `1200` | |
| `historyTurns` | `3` | |
| `concurrentAnswers` | `4` | Claude calls at once; the rest wait. |
| `admins` | `[]` | Minecraft UUIDs (or names) with no daily question limit. (Mods before 0.45.1 also showed them an in-game Review tab.) |
| `discordWebhookUrl` | `""` | Optional. Treat it as a secret. |
| `discordQuestions` | | `channelId`, `answerRoleIds`, `approveRoleIds`, `pingRoleId`, `language` (`en`, the default, or `pl`): see *Answering on Discord*. |
| `skipMojangCheck` | `false` | **Testing only**: trusts any name. Anyone could then pose as anyone. |
| `trustForwardedFor` | `false` | Behind Caddy/nginx on the same machine. |
| `crawl` | | What `crawl` reads and how politely: `userAgent`, `delayMillis` (1200), `site`, `forum`, `forumIds` (`[5]`, the announcements), `maxForumThreads`, `wiki`, `maxWikiPages`. |
| `distill` | | `model`, `effort` (`medium`), `chunkTokens` (60000). |
| `prices` | `{}` | Per-million-token prices for a model the server does not know. |

## What it costs

`kb-info` prints it for the knowledge base you have. As a guide, with a knowledge base of about
30,000 tokens (some sixty pages of text) and short answers, on the default model a question costs
about **$0.01–0.02** when the knowledge base is cached and **$0.15–0.20** when it is not (no
question in the last five minutes). Busy hours are mostly cached. Smaller models cost a fraction of
that; changing `model` is the biggest lever there is.

Building the knowledge base from about 700 pages costs a few dollars once; `distill` prints its
estimate and asks before spending.

The server never spends past `monthlyBudgetUsd`. Loading prepaid credits with automatic reload off in
the Claude Console is a second ceiling the server cannot get around.

## Translator

`POST /v1/translate` with `{"target": "pl", "items": [{"text": "...", "source": "auto"}, ...]}`
translates up to `maxTranslateBatch` (20) lines of chat in one request to `translateModel`
(`claude-haiku-5-5`), with thinking off and effort `translateEffort` (`low`), and answers the lines in
order, each with the language it was written in. Translations are kept in memory (the latest 5000), so
a line any player has already had translated costs nothing; only new lines count against a player's
`translationsPerDay` (2000) and spend from the same budget as the assistant. Lines longer than
`maxTranslateChars` (900) are refused. The lines are not logged: they are other players' chat. Without
a Claude API key the endpoint says `no_key`, and the mod uses Google instead.

A batch of ten lines is roughly 600 tokens in and 300 out — about $0.0002 on Claude Haiku 5.5, so a
thousand lines cost around two cents.

## Leaderboards

With a database set (`leaderboardDatabase`, below), one thread keeps the mod's Leaderboard up to date:

- **Kills** from Loka's battle archive (`api.lokamc.com/battlezones`), Conquest and RIVI apart, only
  for players who took part;
- **charges** from EldritchBot's fight pages, this month's;
- **ranked 1v1** from Loka's player records (`api.lokamc.com/players`), on a thread of its own: Loka's
  ladder page cannot be read by a program (Cloudflare checks that a person is looking, else `403`), but
  the public API gives each player's rank, wins and losses. Everyone who fought in the last half year is
  asked about, some 3,400 players at one a second, so **the first round takes about an hour**; then the
  top 40 every ten minutes, the ranked every six hours and the rest every three days. The order is the
  rank, then wins less losses; Loka publishes no finer one there;
- **names** from Loka, for whoever is on a board, checked again every week.

The first run reads this month's battles, then its fights, then the rest of the archive (some 520
pages) at under a page a second: about twenty minutes, once. After that a round every three minutes is
one page of each site, plus one per new fight. A month turns over at midnight in New York, Loka's own
clock, as in the mod; months gone by stay in the database.

| Table | |
| --- | --- |
| `loka_kills` | `format` (`conquest`/`rivi`), `month_key` (`2026-12`), `player`, `fights`, `kills`, `deaths` |
| `loka_charges` | `month_key`, `player`, `fights`, `charges` |
| `loka_ranked` | `player`, `ladder_rank`, `wins`, `losses`, `checked_at` |
| `loka_players` | `player`, `name`, `checked_at` |
| `loka_counted` | the battles and fights already added up, so none is added twice |
| `loka_progress` | how far the reading has got |

A fight whose EldritchBot page cannot be read, or that was just fought and has nobody on it yet, is
tried again every round for three hours. A battle is marked counted in the same transaction that adds it up, so a crash or restart at any
moment neither loses nor doubles one. To count everything again from nothing, stop the server, drop
the six tables and start it.

`GET /v1/leaderboards` gives the mod the top twenty of each board, with how much has been read
(`percent`) and how many seconds ago the source was last looked at (`age`). It needs no login: the
numbers are public and the same for everybody. The mod asks at most once a minute while the
Leaderboard is open; with no answer, or one three hours old, it works the board out itself as before.
Ranked comes only from here: without the server, or before its first round has found anybody, the mod
says so and links to the website.

## The database, and duel statistics — `leaderboardDatabase`

`POST /v1/duels/report` keeps one duel as the reporting player's mod counted it; `POST
/v1/duels/player` with `{"uuid": …}` returns what has been seen of a player. Both need the login, so
every report comes from a verified Minecraft account. The rows live in a MySQL or MariaDB database
(the panel's **Databases** tab makes one), in one table, made on the first start:

`duel_sides` — one row per side of a reported duel: `reporter`, `duel_at`, `player`/`player_name`,
`opponent`/`opponent_name`, `self_report` (the reporter's own side or their opponent's), `result`
(`W`/`L`/`U` from that player's side), `ladder`, `duration_ms`, `swings`, `hits`, `crits`, `sweeps`,
`best_combo`, `pots`, `ping_avg`, `ping_max`, `ping_spikes`, `ping_readings`, `mod_version`,
`received_at`. Unique on (`reporter`, `duel_at`, `player`), so a report sent twice is kept once.

A player's numbers are worked out from their latest 200 rows: average ping, hits of swings (only
duels where at least as many swings as hits were seen), the share of hits that were crits, average
best combo and pots. If both duelists run the mod, a duel is in twice, once from each side; the
counts say "duels" and "players" for that.

Limits: 40 reports an hour and 300 a day per account; a report must look like a duel (a time within
the last three days, no more crits than hits, a real Minecraft name, and so on) or it is refused.

`leaderboardDatabase` takes `host` (the panel's endpoint, with or without `:port`), `port`, `name`, `user`
and `password`, or instead the panel's JDBC connection string in `jdbcUrl`
(`jdbc:mysql://user:password@host:port/name`, also accepted pasted into `host`), which is taken
apart; separate fields win over it. The server connects with the MariaDB driver it ships with, which
also talks to MySQL. The password never reaches the console: the driver's errors are logged with it,
and any `user:password@`, blanked out. A database that does not answer at start only turns the duel
statistics off and the leaderboards try again every minute; the assistant and the bot carry on.

## Who is asking

A player proves who they are the way they do joining any Minecraft server: the mod asks this server
for a one-time id, the game tells Mojang the player is "joining" it, and this server asks Mojang
(`hasJoined`) whether they did. The player's Minecraft token goes only to Mojang. The server then
hands out its own signed ticket, good for three days; nothing is stored per session. Per-player
limits hang on the verified UUID, and admins are recognised by it.

## Files

| Path | |
| --- | --- |
| `betterloka-server.json` | Every setting, with the Claude API key, the bot token and the database's password in it. A secret: never commit or share it. |
| `kb/` | The knowledge base. `betterloka.md` (written on first start: the mod and the important places), `generated/` (from `distill`), `community.md` (approved answers), and anything you add. |
| `sources/` | What `crawl` read, one page per file. |
| `data/ledger.json` | Spending this month and today, and each player's counts today. |
| `data/questions.jsonl` | Every question: time, player, question, answer, status, cost. For improving the assistant; it holds names, so keep it private. |
| `data/community.json` | Open questions and proposals. |
| `data/secret.key` | Signs the tickets. Deleting it logs everyone out. |
| `data/distill/` | `distill`'s notes, so a rerun only pays for what changed. |
| `data/discord-questions.json` | Which Discord message shows which question and proposal. |
| `betterloka-bot-state.json` | Fallen towns already announced, and Loka's deleted-town listing as last read, so a restart asks Loka only for its count (one small request) instead of reading its forty-odd pages again. |
| `betterloka-bot-month.json` | The stat channels' tally of this month's battles, so a restart reads only the battles newer than it. |
| `assistant.json`, `api-key.txt`, `betterloka-bot.json`, `database.json` | From before 0.69: taken over into `betterloka-server.json` once, then not read. |

## Where the knowledge comes from

`crawl` reads, at about one request a second, saying who it is (`BetterLoka-Assistant-KB/1.0`) and
keeping to each site's `robots.txt`:

- **lokamc.com** — every page in its sitemap except tools and account pages (map, accounts, link,
  cart, the lore editor, leaderboards).
- **forums.lokamc.com** — the first post of each thread in *News, Announcements & Server
  Information*; replies, members and search are not read.
- **loka.fandom.com** — through the wiki's own MediaWiki API (`api.php`), one page at a time. The
  wiki's text is CC BY-SA; the knowledge base keeps each fact's source.

Not read: Reddit (its robots.txt closes it to crawlers) and anything behind a login.

## Running it for real

Anything that runs Java 21 and has one open TCP port will do:

- **A VPS**: open the port in the firewall and run it as a service, e.g. systemd:
  ```ini
  [Service]
  WorkingDirectory=/opt/loka-assistant
  ExecStart=/usr/bin/java -jar betterloka-server.jar
  Restart=always
  ```
  For HTTPS, put Caddy in front (`reverse_proxy 127.0.0.1:8787`) and set `trustForwardedFor`.
- **A game-server panel** (Pterodactyl and the like) with a Java or "generic" image: upload the jar,
  its start command is `java -jar betterloka-server.jar`, and the port the panel assigns arrives in
  `SERVER_PORT`. Its console takes `status` and `stop`. Fill in `betterloka-server.json` in the panel's file
  manager. Use its own server, not one that already runs your Minecraft world. The fallen-town bot
  runs in the same process, so it needs no server of its own.

## Building

```bash
./gradlew :assistant:serverJar     # assistant/build/libs/betterloka-server.jar
./gradlew :assistant:test
```

The tests run the whole server over HTTP — log in, ask, rate, propose, approve, budget — and check
the request sent to the Claude API (cached knowledge base, fallback, structured output, effort)
against a stand-in for the API, and the Discord questions channel (posting, buttons, forms, roles,
approvals from either side) against a stand-in for Discord. The leaderboards' tests cut the reading
short at random places and restart it, and check the database against what was fought; with
`BETTERLOKA_TEST_JDBC` set to a scratch database they run on a real MySQL or MariaDB (its `loka_`
tables are dropped first).
