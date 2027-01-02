package pl.robrun;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Czynności trwające kilka sekund. Przerywa je ruch, obrażenia i zmiana przedmiotu w ręce. */
final class Actions {
    private record Running(Location at, int slot, long start, long millis, BossBar bar, Runnable done) {}

    private final RobRunPlugin plugin;
    private final Map<UUID, Running> running = new HashMap<>();

    Actions(RobRunPlugin plugin) {
        this.plugin = plugin;
        plugin.timer(2, this::tick);
    }

    boolean busy(Player p) { return running.containsKey(p.getUniqueId()); }

    void start(Player p, String label, double seconds, Runnable done) {
        if (busy(p)) return;
        BossBar bar = BossBar.bossBar(Msg.mm("<yellow>" + label), 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        p.showBossBar(bar);
        running.put(p.getUniqueId(), new Running(p.getLocation(), p.getInventory().getHeldItemSlot(),
                System.currentTimeMillis(), (long) (seconds * 1000), bar, done));
    }

    void cancel(Player p) {
        Running r = running.remove(p.getUniqueId());
        if (r != null) {
            p.hideBossBar(r.bar);
            p.sendActionBar(Msg.mm("<red>Przerwano"));
        }
    }

    private void tick() {
        for (UUID id : java.util.List.copyOf(running.keySet())) {
            Running r = running.get(id);
            Player p = plugin.getServer().getPlayer(id);
            if (p == null) { running.remove(id); continue; }
            if (p.getWorld() != r.at.getWorld() || p.getLocation().distanceSquared(r.at) > 1.7 * 1.7
                    || p.getInventory().getHeldItemSlot() != r.slot || plugin.profile(p).helpless()) { cancel(p); continue; }
            float f = (System.currentTimeMillis() - r.start) / (float) r.millis;
            if (f >= 1) {
                running.remove(id);
                p.hideBossBar(r.bar);
                p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.7f);
                r.done.run();
            } else {
                r.bar.progress(Math.clamp(f, 0f, 1f));
                if (plugin.getServer().getCurrentTick() % 10 < 2) p.playSound(p, Sound.BLOCK_TRIPWIRE_CLICK_ON, 0.4f, 1.4f);
            }
        }
    }
}
