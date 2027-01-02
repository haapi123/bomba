package pl.robrun;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Telefon: główne menu gracza, mapa celów, ekipa i przewodnik. */
final class Phone {
    private final RobRunPlugin plugin;

    Phone(RobRunPlugin plugin) { this.plugin = plugin; }

    void open(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.helpless()) return;
        Menu m = new Menu(p, "Telefon", 3);
        m.set(10, switch (pr.role) {
            case CIVILIAN -> Items.icon("mask", "<red>Załóż kominiarkę", "Stajesz się przestępcą, aż opuścisz miasto", "Skrót: Shift + F");
            case CRIMINAL -> Items.icon(Material.WHITE_BANNER, "<yellow>Poddaj się", "Tracisz torbę, zachowujesz sprzęt");
            case POLICE -> Items.icon("police_menu", "<blue>Panel policjanta");
            default -> Items.icon(Material.DEAD_BUSH, "<gold>Jesteś banitą", "Na pustyni nie ma prawa ani policji");
        }, c -> {
            p.closeInventory();
            switch (pr.role) {
                case CIVILIAN -> plugin.law.mask(p);
                case CRIMINAL -> plugin.law.surrender(p);
                case POLICE -> plugin.police.menu(p);
                default -> {}
            }
        });
        m.set(11, Items.icon(Material.FILLED_MAP, "<aqua>Mapa celów", "Wybierz miejsce, a strzałka pokaże drogę"), c -> map(p));
        m.set(12, Items.icon(Material.PLAYER_HEAD, "<green>Ekipa", "Do 3 osób. Solo zaczyna z rozgłosem 4, duet 2, trójka 1"), c -> party(p));
        m.set(13, Items.icon(Material.MINECART, "<yellow>Moje auto", "Pokazuje, gdzie stoi"), c -> {
            p.closeInventory();
            var car = plugin.cars.byOwner.get(p.getUniqueId());
            if (car == null) Msg.send(p, "Nie masz auta na mieście. Weź darmowe z terminala parkingowego <blue><b>P</b></blue>.");
            else plugin.hud.waypoint(p, car.base.getLocation(), car.def.name());
        });
        m.set(14, Items.icon(Material.OAK_DOOR, "<gold>Dom", "Droga do bazy. W trakcie rajdu przenosi pod dom"), c -> { p.closeInventory(); plugin.bases.defend(p); });
        long left = plugin.wipe.left() / 1000;
        m.set(15, Items.icon(Material.GOLDEN_HELMET, "<gold>Autorytet: " + pr.years + " " + Hud.years(pr.years), "Napady: <white>" + pr.robberies, "Aresztowania: <white>" + pr.arrests,
                "Udane rajdy: <white>" + pr.raids, left < 0 ? "Rajd federalny: wyłączony" : "Rajd federalny za: <red>" + Msg.time(left), "Majątek teraz da ci <gold>+" + Rules.jailYears(plugin.wipe.assets(p, pr)) + " lat"), null);
        m.set(16, Items.icon(Material.KNOWLEDGE_BOOK, "<white>Jak grać?"), c -> help(p));
        m.open();
    }

    private void map(Player p) {
        Menu m = new Menu(p, "Mapa celów", 6);
        int i = 0;
        for (Targets.Target t : Targets.ALL.values()) {
            Point sign = plugin.points.of(Point.Type.SIGN).stream().filter(s -> s.data().equals(t.id())).findFirst().orElse(null);
            if (sign == null) continue;
            var st = plugin.robbery.states.get(t.id());
            String needs = String.join("", t.plan().rows());
            StringBuilder tools = new StringBuilder();
            if (needs.contains("s")) tools.append("klucz do sejfu, ");
            if (needs.contains("K")) tools.append("klucz do pokoju, ");
            if (needs.contains("X")) tools.append("karta dostępu, ");
            if (needs.contains("S")) tools.append("mini wiertło ×").append(needs.chars().filter(x -> x == 'S').count()).append(", ");
            if (needs.contains("T")) tools.append("pendrive, ");
            if (needs.contains("P")) tools.append("diamentowy nóż, ");
            if (needs.contains("V")) tools.append("wiertło do skarbca, ");
            if (needs.contains("I")) tools.append("identyfikator, ");
            Material icon = switch (t.size()) { case SMALL -> Material.WHITE_CONCRETE; case MEDIUM -> Material.LIGHT_BLUE_CONCRETE; case LARGE -> Material.YELLOW_CONCRETE; case HOUSE -> Material.LIME_CONCRETE; };
            m.set(i++, Items.icon(icon, "<white>" + t.name(), Layout.DISTRICTS[t.col() / 2], "Przyda się: <white>wytrych" + (tools.isEmpty() ? "" : ", " + tools.substring(0, tools.length() - 2)),
                    st.resetAt > 0 ? "<red>Niedawno obrabowany" : "<green>Gotowy"), c -> go(p, sign, t.name()));
        }
        Object[][] places = {{Point.Type.FENCE, Material.EMERALD, "Paser"}, {Point.Type.SMUGGLER, Material.BARREL, "Przemytnik"}, {Point.Type.ATM, Material.DISPENSER, "Bankomat"},
                {Point.Type.PARKING, Material.LECTERN, "Parking"}, {Point.Type.LENNY, Material.GOLD_INGOT, "Lenny"}, {Point.Type.POLICE_DESK, Material.BLUE_BANNER, "Komisariat"}, {Point.Type.BANKER, Material.BOOK, "Kasa banku"}};
        int slot = 45;
        for (Object[] o : places) m.set(slot++, Items.icon((Material) o[1], "<yellow>Najbliższy: " + o[2]), c -> {
            var l = p.getLocation();
            plugin.points.of((Point.Type) o[0]).stream().min(java.util.Comparator.comparingDouble(x -> x.center(l.getWorld()).distance(l))).ifPresent(x -> go(p, x, (String) o[2]));
        });
        m.set(53, Items.icon(Material.BARRIER, "<red>Wyłącz strzałkę"), c -> { plugin.hud.clearWaypoint(p); p.closeInventory(); });
        m.open();
    }

    private void go(Player p, Point pt, String name) {
        p.closeInventory();
        plugin.hud.waypoint(p, pt.center(plugin.world()).add(0, 0, 2), name);
        Msg.send(p, "Cel: <white>" + name + "</white>. Strzałka jest na tablicy po prawej.");
    }

    void party(Player p) {
        Menu m = new Menu(p, "Ekipa", 6);
        int i = 0;
        for (Player o : plugin.players()) {
            if (o == p || i >= 45) continue;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            head.editMeta(org.bukkit.inventory.meta.SkullMeta.class, s -> s.setOwningPlayer(o));
            boolean mine = plugin.groups.sameParty(p, o);
            m.set(i++, Items.icon(head, (mine ? "<green>" : "<white>") + o.getName(), mine ? "W twojej ekipie" : "<yellow>Kliknij, aby zaprosić"), mine ? null : c -> { p.closeInventory(); plugin.groups.invite(p, o); });
        }
        m.set(49, Items.icon(Material.LIME_DYE, "<green>Przyjmij zaproszenie"), c -> { p.closeInventory(); plugin.groups.accept(p); });
        m.set(51, Items.icon(Material.RED_DYE, "<red>Opuść ekipę"), c -> { p.closeInventory(); plugin.groups.leave(p, false); });
        m.open();
    }

    void help(Player p) {
        p.closeInventory();
        for (String s : new String[]{
                "<gold><b>Jak grać w ROB RUN</b>",
                "<yellow>1.</yellow> Przy motelu stoi terminal <blue><b>P</b></blue> — weź darmowe auto i jedź przez most do Looty Bay.",
                "<yellow>2.</yellow> Wjeżdżasz jako <white>cywil</white>: nic ci nie zabiorą, możesz rozejrzeć się po celach.",
                "<yellow>3.</yellow> <white>Shift + F</white> zakłada kominiarkę. Nie zdejmiesz jej do wyjazdu z miasta.",
                "<yellow>4.</yellow> Rozbrój <red>panel alarmu</red>, celuj bronią w pracowników, żeby nie zadzwonili po policję, i czyść szafki, kasy oraz sejfy.",
                "<yellow>5.</yellow> Łup sprzedaj <green>paserowi</green> ($). Im wyższy rozgłos, tym wyższa premia — do 50%.",
                "<yellow>6.</yellow> Ucieknij przez most. Złapany tracisz torbę; zabity tracisz wszystko. Możesz się poddać albo zaproponować łapówkę z konta.",
                "<yellow>7.</yellow> Załóż konto w banku (5 000 $), pierz forsę u Lenny'ego, kup działkę i zbuduj bazę na pustyni.",
                "<yellow>8.</yellow> Co 7 dni <red>rajd federalny</red> zabiera wszystko i zamienia majątek w lata odsiadki = autorytet."})
            p.sendMessage(Msg.mm("<gray>" + s));
    }
}
