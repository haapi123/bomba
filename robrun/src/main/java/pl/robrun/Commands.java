package pl.robrun;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class Commands implements TabExecutor {
    private final RobRunPlugin plugin;

    Commands(RobRunPlugin plugin) {
        this.plugin = plugin;
        for (String c : plugin.getDescription().getCommands().keySet()) Objects.requireNonNull(plugin.getCommand(c)).setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (c.getName().equals("rra")) { admin(s, a); return true; }
        if (!(s instanceof Player p)) { s.sendMessage("Ta komenda jest dla graczy."); return true; }
        if (p.getWorld() != plugin.world()) {
            if (c.getName().equals("rr")) p.teleport(plugin.spawn()); else Msg.error(p, "Wejdź najpierw do gry: /rr");
            return true;
        }
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        switch (c.getName()) {
            case "rr" -> { switch (sub) { case "dom" -> plugin.bases.defend(p); case "pomoc" -> plugin.phone.help(p); default -> plugin.phone.open(p); } }
            case "maska" -> plugin.law.mask(p);
            case "poddaj" -> plugin.law.surrender(p);
            case "klan" -> plugin.groups.clanCommand(p, a);
            case "ekipa" -> {
                switch (sub) {
                    case "zapros" -> {
                        Player t = a.length < 2 ? null : Bukkit.getPlayerExact(a[1]);
                        if (t == null) Msg.error(p, "Nie ma takiego gracza."); else plugin.groups.invite(p, t);
                    }
                    case "dolacz" -> plugin.groups.accept(p);
                    case "opusc" -> plugin.groups.leave(p, false);
                    default -> plugin.phone.party(p);
                }
            }
            default -> {}
        }
        return true;
    }

    private void admin(CommandSender s, String[] a) {
        Player self = s instanceof Player p ? p : null;
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        try {
            switch (sub) {
                case "kasa" -> { Player t = player(a[1]); Items.addCash(t, Long.parseLong(a[2])); ok(s, "Gotówka dodana."); }
                case "konto" -> { Profile pr = plugin.profile(player(a[1])); pr.bankOpen = true; pr.bank = Math.max(0, pr.bank + Long.parseLong(a[2])); ok(s, "Konto: " + Msg.money(pr.bank)); }
                case "lata" -> { Profile pr = plugin.profile(player(a[1])); pr.years = Math.max(1, Integer.parseInt(a[2])); ok(s, "Autorytet: " + pr.years); }
                case "daj" -> {
                    Player t = player(a[1]);
                    String id = a[2];
                    int n = a.length > 3 && a[3].matches("\\d+") ? Integer.parseInt(a[3]) : 1;
                    if (id.equals("chips")) { Items.addMoney(t, id, n); ok(s, "Przekazano."); break; }
                    ItemStack it = Weapons.GUNS.containsKey(id) ? Weapons.item(id, Math.clamp(n, 1, 3))
                            : Items.def(id).kind() == Items.Kind.KEY ? Items.key(id, Objects.requireNonNull(Targets.get(a[3])).id())
                            : Items.def(id).kind() == Items.Kind.GAUGE ? Items.sized(id, a.length > 3 ? n : 0) : Items.of(id, n);
                    if (Items.kind(it) == Items.Kind.CARGO) plugin.cargo.carry(t, it); else Items.give(t, it);
                    ok(s, "Przekazano.");
                }
                case "wolnosc" -> { plugin.police.release(player(a[1])); ok(s, "Wypuszczono."); }
                case "reset" -> { plugin.robbery.resetAll(); ok(s, "Wszystkie cele napełnione."); }
                case "bankomat" -> plugin.market.forceTipOff();
                case "rajd" -> {
                    if (a.length < 2 || !a[1].equals("potwierdz")) ok(s, "To skasuje majątek WSZYSTKICH graczy. Potwierdź: /rra rajd potwierdz");
                    else plugin.wipe.run();
                }
                case "punkt" -> point(s, self, a);
                case "przeladuj" -> { plugin.reloadConfig(); ok(s, "Config wczytany. Paczka TXT i świat wymagają restartu."); }
                default -> ok(s, "/rra kasa|konto|lata <gracz> <ile> · daj <gracz> <przedmiot> [ile|mk|cel] · wolnosc <gracz> · reset · bankomat · punkt dodaj <typ> [cel] · punkt usun · rajd · przeladuj");
            }
        } catch (RuntimeException e) {
            s.sendMessage(Msg.mm(Msg.PREFIX + "<red>Zła składnia. Wpisz /rra"));
        }
    }

    /** Własne mapy: patrzysz na blok i mówisz, czym ma być. */
    private void point(CommandSender s, Player p, String[] a) {
        Block b = p.getTargetBlockExact(6);
        if (b == null) { ok(s, "Spójrz na blok."); return; }
        if (a[1].equals("usun")) {
            Point pt = plugin.points.at(b);
            if (pt == null) pt = plugin.points.at(b.getRelative(0, 1, 0));
            if (pt == null) { ok(s, "Tu nie ma punktu."); return; }
            plugin.points.remove(pt);
            plugin.npcs.hide(pt);
            ok(s, "Usunięto " + pt.type());
        } else {
            Point.Type t = Point.Type.valueOf(a[2].toUpperCase(Locale.ROOT));
            String data = a.length > 3 ? a[3] : "";
            if (t.heist && Targets.get(data) == null) { ok(s, "Podaj cel: " + String.join(", ", Targets.ALL.keySet())); return; }
            int y = t.npc() || t == Point.Type.CELL ? b.getY() + 1 : b.getY();
            Point pt = new Point(t, data, b.getX(), y, b.getZ(), p.getYaw() + 180);
            plugin.points.add(pt);
            if (t.npc()) plugin.npcs.npc(pt);
            ok(s, "Dodano " + t);
        }
        plugin.points.save();
    }

    private static Player player(String n) { return Objects.requireNonNull(Bukkit.getPlayerExact(n)); }

    private static void ok(CommandSender s, String m) { s.sendMessage(Msg.mm(Msg.PREFIX + Msg.esc(m))); }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        Stream<String> out = switch (c.getName()) {
            case "rr" -> a.length == 1 ? Stream.of("dom", "pomoc") : Stream.empty();
            case "ekipa" -> a.length == 1 ? Stream.of("zapros", "dolacz", "opusc") : players();
            case "klan" -> a.length == 1 ? Stream.of("zaloz", "zapros", "dolacz", "opusc", "wplac", "wyplac", "dzielnica", "czat") : players();
            case "rra" -> switch (a.length) {
                case 1 -> Stream.of("kasa", "konto", "lata", "daj", "wolnosc", "reset", "bankomat", "punkt", "rajd", "przeladuj");
                case 2 -> a[0].equals("punkt") ? Stream.of("dodaj", "usun") : players();
                case 3 -> a[0].equals("daj") ? Stream.concat(Items.DEFS.keySet().stream(), Weapons.GUNS.keySet().stream())
                        : a[0].equals("punkt") ? Stream.of(Point.Type.values()).map(t -> t.name().toLowerCase(Locale.ROOT)) : Stream.empty();
                case 4 -> Targets.ALL.keySet().stream();
                default -> Stream.empty();
            };
            default -> Stream.empty();
        };
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        return new ArrayList<>(out.filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).toList());
    }

    private static Stream<String> players() { return Bukkit.getOnlinePlayers().stream().map(Player::getName); }
}
