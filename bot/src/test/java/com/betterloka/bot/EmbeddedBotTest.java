package com.betterloka.bot;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** The bot as the server starts it: never fatal, its state in the server's folder. */
class EmbeddedBotTest {
    @Test
    void withNothingFilledInTheWatchStaysOffWithoutStoppingAnything(@TempDir Path dir) {
        BotConfig config = BotConfig.from(JsonParser.parseString("{\"roleId\": \"7\"}").getAsJsonObject(), "the server's file");
        assertEquals("the server's file", config.source());
        assertEquals("7", config.roleId);
        BetterLokaBot.keepStateIn(config, dir);
        assertEquals(dir.resolve("betterloka-bot-state.json").toString(), config.stateFile,
                "the state file lives in the server's folder, wherever the process was started");

        BetterLokaBot.Embedded bot = BetterLokaBot.startEmbedded(config, interaction -> false);
        try {
            assertFalse(bot.watching(), "nowhere to post: the watch is off, and the process carries on");
            assertFalse(bot.connected(), "no bot token: no gateway");
        } finally {
            bot.stop();
        }
    }
}
