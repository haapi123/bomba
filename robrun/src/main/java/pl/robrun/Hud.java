package pl.robrun;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/** Tablica z boku, strzałka do celu i nicki: kominiarka ukrywa, kto w niej siedzi. */
final class Hud {
    private record Way(Location at, String name) {}

    private final RobRunPlugin plugin;
    private final Map<UUID, List<String>> shown = new HashMap<>();
    private final Map<UUID, Way> ways = new HashMap<>();

    Hud(RobRunPlugin plugin) {
        this.plugin = plugin;
        plugin.timer(10, () -> plugin.players().forEach(this::update));
    }

    void join(Player p) {
        Scoreboard b = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective o = b.registerNewObjective("rr", Criteria.DUMMY, Msg.mm(plugin.profile(p).packLoaded ? "<font:robrun:icons>\uE010</font>" : "<gradient:#ff4d4d:#ffb347><b>ROB RUN"));
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        o.numberFormat(NumberFormat.blank());
        for (Role r : Role.values()) {
            Team t = b.registerNewTeam(r.team);
            t.color(switch (r) { case POLICE -> NamedTextColor.BLUE; case CRIMINAL -> NamedTextColor.RED; case OUTLAW -> NamedTextColor.GOLD; default -> NamedTextColor.WHITE; });
            if (r == Role.CRIMINAL) t.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
            t.setCanSeeFriendlyInvisibles(false);
        }
        shown.remove(p.getUniqueId());
        p.setScoreboard(b);
        teams();
    }

    /** Role wszystkich graczy na tablicach wszystkich graczy. */
    void teams() {
        for (Player viewer : plugin.players()) {
            Scoreboard b = viewer.getScoreboard();
            if (b == Bukkit.getScoreboardManager().getMainScoreboard()) continue;
            for (Player o : plugin.players()) {
                Team t = b.getTeam(plugin.profile(o).role.team);
                if (t != null && !t.hasEntry(o.getName())) t.addEntry(o.getName());
            }
        }
    }

    void waypoint(Player p, Location l, String name) { ways.put(p.getUniqueId(), new Way(l, name)); }

    void clearWaypoint(Player p) { ways.remove(p.getUniqueId()); }

    static String arrow(Player p, Location to) {
        double angle = Math.toDegrees(Math.atan2(-(to.getX() - p.getX()), to.getZ() - p.getZ())) - p.getYaw();
        int i = Math.floorMod((int) Math.round(angle / 45), 8);
        return new String[]{"⬆", "⬈", "➡", "⬊", "⬇", "⬋", "⬅", "⬉"}[i];
    }

    private void update(Player p) {
        Profile pr = plugin.profile(p);
        boolean g = pr.packLoaded;
        long now = System.currentTimeMillis();
        List<String> l = new ArrayList<>();
        l.add("<dark_gray>");
        l.add((g ? icon(switch (pr.role) { case CRIMINAL -> '\uE000'; case POLICE -> '\uE001'; case OUTLAW -> '\uE002'; default -> '\uE003'; }) : "") + pr.role.color + "<b>" + pr.role.label);
        l.add("<gray>" + switch (plugin.zone(p)) { case CITY -> Layout.DISTRICTS[Layout.district(p.getLocation().getBlockX())]; case MOTEL -> "Motel u Lenny'ego"; case PRISON -> "Więzienie"; default -> "Pustynia"; });
        if (pr.role == Role.CRIMINAL) {
            int n = pr.notoriety();
            l.add(g ? icon('\uE004').repeat(n) + icon('\uE005').repeat(5 - n) : "<gold>" + "★".repeat(n) + "<dark_gray>" + "★".repeat(5 - n));
            l.add("<gray>Premia: <green>+" + Rules.saleBonus(n) + "%");
            if (pr.wanted > 0) l.add((g ? icon('\uE006') : "") + "<red>Poszukiwany " + pr.wanted + "/3");
        }
        if (pr.role == Role.POLICE) l.add("<gray>Wypłata: <green>" + Msg.money(pr.salary));
        l.add("<black>");
        l.add((g ? icon('\uE007') : "<gray>Gotówka: ") + "<green>" + Msg.money(Items.cashOf(p)));
        if (pr.bankOpen) l.add((g ? icon('\uE008') : "<gray>Konto: ") + "<aqua>" + Msg.money(pr.bank));
        l.add((g ? icon('\uE009') : "<gray>Autorytet: ") + "<gold>" + pr.years + " " + years(pr.years));
        if (pr.jailed()) l.add("<red>Wolność za " + Msg.time((pr.jailUntil - now) / 1000));
        else if (pr.downed()) l.add("<red>Wykrwawisz się za " + Msg.time((pr.downedUntil - now) / 1000));
        var party = plugin.groups.party(p);
        if (party.size() > 1) {
            l.add("<dark_blue>");
            for (Player m : party) if (m != p) l.add((plugin.profile(m).downed() ? "<red>" : "<green>") + m.getName() + " <gray>" + (int) Math.ceil(m.getHealth() / 2) + "❤ "
                    + (m.getWorld() == p.getWorld() ? arrow(p, m.getLocation()) : ""));
        }
        String nav = null;
        if (pr.role == Role.POLICE && !plugin.police.calls.isEmpty()) {
            var c = plugin.police.calls.getLast();
            nav = "<red>" + arrow(p, c.at()) + " <white>" + c.what() + " <gray>" + (int) c.at().distance(p.getLocation()) + " m";
        } else if (ways.get(p.getUniqueId()) instanceof Way w) {
            if (w.at.distance(p.getLocation()) < 6) clearWaypoint(p);
            else nav = "<yellow>" + arrow(p, w.at) + " <white>" + w.name + " <gray>" + (int) w.at.distance(p.getLocation()) + " m";
        } else if (Items.is(p.getInventory().getItemInMainHand(), "radio")) {
            Player cop = plugin.police.nearest(p.getLocation(), 1000);
            nav = cop == null ? "<gray>Radio: cisza w eterze" : "<blue>" + arrow(p, cop.getLocation()) + " patrol " + (int) cop.getLocation().distance(p.getLocation()) + " m";
        }
        if (nav != null) { l.add("<dark_red>"); l.add(nav); }
        render(p, l);
    }

    static String years(int n) { return n == 1 ? "rok" : n % 10 >= 2 && n % 10 <= 4 && (n % 100 < 12 || n % 100 > 14) ? "lata" : "lat"; }

    private static String icon(char c) { return "<white><font:robrun:icons>" + c + "</font> "; }

    private void render(Player p, List<String> l) {
        if (l.equals(shown.get(p.getUniqueId()))) return;
        Objective o = p.getScoreboard().getObjective("rr");
        if (o == null) return;
        int old = shown.getOrDefault(p.getUniqueId(), List.of()).size();
        for (int i = 0; i < l.size(); i++) {
            var s = o.getScore("l" + i);
            s.setScore(l.size() - i);
            s.customName(Msg.mm(l.get(i)));
        }
        for (int i = l.size(); i < old; i++) p.getScoreboard().resetScores("l" + i);
        shown.put(p.getUniqueId(), List.copyOf(l));
    }

    void quit(Player p) { shown.remove(p.getUniqueId()); ways.remove(p.getUniqueId()); }
}
