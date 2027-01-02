package pl.robrun;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Rajd federalny: co 7 dni majątek przepada, a w zamian rosną lata odsiadki (autorytet). */
final class Wipe {
    private final RobRunPlugin plugin;
    private long next;

    Wipe(RobRunPlugin plugin) {
        this.plugin = plugin;
        next = plugin.state.getLong("next-wipe");
        plugin.timer(20, this::tick);
    }

    private int days() { return plugin.getConfig().getInt("wipe-days", 7); }

    private void schedule() {
        next = System.currentTimeMillis() + days() * 86_400_000L;
        plugin.state.set("next-wipe", next);
        plugin.saveState();
    }

    long left() { return days() <= 0 ? -1 : next - System.currentTimeMillis(); }

    private void tick() {
        if (days() <= 0) { next = 0; return; } // wyłączony zegar; po włączeniu liczy od nowa
        if (next == 0) schedule();
        long s = left() / 1000;
        if (s == 86_400 || s == 3_600 || s == 600 || s == 60 || s == 10)
            for (Player p : plugin.players()) Msg.title(p, "<red>RAJD FEDERALNY", "<gray>za " + Msg.time(s), 4);
        if (s <= 0) run();
    }

    long assets(Player p, Profile pr) {
        long sum = pr.bank + pr.stash + pr.salary + pr.spent / 2 + plugin.bases.assets(pr.id);
        return sum + (p == null ? pr.carried : carried(p));
    }

    static long carried(Player p) {
        long sum = 0;
        for (ItemStack it : p.getInventory().getContents()) sum += Cars.value(it);
        return sum;
    }

    void run() {
        backup();
        long id = System.currentTimeMillis();
        plugin.robbery.resetAll();
        plugin.cars.removeAll();
        plugin.market.kitAt.clear(); // po rajdzie zestaw startowy należy się każdemu
        for (Profile pr : plugin.allProfiles()) {
            Player p = plugin.getServer().getPlayer(pr.id);
            int years = Rules.jailYears(assets(p, pr));
            pr.years += years;
            pr.wipe();
            if (p != null) {
                pr.wipedId = id; // kto jest offline, straci ekwipunek przy wejściu
                if (pr.cargo != null) plugin.cargo.take(p);
                p.closeInventory();
                plugin.resetPlayer(p);
                Msg.title(p, "<red>RAJD FEDERALNY", "<gray>Dostajesz <gold>" + years + " " + Hud.years(years) + "</gold> — autorytet: <gold>" + pr.years, 6);
                p.playSound(p, Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.2f);
            }
            plugin.saveProfile(pr);
        }
        plugin.bases.wipe();
        plugin.groups.wipe();
        plugin.state.set("last-wipe", id);
        schedule();
    }

    /** Kopia danych, gdyby ktoś odpalił rajd przez pomyłkę. */
    private void backup() {
        File dir = new File(plugin.getDataFolder(), "backup/" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")));
        plugin.saveAll();
        try (var files = Files.walk(plugin.getDataFolder().toPath())) {
            for (var f : files.filter(f -> f.toString().endsWith(".yml") && !f.toString().contains("backup")).toList()) {
                var to = dir.toPath().resolve(plugin.getDataFolder().toPath().relativize(f));
                Files.createDirectories(to.getParent());
                Files.copy(f, to, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (java.io.IOException e) { plugin.getLogger().warning("Kopia zapasowa: " + e); }
    }
}
