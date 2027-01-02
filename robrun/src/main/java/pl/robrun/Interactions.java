package pl.robrun;

import com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerRecipeDiscoverEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Kliknięcia, ekwipunek i ochrona mapy. Rozdziela zdarzenia do właściwych systemów. */
final class Interactions implements Listener {
    private final RobRunPlugin plugin;

    Interactions(RobRunPlugin plugin) { this.plugin = plugin; }

    private boolean in(Player p) { return p.getWorld() == plugin.world(); }

    private boolean admin(Player p) { return p.getGameMode() == org.bukkit.GameMode.CREATIVE && p.hasPermission("robrun.admin"); }

    // ------------------------------------------------------------------ PPM / LPM

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.PHYSICAL) { if (b != null && b.getType() == Material.FARMLAND) e.setCancelled(true); return; }
        if (!e.getAction().isRightClick()) return;
        Profile pr = plugin.profile(p);
        ItemStack it = e.getItem();
        Items.Kind kind = Items.kind(it);
        if (pr.helpless()) { e.setCancelled(true); return; }
        if (e.getHand() != EquipmentSlot.HAND) { if (kind != null || b != null && plugin.points.at(b) != null) e.setCancelled(true); return; }
        boolean gun = kind == Items.Kind.WEAPON;
        if (pr.cargo != null && p.isSneaking()) { e.setCancelled(true); plugin.cargo.drop(p); return; }
        if (b != null) {
            Point pt = plugin.points.at(b);
            if (pt != null) { e.setCancelled(true); point(p, pt); return; }
            if (pr.role == Role.POLICE) {
                var vault = plugin.robbery.openVaultNear(b.getLocation().add(0.5, 0.5, 0.5));
                if (vault != null) { e.setCancelled(true); plugin.robbery.secureVault(p, vault); return; }
            }
            if (!p.isSneaking() && plugin.bases.interact(p, b)) { e.setCancelled(true); return; }
        }
        if (gun) { e.setCancelled(true); plugin.weapons.pull(p); return; }
        if (kind != null && use(p, it)) { e.setCancelled(true); return; }
        if (b != null && !admin(p)) {
            // bloki miasta: działają tylko zwykłe drzwi motelu, reszta jest dekoracją
            boolean motelDoor = b.getBlockData() instanceof org.bukkit.block.data.type.Door && plugin.zone(p) == Layout.Zone.MOTEL;
            // DENY kończy też stawianie bloku, więc zwykłych ścian i podłóg nie ruszamy; kucając, blok się stawia, a nie używa
            boolean placing = it != null && it.getType().isBlock() && p.isSneaking();
            if (!motelDoor && !placing && b.getType().isInteractable()) e.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    private void point(Player p, Point pt) {
        switch (pt.type()) {
            case ATM -> plugin.market.atm(p, pt);
            case PARKING -> plugin.cars.parking(p);
            case SUSPICIOUS -> plugin.market.suspicious(p);
            case ROULETTE -> plugin.roulette.open(p);
            case PLOT -> plugin.bases.terminal(p, Integer.parseInt(pt.data()));
            case SETTLEMENT -> plugin.bases.settlement(p, Integer.parseInt(pt.data()));
            default -> { if (pt.type().heist) plugin.robbery.interact(p, pt); }
        }
    }

    private boolean use(Player p, ItemStack it) {
        switch (Items.id(it)) {
            case "phone" -> plugin.phone.open(p);
            case "police_menu" -> plugin.police.menu(p);
            case "cuffs" -> plugin.police.order(p);
            case "medkit" -> {
                if (p.getHealth() >= 20) { p.sendActionBar(Msg.mm("<gray>Jesteś zdrowy")); return true; }
                plugin.actions.start(p, "Opatrujesz rany…", 2, () -> {
                    if (!Items.take(p, "medkit", 1)) return;
                    p.setHealth(Math.min(20, p.getHealth() + 10));
                    p.getWorld().playSound(p, Sound.ITEM_HONEY_BOTTLE_DRINK, 1, 1.4f);
                });
            }
            case "smoke" -> { return false; } // śnieżka leci sama
            default -> {
                // meble i materiały idą do BlockPlaceEvent, reszta nic nie robi
                return Items.kind(it) != Items.Kind.FURNITURE && !it.getType().isEdible() && Items.kind(it) != Items.Kind.GEAR;
            }
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Profile pr = plugin.profile(p);
        if (pr.helpless()) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        Cars.Car car = plugin.cars.at(e.getRightClicked());
        if (car != null) { plugin.cars.click(p, car); return; }
        Point npc = plugin.npcs.byEntity.get(e.getRightClicked().getUniqueId());
        if (npc != null) {
            switch (npc.type()) {
                case LENNY -> plugin.market.lenny(p);
                case FENCE -> plugin.market.fence(p, npc);
                case SMUGGLER -> plugin.market.smuggler(p, npc);
                case BANKER -> plugin.market.banker(p);
                case POLICE_DESK -> plugin.police.desk(p);
                default -> { if (Weapons.gun(hand) != null) plugin.weapons.pull(p); }
            }
            return;
        }
        if (e.getRightClicked() instanceof Player v) {
            if (Items.is(hand, "cuffs")) { plugin.police.cuff(p, v); return; }
            if (plugin.law.tryRevive(p, v)) return;
        }
        if (Weapons.gun(hand) != null) plugin.weapons.pull(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityAt(PlayerInteractAtEntityEvent e) { if (in(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onMount(EntityMountEvent e) {
        if (e.getEntity() instanceof Player p && in(p) && plugin.profile(p).helpless()) e.setCancelled(true);
    }

    /** F: w aucie klakson/syrena, z bronią przeładowanie, Shift + F kominiarka. Nic nie trafia do drugiej ręki. */
    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        e.setCancelled(true);
        Cars.Car car = plugin.cars.drivenBy(p);
        if (car != null) plugin.cars.horn(p, car);
        else if (p.isSneaking()) plugin.law.mask(p);
        else plugin.weapons.reload(p);
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) {
        Player p = e.getPlayer();
        if (in(p) && plugin.profile(p).cargo != null && Weapons.gun(p.getInventory().getItem(e.getNewSlot())) != null) plugin.cargo.drop(p);
    }

    // ------------------------------------------------------------------ granat dymny

    @EventHandler
    public void onSmoke(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof Snowball s) || !Items.is(s.getItem(), "smoke")) return;
        Location l = s.getLocation();
        l.getWorld().playSound(l, Sound.ENTITY_GENERIC_EXTINGUISH_FIRE, 2, 0.7f);
        for (int i = 0; i < 16; i++) plugin.later(i * 10, () -> {
            l.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, l, 90, 2.5, 1.2, 2.5, 0.005);
            for (Player p : l.getNearbyPlayers(4)) p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 30, 0, false, false));
        });
    }

    // ------------------------------------------------------------------ ekwipunek

    private static boolean locked(ItemStack it) { return Items.is(it, "locked") || Items.is(it, "phone") || Items.is(it, "mask") || Items.is(it, "police_menu") || Items.is(it, "cuffs"); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !in(p)) return;
        var top = e.getView().getTopInventory();
        if (top.getHolder() instanceof Menu m) {
            e.setCancelled(true);
            if (e.getClickedInventory() == top && e.getClick() != org.bukkit.event.inventory.ClickType.DOUBLE_CLICK) m.click(e);
            return;
        }
        ItemStack hot = e.getHotbarButton() >= 0 ? p.getInventory().getItem(e.getHotbarButton()) : null;
        if (locked(e.getCurrentItem()) || locked(e.getCursor()) || locked(hot)) { e.setCancelled(true); return; }
        if (plugin.profile(p).helpless()) { e.setCancelled(true); return; }
        if (e.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND) { e.setCancelled(true); return; }
        // ładunku nie chowa się do kieszeni: wyjęty z bagażnika ląduje na plecach
        if (Items.kind(e.getCurrentItem()) == Items.Kind.CARGO && e.getClickedInventory() == top) {
            e.setCancelled(true);
            ItemStack c = e.getCurrentItem().clone();
            if (plugin.profile(p).cargo != null) return;
            e.getClickedInventory().setItem(e.getSlot(), null);
            p.closeInventory();
            plugin.cargo.carry(p, c);
            return;
        }
        // gotówka łączy się w jeden plik
        if (Items.kind(e.getCurrentItem()) == Items.Kind.CASH && e.getClickedInventory() == top && top.getHolder() != null && !(top.getHolder() instanceof Player)) {
            e.setCancelled(true);
            long v = Items.amount(e.getCurrentItem());
            e.getClickedInventory().setItem(e.getSlot(), null);
            Items.addCash(p, v);
            return;
        }
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR && locked(e.getCursor())) e.setCancelled(true);
        // policjant nie wynosi sprzętu wydziału
        if (plugin.profile(p).role == Role.POLICE && top.getHolder() != null && !(top.getHolder() instanceof Player)) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && in(p) && (e.getView().getTopInventory().getHolder() instanceof Menu || plugin.profile(p).helpless())) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Menu m && m.onClose != null) m.onClose.run();
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        ItemStack it = e.getItemDrop().getItemStack();
        if (locked(it) || plugin.profile(p).helpless() || plugin.profile(p).role == Role.POLICE) { e.setCancelled(true); return; }
        if (Items.kind(it) == Items.Kind.CASH) {
            e.getItemDrop().customName(Msg.mm("<green>" + Msg.money(Items.amount(it))));
            e.getItemDrop().setCustomNameVisible(true);
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p) || !in(p)) return;
        ItemStack it = e.getItem().getItemStack();
        Items.Kind k = Items.kind(it);
        if (k == null) return;
        e.setCancelled(true);
        Profile pr = plugin.profile(p);
        if (pr.helpless()) return;
        if (pr.role == Role.POLICE) {
            // policjant podnosi łup jako dowód: od razu trafia do wydziału
            long v = Cars.value(it);
            if (v > 0) {
                pr.salary += v * plugin.getConfig().getInt("police.loot-percent", 25) / 100;
                p.sendActionBar(Msg.mm("<green>Skonfiskowano łup za " + Msg.money(v)));
            }
            e.getItem().remove();
            return;
        }
        if (k == Items.Kind.CARGO) {
            if (pr.cargo == null && plugin.cargo.carry(p, it)) e.getItem().remove();
            return;
        }
        if (k != Items.Kind.CASH && k != Items.Kind.CHIP && p.getInventory().firstEmpty() < 0) return;
        e.getItem().remove();
        Items.give(p, it);
        p.playSound(p, Sound.ENTITY_ITEM_PICKUP, 0.5f, 1);
    }

    @EventHandler
    public void onMerge(ItemMergeEvent e) { if (Items.amount(e.getEntity().getItemStack()) > 0) e.setCancelled(true); }

    // ------------------------------------------------------------------ ochrona świata

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (!in(p) || admin(p)) return;
        if (plugin.points.at(e.getBlock()) != null || !plugin.bases.breakBlock(p, e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        if (admin(p) && Items.id(e.getItemInHand()) == null) return;
        if (plugin.profile(p).helpless() || !plugin.bases.place(p, e.getBlockPlaced(), e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler
    public void onPhysics(BlockPhysicsEvent e) { if (e.getBlock().getWorld() == plugin.world() && e.getBlock().getType() == Material.NETHER_WART) e.setCancelled(true); }

    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getLocation().getWorld() == plugin.world() && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.COMMAND) e.setCancelled(true);
    }

    @EventHandler public void onFood(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && in(p)) { e.setCancelled(true); p.setFoodLevel(20); } }

    @EventHandler public void onCraft(CraftItemEvent e) { if (e.getWhoClicked() instanceof Player p && in(p)) e.setCancelled(true); }

    // bez wyskakujących okienek o recepturach i postępach za zdobyte przedmioty
    @EventHandler public void onRecipe(PlayerRecipeDiscoverEvent e) { if (in(e.getPlayer())) e.setCancelled(true); }

    @EventHandler public void onAdvancement(PlayerAdvancementCriterionGrantEvent e) { if (in(e.getPlayer())) e.setCancelled(true); }

    @EventHandler public void onBed(PlayerBedEnterEvent e) { if (in(e.getPlayer())) e.setCancelled(true); }
}
