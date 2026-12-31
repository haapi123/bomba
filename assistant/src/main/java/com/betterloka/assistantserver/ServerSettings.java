package com.betterloka.assistantserver;

import com.betterloka.bot.BetterLokaBot;
import com.betterloka.bot.BotConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@code betterloka-server.json}: every setting of the server in one file, written on the first start.
 *
 * <p>Up to 0.68 there were four: {@code assistant.json} and {@code api-key.txt} from the assistant's
 * jar, {@code betterloka-bot.json} from the bot's, and {@code database.json}. Whatever they hold is
 * taken over into the part of this file it belongs to, as long as that part has not been filled in;
 * the old files themselves are left as they were.
 */
final class ServerSettings {
    static final String FILE = "betterloka-server.json";

    /** The file's parts. */
    static final String DATABASE = "leaderboardDatabase";
    static final String KEY = "claudeApiKey";
    static final String ASSISTANT = "assistant";
    static final String BOT = "discordBot";

    /** What each part was before 0.69. */
    static final String OLD_DATABASE = "database.json";
    static final String OLD_KEY = "api-key.txt";
    static final String OLD_ASSISTANT = "assistant.json";
    static final String OLD_BOT = BetterLokaBot.CONFIG_NAME;

    private static final List<String> HELP = List.of(
            "leaderboardDatabase: baza MySQL/MariaDB z panelu (Bazy danych). Wpisz host, name, user i password albo wklej cały „JDBC Connection String” w jdbcUrl. Tabele tworzą się same.",
            "claudeApiKey: klucz z platform.claude.com. Bez niego Loka Assistant w modzie nie odpowiada.",
            "discordBot: botToken oraz webhookUrl (albo channelId) i roleId bota od upadłych townów.",
            "assistant: ustawienia asystenta; discordQuestions to kanał z pytaniami na Discordzie.",
            "Po zmianach zapisz plik i uruchom serwer ponownie. Nikomu nie wysyłaj tego pliku: są w nim hasła.");

    final Path file;
    final DuelDatabase.Settings database;
    /** The Claude API key, or {@code null}. */
    final String claudeApiKey;
    final ServerConfig assistant;
    final BotConfig bot;

    private ServerSettings(Path file, DuelDatabase.Settings database, String claudeApiKey, ServerConfig assistant,
                           BotConfig bot) {
        this.file = file;
        this.database = database;
        this.claudeApiKey = claudeApiKey;
        this.assistant = assistant;
        this.bot = bot;
    }

    /** The file is there but cannot be used; the message says where, and never what was in it. */
    static final class Unreadable extends Exception {
        Unreadable(String message) {
            super(message);
        }
    }

    static ServerSettings load(Path dir) throws Unreadable {
        return load(dir, System.getenv());
    }

    /**
     * Reads the file, writing it first if there is none, taking over what the older files hold and
     * adding whatever settings are new since it was written. What the owner typed is never changed.
     */
    static ServerSettings load(Path dir, Map<String, String> environment) throws Unreadable {
        dir = dir.toAbsolutePath().normalize();
        Path file = dir.resolve(FILE);
        boolean existed = Files.exists(file);
        JsonObject json = existed ? read(file) : new JsonObject();
        JsonObject before = json.deepCopy();

        JsonObject defaults = defaults();
        for (String key : json.keySet()) {
            if (!defaults.has(key)) {
                Log.warn(FILE + " has a setting this server does not know, and it was ignored: " + key);
            }
        }
        for (String section : List.of(DATABASE, ASSISTANT, BOT)) {
            if (json.has(section) && !json.get(section).isJsonNull() && !json.get(section).isJsonObject()) {
                throw new Unreadable("\"" + section + "\" in " + file + " has to be in curly brackets: { ... }");
            }
        }
        json = completed(json, defaults);
        takeOver(dir, json, defaults);
        if (!existed || !json.equals(before)) {
            Json.write(file, json);
            Log.info((existed ? "Added what was missing to " : "Wrote the settings to ") + file);
        }

        DuelDatabase.Settings database = part(json, DATABASE, DuelDatabase.Settings.class, file);
        warnUnknown(json, defaults, DATABASE);
        ServerConfig assistant = part(json, ASSISTANT, ServerConfig.class, file).complete();
        warnUnknown(json, defaults, ASSISTANT);
        BotConfig bot;
        try {
            bot = BotConfig.from(json.getAsJsonObject(BOT), "\"" + BOT + "\" in " + FILE);
        } catch (RuntimeException e) {
            throw new Unreadable(wrongValue(json, BOT, BotConfig.class, file));
        }
        warnUnknown(json, defaults, BOT);
        BetterLokaBot.keepStateIn(bot, dir);

        String key = environment.get("ANTHROPIC_API_KEY");
        if (key == null || key.isBlank()) {
            key = json.get(KEY).isJsonPrimitive() ? json.get(KEY).getAsString() : "";
        }
        key = key.strip();
        return new ServerSettings(file, database, key.isEmpty() ? null : key, assistant, bot);
    }

    private static JsonObject defaults() {
        JsonObject all = new JsonObject();
        JsonArray help = new JsonArray();
        HELP.forEach(help::add);
        all.add("_help", help);
        all.add(DATABASE, Json.PRETTY.toJsonTree(new DuelDatabase.Settings()));
        all.addProperty(KEY, "");
        all.add(BOT, Json.PRETTY.toJsonTree(new BotConfig()));
        all.add(ASSISTANT, Json.PRETTY.toJsonTree(new ServerConfig()));
        return all;
    }

    /** {@code json} with what it lacks, or has as {@code null}, from {@code defaults}, in their order. */
    private static JsonObject completed(JsonObject json, JsonObject defaults) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : defaults.entrySet()) {
            JsonElement mine = json.get(entry.getKey());
            JsonElement theirs = entry.getValue();
            if (mine == null || mine.isJsonNull()) {
                out.add(entry.getKey(), theirs.deepCopy());
            } else if (mine.isJsonObject() && theirs.isJsonObject()) {
                out.add(entry.getKey(), completed(mine.getAsJsonObject(), theirs.getAsJsonObject()));
            } else {
                out.add(entry.getKey(), mine);
            }
        }
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            if (!out.has(entry.getKey())) {
                out.add(entry.getKey(), entry.getValue());
            }
        }
        return out;
    }

    // --- the files from before 0.69 ---

    private static void takeOver(Path dir, JsonObject json, JsonObject defaults) {
        List<String> taken = new ArrayList<>();
        List<String> idle = new ArrayList<>();
        for (String[] pair : new String[][] {{DATABASE, OLD_DATABASE}, {BOT, OLD_BOT}, {ASSISTANT, OLD_ASSISTANT}}) {
            Path old = dir.resolve(pair[1]);
            if (!Files.isRegularFile(old)) {
                continue;
            }
            JsonObject section;
            try {
                section = completed(read(old), defaults.getAsJsonObject(pair[0]));
            } catch (Unreadable e) {
                if (json.get(pair[0]).equals(defaults.get(pair[0]))) {
                    Log.warn("Did not take the settings over: " + e.getMessage());
                }
                continue;
            }
            if (section.equals(defaults.get(pair[0]))) {
                continue;
            }
            if (json.get(pair[0]).equals(defaults.get(pair[0]))) {
                json.add(pair[0], section);
                taken.add(pair[1] + " -> \"" + pair[0] + "\"");
            } else if (!json.get(pair[0]).equals(section)) {
                idle.add(pair[1]);
            }
        }
        String key = oldKey(dir.resolve(OLD_KEY));
        if (key != null) {
            JsonElement mine = json.get(KEY);
            if (mine.equals(defaults.get(KEY))) {
                json.addProperty(KEY, key);
                taken.add(OLD_KEY + " -> \"" + KEY + "\"");
            } else if (!mine.isJsonPrimitive() || !mine.getAsString().strip().equals(key)) {
                idle.add(OLD_KEY);
            }
        }
        if (!taken.isEmpty()) {
            Log.info("Took your old settings over into " + FILE + ": " + String.join(", ", taken)
                    + ". From now on only " + FILE + " counts; the old files are left as a copy.");
        }
        if (!idle.isEmpty()) {
            Log.info("Not read any more, " + FILE + " counts instead: " + String.join(", ", idle));
        }
    }

    /** The first line of {@code api-key.txt}, or {@code null}. */
    private static String oldKey(Path file) {
        try {
            return !Files.isRegularFile(file) ? null : Files.readString(file, StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(line -> !line.isEmpty()).findFirst().orElse(null);
        } catch (IOException e) {
            Log.warn("Could not read " + file + ": " + e.getClass().getSimpleName());
            return null;
        }
    }

    // --- reading ---

    private static JsonObject read(Path file) throws Unreadable {
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new Unreadable("Could not read " + file + " (" + e.getClass().getSimpleName() + ")");
        }
        // Windows' Notepad may put a byte order mark in front.
        text = text.startsWith("\uFEFF") ? text.substring(1) : text;
        if (text.isBlank()) {
            return new JsonObject();
        }
        JsonElement json;
        try {
            json = JsonParser.parseString(text);
        } catch (JsonParseException e) {
            throw new Unreadable(file + " has a typo" + where(e)
                    + ": look for a missing comma or quotation mark there or just before");
        }
        if (!json.isJsonObject()) {
            throw new Unreadable(file + " has to be in curly brackets: { ... }");
        }
        return json.getAsJsonObject();
    }

    /** "at line 5 column 3" out of Gson's message; the rest of it may quote the file. */
    private static String where(Throwable e) {
        var found = java.util.regex.Pattern.compile("at line \\d+ column \\d+").matcher(String.valueOf(e.getMessage()));
        return found.find() ? " " + found.group() : "";
    }

    private static <T> T part(JsonObject json, String section, Class<T> type, Path file) throws Unreadable {
        try {
            return Json.PRETTY.fromJson(json.get(section), type);
        } catch (RuntimeException e) {
            throw new Unreadable(wrongValue(json, section, type, file));
        }
    }

    /** A number that is not one, a list that is a word: says which setting, not what is in it. */
    private static String wrongValue(JsonObject json, String section, Class<?> type, Path file) {
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject(section).entrySet()) {
            JsonObject alone = new JsonObject();
            alone.add(entry.getKey(), entry.getValue());
            try {
                Json.PRETTY.fromJson(alone, type);
            } catch (RuntimeException e) {
                wrong.add(entry.getKey());
            }
        }
        return "\"" + section + "\" in " + file + " has a value of the wrong kind in: "
                + String.join(", ", wrong) + ". Numbers go without quotation marks, lists in [ ], true or false as they are";
    }

    private static void warnUnknown(JsonObject json, JsonObject defaults, String section) {
        List<String> unknown = new ArrayList<>(json.getAsJsonObject(section).keySet());
        unknown.removeAll(defaults.getAsJsonObject(section).keySet());
        if (!unknown.isEmpty()) {
            Log.warn("\"" + section + "\" in " + FILE + " has setting(s) this server does not know, and they were ignored: "
                    + String.join(", ", unknown));
        }
    }
}
