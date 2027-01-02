package pl.robrun;

import io.papermc.paper.entity.TeleportFlag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Samochody: W/S gaz i hamulec, A/D skręt, spacja ręczny, Shift wysiada, F klakson albo syrena. */
final class Cars {
    record Def(String id, String name, Material body, double speed, double accel, double turn, int trunkRows, long price) {}

    static final Map<String, Def> DEFS = new LinkedHashMap<>();

    static {
        for (Def d : List.of(
                new Def("spark", "Fukuro Spark", Material.YELLOW_CONCRETE, 0.62, 0.018, 4.6, 2, 0),
                new Def("van", "Dostawczak Muł", Material.BROWN_CONCRETE, 0.55, 0.012, 3.4, 6, 180_000),
                new Def("kobra", "Kobra GT", Material.RED_CONCRETE, 0.84, 0.022, 4.2, 3, 420_000),
                new Def("buletti", "Buletti Tempesta", Material.ORANGE_CONCRETE, 1.02, 0.028, 4.4, 2, 1_200_000),
                new Def("police", "Radiowóz", Material.BLUE_CONCRETE, 0.78, 0.022, 4.0, 2, 0))) DEFS.put(d.id, d);
    }

    final class Car implements InventoryHolder {
        final Def def;
        final UUID owner;
        final ArmorStand base;
        final ItemDisplay model;
        final Interaction hitbox;
        final ItemDisplay[] seats = new ItemDisplay[2];
        final Inventory trunk;
        double speed;
        float yaw;
        boolean siren;
        int wet;
        Location last;

        Car(Def def, Player owner, Location at) {
            this.def = def;
            this.owner = owner.getUniqueId();
            this.yaw = at.getYaw();
            at.setPitch(0);
            base = at.getWorld().spawn(at, ArmorStand.class, a -> {
                a.setSmall(true);
                a.setInvisible(true);
                a.setInvulnerable(true);
                a.setBasePlate(false);
                a.setSilent(true);
                a.addDisabledSlots(org.bukkit.inventory.EquipmentSlot.values());
                var step = a.getAttribute(Attribute.STEP_HEIGHT);
                if (step != null) step.setBaseValue(1.1);
                Npcs.temp(a);
            });
            model = at.getWorld().spawn(at, ItemDisplay.class, d -> {
                ItemStack it = new ItemStack(def.body);
                it.editMeta(m -> Items.model(m, "car_" + def.id));
                d.setItemStack(it);
                boolean van = def.id.equals("van");
                Vector3f size = new Vector3f(2.1f, van ? 2f : 1.3f, 4f);
                // ItemDisplay rysuje przedmiot obrócony o 180°, więc odkręcamy go, żeby maska była z przodu
                d.setTransformation(new Transformation(new Vector3f(0, size.y / 2 - 0.98f, 0), new Quaternionf().rotateY((float) Math.PI), size, new Quaternionf()));
                d.setInterpolationDuration(1);
                d.setViewRange(2);
                d.setShadowRadius(1.2f);
                d.setShadowStrength(0.7f);
                Npcs.temp(d);
            });
            hitbox = at.getWorld().spawn(at, Interaction.class, i -> {
                i.setInteractionWidth(2.4f);
                i.setInteractionHeight(1.3f);
                i.setResponsive(true);
                Npcs.temp(i);
            });
            for (int i = 0; i < seats.length; i++)
                seats[i] = at.getWorld().spawn(at, ItemDisplay.class, d -> { d.setTeleportDuration(2); Npcs.temp(d); });
            base.addPassenger(model);
            trunk = Bukkit.createInventory(this, def.trunkRows * 9, Msg.mm("Bagażnik — " + def.name));
            last = base.getLocation();
        }

        @Override public Inventory getInventory() { return trunk; }

        Player driver() {
            for (Entity e : base.getPassengers()) if (e instanceof Player p) return p;
            return null;
        }

        List<Player> people() {
            List<Player> out = new ArrayList<>();
            for (Entity e : base.getPassengers()) if (e instanceof Player p) out.add(p);
            for (ItemDisplay s : seats) for (Entity e : s.getPassengers()) if (e instanceof Player p) out.add(p);
            return out;
        }

        void discard() {
            people().forEach(Entity::leaveVehicle);
            for (Entity e : seats) e.remove();
            model.remove(); hitbox.remove(); base.remove();
        }
    }

    private final RobRunPlugin plugin;
    final Map<UUID, Car> byOwner = new HashMap<>();
    private final Map<UUID, Car> byHitbox = new HashMap<>();

    Cars(RobRunPlugin plugin) {
        this.plugin = plugin;
        plugin.timer(1, this::tick);
    }

    Car at(Entity e) { return byHitbox.get(e.getUniqueId()); }

    Car drivenBy(Player p) {
        for (Car c : byOwner.values()) if (c.driver() == p) return c;
        return null;
    }

    boolean siren(Player cop) {
        for (Car c : byOwner.values()) if (c.siren && c.base.getLocation().distance(cop.getLocation()) < 40) return true;
        return false;
    }

    // ------------------------------------------------------------------ parking

    void parking(Player p) {
        Profile pr = plugin.profile(p);
        Menu m = new Menu(p, "Parking", 3);
        int slot = 10;
        for (Def d : DEFS.values()) {
            if (d.id.equals("police")) continue;
            boolean mine = d.price == 0 || pr.cars.contains(d.id);
            ItemStack base = new ItemStack(d.body);
            base.editMeta(x -> Items.model(x, "car_" + d.id));
            m.set(slot++, Items.icon(base, (mine ? "<green>" : "<red>") + d.name,
                    "Prędkość: <white>" + (int) (d.speed * 72) + " km/h", "Bagażnik: <white>" + d.trunkRows * 9 + " miejsc",
                    mine ? (d.price == 0 ? "<green>Wypożycz za darmo" : "<green>Przywołaj") : "<red>Kup u Lenny'ego za " + Msg.money(d.price)),
                    mine ? c -> { p.closeInventory(); summon(p, d.id, p.getYaw() + 180); } : null);
        }
        m.open();
    }

    void summon(Player p, String id) { summon(p, id, p.getYaw()); }

    /** @param yaw kierunek auta; z parkingu maską od terminala, bo za nim stoi budynek */
    private void summon(Player p, String id, float yaw) {
        Profile pr = plugin.profile(p);
        Def def = DEFS.get(id);
        Car old = byOwner.get(p.getUniqueId());
        if (old != null && !old.trunk.isEmpty()) {
            Location l = old.base.getLocation();
            if (l.distance(p.getLocation()) > 25) {
                Menu m = new Menu(p, "Masz auto z łupem", 3);
                m.set(13, Items.icon(Material.TNT, "<red>Porzuć tamto auto", "Stoi na x " + l.getBlockX() + ", z " + l.getBlockZ(),
                        "Zawartość bagażnika wysypie się na ziemię"), c -> { p.closeInventory(); remove(p, true); summon(p, id, yaw); });
                m.open();
                return;
            }
        }
        List<ItemStack> moved = new ArrayList<>();
        if (old != null) {
            for (ItemStack it : old.trunk.getContents()) if (it != null) moved.add(it);
            old.trunk.clear();
            remove(p, false);
        }
        if (!pr.trunk.isEmpty()) { moved.addAll(pr.trunk); pr.trunk = List.of(); }
        Location at = place(p);
        at.setYaw(Math.round(yaw / 90) * 90);
        Car car = new Car(def, p, at);
        byOwner.put(p.getUniqueId(), car);
        byHitbox.put(car.hitbox.getUniqueId(), car);
        moved.forEach(it -> car.trunk.addItem(it).values().forEach(r -> p.getWorld().dropItem(p.getLocation(), r)));
        p.playSound(p, Sound.BLOCK_IRON_DOOR_OPEN, 1, 1.2f);
        Msg.send(p, "<white>" + def.name + "</white> czeka. PPM — wsiądź, Shift + PPM — bagażnik.");
    }

    /** Szuka równego miejsca wokół gracza. */
    private Location place(Player p) {
        Location o = p.getLocation();
        for (int r = 3; r <= 8; r++)
            for (int a = 0; a < 360; a += 30) {
                double rad = Math.toRadians(o.getYaw() + a + 90);
                Location l = o.clone().add(Math.cos(rad) * r, 0, Math.sin(rad) * r);
                l.setY(Math.floor(o.getY()) + 0.1);
                boolean free = true;
                for (int dx = -1; dx <= 1 && free; dx++) for (int dz = -1; dz <= 1 && free; dz++)
                    for (int dy = 0; dy <= 1; dy++) if (!l.clone().add(dx, dy, dz).getBlock().isPassable()) { free = false; break; }
                if (free && l.clone().subtract(0, 1, 0).getBlock().isSolid()) return l;
            }
        return o;
    }

    void remove(Player p, boolean spill) { remove(p.getUniqueId(), spill); }

    void remove(UUID owner, boolean spill) {
        Car c = byOwner.remove(owner);
        if (c == null) return;
        byHitbox.remove(c.hitbox.getUniqueId());
        List.copyOf(c.trunk.getViewers()).forEach(org.bukkit.entity.HumanEntity::closeInventory);
        if (spill) for (ItemStack it : c.trunk.getContents()) if (it != null) c.base.getWorld().dropItemNaturally(c.base.getLocation(), it);
        c.discard();
    }

    /** Wyjście z gry: w mieście bagażnik zostaje na ulicy, poza nim wraca z autem. */
    void quit(Player p, Profile pr) {
        Car c = byOwner.get(p.getUniqueId());
        if (c == null) return;
        boolean city = Layout.zone(c.base.getLocation().getBlockX(), c.base.getLocation().getBlockZ()) == Layout.Zone.CITY;
        if (!city && pr.role != Role.POLICE) pr.trunk = java.util.Arrays.stream(c.trunk.getContents()).filter(java.util.Objects::nonNull).toList();
        remove(p, city);
    }

    void removeAll() { List.copyOf(byOwner.keySet()).forEach(id -> {
        Player p = Bukkit.getPlayer(id);
        if (p != null) quit(p, plugin.profile(p)); else remove(id, true);
    }); }

    // ------------------------------------------------------------------ kliknięcie w auto

    void click(Player p, Car c) {
        Profile pr = plugin.profile(p);
        if (pr.helpless() || c.people().contains(p)) return;
        Player owner = Bukkit.getPlayer(c.owner);
        boolean friend = p.getUniqueId().equals(c.owner) || owner != null && plugin.groups.sameParty(p, owner)
                || pr.role == Role.POLICE && c.def.id.equals("police");
        if (pr.cargo != null) {
            if (!friend) { Msg.error(p, "To nie twoje auto."); return; }
            if (c.trunk.firstEmpty() < 0) { Msg.error(p, "Bagażnik jest pełny."); return; }
            c.trunk.addItem(plugin.cargo.take(p));
            p.playSound(p, Sound.BLOCK_BARREL_CLOSE, 1, 0.8f);
            return;
        }
        if (pr.role == Role.POLICE && !friend) {
            if (owner == null || plugin.profile(owner).role != Role.CRIMINAL) { Msg.error(p, "Nie masz podstaw, by przeszukać to auto."); return; }
            plugin.actions.start(p, "Konfiskujesz bagażnik…", 4, () -> {
                long v = 0;
                for (ItemStack it : c.trunk.getContents()) v += value(it);
                c.trunk.clear();
                long reward = v * plugin.getConfig().getInt("police.loot-percent", 25) / 100;
                pr.salary += reward;
                Msg.send(p, "Skonfiskowany towar: " + Msg.money(v) + ", do wypłaty <green>+" + Msg.money(reward));
            });
            return;
        }
        if (friend && !p.isSneaking()) { mount(p, c); return; }
        if (friend) { p.openInventory(c.trunk); return; }
        if (pr.role == Role.CIVILIAN) { Msg.error(p, "To nie twoje auto."); return; }
        if (Items.count(p, "lockpick") == 0) { p.sendActionBar(Msg.mm("<red>Potrzebujesz: <white>Wytrych")); return; }
        plugin.actions.start(p, "Otwierasz bagażnik wytrychem…", 5, () -> {
            if (!c.base.isValid() || c.base.getLocation().distance(p.getLocation()) > 6) return;
            Items.take(p, "lockpick", 1);
            p.openInventory(c.trunk);
        });
    }

    static long value(ItemStack it) {
        if (it == null) return 0;
        Items.Kind k = Items.kind(it);
        if (k == Items.Kind.CASH || k == Items.Kind.CHIP) return Items.amount(it);
        return k == Items.Kind.CARGO ? Items.def(Items.id(it)).value() : Items.sellValue(it);
    }

    private void mount(Player p, Car c) {
        p.setRotation(c.yaw, 10); // wsiadając, patrzysz tam, gdzie pojedziesz
        if (c.driver() == null) c.base.addPassenger(p);
        else for (ItemDisplay s : c.seats) if (s.getPassengers().isEmpty()) { s.addPassenger(p); return; }
        if (c.driver() == p) p.sendActionBar(Msg.mm("<gray>W/S gaz · A/D skręt · Spacja ręczny · F " + (c.def.id.equals("police") ? "syrena" : "klakson") + " · Shift wysiądź"));
    }

    void horn(Player p, Car c) {
        if (c.def.id.equals("police")) {
            c.siren = !c.siren;
            p.sendActionBar(Msg.mm(c.siren ? "<red>Syrena włączona" : "<gray>Syrena wyłączona"));
            if (c.siren) for (Player v : plugin.players())
                if (plugin.profile(v).role == Role.CRIMINAL && v.getLocation().distance(p.getLocation()) < 20) plugin.police.order(p, v);
        } else c.base.getWorld().playSound(c.base.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 3, 0.8f);
    }

    // ------------------------------------------------------------------ fizyka

    private void tick() {
        int now = plugin.getServer().getCurrentTick();
        for (Car c : List.copyOf(byOwner.values())) {
            if (!c.base.isValid()) { remove(c.owner, true); continue; }
            Location l = c.base.getLocation();
            Player d = c.driver();
            drive(c, d, l, now);
            if (l.getBlock().isLiquid()) {
                if (++c.wet > 30) {
                    for (Player x : c.people()) Msg.send(x, "<red>Auto poszło na dno.");
                    remove(c.owner, true);
                    continue;
                }
            } else c.wet = 0;
            // pasażerowie i hitbox jadą za bazą
            double rad = Math.toRadians(c.yaw);
            Vector back = new Vector(Math.sin(rad), 0, -Math.cos(rad)), side = new Vector(Math.cos(rad), 0, Math.sin(rad));
            for (int i = 0; i < c.seats.length; i++) {
                Location s = l.clone().add(back.clone().multiply(0.95)).add(side.clone().multiply(i == 0 ? -0.45 : 0.45)).add(0, 0.95, 0);
                s.setYaw(c.yaw);
                if (!c.seats[i].getPassengers().isEmpty() || now % 20 == 0)
                    c.seats[i].teleport(s, PlayerTeleportEvent.TeleportCause.PLUGIN, TeleportFlag.EntityState.RETAIN_PASSENGERS);
            }
            if (c.speed != 0 || now % 10 == 0) c.hitbox.teleport(l);
            if (c.siren) {
                if (now % 20 == 0) l.getWorld().playSound(l, Sound.BLOCK_NOTE_BLOCK_BIT, SoundCategory.PLAYERS, 4, 1.2f);
                if (now % 20 == 10) l.getWorld().playSound(l, Sound.BLOCK_NOTE_BLOCK_BIT, SoundCategory.PLAYERS, 4, 0.9f);
                if (now % 6 == 0) l.getWorld().spawnParticle(Particle.DUST, l.clone().add(0, 1.6, 0), 3, 0.5, 0.05, 0.1, 0,
                        new Particle.DustOptions(now % 12 == 0 ? org.bukkit.Color.RED : org.bukkit.Color.BLUE, 1.6f));
            }
        }
    }

    private void drive(Car c, Player d, Location l, int now) {
        boolean drift = false;
        if (d != null) {
            Input in = d.getCurrentInput();
            double max = c.def.speed;
            if (in.isForward()) c.speed = Math.min(max, c.speed + (c.speed < 0 ? 0.05 : c.def.accel));
            else if (in.isBackward()) c.speed = Math.max(-0.28, c.speed - (c.speed > 0 ? 0.05 : 0.015));
            else c.speed *= 0.975;
            drift = in.isJump() && Math.abs(c.speed) > 0.25;
            double steer = (in.isRight() ? 1 : 0) - (in.isLeft() ? 1 : 0);
            c.yaw += (float) (steer * c.def.turn * (drift ? 1.5 : 1) * Math.signum(c.speed) * Math.min(1, Math.abs(c.speed) / 0.25));
            if (drift) c.speed *= 0.982;
        } else c.speed *= 0.9;
        if (Math.abs(c.speed) < 0.01) c.speed = 0;
        double rad = Math.toRadians(c.yaw);
        Vector dir = new Vector(-Math.sin(rad), 0, Math.cos(rad));
        if (c.speed != 0) {
            // mur wyższy niż jeden blok zatrzymuje auto na masce, a nie na osi
            Vector ahead = dir.clone().multiply(Math.signum(c.speed));
            var hit = l.getWorld().rayTraceBlocks(l.clone().add(0, 1.2, 0), ahead, 1.9 + Math.abs(c.speed), FluidCollisionMode.NEVER, true);
            if (hit != null) {
                if (Math.abs(c.speed) > 0.3) {
                    l.getWorld().playSound(l, Sound.ENTITY_IRON_GOLEM_DAMAGE, SoundCategory.PLAYERS, 1.5f, 0.8f);
                    l.getWorld().spawnParticle(Particle.CRIT, l.clone().add(ahead.clone().multiply(1.8)).add(0, 0.8, 0), 12);
                }
                c.speed *= -0.25;
            }
            if (d != null && Math.abs(c.speed) > 0.35) ram(c, d, l, ahead);
        }
        Vector v = c.base.getVelocity();
        if (c.speed != 0 || Math.abs(v.getX()) + Math.abs(v.getZ()) > 0.001) {
            c.base.setVelocity(new Vector(dir.getX() * c.speed, v.getY(), dir.getZ() * c.speed));
        }
        c.base.setRotation(c.yaw, 0);
        c.model.setRotation(c.yaw, 0);
        if (c.speed != 0 && now % 4 == 0) {
            l.getWorld().playSound(l, Sound.ENTITY_MINECART_RIDING, SoundCategory.PLAYERS, 0.25f, (float) Math.min(2, 0.6 + Math.abs(c.speed) * 1.3));
            if (drift) l.getWorld().spawnParticle(Particle.CLOUD, l.clone().subtract(dir.clone().multiply(1.6)).add(0, 0.15, 0), 5, 0.6, 0.05, 0.6, 0.01);
        }
        if (d != null && now % 5 == 0 && c.speed != 0) d.sendActionBar(Msg.mm("<white>" + (int) Math.abs(c.speed * 72) + " km/h"));
    }

    private void ram(Car c, Player d, Location l, Vector ahead) {
        for (Player v : plugin.players()) {
            if (c.people().contains(v) || v.isInsideVehicle() || v.getLocation().distanceSquared(l) > 7) continue;
            if (v.getNoDamageTicks() > 0 || !plugin.law.canHurt(d, v)) continue;
            plugin.weapons.shooting = true;
            try { v.damage(4 + Math.abs(c.speed) * 8, d); } finally { plugin.weapons.shooting = false; }
            v.setNoDamageTicks(20);
            v.setVelocity(ahead.clone().multiply(0.9).setY(0.45));
        }
    }
}
