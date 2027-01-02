package pl.robrun;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import io.papermc.paper.event.player.PlayerClientLoadedWorldEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class RobRunPlugin extends JavaPlugin implements Listener {
    /** Zwiększ, gdy zmieni się układ miasta — plugin odbuduje je przy starcie. */
    private static final int MAP_VERSION = 1;
    private static RobRunPlugin instance;

    private World world;
    private final Map<UUID, Profile> profiles = new HashMap<>();
    YamlConfiguration state;
    Points points;
    Npcs npcs;
    Actions actions;
    Weapons weapons;
    Law law;
    Police police;
    Robbery robbery;
    Cargo cargo;
    Cars cars;
    Market market;
    Roulette roulette;
    Bases bases;
    Groups groups;
    Hud hud;
    Phone phone;
    Wipe wipe;
    private PackServer pack;

    static RobRunPlugin get() { return instance; }

    World world() { return world; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        new File(getDataFolder(), "players").mkdirs();
        state = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "state.yml"));
        points = new Points(new File(getDataFolder(), "points.yml"));
        createWorld();
        npcs = new Npcs(this);
        actions = new Actions(this);
        weapons = new Weapons(this);
        groups = new Groups(this);
        hud = new Hud(this);
        law = new Law(this);
        police = new Police(this);
        robbery = new Robbery(this);
        cargo = new Cargo(this);
        cars = new Cars(this);
        bases = new Bases(this);
        market = new Market(this);
        roulette = new Roulette(this);
        phone = new Phone(this);
        wipe = new Wipe(this);
        pack = new PackServer(this);
        npcs.spawnAll();
        for (int i = 0; i < Layout.BRIDGES.length; i++) police.lower(i);
        for (Listener l : new Listener[]{this, law, new Interactions(this)}) getServer().getPluginManager().registerEvents(l, this);
        new Commands(this);
        timer(20 * 60 * 3, this::saveAll);
        timer(5, () -> players().forEach(cargo::face));
        for (Player p : Bukkit.getOnlinePlayers()) join(p);
    }

    @Override
    public void onDisable() {
        if (wipe == null) return;
        robbery.resetAll();
        for (Player p : players()) leave(p);
        cars.removeAll();
        npcs.removeAll();
        saveAll();
        pack.stop();
    }

    private void createWorld() {
        String name = getConfig().getString("world", "rob_run");
        world = new WorldCreator(name).generator(new CityGenerator()).generateStructures(false).createWorld();
        for (GameRule<Boolean> r : List.of(GameRule.DO_MOB_SPAWNING, GameRule.DO_WEATHER_CYCLE, GameRule.DO_FIRE_TICK, GameRule.MOB_GRIEFING, GameRule.ANNOUNCE_ADVANCEMENTS,
                GameRule.DO_TRADER_SPAWNING, GameRule.DO_PATROL_SPAWNING, GameRule.DO_INSOMNIA, GameRule.SHOW_DEATH_MESSAGES, GameRule.LOCATOR_BAR, GameRule.NATURAL_REGENERATION))
            world.setGameRule(r, false);
        world.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        world.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, getConfig().getBoolean("daylight-cycle", true));
        world.getWorldBorder().setCenter(0, Layout.WORLD_CENTER_Z);
        world.getWorldBorder().setSize(Layout.WORLD_SIZE);
        if (state.getInt("map-version") < MAP_VERSION && getConfig().getBoolean("auto-build", true)) buildMap();
        // postacie stoją na stałe, więc ich chunki też
        for (Point p : points.all()) if (p.type().npc() || p.type() == Point.Type.SIGN) world.addPluginChunkTicket(p.x() >> 4, p.z() >> 4, this);
    }

    void buildMap() {
        long t = System.currentTimeMillis();
        getLogger().info("Buduję Looty Bay… (tylko za pierwszym razem)");
        world.setTime(1000);
        new CityBuilder(world, points).buildAll();
        state.set("map-version", MAP_VERSION);
        saveState();
        getLogger().info("Miasto gotowe w " + (System.currentTimeMillis() - t) / 1000 + " s, punktów: " + points.all().size());
    }

    // ------------------------------------------------------------------ narzędzia

    void timer(int period, Runnable r) { Bukkit.getScheduler().runTaskTimer(this, r, period, period); }

    void later(int ticks, Runnable r) { Bukkit.getScheduler().runTaskLater(this, r, ticks); }

    List<Player> players() { return world == null ? List.of() : world.getPlayers().stream().filter(p -> p.getGameMode() != GameMode.SPECTATOR && profiles.containsKey(p.getUniqueId())).toList(); }

    Location spawn() { return new Location(world, 0.5, Layout.Y + 1, Layout.MOTEL_Z + 18.5, 180, 0); }

    Layout.Zone zone(Entity e) { return Layout.zone(e.getLocation().getBlockX(), e.getLocation().getBlockZ()); }

    boolean shootable(Entity e) {
        if (e instanceof Player p) return p.getGameMode() == GameMode.SURVIVAL && !profile(p).jailed();
        return npcs.isNpc(e);
    }

    // ------------------------------------------------------------------ profile

    Profile profile(Player p) {
        Profile pr = profiles.computeIfAbsent(p.getUniqueId(), this::read);
        pr.name = p.getName();
        return pr;
    }

    private File file(UUID id) { return new File(getDataFolder(), "players/" + id + ".yml"); }

    private Profile read(UUID id) {
        Profile pr = new Profile(id);
        File f = file(id);
        if (f.exists()) pr.load(YamlConfiguration.loadConfiguration(f));
        else pr.wipedId = state.getLong("last-wipe");
        return pr;
    }

    void saveProfile(Profile pr) {
        YamlConfiguration y = new YamlConfiguration();
        pr.save(y);
        try { y.save(file(pr.id)); } catch (IOException e) { getLogger().severe("Zapis " + pr.name + ": " + e); }
    }

    /** Zmiana w profilu, także gdy gracz jest offline. */
    void withProfile(UUID id, Consumer<Profile> c) {
        Profile pr = profiles.get(id);
        boolean loaded = pr != null;
        if (!loaded) pr = read(id);
        c.accept(pr);
        if (!loaded) saveProfile(pr);
    }

    /** Wszyscy, którzy kiedykolwiek grali. */
    Collection<Profile> allProfiles() {
        List<Profile> out = new ArrayList<>(profiles.values());
        File[] files = new File(getDataFolder(), "players").listFiles();
        if (files != null) for (File f : files) {
            try {
                UUID id = UUID.fromString(f.getName().replace(".yml", ""));
                if (!profiles.containsKey(id)) out.add(read(id));
            } catch (IllegalArgumentException ignored) { /* obcy plik w katalogu */ }
        }
        return out;
    }

    void saveState() { try { state.save(new File(getDataFolder(), "state.yml")); } catch (IOException e) { getLogger().severe("state.yml: " + e); } }

    void saveAll() {
        profiles.values().forEach(this::saveProfile);
        bases.save();
        groups.save();
        saveState();
    }

    // ------------------------------------------------------------------ wejście i wyjście

    /** Telefon w ostatnim miejscu paska, blokada w trzecim rzędzie torby. */
    void fixInventory(Player p) {
        var inv = p.getInventory();
        boolean big = profile(p).bigBag;
        ItemStack displaced = null;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (Items.is(it, "phone") && i != 8 || Items.is(it, "locked") && (big || i < 27 || i > 35)) inv.setItem(i, null);
        }
        if (!Items.is(inv.getItem(8), "phone")) { displaced = inv.getItem(8); inv.setItem(8, Items.of("phone")); }
        List<ItemStack> extra = new ArrayList<>();
        if (!big) for (int i = 27; i <= 35; i++) {
            ItemStack it = inv.getItem(i);
            if (Items.is(it, "locked")) continue;
            if (it != null && !it.isEmpty()) extra.add(it);
            inv.setItem(i, Items.of("locked"));
        }
        if (displaced != null) extra.add(displaced);
        extra.forEach(it -> Items.give(p, it));
    }

    void resetPlayer(Player p) {
        p.leaveVehicle();
        p.getInventory().clear();
        p.getEnderChest().clear();
        law.pose(p, null);
        p.setGlowing(false);
        p.setHealth(20);
        p.setFoodLevel(20);
        p.teleport(spawn());
        law.setRole(p, Role.OUTLAW);
        market.starterKit(p);
        fixInventory(p);
    }

    private void join(Player p) {
        Profile pr = profile(p);
        boolean here = p.getWorld() == world;
        if (!here && !getConfig().getBoolean("teleport-on-join", true)) return;
        pr.clearCombat();
        p.setGameMode(p.hasPermission("robrun.admin") && p.getGameMode() == GameMode.CREATIVE ? GameMode.CREATIVE : GameMode.SURVIVAL);
        if (pr.deposit != null) { police.restoreDeposit(p, pr); pr.role = Role.OUTLAW; p.teleport(spawn()); }
        long lastWipe = state.getLong("last-wipe");
        if (!here || !pr.welcomed || pr.wipedId < lastWipe || pr.punishOnJoin) {
            pr.wipedId = lastWipe;
            if (pr.punishOnJoin) Msg.send(p, "<red>Wyszedłeś w trakcie walki, więc twoje rzeczy przepadły.");
            pr.punishOnJoin = false;
            if (!here && pr.welcomed) p.teleport(spawn()); else resetPlayer(p);
        }
        if (pr.jailed()) p.teleport(police.cell());
        law.pose(p, null);
        if (pr.role == Role.CRIMINAL && !Items.is(p.getInventory().getHelmet(), "mask")) p.getInventory().setHelmet(Items.of("mask"));
        fixInventory(p);
        hud.join(p);
    }

    /** Okno z pytaniem o paczkę znika razem z ekranem wczytywania świata, więc pytamy dopiero po nim. */
    @EventHandler
    public void onLoaded(PlayerClientLoadedWorldEvent e) {
        Player p = e.getPlayer();
        Profile pr = profile(p);
        if (p.getWorld() != world) return;
        if (!pr.packSent) { pr.packSent = true; pack.send(p); }
        if (!pr.welcomed) {
            pr.welcomed = true;
            Msg.title(p, "<gradient:#ff4d4d:#ffb347><b>ROB RUN", "<gray>Wolny i bez grosza", 5);
            later(100, () -> { if (p.isOnline()) phone.help(p); });
        }
    }

    private void leave(Player p) {
        Profile pr = profiles.get(p.getUniqueId());
        if (pr == null) return;
        actions.cancel(p);
        roulette.quit(p);
        if (p.getWorld() == world) {
            if (pr.cargo != null) cargo.drop(p);
            law.quit(p, pr);
            cars.quit(p, pr);
            if (pr.role == Role.POLICE) police.endDuty(p, false);
        }
        groups.leave(p, true);
        hud.quit(p);
        weapons.forget(p);
        if (p.getWorld() == world) pr.carried = Wipe.carried(p);
        saveProfile(pr);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent e) { join(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        leave(e.getPlayer());
        profiles.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (e.getFrom() == world) {
            Profile pr = profile(p);
            if (pr.cargo != null) cargo.take(p);
            if (pr.role == Role.POLICE) police.endDuty(p, false);
            law.pose(p, null);
            p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        } else if (p.getWorld() == world) { fixInventory(p); hud.join(p); }
    }

    @EventHandler
    public void onPack(PlayerResourcePackStatusEvent e) {
        boolean ok = e.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED;
        Profile pr = profile(e.getPlayer());
        if (ok && !pr.packLoaded) { pr.packLoaded = true; hud.join(e.getPlayer()); }
        if (e.getStatus() == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD)
            getLogger().warning("Gracz " + e.getPlayer().getName() + " nie pobrał paczki TXT — otwórz port " + getConfig().getInt("resource-pack.port", 8163) + " albo ustaw resource-pack.url");
    }
}
