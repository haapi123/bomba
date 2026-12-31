package com.betterloka.nametags;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Reading a K/D for a name tag out of EldritchBot's small record. */
class KdServiceTest {
    @Test
    void dividesKillsByDeaths() {
        assertEquals(3.64, KdService.ratio("{\"name\":\"haapi\",\"kills\":815,\"deaths\":224}"), 0.01);
        assertEquals(7.0, KdService.ratio("{\"kills\":7,\"deaths\":0}"));
    }

    @Test
    void aNameItDoesNotKnowHasNone() {
        assertNull(KdService.ratio("{}"));
        assertNull(KdService.ratio("[]"));
        assertNull(KdService.ratio("<html>"));
        assertNull(KdService.ratio("{\"kills\":0,\"deaths\":0}"));
    }
}
