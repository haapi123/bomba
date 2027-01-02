package pl.robrun;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;

/** Służba, rozkazy, kajdanki, łapówki, więzienie, wypłaty i słupki na mostach. */
final class Police {
    record Call(Location at, String what, long time) {}

    private final RobRunPlugin plugin;
    final List<Call> calls = new ArrayList<>();
    private final Map<Integer, Long> bollards = new HashMap<>();

    Police(RobRunPlugin plugin) {
        this.plugin = plugin;
        plugin.timer(20, () -> {
            long now = System.currentTimeMillis();
            calls.removeIf(c -> now - c.time > 120_000);
            for (Player p : plugin.players()) {
                Profile pr = plugin.profile(p);
                if (pr.cuffed() && pr.cuffedUntil <= now) imprison(p, pr.cuffedBy == null ? null : plugin.getServer().getPlayer(pr.cuffedBy));
            }
        });
    }

    int max() { return plugin.getConfig().getInt("police.max-officers", 4); }

    List<Player> onDuty() {
        return plugin.players().stream().filter(p -> plugin.profile(p).role == Role.POLICE).toList();
    }

    Player nearest(Location l, double range) {
        return onDuty().stream().filter(c -> c.getLocation().distance(l) <= range && !plugin.profile(c).helpless())
                .min(Comparator.comparingDouble(c -> c.getLocation().distance(l))).orElse(null);
    }

    Location station() {
        var desks = plugin.points.of(Point.Type.POLICE_DESK);
        if (desks.isEmpty()) return plugin.spawn();
        Location l = desks.getFirst().feet(plugin.world()).add(0, 0, 4);
        l.setYaw(180);
        return l;
    }

    // ------------------------------------------------------------------ służba

    void desk(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.role == Role.CRIMINAL) { Msg.error(p, "Z kominiarką na głowie? Serio?"); return; }
        Menu m = new Menu(p, "Komisariat", 3);
        if (pr.role == Role.POLICE) {
            m.set(11, Items.icon(Material.IRON_DOOR, "<red>Zakończ służbę", "Oddajesz sprzęt, odbierasz swoje rzeczy"), c -> {
                p.closeInventory();
                endDuty(p, true);
            });
        } else {
            String slots = onDuty().size() + "/" + max() + " policjantów w mieście";
            String[][] kits = {{"", "<white>Patrolowy", "CB45, lekka ochrona"}, {"badge_sgt", "<green>Sierżant", "MC-10 Mk2, średnia kamizelka"},
                    {"badge_lt", "<light_purple>Porucznik", "RC 5.56 Mk2, średnia kamizelka"}, {"badge_cpt", "<gold>Kapitan", "STAR-H Mk3, ciężki pancerz"}};
            for (int i = 0; i < 4; i++) {
                String badge = kits[i][0];
                m.set(10 + i, Items.icon(i == 0 ? "cuffs" : badge, kits[i][1], kits[i][2], badge.isEmpty() ? "Bez odznaki, za darmo"
                        : "Zużywa: " + Items.def(badge).name(), slots, "<yellow>Kliknij, aby zacząć służbę"), c -> { p.closeInventory(); startDuty(p, badge); });
            }
        }
        m.set(15, Items.icon("cash", "<green>Odbierz wypłatę: " + Msg.money(pr.salary), "75% gotówką, 25% w skonfiskowanych towarach"), c -> {
            p.closeInventory();
            salary(p);
        });
        m.open();
    }

    private void startDuty(Player p, String badge) {
        Profile pr = plugin.profile(p);
        if (pr.role != Role.CIVILIAN || pr.helpless()) return;
        if (onDuty().size() >= max()) { Msg.error(p, "Za dużo aktywnych policjantów! Spróbuj później."); return; }
        if (!badge.isEmpty() && !Items.take(p, badge, 1)) { Msg.error(p, "Nie masz odznaki do tego zestawu."); return; }
        pr.deposit = ItemStack.serializeItemsAsBytes(p.getInventory().getContents());
        plugin.law.setRole(p, Role.POLICE);
        kit(p, badge);
        plugin.saveProfile(pr);
        Msg.title(p, "<blue>NA SŁUŻBIE", "<gray>Radiowóz weźmiesz z panelu", 2.5);
        for (Player o : plugin.players()) if (o != p) Msg.send(o, "<blue>" + p.getName() + "</blue> zaczyna służbę w policji.");
    }

    void kit(Player p, String badge) {
        var inv = p.getInventory();
        inv.clear();
        boolean sgt = badge.equals("badge_sgt"), lt = badge.equals("badge_lt"), cpt = badge.equals("badge_cpt");
        inv.setItem(0, cpt ? Weapons.item("starh", 3) : lt ? Weapons.item("rc556", 2) : sgt ? Weapons.item("mc10", 2) : Weapons.item("cb45", 1));
        inv.setItem(1, Items.of("cuffs"));
        inv.setItem(2, Items.of("medkit", cpt ? 6 : 3));
        inv.setItem(7, Items.of("police_menu"));
        inv.setItem(9, Items.of(cpt || lt ? "ammo_rifle" : "ammo_pistol", 64));
        inv.setItem(10, Items.of(cpt || lt ? "ammo_rifle" : "ammo_pistol", 64));
        inv.setHelmet(Npcs.dyed(Material.LEATHER_HELMET, 0x16244f));
        inv.setChestplate(Items.of(cpt ? "armor_heavy" : lt || sgt ? "armor_medium" : "armor_light"));
        inv.setLeggings(Npcs.dyed(Material.LEATHER_LEGGINGS, 0x16244f));
        inv.setBoots(Npcs.dyed(Material.LEATHER_BOOTS, 0x111111));
        plugin.fixInventory(p);
    }

    /** Wydaje rzeczy z depozytu. Sprzęt wydziału zawsze zostaje na komisariacie. */
    void endDuty(Player p, boolean pay) {
        Profile pr = plugin.profile(p);
        if (pr.role != Role.POLICE) return;
        plugin.cars.remove(p, false);
        restoreDeposit(p, pr);
        pr.copDeaths = 0;
        plugin.law.pose(p, null);
        pr.clearCombat();
        plugin.law.setRole(p, plugin.zone(p) == Layout.Zone.CITY ? Role.CIVILIAN : Role.OUTLAW);
        plugin.fixInventory(p);
        if (pay) salary(p);
    }

    void restoreDeposit(Player p, Profile pr) {
        p.getInventory().clear();
        if (pr.deposit != null) p.getInventory().setContents(ItemStack.deserializeItemsFromBytes(pr.deposit));
        pr.deposit = null;
    }

    private void salary(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.salary <= 0) { Msg.send(p, "Nie masz nic do odebrania."); return; }
        if (pr.role == Role.POLICE) { Msg.error(p, "Najpierw zakończ służbę."); return; }
        long goods = pr.salary / 4, cash = pr.salary - goods;
        pr.salary = 0;
        Items.addCash(p, cash);
        if (goods > 0) Items.give(p, Items.sized("goods", goods));
        Msg.send(p, "Wypłata: <green>" + Msg.money(cash) + "</green> i towary warte <green>" + Msg.money(goods) + "</green>. Schowaj je, zanim ktoś ci je zabierze!");
    }

    /** Zgłoszenie trafia do wszystkich na służbie. */
    void report(Location at, String what, Player suspect) {
        long now = System.currentTimeMillis();
        for (Call c : calls) if (c.what.equals(what) && c.at.distance(at) < 30 && now - c.time < 20_000) return;
        calls.add(new Call(at, what, now));
        for (Player c : onDuty()) {
            Msg.title(c, "<red>ZGŁOSZENIE", "<white>" + what, 2.5);
            Msg.send(c, "<red>" + what + "</red> — " + Layout.DISTRICTS[Layout.district(at.getBlockX())] + ", "
                    + (int) c.getLocation().distance(at) + " m stąd" + (suspect == null ? "." : ", sprawców: " + plugin.groups.party(suspect).size() + "."));
            c.playSound(c, Sound.BLOCK_BELL_USE, 1, 1.4f);
        }
    }

    // ------------------------------------------------------------------ rozkaz i areszt

    /** Kajdanki w powietrze: rozkaz dla przestępcy na celowniku. */
    void order(Player cop) {
        if (plugin.profile(cop).role != Role.POLICE) return;
        RayTraceResult r = cop.getWorld().rayTraceEntities(cop.getEyeLocation(), cop.getEyeLocation().getDirection(), 30, 1.2,
                e -> e instanceof Player v && v != cop && plugin.profile(v).role == Role.CRIMINAL);
        if (r == null || !(r.getHitEntity() instanceof Player v)) { cop.sendActionBar(Msg.mm("<gray>Wyceluj w przestępcę")); return; }
        order(cop, v);
    }

    void order(Player cop, Player v) {
        Profile pv = plugin.profile(v);
        if (pv.role != Role.CRIMINAL || pv.surrendered || pv.cuffed()) return;
        long now = System.currentTimeMillis();
        boolean fresh = pv.orderUntil < now;
        pv.orderUntil = now + 15_000;
        pv.orderBy = cop.getUniqueId();
        pv.sirenOrder = plugin.cars.siren(cop);
        if (!fresh) return;
        Msg.title(v, "<blue>POLICJA! PODDAJ SIĘ!", "<gray>Kucaj 2 s albo uciekaj", 3);
        v.playSound(v, Sound.ENTITY_VILLAGER_NO, 1, 0.6f);
        Msg.send(cop, "Wzywasz <white>" + v.getName() + "</white> do poddania się.");
    }

    void cuff(Player cop, Player v) {
        Profile pc = plugin.profile(cop), pv = plugin.profile(v);
        if (pc.role != Role.POLICE || pc.helpless()) return;
        if (pv.role != Role.CRIMINAL) { Msg.error(cop, "Możesz aresztować tylko przestępcę w kominiarce."); return; }
        if (pv.cuffed()) { if (cop.getUniqueId().equals(pv.cuffedBy)) imprison(v, cop); return; }
        if (!pv.surrendered && !pv.downed()) { order(cop, v); return; }
        pv.cuffedUntil = System.currentTimeMillis() + plugin.getConfig().getInt("police.cuff-seconds", 15) * 1000L;
        pv.cuffedBy = cop.getUniqueId();
        plugin.law.pose(v, org.bukkit.entity.Pose.SNEAKING);
        v.getWorld().playSound(v, Sound.ITEM_ARMOR_EQUIP_CHAIN, 1, 1.2f);
        Msg.send(cop, "Zakuwasz <white>" + v.getName() + "</white>. Kliknij jeszcze raz, by od razu odesłać go do więzienia.");
        Msg.title(v, "<blue>W KAJDANKACH", pv.bankOpen && pv.bank >= 5000 ? "<gray>Możesz zaproponować łapówkę" : "<gray>Nie masz na koncie na łapówkę", 2);
        if (pv.bankOpen && pv.bank >= 5000) bribeMenu(v, cop);
    }

    private void bribeMenu(Player v, Player cop) {
        Profile pv = plugin.profile(v);
        Menu m = new Menu(v, "Zaproponuj łapówkę", 3);
        long[] offers = {5_000, 10_000, 25_000, 50_000, 100_000, 250_000};
        for (int i = 0; i < offers.length; i++) {
            long o = offers[i];
            if (pv.bank < o) continue;
            m.set(10 + i, Items.icon("cash", "<green>" + Msg.money(o), "Z konta w banku", "Jeśli policjant weźmie, zachowujesz wszystko"), c -> {
                v.closeInventory();
                offer(v, cop, o);
            });
        }
        m.open();
    }

    private void offer(Player v, Player cop, long o) {
        Profile pv = plugin.profile(v);
        if (!pv.cuffed() || !cop.isOnline() || pv.bank < o) return;
        pv.cuffedUntil = Math.max(pv.cuffedUntil, System.currentTimeMillis() + 10_000);
        Msg.send(v, "Proponujesz " + Msg.money(o) + "…");
        Menu m = new Menu(cop, "Łapówka od " + v.getName(), 3);
        m.set(11, Items.icon("cash", "<green>Weź " + Msg.money(o), "Przestępca odchodzi z całym łupem"), c -> {
            cop.closeInventory();
            if (!pv.cuffed() || pv.bank < o) return;
            pv.bank -= o;
            plugin.profile(cop).salary += o;
            pv.clearCombat();
            plugin.law.pose(v, null);
            Msg.send(v, "<green>Łapówka przyjęta! Zmykaj.");
            Msg.send(cop, "Łapówka dopisana do wypłaty: <green>" + Msg.money(o));
        });
        m.set(15, Items.icon("cuffs", "<red>Odmów i uwięź", "Dostajesz udział w skonfiskowanym łupie"), c -> {
            cop.closeInventory();
            if (pv.cuffed()) imprison(v, cop);
        });
        m.open();
    }

    /** Torba przepada, sprzęt zostaje. Policjant dostaje procent od łupu. */
    void imprison(Player v, Player cop) {
        Profile pv = plugin.profile(v);
        long value = 0;
        var inv = v.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.isEmpty() || !Items.isBagContent(i, it)) continue;
            value += Items.sellValue(it) + (Items.kind(it) == Items.Kind.CASH || Items.kind(it) == Items.Kind.CHIP ? Items.amount(it) : 0);
            inv.setItem(i, null);
        }
        boolean alive = pv.surrendered;
        if (cop != null) {
            int bonus = (alive ? 50 : 0) + (pv.sirenOrder ? 20 : 0) + (cop.getUniqueId().equals(pv.orderBy) ? 20 : 0)
                    + (plugin.profile(cop).backupUntil > System.currentTimeMillis() ? 20 : 0);
            long base = 2_000 + value * plugin.getConfig().getInt("police.loot-percent", 25) / 100 + (pv.wanted >= 3 ? Law.BOUNTY : 0);
            long reward = Rules.withBonus(base, bonus);
            Profile pc = plugin.profile(cop);
            pc.salary += reward;
            pc.arrests++;
            Msg.send(cop, "Aresztujesz <white>" + v.getName() + "</white>: łup za " + Msg.money(value) + ", do wypłaty <green>+" + Msg.money(reward)
                    + "</green>" + (bonus > 0 ? " (premia " + bonus + "%)" : ""));
            for (Player o : onDuty())
                if (o != cop && o.getWorld() == v.getWorld() && o.getLocation().distance(v.getLocation()) < 30) {
                    plugin.profile(o).salary += reward * 3 / 10;
                    Msg.send(o, "Asysta przy aresztowaniu: <green>+" + Msg.money(reward * 3 / 10));
                }
        }
        int seconds = plugin.getConfig().getInt("police.jail-seconds", 60) + pv.wanted * 30;
        pv.clearCombat();
        pv.heat = 0;
        pv.wanted = 0;
        v.setGlowing(false);
        pv.jailUntil = System.currentTimeMillis() + seconds * 1000L;
        v.closeInventory();
        plugin.law.pose(v, null);
        plugin.law.setRole(v, Role.OUTLAW);
        v.teleport(cell());
        Msg.title(v, "<red>WIĘZIENIE", "<gray>Wychodzisz za " + Msg.time(seconds), 4);
    }

    Location cell() {
        var cells = plugin.points.of(Point.Type.CELL);
        return cells.isEmpty() ? plugin.spawn() : cells.get((int) (Math.random() * cells.size())).feet(plugin.world());
    }

    void release(Player p) {
        Profile pr = plugin.profile(p);
        pr.jailUntil = 0;
        p.teleport(plugin.spawn());
        Msg.title(p, "<green>WOLNOŚĆ", "<gray>Lenny już na ciebie czeka", 2.5);
        plugin.market.starterKit(p);
        plugin.fixInventory(p);
    }

    // ------------------------------------------------------------------ panel policjanta

    void menu(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.role != Role.POLICE || pr.helpless()) return;
        long now = System.currentTimeMillis();
        Menu m = new Menu(p, "Panel policjanta", 3);
        m.set(10, Items.icon(Material.MINECART, "<blue>Radiowóz", "Podstawia radiowóz obok ciebie", "F za kierownicą włącza syrenę"), c -> {
            p.closeInventory();
            plugin.cars.summon(p, "police");
        });
        m.set(12, Items.icon("radio", "<aqua>Wezwij wsparcie", "Apteczki, amunicja i +20% do nagród przez 60 s",
                pr.backupCooldown > now ? "<red>Gotowe za " + Msg.time((pr.backupCooldown - now) / 1000) : "<green>Gotowe"), c -> {
            p.closeInventory();
            backup(p);
        });
        m.set(14, Items.icon(Material.IRON_BARS, "<red>Podnieś słupki na moście", "Blokuje najbliższy most na 20 s", "Odnawia się 2 min"), c -> {
            p.closeInventory();
            bollards(p);
        });
        m.set(16, Items.icon("cash", "<green>Zarobione: " + Msg.money(pr.salary), "Odbierzesz na komisariacie po służbie"), null);
        m.open();
    }

    private void backup(Player p) {
        Profile pr = plugin.profile(p);
        long now = System.currentTimeMillis();
        if (pr.backupCooldown > now) { Msg.error(p, "Wsparcie będzie gotowe za " + Msg.time((pr.backupCooldown - now) / 1000) + "."); return; }
        pr.backupCooldown = now + 180_000;
        for (Player c : onDuty()) {
            if (c != p && c.getLocation().distance(p.getLocation()) > 60) {
                Msg.send(c, "<aqua>" + p.getName() + " wzywa wsparcie!</aqua> x " + p.getLocation().getBlockX() + ", z " + p.getLocation().getBlockZ());
                continue;
            }
            plugin.profile(c).backupUntil = now + 60_000;
            Items.give(c, Items.of("medkit", 2), Items.of("ammo_pistol", 32), Items.of("ammo_rifle", 32));
            c.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 20 * 60, 0, false, false));
            Msg.title(c, "<aqua>WSPARCIE", "<gray>+20% do nagród przez 60 s", 2);
        }
    }

    private void bollards(Player p) {
        int best = 0;
        for (int i = 1; i < Layout.BRIDGES.length; i++)
            if (Math.abs(Layout.BRIDGES[i] - p.getX()) < Math.abs(Layout.BRIDGES[best] - p.getX())) best = i;
        long now = System.currentTimeMillis();
        if (bollards.getOrDefault(best, 0L) > now) { Msg.error(p, "Słupki odnowią się za " + Msg.time((bollards.get(best) - now) / 1000) + "."); return; }
        bollards.put(best, now + 120_000);
        int x0 = Layout.BRIDGES[best], z = Layout.BORDER_Z - 6;
        for (int x = x0; x < x0 + Layout.ROAD; x++) plugin.world().getBlockAt(x, Layout.Y + 1, z).setType(Material.RED_NETHER_BRICK_WALL);
        Location l = new Location(plugin.world(), x0 + 4, Layout.Y + 1, z);
        plugin.world().playSound(l, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 3, 0.7f);
        Msg.send(p, "Most " + (best == 0 ? "zachodni" : "wschodni") + " zablokowany na 20 s!");
        int b = best;
        plugin.later(20 * 20, () -> lower(b));
    }

    void lower(int bridge) {
        int x0 = Layout.BRIDGES[bridge];
        for (int x = x0; x < x0 + Layout.ROAD; x++) plugin.world().getBlockAt(x, Layout.Y + 1, Layout.BORDER_Z - 6).setType(Material.AIR);
    }

    /** Zamknięcie skarbca po skoku: 100 000 $ do podziału między obecnych policjantów. */
    void vaultSecured(Player cop, Location at) {
        List<Player> here = onDuty().stream().filter(c -> c.getLocation().distance(at) < 40).toList();
        long each = 100_000L / Math.max(1, here.size());
        for (Player c : here) {
            plugin.profile(c).salary += each;
            Msg.send(c, "Skarbiec zabezpieczony: <green>+" + Msg.money(each));
        }
    }
}
