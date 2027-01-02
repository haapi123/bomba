package pl.robrun;

import static org.bukkit.Material.*;

import java.util.List;
import java.util.Map;
import java.util.Random;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Slab;

/** Stawia budynki z planów i rejestruje wszystkie punkty interakcji. */
final class CityBuilder {
    record Style(Material wall, Material trim, Material floor, Material roof, Material glass, Material light, int storeys) {}

    private static final Map<String, Style> STYLES = Map.ofEntries(
            Map.entry("shop", new Style(WHITE_TERRACOTTA, RED_CONCRETE, POLISHED_DIORITE, SMOOTH_STONE, LIGHT_BLUE_STAINED_GLASS, SEA_LANTERN, 0)),
            Map.entry("pharmacy", new Style(WHITE_CONCRETE, LIME_CONCRETE, QUARTZ_BLOCK, SMOOTH_QUARTZ, LIME_STAINED_GLASS, SEA_LANTERN, 0)),
            Map.entry("burger", new Style(BRICKS, YELLOW_CONCRETE, RED_TERRACOTTA, DARK_OAK_PLANKS, GLASS, OCHRE_FROGLIGHT, 0)),
            Map.entry("tools", new Style(STONE_BRICKS, ORANGE_CONCRETE, POLISHED_ANDESITE, DEEPSLATE_TILES, GRAY_STAINED_GLASS, SEA_LANTERN, 0)),
            Map.entry("guns", new Style(DEEPSLATE_BRICKS, GREEN_CONCRETE, SPRUCE_PLANKS, DEEPSLATE_TILES, GRAY_STAINED_GLASS, OCHRE_FROGLIGHT, 0)),
            Map.entry("jewel", new Style(POLISHED_BLACKSTONE, GOLD_BLOCK, POLISHED_DEEPSLATE, POLISHED_BLACKSTONE_BRICKS, LIGHT_BLUE_STAINED_GLASS, PEARLESCENT_FROGLIGHT, 1)),
            Map.entry("modern", new Style(LIGHT_GRAY_CONCRETE, CYAN_CONCRETE, WHITE_CONCRETE, GRAY_CONCRETE, CYAN_STAINED_GLASS, SEA_LANTERN, 2)),
            Map.entry("gas", new Style(WHITE_CONCRETE, RED_CONCRETE, SMOOTH_STONE, RED_CONCRETE, GLASS, SEA_LANTERN, 0)),
            Map.entry("reef", new Style(PRISMARINE_BRICKS, WHITE_CONCRETE, BIRCH_PLANKS, DARK_PRISMARINE, LIGHT_BLUE_STAINED_GLASS, SEA_LANTERN, 2)),
            Map.entry("seasons", new Style(ORANGE_TERRACOTTA, WHITE_TERRACOTTA, OAK_PLANKS, CUT_COPPER, ORANGE_STAINED_GLASS, OCHRE_FROGLIGHT, 3)),
            Map.entry("grand", new Style(QUARTZ_BRICKS, GOLD_BLOCK, POLISHED_GRANITE, SMOOTH_QUARTZ, YELLOW_STAINED_GLASS, OCHRE_FROGLIGHT, 5)),
            Map.entry("bank", new Style(SMOOTH_SANDSTONE, CHISELED_SANDSTONE, POLISHED_ANDESITE, WAXED_OXIDIZED_CUT_COPPER, GREEN_STAINED_GLASS, SEA_LANTERN, 2)),
            Map.entry("quartz", new Style(QUARTZ_BLOCK, CHISELED_QUARTZ_BLOCK, POLISHED_DIORITE, SMOOTH_QUARTZ, GLASS, PEARLESCENT_FROGLIGHT, 0)),
            Map.entry("club", new Style(BLACK_CONCRETE, MAGENTA_CONCRETE, PURPUR_BLOCK, BLACK_CONCRETE, MAGENTA_STAINED_GLASS, PEARLESCENT_FROGLIGHT, 0)),
            Map.entry("police", new Style(LIGHT_GRAY_CONCRETE, BLUE_CONCRETE, POLISHED_DEEPSLATE, BLUE_TERRACOTTA, BLUE_STAINED_GLASS, SEA_LANTERN, 1)),
            Map.entry("house", new Style(BIRCH_PLANKS, STRIPPED_DARK_OAK_LOG, OAK_PLANKS, DARK_OAK_PLANKS, GLASS, OCHRE_FROGLIGHT, 0)),
            Map.entry("house2", new Style(PINK_TERRACOTTA, STRIPPED_SPRUCE_LOG, SPRUCE_PLANKS, BRICKS, GLASS, OCHRE_FROGLIGHT, 0)),
            Map.entry("motel", new Style(YELLOW_TERRACOTTA, BROWN_TERRACOTTA, SPRUCE_PLANKS, RED_TERRACOTTA, GLASS, OCHRE_FROGLIGHT, 0)),
            Map.entry("trailer", new Style(WHITE_TERRACOTTA, IRON_BLOCK, OAK_PLANKS, LIGHT_GRAY_CONCRETE, GLASS, OCHRE_FROGLIGHT, 0)),
            Map.entry("workshop", new Style(WAXED_EXPOSED_CUT_COPPER, DEEPSLATE_TILES, POLISHED_ANDESITE, DEEPSLATE_TILES, GRAY_STAINED_GLASS, SEA_LANTERN, 0)));
    private static final Material[] GOODS = {BOOKSHELF, HONEYCOMB_BLOCK, MELON, DRIED_KELP_BLOCK, PUMPKIN, RED_WOOL, YELLOW_WOOL, TARGET};
    private static final int Y = Layout.Y;
    private static final int WALL = 4;

    private final World w;
    private final Points points;
    private final Random rnd = new Random(7);

    CityBuilder(World w, Points points) { this.w = w; this.points = points; }

    private void set(int x, int y, int z, Material m) { w.getBlockAt(x, y, z).setType(m, false); }

    private void set(int x, int y, int z, BlockData d) { w.getBlockAt(x, y, z).setBlockData(d, false); }

    private void box(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) set(x, y, z, m);
    }

    private void point(Point.Type t, String data, int x, int y, int z, float yaw) { points.add(new Point(t, data, x, y, z, yaw)); }

    private static BlockData facing(Material m, BlockFace f) {
        BlockData d = m.createBlockData();
        if (d instanceof Directional dir && dir.getFaces().contains(f)) dir.setFacing(f);
        return d;
    }

    static float yaw(BlockFace f) { return switch (f) { case WEST -> 90; case NORTH -> 180; case EAST -> -90; default -> 0; }; }

    // ------------------------------------------------------------------ całe miasto

    void buildAll() {
        points.clear();
        Targets.ALL.values().forEach(this::target);
        streets();
        motel();
        prison();
        desert();
        points.save();
    }

    private void target(Targets.Target t) {
        int ox = Layout.lotX(t.col()) + (Layout.LOT - t.plan().width()) / 2;
        int oz = Layout.lotZ(t.row()) + Layout.LOT - 4 - t.plan().depth();
        building(t.plan(), ox, oz, t.style(), t.id());
        int mid = ox + entrance(t.plan());
        // ścieżka od drzwi do chodnika
        for (int z = oz + t.plan().depth(); z < Layout.lotZ(t.row()) + Layout.LOT - 2; z++)
            for (int x = mid - 1; x <= mid + 2; x++) set(x, Y, z, SMOOTH_STONE);
        point(Point.Type.SIGN, t.id(), mid, Y + 5, oz + t.plan().depth(), 0);
        if (t.id().equals("gas")) canopy(ox + 2, oz + t.plan().depth() - 1);
        if (t.size() == Targets.Size.HOUSE) garden(t, ox, oz);
    }

    private static int entrance(Plans.Plan p) {
        int first = -1, last = -1;
        for (int x = 0; x < p.width(); x++) {
            char c = p.at(x, p.depth() - 1);
            if (c == 'D' || c == 'L') { if (first < 0) first = x; last = x; }
        }
        return (first + last) / 2;
    }

    private void canopy(int x, int z) {
        for (int px : new int[]{x + 13, x + 18}) {
            box(px, Y + 1, z - 2, px, Y + 1, z - 2, RED_CONCRETE);
            box(px, Y + 2, z - 2, px, Y + 2, z - 2, BLACK_CONCRETE);
        }
        box(x + 12, Y + 1, z - 3, x + 12, Y + 4, z - 3, IRON_BARS);
        box(x + 19, Y + 1, z - 3, x + 19, Y + 4, z - 3, IRON_BARS);
        box(x + 11, Y + 5, z - 4, x + 20, Y + 5, z, RED_CONCRETE);
        box(x + 12, Y + 5, z - 3, x + 19, Y + 5, z - 1, WHITE_CONCRETE);
        set(x + 15, Y + 5, z - 2, SEA_LANTERN);
    }

    private void garden(Targets.Target t, int ox, int oz) {
        int x1 = Layout.lotX(t.col()) + 2, z1 = Layout.lotZ(t.row()) + 2, x2 = x1 + 23, z2 = z1 + 23;
        Leaves hedge = (Leaves) OAK_LEAVES.createBlockData();
        hedge.setPersistent(true);
        for (int x = x1; x <= x2; x++) {
            set(x, Y + 1, z1, hedge);
            if (w.getBlockAt(x, Y, z2).getType() == GRASS_BLOCK) set(x, Y + 1, z2, hedge);
        }
        for (int z = z1; z <= z2; z++) { set(x1, Y + 1, z, hedge); set(x2, Y + 1, z, hedge); }
        // przerwa w żywopłocie na ucieczkę tylnym wyjściem
        for (int i = 0; i < 3; i++) set(x1, Y + 1, z1 + 10 + i, AIR);
    }

    private void tree(int x, int z, Material log, Material leaves, int h) {
        Leaves l = (Leaves) leaves.createBlockData();
        l.setPersistent(true);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = h - 1; dy <= h + 2; dy++) {
            int r = Math.abs(dx) + Math.abs(dz) + (dy > h ? dy - h : 0);
            if (r <= 3) set(x + dx, Y + dy, z + dz, l);
        }
        for (int y = 1; y <= h; y++) set(x, Y + y, z, log);
    }

    private void streets() {
        // latarnie na rogach kwartałów
        for (int c = 0; c < Layout.COLS; c++) for (int r = 0; r < Layout.ROWS; r++) {
            int x = Layout.lotX(c), z = Layout.lotZ(r);
            for (int[] o : new int[][]{{1, 1}, {26, 26}}) {
                int lx = x + o[0], lz = z + o[1];
                box(lx, Y + 1, lz, lx, Y + 4, lz, POLISHED_BLACKSTONE_WALL);
                set(lx, Y + 5, lz, PEARLESCENT_FROGLIGHT);
            }
        }
        // 13 bankomatów, jak w oryginale
        int[][] atms = {{0, 1}, {1, 0}, {1, 3}, {2, 0}, {2, 2}, {3, 0}, {3, 2}, {3, 3}, {4, 0}, {4, 2}, {4, 4}, {5, 1}, {5, 3}};
        for (int i = 0; i < atms.length; i++) {
            int x = Layout.lotX(atms[i][0]) + 4, z = Layout.lotZ(atms[i][1]) + 25;
            set(x, Y + 1, z, CHISELED_STONE_BRICKS);
            set(x, Y + 2, z, facing(DISPENSER, BlockFace.SOUTH));
            set(x, Y + 3, z, SMOOTH_STONE_SLAB);
            point(Point.Type.ATM, "" + (i + 1), x, Y + 2, z, 0);
        }
        int[][] parking = {{0, 4}, {1, 2}, {2, 1}, {3, 4}, {4, 1}, {5, 2}};
        for (int[] p : parking) parking(Layout.lotX(p[0]) + 22, Layout.lotZ(p[1]) + 25);
        // dwa parki z furgonetkami przemytnika
        for (int[] p : new int[][]{{4, 3}, {1, 4}}) {
            int x = Layout.lotX(p[0]) + 2, z = Layout.lotZ(p[1]) + 2;
            box(x, Y, z, x + 23, Y, z + 23, GRASS_BLOCK);
            box(x + 10, Y, z, x + 13, Y, z + 23, GRAVEL);
            box(x, Y, z + 10, x + 23, Y, z + 13, GRAVEL);
            box(x + 9, Y, z + 9, x + 14, Y, z + 14, SMOOTH_STONE);
            box(x + 10, Y, z + 10, x + 13, Y, z + 13, WATER);
            boolean palm = p[0] == 4;
            for (int[] o : new int[][]{{3, 4}, {19, 4}, {19, 19}, {5, 18}})
                tree(x + o[0], z + o[1], palm ? JUNGLE_LOG : OAK_LOG, palm ? JUNGLE_LEAVES : OAK_LEAVES, palm ? 6 : 4);
            van(x + 15, z + 16, GREEN_CONCRETE, Point.Type.SMUGGLER);
        }
        for (String id : List.of("cafe_rusty", "pharmacy_dt", "shop_center", "cafe_ocean")) {
            var t = Targets.get(id);
            van(Layout.lotX(t.col()) + 2, Layout.lotZ(t.row()) + 16, WHITE_CONCRETE, Point.Type.FENCE);
        }
        // pale na nabrzeżu, żeby nikt nie wjechał do wody przez pomyłkę
        for (int x = Layout.CITY_X; x <= Layout.CITY_X2; x += 4) {
            set(x, Y + 1, Layout.CITY_Z, STONE_BRICK_WALL);
            if (!Layout.onBridge(x, Layout.CITY_Z2 + 1)) set(x, Y + 1, Layout.CITY_Z2, STONE_BRICK_WALL);
        }
        for (int z = Layout.CITY_Z; z <= Layout.CITY_Z2; z += 4) {
            set(Layout.CITY_X, Y + 1, z, STONE_BRICK_WALL);
            set(Layout.CITY_X2, Y + 1, z, STONE_BRICK_WALL);
        }
    }

    private void parking(int x, int z) {
        set(x, Y + 1, z, facing(LECTERN, BlockFace.SOUTH));
        set(x + 1, Y + 1, z, BLUE_CONCRETE);
        set(x + 1, Y + 2, z, BLUE_CONCRETE);
        point(Point.Type.PARKING, "", x, Y + 1, z, 0);
    }

    /** Furgonetka 3×5 z handlarzem przy tylnych drzwiach. */
    private void van(int x, int z, Material body, Point.Type npc) {
        for (int[] o : new int[][]{{0, 1}, {2, 1}, {0, 4}, {2, 4}}) set(x + o[0], Y + 1, z + o[1], BLACK_CONCRETE);
        box(x, Y + 2, z, x + 2, Y + 2, z + 4, body);
        box(x, Y + 3, z + 2, x + 2, Y + 3, z + 4, body);
        box(x, Y + 3, z + 1, x + 2, Y + 3, z + 1, TINTED_GLASS);
        box(x, Y + 4, z + 2, x + 2, Y + 4, z + 4, body);
        set(x + 1, Y + 3, z + 4, SEA_LANTERN);
        set(x + 1, Y + 1, z + 1, body);
        set(x + 1, Y + 1, z + 3, body);
        point(npc, "", x + 1, Y + 1, z + 6, 0);
    }

    // ------------------------------------------------------------------ poza miastem

    private void motel() {
        int ox = Layout.MOTEL_X + 3, oz = Layout.MOTEL_Z + 2;
        building(Plans.MOTEL, ox, oz, "motel", "motel");
        point(Point.Type.SIGN, "Motel u Lenny'ego", ox + 13, Y + 6, oz + Plans.MOTEL.depth(), 0);
        for (int i = 0; i < 6; i++)
            box(Layout.MOTEL_X + 3 + i * 5, Y, Layout.MOTEL_Z + 20, Layout.MOTEL_X + 3 + i * 5, Y, Layout.MOTEL_Z + 27, WHITE_CONCRETE);
        parking(Layout.MOTEL_X + 7, Layout.MOTEL_Z + 18);
        box(Layout.MOTEL_X + 29, Y + 1, Layout.MOTEL_Z + 31, Layout.MOTEL_X + 29, Y + 9, Layout.MOTEL_Z + 31, IRON_BARS);
        box(Layout.MOTEL_X + 27, Y + 8, Layout.MOTEL_Z + 31, Layout.MOTEL_X + 31, Y + 11, Layout.MOTEL_Z + 31, RED_CONCRETE);
        point(Point.Type.SIGN, "MOTEL", Layout.MOTEL_X + 29, Y + 9, Layout.MOTEL_Z + 32, 0);
    }

    private void prison() {
        int x = Layout.PRISON_X, z = Layout.PRISON_Z, x2 = x + Layout.PRISON_W - 1, z2 = z + Layout.PRISON_D - 1;
        box(x, Y, z, x2, Y, z2, POLISHED_DEEPSLATE);
        for (int y = 1; y <= 7; y++) {
            box(x, Y + y, z, x2, Y + y, z, STONE_BRICKS); box(x, Y + y, z2, x2, Y + y, z2, STONE_BRICKS);
            box(x, Y + y, z, x, Y + y, z2, STONE_BRICKS); box(x2, Y + y, z, x2, Y + y, z2, STONE_BRICKS);
        }
        box(x, Y + 8, z, x2, Y + 8, z2, DEEPSLATE_TILES);
        for (int i = 0; i < 6; i++) {
            int cx = x + 2 + i * 6;
            box(cx - 1, Y + 1, z + 1, cx - 1, Y + 4, z + 6, STONE_BRICKS);
            for (int bx = cx; bx < cx + 5; bx++) for (int y = 1; y <= 4; y++) bars(bx, Y + y, z + 6);
            box(cx, Y + 5, z + 1, cx + 4, Y + 5, z + 6, STONE_BRICKS);
            set(cx + 2, Y + 5, z + 3, SEA_LANTERN);
            set(cx, Y + 1, z + 1, GRAY_WOOL); set(cx, Y + 1, z + 2, WHITE_WOOL);
            set(cx + 4, Y + 1, z + 1, CAULDRON);
            point(Point.Type.CELL, "", cx + 2, Y + 1, z + 3, 0);
        }
        box(x + 1, Y + 1, z + 1, x + 1, Y + 7, z + 1, STONE_BRICKS);
        box(x2 - 1, Y + 1, z + 1, x2 - 1, Y + 4, z + 6, STONE_BRICKS);
        for (int i = 4; i < Layout.PRISON_W; i += 8) set(x + i, Y + 8, z + 14, SEA_LANTERN);
    }

    private void bars(int x, int y, int z) {
        MultipleFacing f = (MultipleFacing) IRON_BARS.createBlockData();
        f.setFace(BlockFace.EAST, true);
        f.setFace(BlockFace.WEST, true);
        set(x, y, z, f);
    }

    private void desert() {
        for (Layout.Plot p : Layout.PLOTS) {
            for (int[] o : new int[][]{{0, 0}, {23, 0}, {0, 23}, {23, 23}}) {
                set(p.x() + o[0], Y + 1, p.z() + o[1], SANDSTONE_WALL);
                set(p.x() + o[0], Y + 2, p.z() + o[1], LANTERN);
            }
            set(p.x() + 12, Y + 1, p.z() + Layout.PLOT, POLISHED_BLACKSTONE);
            set(p.x() + 12, Y + 2, p.z() + Layout.PLOT, "crafter[orientation=south_up]");
            point(Point.Type.PLOT, "" + p.id(), p.x() + 12, Y + 2, p.z() + Layout.PLOT, 0);
        }
        for (int s = 0; s < 3; s++) {
            int x = Layout.SETTLEMENT_X[s] - 4, z = Layout.CROSS_Z + Layout.ROAD + 3;
            box(x - 1, Y + 1, z, x + 1, Y + 1, z, STRIPPED_ACACIA_LOG);
            box(x - 1, Y + 2, z, x + 1, Y + 3, z, ACACIA_PLANKS);
            set(x, Y + 2, z, LODESTONE);
            point(Point.Type.SETTLEMENT, "" + s, x, Y + 2, z, 0);
        }
        for (int x = -176; x <= 176; x += 16) {
            set(x, Y + 1, Layout.CROSS_Z - 1, SANDSTONE_WALL);
            set(x, Y + 2, Layout.CROSS_Z - 1, LANTERN);
        }
    }

    private void set(int x, int y, int z, String data) { set(x, y, z, org.bukkit.Bukkit.createBlockData("minecraft:" + data)); }

    // ------------------------------------------------------------------ jeden budynek

    /** @param target id celu napadu, "motel" albo null dla budynku gracza (bez punktów i z żelaznymi drzwiami) */
    void building(Plans.Plan plan, int ox, int oz, String styleId, String target) {
        Style s = STYLES.get(styleId);
        boolean shop = s != null && List.of("shop", "pharmacy", "tools", "guns", "modern", "gas", "burger").contains(styleId);
        for (int z = 0; z < plan.depth(); z++)
            for (int x = 0; x < plan.width(); x++) {
                char c = plan.at(x, z);
                if (c == ' ') continue;
                int wx = ox + x, wz = oz + z;
                boolean edge = edge(plan, x, z);
                set(wx, Y, wz, s.floor);
                for (int y = 1; y <= WALL + 1; y++) set(wx, Y + y, wz, AIR);
                set(wx, Y + WALL + 1, wz, !edge && x % 4 == 2 && z % 4 == 2 ? s.light : s.trim);
                set(wx, Y + WALL + 2, wz, s.roof);
                if (edge) {
                    boolean corner = plan.at(x - 1, z) == ' ' && plan.at(x, z - 1) == ' ' || plan.at(x + 1, z) == ' ' && plan.at(x, z - 1) == ' '
                            || plan.at(x - 1, z) == ' ' && plan.at(x, z + 1) == ' ' || plan.at(x + 1, z) == ' ' && plan.at(x, z + 1) == ' ';
                    storeys(s, wx, wz, corner, x, z);
                    if (corner && c == '#') { box(wx, Y + 1, wz, wx, Y + WALL, wz, s.trim); continue; }
                } else if (s.storeys > 0) set(wx, Y + WALL + 2 + s.storeys * 4, wz, s.roof);
                cell(plan, s, shop, target, c, x, z, wx, wz);
            }
        // markiza nad wejściem
        int row = plan.depth() - 1;
        for (int x = 0; x < plan.width(); x++)
            if (plan.at(x, row) == 'D') {
                Slab slab = (Slab) SMOOTH_STONE_SLAB.createBlockData();
                slab.setType(Slab.Type.TOP);
                set(ox + x, Y + WALL, oz + row + 1, slab);
            }
    }

    private static boolean edge(Plans.Plan p, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (p.at(x + dx, z + dz) == ' ') return true;
        return false;
    }

    private void storeys(Style s, int wx, int wz, boolean corner, int x, int z) {
        for (int f = 0; f < s.storeys; f++)
            for (int y = 0; y < 4; y++) {
                int wy = Y + WALL + 2 + f * 4 + y;
                boolean window = !corner && (y == 1 || y == 2) && (x + z) % 3 != 0;
                set(wx, wy, wz, corner || y == 3 ? s.trim : window ? s.glass : s.wall);
            }
        if (s.storeys > 0) set(wx, Y + WALL + 2 + s.storeys * 4, wz, s.trim);
    }

    private BlockFace open(Plans.Plan p, int x, int z) {
        for (BlockFace f : new BlockFace[]{BlockFace.SOUTH, BlockFace.NORTH, BlockFace.EAST, BlockFace.WEST}) {
            char c = p.at(x + f.getModX(), z + f.getModZ());
            if (c == '.' || c == 'D') return f;
        }
        return BlockFace.SOUTH;
    }

    private void cell(Plans.Plan plan, Style s, boolean shop, String target, char c, int x, int z, int wx, int wz) {
        int y = Y + 1;
        BlockFace f = open(plan, x, z);
        switch (c) {
            case '#' -> box(wx, y, wz, wx, Y + WALL, wz, s.wall);
            case 'W' -> {
                box(wx, y, wz, wx, Y + WALL, wz, s.wall);
                box(wx, y + 1, wz, wx, y + 2, wz, s.glass);
            }
            case 'D' -> set(wx, Y + WALL, wz, s.trim);
            case 'L' -> door(plan, s, x, z, wx, wz, target == null ? IRON_DOOR : DARK_OAK_DOOR, Point.Type.DOOR_LOCK, target);
            case 'K' -> door(plan, s, x, z, wx, wz, CRIMSON_DOOR, Point.Type.DOOR_ROOM, target);
            case 'X' -> door(plan, s, x, z, wx, wz, WAXED_COPPER_DOOR, Point.Type.DOOR_CARD, target);
            case 'I' -> door(plan, s, x, z, wx, wz, IRON_DOOR, Point.Type.DOOR_ID, target);
            case 'V' -> {
                box(wx, y, wz, wx, y + 2, wz, NETHERITE_BLOCK);
                set(wx, Y + WALL, wz, s.wall);
                point(Point.Type.DOOR_VAULT, target, wx, y, wz, 0);
            }
            case 'U' -> {
                box(wx, y, wz, wx, Y + WALL, wz, s.wall);
                doorBlocks(wx, y, wz, IRON_DOOR, BlockFace.NORTH);
                point(Point.Type.SUSPICIOUS, "", wx, y, wz, 0);
            }
            case 'c' -> prop(Point.Type.CABINET, target, wx, y, wz, facing(BARREL, f), f);
            case 'R' -> prop(Point.Type.REGISTER, target, wx, y, wz, facing(SMOKER, BlockFace.SOUTH), f);
            case 's' -> prop(Point.Type.SMALL_SAFE, target, wx, y, wz, facing(BLAST_FURNACE, f), f);
            case 'S' -> prop(Point.Type.BIG_SAFE, target, wx, y, wz, facing(VAULT, f), f);
            case 'A' -> prop(Point.Type.ALARM, target, wx, y + 1, wz, facing(DROPPER, f), f);
            case 'T' -> {
                set(wx, y, wz, SMOOTH_STONE);
                prop(Point.Type.COMPUTER, target, wx, y + 1, wz, facing(OBSERVER, f), f);
            }
            case 'J' -> {
                set(wx, y, wz, SMOOTH_QUARTZ);
                prop(Point.Type.JEWEL, target, wx, y + 1, wz, LIGHT_BLUE_STAINED_GLASS.createBlockData(), f);
            }
            case 'P' -> {
                set(wx, y, wz, CHISELED_QUARTZ_BLOCK);
                prop(Point.Type.EXHIBIT, target, wx, y + 1, wz, YELLOW_STAINED_GLASS.createBlockData(), f);
            }
            case 'H' -> prop(Point.Type.RACK, target, wx, y, wz, SMITHING_TABLE.createBlockData(), f);
            case 'E' -> prop(Point.Type.EVIDENCE, target, wx, y, wz, facing(TRAPPED_CHEST, f), f);
            case 'B' -> prop(Point.Type.DEPOSIT, target, wx, y + 1, wz, facing(CHISELED_BOOKSHELF, f), f);
            case 'M' -> prop(Point.Type.CASH_PALLET, target, wx, y, wz, EMERALD_BLOCK.createBlockData(), f);
            case 'G' -> prop(Point.Type.GOLD, target, wx, y, wz, RAW_GOLD_BLOCK.createBlockData(), f);
            case 'O' -> prop(Point.Type.CARGO, target, wx, y, wz, facing(BARREL, BlockFace.UP), f);
            case 'N' -> point(Point.Type.STAFF, target, wx, y, wz, 0);
            case '@' -> point(switch (target) { case "bank" -> Point.Type.BANKER; case "police" -> Point.Type.POLICE_DESK; default -> Point.Type.LENNY; },
                    "", wx, y, wz, 0);
            case '=' -> set(wx, y, wz, shop ? SMOOTH_QUARTZ : DARK_OAK_PLANKS);
            case 't' -> {
                if (shop) box(wx, y, wz, wx, y + rnd.nextInt(2), wz, GOODS[rnd.nextInt(GOODS.length)]);
                else {
                    Slab slab = (Slab) SPRUCE_SLAB.createBlockData();
                    slab.setType(Slab.Type.TOP);
                    set(wx, y, wz, slab);
                }
            }
            case 'Y' -> {
                set(wx, y, wz, GREEN_WOOL);
                point(Point.Type.ROULETTE, "", wx, y, wz, 0);
            }
            case 'b' -> bed(plan, x, z, wx, wz);
            case 'f' -> {
                set(wx, y, wz, MOSS_BLOCK);
                set(wx, y + 1, wz, FLOWERING_AZALEA);
            }
            case 'C' -> {
                for (int i = 0; i < WALL; i++) set(wx, y + i, wz, IRON_BARS);
            }
            default -> {}
        }
    }

    private void bed(Plans.Plan plan, int x, int z, int wx, int wz) {
        if (plan.at(x, z + 1) != '.') { set(wx, Y + 1, wz, CYAN_WOOL); return; }
        Bed head = (Bed) CYAN_BED.createBlockData();
        head.setFacing(BlockFace.NORTH);
        head.setPart(Bed.Part.HEAD);
        Bed foot = (Bed) head.clone();
        foot.setPart(Bed.Part.FOOT);
        set(wx, Y + 1, wz, head);
        set(wx, Y + 1, wz + 1, foot);
    }

    private void prop(Point.Type type, String target, int x, int y, int z, BlockData d, BlockFace f) {
        if (y > Y + 1 && w.getBlockAt(x, Y + 1, z).getType() == AIR) set(x, Y + 1, z, STONE_BRICKS);
        set(x, y, z, d);
        point(type, target, x, y, z, yaw(f));
    }

    private void door(Plans.Plan plan, Style s, int x, int z, int wx, int wz, Material m, Point.Type type, String target) {
        boolean eastWest = "#WLKXIV".indexOf(plan.at(x - 1, z)) >= 0 && "#WLKXIV".indexOf(plan.at(x + 1, z)) >= 0;
        box(wx, Y + 3, wz, wx, Y + WALL, wz, s.wall);
        doorBlocks(wx, Y + 1, wz, m, eastWest ? BlockFace.NORTH : BlockFace.WEST);
        if (target != null && !target.equals("motel")) point(type, target, wx, Y + 1, wz, 0);
    }

    private void doorBlocks(int x, int y, int z, Material m, BlockFace f) {
        Door d = (Door) m.createBlockData();
        d.setFacing(f);
        d.setHalf(Bisected.Half.BOTTOM);
        set(x, y, z, d);
        Door up = (Door) d.clone();
        up.setHalf(Bisected.Half.TOP);
        set(x, y + 1, z, up);
    }

    /** Zdejmuje budynek gracza i odtwarza goły plac. */
    static void clearPlot(World w, Layout.Plot p) {
        for (int x = p.x(); x < p.x() + Layout.PLOT; x++)
            for (int z = p.z(); z < p.z() + Layout.PLOT; z++) {
                for (int y = Y + 1; y < Y + 24; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (!b.getType().isAir()) {
                        if (b.getState(false) instanceof org.bukkit.block.Container c) c.getInventory().clear();
                        b.setType(AIR, false);
                    }
                }
                w.getBlockAt(x, Y, z).setType(SMOOTH_SANDSTONE, false);
            }
        for (int[] o : new int[][]{{0, 0}, {23, 0}, {0, 23}, {23, 23}}) {
            w.getBlockAt(p.x() + o[0], Y + 1, p.z() + o[1]).setType(SANDSTONE_WALL, false);
            w.getBlockAt(p.x() + o[0], Y + 2, p.z() + o[1]).setType(LANTERN, false);
        }
    }
}
