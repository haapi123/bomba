package pl.robrun;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.type.Door;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** Działki, budynki z bezpiecznikami, meble produkcyjne i rajdy na cudze bazy. */
final class Bases {
    record Building(String id, String name, Plans.Plan plan, String style, int defence, int slots, int level) {}

    static final Map<String, Building> BUILDINGS = Map.of(
            "trailer", new Building("trailer", "Przyczepa", Plans.TRAILER, "trailer", 5, 9, 1),
            "workshop", new Building("workshop", "Warsztat", Plans.WORKSHOP, "workshop", 10, 15, 1),
            "house", new Building("house", "Mały dom", Plans.HOUSE, "house", 15, 27, 2));

    private static final class Furn implements InventoryHolder {
        String type;
        int x, y, z;
        long amount, clean, since;
        final Set<String> ups = new HashSet<>();
        Inventory inv;
        boolean unlocked;

        @Override public Inventory getInventory() { return inv; }

        void storage() {
            inv = Bukkit.createInventory(this, type.equals("f_cabinet") ? 27 : 54, Msg.mm(Items.def(type).name()));
        }
    }

    private static final class Data {
        final Layout.Plot plot;
        UUID owner;
        String ownerName, building;
        final List<String> fuses = new ArrayList<>();
        final List<Furn> furniture = new ArrayList<>();
        final Set<Long> placed = new HashSet<>();
        int damage;
        long damagedAt, breachedUntil, raidUntil;

        Data(Layout.Plot p) { plot = p; }

        int fullDefence() {
            return building == null ? 0 : Rules.defence(BUILDINGS.get(building).defence, fuses.stream().map(Bases::power).toList());
        }

        int defence() { return Math.max(0, fullDefence() - damage); }

        boolean breached() { return breachedUntil > System.currentTimeMillis(); }
    }

    private final RobRunPlugin plugin;
    private final File file;
    private final Data[] plots = Layout.PLOTS.stream().map(Data::new).toArray(Data[]::new);
    private final Map<Integer, UUID> settlementOwner = new HashMap<>();

    Bases(RobRunPlugin plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "bases.yml");
        load();
        plugin.timer(100, this::tick);
    }

    static int power(String id) { return switch (id.charAt(id.length() - 1)) { case 'l' -> 5; case 'e' -> 3; default -> 1; }; }

    private static long key(int x, int y, int z) { return (long) (x + 4096) << 32 | (long) (z + 4096) << 12 | (y + 64); }

    // ------------------------------------------------------------------ uprawnienia

    private Data of(Player p) {
        for (Data d : plots) if (p.getUniqueId().equals(d.owner)) return d;
        return null;
    }

    int level(Player p) {
        Data d = of(p);
        return d == null ? 0 : d.plot.settlement() + 1;
    }

    Location home(Player p) {
        Data d = of(p);
        return d == null ? null : new Location(plugin.world(), d.plot.x() + 12.5, Layout.Y + 1, d.plot.z() + Layout.PLOT + 2.5, 180, 0);
    }

    boolean raidBlocked(Player p) {
        Data d = of(p);
        return d != null && d.raidUntil > System.currentTimeMillis();
    }

    private boolean allowed(Player p, Data d) {
        if (d.owner == null) return false;
        if (d.owner.equals(p.getUniqueId())) return true;
        return plugin.groups.party(p).stream().anyMatch(m -> m.getUniqueId().equals(d.owner)) || plugin.groups.sameClan(p.getUniqueId(), d.owner);
    }

    private Data at(Block b) {
        Layout.Plot p = Layout.plotAt(b.getX(), b.getZ());
        return p == null ? null : plots[p.id()];
    }

    // ------------------------------------------------------------------ bloki na działce

    /** @return true, jeśli wolno postawić */
    boolean place(Player p, Block b, ItemStack it) {
        Data d = at(b);
        if (d == null || !allowed(p, d)) { Msg.error(p, "Budować możesz tylko na swojej działce."); return false; }
        if (b.getY() > Layout.Y + 20) return false;
        if (Items.kind(it) == Items.Kind.FURNITURE) {
            String id = Items.id(it);
            if (d.building == null) { Msg.error(p, "Najpierw postaw budynek — kliknij terminal działki z zestawem w ręce."); return false; }
            if (id.equals("f_reactor") && d.plot.settlement() < 1) { Msg.error(p, "Reaktor wymaga działki poziomu 2."); return false; }
            if (id.equals("f_grow") && !b.getRelative(0, 1, 0).isEmpty()) { Msg.error(p, "Grządka potrzebuje miejsca nad sobą."); return false; }
            Furn f = new Furn();
            f.type = id; f.x = b.getX(); f.y = b.getY(); f.z = b.getZ();
            if (id.equals("f_chest") || id.equals("f_cabinet")) f.storage();
            if (id.equals("f_grow")) {
                f.since = System.currentTimeMillis();
                plugin.later(1, () -> b.getRelative(0, 1, 0).setType(Material.NETHER_WART, false));
            }
            d.furniture.add(f);
        } else if (Items.id(it) != null) return false;
        d.placed.add(key(b.getX(), b.getY(), b.getZ()));
        return true;
    }

    boolean breakBlock(Player p, Block b) {
        Data d = at(b);
        if (d == null || !allowed(p, d)) return false;
        Furn f = furn(d, b);
        if (f != null) {
            if (f.inv != null && !f.inv.isEmpty()) { Msg.error(p, "Najpierw opróżnij schowek."); return false; }
            if (f.amount > 0 || f.clean > 0) { Msg.error(p, "Najpierw wyjmij to, co jest w środku."); return false; }
            if (d.raidUntil > System.currentTimeMillis()) { Msg.error(p, "Nie podczas rajdu."); return false; }
            d.furniture.remove(f);
            if (f.type.equals("f_grow")) plugin.world().getBlockAt(f.x, f.y + 1, f.z).setType(Material.AIR, false);
            plugin.world().getBlockAt(f.x, f.y, f.z).setType(Material.AIR, false);
            Items.give(p, Items.of(f.type));
            f.ups.forEach(u -> Items.give(p, Items.of(u)));
            d.placed.remove(key(f.x, f.y, f.z));
            return false;
        }
        if (!d.placed.remove(key(b.getX(), b.getY(), b.getZ()))) { p.sendActionBar(Msg.mm("<red>Ścian budynku nie rozbierzesz.")); return false; }
        return true;
    }

    private Furn furn(Data d, Block b) {
        for (Furn f : d.furniture)
            if (f.x == b.getX() && f.z == b.getZ() && (f.y == b.getY() || f.type.equals("f_grow") && f.y + 1 == b.getY())) return f;
        return null;
    }

    /** @return true, jeśli klik został obsłużony */
    boolean interact(Player p, Block b) {
        Data d = at(b);
        if (d == null || d.owner == null) return false;
        boolean mine = allowed(p, d);
        if (b.getBlockData() instanceof Door door) {
            if (!mine && !d.breached()) { p.sendActionBar(Msg.mm("<red>Zamknięte. Złam zabezpieczenia na terminalu działki.")); return true; }
            boolean open = !door.isOpen();
            for (Block x : new Block[]{b, b.getRelative(0, door.getHalf() == Door.Half.TOP ? -1 : 1, 0)})
                if (x.getBlockData() instanceof Door o) { o.setOpen(open); x.setBlockData(o, false); }
            b.getWorld().playSound(b.getLocation(), open ? Sound.BLOCK_IRON_DOOR_OPEN : Sound.BLOCK_IRON_DOOR_CLOSE, 1, 1);
            return true;
        }
        Furn f = furn(d, b);
        if (f == null) return false;
        if (!mine && !d.breached()) { p.sendActionBar(Msg.mm("<red>Zabezpieczenia bazy są aktywne.")); return true; }
        use(p, d, f, mine);
        return true;
    }

    // ------------------------------------------------------------------ meble

    private void use(Player p, Data d, Furn f, boolean mine) {
        switch (f.type) {
            case "f_chest" -> p.openInventory(f.inv);
            case "f_cabinet" -> {
                if (!mine && !f.unlocked) {
                    if (!Items.take(p, "master_key", 1)) { p.sendActionBar(Msg.mm("<red>Potrzebujesz: <white>Klucz uniwersalny")); return; }
                    f.unlocked = true;
                }
                p.openInventory(f.inv);
            }
            case "f_laundry" -> laundry(p, d, f, mine);
            case "f_grow" -> grow(p, f);
            case "f_reactor" -> machine(p, f, "reagent", plugin.getConfig().getInt("production.reactor-minutes", 60), "Reaktor");
            case "f_workbench" -> machine(p, f, "crate", plugin.getConfig().getInt("production.workbench-minutes", 30), "Stół kontrabandy");
            default -> {}
        }
    }

    private void wash(Furn f) {
        long now = System.currentTimeMillis();
        long rate = Math.max(1, plugin.getConfig().getLong("production.laundry-per-minute", 5_000));
        if (f.amount > 0) {
            long done = Math.min(f.amount, (now - f.since) * rate / 60_000);
            if (done <= 0) return;
            f.amount -= done;
            f.clean += done;
        }
        f.since = now;
    }

    private void laundry(Player p, Data d, Furn f, boolean mine) {
        wash(f);
        if (!mine) {
            if (f.amount == 0) { p.sendActionBar(Msg.mm("<gray>Pralka jest pusta.")); return; }
            Items.addCash(p, f.amount);
            Msg.send(p, "Zgarniasz niewypraną gotówkę: <green>" + Msg.money(f.amount));
            f.amount = 0;
            return;
        }
        Profile pr = plugin.profile(p);
        long rate = Math.max(1, plugin.getConfig().getLong("production.laundry-per-minute", 5_000)), cap = 250_000;
        Menu m = new Menu(p, "Pralnia pieniędzy", 3);
        m.set(11, Items.icon("cash", "<yellow>Wrzuć gotówkę", "W praniu: <white>" + Msg.money(f.amount), "Limit: " + Msg.money(cap),
                "Tempo: " + Msg.money(rate) + "/min, działa też offline", f.amount > 0 ? "Koniec za " + Msg.time(f.amount * 60 / rate) : ""), c -> {
            wash(f);
            long v = Math.min(Items.cashOf(p), cap - f.amount);
            if (v > 0 && Items.takeCash(p, v)) { if (f.amount == 0) f.since = System.currentTimeMillis(); f.amount += v; }
            laundry(p, d, f, true);
        });
        m.set(15, Items.icon(Material.EMERALD, "<green>Przelej na konto: " + Msg.money(f.clean), pr.bankOpen ? "Konto: " + Msg.money(pr.bank) : "<red>Nie masz konta w banku"), c -> {
            if (!pr.bankOpen) { Msg.error(p, "Otwórz konto w banku w Looty Bay."); return; }
            wash(f);
            long v = f.clean;
            f.clean = 0;
            UUID lord = settlementOwner.get(d.plot.settlement());
            long tax = lord == null || lord.equals(p.getUniqueId()) ? 0 : v * 5 / 100;
            if (tax > 0) plugin.withProfile(lord, o -> o.bank += tax);
            pr.bank += v - tax;
            if (v > 0) Msg.send(p, "Na konto: <green>" + Msg.money(v - tax) + "</green>" + (tax > 0 ? " (podatek osady " + Msg.money(tax) + ")" : ""));
            laundry(p, d, f, true);
        });
        m.open();
    }

    private long growMillis(Furn f) {
        int speed = (f.ups.contains("up_fan") ? 12 : 0) + (f.ups.contains("up_pump") ? 14 : 0) + (f.ups.contains("up_lamp") ? 24 : 0);
        return Math.max(1, plugin.getConfig().getLong("production.grow-minutes", 60)) * 60_000 * 100 / (100 + speed);
    }

    private void grow(Player p, Furn f) {
        String held = Items.id(p.getInventory().getItemInMainHand());
        if (held != null && held.startsWith("up_")) {
            if (!f.ups.add(held)) { Msg.error(p, "To ulepszenie już tu jest."); return; }
            Items.take(p, held, 1);
            Msg.send(p, "Zamontowano: " + Items.def(held).name());
            return;
        }
        long left = f.since + growMillis(f) - System.currentTimeMillis();
        if (left > 0) { p.sendActionBar(Msg.mm("<yellow>Zbiór za " + Msg.time(left / 1000))); return; }
        plugin.actions.start(p, "Zbierasz brodawki…", 5, () -> {
            if (f.since + growMillis(f) > System.currentTimeMillis()) return;
            f.since = System.currentTimeMillis();
            var r = ThreadLocalRandom.current();
            int u = 0, e = 0, l = 0;
            for (int bush = 0; bush < 6; bush++)
                for (int i = r.nextInt(2, 5); i > 0; i--) { double q = r.nextDouble(); if (q < 0.05) l++; else if (q < 0.25) e++; else u++; }
            if (u > 0) Items.give(p, stacks("wart_u", u));
            if (e > 0) Items.give(p, stacks("wart_e", e));
            if (l > 0) Items.give(p, stacks("wart_l", l));
            age(f, 0);
        });
    }

    private static ItemStack[] stacks(String id, int n) {
        List<ItemStack> out = new ArrayList<>();
        int max = Items.def(id).max();
        for (; n > 0; n -= max) out.add(Items.of(id, Math.min(n, max)));
        return out.toArray(ItemStack[]::new);
    }

    private void machine(Player p, Furn f, String input, int minutes, String name) {
        long now = System.currentTimeMillis();
        if (f.amount == 0) {
            Profile pr = plugin.profile(p);
            if (!Items.is(pr.cargo, input)) { p.sendActionBar(Msg.mm("<red>Przynieś na plecach: <white>" + Items.def(input).name())); return; }
            plugin.cargo.take(p);
            f.amount = 1;
            f.since = now;
            Msg.send(p, name + " pracuje. Gotowe za " + minutes + " min — możesz wyjść z gry.");
            return;
        }
        long left = f.since + minutes * 60_000L - now;
        if (left > 0) { p.sendActionBar(Msg.mm("<yellow>Gotowe za " + Msg.time(left / 1000))); return; }
        f.amount = 0;
        if (input.equals("crate")) Items.give(p, Items.of("premium_crate"));
        else for (int i = 0; i < 4; i++) {
            double q = Math.random();
            Items.give(p, Items.of(q < 0.07 ? "crystal_l" : q < 0.3 ? "crystal_e" : "crystal_u"));
        }
        p.playSound(p, Sound.BLOCK_BREWING_STAND_BREW, 1, 1);
    }

    private void age(Furn f, int age) {
        Block b = plugin.world().getBlockAt(f.x, f.y + 1, f.z);
        if (b.getType() != Material.NETHER_WART) b.setType(Material.NETHER_WART, false);
        Ageable a = (Ageable) b.getBlockData();
        if (a.getAge() != age) { a.setAge(age); b.setBlockData(a, false); }
    }

    // ------------------------------------------------------------------ terminal działki

    void terminal(Player p, int id) {
        Data d = plots[id];
        ItemStack hand = p.getInventory().getItemInMainHand();
        String held = Items.id(hand);
        int level = d.plot.settlement() + 1;
        if (d.owner == null) {
            if (held != null && held.startsWith("title_")) {
                if (!held.equals("title_" + level)) { Msg.error(p, "Ta działka wymaga aktu poziomu " + level + "."); return; }
                Data old = of(p);
                if (old != null && !old.furniture.isEmpty()) { Msg.error(p, "Masz już działkę z meblami. Najpierw je zabierz."); return; }
                if (old != null) release(old);
                hand.setAmount(hand.getAmount() - 1);
                d.owner = p.getUniqueId();
                d.ownerName = p.getName();
                Msg.title(p, "<green>TWOJA DZIAŁKA", "<gray>" + Layout.SETTLEMENTS[d.plot.settlement()] + ", nr " + (id + 1), 3);
                save();
            } else Msg.send(p, "Wolna działka nr " + (id + 1) + " w osadzie " + Layout.SETTLEMENTS[d.plot.settlement()] + ". Kup u Lenny'ego <white>akt działki poziomu "
                    + level + "</white> i kliknij z nim ten terminal.");
            return;
        }
        if (!allowed(p, d)) { raidMenu(p, d); return; }
        if (held != null && held.endsWith("_kit")) {
            Building b = BUILDINGS.get(held.substring(0, held.length() - 4));
            if (b.level > level) { Msg.error(p, b.name + " wymaga działki poziomu " + b.level + "."); return; }
            if (!d.furniture.isEmpty() || !d.fuses.isEmpty()) { Msg.error(p, "Najpierw zabierz meble i bezpieczniki z obecnego budynku."); return; }
            hand.setAmount(hand.getAmount() - 1);
            CityBuilder.clearPlot(plugin.world(), d.plot);
            d.placed.clear();
            new CityBuilder(plugin.world(), plugin.points).building(b.plan, d.plot.x() + (Layout.PLOT - b.plan.width()) / 2, d.plot.z() + 4, b.style, null);
            d.building = b.id;
            d.damage = 0;
            p.playSound(p, Sound.BLOCK_ANVIL_USE, 1, 0.8f);
            Msg.send(p, "<green>" + b.name + " stoi!</green> Włóż bezpieczniki na terminalu i ustaw meble w środku.");
            save();
            return;
        }
        ownerMenu(p, d);
    }

    private void ownerMenu(Player p, Data d) {
        Building b = d.building == null ? null : BUILDINGS.get(d.building);
        Menu m = new Menu(p, "Działka nr " + (d.plot.id() + 1), 6);
        m.set(4, Items.icon(Material.SHIELD, b == null ? "<yellow>Brak budynku" : "<aqua>" + b.name + " — obrona " + d.defence() + "/" + d.fullDefence(),
                b == null ? "Kup zestaw u Lenny'ego i kliknij z nim terminal" : "Epickich dekoderów do złamania: " + Rules.decodersNeeded(Math.max(1, d.defence()), 3),
                d.breached() ? "<red>ZABEZPIECZENIA ZŁAMANE! Jeszcze " + Msg.time((d.breachedUntil - System.currentTimeMillis()) / 1000) : "",
                d.damage > 0 ? "<yellow>Kliknij, aby naprawić (" + Msg.money(d.damage * 1000L) + ")" : ""), d.damage == 0 || d.breached() ? null : c -> {
            if (plugin.market.pay(p, d.damage * 1000L)) { d.damage = 0; Msg.send(p, "Zabezpieczenia naprawione."); }
            ownerMenu(p, d);
        });
        if (b != null) for (int i = 0; i < b.slots; i++) {
            int n = i;
            if (i < d.fuses.size()) m.set(9 + i, Items.icon(d.fuses.get(i), Items.def(d.fuses.get(i)).rarity().color + Items.def(d.fuses.get(i)).name(), "+" + power(d.fuses.get(i)) + " do obrony",
                    "<yellow>Kliknij, aby wyjąć"), c -> {
                if (d.raidUntil > System.currentTimeMillis() || n >= d.fuses.size()) return;
                Items.give(p, Items.of(d.fuses.remove(n)));
                ownerMenu(p, d);
            });
            else m.set(9 + i, Items.icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "<gray>Puste gniazdo", "Kliknij, aby włożyć najlepszy bezpiecznik"), c -> {
                for (String f : new String[]{"fuse_l", "fuse_e", "fuse_u"})
                    if (Items.take(p, f, 1)) { d.fuses.add(f); p.playSound(p, Sound.BLOCK_COMPARATOR_CLICK, 1, 1.4f); ownerMenu(p, d); return; }
                Msg.error(p, "Nie masz bezpieczników. Szukaj ich w sejfach.");
            });
        }
        if (p.getUniqueId().equals(d.owner)) m.set(53, Items.icon(Material.BARRIER, "<red>Porzuć działkę", "Musi być pusta. Budynek i akt przepadają!", "<yellow>Shift + klik"), c -> {
            if (!c.isShiftClick()) return;
            if (!d.furniture.isEmpty() || !d.fuses.isEmpty()) { Msg.error(p, "Najpierw zabierz meble i bezpieczniki."); return; }
            p.closeInventory();
            release(d);
            save();
        });
        m.open();
    }

    private void release(Data d) {
        CityBuilder.clearPlot(plugin.world(), d.plot);
        d.owner = null; d.ownerName = null; d.building = null;
        d.fuses.clear(); d.furniture.clear(); d.placed.clear();
        d.damage = 0; d.breachedUntil = d.raidUntil = 0;
    }

    // ------------------------------------------------------------------ rajd

    private void raidMenu(Player p, Data d) {
        if (d.building == null) { Msg.send(p, "Działka gracza <white>" + d.ownerName + "</white>. Nic tu nie stoi."); return; }
        Menu m = new Menu(p, "Baza: " + d.ownerName, 3);
        int def = d.defence();
        m.set(11, Items.icon(Material.SHIELD, "<red>Obrona: " + def + "/" + d.fullDefence(), BUILDINGS.get(d.building).name,
                "Potrzeba dekoderów: " + Rules.decodersNeeded(def, 1) + " zwykłych / " + Rules.decodersNeeded(def, 3) + " epickich / " + Rules.decodersNeeded(def, 5) + " legendarnych"), null);
        m.set(15, d.breached() ? Items.icon(Material.IRON_DOOR, "<green>Zabezpieczenia złamane!", "Drzwi otwarte jeszcze " + Msg.time((d.breachedUntil - System.currentTimeMillis()) / 1000))
                : Items.icon("decoder_e", "<gold><b>Złam zabezpieczenia", "Zużywa dekodery od najsłabszego", "Każdy trwa " + plugin.getConfig().getInt("raid.decoder-seconds", 12) + " s",
                "<red>Właściciel dostanie alarm!"), d.breached() ? null : c -> { p.closeInventory(); breach(p, d); });
        m.open();
    }

    private void breach(Player p, Data d) {
        if (d.breached() || d.owner == null || d.building == null) return;
        if (plugin.profile(p).role != Role.OUTLAW) return;
        String id = Items.count(p, "decoder_u") > 0 ? "decoder_u" : Items.count(p, "decoder_e") > 0 ? "decoder_e" : Items.count(p, "decoder_l") > 0 ? "decoder_l" : null;
        if (id == null) { Msg.error(p, "Skończyły ci się dekodery. Zabezpieczenia trzymają: " + d.defence() + " pkt."); return; }
        alarm(d, "<red>Ktoś włamuje się do twojej bazy!", false);
        plugin.actions.start(p, "Dekoder pracuje… (obrona " + d.defence() + ")", plugin.getConfig().getDouble("raid.decoder-seconds", 12), () -> {
            if (d.breached() || d.building == null || !Items.take(p, id, 1)) return;
            d.damage += power(id);
            d.damagedAt = System.currentTimeMillis();
            Location t = new Location(plugin.world(), d.plot.x() + 12.5, Layout.Y + 2.5, d.plot.z() + Layout.PLOT + 1);
            t.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, t, 20, 0.3, 0.3, 0.2, 0.1);
            t.getWorld().playSound(t, Sound.BLOCK_BEACON_DEACTIVATE, 1, 1.5f);
            if (d.defence() > 0) { breach(p, d); return; }
            long now = System.currentTimeMillis();
            d.breachedUntil = now + plugin.getConfig().getInt("raid.open-minutes", 6) * 60_000L;
            d.raidUntil = now + (plugin.getConfig().getInt("raid.open-minutes", 6) + 1) * 60_000L;
            d.furniture.forEach(f -> f.unlocked = false);
            plugin.profile(p).raids++;
            t.getWorld().playSound(t, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.BLOCKS, 3, 1.2f);
            for (Player m : plugin.groups.party(p)) Msg.title(m, "<green>BAZA OTWARTA", "<gray>Masz " + Msg.time((d.breachedUntil - now) / 1000) + " na wyniesienie łupu", 3);
            alarm(d, "<red><b>Zabezpieczenia twojej bazy padły!</b></red> Możesz odrodzić się w domu: <white>/rr dom", true);
        });
    }

    private void alarm(Data d, String text, boolean loud) {
        long now = System.currentTimeMillis();
        if (!loud && now - d.damagedAt < 30_000) return;
        d.damagedAt = now;
        for (Player o : plugin.players())
            if (o.getUniqueId().equals(d.owner) || plugin.groups.sameClan(o.getUniqueId(), d.owner)) {
                Msg.send(o, text);
                o.playSound(o, Sound.BLOCK_BELL_RESONATE, 1, 1);
            }
    }

    /** Obrońca może stanąć pod domem w trakcie rajdu. */
    void defend(Player p) {
        Profile pr = plugin.profile(p);
        Location h = home(p);
        if (h == null) { Msg.error(p, "Nie masz działki."); return; }
        if (!raidBlocked(p)) { plugin.hud.waypoint(p, h, "Dom"); Msg.send(p, "Zaznaczono drogę do domu."); return; }
        if (pr.role != Role.OUTLAW || pr.helpless() || pr.combatUntil > System.currentTimeMillis() || pr.cargo != null) { Msg.error(p, "Nie możesz teraz wrócić do bazy."); return; }
        p.teleport(h);
    }

    // ------------------------------------------------------------------ osady

    void settlement(Player p, int s) {
        UUID lord = settlementOwner.get(s);
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (lord == null && Items.is(hand, "settlement_title")) {
            Data d = of(p);
            if (d == null || d.plot.settlement() != s) { Msg.error(p, "Musisz mieć działkę w tej osadzie."); return; }
            hand.setAmount(hand.getAmount() - 1);
            settlementOwner.put(s, p.getUniqueId());
            for (Player o : plugin.players()) Msg.send(o, "<gold>" + p.getName() + "</gold> przejmuje osadę <white>" + Layout.SETTLEMENTS[s] + "</white>!");
            save();
            return;
        }
        long free = java.util.Arrays.stream(plots).filter(d -> d.plot.settlement() == s && d.owner == null).count();
        Msg.send(p, "<gold>" + Layout.SETTLEMENTS[s] + "</gold>: poziom " + (s + 1) + ", wolnych działek " + free + "/6, właściciel: <white>"
                + (lord == null ? "brak" : java.util.Objects.requireNonNullElse(Bukkit.getOfflinePlayer(lord).getName(), "?")));
    }

    // ------------------------------------------------------------------ czas i zapis

    private void tick() {
        long now = System.currentTimeMillis();
        for (Data d : plots) {
            if (d.owner == null) continue;
            if (d.breachedUntil > 0 && !d.breached()) {
                d.breachedUntil = 0;
                d.damage = 0;
                for (Furn f : d.furniture) if (f.inv != null) List.copyOf(f.inv.getViewers()).forEach(v -> { if (v instanceof Player p && !allowed(p, d)) p.closeInventory(); });
            }
            // nieudany rajd: system sam się łata po 2 minutach spokoju
            if (d.damage > 0 && !d.breached() && now - d.damagedAt > 120_000) d.damage = 0;
            for (Furn f : d.furniture)
                if (f.type.equals("f_grow")) age(f, (int) Math.clamp((now - f.since) * 3 / growMillis(f), 0, 3));
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        settlementOwner.forEach((s, u) -> y.set("settlements." + s, u.toString()));
        for (Data d : plots) {
            if (d.owner == null) continue;
            String k = "plots." + d.plot.id() + ".";
            y.set(k + "owner", d.owner.toString()); y.set(k + "name", d.ownerName); y.set(k + "building", d.building);
            y.set(k + "fuses", d.fuses); y.set(k + "damage", d.damage); y.set(k + "breached", d.breachedUntil); y.set(k + "raid", d.raidUntil);
            y.set(k + "placed", List.copyOf(d.placed));
            int i = 0;
            for (Furn f : d.furniture) {
                String n = k + "furniture." + i++ + ".";
                y.set(n + "type", f.type); y.set(n + "pos", List.of(f.x, f.y, f.z));
                y.set(n + "amount", f.amount); y.set(n + "clean", f.clean); y.set(n + "since", f.since); y.set(n + "ups", List.copyOf(f.ups));
                if (f.inv != null) y.set(n + "items", ItemStack.serializeItemsAsBytes(f.inv.getContents()));
            }
        }
        try { y.save(file); } catch (IOException e) { plugin.getLogger().severe("bases.yml: " + e); }
    }

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var s = y.getConfigurationSection("settlements");
        if (s != null) for (String k : s.getKeys(false)) settlementOwner.put(Integer.parseInt(k), UUID.fromString(s.getString(k)));
        var ps = y.getConfigurationSection("plots");
        if (ps == null) return;
        for (String id : ps.getKeys(false)) {
            var c = ps.getConfigurationSection(id);
            Data d = plots[Integer.parseInt(id)];
            d.owner = UUID.fromString(c.getString("owner")); d.ownerName = c.getString("name"); d.building = c.getString("building");
            d.fuses.addAll(c.getStringList("fuses")); d.damage = c.getInt("damage"); d.breachedUntil = c.getLong("breached"); d.raidUntil = c.getLong("raid");
            d.placed.addAll(c.getLongList("placed"));
            var fs = c.getConfigurationSection("furniture");
            if (fs == null) continue;
            for (String n : fs.getKeys(false)) {
                var fc = fs.getConfigurationSection(n);
                Furn f = new Furn();
                f.type = fc.getString("type");
                var pos = fc.getIntegerList("pos");
                f.x = pos.get(0); f.y = pos.get(1); f.z = pos.get(2);
                f.amount = fc.getLong("amount"); f.clean = fc.getLong("clean"); f.since = fc.getLong("since"); f.ups.addAll(fc.getStringList("ups"));
                if (f.type.equals("f_chest") || f.type.equals("f_cabinet")) f.storage();
                if (f.inv != null && fc.get("items") instanceof byte[] b) f.inv.setContents(ItemStack.deserializeItemsFromBytes(b));
                d.furniture.add(f);
            }
        }
    }

    /** Majątek liczony przez rajd federalny. */
    long assets(UUID owner) {
        long sum = 0;
        for (Data d : plots) {
            if (!owner.equals(d.owner)) continue;
            for (Furn f : d.furniture) {
                sum += f.amount * (f.type.equals("f_laundry") ? 1 : 0) + f.clean;
                if (f.inv != null) for (ItemStack it : f.inv.getContents()) sum += Cars.value(it);
            }
        }
        return sum;
    }

    void wipe() {
        for (Data d : plots) if (d.owner != null) release(d);
        settlementOwner.clear();
        save();
    }
}
