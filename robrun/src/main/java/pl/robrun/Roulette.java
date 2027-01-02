package pl.robrun;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Jeden stół i jedno koło dla wszystkich: 20 s obstawiania, 8 s kręcenia, wynik. */
final class Roulette {
    private static final long[] CHIPS = {1_000, 5_000, 25_000, 50_000, 100_000};
    private static final long MAX = 200_000;
    private static final int BET = 20, SPIN = 8, SHOW = 4;

    private final RobRunPlugin plugin;
    private final Map<UUID, Map<String, Long>> bets = new HashMap<>();
    private final Map<UUID, Integer> chip = new HashMap<>();
    private final Map<UUID, Menu> open = new HashMap<>();
    private int clock, result = -1;

    Roulette(RobRunPlugin plugin) {
        this.plugin = plugin;
        plugin.timer(20, this::tick);
    }

    private void tick() {
        open.entrySet().removeIf(e -> {
            Player p = plugin.getServer().getPlayer(e.getKey());
            return p == null || p.getOpenInventory().getTopInventory().getHolder() != e.getValue();
        });
        if (open.isEmpty() && bets.isEmpty()) { clock = 0; return; }
        clock++;
        if (clock == BET) result = ThreadLocalRandom.current().nextInt(37);
        if (clock == BET + SPIN) settle();
        if (clock >= BET + SPIN + SHOW) { clock = 0; result = -1; }
        open.forEach((id, m) -> {
            draw(m);
            if (clock >= BET && clock < BET + SPIN) m.player.playSound(m.player, Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.5f);
        });
    }

    private void settle() {
        bets.forEach((id, b) -> {
            long win = 0, stake = 0;
            for (var e : b.entrySet()) { stake += e.getValue(); win += e.getValue() * Rules.rouletteReturn(e.getKey(), result); }
            Player p = plugin.getServer().getPlayer(id);
            if (p == null) return;
            String c = result == 0 ? "<green>" : Rules.isRed(result) ? "<red>" : "<dark_gray>";
            Msg.send(p, "Ruletka: " + c + "<b>" + result + "<reset> <gray>— " + (win > 0 ? "<green>wygrywasz " + Msg.money(win) : "<red>tracisz " + Msg.money(stake)));
            if (win > 0) { Items.addMoney(p, "chips", win); p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, 1, 1.4f); }
        });
        bets.clear();
    }

    void open(Player p) {
        if (Items.money(p, "chips") == 0 && !bets.containsKey(p.getUniqueId())) { Msg.error(p, "Kup najpierw żetony u Lenny'ego."); return; }
        Menu m = new Menu(p, "Ruletka", 6);
        open.put(p.getUniqueId(), m);
        draw(m);
        m.open();
    }

    private void draw(Menu m) {
        Player p = m.player;
        m.clear();
        // plansza: 3 wiersze po 9 liczb + 0, dalej zakłady zewnętrzne
        for (int n = 1; n <= 36; n++) bet(m, n - 1, "n" + n, Rules.isRed(n) ? Material.RED_CONCRETE : Material.BLACK_CONCRETE,
                (Rules.isRed(n) ? "<red>" : "<gray>") + n, 35, n);
        bet(m, 36, "n0", Material.LIME_CONCRETE, "<green>0", 35, 1);
        bet(m, 37, "red", Material.RED_WOOL, "<red>Czerwone", 1, 1);
        bet(m, 38, "black", Material.BLACK_WOOL, "<gray>Czarne", 1, 1);
        bet(m, 39, "even", Material.WHITE_WOOL, "<white>Parzyste", 1, 1);
        bet(m, 40, "odd", Material.LIGHT_GRAY_WOOL, "<white>Nieparzyste", 1, 1);
        bet(m, 41, "low", Material.YELLOW_WOOL, "<yellow>1–18", 1, 1);
        bet(m, 42, "high", Material.ORANGE_WOOL, "<gold>19–36", 1, 1);
        for (int i = 1; i <= 3; i++) {
            bet(m, 44 + i, "d" + i, Material.BLUE_WOOL, "<blue>Tuzin " + (i * 12 - 11) + "–" + i * 12, 2, i);
            bet(m, 47 + i, "c" + i, Material.CYAN_WOOL, "<aqua>Kolumna " + i, 2, i);
        }
        int ci = chip.getOrDefault(p.getUniqueId(), 0);
        m.set(51, Items.icon("chips", "<light_purple>Żeton: " + Msg.money(CHIPS[ci]), "Masz: <white>" + Msg.money(Items.money(p, "chips")), "<yellow>Kliknij, aby zmienić nominał"),
                c -> { chip.put(p.getUniqueId(), (ci + 1) % CHIPS.length); draw(m); });
        m.set(52, Items.icon(Material.BARRIER, "<red>Zdejmij wszystkie zakłady"), c -> {
            if (clock >= BET) return;
            long back = bets.getOrDefault(p.getUniqueId(), Map.of()).values().stream().mapToLong(Long::longValue).sum();
            bets.remove(p.getUniqueId());
            if (back > 0) Items.addMoney(p, "chips", back);
            draw(m);
        });
        boolean spin = clock >= BET && clock < BET + SPIN, done = clock >= BET + SPIN;
        int shown = spin ? ThreadLocalRandom.current().nextInt(37) : result;
        ItemStack wheel = !spin && !done ? new ItemStack(Material.CLOCK, Math.max(1, BET - clock))
                : new ItemStack(shown == 0 ? Material.LIME_CONCRETE : Rules.isRed(shown) ? Material.RED_CONCRETE : Material.BLACK_CONCRETE, Math.max(1, shown));
        m.set(53, Items.icon(wheel, !spin && !done ? "<yellow>Koniec obstawiania za " + (BET - clock) + " s" : spin ? "<gold>Kręci się… " + shown : "<gold><b>Wynik: " + shown), null);
    }

    private void bet(Menu m, int slot, String id, Material mat, String name, int pays, int amount) {
        Player p = m.player;
        long on = bets.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(id, 0L);
        ItemStack it = new ItemStack(on > 0 ? Material.GOLD_BLOCK : mat, amount);
        m.set(slot, Items.icon(it, name, "Wypłata " + pays + ":1", on > 0 ? "<gold>Twój zakład: " + Msg.money(on) : "Kliknij, aby postawić"), c -> {
            if (clock >= BET) { p.sendActionBar(Msg.mm("<red>Za późno!")); return; }
            long v = CHIPS[chip.getOrDefault(p.getUniqueId(), 0)];
            if (on + v > MAX) { Msg.error(p, "Maksymalnie " + Msg.money(MAX) + " na pole."); return; }
            if (!Items.takeMoney(p, "chips", v)) { Msg.error(p, "Za mało żetonów."); return; }
            bets.computeIfAbsent(p.getUniqueId(), k -> new LinkedHashMap<>()).merge(id, v, Long::sum);
            draw(m);
        });
    }

    /** Gracz wychodzi z gry: zakłady wracają, dopóki koło nie ruszyło. */
    void quit(Player p) {
        var b = bets.remove(p.getUniqueId());
        if (b != null && clock < BET) Items.addMoney(p, "chips", b.values().stream().mapToLong(Long::longValue).sum());
        open.remove(p.getUniqueId());
    }
}
