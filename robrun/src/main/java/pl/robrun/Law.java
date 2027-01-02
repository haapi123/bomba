package pl.robrun;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Role, kominiarka, rozgłos, poszukiwanie, obezwładnienie i śmierć. */
final class Law implements Listener {
    static final long BOUNTY = 25_000;
    private final RobRunPlugin plugin;

    Law(RobRunPlugin plugin) {
        this.plugin = plugin;
        plugin.timer(10, this::tick);
        plugin.timer(20 * 30, this::mostWanted);
    }

    // ------------------------------------------------------------------ strefy i role

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : plugin.players()) {
            Profile pr = plugin.profile(p);
            if (pr.jailUntil > 0 && !pr.jailed()) plugin.police.release(p);
            if (pr.frozenUntil > 0 && pr.frozenUntil <= now) { pr.frozenUntil = 0; pose(p, null); }
            if (pr.jailed()) continue;
            zone(p, pr);
            if (pr.downed() && pr.downedUntil <= now && !pr.cuffed()) bleedOut(p, pr);
            // kucnięcie przez 2 s po rozkazie = poddanie się
            if (pr.orderUntil > now && p.isSneaking() && !pr.surrendered && !pr.downed()) {
                if (pr.sneakSince == 0) pr.sneakSince = now;
                else if (now - pr.sneakSince >= 2000) surrender(p);
            } else pr.sneakSince = 0;
            if (pr.surrendered && !pr.cuffed() && pr.orderUntil < now && plugin.police.nearest(p.getLocation(), 15) == null) {
                pr.surrendered = false;
                pose(p, null);
                Msg.send(p, "Nikt cię nie zakuł — wstajesz i możesz uciekać.");
            }
            if (pr.role == Role.CIVILIAN && p.getTicksLived() % 40 < 10 && p.getHealth() < 20 && !p.isDead())
                p.setHealth(Math.min(20, p.getHealth() + 1));
        }
    }

    private void zone(Player p, Profile pr) {
        Layout.Zone z = plugin.zone(p);
        boolean city = z == Layout.Zone.CITY;
        if (city && pr.role == Role.OUTLAW) {
            setRole(p, Role.CIVILIAN);
            Msg.title(p, "<aqua>LOOTY BAY", "<white>Shift + F</white> <gray>= kominiarka", 2.5);
        } else if (!city && pr.role == Role.CIVILIAN) {
            setRole(p, Role.OUTLAW);
            Msg.title(p, "<gold>PUSTYNIA", "<red>Tu nie ma żadnego prawa", 2.5);
        } else if (!city && pr.role == Role.CRIMINAL) {
            pr.heat = 0;
            pr.wanted = 0;
            p.setGlowing(false);
            setRole(p, Role.OUTLAW);
            Msg.title(p, "<green>UCIECZKA UDANA!", "<gray>Rozgłos wyzerowany", 2.5);
            p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        } else if (!city && pr.role == Role.POLICE) {
            plugin.police.endDuty(p, false);
            Msg.send(p, "Poza miastem odznaka nic nie znaczy — służba zakończona. Wypłatę odbierzesz na komisariacie.");
        }
    }

    void setRole(Player p, Role role) {
        Profile pr = plugin.profile(p);
        if (pr.role == Role.CRIMINAL && role != Role.CRIMINAL && Items.is(p.getInventory().getHelmet(), "mask"))
            p.getInventory().setHelmet(null);
        pr.role = role;
        plugin.hud.teams();
    }

    void mask(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.helpless()) return;
        switch (pr.role) {
            case CRIMINAL -> { Msg.error(p, "Nie zdejmiesz kominiarki, dopóki nie wyjedziesz z miasta."); return; }
            case POLICE -> { Msg.error(p, "Jesteś na służbie."); return; }
            case OUTLAW -> { Msg.error(p, "Kominiarka przyda się dopiero w mieście."); return; }
            default -> {}
        }
        plugin.actions.start(p, "Zakładasz kominiarkę…", 1.5, () -> {
            ItemStack old = p.getInventory().getHelmet();
            p.getInventory().setHelmet(Items.of("mask"));
            if (old != null) Items.give(p, old);
            int start = Rules.startNotoriety(plugin.groups.party(p).size());
            pr.heat = Rules.heatFor(start);
            setRole(p, Role.CRIMINAL);
            Msg.title(p, "<red>PRZESTĘPCA", "<gray>Rozgłos: <gold>" + "★".repeat(start) + "<dark_gray>" + "★".repeat(5 - start), 2);
            p.getWorld().playSound(p, Sound.ITEM_ARMOR_EQUIP_LEATHER, 1, 0.8f);
            if (plugin.police.onDuty().isEmpty()) Msg.send(p, "W mieście nie ma teraz policji — za to inni gracze mogą polować na twój łup.");
        });
    }

    /** Rozgłos rośnie całej ekipie, która razem robi skok. */
    void addHeat(Player p, double heat) {
        for (Player m : plugin.groups.party(p)) {
            Profile pr = plugin.profile(m);
            if (pr.role != Role.CRIMINAL) continue;
            int before = pr.notoriety();
            pr.heat += heat;
            if (pr.notoriety() > before) {
                Msg.title(m, "<gold>ROZGŁOS " + pr.notoriety(), "<green>+" + Rules.saleBonus(pr.notoriety()) + "% <gray>do sprzedaży łupu", 2);
                m.playSound(m, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 0.8f);
            }
        }
    }

    void addWanted(Player p, int n, String why) {
        Profile pr = plugin.profile(p);
        if (pr.role != Role.CRIMINAL || pr.wanted >= 3) return;
        pr.wanted = Math.min(3, pr.wanted + n);
        Msg.title(p, "<red>POSZUKIWANY " + "●".repeat(pr.wanted) + "<dark_gray>" + "●".repeat(3 - pr.wanted), "<gray>" + why, 2);
        if (pr.wanted == 3) {
            p.setGlowing(true);
            for (Player o : plugin.players())
                Msg.send(o, "<red>NAJBARDZIEJ POSZUKIWANY: <white>" + p.getName() + "</white>! Nagroda " + Msg.money(BOUNTY) + ".");
            mostWanted();
        }
    }

    private void mostWanted() {
        for (Player p : plugin.players()) {
            if (plugin.profile(p).wanted < 3) continue;
            Location l = p.getLocation();
            for (Player o : plugin.players())
                if (o != p && plugin.zone(o) == Layout.Zone.CITY)
                    Msg.send(o, "<red>" + p.getName() + "</red> widziany: <white>" + Layout.DISTRICTS[Layout.district(l.getBlockX())]
                            + "</white> (x " + l.getBlockX() + ", z " + l.getBlockZ() + ")");
        }
    }

    // ------------------------------------------------------------------ obrażenia

    boolean canHurt(Player a, Player v) {
        Profile pa = plugin.profile(a), pv = plugin.profile(v);
        if (a == v || pa.helpless() || pv.jailed() || pv.cuffed() || pv.frozenUntil > 0) return false;
        if (plugin.zone(a) == Layout.Zone.MOTEL || plugin.zone(v) == Layout.Zone.MOTEL) return false;
        if (plugin.groups.sameParty(a, v)) return false;
        return switch (pa.role) {
            case CIVILIAN -> false;
            case POLICE -> pv.role == Role.CRIMINAL;
            case CRIMINAL -> true;
            case OUTLAW -> pv.role != Role.CIVILIAN;
        };
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getEntity().getWorld() != plugin.world()) return;
        if (plugin.npcs.isNpc(e.getEntity())) {
            e.setCancelled(true);
            if (e.getDamager() instanceof Player p && plugin.profile(p).role == Role.CRIMINAL) plugin.robbery.hurtStaff(p, e.getEntity(), 4);
            return;
        }
        if (!(e.getEntity() instanceof Player v) || !(e.getDamager() instanceof Player a)) return;
        if (!canHurt(a, v)) {
            e.setCancelled(true);
            if (plugin.profile(a).role == Role.CIVILIAN) a.sendActionBar(Msg.mm("<red>Cywil nie może walczyć."));
            return;
        }
        if (!plugin.weapons.shooting) e.setDamage(Math.min(e.getDamage(), 3));
        Profile pa = plugin.profile(a), pv = plugin.profile(v);
        long until = System.currentTimeMillis() + 15_000;
        pa.combatUntil = until;
        pv.combatUntil = until;
        if (pv.role == Role.CIVILIAN && pa.role == Role.CRIMINAL && pv.orderUntil == 0) {
            pv.orderUntil = 1; // jedno ostrzeżenie na cywila
            plugin.later(20 * 20, () -> { if (pv.orderUntil == 1) pv.orderUntil = 0; });
            addWanted(a, 1, "Atakujesz cywila");
            plugin.police.report(a.getLocation(), "Napaść na cywila", a);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || p.getWorld() != plugin.world()) return;
        Profile pr = plugin.profile(p);
        if (pr.jailed() || pr.cuffed() || pr.frozenUntil > 0 || p.isInsideVehicle() && e.getCause() == EntityDamageEvent.DamageCause.FALL
                || e.getCause() == EntityDamageEvent.DamageCause.SUFFOCATION) { e.setCancelled(true); return; }
        plugin.actions.cancel(p);
        if (e.getFinalDamage() < p.getHealth() || e.getCause() == EntityDamageEvent.DamageCause.KILL
                || e.getCause() == EntityDamageEvent.DamageCause.VOID) return;
        if (pr.role == Role.CIVILIAN || pr.downed()) return;
        // zamiast śmierci: obezwładnienie — policjant może aresztować, kumpel może podnieść
        e.setCancelled(true);
        UUID by = e instanceof EntityDamageByEntityEvent b && b.getDamager() instanceof Player a ? a.getUniqueId() : null;
        down(p, pr, by);
    }

    void down(Player p, Profile pr, UUID by) {
        p.leaveVehicle();
        if (pr.cargo != null) plugin.cargo.drop(p);
        pr.surrendered = false;
        pr.downedUntil = System.currentTimeMillis() + plugin.getConfig().getInt("downed-seconds", 30) * 1000L;
        pr.downedBy = by;
        p.setHealth(8);
        pose(p, Pose.SWIMMING);
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0, false, false));
        Msg.title(p, "<red>OBEZWŁADNIONY", "<gray>Kumpel podniesie cię PPM", 3);
        p.getWorld().playSound(p, Sound.ENTITY_PLAYER_HURT, 1, 0.6f);
        for (Player m : plugin.groups.party(p)) if (m != p) Msg.send(m, "<red>" + p.getName() + " leży! Podnieś go (PPM).");
        Player killer = by == null ? null : plugin.getServer().getPlayer(by);
        if (killer != null) Msg.send(killer, "Obezwładniasz <white>" + p.getName() + "</white>. "
                + (plugin.profile(killer).role == Role.POLICE ? "Zakuj go kajdankami!" : "Dobij albo poczekaj, aż się wykrwawi."));
    }

    /** Podnoszenie: ekipa swojego, policjant policjanta. */
    boolean tryRevive(Player helper, Player v) {
        Profile pv = plugin.profile(v), ph = plugin.profile(helper);
        if (!pv.downed() || ph.helpless() || pv.cuffed()) return false;
        if (!plugin.groups.sameParty(helper, v) && !(ph.role == Role.POLICE && pv.role == Role.POLICE)) return false;
        plugin.actions.start(helper, "Podnosisz " + v.getName() + "…", 5, () -> {
            if (!pv.downed() || pv.cuffed() || v.getLocation().distance(helper.getLocation()) > 4) return;
            pv.downedUntil = 0;
            pv.downedBy = null;
            pose(v, null);
            v.setHealth(8);
            Msg.send(v, "<green>" + helper.getName() + " stawia cię na nogi!");
        });
        return true;
    }

    private void bleedOut(Player p, Profile pr) {
        pr.downedUntil = System.currentTimeMillis() + 1000;
        p.setHealth(0);
    }

    void surrender(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.role != Role.CRIMINAL || pr.downed() || pr.surrendered) return;
        p.leaveVehicle();
        if (pr.cargo != null) plugin.cargo.drop(p);
        pr.surrendered = true;
        pr.orderUntil = Math.max(pr.orderUntil, System.currentTimeMillis() + 15_000);
        pose(p, Pose.SNEAKING);
        Msg.title(p, "<yellow>PODDAJESZ SIĘ", "<gray>Tracisz torbę, nie sprzęt", 2);
        for (Player c : plugin.police.onDuty())
            if (c.getLocation().distance(p.getLocation()) < 60) Msg.send(c, "<yellow>" + p.getName() + " się poddał!</yellow> Zakuj go kajdankami.");
    }

    void pose(Player p, Pose pose) {
        var jump = p.getAttribute(Attribute.JUMP_STRENGTH);
        var speed = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (pose == null) {
            p.setPose(Pose.STANDING, false);
            if (jump != null) jump.setBaseValue(0.42);
            if (speed != null) speed.setBaseValue(0.1);
        } else {
            p.setPose(pose, true);
            if (jump != null) jump.setBaseValue(0);
            if (speed != null) speed.setBaseValue(pose == Pose.SWIMMING ? 0.012 : 0);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedPosition() || e.getPlayer().getWorld() != plugin.world()) return;
        Profile pr = plugin.profile(e.getPlayer());
        if (pr.surrendered || pr.cuffed() || pr.frozenUntil > System.currentTimeMillis()) {
            Location to = e.getFrom().clone();
            to.setYaw(e.getTo().getYaw());
            to.setPitch(e.getTo().getPitch());
            to.setY(Math.min(e.getFrom().getY(), e.getTo().getY()));
            e.setTo(to);
        }
    }

    // ------------------------------------------------------------------ śmierć

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld() != plugin.world()) return;
        Profile pr = plugin.profile(p);
        Player killer = p.getKiller() != null ? p.getKiller() : pr.downedBy == null ? null : plugin.getServer().getPlayer(pr.downedBy);
        e.deathMessage(null);
        e.setDroppedExp(0);
        e.setKeepLevel(true);
        switch (pr.role) {
            case CIVILIAN -> { e.setKeepInventory(true); e.getDrops().clear(); }
            case POLICE -> {
                e.setKeepInventory(false);
                e.getDrops().clear();
                if (Math.random() < 0.5) e.getDrops().add(Items.of("radio"));
                if (Math.random() < 0.25) e.getDrops().add(Items.of("badge_sgt"));
                pr.copDeaths++;
            }
            default -> {
                e.setKeepInventory(false);
                e.getDrops().removeIf(it -> Items.kind(it) == Items.Kind.SYSTEM);
                // część forsy, której nie ma kto podnieść, i tak leży na ziemi — jak w oryginale
            }
        }
        if (pr.cargo != null) plugin.cargo.drop(p);
        if (killer != null && killer != p) {
            Msg.send(killer, "Eliminujesz <white>" + p.getName() + "</white>.");
            if (pr.wanted >= 3) {
                Msg.send(killer, "Nagroda za najbardziej poszukiwanego: <green>" + Msg.money(BOUNTY));
                if (plugin.profile(killer).role == Role.POLICE) plugin.profile(killer).salary += BOUNTY; else Items.addCash(killer, BOUNTY);
            }
            if (pr.role == Role.CIVILIAN) addWanted(killer, 1, "Zabijasz cywila");
        }
        pr.heat = 0;
        pr.wanted = 0;
        p.setGlowing(false);
        pr.clearCombat();
        plugin.weapons.forget(p);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Profile pr = plugin.profile(p);
        if (p.getWorld() != plugin.world() && !plugin.getConfig().getBoolean("teleport-on-join", true)) return;
        boolean cop = pr.role == Role.POLICE;
        e.setRespawnLocation(cop ? plugin.police.station() : plugin.spawn());
        plugin.later(1, () -> {
            pose(p, null);
            if (cop) {
                int s = Rules.policeRespawnSeconds(pr.copDeaths);
                plugin.police.kit(p, "");
                pr.frozenUntil = System.currentTimeMillis() + s * 1000L;
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, s * 20, 0, false, false));
                Msg.title(p, "<blue>POZA SŁUŻBĄ", "<gray>Wracasz na patrol za " + s + " s", s);
            } else {
                setRole(p, Role.OUTLAW);
                plugin.market.starterKit(p);
            }
            plugin.fixInventory(p);
        });
    }

    /** Wyjście w trakcie walki albo w kajdankach niczego nie ratuje. */
    void quit(Player p, Profile pr) {
        long now = System.currentTimeMillis();
        if (pr.cuffed() || pr.surrendered || pr.downed() && pr.role == Role.CRIMINAL && plugin.police.nearest(p.getLocation(), 20) != null) {
            plugin.police.imprison(p, pr.cuffedBy == null ? plugin.police.nearest(p.getLocation(), 20) : plugin.getServer().getPlayer(pr.cuffedBy));
        } else if (pr.downed() || pr.combatUntil > now && (pr.role == Role.CRIMINAL || pr.role == Role.OUTLAW)) {
            for (ItemStack it : p.getInventory().getContents())
                if (it != null && !it.isEmpty() && Items.kind(it) != Items.Kind.SYSTEM) p.getWorld().dropItemNaturally(p.getLocation(), it);
            p.getInventory().clear();
            pr.punishOnJoin = true;
            pr.role = Role.OUTLAW;
            pr.heat = 0;
            pr.wanted = 0;
            for (Player o : plugin.players()) if (o != p) Msg.send(o, "<red>" + p.getName() + " uciekł z gry w trakcie walki — jego rzeczy leżą na ziemi.");
        }
        pr.clearCombat();
        pose(p, null);
        p.setGlowing(false);
    }
}
