package pl.robrun;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Wszystkie przedmioty gry. Każdy jest zwykłym przedmiotem z Minecrafta z nazwą i znacznikiem, więc bez TXT
 * też da się grać; paczka zasobów tylko podmienia wygląd po {@code custom_model_data}.
 */
final class Items {
    private Items() {}

    enum Kind { CASH, CHIP, LOOT, KEY, TOOL, GAUGE, AMMO, GEAR, CARGO, KIT, FURNITURE, DOC, SYSTEM, WEAPON }

    enum Rarity {
        COMMON("<white>", "Zwykły"), UNCOMMON("<green>", "Niepospolity"), EPIC("<light_purple>", "Epicki"),
        LEGENDARY("<gold>", "Legendarny");
        final String color, label;
        Rarity(String color, String label) { this.color = color; this.label = label; }
    }

    record Def(String id, Material mat, String name, Rarity rarity, Kind kind, long value, int max, String lore) {}

    static final Map<String, Def> DEFS = new LinkedHashMap<>();
    static final NamespacedKey ID = new NamespacedKey("robrun", "id");
    static final NamespacedKey AMOUNT = new NamespacedKey("robrun", "amount");
    static final NamespacedKey DATA = new NamespacedKey("robrun", "data");
    static final NamespacedKey MAG = new NamespacedKey("robrun", "mag");

    private static void d(String id, Material m, String name, Rarity r, Kind k, long value, int max, String lore) {
        DEFS.put(id, new Def(id, m, name, r, k, value, max, lore));
    }

    static {
        var C = Rarity.COMMON; var U = Rarity.UNCOMMON; var E = Rarity.EPIC; var L = Rarity.LEGENDARY;
        // --- system ---
        d("phone", Material.NETHER_STAR, "Telefon", L, Kind.SYSTEM, 0, 1, "PPM — menu gry|Shift+F — załóż kominiarkę");
        d("locked", Material.GRAY_STAINED_GLASS_PANE, "Zablokowane miejsce", C, Kind.SYSTEM, 0, 1, "Kup większą torbę u Lenny'ego");
        d("cash", Material.PAPER, "Gotówka", U, Kind.CASH, 0, 1, "Brudna forsa. Można ją stracić!|Wypierz ją u Lenny'ego albo w bazie");
        d("chips", Material.MAGMA_CREAM, "Żetony", E, Kind.CHIP, 0, 1, "Do ruletki u Lenny'ego|Wymienisz je po pełnej wartości");
        // --- narzędzia ---
        d("lockpick", Material.TRIPWIRE_HOOK, "Wytrych", C, Kind.TOOL, 150, 16, "Po cichu otwiera zamki i cudze bagażniki");
        d("mini_drill", Material.LIGHTNING_ROD, "Mini wiertło", E, Kind.TOOL, 6000, 4, "Otwiera duże sejfy. Zużywa się");
        d("drill", Material.GRINDSTONE, "Wiertło do skarbca", L, Kind.TOOL, 20000, 1, "Jedyny sposób na drzwi skarbca banku|Całe miasto usłyszy, że wiercisz");
        d("glass_cutter", Material.SHEARS, "Diamentowy nóż", U, Kind.TOOL, 400, 8, "Wycina szybę eksponatów w galerii");
        d("usb", Material.COMPARATOR, "Pendrive hakerski", E, Kind.GAUGE, 2000, 1, "Hakuj zabezpieczone komputery, by go napełnić");
        d("camera_u", Material.ENDER_EYE, "Kamera sportowa", U, Kind.GAUGE, 50000, 1, "Nagrywa napady od 2 poziomu rozgłosu");
        d("camera_e", Material.ENDER_EYE, "Kamera sportowa Pro", E, Kind.GAUGE, 150000, 1, "Nagrywa napady od 4 poziomu rozgłosu");
        d("deposit_keys", Material.STRING, "Klucze do skrytek", E, Kind.GAUGE, 3000, 1, "Każda otwarta skrytka w banku = 1 punkt|Pełne wymienisz na identyfikator skarbca");
        d("decoder_u", Material.PRISMARINE_SHARD, "Dekoder", U, Kind.TOOL, 1500, 64, "Zdejmuje 1 punkt obrony bazy");
        d("decoder_e", Material.AMETHYST_SHARD, "Epicki dekoder", E, Kind.TOOL, 6000, 64, "Zdejmuje 3 punkty obrony bazy");
        d("decoder_l", Material.ECHO_SHARD, "Legendarny dekoder", L, Kind.TOOL, 12000, 64, "Zdejmuje 5 punktów obrony bazy");
        d("fuse_u", Material.GREEN_DYE, "Zielony bezpiecznik", U, Kind.TOOL, 1000, 64, "+1 do obrony bazy");
        d("fuse_e", Material.PURPLE_DYE, "Fioletowy bezpiecznik", E, Kind.TOOL, 4000, 64, "+3 do obrony bazy");
        d("fuse_l", Material.ORANGE_DYE, "Złoty bezpiecznik", L, Kind.TOOL, 9000, 64, "+5 do obrony bazy");
        d("radio", Material.REDSTONE_TORCH, "Radio policyjne", E, Kind.TOOL, 5000, 1, "Trzymaj w ręce — pokaże najbliższy patrol");
        d("medkit", Material.GLISTERING_MELON_SLICE, "Apteczka", U, Kind.TOOL, 500, 8, "PPM — leczy 5 serc");
        d("smoke", Material.SNOWBALL, "Granat dymny", U, Kind.TOOL, 800, 8, "Zasłona dymna na ucieczkę");
        d("evidence", Material.WRITABLE_BOOK, "Dowód rzeczowy", U, Kind.LOOT, 500, 64, "20 sztuk = karta do zbrojowni policji");
        d("yacht_key", Material.TRIAL_KEY, "Kluczyk do jachtu", E, Kind.LOOT, 9000, 1, "Jachtu już nie ma, ale paser kupi");
        // --- klucze ---
        d("safe_key", Material.TRIAL_KEY, "Klucz do sejfu", U, Kind.KEY, 500, 4, "");
        d("room_key", Material.OMINOUS_TRIAL_KEY, "Klucz do pokoju", E, Kind.KEY, 2500, 4, "");
        d("keycard", Material.NAME_TAG, "Karta dostępu", L, Kind.KEY, 8000, 4, "");
        d("id_card", Material.NAME_TAG, "Identyfikator", L, Kind.KEY, 15000, 1, "");
        d("master_key", Material.BLAZE_ROD, "Klucz uniwersalny", L, Kind.TOOL, 20000, 4, "Otwiera cudze szafy pancerne podczas rajdu");
        // --- policja ---
        d("cuffs", Material.LEAD, "Kajdanki", C, Kind.SYSTEM, 0, 1, "PPM w przestępcę z dystansu — rozkaz poddania|PPM w klęczącego — zakucie");
        d("police_menu", Material.BELL, "Panel policjanta", E, Kind.SYSTEM, 0, 1, "Wsparcie, słupki, wezwania, koniec służby");
        d("badge_sgt", Material.IRON_INGOT, "Odznaka sierżanta", U, Kind.TOOL, 4000, 4, "Jednorazowa: lepszy zestaw na służbie");
        d("badge_lt", Material.COPPER_INGOT, "Odznaka porucznika", E, Kind.TOOL, 9000, 4, "Jednorazowa: karabin i średni pancerz");
        d("badge_cpt", Material.GOLD_INGOT, "Odznaka kapitana", L, Kind.TOOL, 18000, 4, "Jednorazowa: najlepszy zestaw na służbie");
        // --- amunicja i ochrona ---
        d("ammo_pistol", Material.IRON_NUGGET, "Amunicja 9 mm", C, Kind.AMMO, 2, 64, "Pistolety i pistolety maszynowe");
        d("ammo_rifle", Material.GOLD_NUGGET, "Amunicja karabinowa", U, Kind.AMMO, 4, 64, "Karabiny i LKM-y");
        d("ammo_shotgun", Material.RED_DYE, "Śrut", C, Kind.AMMO, 4, 64, "Strzelby");
        d("ammo_sniper", Material.COPPER_NUGGET, "Amunicja .50", E, Kind.AMMO, 12, 64, "Karabiny wyborowe i snajperskie");
        d("mask", Material.LEATHER_HELMET, "Kominiarka", C, Kind.SYSTEM, 0, 1, "Nie zdejmiesz jej, dopóki nie opuścisz miasta");
        d("armor_light", Material.LEATHER_CHESTPLATE, "Lekka kamizelka", C, Kind.GEAR, 300, 1, "");
        d("armor_medium", Material.IRON_CHESTPLATE, "Średnia kamizelka", U, Kind.GEAR, 1500, 1, "");
        d("armor_heavy", Material.DIAMOND_CHESTPLATE, "Ciężki pancerz", E, Kind.GEAR, 6000, 1, "");
        // --- łup ---
        d("old_phone", Material.IRON_INGOT, "Stary telefon", C, Kind.LOOT, 650, 16, "");
        d("wallet", Material.LEATHER, "Portfel", C, Kind.LOOT, 400, 16, "");
        d("snacks", Material.COOKIE, "Karton przekąsek", C, Kind.LOOT, 300, 16, "");
        d("cigars", Material.STICK, "Kubańskie cygara", C, Kind.LOOT, 900, 16, "");
        d("battery", Material.COPPER_INGOT, "Akumulator", C, Kind.LOOT, 700, 16, "");
        d("toolbox", Material.BUCKET, "Skrzynka narzędziowa", C, Kind.LOOT, 1100, 16, "");
        d("painkillers", Material.SUGAR, "Leki przeciwbólowe", C, Kind.LOOT, 800, 16, "");
        d("silverware", Material.IRON_SHOVEL, "Srebrna zastawa", C, Kind.LOOT, 1200, 1, "");
        d("laptop", Material.IRON_TRAPDOOR, "Służbowy laptop policji", L, Kind.LOOT, 29556, 1, "");
        d("console", Material.NOTE_BLOCK, "Konsola B-Cube", U, Kind.LOOT, 3200, 4, "");
        d("golden_bottle", Material.HONEY_BOTTLE, "Złoty Jaguar 1962", L, Kind.LOOT, 27700, 1, "");
        d("crystal_bottle", Material.EXPERIENCE_BOTTLE, "Butelka Crystal Light", U, Kind.LOOT, 1400, 8, "");
        d("multitool", Material.FLINT_AND_STEEL, "Kolekcjonerski multitool", L, Kind.LOOT, 30400, 1, "");
        d("field_stove", Material.CAMPFIRE, "Kuchenka polowa", U, Kind.LOOT, 1800, 4, "");
        d("serum", Material.DRAGON_BREATH, "Ampułka kosmetyczna", L, Kind.LOOT, 25216, 1, "");
        d("pressure_monitor", Material.REPEATER, "Ciśnieniomierz", U, Kind.LOOT, 1500, 4, "");
        d("drone_controller", Material.DAYLIGHT_DETECTOR, "Kontroler drona", E, Kind.LOOT, 9800, 1, "");
        d("gold_revolver", Material.GOLDEN_HOE, "Pozłacany rewolwer", L, Kind.LOOT, 24800, 1, "Kolekcjonerski — nie strzela");
        d("earrings", Material.DIAMOND, "Kolczyki Amina", L, Kind.LOOT, 33840, 1, "");
        d("ring", Material.RAW_GOLD, "Pierścionek", U, Kind.LOOT, 1300, 8, "");
        d("watch", Material.RAW_COPPER, "Zegarek", U, Kind.LOOT, 1900, 8, "");
        d("compressor", Material.PISTON, "Sprężarka premium", L, Kind.LOOT, 29760, 1, "");
        d("steering_wheel", Material.SADDLE, "Sportowa kierownica", U, Kind.LOOT, 1700, 4, "");
        d("platinum_disc", Material.MUSIC_DISC_PIGSTEP, "Platynowa płyta", L, Kind.LOOT, 36936, 1, "");
        d("card_deck", Material.BOOK, "Talia asa", U, Kind.LOOT, 1600, 8, "");
        d("figure", Material.ARMOR_STAND, "Figurka kolekcjonerska", U, Kind.LOOT, 2100, 4, "");
        d("gold_bar", Material.GOLD_INGOT, "Sztabka złota", L, Kind.LOOT, 52000, 1, "");
        d("ruby", Material.REDSTONE, "Rubin w etui", L, Kind.LOOT, 20000, 1, "");
        d("pride_ring", Material.RAW_GOLD, "Sygnet Dumy", L, Kind.LOOT, 34876, 1, "");
        d("polex", Material.RAW_COPPER, "Zegarek Polex", L, Kind.LOOT, 32842, 1, "");
        d("necklace", Material.LAPIS_LAZULI, "Naszyjnik Panera", L, Kind.LOOT, 30134, 1, "");
        d("mystic_deck", Material.BOOK, "Talia Mistycznych Kart", L, Kind.LOOT, 23500, 1, "");
        d("maiden_statue", Material.ARMOR_STAND, "Posąg Kamiennej Panny", L, Kind.LOOT, 27420, 1, "");
        d("painting", Material.PAINTING, "Obraz mistrza", L, Kind.LOOT, 21936, 1, "");
        d("cat_statue", Material.GOLD_NUGGET, "Złoty kot", E, Kind.LOOT, 4666, 4, "");
        d("deity_statue", Material.BRICK, "Posążek bóstwa", E, Kind.LOOT, 4300, 4, "");
        d("retro_magazine", Material.BOOK, "Magazyn „Opal” nr 1", L, Kind.LOOT, 32226, 1, "");
        d("comic", Material.BOOK, "Komiks „Cyfrowa Dusza”", E, Kind.LOOT, 7800, 4, "");
        d("sport_card", Material.PAPER, "Karta debiutanta", E, Kind.LOOT, 6400, 4, "");
        d("perfume", Material.GLASS_BOTTLE, "Perfumy Flers", U, Kind.LOOT, 1500, 8, "");
        d("goods", Material.BUNDLE, "Skonfiskowane towary", U, Kind.LOOT, 0, 1, "Część wypłaty policjanta — sprzedaj paserowi");
        // --- produkcja ---
        d("wart_u", Material.NETHER_WART, "Worek brodawek", U, Kind.LOOT, 4000, 16, "");
        d("wart_e", Material.NETHER_WART, "Worek świetnych brodawek", E, Kind.LOOT, 6000, 16, "");
        d("wart_l", Material.NETHER_WART, "Worek wyśmienitych brodawek", L, Kind.LOOT, 8000, 16, "");
        d("crystal_u", Material.AMETHYST_SHARD, "Czyste kryształy", U, Kind.LOOT, 30000, 8, "");
        d("crystal_e", Material.AMETHYST_SHARD, "Świetne kryształy", E, Kind.LOOT, 45000, 8, "");
        d("crystal_l", Material.AMETHYST_SHARD, "Perfekcyjne kryształy", L, Kind.LOOT, 75000, 8, "");
        d("premium_crate", Material.SHULKER_SHELL, "Przepakowana kontrabanda", E, Kind.LOOT, 35000, 4, "");
        // --- ładunek (nosi się na plecach, nie w torbie) ---
        d("crate", Material.BARREL, "Skrzynia kontrabandy", U, Kind.CARGO, 9000, 1, "Skupuje ją przemytnik|albo przerób ją na stole w bazie");
        d("money_bag", Material.EMERALD_BLOCK, "Paleta banknotów", E, Kind.CARGO, 25000, 1, "Skupuje ją przemytnik");
        d("reagent", Material.CAULDRON, "Kanister odczynnika", U, Kind.CARGO, 20000, 1, "Wsad do reaktora|Przemytnik też kupi");
        // --- bazy ---
        d("title_1", Material.MAP, "Akt działki — poziom 1", U, Kind.DOC, 0, 1, "PPM na terminal wolnej działki w osadzie 1");
        d("title_2", Material.MAP, "Akt działki — poziom 2", E, Kind.DOC, 0, 1, "PPM na terminal wolnej działki w osadzie 2");
        d("title_3", Material.MAP, "Akt działki — poziom 3", L, Kind.DOC, 0, 1, "PPM na terminal wolnej działki w osadzie 3");
        d("settlement_title", Material.BOOK, "Akt własności osady", L, Kind.DOC, 0, 1, "PPM na tablicy osady — zbierasz 5% podatku|od prania pieniędzy jej mieszkańców");
        d("trailer_kit", Material.CHEST_MINECART, "Przyczepa", C, Kind.KIT, 0, 1, "Budynek: obrona 5, 9 miejsc na bezpieczniki");
        d("workshop_kit", Material.FURNACE_MINECART, "Warsztat", U, Kind.KIT, 0, 1, "Budynek: obrona 10, 15 miejsc na bezpieczniki");
        d("house_kit", Material.HOPPER_MINECART, "Mały dom", E, Kind.KIT, 0, 1, "Budynek: obrona 15, 27 miejsc na bezpieczniki|Wymaga działki poziomu 2");
        d("f_chest", Material.BARREL, "Skrzynia na łup", C, Kind.FURNITURE, 0, 16, "Zwykły schowek — rajd ją opróżni");
        d("f_cabinet", Material.WAXED_COPPER_BLOCK, "Szafa pancerna", E, Kind.FURNITURE, 0, 4, "Podczas rajdu potrzebny klucz uniwersalny");
        d("f_laundry", Material.LOOM, "Pralnia pieniędzy", U, Kind.FURNITURE, 0, 4, "Pierze gotówkę na konto, także offline");
        d("f_grow", Material.SOUL_SAND, "Grządka brodawek", U, Kind.FURNITURE, 0, 16, "6 krzaków, każdy daje 2–4 worki");
        d("f_reactor", Material.BREWING_STAND, "Reaktor", E, Kind.FURNITURE, 0, 4, "Zamienia kanister odczynnika w 4 porcje kryształów|Wymaga działki poziomu 2");
        d("f_workbench", Material.FLETCHING_TABLE, "Stół kontrabandy", U, Kind.FURNITURE, 0, 4, "Przepakowuje skrzynię kontrabandy w 30 minut");
        d("up_fan", Material.FEATHER, "Wentylator", U, Kind.TOOL, 0, 16, "Grządka rośnie 12% szybciej");
        d("up_pump", Material.PRISMARINE_CRYSTALS, "Pompa wody", U, Kind.TOOL, 0, 16, "Grządka rośnie 14% szybciej");
        d("up_lamp", Material.GLOWSTONE_DUST, "Lampa UV", E, Kind.TOOL, 0, 16, "Grządka rośnie 24% szybciej");
    }

    static Def def(String id) { return DEFS.get(id); }

    static ItemStack of(String id) { return of(id, 1); }

    static ItemStack of(String id, int n) {
        Def d = DEFS.get(id);
        if (d == null) throw new IllegalArgumentException("Nieznany przedmiot: " + id);
        return build(d, n, null, d.kind == Kind.GAUGE ? 0L : null);
    }

    /** Klucz przypisany do konkretnego celu. */
    static ItemStack key(String id, String target) { return build(DEFS.get(id), 1, target, null); }

    static ItemStack cash(long amount) { return build(DEFS.get("cash"), 1, null, amount); }

    static ItemStack sized(String id, long amount) { return build(DEFS.get(id), 1, null, amount); }

    private static ItemStack build(Def d, int n, String data, Long amount) {
        ItemStack it = new ItemStack(d.mat, n);
        ItemMeta m = it.getItemMeta();
        String name = d.rarity.color + d.name;
        List<String> lore = new ArrayList<>();
        if (amount != null) {
            switch (d.id) {
                case "cash", "chips" -> name += " <white>" + Msg.money(amount);
                case "goods" -> lore.add("<gray>Wartość: <green>" + Msg.money(amount));
                default -> lore.add("<gray>Napełnienie: <yellow>" + amount + "<gray>/" + gaugeMax(d.id));
            }
            m.getPersistentDataContainer().set(AMOUNT, PersistentDataType.LONG, amount);
        }
        if (data != null) {
            var t = Targets.get(data);
            lore.add("<gray>Pasuje do: <white>" + (t == null ? data : t.name()));
            m.getPersistentDataContainer().set(DATA, PersistentDataType.STRING, data);
        }
        if (!d.lore.isEmpty()) for (String s : d.lore.split("\\|")) lore.add("<gray>" + s);
        if (d.value > 0 && (d.kind == Kind.LOOT || d.kind == Kind.CARGO || d.kind == Kind.KEY || d.kind == Kind.GAUGE))
            lore.add("<gray>Wartość: <green>" + Msg.money(d.value));
        if (d.kind != Kind.SYSTEM && d.kind != Kind.CASH) lore.add(d.rarity.color + d.rarity.label);
        m.itemName(Msg.flat(name));
        m.lore(lore.stream().map(Msg::flat).toList());
        m.getPersistentDataContainer().set(ID, PersistentDataType.STRING, d.id);
        m.setMaxStackSize(d.max);
        m.addItemFlags(ItemFlag.values());
        model(m, d.id);
        if (m instanceof LeatherArmorMeta l) l.setColor(d.id.equals("mask") ? Color.fromRGB(0x15151a) : Color.fromRGB(0x3b4a3a));
        it.setItemMeta(m);
        return it;
    }

    static void model(ItemMeta m, String model) {
        var c = m.getCustomModelDataComponent();
        c.setStrings(List.of("robrun:" + model));
        m.setCustomModelDataComponent(c);
    }

    /** Ikona do menu: wygląd przedmiotu, ale bez znacznika, więc nie da się go użyć. */
    static ItemStack icon(ItemStack base, String name, String... lore) {
        ItemStack it = base.clone();
        it.editMeta(m -> {
            m.getPersistentDataContainer().remove(ID);
            m.itemName(Msg.flat(name));
            m.displayName(null);
            m.lore(java.util.Arrays.stream(lore).map(s -> Msg.flat("<gray>" + s)).toList());
            m.addItemFlags(ItemFlag.values());
        });
        return it;
    }

    static ItemStack icon(Material mat, String name, String... lore) { return icon(new ItemStack(mat), name, lore); }

    static ItemStack icon(String id, String name, String... lore) { return icon(of(id), name, lore); }

    static String id(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) return null;
        return it.getPersistentDataContainer().get(ID, PersistentDataType.STRING);
    }

    static boolean is(ItemStack it, String id) { return id.equals(id(it)); }

    static Kind kind(ItemStack it) {
        String id = id(it);
        if (id == null) return null;
        if (id.startsWith("gun:")) return Kind.WEAPON;
        Def d = DEFS.get(id);
        return d == null ? null : d.kind;
    }

    static long amount(ItemStack it) {
        Long v = it == null || it.isEmpty() ? null : it.getPersistentDataContainer().get(AMOUNT, PersistentDataType.LONG);
        return v == null ? 0 : v;
    }

    static String data(ItemStack it) {
        return it == null || it.isEmpty() ? null : it.getPersistentDataContainer().get(DATA, PersistentDataType.STRING);
    }

    static int gaugeMax(String id) { return id.equals("deposit_keys") ? 60 : 100; }

    static boolean full(ItemStack it) {
        String id = id(it);
        return id != null && amount(it) >= gaugeMax(id);
    }

    /** Ile da za to paser (bez premii za rozgłos). 0 = nie kupuje. */
    static long sellValue(ItemStack it) {
        Kind k = kind(it);
        if (k == null) return 0;
        String id = id(it);
        if (id.equals("goods")) return amount(it);
        Def d = DEFS.get(id);
        return switch (k) {
            case LOOT, KEY -> d.value * it.getAmount();
            case GAUGE -> d.value * amount(it) / gaugeMax(id);
            default -> 0;
        };
    }

    // ------------------------------------------------------------------ torba i gotówka

    /** Torba to górna część ekwipunku: 18 miejsc, po ulepszeniu 27. Pasek i zbroja to sprzęt. */
    static final int BAG_FROM = 9;

    static int bagTo(Player p) { return RobRunPlugin.get().profile(p).bigBag ? 35 : 26; }

    static void give(Player p, ItemStack... stacks) {
        for (ItemStack s : stacks) {
            if (s == null || s.isEmpty()) continue;
            if (is(s, "cash") || is(s, "chips")) { addMoney(p, id(s), amount(s)); continue; }
            ItemStack rest = s.clone();
            PlayerInventory inv = p.getInventory();
            boolean gear = switch (kind(rest)) {
                case null -> false;
                case WEAPON, AMMO, TOOL, SYSTEM -> true;
                default -> false;
            };
            if (gear) fill(inv, rest, 0, 8);
            fill(inv, rest, BAG_FROM, bagTo(p));
            if (!gear) fill(inv, rest, 0, 8);
            if (!rest.isEmpty()) {
                p.getWorld().dropItem(p.getLocation(), rest).setPickupDelay(20);
                p.sendActionBar(Msg.mm("<red>Torba jest pełna! Coś spadło na ziemię."));
            }
        }
    }

    private static void fill(PlayerInventory inv, ItemStack rest, int from, int to) {
        for (int pass = 0; pass < 2; pass++)
            for (int i = from; i <= to && !rest.isEmpty(); i++) {
                ItemStack at = inv.getItem(i);
                if (pass == 0 && at != null && at.isSimilar(rest)) {
                    int move = Math.min(rest.getAmount(), at.getMaxStackSize() - at.getAmount());
                    if (move <= 0) continue;
                    at.setAmount(at.getAmount() + move);
                    rest.setAmount(rest.getAmount() - move);
                } else if (pass == 1 && (at == null || at.isEmpty())) {
                    inv.setItem(i, rest.clone());
                    rest.setAmount(0);
                }
            }
    }

    static boolean bagFull(Player p) {
        for (int i = BAG_FROM; i <= bagTo(p); i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (it == null || it.isEmpty()) return false;
        }
        return true;
    }

    static long money(Player p, String id) {
        long sum = 0;
        for (ItemStack it : p.getInventory().getContents()) if (is(it, id)) sum += amount(it);
        return sum;
    }

    static long cashOf(Player p) { return money(p, "cash"); }

    static void addCash(Player p, long v) { addMoney(p, "cash", v); }

    static void addMoney(Player p, String id, long v) {
        PlayerInventory inv = p.getInventory();
        long total = v;
        int slot = -1;
        for (int i = 0; i < inv.getSize(); i++)
            if (is(inv.getItem(i), id)) {
                total += amount(inv.getItem(i));
                if (slot < 0) slot = i; else inv.setItem(i, null);
            }
        if (slot < 0) {
            ItemStack one = sized(id, total);
            fill(inv, one, BAG_FROM, bagTo(p));
            if (!one.isEmpty()) fill(inv, one, 0, 8);
            if (!one.isEmpty()) p.getWorld().dropItem(p.getLocation(), one);
        } else inv.setItem(slot, total <= 0 ? null : sized(id, total));
    }

    static boolean takeCash(Player p, long v) { return takeMoney(p, "cash", v); }

    static boolean takeMoney(Player p, String id, long v) {
        if (v < 0 || money(p, id) < v) return false;
        if (v > 0) addMoney(p, id, -v);
        return true;
    }

    static int count(Player p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (is(it, id)) n += it.getAmount();
        return n;
    }

    static boolean take(Player p, String id, int n) {
        if (count(p, id) < n) return false;
        for (ItemStack it : p.getInventory().getContents()) {
            if (n == 0) break;
            if (!is(it, id)) continue;
            int t = Math.min(n, it.getAmount());
            it.setAmount(it.getAmount() - t);
            n -= t;
        }
        return true;
    }

    static boolean hasKey(Player p, String id, String target) {
        for (ItemStack it : p.getInventory().getContents()) if (is(it, id) && target.equals(data(it))) return true;
        return false;
    }

    static boolean takeKey(Player p, String id, String target) {
        for (ItemStack it : p.getInventory().getContents())
            if (is(it, id) && target.equals(data(it))) {
                it.setAmount(it.getAmount() - 1);
                return true;
            }
        return false;
    }

    static boolean takeFull(Player p, String id, int n) {
        List<Integer> slots = new ArrayList<>();
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize() && slots.size() < n; i++)
            if (is(inv.getItem(i), id) && full(inv.getItem(i))) slots.add(i);
        if (slots.size() < n) return false;
        slots.forEach(i -> inv.setItem(i, null));
        return true;
    }

    /** Dolewa do pierwszego niepełnego miernika; zwraca nowy stan albo -1, gdy gracz takiego nie ma. */
    static long charge(Player p, String id, long add) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (!is(it, id) || full(it)) continue;
            long v = Math.min(gaugeMax(id), amount(it) + add);
            inv.setItem(i, sized(id, v));
            return v;
        }
        return -1;
    }

    /** Czy to zawartość „torby”, czyli to, co zabiera policja. */
    static boolean isBagContent(int slot, ItemStack it) {
        Kind k = kind(it);
        if (k == Kind.SYSTEM) return false;
        if (slot >= 9 && slot <= 35) return true;
        return k == Kind.LOOT || k == Kind.CASH || k == Kind.CHIP || k == Kind.KEY;
    }
}
