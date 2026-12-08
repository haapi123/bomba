# BetterLoka — dokumentacja projektu

Wersja: **0.65.0** (Minecraft 26.3, Fabric) · stan na 2026-12-08

## Linki

| Co | Gdzie |
| --- | --- |
| Repozytorium (kod źródłowy) | https://github.com/haapi123/bomba |
| Gałąź główna (domyślna) | https://github.com/haapi123/bomba/tree/claude/betterloka-minecraft-mod-47w1k6 |
| Ta dokumentacja | https://github.com/haapi123/bomba/blob/claude/adoring-curie-famcgn/docs/DOKUMENTACJA.md |
| Oficjalny Discord BetterLoka | https://discord.gg/3Wwbq8mrKR |
| Serwer BetterLoka (asystent + bot + baza) | `ent-8.icehost.pl:40076` (panel icehost / Pterodactyl) |

> **Uwaga: repozytorium jest PUBLICZNE.** Każdy może przeczytać cały kod i całą historię gitu.
> Dlatego żadne hasło, token ani klucz nie jest (i nie może być) w repozytorium — patrz
> [Sekrety i dane dostępowe](#6-sekrety-i-dane-dostępowe-hasła). Sprawdziłem całą historię gitu:
> nie ma w niej żadnego prawdziwego tokenu, webhooka, klucza API ani hasła do bazy.

---

## 1. Z czego składa się projekt

Jedno repozytorium, jeden build Gradle, trzy programy:

| Część | Folder | Co to jest | Gdzie działa |
| --- | --- | --- | --- |
| **Mod BetterLoka** | `src/` | Mod klienta (Fabric) do serwera Loka (`play.lokamc.com`) | Na komputerze każdego gracza |
| **Bot Discord** | `bot/` | Alerty o upadłych townach, `/check`, `/test`, `/verification`, `/suggestions`, `/stats` | Na serwerze BetterLoka (w tym samym procesie co asystent) albo osobno |
| **Serwer asystenta** | `assistant/` | Loka Assistant (Claude), tłumacz czatu, statystyki duelów + **baza danych** | Na serwerze BetterLoka (icehost) |

```
Gracz (mod BetterLoka)
   │  ── publiczne API ──►  api.lokamc.com, webapi.lokamc.com, eldritchbot.com,
   │                        loka-elo.pages.dev, Mojang (skiny)
   │
   └── tylko po zgodzie ──► Serwer BetterLoka (ent-8.icehost.pl:40076)
                              ├─ Loka Assistant ──► Claude API (klucz tylko tutaj)
                              ├─ Tłumacz czatu ───► Claude Haiku
                              ├─ Statystyki duelów ► Baza MySQL/MariaDB (tabela duel_sides)
                              └─ Bot Discord ─────► Discord (webhook / bot token)
                                                    ▲
                                       api.lokamc.com (co 30 s)
```

Najważniejsza zasada: **mod nigdy nie łączy się z bazą danych ani z Claude sam.** Zna tylko serwer
BetterLoka. Hasło do bazy i klucz API są wyłącznie na serwerze, więc nie da się ich wyciągnąć z jara
moda.

---

## 2. Kod źródłowy

Całość: ok. **53 000 linii Javy** (kod) + testy.

### Mod (`src/main/java/com/betterloka/`)

| Pakiet | Plików | Linii | Za co odpowiada |
| --- | ---: | ---: | --- |
| `gui` | 40 | 16 551 | Wszystkie ekrany (menu, Player Finder, mapa, market, duel, asystent…) |
| `map` | 19 | 3 933 | Loka Map, terytoria, waypointy, teren z dynmapy |
| `api` | 10 | 2 620 | Klienci HTTP: Loka API, EldritchBot, ranked, market, rate limiter |
| `duel` | 12 | 2 506 | Liczenie duelów (zamachy, trafienia, kryty, combo, potki, ping), raport do serwera |
| `stats` | 9 | 2 416 | Statystyki graczy, Elo, K/D nad nickami, archiwum bitew |
| `towns` | 8 | 1 468 | Town Logger, upadłe towny, podatność (vulnerability) |
| `grind` | 11 | 1 203 | Loka Grinder: shriny, timery, loot |
| `translate` | 5 | 925 | Tłumacz czatu |
| `helper` | 6 | 902 | Loka Helper: HUD z koordynatami, ważne miejsca |
| `conquest` | 4 | 775 | Kalkulator siły / symulacja Conquest |
| `config` | 1 | 508 | Ustawienia (`config/betterloka/config.json`) |
| `assistant` | 1 | 431 | Klient serwera asystenta (logowanie przez Mojang, pytania, duele) |
| `market`, `brewing`, `fights`, `data`, `async`, `mixin` | — | ~2 000 | Market, kalkulator warzenia, walki, cache, wątki, mixiny |

Punkty wejścia: `BetterLokaClient.java` (start moda), `BetterLoka.java`.
Zasoby: `src/main/resources/` (tłumaczenia `en_us`/`pl_pl`, tekstury, `fabric.mod.json`).

### Bot (`bot/src/main/java/com/betterloka/bot/`) — 18 plików, 5 396 linii

| Plik | Co robi |
| --- | --- |
| `BetterLokaBot.java` | Start bota (samodzielnie albo wbudowany w serwer asystenta) |
| `BotConfig.java` | Wczytuje `betterloka-bot.json` + zmienne środowiskowe `BETTERLOKA_*` |
| `FallenTownWatcher.java` | Co 30 s sprawdza liczbę usuniętych townów na Loce; przy zmianie robi pełny przegląd |
| `DiscordPoster.java`, `DiscordRest.java` | Wysyłanie alertów (webhook albo bot) z kolejką ponowień |
| `DiscordGateway.java` | Połączenie z gatewayem Discorda (bez biblioteki, `java.net.http`) |
| `SlashCommands.java`, `ServerCommands.java`, `DiscordActions.java` | Komendy `/check`, `/test`, `/verification`, `/suggestions`, `/stats` |
| `TownCheckCommand.java`, `TownReport.java` | Raport `/check <town>` (kiedy założony, kiedy widziano członków) |
| `StatChannels.java`, `LiveStats.java`, `MonthTally.java`, `ServerPing.java` | Kafelki statystyk (kanały głosowe z liczbami) |
| `BotState.java`, `CommunityStore.java` | Stan na dysku: co ogłoszono, numeracja sugestii, które kanały są kafelkami |

Bot kompiluje się razem z częścią kodu moda (`FallenTowns`, `LokaApi`, modele), żeby mod i bot
zawsze tak samo rozumiały „upadły town”.

### Serwer asystenta (`assistant/src/main/java/com/betterloka/assistantserver/`) — 28 plików, 5 330 linii

| Plik | Co robi |
| --- | --- |
| `AssistantServer.java` | Start, komendy konsoli (`status`, `simulate`, `stop`), uruchamia też bota |
| `HttpApi.java` | Endpointy HTTP (lista niżej) |
| `Sessions.java`, `MojangCheck.java` | Logowanie gracza przez Mojang `hasJoined`, podpisane bilety (3 dni) |
| `AssistantService.java`, `ClaudeAnswerer.java`, `KnowledgeBase.java` | Odpowiadanie na pytania z bazy wiedzy |
| `Ledger.java`, `Pricing.java` | Budżet (miesięczny/dzienny) i limity na gracza |
| `Community.java`, `DiscordQuestions.java` | Pytania bez odpowiedzi, propozycje graczy, zatwierdzanie na Discordzie |
| `Translator.java`, `ClaudeTranslator.java`, `TranslationDesk.java` | Tłumacz czatu (Claude Haiku) |
| **`DuelDatabase.java`** | Połączenie z bazą: czyta `database.json`, parsuje JDBC, **ukrywa hasło w logach** |
| **`DuelStore.java`** | Schemat tabeli `duel_sides`, zapis raportów, liczenie statystyk |
| **`DuelService.java`** | Endpointy duelów: walidacja raportu, limity (40/h, 300/dzień) |
| `Crawler.java`, `Robots.java`, `Distiller.java` | Budowanie bazy wiedzy z lokamc.com, forum, wiki |

Endpointy HTTP serwera:

| Endpoint | Logowanie | Co robi |
| --- | --- | --- |
| `GET /v1/status` | nie | Czy serwer działa |
| `POST /v1/login/start`, `/v1/login/finish` | — | Logowanie przez Mojang |
| `POST /v1/me` | tak | Ile pytań zostało |
| `POST /v1/ask` | tak | Pytanie do asystenta |
| `POST /v1/feedback` | tak | Ocena odpowiedzi (✔/✘) |
| `POST /v1/open`, `/v1/propose` | tak | Lista „Pomóż mu się uczyć”, propozycja odpowiedzi |
| `POST /v1/admin/*` | tak (admin) | Zatwierdzanie (starsze wersje moda) |
| `POST /v1/duels/report` | tak | **Zapis duela do bazy** |
| `POST /v1/duels/player` | tak | **Statystyki gracza z bazy** |
| `POST /v1/translate` | tak | Tłumaczenie linijek czatu |

### Budowanie

Wymaga **JDK 25** do budowania (Java 21+ do uruchamiania bota/serwera).

```bash
./gradlew build                        # mod: build/libs/betterloka-<wersja>.jar
./gradlew :bot:botJar                  # bot: bot/build/libs/betterloka-bot-<wersja>.jar
./gradlew :assistant:assistantJar      # serwer: assistant/build/libs/betterloka-assistant-<wersja>.jar
./gradlew test :bot:test :assistant:test
```

---

## 3. Bot Discord

### Co robi

1. **Alerty o upadłych townach** — gdy town zostanie usunięty, jego terytoria jeszcze przez chwilę
   „wiszą” na nieistniejącym townie. Bot pinguje rangę z kontynentem, numerem terytorium i
   koordynatami beaconu, żeby ludzie zdążyli je zająć.
   - Co 30 s jedno małe zapytanie (~1,2 KB) o **liczbę** usuniętych townów.
   - Pełny przegląd (~1,5 MB) tylko gdy liczba się zmieni albo raz na godzinę.
   - Przy pierwszym starcie **nie ogłasza** starych upadłych townów (żeby nie spamować).
   - Alert czeka w kolejce, aż Discord go przyjmie (ponowienia do doby).
2. **`/check <town>`** — kiedy town założono i kiedy ostatnio widziano jego członków (ostatnia walka z
   EldritchBot lub ostatnia oferta na markecie — Loka nie publikuje czasu logowania).
3. **`/test [ping]`** — czy wszystko działa + testowy alert.
4. **`/verification`** — wiadomość z zielonym przyciskiem, który nadaje rangę.
5. **`/suggestions`** — panel z przyciskiem i formularzem sugestii; sugestia trafia na kanał z 👍/👎
   i wątkiem.
6. **`/stats setup` / `/stats remove`** — kategoria z kanałami głosowymi pokazującymi: graczy online,
   trwające walki, najwięcej killi i obrażeń w miesiącu, #1 w ranked potion. Odświeżane co 10 min.
7. **Pytania z Loka Assistant** — pytania, na które asystent nie znał odpowiedzi, trafiają na kanał
   z przyciskiem **Odpowiedz**; osoby z rangą zatwierdzającą dodają odpowiedzi do bazy wiedzy.

### Konfiguracja — `betterloka-bot.json` (na serwerze, NIE w gicie)

```json
{
  "botToken": "<token bota — sekret>",
  "webhookUrl": "<URL webhooka — sekret>",
  "channelId": "111111111111111111",
  "roleId": "222222222222222222",
  "guildId": "333333333333333333",
  "alsoPostTo": [ { "channelId": "…", "roleId": "…" } ],
  "checkIntervalSeconds": 30,
  "fullSweepIntervalMinutes": 60,
  "announceBacklogOnFirstRun": false,
  "maxMembersChecked": 100
}
```

Wszystko można też podać zmiennymi środowiskowymi `BETTERLOKA_BOT_TOKEN`, `BETTERLOKA_WEBHOOK_URL`,
`BETTERLOKA_CHANNEL_ID`, `BETTERLOKA_ROLE_ID`, `BETTERLOKA_GUILD_ID` itd. — wygrywają z plikiem.

Uprawnienia roli bota: View Channels, Send Messages, Embed Links, Manage Roles (weryfikacja),
Create Public Threads, Send Messages in Threads, Add Reactions, Read Message History (sugestie),
Manage Channels (kafelki statystyk). **Nie** potrzebuje żadnych uprzywilejowanych intentów (nie czyta
wiadomości ani listy członków).

### Pliki bota na serwerze

| Plik | Zawartość |
| --- | --- |
| `betterloka-bot.json` | Ustawienia + **token bota i webhooki (sekret)** |
| `betterloka-bot-state.json` | Ogłoszone upadłe towny, ostatnio przeczytana lista usuniętych townów, kolejka alertów |
| `betterloka-bot-month.json` | Suma killi/obrażeń z bitew bieżącego miesiąca (dla `/stats`) |
| `betterloka-community.json` | Licznik sugestii, ID kanałów-kafelków |

---

## 4. Serwer asystenta (skrót)

- Loka Assistant: gracz pyta w grze, Claude odpowiada **tylko** z bazy wiedzy (strona lokamc.com,
  ogłoszenia z forum, wiki, zatwierdzone odpowiedzi graczy).
- Model: `claude-opus-5-5` (pytania), `claude-haiku-5-5` (tłumaczenia). Budżet domyślnie
  **50 USD/miesiąc** — serwer przestaje odpowiadać przed przekroczeniem.
- Limity na gracza: 30 pytań/dzień, 10 propozycji/dzień, 2000 tłumaczeń/dzień.
- Ustawienia: `assistant.json`. Klucz Claude: `api-key.txt` lub `ANTHROPIC_API_KEY`.

Pełny opis: [`assistant/README.md`](../assistant/README.md).

---

## 5. Baza danych

### Co to za baza

| | |
| --- | --- |
| Typ | **MySQL / MariaDB** (sterownik MariaDB w jarze serwera, `jdbc:mariadb://…`) |
| Gdzie | Baza utworzona w panelu **icehost (Pterodactyl)** → serwer → zakładka **Bazy danych** |
| Nazwa | `betterloka` z przedrostkiem panelu, np. `s1234_betterloka` |
| Kto się łączy | **Tylko serwer asystenta.** Mod gracza nigdy. |
| Tabele | Jedna: **`duel_sides`** — tworzy się sama przy pierwszym starcie |
| Kod | `DuelDatabase.java` (połączenie), `DuelStore.java` (SQL), `DuelService.java` (walidacja) |

Bez `database.json` statystyki duelów są wyłączone (`Duel statistics: off`), a reszta serwera działa.
Gdy baza nie odpowiada przy starcie — tylko statystyki się wyłączają.

### Dane dostępowe (hasła) — gdzie są

**Nie ma ich w repozytorium i nie będzie** (`database.json` jest w `.gitignore`). Leżą w jednym
miejscu: plik **`database.json` w folderze serwera na panelu icehost** (obok `assistant.json`).
Oryginał zawsze można podejrzeć w panelu: serwer → **Bazy danych** → ikonka oka przy bazie
(pokazuje Endpoint, Nazwę, Użytkownika, Hasło i „JDBC Connection String”).

Format `database.json` (bez prawdziwych wartości):

```json
{
  "host": "<Endpoint z panelu, np. host:3306>",
  "name": "<s1234_betterloka>",
  "user": "<u1234_xxxxxx>",
  "password": "<hasło z panelu>"
}
```

albo jednym polem:

```json
{ "jdbcUrl": "jdbc:mysql://<user>:<hasło>@<host>:<port>/<nazwa>" }
```

Zabezpieczenia w kodzie:

- Hasło **nigdy nie jest wypisywane w konsoli** — `DuelDatabase.redact()` zamienia je na `***`,
  tak samo każde `user:hasło@` i `password=` w błędach sterownika.
- W logu startowym widać tylko adres: `Duel statistics: kept in jdbc:mariadb://host:port/nazwa`.
- Wszystkie zapytania są parametryzowane (`PreparedStatement`) — brak SQL injection.
- W panelu „Połączenia od” = `%` (kontener nie ma stałego IP); ochroną jest długie losowe hasło.
  Jeśli hasło kiedykolwiek wycieknie: panel → Bazy danych → **Rotate password**, potem wpisać nowe do
  `database.json` i zrestartować serwer.

### Schemat tabeli `duel_sides`

Jeden zgłoszony duel = **dwa wiersze**: strona zgłaszającego (`self_report = TRUE`) i strona
przeciwnika (`self_report = FALSE`).

| Kolumna | Typ | Co zawiera | Po co |
| --- | --- | --- | --- |
| `id` | BIGINT AI | Klucz | — |
| `reporter` | CHAR(36) | UUID Minecrafta gracza, którego mod wysłał raport | Limity (40/h, 300/dzień), deduplikacja, liczenie „od ilu graczy” |
| `duel_at` | BIGINT | Czas duela (ms) | Deduplikacja, „ostatnie 200 duelów”, odrzucanie starych (>3 dni) |
| `player` | CHAR(36) | UUID gracza, którego dotyczy wiersz | Klucz statystyk gracza |
| `player_name` | VARCHAR(16) | Nick w momencie duela | Wyświetlanie |
| `opponent` | CHAR(36) | UUID przeciwnika | Kontekst duela |
| `opponent_name` | VARCHAR(16) | Nick przeciwnika | Wyświetlanie |
| `self_report` | BOOLEAN | Czy to strona zgłaszającego | Odróżnienie „co mod widział u siebie” od „co widział u przeciwnika” |
| `result` | CHAR(1) | `W` / `L` / `U` (nieznany) z perspektywy gracza | Wynik |
| `ladder` | VARCHAR(16) | Drabinka ranked (np. potion) lub NULL | Podział na tryby |
| `duration_ms` | INT | Długość duela | Statystyki |
| `swings` | INT | Liczba zamachów | **Celność** = trafienia / zamachy |
| `hits` | INT | Trafienia | Celność, udział krytów |
| `crits` | INT | Trafienia krytyczne | **% krytów** |
| `sweeps` | INT | Sweepy | % sweepów |
| `best_combo` | INT | Najdłuższe combo | Średnie combo |
| `pots` | INT NULL | Wyrzucone potki Instant Health II+ | Średnia potek na duel |
| `ping_avg` | INT NULL | Średni ping z listy Tab | **Średni ping** gracza |
| `ping_max` | INT NULL | Najwyższy ping | Ping w duelu |
| `ping_spikes` | INT NULL | Skoki pingu ≥ 20 ms | Stabilność łącza |
| `ping_readings` | INT | Ile odczytów pingu | Wiarygodność pingu |
| `mod_version` | VARCHAR(16) | Wersja moda | Odfiltrowanie danych ze starych/błędnych wersji |
| `received_at` | BIGINT | Kiedy serwer dostał raport | Limity godzinowe/dzienne |

Indeksy: `UNIQUE (reporter, duel_at, player)` — ten sam raport wysłany dwa razy zapisze się raz;
`ix_player (player, duel_at)`; `ix_reporter (reporter, received_at)`.

### Jak liczone są statystyki

Z **ostatnich 200 wierszy** gracza: średni ping, celność (tylko duele, gdzie zamachów ≥ trafień),
% krytów i sweepów wśród trafień, średnie combo i potki — plus „widziany w N duelach przez M graczy”.
Wyświetlane w grze jako **BetterLoka database** na ekranach VS i podsumowania duela.

### Walidacja raportu (`DuelService`)

Odrzucany, jeśli: czas duela starszy niż 3 dni lub z przyszłości, więcej krytów niż trafień, zły
UUID/nick, przekroczony limit **40 raportów/godz. lub 300/dzień** na konto. Każdy raport wymaga
zalogowania przez Mojang, więc pochodzi z prawdziwego konta Minecraft.

---

## 6. Sekrety i dane dostępowe (hasła)

Wszystkie są **tylko na serwerze** (panel icehost, folder serwera) i są wykluczone w `.gitignore`.

| Sekret | Plik / zmienna | Do czego | Jak odnowić, gdy wycieknie |
| --- | --- | --- | --- |
| Hasło do bazy | `database.json` | MySQL/MariaDB ze statystykami duelów | Panel → Bazy danych → Rotate password |
| Klucz Claude API | `api-key.txt` lub `ANTHROPIC_API_KEY` | Asystent i tłumacz | platform.claude.com → API keys → usuń, utwórz nowy |
| Token bota Discord | `betterloka-bot.json` (`botToken`) lub `BETTERLOKA_BOT_TOKEN` | Bot, komendy, pytania | discord.com/developers → Bot → Reset Token |
| Webhooki Discord | `betterloka-bot.json` (`webhookUrl`), `assistant.json` (`discordWebhookUrl`) | Alerty | Discord → kanał → Integracje → usuń webhook, utwórz nowy |
| Klucz podpisu biletów | `data/secret.key` | Podpisuje bilety logowania graczy | Usunięcie = wylogowanie wszystkich |

Nigdy nie wklejaj tych wartości na czat, do issue ani do commita — repozytorium jest publiczne.

---

## 7. Jakie dane są zbierane i dlaczego

### 7.1 Mod — na komputerze gracza (`config/betterloka/`)

Mod sam z siebie **niczego o graczu nigdzie nie wysyła**. Czyta publiczne API (Loka, EldritchBot,
Loka Elo, Mojang) i trzyma cache lokalnie:

| Plik | Co | Dlaczego |
| --- | --- | --- |
| `config.json` | Ustawienia moda | Zapamiętanie ustawień |
| `towns.json` | Towny (tylko potrzebne pola), 12 h | Szybsze ekrany, mniej transferu (968 KB → 48 KB) |
| `fights.json` | Szczegóły zakończonych walk, 30 dni | Zakończona walka się nie zmienia |
| `arena-history-v4.json` | Tabele sezonów ranked, 24 h | Kariera i najlepsza ranga |
| `elo.json` | Ranking Loka Elo, do 14 dni | Elo w Player Finder i nad nickami |
| `market-cache.json` | Ostatni stan marketu | Market otwiera się od razu |
| `battle-index.json` | Indeks bitew | Statystyki miesiąca |
| `duel-log.json` | Ostatnie 300 duelów policzonych przez mod | Historia meczów, bilans z danym graczem (Loka tego nie publikuje) |
| `town-log.json`, `town-activity.json` | Historia zmian terytoriów | Town Logger |
| `waypoints.json`, `shrines.json` | Waypointy, timery shrinów | Mapa i Grinder |

### 7.2 Co mod wysyła na serwer BetterLoka (tylko za zgodą / opcjonalnie)

| Funkcja | Co jest wysyłane | Kiedy | Dlaczego |
| --- | --- | --- | --- |
| Logowanie | Nick + UUID (weryfikowane przez Mojang `hasJoined`). Hasło i token Minecrafta **nie** opuszczają gry | Przy otwarciu asystenta, po zaakceptowaniu notki | Limity na gracza, ochrona przed podszywaniem się |
| Loka Assistant | Pytanie, kilka poprzednich pytań (kontekst), język gry, oceny ✔/✘, propozycje odpowiedzi | Gdy gracz pyta/ocenia/proponuje | Odpowiedź od Claude, ulepszanie bazy wiedzy |
| Tłumacz | Linijki czatu do przetłumaczenia | Gdy włączony tłumacz AI | Tłumaczenie (linijki **nie są logowane**, tylko cache w pamięci 5000 szt.) |
| Duele | Wynik, drabinka, długość, zamachy/trafienia/kryty/sweepy/combo/potki/ping **obu stron**, UUID i nick przeciwnika, wersja moda | Po każdym duelu, jeśli opcja **Database** jest włączona (można wyłączyć) | Wspólna baza statystyk duelów (średni ping, celność, kryty przeciwnika) |

### 7.3 Co trzyma serwer BetterLoka

| Gdzie | Co | Dlaczego | Jak długo |
| --- | --- | --- | --- |
| Baza `duel_sides` | Statystyki duelów (tabela wyżej) | Statystyki „BetterLoka database” w grze | **Bez limitu** (brak automatycznego czyszczenia) |
| `data/questions.jsonl` | Każde pytanie: czas, gracz, pytanie, odpowiedź, status, koszt | Ulepszanie asystenta, kontrola kosztów. **Zawiera nicki — prywatne** | Bez limitu |
| `data/ledger.json` | Wydatki miesiąca/dnia, liczniki pytań graczy na dziś | Budżet i limity dzienne | Bieżący miesiąc/dzień |
| `data/community.json` | Otwarte pytania i propozycje (z nickiem autora propozycji) | „Pomóż mu się uczyć” | Do zatwierdzenia/odrzucenia |
| `kb/community.md` | Zatwierdzone odpowiedzi graczy (z nickiem autora) | Baza wiedzy | Na stałe |
| `data/discord-questions.json` | Mapowanie pytanie ↔ wiadomość na Discordzie | Synchronizacja gra ↔ Discord | Na stałe |
| `data/secret.key` | Klucz podpisu biletów | Logowanie bez trzymania sesji | Na stałe |
| Pliki bota (`betterloka-bot-*.json`, `betterloka-community.json`) | Ogłoszone towny, kolejka alertów, licznik sugestii, ID kanałów | Brak powtórek po restarcie | Na stałe / bieżący miesiąc |

### 7.4 Bot Discord — co widzi

- **Nie czyta wiadomości** i nie pobiera listy członków (brak uprzywilejowanych intentów).
- Dostaje tylko to, co Discord wysyła przy użyciu komendy lub kliknięciu przycisku (ID użytkownika,
  jego role — żeby sprawdzić uprawnienia do zatwierdzania).
- Sugestie: publikuje treść z nickiem i avatarem autora (autor sam ją wysyła formularzem).
- Pytania z asystenta publikuje **bez nicku pytającego**.
- Dane o Loce (towny, bitwy, ranking, liczba graczy online) — wyłącznie publiczne API Loki.

### 7.5 Uwagi / do rozważenia

- Tabela `duel_sides` i `questions.jsonl` rosną bez końca — warto ustalić okres przechowywania
  (np. kasowanie wierszy starszych niż 6–12 mies.: `DELETE FROM duel_sides WHERE received_at < …`).
- Baza zawiera UUID i nicki graczy, także przeciwników, którzy moda nie mają. To dane publiczne w
  Minecrafcie, ale jeśli projekt ma użytkowników z UE, dobrze mieć krótką politykę prywatności
  (co, po co, jak długo, kontakt w sprawie usunięcia) — np. podlinkowaną na Discordzie.
- Repozytorium jest publiczne — jeśli ma zostać prywatne, zmień to w GitHub → Settings → Danger Zone
  → Change visibility.
