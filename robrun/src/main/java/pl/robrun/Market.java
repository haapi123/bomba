package pl.robrun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Wszystko, co dotyczy pieniędzy: paser, przemytnik, bank, bankomaty, Lenny, czarny rynek i podejrzane drzwi. */
final class Market {
    /** Towar czarnego rynku. {@code unlock} to koszt odblokowania w Dostawach, {@code years} wymagany autorytet. */
    record Offer(String cat, String key, String name, Supplier<ItemStack> item, long price, int years, long unlock, int plot,
                 Consumer<Player> buy) {}

    private static final String[] CATS = {"Broń", "Sprzęt", "Narzędzia", "Auta", "Nieruchomości", "Meble bazy", "Materiały"};
    private static final Material[] CAT_ICON = {Material.DIAMOND_HOE, Material.IRON_CHESTPLATE, Material.LIGHTNING_ROD, Material.MINECART,
            Material.MAP, Material.LOOM, Material.BRICKS};

    private final RobRunPlugin plugin;
    final Map<String, Offer> offers = new LinkedHashMap<>();
    final Map<UUID, Long> kitAt = new HashMap<>();
    private Point tipOff;
    private long tipUntil;

    Market(RobRunPlugin plugin) {
        this.plugin = plugin;
        build();
        plugin.timer(20 * 60, () -> {
            boolean anyone = plugin.players().stream().anyMatch(p -> plugin.zone(p) == Layout.Zone.CITY);
            if (tipOff != null && tipUntil < System.currentTimeMillis()) tipOff = null;
            if (anyone && tipOff == null && Math.random() < 1.0 / Math.max(1, plugin.getConfig().getInt("events.atm-minutes", 15))) tipOff();
        });
    }

    // ------------------------------------------------------------------ płatności

    boolean pay(Player p, long price) {
        Profile pr = plugin.profile(p);
        long cash = Items.cashOf(p);
        if (cash + pr.bank < price) {
            Msg.error(p, "Brakuje ci " + Msg.money(price - cash - pr.bank) + ".");
            p.playSound(p, Sound.ENTITY_VILLAGER_NO, 0.7f, 1);
            return false;
        }
        long fromCash = Math.min(cash, price);
        Items.takeCash(p, fromCash);
        pr.bank -= price - fromCash;
        pr.spent += price;
        return true;
    }

    /** Wybór kwoty: 1k / 10k / 100k / wszystko. */
    private void amounts(Player p, String title, long max, Runnable back, LongConsumer done) {
        Menu m = new Menu(p, title, 3);
        long[] a = {1_000, 5_000, 10_000, 50_000, 100_000, 500_000};
        for (int i = 0; i < a.length; i++) {
            long v = a[i];
            if (v <= max) m.set(10 + i, Items.icon("cash", "<green>" + Msg.money(v)), c -> done.accept(v));
        }
        if (max > 0) m.set(16, Items.icon(Material.EMERALD, "<green>Wszystko: " + Msg.money(max)), c -> done.accept(max));
        m.back(18, back);
        m.open();
    }

    // ------------------------------------------------------------------ paser

    void fence(Player p, Point pt) {
        Profile pr = plugin.profile(p);
        if (pr.role == Role.POLICE) { Msg.error(p, "— Nic nie wiem, nic nie widziałem, panie władzo."); return; }
        if (pr.role != Role.CRIMINAL) { Msg.error(p, "Paser rozmawia tylko z ludźmi w kominiarkach (Shift + F)."); return; }
        int bonus = Rules.saleBonus(pr.notoriety());
        Menu m = new Menu(p, "Paser — premia +" + bonus + "%", 6);
        List<Integer> slots = new ArrayList<>();
        long total = 0;
        int i = 0;
        var inv = p.getInventory();
        for (int s = 0; s < inv.getSize() && i < 45; s++) {
            ItemStack it = inv.getItem(s);
            long v = Items.sellValue(it);
            if (v <= 0) continue;
            boolean bulk = Items.kind(it) == Items.Kind.LOOT && !Items.is(it, "evidence");
            if (bulk) { slots.add(s); total += v; }
            int slot = s;
            ItemStack show = it.clone();
            show.editMeta(meta -> {
                var lore = new ArrayList<>(meta.hasLore() ? meta.lore() : List.of());
                lore.add(Msg.flat("<green>Sprzedaj za " + Msg.money(Rules.withBonus(v, bonus))));
                meta.lore(lore);
                meta.getPersistentDataContainer().remove(Items.ID);
            });
            m.set(i++, show, c -> { sell(p, pt, List.of(slot), bonus); fence(p, pt); });
        }
        long sum = total;
        m.set(49, Items.icon("cash", "<green><b>Sprzedaj cały łup: " + Msg.money(Rules.withBonus(sum, bonus)),
                "Kluczy, kamer i dowodów nie sprzedasz tym przyciskiem", "<yellow>Zgarnij gotówkę z lady, zanim zrobi to ktoś inny!"), c -> {
            if (sum <= 0) return;
            p.closeInventory();
            sell(p, pt, slots, bonus);
        });
        m.open();
    }

    private void sell(Player p, Point pt, List<Integer> slots, int bonus) {
        long sum = 0;
        for (int s : slots) {
            ItemStack it = p.getInventory().getItem(s);
            sum += Items.sellValue(it);
            if (Items.sellValue(it) > 0) p.getInventory().setItem(s, null);
        }
        if (sum > 0) payout(p, pt, Rules.withBonus(sum, bonus));
    }

    /** Gotówka ląduje na ladzie: może ją podnieść każdy, kto stoi obok. */
    private void payout(Player p, Point pt, long v) {
        long tax = plugin.groups.districtTax(p, v);
        v -= tax;
        Location l = pt.feet(plugin.world()).add(0, 0.4, 1);
        Item it = l.getWorld().dropItem(l, Items.cash(v));
        it.setVelocity(new org.bukkit.util.Vector());
        it.setPickupDelay(10);
        it.customName(Msg.mm("<green>" + Msg.money(v)));
        it.setCustomNameVisible(true);
        p.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 0.8f);
        Msg.send(p, "Na ladzie leży <green>" + Msg.money(v) + "</green>. Bierz i zmykaj!" + (tax > 0 ? " <gray>(podatek dzielnicy: " + Msg.money(tax) + ")" : ""));
    }

    void smuggler(Player p, Point pt) {
        Profile pr = plugin.profile(p);
        if (pr.role != Role.CRIMINAL) { Msg.error(p, "Przemytnik ufa tylko przestępcom w kominiarkach."); return; }
        int bonus = Rules.cargoBonus(pr.notoriety());
        long sum = 0;
        if (pr.cargo != null) sum += Cars.value(plugin.cargo.take(p));
        var car = plugin.cars.byOwner.get(p.getUniqueId());
        if (car != null && car.base.getLocation().distance(p.getLocation()) < 18)
            for (ItemStack it : car.trunk.getContents())
                if (Items.kind(it) == Items.Kind.CARGO) { sum += Cars.value(it); it.setAmount(0); }
        if (sum == 0) { Msg.send(p, "— Przynieś mi skrzynię albo podjedź autem z ładunkiem w bagażniku. Dziś płacę +" + bonus + "%."); return; }
        payout(p, pt, Rules.withBonus(sum, bonus));
    }

    // ------------------------------------------------------------------ bank i bankomaty

    void banker(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.role == Role.CRIMINAL) { Msg.error(p, "— Proszę nie strzelać! Konta otwieramy tylko cywilom."); return; }
        if (!pr.bankOpen) {
            Menu m = new Menu(p, "Bank Looty Bay", 3);
            m.set(13, Items.icon(Material.BOOK, "<aqua>Otwórz konto — " + Msg.money(5_000), "Pieniędzy na koncie nie ukradnie ci żaden gracz",
                    "i nie stracisz ich po śmierci", "Zasilisz je, piorąc gotówkę"), c -> {
                p.closeInventory();
                if (Items.cashOf(p) < 5_000) { Msg.error(p, "Potrzebujesz 5 000 $ gotówką."); return; }
                Items.takeCash(p, 5_000);
                pr.bankOpen = true;
                Msg.send(p, "<green>Konto otwarte!</green> Gotówkę wypierze Lenny (prowizja) albo pralnia w twojej bazie.");
            });
            m.open();
        } else withdraw(p, "Bank — saldo " + Msg.money(pr.bank));
    }

    void atm(Player p, Point pt) {
        if (pt.equals(tipOff)) {
            tipOff = null;
            long v = ThreadLocalRandom.current().nextInt(8, 26) * 1000L;
            Items.addCash(p, v);
            for (Player o : plugin.players()) Msg.send(o, "<white>" + p.getName() + "</white> wypłukał zhakowany bankomat: <green>" + Msg.money(v));
            return;
        }
        Profile pr = plugin.profile(p);
        if (!pr.bankOpen) { Msg.error(p, "Nie masz konta. Otworzysz je w banku jako cywil (5 000 $)."); return; }
        withdraw(p, "Bankomat — " + Msg.money(pr.bank));
    }

    private void withdraw(Player p, String title) {
        Profile pr = plugin.profile(p);
        amounts(p, title, pr.bank, p::closeInventory, v -> {
            p.closeInventory();
            if (pr.bank < v) return;
            pr.bank -= v;
            Items.addCash(p, v);
            Msg.send(p, "Wypłacasz " + Msg.money(v) + ".");
        });
    }

    private void tipOff() {
        var atms = plugin.points.of(Point.Type.ATM);
        if (atms.isEmpty()) return;
        tipOff = atms.get(ThreadLocalRandom.current().nextInt(atms.size()));
        tipUntil = System.currentTimeMillis() + 180_000;
        for (Player p : plugin.players()) {
            Msg.send(p, "<aqua>Haker:</aqua> bankomat nr " + tipOff.data() + " (" + Layout.DISTRICTS[Layout.district(tipOff.x())] + ", x " + tipOff.x()
                    + ", z " + tipOff.z() + ") zaraz wypluje forsę. Kto pierwszy, ten lepszy!");
            if (plugin.zone(p) == Layout.Zone.CITY) plugin.hud.waypoint(p, tipOff.center(plugin.world()), "Zhakowany bankomat");
        }
    }

    void forceTipOff() { tipOff(); }

    // ------------------------------------------------------------------ Lenny

    void lenny(Player p) {
        Profile pr = plugin.profile(p);
        Menu m = new Menu(p, "Motel u Lenny'ego", 6);
        m.set(10, Items.icon(Material.ENDER_CHEST, "<gold>Skrytka: " + Msg.money(pr.stash), "Gotówka przeżyje tu twoją śmierć",
                "<yellow>LPM wpłać · PPM wypłać"), c -> {
            if (c.isRightClick()) amounts(p, "Wypłata ze skrytki", pr.stash, () -> lenny(p), v -> { if (pr.stash >= v) { pr.stash -= v; Items.addCash(p, v); } lenny(p); });
            else amounts(p, "Wpłata do skrytki", Items.cashOf(p), () -> lenny(p), v -> { if (Items.takeCash(p, v)) pr.stash += v; lenny(p); });
        });
        int fee = plugin.getConfig().getInt("economy.lenny-laundry-fee", 15);
        m.set(12, Items.icon(Material.WATER_BUCKET, "<aqua>Wypierz gotówkę", "Lenny bierze " + fee + "% i przelewa resztę na konto",
                pr.bankOpen ? "Konto: <green>" + Msg.money(pr.bank) : "<red>Najpierw otwórz konto w banku"), c -> {
            if (!pr.bankOpen) { Msg.error(p, "Najpierw otwórz konto w banku w Looty Bay (jako cywil, 5 000 $)."); return; }
            amounts(p, "Pranie — prowizja " + fee + "%", Items.cashOf(p), () -> lenny(p), v -> {
                if (Items.takeCash(p, v)) {
                    long clean = v - v * fee / 100;
                    pr.bank += clean;
                    Msg.send(p, "Na konto wpłynęło <green>" + Msg.money(clean));
                }
                lenny(p);
            });
        });
        m.set(14, Items.icon(Material.CHEST_MINECART, "<red><b>Czarny rynek", "Broń, narzędzia, auta, działki i meble"), c -> blackMarket(p, 0));
        m.set(16, Items.icon("chips", "<light_purple>Kasa żetonów", "Masz żetony za " + Msg.money(Items.money(p, "chips")),
                "<yellow>LPM kup · PPM wymień wszystkie"), c -> {
            if (c.isRightClick()) {
                long v = Items.money(p, "chips");
                if (v > 0 && Items.takeMoney(p, "chips", v)) Items.addCash(p, v);
                lenny(p);
            } else amounts(p, "Kup żetony", Items.cashOf(p), () -> lenny(p), v -> { if (Items.takeCash(p, v)) Items.addMoney(p, "chips", v); lenny(p); });
        });
        m.set(31, pr.debtPaid ? Items.icon(Material.LIME_DYE, "<green>Dług spłacony", "Szacun, młody.")
                : Items.icon(Material.RED_DYE, "<red>Spłać dług: " + Msg.money(1_000_000), "Lenny załatwi ci +10 lat autorytetu"), pr.debtPaid ? null : c -> {
            if (!pay(p, 1_000_000)) return;
            pr.debtPaid = true;
            pr.years += 10;
            for (Player o : plugin.players()) Msg.send(o, "<gold>" + p.getName() + " spłacił dług u Lenny'ego!");
            lenny(p);
        });
        m.set(49, Items.icon(Material.KNOWLEDGE_BOOK, "<yellow>Jak w to grać?", "Krótki przewodnik"), c -> plugin.phone.help(p));
        m.open();
    }

    /** Kto stracił wszystko, dostaje od Lenny'ego coś na start — inaczej gra by się zablokowała. */
    void starterKit(Player p) {
        for (ItemStack it : p.getInventory().getContents()) if (Weapons.gun(it) != null) return;
        long now = System.currentTimeMillis();
        if (kitAt.getOrDefault(p.getUniqueId(), 0L) > now) return;
        kitAt.put(p.getUniqueId(), now + 4 * 60_000);
        Items.give(p, Weapons.item("cb45", 1), Items.of("ammo_pistol", 45), Items.of("lockpick", 3));
        Msg.send(p, "<gold>Lenny:</gold> — Masz tu stary pistolet i parę wytrychów. Oddasz, jak się dorobisz.");
    }

    // ------------------------------------------------------------------ czarny rynek i dostawy

    private void add(String cat, String id, long price, int years, long unlock, int plot) { add(cat, id, 1, price, years, unlock, plot); }

    private void add(String cat, String id, int n, long price, int years, long unlock, int plot) {
        offers.put(id, new Offer(cat, id, Items.def(id).rarity().color + Items.def(id).name() + (n > 1 ? " ×" + n : ""), () -> Items.of(id, n), price, years,
                unlock, plot, null));
    }

    private void build() {
        for (Weapons.Gun g : Weapons.GUNS.values())
            for (int mk = 1; mk <= 3; mk++) {
                int k = mk;
                long price = g.price() * (mk == 1 ? 1 : mk == 2 ? 2 : 4);
                int years = g.authority() + (mk - 1) * 10;
                offers.put(g.id() + mk, new Offer(CATS[0], g.id() + mk, "<white>" + g.name() + " Mk" + mk, () -> Weapons.item(g.id(), k), price, years,
                        mk == 1 && g.price() < 8_000 ? 0 : price * 2, 0, null));
            }
        String s = CATS[1];
        add(s, "ammo_pistol", 64, 300, 1, 0, 0); add(s, "ammo_shotgun", 32, 400, 1, 0, 0);
        add(s, "ammo_rifle", 64, 800, 1, 0, 0); add(s, "ammo_sniper", 16, 900, 1, 0, 0);
        add(s, "armor_light", 1_200, 1, 0, 0); add(s, "armor_medium", 6_000, 1, 10_000, 0); add(s, "armor_heavy", 25_000, 15, 60_000, 0);
        add(s, "medkit", 900, 1, 0, 0); add(s, "smoke", 2, 1_500, 5, 5_000, 0); add(s, "radio", 12_000, 30, 20_000, 0);
        offers.put("big_bag", new Offer(s, "big_bag", "<light_purple>Większa torba", () -> Items.icon(Material.BUNDLE, "<light_purple>Większa torba"), 15_000, 1,
                0, 0, p -> { plugin.profile(p).bigBag = true; plugin.fixInventory(p); }));
        String t = CATS[2];
        add(t, "lockpick", 3, 600, 1, 0, 0); add(t, "glass_cutter", 1_500, 1, 0, 0);
        add(t, "mini_drill", 18_000, 1, 25_000, 0); add(t, "usb", 12_000, 1, 20_000, 0);
        add(t, "camera_u", 9_000, 1, 15_000, 0); add(t, "camera_e", 30_000, 10, 60_000, 2);
        add(t, "deposit_keys", 20_000, 10, 50_000, 0); add(t, "master_key", 55_000, 1, 50_000, 2);
        String a = CATS[3];
        for (Cars.Def d : Cars.DEFS.values()) {
            if (d.price() == 0) continue;
            offers.put("car_" + d.id(), new Offer(a, "car_" + d.id(), "<gold>" + d.name(), () -> {
                ItemStack it = new ItemStack(d.body());
                it.editMeta(x -> Items.model(x, "car_" + d.id()));
                return it;
            }, d.price(), 1, d.price() / 4, 1, p -> plugin.profile(p).cars.add(d.id())));
        }
        String n = CATS[4];
        add(n, "title_1", 100_000, 1, 50_000, 0); add(n, "title_2", 800_000, 1, 200_000, 0); add(n, "title_3", 2_000_000, 5, 500_000, 0);
        add(n, "trailer_kit", 25_000, 1, 0, 1); add(n, "workshop_kit", 180_000, 1, 60_000, 1); add(n, "house_kit", 600_000, 1, 200_000, 2);
        add(n, "settlement_title", 3_000_000, 10, 1_000_000, 1);
        String b = CATS[5];
        add(b, "f_chest", 4_000, 1, 0, 1); add(b, "f_cabinet", 60_000, 15, 80_000, 1); add(b, "f_laundry", 20_000, 1, 0, 1);
        add(b, "f_grow", 40_000, 1, 60_000, 1); add(b, "f_workbench", 40_000, 1, 30_000, 1); add(b, "f_reactor", 120_000, 5, 150_000, 2);
        add(b, "up_fan", 8_000, 1, 10_000, 1); add(b, "up_pump", 10_000, 1, 12_000, 1); add(b, "up_lamp", 18_000, 1, 20_000, 1);
        for (Material mat : new Material[]{Material.BRICKS, Material.OAK_PLANKS, Material.WHITE_CONCRETE, Material.DEEPSLATE_BRICKS, Material.GLASS,
                Material.IRON_BARS, Material.OAK_FENCE, Material.STONE_BRICK_WALL, Material.SANDSTONE_STAIRS, Material.LANTERN, Material.SEA_LANTERN,
                Material.OAK_STAIRS, Material.RED_CARPET, Material.BOOKSHELF, Material.POTTED_CACTUS, Material.LADDER}) {
            ItemStack icon = new ItemStack(mat.isItem() ? mat : Material.CACTUS, 32);
            offers.put("m_" + icon.getType(), new Offer(CATS[6], "m_" + icon.getType(), "", icon::clone, 500, 1, 0, 1, null));
        }
    }

    private void blackMarket(Player p, int cat) {
        Profile pr = plugin.profile(p);
        if (plugin.bases.raidBlocked(p)) { Msg.error(p, "Trwa rajd na twoją bazę — czarny rynek jest zablokowany!"); return; }
        Menu m = new Menu(p, "Czarny rynek", 6);
        for (int i = 0; i < CATS.length; i++) {
            int c = i;
            ItemStack icon = new ItemStack(CAT_ICON[i]);
            if (i == 0) icon.editMeta(x -> Items.model(x, "rc556"));
            m.set(i, Items.icon(icon, (i == cat ? "<gold><b>» " : "<gray>") + CATS[i]), e -> blackMarket(p, c));
        }
        int slot = 9;
        for (Offer o : offers.values()) {
            if (!o.cat.equals(CATS[cat]) || slot >= 54) continue;
            boolean free = o.unlock == 0 || pr.unlocked.contains(o.key);
            boolean years = pr.years >= o.years, plot = plugin.bases.level(p) >= o.plot;
            boolean owned = o.key.equals("big_bag") && pr.bigBag || o.key.startsWith("car_") && pr.cars.contains(o.key.substring(4));
            List<String> lore = new ArrayList<>();
            ItemStack base = o.item.get();
            if (!years) lore.add("<red>Wymaga " + o.years + " lat autorytetu (masz " + pr.years + ")");
            if (!plot) lore.add("<red>Wymaga działki poziomu " + o.plot);
            if (owned) lore.add("<green>Już to masz");
            else if (!free) lore.add("Odblokuj dostawy: <yellow>" + Msg.money(o.unlock));
            if (!owned) lore.add("Cena: <green>" + Msg.money(o.price));
            base.editMeta(meta -> {
                var l = new ArrayList<>(meta.hasLore() ? meta.lore() : List.of());
                l.add(Msg.flat(" "));
                lore.forEach(x -> l.add(Msg.flat("<gray>" + x)));
                l.add(Msg.flat(owned ? "" : !years || !plot ? "" : free ? "<yellow>Kliknij, aby kupić" : "<yellow>Kliknij, aby odblokować"));
                meta.lore(l);
                if (!free || !years || !plot) meta.itemName(Msg.flat("<dark_gray>🔒 " + (o.name.isEmpty() ? "?" : o.name)));
                else if (!o.name.isEmpty()) meta.itemName(Msg.flat(o.name));
                meta.getPersistentDataContainer().remove(Items.ID);
            });
            m.set(slot++, base, owned || !years || !plot ? null : c -> {
                if (!pr.unlocked.contains(o.key) && o.unlock > 0) {
                    if (pay(p, o.unlock)) { pr.unlocked.add(o.key); p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f); }
                } else if (o.buy == null && Items.bagFull(p) && o.item.get().getType() != Material.AIR && p.getInventory().firstEmpty() < 0) {
                    Msg.error(p, "Torba jest pełna.");
                } else if (pay(p, o.price)) {
                    if (o.buy != null) o.buy.accept(p); else Items.give(p, o.item.get());
                    p.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1);
                }
                blackMarket(p, cat);
            });
        }
        m.back(8, () -> lenny(p));
        m.set(7, Items.icon("cash", "<green>Gotówka: " + Msg.money(Items.cashOf(p)), "Konto: <green>" + Msg.money(pr.bank), "Autorytet: <gold>" + pr.years + " lat"), null);
        m.open();
    }

    // ------------------------------------------------------------------ podejrzane drzwi

    void suspicious(Player p) {
        Menu m = new Menu(p, "Podejrzane drzwi", 3);
        trade(m, p, 10, Items.of("decoder_e"), "3 zwykłe dekodery + 10 000 $", 10_000, () -> Items.take(p, "decoder_u", 3));
        trade(m, p, 11, Items.of("decoder_e"), "Pełna kamera Pro", 0, () -> Items.takeFull(p, "camera_e", 1));
        trade(m, p, 12, Items.of("decoder_l"), "3 epickie dekodery + 25 000 $", 25_000, () -> Items.take(p, "decoder_e", 3));
        trade(m, p, 13, Items.of("drill"), "Pełna kamera Pro + 2 pełne pendrive'y + 50 000 $", 50_000, () -> {
            if (fullCount(p, "camera_e") < 1 || fullCount(p, "usb") < 2) return false;
            return Items.takeFull(p, "camera_e", 1) && Items.takeFull(p, "usb", 2);
        });
        trade(m, p, 14, Items.key("id_card", "bank"), "Pełne klucze do skrytek (60/60)", 0, () -> Items.takeFull(p, "deposit_keys", 1));
        trade(m, p, 15, Items.key("id_card", "police"), "20 dowodów rzeczowych", 0, () -> Items.take(p, "evidence", 20));
        trade(m, p, 16, Items.of("fuse_l"), "Fioletowy bezpiecznik + 250 000 $", 250_000, () -> Items.take(p, "fuse_e", 1));
        m.open();
    }

    private static int fullCount(Player p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (Items.is(it, id) && Items.full(it)) n++;
        return n;
    }

    private void trade(Menu m, Player p, int slot, ItemStack give, String want, long cash, java.util.function.BooleanSupplier take) {
        ItemStack show = give.clone();
        show.editMeta(x -> {
            var l = new ArrayList<>(x.hasLore() ? x.lore() : List.of());
            l.add(Msg.flat("<yellow>Chcą za to:</yellow> <white>" + want));
            x.lore(l);
            x.getPersistentDataContainer().remove(Items.ID);
        });
        m.set(slot, show, c -> {
            if (Items.cashOf(p) < cash || !take.getAsBoolean()) { Msg.error(p, "— Nie masz tego, czego chcemy: " + want); return; }
            Items.takeCash(p, cash);
            Items.give(p, give.clone());
            p.playSound(p, Sound.BLOCK_IRON_DOOR_CLOSE, 1, 0.7f);
        });
    }
}
