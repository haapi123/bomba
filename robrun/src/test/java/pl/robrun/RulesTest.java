package pl.robrun;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RulesTest {
    @Test void notorietyStartsByCrewSizeAndPaysLikeRobRun() {
        assertEquals(4, Rules.startNotoriety(1));
        assertEquals(2, Rules.startNotoriety(2));
        assertEquals(1, Rules.startNotoriety(3));
        assertEquals(135_000, Rules.withBonus(100_000, Rules.saleBonus(4)));
        assertEquals(150_000, Rules.withBonus(100_000, Rules.saleBonus(5)));
        for (int i = 1; i <= 5; i++) assertEquals(i, Rules.notoriety(Rules.heatFor(i)));
    }

    @Test void federalRaidTurnsWealthIntoYears() {
        assertEquals(1, Rules.jailYears(0));
        assertEquals(1, Rules.jailYears(500_000));
        assertEquals(5, Rules.jailYears(2_500_000));
        assertEquals(40, Rules.jailYears(20_000_000));
        assertEquals(40, Rules.jailYears(900_000_000));
    }

    @Test void decodersMatchTheRaidCalculator() {
        int house = Rules.defence(15, java.util.Collections.nCopies(27, 5));
        assertEquals(150, house);
        assertEquals(50, Rules.decodersNeeded(house, 3));
        assertEquals(30, Rules.decodersNeeded(house, 5));
        assertEquals(2, Rules.decodersNeeded(5, 3));
    }

    @Test void rouletteHasTheEuropeanHouseEdge() {
        for (String bet : List.of("n0", "n17", "red", "black", "even", "odd", "low", "high", "d1", "d2", "d3", "c1", "c2", "c3")) {
            int back = 0;
            for (int n = 0; n <= 36; n++) back += Rules.rouletteReturn(bet, n);
            assertEquals(36, back, bet);
        }
    }

    @Test void everyRoomInEveryBuildingCanBeReached() {
        Plans.ALL.forEach((name, plan) -> {
            assertTrue(plan.width() <= 26 && plan.depth() <= 24, name);
            Set<Integer> seen = new HashSet<>();
            ArrayDeque<int[]> queue = new ArrayDeque<>();
            for (int x = 0; x < plan.width(); x++) {
                char c = plan.at(x, plan.depth() - 1);
                if (c == 'D' || c == 'L') queue.add(new int[]{x, plan.depth() - 1});
            }
            assertFalse(queue.isEmpty(), name + ": brak wejścia");
            while (!queue.isEmpty()) {
                int[] p = queue.poll();
                if (!seen.add(p[0] + p[1] * 100)) continue;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = p[0] + d[0], z = p[1] + d[1];
                    char c = plan.at(x, z);
                    if (".D".indexOf(c) >= 0 || Plans.DOORS.indexOf(c) >= 0) queue.add(new int[]{x, z});
                }
            }
            for (int z = 0; z < plan.depth(); z++)
                for (int x = 0; x < plan.width(); x++) {
                    char c = plan.at(x, z);
                    if (c == '.' || Plans.DOORS.indexOf(c) >= 0)
                        assertTrue(seen.contains(x + z * 100), name + ": nieosiągalne " + c + " @" + x + "," + z);
                    if (Plans.PROPS.indexOf(c) >= 0)
                        assertTrue(seen.contains(x + 1 + z * 100) || seen.contains(x - 1 + z * 100)
                                || seen.contains(x + (z + 1) * 100) || seen.contains(x + (z - 1) * 100),
                                name + ": nie dosięgniesz " + c + " @" + x + "," + z);
                }
        });
    }

    private static Set<Character> reachWithout(Plans.Plan plan, String closed) {
        Set<Integer> seen = new HashSet<>();
        Set<Character> props = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < plan.width(); x++) if (plan.at(x, plan.depth() - 1) == 'D') queue.add(new int[]{x, plan.depth() - 1});
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            if (!seen.add(p[0] + p[1] * 100)) continue;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                char c = plan.at(p[0] + d[0], p[1] + d[1]);
                props.add(c);
                if (".D".indexOf(c) >= 0 || Plans.DOORS.indexOf(c) >= 0 && closed.indexOf(c) < 0) queue.add(new int[]{p[0] + d[0], p[1] + d[1]});
            }
        }
        return props;
    }

    @Test void vaultsCannotBeBypassed() {
        Set<Character> noDrill = reachWithout(Plans.BANK, "V");
        for (char c : "BMG".toCharArray()) assertFalse(noDrill.contains(c), "bez wiertła: " + c);
        assertTrue(noDrill.contains('S'));
        assertFalse(reachWithout(Plans.BANK, "I").contains('G'));
        assertFalse(reachWithout(Plans.POLICE, "I").contains('H'));
        for (Plans.Plan p : List.of(Plans.SHOP, Plans.DEPOT, Plans.HOTEL, Plans.CLUB, Plans.GAS, Plans.COTTAGE))
            assertFalse(reachWithout(p, "K").contains('S'));
        assertFalse(reachWithout(Plans.GALLERY, "X").contains('S'));
    }

    @Test void allHeistTargetsHaveTheirOwnLot() {
        assertEquals(28, Targets.ALL.size());
        Set<Integer> lots = new HashSet<>();
        Targets.ALL.values().forEach(t -> {
            assertTrue(lots.add(t.col() + t.row() * 10), t.id());
            assertTrue(t.plan().width() <= 24 && t.plan().depth() <= 24, t.id());
        });
    }

    @Test void mapZones() {
        assertEquals(Layout.Zone.CITY, Layout.zone(0, 0));
        assertEquals(Layout.Zone.DESERT, Layout.zone(Layout.BRIDGES[0] + 2, 120));
        assertEquals(Layout.Zone.MOTEL, Layout.zone(0, 150));
        assertEquals(18, Layout.PLOTS.size());
        for (Layout.Plot p : Layout.PLOTS) assertEquals(Layout.Surface.PAD, Layout.surface(p.x(), p.z()));
    }
}
