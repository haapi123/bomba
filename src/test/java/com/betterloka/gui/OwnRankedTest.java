package com.betterloka.gui;

import com.betterloka.api.ArenaApi;
import com.betterloka.api.model.LokaPlayer;
import com.betterloka.duel.Duelists;
import com.betterloka.stats.ArenaService;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The player's own ranked card when the ladder's page answers only a browser: read from their record on Loka. */
class OwnRankedTest {
    private static List<ArenaService.Standing> of(String stats) {
        LokaPlayer me = LokaPlayer.fromJson(JsonParser.parseString("{\"id\":\"1\",\"name\":\"haapi\","
                + "\"uuid\":\"18543e78-af6b-4ff6-98d5-812e2c6b7257\",\"rankedStats\":" + stats + "}").getAsJsonObject());
        return PlayerFinderScreen.fromOwnRecord(new Duelists.Duelist(me.name(), me.uuid(), me, List.of(), List.of()));
    }

    @Test
    void everyLadderPlayedHasACardAndNoPlace() {
        List<ArenaService.Standing> cards = of("{\"pot\":{\"rank\":\"Diamond II\",\"wins\":515,\"losses\":395,\"streak\":3},"
                + "\"barebones\":{\"rank\":\"Iron I\",\"wins\":0,\"losses\":0,\"streak\":0}}");
        assertEquals(1, cards.size());
        assertEquals(ArenaApi.Ladder.POTION, cards.get(0).ladder());
        assertEquals("Diamond II", cards.get(0).current().rank().label());
        assertEquals(515, cards.get(0).current().wins());
        assertEquals(395, cards.get(0).current().losses());
        assertEquals(0, cards.get(0).current().position());
    }

    @Test
    void aPlayerWithNoRecordHasNone() {
        assertTrue(of("null").isEmpty());
        assertTrue(PlayerFinderScreen.fromOwnRecord(new Duelists.Duelist("x", null, null, List.of(), List.of())).isEmpty());
    }
}
