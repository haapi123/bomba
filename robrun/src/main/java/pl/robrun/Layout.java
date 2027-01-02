package pl.robrun;

import java.util.ArrayList;
import java.util.List;

/** Geometria mapy: miasto na wyspie, dwa mosty na południe, motel między nimi i pustynia z osadami. */
public final class Layout {
    private Layout() {}

    public enum Zone { CITY, MOTEL, PRISON, DESERT }

    public enum Surface { WATER, ROAD, LINE, SIDEWALK, GRASS, PLAZA, SAND, BRIDGE, RAIL, PATH, PAD, KERB }

    public static final int Y = 64;
    public static final int COLS = 6, ROWS = 5, PITCH = 36, ROAD = 8, LOT = 28;
    public static final int CITY_X = -112, CITY_Z = -94;
    public static final int CITY_X2 = CITY_X + COLS * PITCH + ROAD - 1;
    public static final int CITY_Z2 = CITY_Z + ROWS * PITCH + ROAD - 1;
    public static final int DESERT_Z = 130, CROSS_Z = 184;
    /** Lewe krawędzie dwóch mostów (przedłużenia ulic nr 1 i 5). */
    public static final int[] BRIDGES = {CITY_X + PITCH, CITY_X + 5 * PITCH};
    public static final int BORDER_Z = 112;
    public static final int MOTEL_X = -16, MOTEL_Z = 136, MOTEL_W = 32, MOTEL_D = 36;
    public static final int PRISON_X = -20, PRISON_Z = -160, PRISON_W = 40, PRISON_D = 24;
    public static final int PLOT = 24, PLOT_PITCH = 30, PLOTS_X = 3, PLOTS_Z = 2;
    public static final int WORLD_CENTER_Z = 50, WORLD_SIZE = 460;

    public record Plot(int id, int settlement, int x, int z) {
        public boolean contains(int px, int pz) {
            return px >= x && px < x + PLOT && pz >= z && pz < z + PLOT;
        }
    }

    /** Trzy osady po sześć działek. Poziom osady = jej numer. */
    public static final int[] SETTLEMENT_X = {-170, -44, 82};
    public static final int SETTLEMENT_Z = 200;
    public static final List<Plot> PLOTS = plots();

    private static List<Plot> plots() {
        List<Plot> out = new ArrayList<>();
        for (int s = 0; s < 3; s++)
            for (int j = 0; j < PLOTS_Z; j++)
                for (int i = 0; i < PLOTS_X; i++)
                    out.add(new Plot(out.size(), s, SETTLEMENT_X[s] + i * PLOT_PITCH, SETTLEMENT_Z + j * PLOT_PITCH));
        return List.copyOf(out);
    }

    public static Plot plotAt(int x, int z) {
        for (Plot p : PLOTS) if (p.contains(x, z)) return p;
        return null;
    }

    public static int lotX(int col) { return CITY_X + col * PITCH + ROAD; }

    public static int lotZ(int row) { return CITY_Z + row * PITCH + ROAD; }

    public static boolean inCityGrid(int x, int z) {
        return x >= CITY_X && x <= CITY_X2 && z >= CITY_Z && z <= CITY_Z2;
    }

    public static boolean onBridge(int x, int z) {
        if (z <= CITY_Z2 || z >= DESERT_Z) return false;
        for (int b : BRIDGES) if (x >= b - 1 && x <= b + ROAD) return true;
        return false;
    }

    public static boolean inMotel(int x, int z) {
        return x >= MOTEL_X && x < MOTEL_X + MOTEL_W && z >= MOTEL_Z && z < MOTEL_Z + MOTEL_D;
    }

    public static boolean inPrison(int x, int z) {
        return x >= PRISON_X && x < PRISON_X + PRISON_W && z >= PRISON_Z && z < PRISON_Z + PRISON_D;
    }

    public static Zone zone(int x, int z) {
        if (inPrison(x, z)) return Zone.PRISON;
        if (inMotel(x, z)) return Zone.MOTEL;
        return z < BORDER_Z ? Zone.CITY : Zone.DESERT;
    }

    /** 0 = Loraine Hills, 1 = Śródmieście, 2 = Sunny Beach. */
    public static int district(int x) {
        int col = Math.clamp(Math.floorDiv(x - CITY_X, PITCH), 0, COLS - 1);
        return col / 2;
    }

    public static final String[] DISTRICTS = {"Loraine Hills", "Śródmieście", "Sunny Beach"};
    public static final String[] SETTLEMENTS = {"Kaktusowo", "Suchy Dół", "Złota Wydma"};

    public static Surface surface(int x, int z) {
        if (inCityGrid(x, z)) {
            int lx = Math.floorMod(x - CITY_X, PITCH), lz = Math.floorMod(z - CITY_Z, PITCH);
            boolean rx = lx < ROAD, rz = lz < ROAD;
            if (rx && rz) return Surface.ROAD;
            if (rx) return (lx == 3 || lx == 4) && lz % 6 < 3 ? Surface.LINE : Surface.ROAD;
            if (rz) return (lz == 3 || lz == 4) && lx % 6 < 3 ? Surface.LINE : Surface.ROAD;
            int ix = lx - ROAD, iz = lz - ROAD;
            if (ix == 0 || iz == 0 || ix == LOT - 1 || iz == LOT - 1) return Surface.KERB;
            if (ix == 1 || iz == 1 || ix == LOT - 2 || iz == LOT - 2) return Surface.SIDEWALK;
            return (x - CITY_X) / PITCH < 2 ? Surface.GRASS : Surface.PLAZA;
        }
        if (onBridge(x, z)) {
            for (int b : BRIDGES) if (x == b - 1 || x == b + ROAD) return Surface.RAIL;
            for (int b : BRIDGES) if ((x == b + 3 || x == b + 4) && Math.floorMod(z, 6) < 3) return Surface.LINE;
            return Surface.BRIDGE;
        }
        if (inPrison(x, z)) return Surface.PLAZA;
        if (z < DESERT_Z) return Surface.WATER;
        for (int b : BRIDGES) if (x >= b && x < b + ROAD && z <= CROSS_Z) return Surface.PATH;
        if (z >= CROSS_Z && z < CROSS_Z + ROAD && x >= -180 && x <= 180) return Surface.PATH;
        if (z >= MOTEL_Z + MOTEL_D && z < CROSS_Z && x >= -4 && x < 4) return Surface.PATH;
        if (inMotel(x, z)) return Surface.PLAZA;
        if (plotAt(x, z) != null) return Surface.PAD;
        for (int s = 0; s < 3; s++) {
            int sx = SETTLEMENT_X[s];
            if (x >= sx - 6 && x < sx + PLOTS_X * PLOT_PITCH && z >= CROSS_Z + ROAD
                    && z < SETTLEMENT_Z + PLOTS_Z * PLOT_PITCH) return Surface.PATH;
        }
        return Surface.SAND;
    }

    /** Wydmy tylko tam, gdzie nikt nie jeździ i nie buduje. */
    public static int height(int x, int z) {
        if (surface(x, z) != Surface.SAND) return Y;
        for (int d = 4; d <= 12; d += 4)
            for (int[] o : new int[][]{{d, 0}, {-d, 0}, {0, d}, {0, -d}})
                if (surface(x + o[0], z + o[1]) != Surface.SAND) return Y;
        double w = Math.sin(x * 0.071) * Math.cos(z * 0.053) + 0.6 * Math.sin((x + z) * 0.11);
        return Y + (int) Math.max(0, Math.floor(w * 3));
    }
}
