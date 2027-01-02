package pl.robrun;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** Menu w skrzynce. Z wczytaną paczką TXT dostaje ciemne tło narysowane czcionką. */
final class Menu implements InventoryHolder {
    private final Inventory inv;
    private final Map<Integer, Consumer<InventoryClickEvent>> clicks = new HashMap<>();
    final Player player;
    Runnable onClose;

    Menu(Player p, String title, int rows) {
        player = p;
        Component t = Msg.mm("<dark_gray>" + title);
        if (RobRunPlugin.get().profile(p).packLoaded && (rows == 3 || rows == 6)) {
            t = Component.text().append(Component.text("\uE100" + (rows == 6 ? "\uE101" : "\uE102") + "\uE103")
                            .font(Key.key("robrun", "gui")).color(NamedTextColor.WHITE))
                    .append(Msg.mm("<#ff6b4a><b>" + title)).build();
        }
        inv = Bukkit.createInventory(this, rows * 9, t);
    }

    @Override public Inventory getInventory() { return inv; }

    Menu set(int slot, ItemStack it, Consumer<InventoryClickEvent> click) {
        inv.setItem(slot, it);
        if (click != null) clicks.put(slot, click); else clicks.remove(slot);
        return this;
    }

    Menu back(int slot, Runnable r) { return set(slot, Items.icon(Material.ARROW, "<gray>« Wróć"), c -> r.run()); }

    void clear() { inv.clear(); clicks.clear(); }

    void open() { player.openInventory(inv); }

    void click(InventoryClickEvent e) {
        var c = clicks.get(e.getRawSlot());
        if (c != null) {
            player.playSound(player, org.bukkit.Sound.UI_BUTTON_CLICK, 0.4f, 1.3f);
            c.accept(e);
        }
    }
}
