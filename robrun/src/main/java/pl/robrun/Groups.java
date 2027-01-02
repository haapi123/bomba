package pl.robrun;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/** Ekipy do 3 osób (na jeden skok) i klany do 100 osób (na cały serwer, z dzielnicami). */
final class Groups {
    static final class Clan { String name; UUID leader; long bank; final Set<UUID> members = new LinkedHashSet<>(); }

    static final long CLAN_COST = 100_000;
    private final RobRunPlugin plugin;
    private final File file;
    private final Map<UUID, Set<UUID>> parties = new HashMap<>();
    private final Map<UUID, UUID> invites = new HashMap<>();
    private final Map<UUID, String> clanInvites = new HashMap<>();
    final Map<String, Clan> clans = new LinkedHashMap<>();
    private final String[] districtOwner = new String[3];
    private final long[] districtBid = new long[3];

    Groups(RobRunPlugin plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "clans.yml");
        load();
    }

    // ------------------------------------------------------------------ ekipa

    List<Player> party(Player p) {
        Set<UUID> s = parties.get(p.getUniqueId());
        if (s == null) return List.of(p);
        return s.stream().map(Bukkit::getPlayer).filter(x -> x != null && (x == p || x.getWorld() == plugin.world())).toList();
    }

    boolean sameParty(Player a, Player b) {
        if (a == b) return true;
        Set<UUID> s = parties.get(a.getUniqueId());
        return s != null && s.contains(b.getUniqueId());
    }

    void invite(Player p, Player t) {
        if (p == t) return;
        if (parties.getOrDefault(p.getUniqueId(), Set.of()).size() >= Rules.MAX_PARTY) { Msg.error(p, "Ekipa jest pełna (3 osoby)."); return; }
        invites.put(t.getUniqueId(), p.getUniqueId());
        Msg.send(p, "Zaproszenie wysłane do <white>" + t.getName() + "</white>.");
        Msg.send(t, "<white>" + p.getName() + "</white> zaprasza cię do ekipy. <click:run_command:'/ekipa dolacz'><green><b>[DOŁĄCZ]</b></green></click>");
    }

    void accept(Player p) {
        UUID from = invites.remove(p.getUniqueId());
        Player host = from == null ? null : Bukkit.getPlayer(from);
        if (host == null) { Msg.error(p, "Nie masz zaproszenia."); return; }
        // liczba osób ustala startowy rozgłos, więc nie zmieniamy ekipy w trakcie skoku
        if (plugin.profile(p).role == Role.CRIMINAL || plugin.profile(host).role == Role.CRIMINAL) { Msg.error(p, "Nie można zmieniać ekipy w trakcie skoku."); return; }
        leave(p, true);
        Set<UUID> s = parties.computeIfAbsent(host.getUniqueId(), k -> new LinkedHashSet<>(List.of(host.getUniqueId())));
        if (s.size() >= Rules.MAX_PARTY) { Msg.error(p, "Ekipa jest już pełna."); return; }
        s.add(p.getUniqueId());
        parties.put(p.getUniqueId(), s);
        for (Player m : party(p)) Msg.send(m, "<green>" + p.getName() + " dołącza do ekipy</green> (" + s.size() + "/3). Startowy rozgłos: " + Rules.startNotoriety(s.size()));
    }

    void leave(Player p, boolean quiet) {
        Set<UUID> s = parties.remove(p.getUniqueId());
        if (s == null) { if (!quiet) Msg.error(p, "Nie jesteś w ekipie."); return; }
        s.remove(p.getUniqueId());
        for (UUID u : s) { Player m = Bukkit.getPlayer(u); if (m != null) Msg.send(m, p.getName() + " opuszcza ekipę."); }
        if (s.size() == 1) parties.remove(s.iterator().next());
        if (!quiet) Msg.send(p, "Opuszczasz ekipę.");
    }

    // ------------------------------------------------------------------ klany

    Clan clan(UUID id) {
        for (Clan c : clans.values()) if (c.members.contains(id)) return c;
        return null;
    }

    boolean sameClan(UUID a, UUID b) {
        Clan c = clan(a);
        return c != null && c.members.contains(b);
    }

    void clanCommand(Player p, String[] a) {
        Profile pr = plugin.profile(p);
        Clan c = clan(p.getUniqueId());
        switch (a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT)) {
            case "zaloz" -> {
                if (c != null) { Msg.error(p, "Masz już klan."); return; }
                if (a.length < 2 || !a[1].matches("[\\p{L}0-9]{2,12}")) { Msg.error(p, "Użycie: /klan zaloz <nazwa 2–12 liter>"); return; }
                if (clans.containsKey(a[1].toLowerCase(Locale.ROOT))) { Msg.error(p, "Ta nazwa jest zajęta."); return; }
                if (pr.bank < CLAN_COST) { Msg.error(p, "Założenie klanu kosztuje " + Msg.money(CLAN_COST) + " wypranych pieniędzy z konta."); return; }
                pr.bank -= CLAN_COST;
                Clan n = new Clan();
                n.name = a[1];
                n.leader = p.getUniqueId();
                n.members.add(p.getUniqueId());
                clans.put(a[1].toLowerCase(Locale.ROOT), n);
                for (Player o : plugin.players()) Msg.send(o, "<gold>" + p.getName() + "</gold> zakłada klan <white>" + n.name + "</white>.");
            }
            case "zapros" -> {
                Player t = a.length < 2 ? null : Bukkit.getPlayerExact(a[1]);
                if (c == null || !c.leader.equals(p.getUniqueId())) { Msg.error(p, "Tylko szef klanu zaprasza."); return; }
                if (t == null) { Msg.error(p, "Nie ma takiego gracza."); return; }
                if (c.members.size() >= Rules.MAX_CLAN) { Msg.error(p, "Klan jest pełny."); return; }
                clanInvites.put(t.getUniqueId(), c.name.toLowerCase(Locale.ROOT));
                Msg.send(p, "Zaproszono " + t.getName() + ".");
                Msg.send(t, "Klan <gold>" + c.name + "</gold> cię zaprasza. <click:run_command:'/klan dolacz'><green><b>[DOŁĄCZ]</b></green></click>");
            }
            case "dolacz" -> {
                Clan n = clans.get(clanInvites.getOrDefault(p.getUniqueId(), ""));
                if (n == null || c != null || n.members.size() >= Rules.MAX_CLAN) { Msg.error(p, "Nie masz ważnego zaproszenia albo jesteś już w klanie."); return; }
                clanInvites.remove(p.getUniqueId());
                n.members.add(p.getUniqueId());
                tell(n, "<green>" + p.getName() + " dołącza do klanu.");
            }
            case "opusc" -> {
                if (c == null) { Msg.error(p, "Nie masz klanu."); return; }
                tell(c, p.getName() + " opuszcza klan.");
                c.members.remove(p.getUniqueId());
                if (c.members.isEmpty()) {
                    clans.remove(c.name.toLowerCase(Locale.ROOT));
                    for (int i = 0; i < 3; i++) if (c.name.equals(districtOwner[i])) { districtOwner[i] = null; districtBid[i] = 0; }
                } else if (c.leader.equals(p.getUniqueId())) { c.leader = c.members.iterator().next(); tell(c, "Nowym szefem zostaje " + Bukkit.getOfflinePlayer(c.leader).getName() + "."); }
            }
            case "wplac", "wyplac" -> {
                long v;
                try { v = Long.parseLong(a[1]); } catch (RuntimeException e) { Msg.error(p, "Podaj kwotę."); return; }
                if (c == null || v <= 0) { Msg.error(p, "Nie masz klanu albo zła kwota."); return; }
                boolean in = a[0].equalsIgnoreCase("wplac");
                if (!in && !c.leader.equals(p.getUniqueId())) { Msg.error(p, "Z kasy klanu wypłaca szef."); return; }
                if ((in ? pr.bank : c.bank) < v) { Msg.error(p, "Za mało pieniędzy."); return; }
                c.bank += in ? v : -v;
                pr.bank += in ? -v : v;
                tell(c, p.getName() + (in ? " wpłaca " : " wypłaca ") + Msg.money(v) + ". Kasa klanu: " + Msg.money(c.bank));
            }
            case "dzielnica" -> {
                int i;
                long v;
                try { i = Integer.parseInt(a[1]) - 1; v = Long.parseLong(a[2]); } catch (RuntimeException e) { Msg.error(p, "Użycie: /klan dzielnica <1–3> <kwota>"); return; }
                if (c == null || !c.leader.equals(p.getUniqueId()) || i < 0 || i > 2) { Msg.error(p, "Licytować może szef klanu (dzielnice 1–3)."); return; }
                long min = Math.max(50_000, districtBid[i] * 11 / 10);
                if (v < min) { Msg.error(p, "Minimalna oferta: " + Msg.money(min)); return; }
                if (c.bank < v) { Msg.error(p, "W kasie klanu jest tylko " + Msg.money(c.bank) + "."); return; }
                c.bank -= v;
                districtOwner[i] = c.name;
                districtBid[i] = v;
                for (Player o : plugin.players()) Msg.send(o, "Klan <gold>" + c.name + "</gold> przejmuje dzielnicę <white>" + Layout.DISTRICTS[i] + "</white> za " + Msg.money(v) + "!");
            }
            case "czat" -> {
                if (c != null && a.length > 1) tell(c, "<white>" + p.getName() + ": <yellow>" + Msg.esc(String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length))));
            }
            default -> {
                if (c == null) Msg.send(p, "Nie masz klanu. <white>/klan zaloz <nazwa></white> (" + Msg.money(CLAN_COST) + " z konta)");
                else Msg.send(p, "Klan <gold>" + c.name + "</gold>: " + c.members.size() + "/100 osób, kasa " + Msg.money(c.bank));
                for (int i = 0; i < 3; i++) Msg.send(p, (i + 1) + ". " + Layout.DISTRICTS[i] + ": <white>" + (districtOwner[i] == null ? "wolna" : districtOwner[i] + " (" + Msg.money(districtBid[i]) + ")"));
                Msg.send(p, "<white>/klan</white> zaloz, zapros, dolacz, opusc, wplac, wyplac, dzielnica, czat");
            }
        }
        save();
    }

    private void tell(Clan c, String s) {
        for (UUID u : c.members) { Player m = Bukkit.getPlayer(u); if (m != null) m.sendMessage(Msg.mm("<gold>[" + c.name + "] <gray>" + s)); }
    }

    /** 5% od każdej sprzedaży w dzielnicy trafia do klanu, który ją trzyma. */
    long districtTax(Player p, long v) {
        int i = Layout.district(p.getLocation().getBlockX());
        Clan c = districtOwner[i] == null ? null : clans.get(districtOwner[i].toLowerCase(Locale.ROOT));
        if (c == null || c.members.contains(p.getUniqueId())) return 0;
        long tax = v * 5 / 100;
        c.bank += tax;
        return tax;
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Clan c : clans.values()) {
            String k = "clans." + c.name + ".";
            y.set(k + "leader", c.leader.toString()); y.set(k + "bank", c.bank);
            y.set(k + "members", c.members.stream().map(UUID::toString).toList());
        }
        for (int i = 0; i < 3; i++) { y.set("districts." + i + ".owner", districtOwner[i]); y.set("districts." + i + ".bid", districtBid[i]); }
        try { y.save(file); } catch (IOException e) { plugin.getLogger().severe("clans.yml: " + e); }
    }

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var s = y.getConfigurationSection("clans");
        if (s != null) for (String n : s.getKeys(false)) {
            Clan c = new Clan();
            c.name = n;
            c.leader = UUID.fromString(s.getString(n + ".leader"));
            c.bank = s.getLong(n + ".bank");
            s.getStringList(n + ".members").forEach(u -> c.members.add(UUID.fromString(u)));
            clans.put(n.toLowerCase(Locale.ROOT), c);
        }
        for (int i = 0; i < 3; i++) { districtOwner[i] = y.getString("districts." + i + ".owner"); districtBid[i] = y.getLong("districts." + i + ".bid"); }
    }

    /** Rajd federalny zabiera kasę i dzielnice; same klany zostają. */
    void wipe() {
        clans.values().forEach(c -> c.bank = 0);
        for (int i = 0; i < 3; i++) { districtOwner[i] = null; districtBid[i] = 0; }
        save();
    }

}
