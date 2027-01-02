package pl.robrun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** 17 giwer z wersjami Mk1–Mk3. Strzelanie to hitscan: PPM strzela, F przeładowuje, kucanie celuje. */
final class Weapons {
    enum Type {
        PISTOL("Pistolet", "ammo_pistol", 40, 2.2, 1), SMG("Pistolet maszynowy", "ammo_pistol", 35, 3.5, 1),
        SHOTGUN("Strzelba", "ammo_shotgun", 18, 7, 6), RIFLE("Karabin", "ammo_rifle", 60, 2.0, 1),
        MARKSMAN("Karabin wyborowy", "ammo_sniper", 85, 0.8, 1), SNIPER("Snajperka", "ammo_sniper", 120, 0.3, 1),
        LMG("LKM", "ammo_rifle", 55, 4.0, 1);
        final String label, ammo;
        final double range, spread;
        final int pellets;
        Type(String label, String ammo, double range, double spread, int pellets) {
            this.label = label; this.ammo = ammo; this.range = range; this.spread = spread; this.pellets = pellets;
        }
    }

    record Gun(String id, String name, Type type, Material mat, double damage, int rpm, int mag, long price, int authority) {}

    static final Map<String, Gun> GUNS = new LinkedHashMap<>();

    private static void g(String id, String name, Type t, Material m, double dmg, int rpm, int mag, long price, int auth) {
        GUNS.put(id, new Gun(id, name, t, m, dmg, rpm, mag, price, auth));
    }

    static {
        // Obrażenia i szybkostrzelność jak w ROB RUN (skala 100 PŻ → 20 PŻ liczona przy trafieniu).
        g("cb45", "CB45", Type.PISTOL, Material.IRON_HOE, 14, 545, 15, 2_500, 1);
        g("mc10", "MC-10", Type.SMG, Material.STONE_HOE, 12, 667, 30, 5_000, 1);
        g("dp9", "DP-9", Type.SMG, Material.STONE_HOE, 18, 333, 20, 6_000, 1);
        g("jp7", "JP-7", Type.SMG, Material.STONE_HOE, 15, 750, 30, 11_000, 5);
        g("pdw90", "PDW90", Type.SMG, Material.STONE_HOE, 13, 857, 50, 14_000, 10);
        g("scalar", "AP Scalar", Type.SMG, Material.STONE_HOE, 14, 1000, 25, 17_000, 15);
        g("harris500", "Harris 500", Type.SHOTGUN, Material.WOODEN_HOE, 9, 120, 6, 7_000, 1);
        g("ordr12", "ORDR-12", Type.SHOTGUN, Material.WOODEN_HOE, 9, 171, 8, 12_000, 5);
        g("tag12", "TAG-12K", Type.SHOTGUN, Material.WOODEN_HOE, 9, 240, 10, 19_000, 20);
        g("kl545", "KL-545", Type.RIFLE, Material.DIAMOND_HOE, 15, 600, 30, 16_000, 5);
        g("rc556", "RC 5.56", Type.RIFLE, Material.DIAMOND_HOE, 16, 667, 30, 20_000, 15);
        g("starh", "STAR-H", Type.RIFLE, Material.DIAMOND_HOE, 21, 500, 20, 32_000, 40);
        g("lbr44", "LBR-44", Type.RIFLE, Material.DIAMOND_HOE, 34, 200, 8, 27_000, 25);
        g("reaper", "SR Reaper", Type.MARKSMAN, Material.NETHERITE_HOE, 17, 750, 20, 35_000, 40);
        g("drm14", "DRM-14", Type.MARKSMAN, Material.NETHERITE_HOE, 34, 240, 10, 42_000, 60);
        g("vulture", "Vulture 50", Type.SNIPER, Material.NETHERITE_HOE, 72, 50, 5, 60_000, 80);
        g("lm249", "LM 249", Type.LMG, Material.GOLDEN_HOE, 18, 706, 100, 75_000, 100);
    }

    private static final NamespacedKey MK = new NamespacedKey("robrun", "mk");

    private final RobRunPlugin plugin;
    private final Map<UUID, Trigger> triggers = new HashMap<>();
    private final Map<UUID, Long> reloading = new HashMap<>();
    /** Ustawione, gdy obrażenia zadaje kula, a nie pięść. */
    boolean shooting;

    private static final class Trigger { int until; double budget; int nextShot; }

    Weapons(RobRunPlugin plugin) {
        this.plugin = plugin;
        plugin.timer(1, this::tick);
    }

    static ItemStack item(String id, int mk) {
        Gun g = GUNS.get(id);
        ItemStack it = new ItemStack(g.mat);
        it.editMeta(m -> {
            m.itemName(Msg.flat((mk == 3 ? "<gold>" : mk == 2 ? "<light_purple>" : "<green>") + g.name + " Mk" + mk));
            m.lore(List.of(
                    Msg.flat("<gray>" + g.type.label),
                    Msg.flat("<gray>Obrażenia: <white>" + (int) g.damage + (g.type.pellets > 1 ? " × " + g.type.pellets : "")),
                    Msg.flat("<gray>Szybkostrzelność: <white>" + g.rpm + "/min"),
                    Msg.flat("<gray>Magazynek: <white>" + magSize(g, mk)),
                    Msg.flat("<gray>Amunicja: <white>" + Items.def(g.type.ammo).name()),
                    Msg.flat("<dark_gray>PPM strzał · F przeładuj · Shift celuj")));
            var pdc = m.getPersistentDataContainer();
            pdc.set(Items.ID, PersistentDataType.STRING, "gun:" + id);
            pdc.set(MK, PersistentDataType.INTEGER, mk);
            pdc.set(Items.MAG, PersistentDataType.INTEGER, magSize(g, mk));
            m.setUnbreakable(true);
            m.setMaxStackSize(1);
            m.setAttributeModifiers(com.google.common.collect.ImmutableMultimap.of());
            m.addItemFlags(ItemFlag.values());
            Items.model(m, g.id);
        });
        return it;
    }

    static int magSize(Gun g, int mk) { return g.mag + g.mag * (mk - 1) / 4; }

    static Gun gun(ItemStack it) {
        String id = Items.id(it);
        return id != null && id.startsWith("gun:") ? GUNS.get(id.substring(4)) : null;
    }

    private static int mk(ItemStack it) {
        Integer v = it.getPersistentDataContainer().get(MK, PersistentDataType.INTEGER);
        return v == null ? 1 : v;
    }

    private static int mag(ItemStack it) {
        Integer v = it.getPersistentDataContainer().get(Items.MAG, PersistentDataType.INTEGER);
        return v == null ? 0 : v;
    }

    private static void setMag(ItemStack it, int v) {
        it.editPersistentDataContainer(c -> c.set(Items.MAG, PersistentDataType.INTEGER, v));
    }

    /** Klient powtarza PPM co 4 ticki, więc spust trzymamy chwilę dłużej. */
    void pull(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.helpless()) return;
        if (pr.cargo != null) plugin.cargo.drop(p);
        switch (pr.role) {
            case CIVILIAN -> { p.sendActionBar(Msg.mm("<red>Cywil nie używa broni. Załóż kominiarkę: <white>Shift + F")); return; }
            default -> {}
        }
        if (plugin.zone(p) == Layout.Zone.MOTEL) { p.sendActionBar(Msg.mm("<red>U Lenny'ego obowiązuje zakaz broni.")); return; }
        Trigger t = triggers.computeIfAbsent(p.getUniqueId(), k -> new Trigger());
        int now = plugin.getServer().getCurrentTick();
        if (now > t.until) t.budget = 1;
        t.until = now + 5;
    }

    private void tick() {
        int now = plugin.getServer().getCurrentTick();
        triggers.entrySet().removeIf(e -> {
            Player p = plugin.getServer().getPlayer(e.getKey());
            if (p == null) return true;
            Trigger t = e.getValue();
            if (now > t.until) return now > t.nextShot;
            ItemStack it = p.getInventory().getItemInMainHand();
            Gun g = gun(it);
            if (g == null || reloading.containsKey(p.getUniqueId()) || plugin.profile(p).helpless()) return false;
            double perTick = g.rpm / 1200.0;
            t.budget = Math.min(2, t.budget + perTick);
            if (now < t.nextShot) return false;
            while (t.budget >= 1) {
                t.budget -= 1;
                if (perTick < 1) t.nextShot = now + (int) Math.floor(1 / perTick);
                int mag = mag(it);
                if (mag <= 0) { p.playSound(p, Sound.BLOCK_DISPENSER_FAIL, 0.7f, 1.6f); reload(p); return false; }
                setMag(it, mag - 1);
                shoot(p, g, mk(it));
                p.sendActionBar(Msg.mm("<white>" + (mag - 1) + "<gray> / " + Items.count(p, g.type.ammo)));
            }
            return false;
        });
    }

    void reload(Player p) {
        ItemStack it = p.getInventory().getItemInMainHand();
        Gun g = gun(it);
        if (g == null || reloading.containsKey(p.getUniqueId())) return;
        int max = magSize(g, mk(it)), need = max - mag(it);
        if (need <= 0) return;
        if (Items.count(p, g.type.ammo) == 0) {
            p.sendActionBar(Msg.mm("<red>Brak amunicji: " + Items.def(g.type.ammo).name()));
            return;
        }
        int ticks = g.type == Type.LMG ? 80 : g.type == Type.SNIPER ? 60 : 40;
        reloading.put(p.getUniqueId(), System.currentTimeMillis());
        p.setCooldown(it.getType(), ticks);
        p.getWorld().playSound(p, Sound.ITEM_CROSSBOW_LOADING_START, 0.8f, 1.2f);
        p.sendActionBar(Msg.mm("<yellow>Przeładowanie…"));
        int slot = p.getInventory().getHeldItemSlot();
        plugin.later(ticks, () -> {
            reloading.remove(p.getUniqueId());
            if (!p.isOnline() || p.getInventory().getHeldItemSlot() != slot) return;
            ItemStack held = p.getInventory().getItemInMainHand();
            if (gun(held) != g) return;
            int want = Math.min(max - mag(held), Items.count(p, g.type.ammo));
            if (want <= 0 || !Items.take(p, g.type.ammo, want)) return;
            setMag(held, mag(held) + want);
            p.getWorld().playSound(p, Sound.ITEM_CROSSBOW_LOADING_END, 0.8f, 1.2f);
            p.sendActionBar(Msg.mm("<green>" + mag(held) + "<gray> / " + Items.count(p, g.type.ammo)));
        });
    }

    private void shoot(Player p, Gun g, int mk) {
        Location eye = p.getEyeLocation();
        var world = p.getWorld();
        float pitch = switch (g.type) { case PISTOL -> 1.7f; case SMG -> 1.9f; case SHOTGUN -> 0.8f; case SNIPER -> 0.6f; case MARKSMAN -> 1.0f; default -> 1.4f; };
        world.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.PLAYERS, g.type == Type.SNIPER ? 4f : 2.2f, pitch);
        world.playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.25f, 1.9f);
        double spread = g.type.spread * (p.isSneaking() ? 0.35 : p.isSprinting() ? 1.8 : 1) * (1.15 - mk * 0.15);
        var rnd = ThreadLocalRandom.current();
        Map<LivingEntity, Double> hits = new HashMap<>();
        for (int i = 0; i < g.type.pellets; i++) {
            Vector dir = eye.getDirection();
            double s = Math.toRadians(spread);
            dir.rotateAroundY(rnd.nextGaussian() * s * 0.5);
            dir.add(new Vector(0, rnd.nextGaussian() * s * 0.5, 0)).normalize();
            RayTraceResult r = world.rayTrace(eye, dir, g.type.range, FluidCollisionMode.NEVER, true, 0.1,
                    e -> e instanceof LivingEntity && e != p && plugin.shootable(e));
            double dist = r == null ? g.type.range : r.getHitPosition().distance(eye.toVector());
            tracer(eye, dir, Math.min(dist, 45));
            if (r == null) continue;
            if (r.getHitEntity() instanceof LivingEntity le) {
                boolean head = r.getHitPosition().getY() > le.getEyeLocation().getY() - 0.2;
                double falloff = g.type == Type.SHOTGUN ? Math.max(0.3, 1 - dist / 22) : 1;
                hits.merge(le, g.damage / 5 * (1 + (mk - 1) * 0.08) * (head ? 1.5 : 1) * falloff, Double::sum);
            } else if (r.getHitBlock() != null) {
                world.spawnParticle(Particle.BLOCK, r.getHitPosition().toLocation(world), 4, 0.05, 0.05, 0.05,
                        r.getHitBlock().getBlockData());
            }
        }
        hits.forEach((le, dmg) -> hit(p, le, dmg));
        plugin.robbery.gunshot(p);
    }

    private void hit(Player p, LivingEntity le, double dmg) {
        if (plugin.npcs.isNpc(le)) { plugin.robbery.hurtStaff(p, le, dmg); return; }
        le.setNoDamageTicks(0);
        shooting = true;
        try {
            Vector v = le.getVelocity();
            le.damage(dmg, p);
            le.setVelocity(v);
        } finally {
            shooting = false;
        }
        p.playSound(p, Sound.ENTITY_ARROW_HIT_PLAYER, 0.4f, 1.8f);
    }

    private void tracer(Location eye, Vector dir, double len) {
        var dust = new Particle.DustOptions(Color.fromRGB(0xffe08a), 0.45f);
        List<Location> pts = new ArrayList<>();
        for (double d = 2; d < len; d += 2.5) pts.add(eye.clone().add(dir.clone().multiply(d)).subtract(0, 0.15, 0));
        for (Location l : pts) l.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, dust);
    }

    /** Czy gracz trzyma broń wycelowaną w dany punkt. */
    static boolean aimsAt(Player p, Location target, double range) {
        if (gun(p.getInventory().getItemInMainHand()) == null) return false;
        Vector to = target.toVector().subtract(p.getEyeLocation().toVector());
        double len = to.length();
        return len < range && len > 0.1 && p.getEyeLocation().getDirection().dot(to.multiply(1 / len)) > 0.86;
    }

    void forget(Player p) { triggers.remove(p.getUniqueId()); reloading.remove(p.getUniqueId()); }
}
