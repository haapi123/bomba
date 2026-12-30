package com.betterloka.stats;

import com.betterloka.api.EldritchApi.Charges;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MonthChargesTest {
    private static final String ANNA = "00000000000000010000000000000001";
    private static final String BEN = "00000000000000010000000000000002";
    private static final String CARL = "00000000000000010000000000000003";

    @Test
    void chargesAddUpOverTheMonthsFights() {
        List<MonthCharges.Taken> top = MonthCharges.top(List.of(
                List.of(new Charges(ANNA, "Anna", 2), new Charges(BEN, "Ben", 5), new Charges(CARL, "Carl", 0)),
                List.of(new Charges(ANNA, "Anna", 3)),
                List.of(new Charges(CARL, "Carl", 0))), 20);
        assertEquals(List.of("Ben", "Anna"), top.stream().map(MonthCharges.Taken::name).toList(),
                "as many in fewer fights comes first, and nobody is listed for none");
        assertEquals(5, top.get(1).charges());
        assertEquals(2, top.get(1).fights());
        assertEquals(new UUID(1, 1), top.get(1).uuid());
    }
}
