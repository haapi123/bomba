package com.betterloka.assistantserver;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One file for the whole server, and the four from before it. */
class ServerSettingsTest {
    @TempDir
    Path dir;

    private ServerSettings load() throws Exception {
        return ServerSettings.load(dir, Map.of());
    }

    private void write(String name, String text) throws IOException {
        Files.writeString(dir.resolve(name), text);
    }

    private String file() throws IOException {
        return Files.readString(dir.resolve(ServerSettings.FILE));
    }

    private JsonObject json() throws IOException {
        return JsonParser.parseString(file()).getAsJsonObject();
    }

    @Test
    void theFirstStartWritesOneFileToFillInTheDatabaseFirst() throws Exception {
        ServerSettings settings = load();
        assertFalse(settings.database.configured());
        assertNull(settings.claudeApiKey);
        assertEquals(8787, settings.assistant.port);
        assertEquals(List.of("_help", "leaderboardDatabase", "claudeApiKey", "discordBot", "assistant"),
                List.copyOf(json().keySet()));
        assertEquals(List.of("host", "port", "name", "user", "password", "jdbcUrl"),
                List.copyOf(json().getAsJsonObject("leaderboardDatabase").keySet()));
        try (var files = Files.list(dir)) {
            assertEquals(List.of(ServerSettings.FILE), files.map(at -> at.getFileName().toString()).toList(),
                    "and nothing else to look for");
        }
        String written = file();
        load();
        assertEquals(written, file(), "a second start changes nothing");
    }

    @Test
    void whatTheTwoOldJarsLeftIsTakenOverAndTheirFilesAreLeftAlone() throws Exception {
        String assistant = "{\"admins\": [\"Steve\"], \"model\": \"claude-sonnet-5-5\", \"discordQuestions\": {\"channelId\": \"55\"}}";
        String bot = "{\"botToken\": \"tok\", \"channelId\": \"20\", \"alsoPostTo\": [{\"channelId\": \"21\", \"roleId\": \"3\"}]}";
        String database = "{\"host\": \"db.example.net:3307\", \"name\": \"s1_x\", \"user\": \"u1\", \"password\": \"p@ss\"}";
        write("assistant.json", assistant);
        write("betterloka-bot.json", bot);
        write("database.json", database);
        write("api-key.txt", "\n sk-ant-test \n");

        ServerSettings settings = load();
        assertEquals(List.of("Steve"), settings.assistant.admins);
        assertEquals("claude-sonnet-5-5", settings.assistant.model);
        assertEquals("55", settings.assistant.discordQuestions.channelId);
        assertEquals("en", settings.assistant.discordQuestions.language, "a setting the old file lacked has its default");
        assertEquals("tok", settings.bot.botToken);
        assertEquals("3", settings.bot.alsoPostTo.get(0).roleId);
        assertEquals(dir.resolve("betterloka-bot-state.json").toString(), settings.bot.stateFile);
        assertTrue(settings.database.url().startsWith("jdbc:mariadb://db.example.net:3307/s1_x?"));
        assertEquals("p@ss", settings.database.password);
        assertEquals("sk-ant-test", settings.claudeApiKey);

        assertEquals(assistant, Files.readString(dir.resolve("assistant.json")));
        assertEquals(bot, Files.readString(dir.resolve("betterloka-bot.json")));
        assertEquals(database, Files.readString(dir.resolve("database.json")));
        assertEquals("betterloka-bot-state.json", json().getAsJsonObject("discordBot").get("stateFile").getAsString(),
                "the file keeps the name, not this machine's folder");

        // From now on this file counts, whatever the old ones say.
        write(ServerSettings.FILE, file().replace("\"tok\"", "\"newer\"").replace("sk-ant-test", "sk-ant-newer"));
        settings = load();
        assertEquals("newer", settings.bot.botToken);
        assertEquals("sk-ant-newer", settings.claudeApiKey);
    }

    /** The jar started in an empty folder first, the old files uploaded after. */
    @Test
    void oldFilesThatTurnUpLaterFillOnlyWhatIsStillEmpty() throws Exception {
        load();
        write(ServerSettings.FILE, file().replace("\"claudeApiKey\": \"\"", "\"claudeApiKey\": \"mine\""));
        write("api-key.txt", "old");
        write("betterloka-bot.json", "{\"webhookUrl\": \"https://discord.com/api/webhooks/1/abc\"}");
        write("assistant.json", "{\"admins\": [\"Steve\"],, }");
        ServerSettings settings = load();
        assertEquals("mine", settings.claudeApiKey);
        assertTrue(settings.bot.usesWebhook());
        assertEquals(List.of(), settings.assistant.admins, "an old file with a typo is passed over, not fatal");
        write("assistant.json", "{\"admins\": [\"Steve\"]}");
        assertEquals(List.of("Steve"), load().assistant.admins, "and taken once it is mended");
    }

    @Test
    void aTypoIsPointedAtAndTheFileIsNotTouched() throws Exception {
        String typo = "{\n  \"leaderboardDatabase\": {\n    \"host\": \"db\"\n    \"password\": \"hunter2\"\n  }\n}";
        write(ServerSettings.FILE, typo);
        ServerSettings.Unreadable error = assertThrows(ServerSettings.Unreadable.class, this::load);
        assertTrue(error.getMessage().contains("line 4"), error.getMessage());
        assertFalse(error.getMessage().contains("hunter2"), "never what is in it");
        assertEquals(typo, file());

        write(ServerSettings.FILE, "{\"assistant\": {\"questionsPerDay\": \"secret-word\"}}");
        error = assertThrows(ServerSettings.Unreadable.class, this::load);
        assertTrue(error.getMessage().contains("questionsPerDay"), error.getMessage());
        assertFalse(error.getMessage().contains("secret-word"), error.getMessage());
        write(ServerSettings.FILE, "{\"discordBot\": \"tok\"}");
        assertTrue(assertThrows(ServerSettings.Unreadable.class, this::load).getMessage().contains("discordBot"));
    }

    @Test
    void whatIsMissingIsAddedAndWhatIsTypedStays() throws Exception {
        write(ServerSettings.FILE, "\uFEFF{\"leaderboardDatabase\": {\"jdbcUrl\": \"jdbc:mysql://u:p%w@h:33/n\", \"host\": null},"
                + " \"discordBot\": {\"channelId\": 1234567890123456789}, \"mine\": 1}");
        ServerSettings settings = load();
        assertTrue(settings.database.configured());
        assertEquals("1234567890123456789", settings.bot.channelId, "an id without quotation marks keeps every digit");
        assertTrue(file().contains("1234567890123456789") && file().contains("jdbc:mysql://u:p%w@h:33/n"));
        assertTrue(json().has("mine") && json().getAsJsonObject("assistant").has("questionsPerDay"));
    }

    @Test
    void theEnvironmentsKeyWinsAndIsNotWrittenDown() throws Exception {
        assertEquals("sk-env", ServerSettings.load(dir, Map.of("ANTHROPIC_API_KEY", "sk-env")).claudeApiKey);
        assertFalse(file().contains("sk-env"));
    }

    /** The server warns about any port but the mod's; this keeps the two in step. */
    @Test
    void theModsAddressIsTheOneTheModHas() throws Exception {
        String mod = Files.readString(Path.of("../src/main/java/com/betterloka/assistant/AssistantClient.java"));
        assertTrue(mod.contains("SERVER = \"http://" + AssistantServer.MOD_ADDRESS + "\""));
    }
}
