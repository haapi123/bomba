package com.betterloka.assistantserver;

import com.anthropic.client.AnthropicClient;

import com.betterloka.api.EldritchApi;
import com.betterloka.api.HttpTransport;
import com.betterloka.api.LokaApi;
import com.betterloka.bot.BetterLokaBot;
import com.betterloka.bot.BotConfig;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

/**
 * The BetterLoka server: one jar for everything the mod and its Discord need, run in a folder that
 * holds its settings, keys, knowledge base and state. It is the Loka Assistant and the translator, the
 * Discord bot, and the leaderboards kept in the database.
 *
 * <pre>
 *   java -jar betterloka-server.jar            start answering (same as "serve")
 *   java -jar betterloka-server.jar build-kb   read Loka's website, forum and wiki, then write the knowledge base
 *   java -jar betterloka-server.jar crawl      only read Loka's pages into sources/
 *   java -jar betterloka-server.jar distill    only write the knowledge base from sources/ (uses Claude)
 *   java -jar betterloka-server.jar ask "..."  ask one question from the console
 *   java -jar betterloka-server.jar kb-info    how big the knowledge base is, and what a question costs
 *   java -jar betterloka-server.jar --check Hilo  the Discord bot's own switches (--check, --list, --test, --once,
 *                                                 --simulate, --simulate-ping), as its own jar took them
 * </pre>
 * Options: {@code --dir <folder>} (default: here), {@code --yes} (don't ask before spending),
 * {@code --demo} (serve canned answers without a key, for trying the screen).
 */
public final class AssistantServer {
    private AssistantServer() {
    }

    /** What the Discord bot's own jar took on its command line, before it moved in here. */
    private static final Set<String> BOT_SWITCHES =
            Set.of("--check", "--list", "--test", "--once", "--simulate", "--simulate-ping");

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(".");
        boolean yes = false;
        boolean demo = false;
        List<String> rest = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--dir" -> dir = Path.of(args[++i]);
                case "--yes", "-y" -> yes = true;
                case "--demo" -> demo = true;
                default -> rest.add(args[i]);
            }
        }
        String command = rest.isEmpty() ? "serve" : rest.get(0).toLowerCase(Locale.ROOT);
        Files.createDirectories(dir);
        ServerSettings settings;
        try {
            settings = ServerSettings.load(dir);
        } catch (ServerSettings.Unreadable e) {
            // Going on without them would look like everything had been switched off.
            Log.warn(e.getMessage());
            Log.warn("Nothing was started and the file was not changed. Correct it and start the server again.");
            System.exit(1);
            return;
        }
        if (List.of(args).stream().anyMatch(BOT_SWITCHES::contains)) {
            BetterLokaBot.run(args, settings.bot);
            return;
        }
        ServerConfig config = settings.assistant;
        seed(dir.resolve("kb"));

        switch (command) {
            case "serve" -> serve(dir, settings, demo);
            case "crawl" -> crawl(dir, config);
            case "distill" -> distill(dir, settings, yes);
            case "build-kb" -> {
                crawl(dir, config);
                distill(dir, settings, yes);
            }
            case "ask" -> ask(dir, settings, String.join(" ", rest.subList(1, rest.size())));
            case "kb-info" -> kbInfo(dir, config);
            default -> {
                System.out.println("""
                        BetterLoka server: Loka Assistant, the Discord bot and the leaderboards
                          java -jar betterloka-server.jar            start answering
                          java -jar betterloka-server.jar build-kb   read Loka's pages and write the knowledge base
                          java -jar betterloka-server.jar crawl      only read Loka's pages into sources/
                          java -jar betterloka-server.jar distill    only write the knowledge base from sources/
                          java -jar betterloka-server.jar ask "..."  ask one question from the console
                          java -jar betterloka-server.jar kb-info    knowledge base size and cost per question
                          java -jar betterloka-server.jar --check <town>, --list, --test, --simulate   the Discord bot's checks
                        Options: --dir <folder>, --yes, --demo""");
            }
        }
    }

    private static void serve(Path dir, ServerSettings settings, boolean demo) throws Exception {
        ServerConfig config = settings.assistant;
        Clock clock = Clock.systemDefaultZone();
        Path data = dir.resolve("data");
        String key = settings.claudeApiKey;
        Translator translator = null;
        Answerer answerer;
        if (demo) {
            Log.warn("DEMO MODE: answers are canned lines from the knowledge base, not Claude.");
            answerer = new DemoAnswerer();
        } else if (key != null) {
            answerer = new ClaudeAnswerer(ClaudeAnswerer.client(config, key, Duration.ofSeconds(90)), config);
            // A line of chat is waited on, so the translator gives up sooner than the assistant.
            translator = new ClaudeTranslator(ClaudeAnswerer.client(config, key, Duration.ofSeconds(25)), config);
        } else {
            Log.warn("No Claude API key: put it in \"" + ServerSettings.KEY + "\" in " + settings.file
                    + ". The server runs, but cannot answer.");
            answerer = null;
        }
        MojangCheck mojang = MojangCheck.mojang();
        if (config.skipMojangCheck) {
            Log.warn("skipMojangCheck is on: anyone can pose as any player. Use it only for testing.");
            mojang = MojangCheck.trusting();
        }
        KnowledgeBase knowledge = new KnowledgeBase(dir.resolve("kb"));
        Ledger ledger = new Ledger(data.resolve("ledger.json"), config, clock);
        Community community = new Community(data.resolve("community.json"),
                dir.resolve("kb").resolve(KnowledgeBase.COMMUNITY), clock);
        AssistantService service = new AssistantService(config, knowledge, answerer, ledger,
                new Sessions(Sessions.loadSecret(data.resolve("secret.key")), clock), mojang, community,
                new Discord(config.discordWebhookUrl), data.resolve("questions.jsonl"), clock);

        // The fallen-town bot runs in this same process, over one Discord connection, so a panel
        // that runs one program per server can host both.
        BotConfig botConfig = settings.bot;
        DiscordQuestions questions = null;
        if (!config.discordQuestions.channelId.isBlank()) {
            if (botConfig.botToken.isBlank()) {
                Log.warn("discordQuestions.channelId is set, but posting questions needs a bot: put its botToken in "
                        + botConfig.source());
            } else {
                questions = new DiscordQuestions(config, community, ledger, knowledge,
                        new DiscordRest(null, botConfig.botToken), data.resolve("discord-questions.json"));
            }
        }
        BetterLokaBot.Embedded bot = BetterLokaBot.startEmbedded(botConfig, questions == null ? null : questions::handle);
        if (questions != null) {
            questions.start();
            Log.info("Unanswered questions go to Discord channel " + config.discordQuestions.channelId
                    + (config.discordQuestions.answerRoleIds.isEmpty() && config.discordQuestions.approveRoleIds.isEmpty()
                    ? " (no roles set yet: only server administrators can answer)" : ""));
        }
        DuelStore.Connections database = database(settings);
        LeaderboardCollector leaderboards = leaderboards(database, clock);
        HttpApi api = new HttpApi(service, duelService(database, clock), new TranslationDesk(config, translator, ledger),
                leaderboards, config.trustForwardedFor);
        Log.info(translator == null ? "Translator: off (no Claude API key)"
                : "Translator: chat is translated with " + config.translateModel + " (effort " + config.translateEffort
                + ", thinking off), up to " + config.translationsPerDay + " new lines a player a day");
        int port = config.effectivePort();
        api.start(config.bind, port);
        KnowledgeBase.Snapshot kb = knowledge.current();
        Log.info(String.format(Locale.ROOT, "BetterLoka server %s is listening on port %d (assistant: model %s, effort %s)",
                String.valueOf(AssistantServer.class.getPackage().getImplementationVersion()), port, config.model, config.effort));
        summary(settings, demo, bot, questions != null, database, port);
        Log.info(String.format(Locale.ROOT, "Budget: $%.2f of $%.2f spent this month; today may spend up to $%.2f",
                ledger.monthUsd(), config.monthlyBudgetUsd, ledger.allowedToday()));
        if (kb.files() == 0) {
            Log.warn("The knowledge base is empty: run build-kb, or put .md files in " + knowledge.dir().toAbsolutePath());
        }
        Log.info("Type \"status\" for spending, \"simulate\" for a test fallen-town alert, \"stop\" to stop.");

        CountDownLatch stopped = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(api::stop));
        Thread console = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    switch (line.strip().toLowerCase(Locale.ROOT)) {
                        case "stop", "end", "exit", "quit" -> {
                            stopped.countDown();
                            return;
                        }
                        case "status" -> {
                            Log.info(String.format(Locale.ROOT,
                                "Spent $%.4f today (may spend $%.2f), $%.2f this month of $%.2f; %d questions so far; knowledge base %d tokens",
                                ledger.dayUsd(), ledger.allowedToday(), ledger.monthUsd(), config.monthlyBudgetUsd,
                                ledger.totalQuestions(), knowledge.current().estimatedTokens()));
                            Log.info(leaderboards == null ? "Leaderboards: off (no database)" : leaderboards.describe());
                        }
                        case "simulate", "symulacja" -> bot.simulate(false);
                        case "simulate ping", "symulacja ping" -> bot.simulate(true);
                        case "" -> {
                        }
                        default -> Log.info("Commands: status, simulate (a test fallen-town alert), simulate ping (with the role), stop");
                    }
                }
            } catch (IOException ignored) {
                // No console (a service): keep running until the process is stopped.
            }
        }, "assistant-console");
        console.setDaemon(true);
        console.start();
        stopped.await();
        if (questions != null) {
            questions.stop();
        }
        bot.stop();
        if (leaderboards != null) {
            leaderboards.stop();
        }
        api.stop();
        Log.info("Stopped.");
        System.exit(0);
    }

    private static void crawl(Path dir, ServerConfig config) throws IOException, InterruptedException {
        Log.info("Reading Loka's pages into " + dir.resolve("sources").toAbsolutePath()
                + " (a few hundred pages, about one a second)");
        new Crawler(config.crawl, dir.resolve("sources")).run();
    }

    private static void distill(Path dir, ServerSettings settings, boolean yes) throws IOException {
        ServerConfig config = settings.assistant;
        List<String> chunks = Distiller.chunks(Distiller.ordered(Crawler.readAll(dir.resolve("sources"))),
                Math.max(8_000, config.distill.chunkTokens));
        if (chunks.isEmpty()) {
            Log.warn("Nothing in sources/ yet: run crawl first.");
            return;
        }
        double estimate = Distiller.estimate(chunks, config.distill.model, config);
        Log.info(String.format(Locale.ROOT, "%d chunks of sources; with %s this costs roughly $%.0f-%.0f (parts already done are free)",
                chunks.size(), config.distill.model, Math.floor(estimate * 0.6), Math.ceil(estimate * 1.3)));
        String key = settings.claudeApiKey;
        if (key == null) {
            Log.warn("Writing the knowledge base needs a Claude API key: put it in \"" + ServerSettings.KEY + "\" in "
                    + settings.file + ".");
            return;
        }
        if (!yes && !confirm()) {
            Log.info("Stopped; nothing was spent. Run again with --yes to skip this question.");
            return;
        }
        AnthropicClient client = ClaudeAnswerer.client(config, key, Duration.ofMinutes(15));
        Distiller distiller = new Distiller(config, client, dir.resolve("sources"), dir.resolve("kb").resolve("generated"),
                dir.resolve("data").resolve("distill"));
        distiller.run(chunks);
        new Ledger(dir.resolve("data").resolve("ledger.json"), config, Clock.systemDefaultZone()).spend(distiller.spent());
    }

    private static void ask(Path dir, ServerSettings settings, String question) throws Exception {
        ServerConfig config = settings.assistant;
        String key = settings.claudeApiKey;
        if (key == null || question.isBlank()) {
            Log.warn(key == null ? "No Claude API key." : "Usage: ask \"your question\"");
            return;
        }
        KnowledgeBase knowledge = new KnowledgeBase(dir.resolve("kb"));
        ClaudeAnswerer answerer = new ClaudeAnswerer(ClaudeAnswerer.client(config, key, Duration.ofSeconds(90)), config);
        Answerer.Reply reply = answerer.answer(new Answerer.Question(knowledge.current().text(), List.of(), question,
                "pl_pl", "console"));
        System.out.println();
        System.out.println(reply.text());
        System.out.println();
        System.out.printf(Locale.ROOT, "[%s, %s, $%.4f: %d in, %d cached read, %d cache write, %d out]%n",
                reply.status().name().toLowerCase(Locale.ROOT), reply.model(), reply.costUsd(), reply.usage().input(),
                reply.usage().cacheRead(), reply.usage().cacheWrite5m() + reply.usage().cacheWrite1h(), reply.usage().output());
        new Ledger(dir.resolve("data").resolve("ledger.json"), config, Clock.systemDefaultZone()).spend(reply.costUsd());
    }

    private static void kbInfo(Path dir, ServerConfig config) {
        KnowledgeBase.Snapshot kb = new KnowledgeBase(dir.resolve("kb")).current();
        long prompt = kb.estimatedTokens() + 700;
        Pricing.Usage warm = new Pricing.Usage(150, 500, prompt, 0, 0);
        Pricing.Usage cold = new Pricing.Usage(150, 500, 0, prompt, 0);
        System.out.printf(Locale.ROOT, "Knowledge base: %d files, about %d tokens%n", kb.files(), kb.estimatedTokens());
        System.out.printf(Locale.ROOT, "With %s, a question costs about $%.4f when the knowledge base is cached "
                        + "(another question within %s) and $%.4f when it is not.%n", config.model,
                Pricing.cost(config.model, warm, config.prices), config.cacheTtl,
                Pricing.cost(config.model, cold, config.prices));
        System.out.printf(Locale.ROOT, "$%.0f a month is about %d to %d questions.%n", config.monthlyBudgetUsd,
                (long) (config.monthlyBudgetUsd / Pricing.cost(config.model, cold, config.prices)),
                (long) (config.monthlyBudgetUsd / Pricing.cost(config.model, warm, config.prices)));
    }

    /** Where the mod looks for this server: {@code AssistantClient.SERVER}. */
    static final String MOD_ADDRESS = "ent-8.icehost.pl:40076";

    /** What of the server is on, and what each part that is off is waiting for, in one place. */
    private static void summary(ServerSettings settings, boolean demo, BetterLokaBot.Embedded bot, boolean questions,
                                DuelStore.Connections database, int port) {
        Log.info("What is on, from " + settings.file + ":");
        Log.info("  Loka Assistant, translator: " + (settings.claudeApiKey != null ? "ON" : demo ? "DEMO"
                : "OFF - fill in \"" + ServerSettings.KEY + "\""));
        Log.info("  Fallen-town alerts:         " + (bot.watching() ? "ON"
                : "OFF - fill in \"" + ServerSettings.BOT + "\": webhookUrl, or botToken and channelId"));
        Log.info("  Questions on Discord:       " + (questions ? "ON"
                : "OFF - needs \"" + ServerSettings.BOT + "\" botToken and \"" + ServerSettings.ASSISTANT
                + "\" discordQuestions channelId"));
        if (database == null) {
            Log.info("  Leaderboards, in database:  OFF - fill in \"" + ServerSettings.DATABASE + "\": "
                    + String.join(", ", settings.database.missing()));
        } else {
            try (java.sql.Connection answered = database.open()) {
                Log.info("  Leaderboards, in database:  ON - " + database);
            } catch (java.sql.SQLException e) {
                Log.warn("  Leaderboards, in database:  NOT WORKING - " + database + " says: " + e.getMessage()
                        + ". Check \"" + ServerSettings.DATABASE + "\"; it is tried again every minute");
            }
        }
        if (MOD_ADDRESS.endsWith(":" + port)) {
            Log.info("  Port:                       " + port + ", the one the mod connects to (" + MOD_ADDRESS + ")");
        } else {
            Log.warn("  Port:                       " + port + ", but the mod connects to " + MOD_ADDRESS
                    + ": players' mods do not reach a server on another port or address");
        }
    }

    /** The way to the database in the settings, or {@code null} while they name none. */
    private static DuelStore.Connections database(ServerSettings settings) {
        return settings.database.configured() ? DuelDatabase.connections(settings.database) : null;
    }

    /**
     * The leaderboards, kept in the database by one thread of their own; it makes their tables and,
     * if the database does not answer, tries again by itself.
     */
    private static LeaderboardCollector leaderboards(DuelStore.Connections database, Clock clock) {
        if (database == null) {
            return null;
        }
        HttpTransport transport = new HttpTransport();
        LokaApi loka = new LokaApi(transport);
        LeaderboardStore store = new LeaderboardStore(database);
        LeaderboardCollector collector = new LeaderboardCollector(store,
                LeaderboardCollector.live(loka, new EldritchApi(transport)), clock, 1000);
        collector.withRanked(new RankedCollector(store, RankedCollector.live(loka), clock, 1000));
        Log.info("Leaderboards: going into " + database);
        collector.start();
        return collector;
    }

    /**
     * The duel statistics. The table is made on the first start; a database that does not answer
     * leaves the rest of the server running.
     */
    private static DuelService duelService(DuelStore.Connections database, Clock clock) {
        if (database == null) {
            return new DuelService(null, clock);
        }
        DuelStore store = new DuelStore(database);
        try {
            store.createTables();
            Log.info("Duel statistics: kept in " + database);
        } catch (java.sql.SQLException e) {
            Log.warn("Duel statistics: the database at " + database + " did not answer (" + e.getMessage()
                    + "). Check \"" + ServerSettings.DATABASE + "\" in " + ServerSettings.FILE + "; duels reported meanwhile are refused.");
        }
        return new DuelService(store, clock);
    }

    /** First start: a short page about BetterLoka and its waypoints, so the assistant knows something. */
    private static void seed(Path kb) throws IOException {
        Path file = kb.resolve("betterloka.md");
        if (Files.exists(kb)) {
            return;
        }
        Files.createDirectories(kb);
        try (InputStream in = AssistantServer.class.getResourceAsStream("/seed/betterloka.md")) {
            if (in != null) {
                Files.write(file, in.readAllBytes());
            }
        }
    }

    private static boolean confirm() {
        if (System.console() == null) {
            // No one to ask (a panel or a service): spending needs --yes.
            return false;
        }
        System.out.print("Go ahead? Type yes: ");
        System.out.flush();
        String answer = System.console().readLine();
        return answer != null && answer.strip().equalsIgnoreCase("yes");
    }
}
