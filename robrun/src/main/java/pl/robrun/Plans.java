package pl.robrun;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Budynki narysowane znakami; górny wiersz to północ, wejście jest na dole.
 *
 * <pre>
 * # ściana   W okno       D wejście       . podłoga   (spacja) na zewnątrz
 * L drzwi na wytrych      K drzwi na klucz do pokoju  X drzwi na kartę
 * I drzwi na identyfikator                V drzwi skarbca (wiertło)
 * c szafka   R kasa       s mały sejf (klucz)         S duży sejf (mini wiertło)
 * A panel alarmu          T komputer (USB)            N pracownik
 * J gablota  P eksponat (diamentowy nóż)  H stojak z bronią  E dowody
 * B skrytki depozytowe    M paleta gotówki            G sztaby złota  O ładunek
 * @ okienko obsługi       = lada   t stolik   b łóżko   f kwiaty   Z terminal ochrony   C celi kraty
 * </pre>
 */
public final class Plans {
    private Plans() {}

    public record Plan(List<String> rows) {
        public int width() { return rows.getFirst().length(); }

        public int depth() { return rows.size(); }

        public char at(int x, int z) {
            if (z < 0 || z >= depth() || x < 0 || x >= width()) return ' ';
            return rows.get(z).charAt(x);
        }

        Plan swap(char from, char to) {
            return new Plan(rows.stream().map(r -> r.replace(from, to)).toList());
        }
    }

    public static final String DOORS = "LKXIV";
    public static final String PROPS = "cRsSATJPHEBMGOZ";

    public static final Map<String, Plan> ALL = new LinkedHashMap<>();

    private static Plan plan(String name, String art) {
        List<String> rows = art.stripTrailing().lines().toList();
        int w = rows.stream().mapToInt(String::length).max().orElse(0);
        Plan p = new Plan(rows.stream().map(r -> r + " ".repeat(w - r.length())).toList());
        ALL.put(name, p);
        return p;
    }

    public static final Plan SHOP = plan("shop", """
            ################
            #S..T#s..A#cc..#
            #....#....L....#
            #....#....#..cc#
            ##K####L########
            #.........N....#
            #..====R====...#
            #..............#
            #.c.tt....tt.c.#
            #..............#
            #.c.tt....tt.c.#
            #..............#
            #WWW##WDDW##WWW#
            """);
    public static final Plan DEPOT = plan("depot", """
            ##################
            #S.S.T#..A..#H.HH#
            #.....#.....L....#
            #.....K.....#H..c#
            #########L########
            #...N............#
            #.===R====.......#
            #................#
            #c..tt...tt...tt.#
            #c...............#
            #c..tt...tt...tt.#
            #................#
            #WWWW##WDDW##WWWW#
            """);
    public static final Plan CAFE = plan("cafe", """
            ##############
            #s..A#c....c.#
            #....L.......#
            #....#..c....#
            ###L##########
            #...N........#
            #.====R===...#
            #............#
            #.t..t..t..t.#
            #............#
            #.t..t..t..t.#
            #............#
            #WWW#WDDW#WWW#
            """);
    public static final Plan JEWELER = plan("jeweler", """
            ################
            #c..A#...c..c..#
            #....L.........#
            ###L############
            #......N.......#
            #.===R====.....#
            #..............#
            #.J..J..J..J.J.#
            #..............#
            #.J..J..J..J.J.#
            #..............#
            #WWWW#WDDW#WWWW#
            """);
    public static final Plan ELECTRO = plan("electro", """
            ################
            #s..A#S..c..c..#
            #....L.........#
            ###L############
            #......N.....c.#
            #.===R====...c.#
            #............c.#
            #.tt..tt..tt...#
            #c.............#
            #c.tt..tt..tt..#
            #..............#
            #WWWW#WDDW#WWWW#
            """);
    public static final Plan GAS = plan("gas", """
            ######################
            #S..S#s..A#cc.#S..T.O#
            #....#....L...#.....O#
            ##K####L#######.....O#
            #.........N...K.....O#
            #..====R====..#.....O#
            #.............########
            #.c.tt..tt..c.#
            #.c.tt..tt..c.#
            #.............#
            #WWW#WDDW#WWWW#
            """);
    public static final Plan HOTEL = plan("hotel", """
            ########################
            #S..S#s..A#b.c#b.c#b.c.#
            #T...#....#...#...#....#
            #....K....L...#...#....#
            ######L######L###L###L##
            #......................#
            #......................#
            ###L####L###..###L###L##
            #c...#bc..##..#b..c#b.c#
            #....#....##..#....#...#
            #c..b#....##..#....#...#
            ############..##########
            #....N.................#
            #..===R======..........#
            #f....................f#
            #......................#
            #.tt..tt........tt..tt.#
            #......................#
            ##WWWW##WDDDDDDW##WWWW##
            """);
    public static final Plan BANK = plan("bank", """
            ########################
            #GGG#BBBBB#MM#S..S#c..c#
            #...#.....#..#....#....#
            #...I........#T..S#....#
            #GGG#BBBBB#..###L###L###
            ###########..#.........#
            #A..#......V.#.........#
            #...L......#.#.........#
            #...#......#####.#######
            #####..........L.......#
            #......................#
            #...N.....@.....N......#
            #.=====R=====R======...#
            #......................#
            #......................#
            #.f...f.........f...f..#
            #......................#
            #.tt................tt.#
            #......................#
            ##WWWW##WWDDDDWW##WWWW##
            """);
    public static final Plan GALLERY = plan("gallery", """
            ######################
            #S..S..T#A..#c..c..T.#
            #.......#...#........#
            #.......X...L........#
            ##########L###########
            #....................#
            #.P..P..P....P..P..P.#
            #....................#
            #....................#
            #.P..P..........P..P.#
            #..........f.........#
            #.........f..........#
            #.P..P..........P..P.#
            #....................#
            #...N..==R==..N......#
            #....................#
            ##WWWW##WDDDDW##WWWW##
            """);
    public static final Plan CLUB = plan("club", """
            ######################
            #S..S.T#s..A#c.c.T.c.#
            #......#....L........#
            #......K....#........#
            #########L############
            #..N.................#
            #.====R===.....tttt..#
            #..............tttt..#
            #.t..t..t......tttt..#
            #....................#
            #.t..t..t....t..t..t.#
            #....................#
            #.f................f.#
            ########WDDDDW########
            """);
    public static final Plan POLICE = plan("police", """
            ######################
            #H.H.M#c..EEE#C.C.C.C#
            #H...M#......#.......#
            #H....I......L.......#
            #######..A...#.......#
            #c...c#......#########
            #.....L......L......c#
            #c...c#......#......c#
            #########L############
            #....................#
            #.......@............#
            #...==========.......#
            #....................#
            #.tt..............tt.#
            #....................#
            ##WWWW##WDDDDW##WWWW##
            """);
    public static final Plan COTTAGE = plan("cottage", """
            ################
            #S..S#b..c#c..A#
            #T...#....#....#
            #....K....L....#
            #######L####L###
            #..............#
            #..tt......cc..#
            #..............#
            ####L##..##L####
            #s.c.#....#..cb#
            #....#....#....#
            #c...#....#c...#
            #WWW###DD###WWW#
            """);
    public static final Plan MANSION = plan("mansion", """
            ######################
            #s...c#b...c#c...b#A.#
            #.....#.....#.....#..#
            #c....#c....#....c#..#
            ###L#####L#####L####L#
            #....................#
            #....................#
            ###L##......##L#######
            #c...#......#........#
            #....#......#.tttt.c.#
            #c..c#..f...#......c.#
            #....#......#........#
            ##WWW##WDDDDW##WWWW###
            """);

    // --- Poza miastem ---
    public static final Plan MOTEL = plan("motel", """
            #######U##################
            #b..t#b..t#........#t..t.#
            #....#....#........#.....#
            #....#....#........#.....#
            ##.####.###...@....###.###
            #.........#.======.......#
            #.........#..............#
            #........................#
            #.ff...ff...........YYYY.#
            #...................YYYY.#
            #.ff...ff................#
            #........................#
            #WWWW#WWWW##DDDD##WWWWWWW#
            """);
    public static final Plan TRAILER = plan("trailer", """
            ############
            #b.........#
            #..........#
            #..........#
            #..........#
            #WWW#L#WWWW#
            """);
    public static final Plan WORKSHOP = plan("workshop", """
            ##############
            #............#
            #............#
            #............#
            #............#
            #............#
            #............#
            #WWW##LL##WWW#
            """);
    public static final Plan HOUSE = plan("house", """
            ##################
            #b..#......#....b#
            #...#......#.....#
            #...L......L.....#
            #...#......#.....#
            #####......#######
            #................#
            #................#
            #................#
            #................#
            #WWWW##LL##WWWWWW#
            """);
}
