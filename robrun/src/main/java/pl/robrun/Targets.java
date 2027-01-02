package pl.robrun;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 28 celów napadów, każdy z własnym łupem. Kolejność = miejsce na siatce miasta. */
public final class Targets {
    private Targets() {}

    public enum Size { SMALL, MEDIUM, LARGE, HOUSE }

    public record Target(String id, String name, int col, int row, Size size, Plans.Plan plan, String style,
                         List<String> rare, List<String> common) {}

    public static final Map<String, Target> ALL = new LinkedHashMap<>();

    private static final List<String> HOUSE_RARE = List.of("retro_magazine", "comic", "sport_card", "perfume");
    private static final List<String> HOUSE_COMMON = List.of("perfume", "silverware", "wallet", "old_phone");
    private static final List<String> JEWELS = List.of("earrings", "ring", "watch");

    private static void add(String id, String name, int col, int row, Size size, Plans.Plan plan, String style,
                            List<String> rare, List<String> common) {
        ALL.put(id, new Target(id, name, col, row, size, plan, style, rare, common));
    }

    static {
        var drinks = List.of("golden_bottle", "crystal_bottle");
        var shop = List.of("crystal_bottle", "snacks", "wallet", "cigars");
        var drugs = List.of("serum", "pressure_monitor");
        var pharmacy = List.of("painkillers", "pressure_monitor", "wallet");
        var tools = List.of("multitool", "field_stove");
        var hardware = List.of("field_stove", "toolbox", "battery");
        var guns = List.of("drone_controller", "gold_revolver");
        var gunCommon = List.of("toolbox", "battery", "wallet");
        var electro = List.of("laptop", "console");
        var electroCommon = List.of("console", "old_phone", "battery");

        add("cottage3", "Domek nr 3", 0, 0, Size.HOUSE, Plans.COTTAGE, "house", HOUSE_RARE, HOUSE_COMMON);
        add("cottage4", "Domek nr 4", 1, 0, Size.HOUSE, Plans.COTTAGE.swap('S', 'c').swap('T', '.').swap('K', 'L'),
                "house2", HOUSE_RARE, HOUSE_COMMON);
        add("gallery", "Galeria Sztuki", 2, 0, Size.LARGE, Plans.GALLERY, "quartz",
                List.of("maiden_statue", "painting", "cat_statue", "deity_statue"), List.of("cat_statue", "deity_statue", "silverware"));
        add("bank", "Bank Looty Bay", 3, 0, Size.LARGE, Plans.BANK, "bank",
                List.of("ruby", "watch", "gold_bar"), List.of("wallet", "watch", "old_phone"));
        add("grand_hotel", "Grand Hotel", 4, 0, Size.LARGE, Plans.HOTEL.swap('K', 'X'), "grand",
                List.of("pride_ring", "polex", "earrings", "necklace"), List.of("perfume", "ring", "wallet"));
        add("reef_hotel", "Hotel Rafa", 5, 0, Size.MEDIUM, Plans.HOTEL, "reef",
                List.of("platinum_disc", "card_deck"), List.of("perfume", "wallet", "card_deck"));

        add("cottage5", "Domek nr 5", 0, 1, Size.HOUSE, Plans.COTTAGE, "house2", HOUSE_RARE, HOUSE_COMMON);
        add("luxury_cottage", "Luksusowy Domek", 1, 1, Size.HOUSE,
                Plans.COTTAGE.swap('S', 'c').swap('T', 'c').swap('s', 'c').swap('K', 'L'), "quartz", HOUSE_RARE, HOUSE_COMMON);
        add("jeweler_east", "Jubiler Wschód", 2, 1, Size.MEDIUM, Plans.JEWELER, "jewel", JEWELS, List.of("ring", "watch"));
        add("electro_dt", "Elektronika Śródmieście", 3, 1, Size.SMALL, Plans.ELECTRO.swap('s', 'c').swap('S', 'c'),
                "modern", electro, electroCommon);
        add("pharmacy_sb", "Apteka Sunny Beach", 4, 1, Size.SMALL, Plans.SHOP, "pharmacy", drugs, pharmacy);
        add("jeweler_west", "Jubiler Zachód", 5, 1, Size.MEDIUM, Plans.JEWELER, "jewel", JEWELS, List.of("ring", "watch"));

        add("mansion", "Rezydencja Arystokraty", 0, 2, Size.HOUSE, Plans.MANSION, "quartz", HOUSE_RARE, HOUSE_COMMON);
        add("cafe_rusty", "Burgery u Rudego", 1, 2, Size.SMALL, Plans.CAFE, "burger", drinks, shop);
        add("police", "Komisariat Looty Bay", 2, 2, Size.LARGE, Plans.POLICE, "police",
                List.of("gold_revolver"), List.of("battery", "old_phone", "wallet"));
        add("shop_center", "Sklep Centrum", 3, 2, Size.SMALL, Plans.SHOP.swap('S', 'c').swap('T', '.').swap('K', 'L'),
                "shop", drinks, shop);
        add("seasons_hotel", "Hotel Cztery Pory", 4, 2, Size.MEDIUM,
                Plans.HOTEL.swap('S', 'c').swap('T', '.').swap('K', 'L'), "seasons",
                List.of("platinum_disc", "figure"), List.of("perfume", "wallet", "figure"));
        add("shop_beach", "Sklep Sunny Beach", 5, 2, Size.SMALL, Plans.SHOP, "shop", drinks, shop);

        add("guns_west", "Sklep z bronią Zachód", 0, 3, Size.MEDIUM, Plans.DEPOT, "guns", guns, gunCommon);
        add("tools_west", "Narzędzia Zachód", 1, 3, Size.SMALL, Plans.DEPOT.swap('H', 'c'), "tools", tools, hardware);
        add("shop_north", "Sklep Północny", 2, 3, Size.SMALL, Plans.SHOP, "shop", drinks, shop);
        add("pharmacy_dt", "Apteka Śródmieście", 3, 3, Size.SMALL, Plans.SHOP, "pharmacy", drugs, pharmacy);
        add("electro_sb", "Elektronika Sunny Beach", 5, 3, Size.MEDIUM, Plans.ELECTRO, "modern", electro, electroCommon);

        add("gas", "Stacja paliw", 0, 4, Size.MEDIUM, Plans.GAS, "gas",
                List.of("compressor", "golden_bottle"), List.of("steering_wheel", "snacks", "crystal_bottle"));
        add("tools_east", "Narzędzia Wschód", 2, 4, Size.SMALL, Plans.DEPOT.swap('H', 'c'), "tools", tools, hardware);
        add("guns_east", "Sklep z bronią Wschód", 3, 4, Size.MEDIUM, Plans.DEPOT, "guns", guns, gunCommon);
        add("club", "Klub Neon", 4, 4, Size.LARGE, Plans.CLUB, "club",
                List.of("golden_bottle", "mystic_deck"), List.of("crystal_bottle", "cigars", "wallet"));
        add("cafe_ocean", "Kawiarnia Bryza", 5, 4, Size.SMALL, Plans.CAFE, "reef", drinks, shop);
    }

    public static Target get(String id) { return ALL.get(id); }
}
